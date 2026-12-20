package com.bililite.ainotes

import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL

/** Provider usage details are nullable when a compatible API does not report them. */
data class AiRequestUsage(
    val reservedTokens: Int,
    val promptTokens: Int?,
    val completionTokens: Int?,
    val cachedPromptTokens: Int?,
    val uncachedTokens: Int?
)

data class AiSendResult(
    val reply: String,
    val thread: AiThread,
    val usage: AiUsageStatus,
    val requestUsage: AiRequestUsage,
    /** 流式读取中途断开：内容已保存，但不完整。 */
    val truncated: Boolean = false
)

/** v1.0.0: 流式结果。文本在读取过程中已通过 onDelta 增量回调，这里保留完整副本用于落库。 */
private data class StreamOutcome(
    val text: String,
    val usage: JSONObject?,
    /** 读取中途断开，text 只是已完成的部分。 */
    val truncated: Boolean = false
)

/** 服务端明确拒绝 stream 参数（400/422）时抛出，上层退回一次性请求。 */
private class StreamUnsupported : Exception()

/**
 * OpenAI-compatible HTTPS client. There are no redirects, retries, response-body error echoes,
 * request logging, or key persistence outside AiNotesStore's AndroidKeyStore-encrypted file.
 */
class AiClient(private val store: AiNotesStore) {    suspend fun send(
        bvid: String,
        cid: Long?,
        title: String,
        prompt: String,
        mode: AiRequestMode,
        positionMs: Long? = null,
        subtitleText: String? = null,
        frameId: String? = null,
        sendFrame: Boolean = false,
        extraFrameBytes: List<ByteArray> = emptyList(),
        // v0.9.0: 总结的画面分批（每批 <= 4 张，agnes 单请求上限），多批时先逐批做画面观察
        frameBatches: List<List<ByteArray>> = emptyList(),
        // v0.9.0: 阶段回调，用于 UI 显示「分析画面 2/3」这类进度
        onStage: (String) -> Unit = {},
        // v2.9.0: 思考增量回调。推理模型的 reasoning_content 像正文一样逐字到达，
        // 界面先原样显示，正文一开始就把这段折叠起来（用户可再展开）。
        onThinking: (String) -> Unit = {},
        // v1.0.0: 流式增量回调。总结/问答不再等整段返回，模型每吐一段就回调一次，
        // 界面可以边生成边显示，用户看到的是"正在写"，而不是一个空转的圈。
        onDelta: (String) -> Unit = {},
        // v2.1.1 fix: 多分P后缀（如 "-P2"），单分P为空串——TXT 名保持纯 BV 号且不串分P
        partLabel: String = ""
    ): AiSendResult = withContext(Dispatchers.IO) {
        // v2.0 fix: 游客模式禁用全部 AI 功能。自定义 API 同样拦截，避免绕过账号身份与用量统计。
        val prefsCtx = store.applicationContextCompat
        if (com.bililite.core.LoginSession.isGuest(prefsCtx) &&
            !com.bililite.core.LoginSession.isLoggedIn(prefsCtx)
        ) {
            throw AiNotesException("游客模式无法使用 AI 功能，请先登录 B 站账号。")
        }
        val settings = store.settings()
        if (settings.builtIn) {
            val authedCtx = store.applicationContextCompat
            if (!com.bililite.core.BackendApi.isAuthed(authedCtx)) {
                // v3.2.0 fix：token 被清掉后这里原来直接报「暂无服务授权」，用户只能重装或重登。
                // 先用本地 mid 自动重注册一次，成功就继续用内置 AI。
                val ok = runCatching { com.bililite.core.BackendApi.ensureRegistered(authedCtx) }
                    .getOrDefault(false)
                if (!ok) {
                    throw AiNotesException("内置 AI 暂无服务授权。可在 AI 设置中选择自定义服务。")
                }
            }
            sendViaBackend(bvid, cid, title, prompt, mode, positionMs, subtitleText,
                frameId, sendFrame, extraFrameBytes, frameBatches, onStage, onThinking, onDelta, partLabel)
        } else {
            sendBlocking(bvid, cid, title, prompt, mode, positionMs, subtitleText, frameId, sendFrame,
                extraFrameBytes, frameBatches, onStage, onThinking, onDelta)
        }
    }

