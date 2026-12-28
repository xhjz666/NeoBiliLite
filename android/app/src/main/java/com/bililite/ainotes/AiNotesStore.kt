package com.bililite.ainotes

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.security.KeyStore
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * User-configurable OpenAI-compatible API credentials.
 * builtIn = true means the app uses the bundled out-of-the-box AI service; in that mode the
 * bundled key is injected at read time and is NEVER persisted to disk.
 */
data class AiModelSettings(
    val endpoint: String = AiEndpointPolicy.DEFAULT_ENDPOINT,
    val model: String = AiEndpointPolicy.DEFAULT_MODEL,
    val apiKey: String = "",
    val builtIn: Boolean = true
) {
    override fun toString(): String = "AiModelSettings(endpoint=$endpoint, model=$model, builtIn=$builtIn, apiKey=<redacted>)"
}

enum class AiRole { USER, ASSISTANT }
enum class AiMessageKind { SUMMARY, QUESTION, ANSWER }
enum class AiRequestMode { SUMMARY, ASK, FOLLOW_UP, LEARN }

data class AiFrame(
    val id: String,
    val timestampMs: Long?,
    val mimeType: String = "image/jpeg"
)

data class AiChatMessage(
    val role: AiRole,
    val content: String,
    val id: String = UUID.randomUUID().toString(),
    val createdAtMs: Long = System.currentTimeMillis(),
    val timestampMs: Long? = null,
    val kind: AiMessageKind = if (role == AiRole.USER) AiMessageKind.QUESTION else AiMessageKind.ANSWER,
    val frameIds: List<String> = emptyList()
)

data class AiThread(
    val threadId: String,
    val bvid: String,
    val cid: Long?,
    val title: String,
    val createdAtMs: Long,
    val updatedAtMs: Long,
    val messages: List<AiChatMessage> = emptyList(),
    val frames: List<AiFrame> = emptyList(),
    val subtitleText: String = ""
)

data class AiUsageStatus(
    val month: String,
    val usedTokens: Int,
    val limitTokens: Int = AiTokenAccounting.MONTHLY_LIMIT
) {
    val remainingTokens: Int get() = (limitTokens - usedTokens).coerceAtLeast(0)
}

data class AiExportImage(val name: String, val mimeType: String, val bytes: ByteArray)
data class AiNotesExport(val markdown: String, val latex: String, val images: List<AiExportImage>)

/** Safe, user-displayable AI feature errors. Never contains request headers, keys, or provider bodies. */
class AiNotesException(message: String, cause: Throwable? = null) : Exception(message, cause)

/**
 * Encrypted app-private store for AI settings, conversation threads, frames, and monthly usage.
 * Thread identity is stable per Bilibili video/part: bvid + cid (or a no-cid sentinel).
 * All disk data and frame bytes are AES-GCM encrypted with a non-exportable AndroidKeyStore key.
 */
class AiNotesStore(context: Context) {
    private val appContext = context.applicationContext
    /** v1.2.0: 供 AI 客户端照明后端（Key 只在云端）。 */
    val applicationContextCompat: Context get() = appContext
    private val root = File(appContext.noBackupFilesDir, "ai_notes").apply {
        if (!exists() && !mkdirs()) throw AiNotesException("无法创建 AI 笔记目录")
    }
    private val stateFile = File(root, "store.v1.enc")
    private val frameDirectory = File(root, "frames").apply {
        if (!exists() && !mkdirs()) throw AiNotesException("无法创建画面存储目录")
    }
    private val documentDirectory = File(root, "documents").apply {
        if (!exists() && !mkdirs()) throw AiNotesException("无法创建笔记文件目录")
    }

    /** Bundled key is injected only here and never written to disk. */
    fun settings(): AiModelSettings = readState { state ->
        if (state.settings.builtIn) {
            AiModelSettings(
                endpoint = AiEndpointPolicy.BUILTIN_ENDPOINT,
                model = AiEndpointPolicy.BUILTIN_MODEL,
                apiKey = AiEndpointPolicy.BUILTIN_KEY,
                builtIn = true
            )
        } else state.settings
    }

    fun saveSettings(settings: AiModelSettings) {
        if (settings.builtIn) {
            // v2.4: 切回内置时保留已填的自定义字段，方便随时切回，不必重填。
            updateState { state -> state.settings = state.settings.copy(builtIn = true) }
            return
        }
        val endpoint = AiEndpointPolicy.normalizeAndValidate(settings.endpoint)
        val model = settings.model.trim()
        if (model.isEmpty() || model.length > 160) throw AiNotesException("请输入有效的模型名称")
        val key = settings.apiKey.trim()
        if (key.length > 4096 || key.any { it !in '!'..'~' }) throw AiNotesException("API Key 格式无效")
        updateState { state -> state.settings = AiModelSettings(endpoint, model, key, builtIn = false) }
    }

    /** v2.4: 读取原始设置（不做 builtIn 覆盖），供设置页回显自定义字段。 */
    fun rawSettings(): AiModelSettings = readState { it.settings }

    fun clearSettings() = updateState { it.settings = AiModelSettings() }

    fun listThreads(): List<AiThread> = readState {
        it.threads.values.sortedByDescending(AiThread::updatedAtMs)
    }

    fun loadThread(bvid: String, cid: Long?): AiThread? = readState { it.threads[threadId(bvid, cid)] }

    fun saveThread(thread: AiThread) {
        val stableId = threadId(thread.bvid, thread.cid)
        if (thread.threadId != stableId) throw AiNotesException("笔记线程标识无效")
        synchronized(PROCESS_LOCK) {
            val state = readStateLocked()
            state.threads[stableId] = thread
            writeAutoDocuments(thread)
            persistLocked(state)
        }
    }

    fun appendMessage(bvid: String, cid: Long?, title: String, message: AiChatMessage): AiThread =
        synchronized(PROCESS_LOCK) {
            val state = readStateLocked()
            val id = threadId(bvid, cid)
            val old = state.threads[id]
            val now = System.currentTimeMillis()
            val thread = (old ?: AiThread(id, bvid, cid, title.ifBlank { bvid }, now, now)).copy(
                title = title.ifBlank { old?.title ?: bvid },
                updatedAtMs = now,
                messages = old?.messages.orEmpty() + message
            )
            state.threads[id] = thread
            writeAutoDocuments(thread)
            persistLocked(state)
            thread
        }

    /** Atomically persists both sides of a successful exchange and the context for future follow-ups. */
    internal fun appendExchange(
        bvid: String,
        cid: Long?,
        title: String,
        userMessage: AiChatMessage,
        assistantMessage: AiChatMessage,
        subtitleText: String
    ): AiThread = synchronized(PROCESS_LOCK) {
        val state = readStateLocked()
        val id = threadId(bvid, cid)
        val old = state.threads[id]
        val now = System.currentTimeMillis()
        val thread = (old ?: AiThread(id, bvid, cid, title.ifBlank { bvid }, now, now)).copy(
            title = title.ifBlank { old?.title ?: bvid },
            updatedAtMs = now,
            messages = old?.messages.orEmpty() + userMessage + assistantMessage,
            frames = old?.frames.orEmpty(),
            subtitleText = subtitleText.ifBlank { old?.subtitleText.orEmpty() }
        )
        state.threads[id] = thread
        writeAutoDocuments(thread)
        persistLocked(state)
        thread
    }

    /** Saves a screenshot locally; it is not sent to an AI endpoint by this method. */
    fun saveFrame(
        bvid: String,
        cid: Long?,
        title: String,
        timestampMs: Long?,
        bitmap: Bitmap,
        quality: Int = 86
    ): AiFrame {
        if (bitmap.width <= 0 || bitmap.height <= 0 || bitmap.width.toLong() * bitmap.height > MAX_FRAME_PIXELS) {
            throw AiNotesException("画面尺寸超出保存限制")
        }
        val jpeg = ByteArrayOutputStream().use { output ->
            if (!bitmap.compress(Bitmap.CompressFormat.JPEG, quality.coerceIn(30, 100), output)) throw AiNotesException("无法编码视频画面")
            output.toByteArray()
        }
        if (jpeg.size > MAX_FRAME_BYTES) throw AiNotesException("视频画面过大，无法保存")
        return synchronized(PROCESS_LOCK) {
            val state = readStateLocked()
            val id = UUID.randomUUID().toString().replace("-", "")
            writeAtomic(File(frameDirectory, "$id.bin"), encrypt(jpeg, "frame:$id".toByteArray(Charsets.UTF_8)))
            val frame = AiFrame(id, timestampMs)
            val threadId = threadId(bvid, cid)
            val old = state.threads[threadId]
            val now = System.currentTimeMillis()
            val thread = (old ?: AiThread(threadId, bvid, cid, title.ifBlank { bvid }, now, now)).copy(
                title = title.ifBlank { old?.title ?: bvid },
                updatedAtMs = now,
                frames = old?.frames.orEmpty() + frame
            )
            state.threads[threadId] = thread
            writeAutoDocuments(thread)
            persistLocked(state)
            frame
        }
    }