    /** v1.2.0: 后端代理通道。总结/问答/追问统一走 /api/ai/chat，模型可由用户在对话页选择。 */
    private suspend fun sendViaBackend(
        bvid: String, cid: Long?, title: String, prompt: String, mode: AiRequestMode,
        positionMs: Long?, subtitleText: String?, frameId: String?, sendFrame: Boolean,
        extraFrameBytes: List<ByteArray>, frameBatches: List<List<ByteArray>>,
        onStage: (String) -> Unit, onThinking: (String) -> Unit, onDelta: (String) -> Unit,
        partLabel: String = ""
    ): AiSendResult {
        val ctx = store.applicationContextCompat
        val isSummary = mode == AiRequestMode.SUMMARY
        val feature = when (mode) {
            AiRequestMode.SUMMARY -> "summary"
            AiRequestMode.ASK -> "ask"
            AiRequestMode.FOLLOW_UP -> "ask"
        }
        if (prompt.length > MAX_PROMPT_CHARS) throw AiNotesException("问题内容过长，请缩短后重试")
        if (subtitleText != null && subtitleText.length > MAX_SUBTITLE_CHARS) throw AiNotesException("字幕内容过长，请缩短后重试")
        val normalizedPrompt = when {
            prompt.isNotBlank() -> prompt.trim()
            isSummary -> "整理本视频的学习笔记：主旨、分节要点、关键结论与可复习清单。"
            else -> throw AiNotesException("请输入要提问的内容")
        }
        val existing = store.loadThread(bvid, cid)
        val savedSubtitles = subtitleText?.takeIf { it.isNotBlank() } ?: existing?.subtitleText.orEmpty()
        val timestamp = positionMs?.coerceAtLeast(0L)
        val currentFrame = if (sendFrame && !frameId.isNullOrBlank()) {
            val candidate = existing?.frames?.firstOrNull { it.id == frameId }
            val bytes = candidate?.let { store.readFrameBytesForRequest(it.id) }
            if (candidate != null && bytes != null) candidate to bytes else null
        } else null

        // 画面分批：后端同样支持把观察结果作为文字并入讲稿，避免重复传图
        var visualNotes = ""
        val batches = if (isSummary) frameBatches.filter { it.isNotEmpty() } else emptyList()
        if (batches.size > 1) {
            val notes = mutableListOf<String>()
            batches.forEachIndexed { index, batch ->
                onStage("分析画面 ${index + 1}/${batches.size}")
                // v3.2.0 fix：某一批画面观察失败不该让整次总结失败——字幕还在，能写多少写多少。
                runCatching { observeFramesViaBackend(title, batch) }.getOrNull()
                    ?.takeIf { it.isNotBlank() }?.let { notes += it }
            }
            visualNotes = notes.joinToString("\n")
            if (visualNotes.isBlank() && subtitleText.isNullOrBlank()) {
                throw AiNotesException("模型未返回画面记录。请补充字幕或更换支持图片的模型。")
            }
        }
        // v3.5.3 fix: 只有用户明确勾选「发送本次截图」才把截图关联到本轮消息，
        // 否则不带上历史 captureId，避免没勾选也显示/引用旧截图。
        val frameIds = if (isSummary || !sendFrame) emptyList()
                       else listOfNotNull(frameId?.takeIf { existing?.frames?.any { f -> f.id == it } == true })
        val userMessage = AiChatMessage(
            role = AiRole.USER, content = normalizedPrompt, timestampMs = timestamp,
            kind = if (isSummary) AiMessageKind.SUMMARY else AiMessageKind.QUESTION,
            frameIds = frameIds
        )
        val frameBytes = if (isSummary) {
            if (batches.size > 1) emptyList() else batches.firstOrNull() ?: extraFrameBytes
        } else listOfNotNull(currentFrame?.second) + extraFrameBytes
        val outbound = buildMessages(existing, title, subtitleText.orEmpty(), userMessage, mode, timestamp,
            frameBytes, visualNotes)
        val messages = org.json.JSONArray()
        outbound.forEach { messages.put(it) }
        // v1.2.0 feat: 用户在该场景选择过模型则用选择值，否则 null 让后端用默认模型
        val modelId = com.bililite.core.ModelChoice.selected(ctx, feature)
        if (visualNotes.isNotBlank()) onStage("汇总要点")
        // v2.1 feat: 云端记忆 —— 总结先问 Workers，有现成总结就直接显示，不再生成
        // v2.1.1 fix: 多分P带 -P{n} 后缀（TXT 名=summary-video-BVxxx-P2），单分P保持纯 BV 号
        val cacheKey = if (isSummary && bvid.isNotBlank()) bvid + partLabel else null
        val cachedHit: String? = if (cacheKey != null) {
            val hit = com.bililite.core.BackendApi.cacheGet(ctx, "summary", cacheKey)
            if (!hit.isNullOrBlank()) {
                onStage("已命中云端记忆")
                onDelta(hit.trim())
                hit.trim()
            } else null
        } else null
        val reply: String = if (cachedHit != null) {
            cachedHit
        } else {
            // v2.9.0: 不再给输出设 max_tokens 上限。
            // 推理模型思考多长就写多长，花多少 token 就扣多少积分（余额可以为负）；
            // 设预算只会换来「思考把额度吃光、正文一个字没有」。
            // v2.5.0: 优先走流式（后端 SSE 透传 → 逐字显示）；后端不支持流式(400/422)则自动降级为一次性。
            // v3.5.1 fix：这里曾经又加回 max_tokens=8192（「避免上游默认掐断」），
            // 与「不要思考预算」相反，还会让推理模型在思考阶段被截断、正文为空；
            // 后端 /api/ai/chat 现在也会剥离 params 里的 max_tokens，两边行为对齐：一律不设预算。
            val genParams: org.json.JSONObject? = null
            val gen: String = try {
                // v3.5.1：推理模型偶尔把额度全花在思考上、正文一个字没有。
                // 先清掉该场景的模型选择，用后端默认模型自动重试一次，
                // 把「生成失败」拦在用户看到之前。两次都只有思考才提示换模型。
                var retryModel = modelId
                var retried = false
                var result: String? = null
                while (result == null) {
                    try {
                        result = com.bililite.core.BackendApi.aiChatStream(
                            ctx, feature, messages, retryModel, genParams, cacheKey,
                            onThinking = onThinking, onDelta = onDelta
                        ).trim().takeIf { it.isNotEmpty() }
                            ?: throw AiNotesException(NO_TEXT_HINT)
                    } catch (_: com.bililite.core.BackendApi.ThinkingOnly) {
                        if (!retried && retryModel != null) {
                            retried = true
                            retryModel = null
                            com.bililite.core.ModelChoice.save(ctx, feature, null)
                            onStage("模型只输出了思考，已自动换默认模型重试")
                            continue
                        }
                        throw AiNotesException(THINKING_ONLY_HINT)
                    }
                }
                result ?: throw AiNotesException(NO_TEXT_HINT)
            } catch (_: com.bililite.core.BackendApi.StreamUnsupported) {
                // 后端明确不支持流式：退回原来的整段同步请求，行为与旧版一致。
                val resp = com.bililite.core.BackendApi.aiChat(ctx, feature, messages, modelId, genParams, cacheKey)
                val text = com.bililite.core.BackendApi.extractText(resp).trim()
                if (text.isEmpty()) {
                    // 非流式响应同样可能只有 reasoning_content
                    val r = resp.optJSONArray("choices")?.optJSONObject(0)
                        ?.optJSONObject("message")?.optString("reasoning_content").orEmpty()
                    if (r.isNotBlank()) {
                        onThinking(r)
                        throw AiNotesException(THINKING_ONLY_HINT)
                    }
                    throw AiNotesException(NO_TEXT_HINT)
                }
                onDelta(text)
                text
            } catch (_: com.bililite.core.BackendApi.ThinkingOnly) {
                throw AiNotesException(THINKING_ONLY_HINT)
            }
            if (gen.isEmpty()) throw AiNotesException(NO_TEXT_HINT)
            // v2.1 feat: 生成成功写入云端记忆（服务端也会随 cacheKey 自动存一份，双保险）
            if (cacheKey != null) {
                try { com.bililite.core.BackendApi.cachePut(ctx, "summary", cacheKey, gen) } catch (_: Exception) {}
            }
            gen
        }
        val assistantMessage = AiChatMessage(
            role = AiRole.ASSISTANT, content = reply, timestampMs = timestamp,
            kind = if (isSummary) AiMessageKind.SUMMARY else AiMessageKind.ANSWER, frameIds = emptyList()
        )
        val thread = store.appendExchange(bvid, cid, title, userMessage, assistantMessage, savedSubtitles)
        return AiSendResult(
            reply = reply, thread = thread, usage = store.usageStatus(),
            requestUsage = AiRequestUsage(0, null, null, null, null), truncated = false
        )
    }