    /**
     * v2.5：导入 ZIP 时直接写入原始图片字节，不经过 Bitmap 重编码。
     * 导出→导入走一遍 JPEG 二次压缩会掉画质，公式截图尤其明显。
     */
    fun importFrame(
        bvid: String,
        cid: Long?,
        title: String,
        timestampMs: Long?,
        bytes: ByteArray,
        mimeType: String = "image/jpeg"
    ): AiFrame {
        if (bytes.isEmpty()) throw AiNotesException("配图内容为空，无法导入")
        if (bytes.size > MAX_FRAME_BYTES) throw AiNotesException("配图超过 8MB，无法导入")
        return synchronized(PROCESS_LOCK) {
            val state = readStateLocked()
            val id = UUID.randomUUID().toString().replace("-", "")
            writeAtomic(File(frameDirectory, "$id.bin"),
                encrypt(bytes, "frame:$id".toByteArray(Charsets.UTF_8)))
            val frame = AiFrame(id, timestampMs, mimeType)
            val threadId = threadId(bvid, cid)
            val old = state.threads[threadId]
            val now = System.currentTimeMillis()
            val thread = (old ?: AiThread(threadId, bvid, cid, title.ifBlank { bvid }, now, now)).copy(
                title = title.ifBlank { old?.title ?: bvid },
                updatedAtMs = now,
                frames = old?.frames.orEmpty() + frame
            )
            state.threads[threadId] = thread
            writeAutoDocuments(thread)
            persistLocked(state)
            frame
        }
    }

    fun loadFrameBitmap(frameId: String): Bitmap? {
        val bytes = readFrameBytes(frameId) ?: return null
        return try {
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        } catch (_: Exception) {
            null
        }
    }

    internal fun readFrameBytesForRequest(frameId: String): ByteArray? = readFrameBytes(frameId)

    private fun readFrameBytes(frameId: String): ByteArray? {
        if (!SAFE_FRAME_ID.matches(frameId)) return null
        return try {
            val encrypted = readAtomic(File(frameDirectory, "$frameId.bin")) ?: return null
            decrypt(encrypted, "frame:$frameId".toByteArray(Charsets.UTF_8))
        } catch (_: Exception) {
            null
        }
    }

    /** Exports a thread as Markdown and LaTeX; image bytes are decrypted in memory for ZIP export. */
    fun export(threadId: String): AiNotesExport {
        val thread = readState { it.threads[threadId] } ?: throw AiNotesException("找不到这篇 AI 笔记")
        val imageMap = linkedMapOf<String, AiExportImage>()
        thread.frames.distinctBy(AiFrame::id).forEach { frame ->
            if (!SAFE_FRAME_ID.matches(frame.id)) return@forEach
            val clear = readFrameBytes(frame.id) ?: return@forEach
            imageMap[frame.id] = AiExportImage("frames/${frame.id}.jpg", frame.mimeType, clear)
        }
        val (markdown, latex) = renderDocuments(thread, imageMap.keys)
        return AiNotesExport(markdown, latex, imageMap.values.toList())
    }

    private fun renderDocuments(thread: AiThread, availableFrameIds: Set<String>): Pair<String, String> {
        val md = StringBuilder()
            .append("# ").append(thread.title).append("\n\n")
            .append("- 视频：").append(thread.bvid).append("\n")
            .append("- 分P CID：").append(thread.cid?.toString() ?: "未指定").append("\n")
            .append("- 更新：").append(formatDate(thread.updatedAtMs)).append("\n\n")
        val tex = StringBuilder()
            .append("\\documentclass[UTF8]{ctexart}\n")
            .append("\\usepackage{amsmath,amssymb,graphicx,float}\n\\usepackage[margin=2.2cm]{geometry}\n")
            .append("\\title{").append(latexEscape(thread.title)).append("}\n")
            .append("\\date{").append(latexEscape(formatDate(thread.updatedAtMs))).append("}\n")
            .append("\\begin{document}\n\\maketitle\n")
            .append("\\noindent 视频：").append(latexEscape(thread.bvid)).append("\\\\\n")
            .append("分P CID：").append(latexEscape(thread.cid?.toString() ?: "未指定")).append("\n\\medskip\n")
        val referenced = mutableSetOf<String>()
        thread.messages.forEach { message ->
            val label = when (message.role) {
                AiRole.USER -> if (message.kind == AiMessageKind.SUMMARY) "总结请求" else "提问"
                AiRole.ASSISTANT -> if (message.kind == AiMessageKind.SUMMARY) "视频总结" else "AI 回答"
            }
            val time = message.timestampMs?.let { " [${formatTime(it)}]" }.orEmpty()
            md.append("## ").append(label).append(time).append("\n\n").append(message.content).append("\n\n")
            tex.append("\\section*{").append(latexEscape(label + time)).append("}\n")
                .append(latexEscapeContent(message.content)).append("\n")
            message.frameIds.distinct().forEach { id ->
                if (!availableFrameIds.contains(id)) return@forEach
                val labelText = message.timestampMs?.let(::formatTime) ?: "截图"
                referenced += id
                appendImageMarkdown(md, id, labelText)
                appendImageLatex(tex, id, labelText)
            }
        }
        val unreferenced = thread.frames.distinctBy(AiFrame::id).filter {
            availableFrameIds.contains(it.id) && it.id !in referenced
        }
        if (unreferenced.isNotEmpty()) {
            md.append("## 保存的画面\n\n")
            tex.append("\\section*{保存的画面}\n")
            unreferenced.forEach { frame ->
                val label = frame.timestampMs?.let(::formatTime) ?: "视频画面"
                appendImageMarkdown(md, frame.id, label)
                appendImageLatex(tex, frame.id, label)
            }
        }
        tex.append("\\end{document}\n")
        return md.toString() to tex.toString()
    }

    private fun appendImageMarkdown(md: StringBuilder, frameId: String, label: String) {
        md.append("![").append(label).append("](frames/").append(frameId).append(".jpg)\n\n")
    }

    private fun appendImageLatex(tex: StringBuilder, frameId: String, label: String) {
        val relativePath = "frames/$frameId.jpg"
        tex.append("\\begin{figure}[H]\\centering\\includegraphics[width=0.9\\linewidth]{")
            .append(latexEscapePath(relativePath)).append("}\\caption{")
            .append(latexEscape(label)).append("}\\end{figure}\n")
    }

    fun usageStatus(): AiUsageStatus = updateState { state ->
        rollUsageMonth(state)
        AiUsageStatus(state.usageMonth, state.usedTokens)
    }

    /** v2.2: 旧 300,000 token 月度上限已废除——计费改由云端积分体系接管。
     *  此处仅保留用量记账（供界面参考），不再做任何本地拦截。 */
    internal fun reserveTokens(estimatedTokens: Int): AiUsageStatus = updateState { state ->
        rollUsageMonth(state)
        val amount = estimatedTokens.coerceAtLeast(1)
        state.usedTokens = (state.usedTokens.toLong() + amount)
            .coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
        AiUsageStatus(state.usageMonth, state.usedTokens)
    }

    /** Never refunds a preflight estimate; only charges a positive difference when provider usage proves it. */
    internal fun reconcileTokens(reservedTokens: Int, actualUncachedTokens: Int?, reservationMonth: String) {
        val actual = actualUncachedTokens?.coerceAtLeast(0) ?: return
        updateState { state ->
            rollUsageMonth(state)
            // A late response cannot move a prior month's reservation into the new month's budget.
            if (state.usageMonth == reservationMonth) {
                state.usedTokens = (state.usedTokens.toLong() + actual.toLong() - reservedTokens.toLong())
                    .coerceAtLeast(0L).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
            }
        }
    }

    private fun writeAutoDocuments(thread: AiThread) {
        try {
            val key = Base64.encodeToString(
                java.security.MessageDigest.getInstance("SHA-256").digest(thread.threadId.toByteArray(Charsets.UTF_8)),
                Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING
            )
            val directory = File(documentDirectory, key).apply {
                if (!exists() && !mkdirs()) throw IOException("Cannot create private note folder")
            }
            val (markdown, latex) = renderDocuments(thread, thread.frames.map(AiFrame::id).toSet())
            writeAtomic(File(directory, "note.md.enc"), encrypt(markdown.toByteArray(Charsets.UTF_8),
                "document:${thread.threadId}:markdown".toByteArray(Charsets.UTF_8)))
            writeAtomic(File(directory, "note.tex.enc"), encrypt(latex.toByteArray(Charsets.UTF_8),
                "document:${thread.threadId}:latex".toByteArray(Charsets.UTF_8)))
        } catch (e: Exception) {
            throw AiNotesException("Markdown/LaTeX 笔记无法自动保存", e)
        }
    }

    private fun threadId(bvid: String, cid: Long?): String {
        val cleanBvid = bvid.trim()
        if (cleanBvid.isEmpty() || cleanBvid.length > 128 || cleanBvid.any { it.isISOControl() }) {
            throw AiNotesException("视频标识无效")
        }
        if (cid != null && cid <= 0) throw AiNotesException("视频分P标识无效")
        return "$cleanBvid:${cid?.toString() ?: "no-cid"}"
    }

    private fun <T> readState(block: (StoreState) -> T): T = synchronized(PROCESS_LOCK) {
        block(readStateLocked())
    }

    private fun <T> updateState(block: (StoreState) -> T): T = synchronized(PROCESS_LOCK) {
        val state = readStateLocked()
        val result = block(state)
        persistLocked(state)
        result
    }

    private fun readStateLocked(): StoreState {
        return try {
            val now = currentUtcMonth()
            val encrypted = readAtomic(stateFile) ?: return StoreState(now)
            val json = JSONObject(String(decrypt(encrypted, STORE_AAD), Charsets.UTF_8))
            val state = StoreState(now)
            val settingsJson = json.optJSONObject("settings")
            if (settingsJson != null) {
                // builtIn 缺省为 false，兼容旧版已有的自定义配置（不会把它们切回内置）。
                val builtIn = settingsJson.optBoolean("builtIn", false)
                state.settings = AiModelSettings(
                    settingsJson.optString("endpoint", AiEndpointPolicy.DEFAULT_ENDPOINT),
                    settingsJson.optString("model", AiEndpointPolicy.DEFAULT_MODEL),
                    settingsJson.optString("apiKey", ""),
                    builtIn
                )
            }
            val threads = json.optJSONArray("threads") ?: JSONArray()
            for (index in 0 until threads.length()) {
                parseThread(threads.optJSONObject(index) ?: continue)?.let { state.threads[it.threadId] = it }
            }
            val usage = json.optJSONObject("usage")
            if (usage != null && usage.optString("month") == now) {
                state.usageMonth = usage.optString("month")
                state.usedTokens = usage.optInt("used", 0).coerceAtLeast(0)
            }
            state
        } catch (e: Exception) {
            throw AiNotesException("AI 笔记数据无法读取，请检查本机存储状态", e)
        }
    }