    /** 后端版画面观察：把帧以多模态消息发到 /api/ai/chat 的 summary 场景。 */
    private suspend fun observeFramesViaBackend(title: String, frames: List<ByteArray>): String {
        val ctx = store.applicationContextCompat
        val system = "你是视频画面记录员。只客观描述画面中可见的内容：场景、板书、公式、代码、PPT 条目等，不评价。"
        val parts = JSONArray().put(JSONObject().put("type", "text").put("text",
            "《" + title.take(120) + "》按顺序用 3-5 条短句记录画面内容，120 字以内。"))
        frames.take(4).forEach { bytes ->
            val data = "data:image/jpeg;base64," + Base64.encodeToString(bytes, Base64.NO_WRAP)
            parts.put(JSONObject().put("type", "image_url").put("image_url", JSONObject().put("url", data).put("detail", "low")))
        }
        val messages = JSONArray()
            .put(JSONObject().put("role", "system").put("content", system))
            .put(JSONObject().put("role", "user").put("content", parts))
        val modelId = com.bililite.core.ModelChoice.selected(ctx, "summary")
        val resp = com.bililite.core.BackendApi.aiChat(ctx, "summary", messages, modelId)
        return com.bililite.core.BackendApi.extractText(resp)
    }

    private fun sendBlocking(
        bvid: String,
        cid: Long?,
        title: String,
        prompt: String,
        mode: AiRequestMode,
        positionMs: Long?,
        subtitleText: String?,
        frameId: String?,
        sendFrame: Boolean,
        extraFrameBytes: List<ByteArray>,
        frameBatches: List<List<ByteArray>>,
        onStage: (String) -> Unit,
        onThinking: (String) -> Unit,
        onDelta: (String) -> Unit
    ): AiSendResult {
        val settings = store.settings()
        val isSummary = mode == AiRequestMode.SUMMARY
        val apiKey = settings.apiKey
        if (apiKey.isBlank()) throw AiNotesException("请先在 AI 设置中配置自己的 API Key")
        val endpoint = AiEndpointPolicy.normalizeAndValidate(settings.endpoint)
        val model = settings.model.trim().takeIf { it.isNotEmpty() }
            ?: throw AiNotesException("请先配置模型名称")
        if (prompt.length > MAX_PROMPT_CHARS) throw AiNotesException("问题内容过长，请缩短后重试")
        if (subtitleText != null && subtitleText.length > MAX_SUBTITLE_CHARS) throw AiNotesException("字幕内容过长，请缩短后重试")
        val normalizedPrompt = when {
            prompt.isNotBlank() -> prompt.trim()
            mode == AiRequestMode.SUMMARY -> "整理本视频的学习笔记：主旨、分节要点、关键结论与可复习清单。"
            else -> throw AiNotesException("请输入要提问的内容")
        }
        val existing = store.loadThread(bvid, cid)
        val savedSubtitles = subtitleText?.takeIf { it.isNotBlank() } ?: existing?.subtitleText.orEmpty()
        val timestamp = positionMs?.coerceAtLeast(0L)
        val currentFrame = if (sendFrame && !frameId.isNullOrBlank()) {
            val candidate = existing?.frames?.firstOrNull { it.id == frameId }
                ?: throw AiNotesException("找不到要分析的视频画面")
            val frameBytes = store.readFrameBytesForRequest(candidate.id)
                ?: throw AiNotesException("无法读取要分析的视频画面")
            candidate to frameBytes
        } else null
        // v0.9.0: 画面批次整理。agnes 单请求最多 4 图，长视频只看 4 帧必然漏内容，
        // 因此准确档会分 3 批（12 帧）先逐批做「画面观察」，再把观察记录并入总结。
        val batches = when {
            !isSummary -> emptyList()
            frameBatches.isNotEmpty() -> frameBatches.filter { it.isNotEmpty() }
            extraFrameBytes.isNotEmpty() -> listOf(extraFrameBytes)
            else -> emptyList()
        }
        var visualNotes = ""
        if (batches.size > 1) {
            val notes = mutableListOf<String>()
            batches.forEachIndexed { index, batch ->
                onStage("分析画面 ${index + 1}/${batches.size}")
                // v3.2.0 fix：单批画面失败不拖垮整次总结（字幕或其余批次仍可用）。
                runCatching { observeFrames(endpoint, model, apiKey, title, batch, index + 1, batches.size) }
                    .getOrNull()?.takeIf { it.isNotBlank() }?.let { notes += it }
            }
            visualNotes = notes.joinToString("\n")
            if (visualNotes.isBlank() && subtitleText.isNullOrBlank()) {
                throw AiNotesException("模型未返回画面记录。请补充字幕或更换支持图片的模型。")
            }
        }
        // 单批（快速档）直接把图交给总结模型；多批时图已转成观察记录，不再重复发送
        val extraFrames = if (isSummary) {
            if (batches.size > 1) emptyList() else batches.firstOrNull().orEmpty()
        } else emptyList()
        val userMessage = AiChatMessage(
            role = AiRole.USER,
            content = normalizedPrompt,
            timestampMs = timestamp,
            kind = if (mode == AiRequestMode.SUMMARY) AiMessageKind.SUMMARY else AiMessageKind.QUESTION,
            // v1.2.0 fix: SUMMARY 消息不关联 frameIds（抽帧不落盘，关联后 UI 渲染空占位）
            frameIds = if (mode == AiRequestMode.SUMMARY || !sendFrame) emptyList()
                       else listOfNotNull(frameId?.takeIf { existing?.frames?.any { f -> f.id == it } == true })
        )
        val allFrameBytes = listOfNotNull(currentFrame?.second) + extraFrames
        if (visualNotes.isNotBlank()) onStage("汇总要点")
        val outbound = buildMessages(existing, title, subtitleText.orEmpty(), userMessage, mode, timestamp,
            allFrameBytes, visualNotes)
        val jsonMessages = JSONArray()
        outbound.forEach { message -> jsonMessages.put(message) }
        // v2.9.0: 不设 max_tokens。思考/正文的长度由模型自己决定，客户端只负责展示与计费，
        // 不再用「输出预算」把推理模型掐断在思考阶段。
        val body = JSONObject()
            .put("model", model)
            .put("messages", jsonMessages)
            .put("stream", true)
            // 让服务端在流末尾补一条 usage；不支持的实现会忽略这个字段，不影响正文输出。
            .put("stream_options", JSONObject().put("include_usage", true))
            .toString()
            .toByteArray(Charsets.UTF_8)
        // v0.6.9 fix: body 里已经包含 base64 后的帧数据（见 buildMessages），
        // 再加一遍 allFrameBytes 会重复计算、把 6 帧算两次导致误报"内容过大"。
        val requestBytes = body.size
        if (requestBytes > MAX_REQUEST_BYTES) throw AiNotesException("AI 请求内容过大，请减少字幕或截图尺寸")
        val estimate = AiTokenAccounting.reserveEstimate(requestBytes, AiTokenAccounting.OUTPUT_ESTIMATE_TOKENS)
        val reservation = store.reserveTokens(estimate)

        val streamed = try {
            postStream(endpoint, apiKey, body, onThinking, onDelta)
        } catch (_: StreamUnsupported) {
            // 少数兼容层不认 stream 字段（直接 400）：退回一次性请求，功能不受影响，
            // 只是没有逐字效果。此时把整段文本一次性推给界面，避免"永远停在思考中"。
            val fallbackBody = JSONObject(String(body, Charsets.UTF_8))
                .put("stream", false)
                .apply { remove("stream_options") }
                .toString().toByteArray(Charsets.UTF_8)
            val completion = post(endpoint, apiKey, fallbackBody)
            val text = extractReply(completion).orEmpty()
            if (text.isNotBlank()) onDelta(text)
            StreamOutcome(text, completion.optJSONObject("usage"))
        } catch (e: AiNotesException) {
            // Reservation remains charged on failures after request preparation; this avoids undercounting
            // when the server may have received the request but the response was lost.
            throw e
        } catch (_: com.bililite.core.BackendApi.ThinkingOnly) {
            throw AiNotesException(THINKING_ONLY_HINT)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            throw AiNotesException("连接 AI 服务失败，请检查网络和 HTTPS API 地址")
        }
        val usageJson = streamed.usage
        val promptTokens = usageJson?.optIntOrNull("prompt_tokens") ?: usageJson?.optIntOrNull("input_tokens")
        val completionTokens = usageJson?.optIntOrNull("completion_tokens") ?: usageJson?.optIntOrNull("output_tokens")
        val details = usageJson?.optJSONObject("prompt_tokens_details")
            ?: usageJson?.optJSONObject("input_tokens_details")
        val cachedTokens = details?.optIntOrNull("cached_tokens")
            ?: usageJson?.optIntOrNull("cached_tokens")
        val actual = AiTokenAccounting.uncachedUsage(promptTokens, completionTokens, cachedTokens)
        store.reconcileTokens(estimate, actual, reservation.month)
        val reply = streamed.text.trim().replace(apiKey, "[API Key 已隐藏]")
            .takeIf { it.isNotEmpty() }
            ?: throw AiNotesException(NO_TEXT_HINT)

        val assistantMessage = AiChatMessage(
            role = AiRole.ASSISTANT,
            content = reply,
            timestampMs = timestamp,
            kind = if (mode == AiRequestMode.SUMMARY) AiMessageKind.SUMMARY else AiMessageKind.ANSWER,
            frameIds = emptyList()
        )
        val thread = store.appendExchange(bvid, cid, title, userMessage, assistantMessage, savedSubtitles)
        return AiSendResult(
            reply = reply,
            thread = thread,
            usage = store.usageStatus(),
            requestUsage = AiRequestUsage(estimate, promptTokens, completionTokens, cachedTokens, actual),
            truncated = streamed.truncated
        )
    }

    private fun buildMessages(
        existing: AiThread?,
        title: String,
        subtitles: String,
        current: AiChatMessage,
        mode: AiRequestMode,
        timestampMs: Long?,
        frameBytesList: List<ByteArray>,
        visualNotes: String = ""
    ): List<JSONObject> {
        // v0.9.0: 提示词重写。
        // 旧版把「你是 BiliLite 内的助理」「不要声称看过画面」「用户提供的字幕」写进上下文，
        // 模型很容易在正文里回一句「根据你提供的字幕/图片」——这就是穿帮的来源。
        // 现在改为编辑视角，并显式禁止元话语，材料也改成中性命名（讲稿 / 画面记录）。
        val systemText = buildString {
            append("你是一位资深课程编辑，擅长把长视频整理成可以直接复习的学习笔记。\n")
            append("写作规则：\n")
            append("1. 直接陈述内容本身。不要提及材料来源、图片、截图、字幕、上下文、提示词、模型或你的身份，")
            append("也不要出现「根据提供的」「从材料看」这类表述。\n")
            append("2. 只写材料支持的事实。材料没有覆盖的部分直接略过，不要猜测，也不要说明自己看不到什么。\n")
            append("3. 总结用 Markdown：二级标题分节，要点用列表，关键概念加粗，适合对比的内容用表格。\n")
            append("4. 公式一律用 LaTeX：行内 \$...\$，独立成行 \$\$...\$\$。不要用括号或纯文本拼凑公式。\n")
            append("5. 中文输出，信息密度高，不写空话套话。\n")
            append("\n视频标题：").append(title.take(300))
            existing?.bvid?.let { append("\n视频 BVID：").append(it) }
            existing?.cid?.let { append("\n视频 CID：").append(it) }
            if (subtitles.isNotBlank()) append("\n\n讲稿：\n").append(subtitles)
            if (visualNotes.isNotBlank()) append("\n\n画面记录：\n").append(visualNotes)
        }
        val result = mutableListOf(JSONObject().put("role", "system").put("content", systemText))
        val past = existing?.messages.orEmpty()
        val recent = past.takeLast(6)
        val summary = past.lastOrNull { it.role == AiRole.ASSISTANT && it.kind == AiMessageKind.SUMMARY }
        val history = when (mode) {
            AiRequestMode.SUMMARY -> emptyList()
            AiRequestMode.ASK -> listOfNotNull(summary)
            AiRequestMode.FOLLOW_UP -> (listOfNotNull(summary) + recent).distinctBy { it.id }
        }
        history.forEach { item ->
            val context = buildString {
                if (item.timestampMs != null) append("[视频时间 ").append(formatTime(item.timestampMs)).append("] ")
                // v0.9.0: 不再把「截图是否发送」这类元信息写进上下文，避免模型复述穿帮

                append(item.content)
            }
            result += JSONObject().put("role", if (item.role == AiRole.USER) "user" else "assistant").put("content", context)
        }
        val currentText = buildString {
            if (timestampMs != null) append("[").append(formatTime(timestampMs)).append("] ")
            append(current.content)
        }
        if (frameBytesList.isEmpty()) {
            result += JSONObject().put("role", "user").put("content", currentText)
        } else {
            val parts = JSONArray().put(JSONObject().put("type", "text").put("text",
                if (mode == AiRequestMode.SUMMARY) currentText + "\n画面按时间顺序排列。"
                else currentText + "\n用户已明确选择附上此截图，请仅描述图像中可见内容。"))
            frameBytesList.forEachIndexed { index, bytes ->
                val data = "data:image/jpeg;base64," + Base64.encodeToString(bytes, Base64.NO_WRAP)
                parts.put(JSONObject().put("type", "image_url").put("image_url",
                    JSONObject().put("url", data).put("detail", "low")))
            }
            result += JSONObject().put("role", "user").put("content", parts)
        }
        return result
    }