    private fun persistLocked(state: StoreState) {
        try {
            val json = JSONObject()
            json.put("version", STORE_VERSION)
            json.put("settings", JSONObject().put("endpoint", state.settings.endpoint)
                .put("model", state.settings.model).put("apiKey", state.settings.apiKey)
                .put("builtIn", state.settings.builtIn))
            json.put("threads", JSONArray().also { array ->
                state.threads.values.forEach { array.put(serializeThread(it)) }
            })
            json.put("usage", JSONObject().put("month", state.usageMonth).put("used", state.usedTokens))
            writeAtomic(stateFile, encrypt(json.toString().toByteArray(Charsets.UTF_8), STORE_AAD))
        } catch (e: AiNotesException) {
            throw e
        } catch (e: Exception) {
            throw AiNotesException("AI 笔记无法保存到本机", e)
        }
    }

    private fun serializeThread(thread: AiThread): JSONObject = JSONObject()
        .put("threadId", thread.threadId).put("bvid", thread.bvid)
        .put("cid", thread.cid ?: JSONObject.NULL).put("title", thread.title)
        .put("createdAtMs", thread.createdAtMs).put("updatedAtMs", thread.updatedAtMs)
        .put("subtitleText", thread.subtitleText)
        .put("messages", JSONArray().also { array -> thread.messages.forEach { message ->
            array.put(JSONObject().put("id", message.id).put("role", message.role.name)
                .put("content", message.content).put("createdAtMs", message.createdAtMs)
                .put("timestampMs", message.timestampMs ?: JSONObject.NULL).put("kind", message.kind.name)
                .put("frameIds", JSONArray(message.frameIds)))
        } })
        .put("frames", JSONArray().also { array -> thread.frames.forEach { frame ->
            array.put(JSONObject().put("id", frame.id).put("timestampMs", frame.timestampMs ?: JSONObject.NULL)
                .put("mimeType", frame.mimeType))
        } })

    private fun parseThread(json: JSONObject): AiThread? = try {
        val bvid = json.getString("bvid")
        val cid = if (json.isNull("cid")) null else json.optLong("cid").takeIf { it > 0 }
        val messagesJson = json.optJSONArray("messages") ?: JSONArray()
        val messages = (0 until messagesJson.length()).mapNotNull { index ->
            val item = messagesJson.optJSONObject(index) ?: return@mapNotNull null
            val role = runCatching { AiRole.valueOf(item.optString("role")) }.getOrNull() ?: return@mapNotNull null
            val kind = runCatching { AiMessageKind.valueOf(item.optString("kind")) }.getOrDefault(
                if (role == AiRole.USER) AiMessageKind.QUESTION else AiMessageKind.ANSWER)
            AiChatMessage(role = role, content = item.optString("content"), id = item.optString("id", UUID.randomUUID().toString()),
                createdAtMs = item.optLong("createdAtMs"), timestampMs = if (item.isNull("timestampMs")) null else item.optLong("timestampMs"),
                kind = kind, frameIds = item.optJSONArray("frameIds").toStringList())
        }
        val framesJson = json.optJSONArray("frames") ?: JSONArray()
        val frames = (0 until framesJson.length()).mapNotNull { index ->
            val item = framesJson.optJSONObject(index) ?: return@mapNotNull null
            val id = item.optString("id")
            if (!SAFE_FRAME_ID.matches(id)) return@mapNotNull null
            AiFrame(id, if (item.isNull("timestampMs")) null else item.optLong("timestampMs"), item.optString("mimeType", "image/jpeg"))
        }
        val id = threadId(bvid, cid)
        AiThread(id, bvid, cid, json.optString("title", bvid), json.optLong("createdAtMs"),
            json.optLong("updatedAtMs"), messages, frames, json.optString("subtitleText", ""))
    } catch (_: Exception) {
        null
    }

    private fun JSONArray?.toStringList(): List<String> {
        if (this == null) return emptyList()
        return (0 until length()).mapNotNull { index -> optString(index).takeIf { SAFE_FRAME_ID.matches(it) } }
    }