    /**
     * v0.9.0: 单批画面观察。
     * 只让模型客观记录画面里有什么，不写总结、不做评价；
     * 每批最多 4 张（agnes 单请求上限），多批结果合并后作为「画面记录」进入最终总结。
     */
    private fun observeFrames(
        endpoint: String, model: String, apiKey: String, title: String,
        frames: List<ByteArray>, index: Int, total: Int
    ): String {
        val system = "你是视频画面记录员。只客观描述画面中可见的内容：场景、人物动作、板书、公式、代码、PPT 条目、演示界面、图表数值等。" +
            "不推测剧情或观点，不评价，不提及图片、截图或来源。"
        val userText = "《" + title.take(120) + "》第 " + index + "/" + total + " 段，共 " + frames.size +
            " 个画面。按顺序用 3-5 条短句记录每个画面在讲什么，总字数 120 字以内。"
        val parts = JSONArray().put(JSONObject().put("type", "text").put("text", userText))
        frames.take(4).forEach { bytes ->
            val data = "data:image/jpeg;base64," + Base64.encodeToString(bytes, Base64.NO_WRAP)
            parts.put(JSONObject().put("type", "image_url")
                .put("image_url", JSONObject().put("url", data).put("detail", "low")))
        }
        val body = JSONObject()
            .put("model", model)
            .put("messages", JSONArray()
                .put(JSONObject().put("role", "system").put("content", system))
                .put(JSONObject().put("role", "user").put("content", parts)))
            .put("max_tokens", 320)
            .put("stream", false)
            .toString().toByteArray(Charsets.UTF_8)
        val estimate = AiTokenAccounting.reserveEstimate(body.size, 320)
        val reservation = store.reserveTokens(estimate)
        val completion = post(endpoint, apiKey, body)
        val usage = completion.optJSONObject("usage")
        val cached = usage?.optJSONObject("prompt_tokens_details")?.optIntOrNull("cached_tokens")
        val actual = AiTokenAccounting.uncachedUsage(
            usage?.optIntOrNull("prompt_tokens"), usage?.optIntOrNull("completion_tokens"), cached
        )
        store.reconcileTokens(estimate, actual, reservation.month)
        return extractReply(completion)?.trim().orEmpty().replace(apiKey, "[key]")
    }