    private fun encrypt(clear: ByteArray, aad: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key())
        cipher.updateAAD(aad)
        val iv = cipher.iv
        val encrypted = cipher.doFinal(clear)
        return byteArrayOf(iv.size.toByte()) + iv + encrypted
    }

    private fun decrypt(value: ByteArray, aad: ByteArray): ByteArray {
        if (value.size < 1 + GCM_IV_BYTES + GCM_TAG_BYTES) throw IOException("Invalid encrypted record")
        val ivLength = value[0].toInt() and 0xff
        if (ivLength != GCM_IV_BYTES || value.size <= 1 + ivLength + GCM_TAG_BYTES) throw IOException("Invalid encrypted record")
        val iv = value.copyOfRange(1, 1 + ivLength)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, iv))
        cipher.updateAAD(aad)
        return cipher.doFinal(value.copyOfRange(1 + ivLength, value.size))
    }

    private fun key(): SecretKey = synchronized(KEY_LOCK) {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (keyStore.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry)?.secretKey?.let { return@synchronized it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build())
        generator.generateKey()
    }

    private fun currentUtcMonth(): String = SimpleDateFormat("yyyy-MM", Locale.ROOT).apply {
        timeZone = TimeZone.getTimeZone("UTC")
    }.format(Date())

    private fun rollUsageMonth(state: StoreState) {
        val now = currentUtcMonth()
        if (state.usageMonth != now) {
            state.usageMonth = now
            state.usedTokens = 0
        }
    }

    private fun formatDate(time: Long): String = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date(time))
    private fun formatTime(ms: Long): String {
        val totalSeconds = (ms.coerceAtLeast(0) / 1000)
        return "%02d:%02d:%02d".format(Locale.ROOT, totalSeconds / 3600, totalSeconds / 60 % 60, totalSeconds % 60)
    }

    private fun latexEscapeContent(value: String): String {
        val output = StringBuilder(value.length + 16)
        var index = 0
        while (index < value.length) {
            val delimiter = when {
                value.startsWith("$$", index) -> "$$"
                value.startsWith("\\[", index) -> "\\]"
                value.startsWith("\\(", index) -> "\\)"
                value[index] == '$' && (index == 0 || value[index - 1] != '\\') -> "$"
                else -> null
            }
            if (delimiter != null) {
                val opening = if (delimiter == "$$") "$$" else when (delimiter) {
                    "\\]" -> "\\["
                    "\\)" -> "\\("
                    else -> "$"
                }
                val closeIndex = value.indexOf(delimiter, index + opening.length)
                if (closeIndex >= 0) {
                    val end = closeIndex + delimiter.length
                    val formula = value.substring(index + opening.length, closeIndex)
                    if (AiLatexMath.isSafe(formula)) output.append(value, index, end)
                    else output.append(latexEscape(value.substring(index, end)))
                    index = end
                    continue
                }
            }
            output.append(latexEscape(value[index].toString()))
            index++
        }
        return output.toString()
    }

    private fun latexEscape(value: String): String = buildString(value.length + 16) {
        value.forEach { char -> append(when (char) {
            '\\' -> "\\textbackslash{}"
            '{' -> "\\{"; '}' -> "\\}"
            '$' -> "\\$"; '&' -> "\\&"; '%' -> "\\%"; '#' -> "\\#"; '_' -> "\\_"
            '~' -> "\\textasciitilde{}"; '^' -> "\\textasciicircum{}"
            '\n' -> "\\\\\n"
            else -> char.toString()
        }) }
    }
    private fun latexEscapePath(value: String): String = value.replace("_", "\\_").replace("%", "\\%")

    private fun readAtomic(file: File): ByteArray? = try {
        val atomic = AtomicFile(file)
        atomic.openRead().use { it.readBytes() }
    } catch (e: FileNotFoundException) {
        if (file.exists() || File(file.path + ".bak").exists() || File(file.path + ".new").exists()) throw e
        null
    }

    private fun writeAtomic(file: File, bytes: ByteArray) {
        val atomic = AtomicFile(file)
        var output: java.io.FileOutputStream? = null
        try {
            output = atomic.startWrite()
            output.write(bytes)
            atomic.finishWrite(output)
        } catch (e: Exception) {
            if (output != null) atomic.failWrite(output)
            throw e
        }
    }

    private data class StoreState(
        var usageMonth: String,
        var usedTokens: Int = 0,
        var settings: AiModelSettings = AiModelSettings(),
        val threads: LinkedHashMap<String, AiThread> = linkedMapOf()
    )

    companion object {
        private val PROCESS_LOCK = Any()
        private val KEY_LOCK = Any()
        private const val KEY_ALIAS = "bililite_ai_notes_aes_gcm_v1"
        private const val STORE_VERSION = 1
        private const val GCM_IV_BYTES = 12
        private const val GCM_TAG_BYTES = 16
        private const val MAX_FRAME_BYTES = 8 * 1024 * 1024
        private const val MAX_FRAME_PIXELS = 16_000_000L
        private val STORE_AAD = "com.bililite.ainotes/store/v1".toByteArray(Charsets.UTF_8)
        private val SAFE_FRAME_ID = Regex("^[a-f0-9]{32}$")
    }
}

internal object AiLatexMath {
    private val allowedCommands = """
        frac dfrac tfrac sqrt text mathrm mathbf mathit mathbb mathcal operatorname
        alpha beta gamma delta epsilon varepsilon zeta eta theta vartheta iota kappa lambda
        mu nu xi pi varpi rho sigma tau upsilon phi varphi chi psi omega
        Gamma Delta Theta Lambda Xi Pi Sigma Upsilon Phi Psi Omega
        sum prod int iint oint lim log ln exp sin cos tan cot sec csc min max
        times cdot div pm mp le leq ge geq ne neq approx sim simeq equiv propto
        in notin subset subseteq supset supseteq cup cap emptyset forall exists neg
        to mapsto rightarrow leftarrow leftrightarrow Rightarrow Leftarrow Leftrightarrow
        infty partial nabla cdots ldots vdots ddots lvert rvert lVert rVert langle rangle
        left right big Big bigg Bigg bigl bigr Bigl Bigr biggl biggr Biggl Biggr
        overline underline hat widehat bar vec dot ddot tilde widetilde quad qquad
    """.trim().split(Regex("\\s+")).toSet()

    fun isSafe(formula: String): Boolean {
        if (formula.isBlank() || formula.length > 6_000 || "^^" in formula) return false
        var depth = 0
        var index = 0
        while (index < formula.length) {
            when (val c = formula[index++]) {
                '{' -> if (++depth > 64) return false
                '}' -> if (--depth < 0) return false
                '\\' -> {
                    val start = index
                    while (index < formula.length && formula[index] in 'A'..'z' &&
                        formula[index].isLetter()) index++
                    if (index > start) {
                        if (formula.substring(start, index) !in allowedCommands) return false
                    } else if (index >= formula.length || formula[index++] !in ",;:! {}|_%#&$") {
                        return false
                    }
                }
                else -> if (c !in 'A'..'Z' && c !in 'a'..'z' && c !in '0'..'9' &&
                    c !in " +-*/=<>.,:;()[]|_^'?!\n\t\r") return false
            }
        }
        return depth == 0
    }
}

internal object AiTokenAccounting {
    /** v2.2: 旧 300,000 token 月度上限已废除（计费以云端积分为准），保留常量仅为兼容字段。 */
    const val MONTHLY_LIMIT = Int.MAX_VALUE
    // v2.9.0: 输出预算（max_tokens）已彻底废除——思考多长、正文多长由模型自己决定，
    // 这里只保留一个用于本地「预留额度」的保守估算值，不会发给模型。
    const val OUTPUT_ESTIMATE_TOKENS = 4_096

    /** Conservative preflight: reserve one token per UTF-8 request byte plus a nominal output estimate. */
    fun reserveEstimate(requestBytes: Int, maxOutputTokens: Int = OUTPUT_ESTIMATE_TOKENS): Int {
        val bytes = requestBytes.coerceAtLeast(0)
        return (bytes.toLong() + maxOutputTokens.coerceAtLeast(0).toLong())
            .coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
    }

    /** null means provider usage is absent/incomplete; cache is excluded only when explicitly reported. */
    fun uncachedUsage(promptTokens: Int?, completionTokens: Int?, cachedPromptTokens: Int?): Int? {
        if (promptTokens == null || completionTokens == null || promptTokens < 0 || completionTokens < 0) return null
        val prompt = promptTokens.toLong()
        val cached = cachedPromptTokens?.takeIf { it in 0..promptTokens }?.toLong() ?: 0L
        return (prompt - cached + completionTokens.toLong()).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
    }
}

/** Endpoint validation is shared by settings UI and the network client. */
internal object AiEndpointPolicy {
    const val DEFAULT_ENDPOINT = "https://api.tokenfree.dev/v1"
    const val DEFAULT_MODEL = "gpt-6.2-sol"

    // Bundled "out of the box" service. Presented to users as "内置 AI · ChatGPT 6.2 sol".
    const val BUILTIN_ENDPOINT = "https://api.tokenfree.dev/v1"
    const val BUILTIN_MODEL = "gpt-6.2-sol"
    const val BUILTIN_LABEL = "ChatGPT 6.2 sol"
    // v1.2.0 fix: 删除客户端硬编码 API Key。内置 AI 改走后端 /api/ai/chat（Key 只在云端）。
    // 这里仅保留一个兼容空值，旧代码读取到空串会走「请在设置中自填」或后端通道。
    val BUILTIN_KEY: String get() = ""