    private fun post(endpoint: String, apiKey: String, body: ByteArray): JSONObject {
        val connection = openConnection(endpoint, apiKey, body, "application/json")
        try {
            val status = connection.responseCode
            if (status in 300..399) throw AiNotesException("AI 服务拒绝重定向；请检查 HTTPS API 地址")
            if (status !in 200..299) throw AiNotesException(httpError(status))
            val bytes = connection.inputStream.use { it.readLimited(MAX_RESPONSE_BYTES) }
            return JSONObject(String(bytes, Charsets.UTF_8))
        } catch (e: AiNotesException) {
            throw e
        } catch (_: Exception) {
            throw AiNotesException("AI 服务连接或响应格式异常")
        } finally {
            connection.disconnect()
        }
    }

    /**
     * v1.0.0: SSE 流式请求。
     *
     * 逐行读 `data: {...}`，把 `choices[0].delta.content` 增量交给 [onDelta]；
     * 遇到 `data: [DONE]` 结束。若服务端不支持流（返回普通 JSON），自动按整段解析。
     * 极端情况下对方直接 400 拒绝 stream 字段，抛 [StreamUnsupported] 让上层退回普通请求。
     */
    private fun postStream(
        endpoint: String,
        apiKey: String,
        body: ByteArray,
        onThinking: (String) -> Unit,
        onDelta: (String) -> Unit
    ): StreamOutcome {
        val connection = openConnection(endpoint, apiKey, body, "text/event-stream")
        try {
            val status = connection.responseCode
            if (status == 400 || status == 422) throw StreamUnsupported()
            if (status in 300..399) throw AiNotesException("AI 服务拒绝重定向；请检查 HTTPS API 地址")
            if (status !in 200..299) throw AiNotesException(httpError(status))
            val accumulated = StringBuilder()
            // v2.6.0: 推理模型（GLM / DeepSeek-R1 系）正文可能一直为空，过程写在 reasoning_content 里。
            val reasoning = StringBuilder()
            var usage: JSONObject? = null
            var total = 0
            var firstLine = true
            var completed = false
            var truncated = false
            try {
                connection.inputStream.bufferedReader(Charsets.UTF_8).use { reader ->
                    while (true) {
                        val line = reader.readLine() ?: break
                        total += line.length + 1
                        if (total > MAX_STREAM_BYTES) throw AiNotesException("AI 服务响应过大")
                        if (firstLine && line.isNotBlank()) {
                            firstLine = false
                            // 兼容层可能无视 stream 直接回一整个 JSON 对象
                            if (line.trimStart().startsWith("{")) {
                                val raw = StringBuilder(line)
                                while (true) {
                                    val rest = reader.readLine() ?: break
                                    total += rest.length + 1
                                    if (total > MAX_STREAM_BYTES) throw AiNotesException("AI 服务响应过大")
                                    raw.append('\n').append(rest)
                                }
                                val json = JSONObject(raw.toString())
                                val text = extractReply(json).orEmpty()
                                if (text.isBlank()) {
                                    // 整段 JSON 也可能只有 reasoning：先把思考交给界面，再让上层提示没正文。
                                    val r = json.optJSONArray("choices")?.optJSONObject(0)
                                        ?.optJSONObject("message")?.opt("reasoning_content") as? String
                                    if (!r.isNullOrBlank()) {
                                        onThinking(r)
                                        throw com.bililite.core.BackendApi.ThinkingOnly(r.length)
                                    }
                                } else onDelta(text)
                                return StreamOutcome(text, json.optJSONObject("usage"))
                            }
                        }
                        if (!line.startsWith("data:")) continue
                        val payload = line.removePrefix("data:").trim()
                        if (payload.isEmpty()) continue
                        if (payload == "[DONE]") {
                            completed = true
                            break
                        }
                        val chunk = try {
                            JSONObject(payload)
                        } catch (_: Exception) {
                            continue
                        }
                        if (chunk.has("error") && !chunk.isNull("error")) {
                            throw AiNotesException("AI 服务在生成过程中返回错误，请重试")
                        }
                        val finish = chunk.optJSONArray("choices")?.optJSONObject(0)?.opt("finish_reason")
                        if (finish is String && finish.isNotBlank()) {
                            completed = true
                            if (finish == "length" || finish == "content_filter") truncated = true
                        }
                        chunk.optJSONObject("usage")?.let { usage = it }
                        // 思考与正文分开取：有的实现同一块里两者都有，不能一看到正文就丢思考。
                        val r = extractReasoningDelta(chunk)
                        if (r.isNotEmpty()) {
                            reasoning.append(r)
                            onThinking(r)
                        }
                        val delta = extractDelta(chunk)
                        if (delta.isEmpty()) continue
                        accumulated.append(delta)
                        if (accumulated.length > MAX_STREAM_CHARS) throw AiNotesException("AI 服务响应过大")
                        onDelta(delta)
                    }
                }
            } catch (e: AiNotesException) {
                throw e
            } catch (e: com.bililite.core.BackendApi.ThinkingOnly) {
                throw e
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                // 读取中途断网：已经写出来的部分仍然有价值，交给上层保存并提示"只写了一半"。
                if (accumulated.isBlank() && reasoning.isBlank()) throw AiNotesException("AI 服务连接或响应格式异常")
                truncated = true
            }
            // v2.9.0: 思考过程不是正文。正文为空、只有 reasoning 时明确报出，
            // 让调用方决定是否加大预算重试——绝不再把内心独白存成笔记。
            if (accumulated.isBlank() && reasoning.isNotBlank()) {
                throw com.bililite.core.BackendApi.ThinkingOnly(reasoning.length)
            }
            return StreamOutcome(accumulated.toString(), usage, truncated || !completed)
        } catch (e: StreamUnsupported) {
            throw e
        } catch (e: com.bililite.core.BackendApi.ThinkingOnly) {
            // 只有思考、没有正文：原样上抛，别被下面的兜底吞成「格式异常」。
            throw e
        } catch (e: AiNotesException) {
            throw e
        } catch (_: Exception) {
            throw AiNotesException("AI 服务连接或响应格式异常")
        } finally {
            connection.disconnect()
        }
    }

    private fun openConnection(
        endpoint: String,
        apiKey: String,
        body: ByteArray,
        accept: String
    ): HttpURLConnection {
        val base = endpoint.trimEnd('/')
        val requestUrl = if (base.endsWith("/chat/completions")) base else "$base/chat/completions"
        val connection = (URL(requestUrl).openConnection() as? HttpURLConnection)
            ?: throw AiNotesException("API 地址无效")
        if (connection !is javax.net.ssl.HttpsURLConnection) {
            connection.disconnect()
            throw AiNotesException("仅允许 HTTPS API 地址")
        }
        connection.instanceFollowRedirects = false
        connection.connectTimeout = CONNECT_TIMEOUT_MS
        connection.readTimeout = STREAM_READ_TIMEOUT_MS
        connection.useCaches = false
        connection.requestMethod = "POST"
        connection.doOutput = true
        connection.setRequestProperty("Authorization", "Bearer $apiKey")
        connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
        connection.setRequestProperty("Accept", accept)
        connection.setFixedLengthStreamingMode(body.size)
        try {
            connection.outputStream.use { it.write(body) }
        } catch (_: Exception) {
            // 服务端可能在读完请求体前就返回（鉴权失败、请求过大等），先别急着报"连接失败"，
            // 让调用方继续读状态码，才能把 401/429 这类真实原因显示给用户。
        }
        return connection
    }