    // v0.6.7: 视频总结专用 AI（agnes 视觉模型，支持抽帧+字幕）。"问此刻"仍用上面的内置/自定义配置。
    const val SUMMARY_ENDPOINT = "https://api.agnes-ai.cn/v1"
    const val SUMMARY_MODEL = "agnes-3.0-flash"
    const val SUMMARY_LABEL = "Agnes 3.0 Flash"
    // v1.2.0 fix: 删除硬编码总结 Key，改走后端 feature=summary
    val SUMMARY_KEY: String get() = ""

    // v0.6.8: 真正语音识别(ASR)——小米 MiMo V2.5 ASR，OpenAI 兼容 input_audio。
    // 用于给无字幕视频生成字幕（读音频，不是读画面）。已实测 key 可用。
    const val ASR_LABEL = "小米 MiMo V2.5 ASR"
    const val DEFAULT_ASR_ENDPOINT = "https://api.xiaomimimo.com/v1"
    const val DEFAULT_ASR_MODEL = "mimo-v2.5-asr"
    // v2.3 feat: ASR 用户可自定义（端点/模型/Key）——此前是硬编码常量没法改。
    // 未配置时走内置后端（Key 在云端，计积分）；配置了 Key 就直连用户自己的 ASR 服务。
    @Volatile var ASR_ENDPOINT: String = DEFAULT_ASR_ENDPOINT
        private set
    @Volatile var ASR_MODEL: String = DEFAULT_ASR_MODEL
        private set
    @Volatile var ASR_KEY: String = ""
        private set

    fun loadAsr(ctx: android.content.Context) {
        val sp = ctx.getSharedPreferences("asr_cfg", 0)
        ASR_ENDPOINT = sp.getString("endpoint", DEFAULT_ASR_ENDPOINT)?.takeIf { it.isNotBlank() } ?: DEFAULT_ASR_ENDPOINT
        ASR_MODEL = sp.getString("model", DEFAULT_ASR_MODEL)?.takeIf { it.isNotBlank() } ?: DEFAULT_ASR_MODEL
        ASR_KEY = sp.getString("key", "") ?: ""
    }

    fun saveAsr(ctx: android.content.Context, endpoint: String, model: String, key: String) {
        val ep = endpoint.trim().trimEnd('/').ifBlank { DEFAULT_ASR_ENDPOINT }
        val md = model.trim().ifBlank { DEFAULT_ASR_MODEL }
        val k = key.trim()
        ctx.getSharedPreferences("asr_cfg", 0).edit()
            .putString("endpoint", ep).putString("model", md).putString("key", k).apply()
        ASR_ENDPOINT = ep; ASR_MODEL = md; ASR_KEY = k
    }

    fun normalizeAndValidate(endpoint: String): String {
        val raw = endpoint.trim().trimEnd('/')
        val uri = runCatching { java.net.URI(raw) }.getOrNull()
        if (uri == null || !uri.isAbsolute || !uri.scheme.equals("https", ignoreCase = true) ||
            uri.host.isNullOrBlank() || uri.rawUserInfo != null || uri.rawFragment != null || uri.rawQuery != null ||
            uri.port == 0 || uri.port > 65535) {
            throw AiNotesException("API 地址必须是有效的 HTTPS 地址，不能包含账号、查询参数或片段")
        }
        return raw
    }

    /** v2.4: 拉取 OpenAI 兼容端点的模型列表（GET {endpoint}/models），供自定义 AI 配置选择。
     *  endpoint 传基础地址（.../v1）；若已带 /models 则原样使用。仅允许 HTTPS。 */
    suspend fun fetchModels(endpoint: String, apiKey: String): List<String> =
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            val base = normalizeAndValidate(endpoint).trimEnd('/')
            val urlStr = if (base.endsWith("/models")) base else "$base/models"
            val conn = (java.net.URL(urlStr).openConnection() as? java.net.HttpURLConnection)
                ?: throw AiNotesException("API 地址无效")
            if (conn !is javax.net.ssl.HttpsURLConnection) {
                conn.disconnect()
                throw AiNotesException("仅允许 HTTPS API 地址")
            }
            conn.requestMethod = "GET"
            conn.connectTimeout = 12_000
            conn.readTimeout = 20_000
            conn.setRequestProperty("Accept", "application/json")
            if (apiKey.isNotBlank()) conn.setRequestProperty("Authorization", "Bearer $apiKey")
            try {
                val status = conn.responseCode
                if (status !in 200..299) throw AiNotesException("获取模型失败（HTTP $status）")
                val text = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                val json = runCatching { org.json.JSONObject(text) }.getOrNull()
                    ?: throw AiNotesException("模型列表不是有效 JSON")
                val arr = json.optJSONArray("data") ?: json.optJSONArray("models") ?: org.json.JSONArray()
                val out = ArrayList<String>()
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i)
                    val id = (if (o != null) o.optString("id", "") else arr.optString(i, "")).trim()
                    if (id.isNotBlank() && !out.contains(id)) out.add(id)
                }
                out.sorted()
            } finally {
                conn.disconnect()
            }
        }
}