    private fun httpError(status: Int): String = when (status) {
        401, 403 -> "AI 服务认证失败，请检查 API Key 和权限"
        404 -> "AI 服务路径不存在，请检查 API 地址"
        429 -> "AI 服务限流，请稍后重试"
        else -> "AI 服务请求失败（HTTP $status）"
    }

    /** 只取增量正文；个别服务在流末尾用 message 而不是 delta。 */
    private fun extractDelta(chunk: JSONObject): String {
        val choice = chunk.optJSONArray("choices")?.optJSONObject(0) ?: return ""
        val raw = choice.optJSONObject("delta")?.opt("content")
            ?: choice.optJSONObject("message")?.opt("content")
        return when (raw) {
            is String -> raw
            is JSONArray -> buildString {
                for (index in 0 until raw.length()) {
                    val part = raw.optJSONObject(index) ?: continue
                    if (part.optString("type") == "text") append(part.optString("text"))
                }
            }
            else -> ""
        }
    }

    /** v2.6.0: 只取推理增量。正文为空时用它兜底，避免推理模型整段被丢弃。 */
    private fun extractReasoningDelta(chunk: JSONObject): String {
        val choice = chunk.optJSONArray("choices")?.optJSONObject(0) ?: return ""
        val raw = choice.optJSONObject("delta")?.opt("reasoning_content")
            ?: choice.optJSONObject("delta")?.opt("reasoning")
            ?: choice.optJSONObject("message")?.opt("reasoning_content")
        return raw as? String ?: ""
    }

    private fun extractReply(completion: JSONObject): String? {        val message = completion.optJSONArray("choices")?.optJSONObject(0)?.optJSONObject("message") ?: return null
        val content = message.opt("content")
        val text = when (content) {
            is String -> content
            is JSONArray -> buildString {
                for (index in 0 until content.length()) {
                    val part = content.optJSONObject(index) ?: continue
                    if (part.optString("type") == "text") append(part.optString("text"))
                }
            }
            else -> ""
        }
        return text.trim().takeIf(String::isNotEmpty)
    }

    private fun InputStream.readLimited(maxBytes: Int): ByteArray {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        var total = 0
        while (true) {
            val count = read(buffer)
            if (count < 0) break
            total += count
            if (total > maxBytes) throw AiNotesException("AI 服务响应过大")
            output.write(buffer, 0, count)
        }
        return output.toByteArray()
    }

    private fun JSONObject.optIntOrNull(name: String): Int? =
        if (!has(name) || isNull(name)) null else optInt(name, -1).takeIf { it >= 0 }

    private fun formatTime(ms: Long): String {
        val seconds = ms.coerceAtLeast(0L) / 1000
        return "%02d:%02d:%02d".format(java.util.Locale.ROOT, seconds / 3600, seconds / 60 % 60, seconds % 60)
    }

    companion object {
        /**
         * v2.6.0: 旧的「AI 服务未返回有效文本」只在代码里说得通，对用户等于没说。
         * 现在把真实可能原因写出来，用户知道下一步该干什么。
         */
        const val NO_TEXT_HINT = "模型这次没有输出正文。常见原因：回答额度用尽、被模型的安全策略拦截、问题或材料过长。可以换个模型、缩短问题后重试。"

        /**
         * v2.9.0: 思考过程 ≠ 正文。
         *
         * 推理模型在正文之前会写一大段 `reasoning_content`。现在这段过程会逐字显示在
         * 「思考中」区块里（正文开始后自动折叠，可手动展开），但绝不能当正文保存。
         * 正文为空只说明模型这次没写答案——让用户知道重试/换模型即可。
         */
        const val THINKING_ONLY_HINT = "模型只输出了思考过程，正文没有生成。可以展开上面的思考看看它卡在哪，或直接重试、换一个模型。"
        private const val MAX_PROMPT_CHARS = 24_000
        private const val MAX_SUBTITLE_CHARS = 80_000
        private const val MAX_REQUEST_BYTES = 4 * 1024 * 1024
        private const val MAX_RESPONSE_BYTES = 1024 * 1024
        // 流式总量比一次性响应宽松一些：SSE 每块都带 JSON 外壳，同样的正文体积更大。
        private const val MAX_STREAM_BYTES = 4 * 1024 * 1024
        private const val MAX_STREAM_CHARS = 200_000
        private const val MAX_HISTORY_MESSAGES = 24
        private const val CONNECT_TIMEOUT_MS = 15_000
        // 流式下这个超时是"两块之间的最长间隔"，不是整段总时长。
        private const val STREAM_READ_TIMEOUT_MS = 90_000
    }
}
