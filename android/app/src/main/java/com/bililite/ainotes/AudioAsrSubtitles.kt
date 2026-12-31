// ============================================================================
// BiliLite — 真正的 AI 字幕（语音识别 ASR）
// ----------------------------------------------------------------------------
// 字幕 = 把人说的话转成文字，必须读音频。之前 v0.6.7 的"读画面"实现是错的，已废弃。
// 本实现：拿到视频音频 → 解码成 16kHz 单声道 PCM → 按静音切句 → 逐句送 MiMo ASR
// → 用每句在音频中的真实位置当时间戳 → 生成字幕轨。
//
// v0.7.1 稳定性重写（修复长视频 OOM 闪退）：
//   - PCM 用原始字节缓冲，不用装箱的 MutableList<Short>（内存省 ~8 倍）
//   - 总时长上限 15 分钟，避免超长视频无上限占用内存
//   - 切句只记录区间，不复制整段；每段现用现取（<=20s），识别后即释放
//   - 单段识别失败不致命（跳过继续），段数上限保护
//   - 全程响应协程取消
//
// 数据源优先级：
//   1) 本地缓存文件（已缓存的视频，音视频合一，直接抽音轨）
//   2) DASH 分离音频流 audioUrl（B 站高清视频的典型形态）
// 网络音频下载带 B 站 Referer/UA，与播放保持一致。
// ============================================================================
package com.bililite.ainotes

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.coroutines.coroutineContext

object AudioAsrSubtitles {

    data class Cue(val fromMs: Long, val toMs: Long, val text: String)
    data class Result(val cues: List<Cue>, val rawText: String)

    private const val SAMPLE_RATE = 16000
    private const val MAX_SEG_MS = 20_000L          // 单段最长 20s
    private const val MIN_SEG_MS = 1_200L           // 单段最短 1.2s
    private const val SILENCE_WIN_MS = 300L         // 静音检测窗口
    private const val SILENCE_THRESHOLD = 320       // 振幅阈值（16bit PCM）
    // v1.2.0 fix: 原来只识别前 15 分钟、后半天字幕缺失。改为 45 分钟上限，
    // 并配合 decodeToPcm16k 的降采样缓冲上限；后端 ASR 走云端不再受单 Key 限流，
    // 段数上限同步放宽到 240（覆盖 45 分钟）。超大视频仍建议用官方字幕。
    private const val MAX_AUDIO_MS = 45 * 60_000L
    private const val MAX_SEGMENTS = 240

    /**
     * @param localPath   本地缓存视频文件路径（非空优先）
     * @param audioUrl    DASH 分离音频流地址 / 渐进式视频地址（localPath 为空时用）
     * @param onProgress  进度回调 0..100（细粒度，逐段推进）
     * @param onCue       每识别出一句话立即回调（边识别边显示，v0.8.1）
     */
    suspend fun generate(
        ctx: Context,
        localPath: String?,
        audioUrl: String?,
        onProgress: (Int) -> Unit = {},
        onCue: (Cue) -> Unit = {}
    ): Result = withContext(Dispatchers.IO) {
        // v2.0 fix: 游客模式禁用全部 AI 功能（字幕生成也属于 AI 能力）
        if (com.bililite.core.LoginSession.isGuest(ctx) &&
            !com.bililite.core.LoginSession.isLoggedIn(ctx)
        ) {
            throw AiNotesException("游客模式无法使用 AI 字幕，请先登录 B 站账号。")
        }
        // v3.7.0: 后端不再提供 ASR 服务，必须由用户自己填 API Key 与 Base URL。
        // 之前的「没配 Key 就走内置后端（计积分）」逻辑已下线——云端 Key 已停用，
        // 悄悄回落到后端只会拿到 4xx/空结果，用户看不出是配置问题。
        AiEndpointPolicy.loadAsr(ctx)
        if (AiEndpointPolicy.ASR_KEY.isBlank()) {
            throw AiNotesException("请先在「我的 → AI 设置 → 语音识别」里填写 ASR 的 API Key 与 Base URL。")
        }
        if (AiEndpointPolicy.ASR_ENDPOINT.isBlank()) {
            throw AiNotesException("请先填写 ASR 的 Base URL。")
        }
        val useBackend = false
        if (localPath.isNullOrBlank() && audioUrl.isNullOrBlank()) {
            throw AiNotesException("该视频没有可用的音频流，无法生成字幕")
        }
        onProgress(5)

        // 1) 准备本地音频文件
            val audioFile = if (!localPath.isNullOrBlank() && File(localPath).exists()) {
                File(localPath)
            } else {
                // v0.8.2: 本地缓存文件被清理、且没有音频地址时，原来会在 !! 处 NPE 崩溃
                val url = audioUrl?.takeIf { it.isNotBlank() }
                    ?: throw AiNotesException("该视频的音频地址已失效，请重新打开视频后再生成字幕")
                val tmp = File(ctx.cacheDir, "asr_audio_${System.currentTimeMillis()}.m4s")
                downloadAudio(url, tmp) { pct -> onProgress(5 + (15 * pct / 100)) }
                tmp
            }
        val isTemp = audioFile.name.startsWith("asr_audio_")
        try {
            if (!audioFile.exists() || audioFile.length() < 1024) {
                throw AiNotesException("音频获取失败，请确认视频可正常播放")
            }
            onProgress(20)

            // 2) 解码成 16kHz 单声道 PCM（原始 ShortArray，非装箱）
            val pcm = decodeToPcm16k(audioFile)
            if (pcm.isEmpty()) throw AiNotesException("音频解码失败，该格式暂不支持")
            coroutineContext.ensureActive()
            onProgress(45)

            // 3) 按静音切句——只记录区间 [start, end)，不复制
            val ranges = splitBySilence(pcm)
            if (ranges.isEmpty()) throw AiNotesException("没有检测到语音内容")
            onProgress(55)

            // 4) 逐段送 MiMo ASR：现取现送，识别后立即释放；单段失败跳过但记录真实错误
            val cues = mutableListOf<Cue>()
            val sb = StringBuilder()
            val total = ranges.size.coerceAtMost(MAX_SEGMENTS)
            var done = 0
            var firstError: String? = null       // v0.8.1: 保留第一段的真实错误，便于定位 key/网络问题
            var failCount = 0
            for ((s, e) in ranges.take(MAX_SEGMENTS)) {
                if (!coroutineContext.isActive) break
                val seg = pcm.copyOfRange(s, e)   // 至多 20s ≈ 640KB，用完即弃
                try {
                    val wav = pcmToWav(seg)
                    val text = if (useBackend) MiMoAsr.transcribeViaBackend(ctx, wav)
                        else MiMoAsr.transcribe(wav)
                    if (text.isNotBlank()) {
                        val cue = Cue(s * 1000L / SAMPLE_RATE, e * 1000L / SAMPLE_RATE, text)
                        cues += cue
                        sb.append(text).append('\n')
                        // v0.8.2: 切回主线程回调，避免在 IO 线程直接改 Compose 状态导致偶发不刷新
                        withContext(Dispatchers.Main) { onCue(cue) }
                    }
                } catch (e: Exception) {
                    failCount++
                    if (firstError == null) firstError = e.message ?: e.javaClass.simpleName
                }
                done++
                onProgress(55 + (45 * done / total))
            }
            if (cues.isEmpty()) {
                // v0.8.1: 全部失败时透传真实原因（如 401 Invalid API Key / HTTP 500 / 网络超时），
                // 不再笼统报"没有返回文字"掩盖问题。
                val reason = firstError?.let { "：$it" } ?: ""
                throw AiNotesException("语音识别失败$reason（共 $failCount 段失败，请检查 ASR 密钥/网络）")
            }
            Result(cues, sb.toString().trim())
        } finally {
            if (isTemp) try { audioFile.delete() } catch (_: Exception) { com.bililite.core.BiliLog.d("Swallow", "已忽略异常: " + "(空异常体)") }
        }
    }

    /** 语音片段区间 [startSample, endSample) —— 不持有 PCM 副本 */
    private data class Range(val start: Int, val end: Int)

    /** 按静音间隙切句，返回 PCM 采样区间；避免把一句话切断 */
    private fun splitBySilence(pcm: ShortArray): List<Range> {
        val out = mutableListOf<Range>()
        val samplesPerMs = SAMPLE_RATE / 1000
        val win = (SILENCE_WIN_MS * samplesPerMs).toInt().coerceAtLeast(1)
        val maxLen = (MAX_SEG_MS * samplesPerMs).toInt()
        val minLen = (MIN_SEG_MS * samplesPerMs).toInt()
        var segStart = 0
        var i = 0
        while (i < pcm.size) {
            val end = minOf(i + win, pcm.size)
            var peak = 0
            for (k in i until end) {
                val a = kotlin.math.abs(pcm[k].toInt())
                if (a > peak) peak = a
            }
            val isSilence = peak < SILENCE_THRESHOLD
            val segLen = i - segStart
            if ((isSilence && segLen >= minLen) || segLen >= maxLen) {
                var s = segStart
                var e = i
                while (s < e && kotlin.math.abs(pcm[s].toInt()) < SILENCE_THRESHOLD) s++
                while (e > s && kotlin.math.abs(pcm[e - 1].toInt()) < SILENCE_THRESHOLD) e--
                if (e - s >= minLen / 2) out += Range(s, e)
                segStart = minOf(i + win, pcm.size)
                i += win
            } else {
                i += win
            }
        }
        if (pcm.size - segStart >= minLen / 2) {
            var s = segStart
            var e = pcm.size
            while (s < e && kotlin.math.abs(pcm[s].toInt()) < SILENCE_THRESHOLD) s++
            while (e > s && kotlin.math.abs(pcm[e - 1].toInt()) < SILENCE_THRESHOLD) e--
            if (e - s >= minLen / 2) out += Range(s, e)
        }
        return out
    }

    /**
     * MediaExtractor + MediaCodec 解码音视频容器里的音频轨 → 16kHz 单声道 PCM。
     *
     * v1.0.0 fix: 旧实现用 ByteArrayOutputStream 收集，最后 toByteArray() 再转 ShortArray，
     * 15 分钟音频的峰值内存接近 100MB（28.8MB 缓冲 + 扩容复制 + 两次全量拷贝）。
     * 播放器本身已占大量内存，这一刻很容易 OOM，表现就是「看到一半闪退」。
     * 现在改为按预估时长预分配 ShortArray、原地写入，峰值降到一段（约 29MB，短视频更低）。
     */
    private fun decodeToPcm16k(file: File): ShortArray {
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(file.absolutePath)
            val track = (0 until extractor.trackCount).firstOrNull { idx ->
                val fmt = extractor.getTrackFormat(idx)
                fmt.getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
            } ?: return ShortArray(0)
            extractor.selectTrack(track)
            val fmt = extractor.getTrackFormat(track)
            val mime = fmt.getString(MediaFormat.KEY_MIME) ?: return ShortArray(0)
            val codec = MediaCodec.createDecoderByType(mime)
            try {
                codec.configure(fmt, null, null, 0)
                codec.start()
                val info = MediaCodec.BufferInfo()

                val srcRate = if (fmt.containsKey(MediaFormat.KEY_SAMPLE_RATE))
                    fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE) else SAMPLE_RATE
                val channels = if (fmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT))
                    fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT) else 1
                val ratio = srcRate.toFloat() / SAMPLE_RATE.toFloat()

                // 时长上限：到达 MAX_AUDIO_MS 后停止喂数据
                val durationUs = if (fmt.containsKey(MediaFormat.KEY_DURATION))
                    fmt.getLong(MediaFormat.KEY_DURATION) else 0L
                val capUs = minOf(
                    if (durationUs > 0) durationUs else Long.MAX_VALUE,
                    MAX_AUDIO_MS * 1000L
                )

                var sawInputEos = false
                var sawOutputEos = false
                val maxSamples = (MAX_AUDIO_MS / 1000L * SAMPLE_RATE).toInt()
                // 按实际时长预分配（至少 5 秒），避免短视频也吃掉 29MB
                val estSamples = if (durationUs > 0)
                    ((durationUs / 1_000_000.0).coerceAtMost(MAX_AUDIO_MS / 1000.0) * SAMPLE_RATE).toInt()
                else maxSamples
                var pcm = ShortArray(estSamples.coerceIn(SAMPLE_RATE * 5, maxSamples))
                var sampleCount = 0

                while (!sawOutputEos && sampleCount < maxSamples) {
                    if (!sawInputEos) {
                        val inIndex = codec.dequeueInputBuffer(10_000)
                        if (inIndex >= 0) {
                            val input = codec.getInputBuffer(inIndex) ?: continue
                            val n = extractor.readSampleData(input, 0)
                            if (n < 0 || extractor.sampleTime > capUs) {
                                codec.queueInputBuffer(inIndex, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                sawInputEos = true
                            } else {
                                codec.queueInputBuffer(inIndex, 0, n, extractor.sampleTime, 0)
                                extractor.advance()
                            }
                        }
                    }
                    val outIndex = codec.dequeueOutputBuffer(info, 10_000)
                    if (outIndex >= 0) {
                        val out = codec.getOutputBuffer(outIndex)
                        if (out != null && info.size > 0 && (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                            out.position(info.offset)
                            out.limit(info.offset + info.size)
                            val shorts = ShortArray(info.size / 2)
                            out.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(shorts)

                            // 多声道取平均 → 单声道
                            val mono = if (channels <= 1) shorts else {
                                ShortArray(shorts.size / channels) { i ->
                                    var sum = 0
                                    for (c in 0 until channels) sum += shorts[i * channels + c].toInt()
                                    (sum / channels).toShort()
                                }
                            }
                            // 线性重采样到 16kHz，直接写入预分配数组（满了才扩容）
                            var t = 0f
                            while (t < mono.size && sampleCount < maxSamples) {
                                if (sampleCount == pcm.size) {
                                    val grown = minOf(maxSamples.toLong(),
                                        maxOf(pcm.size + 1L, pcm.size * 3L / 2L)).toInt()
                                    if (grown <= pcm.size) break
                                    pcm = pcm.copyOf(grown)
                                }
                                pcm[sampleCount++] = mono[t.toInt()]
                                t += ratio
                            }
                        }
                        codec.releaseOutputBuffer(outIndex, false)
                        if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) sawOutputEos = true
                    }
                }
                return if (sampleCount == pcm.size) pcm else pcm.copyOf(sampleCount)
            } finally {
                try { codec.stop() } catch (_: Exception) { com.bililite.core.BiliLog.d("Swallow", "已忽略异常: " + "(空异常体)") }
                try { codec.release() } catch (_: Exception) { com.bililite.core.BiliLog.d("Swallow", "已忽略异常: " + "(空异常体)") }
            }
        } finally {
            try { extractor.release() } catch (_: Exception) { com.bililite.core.BiliLog.d("Swallow", "已忽略异常: " + "(空异常体)") }
        }
    }

    /** ShortArray PCM → 16bit mono 16kHz WAV 字节 */
    private fun pcmToWav(pcm: ShortArray): ByteArray {
        val dataLen = pcm.size * 2
        val baos = ByteArrayOutputStream(44 + dataLen)
        val little = ByteOrder.LITTLE_ENDIAN
        fun writeInt(v: Int) {
            baos.write(v and 0xFF); baos.write((v shr 8) and 0xFF)
            baos.write((v shr 16) and 0xFF); baos.write((v shr 24) and 0xFF)
        }
        fun writeShort(v: Int) { baos.write(v and 0xFF); baos.write((v shr 8) and 0xFF) }
        baos.write('R'.code); baos.write('I'.code); baos.write('F'.code); baos.write('F'.code)
        writeInt(36 + dataLen)
        baos.write('W'.code); baos.write('A'.code); baos.write('V'.code); baos.write('E'.code)
        baos.write('f'.code); baos.write('m'.code); baos.write('t'.code); baos.write(' '.code)
        writeInt(16); writeShort(1); writeShort(1)
        writeInt(SAMPLE_RATE); writeInt(SAMPLE_RATE * 2); writeShort(2); writeShort(16)
        baos.write('d'.code); baos.write('a'.code); baos.write('t'.code); baos.write('a'.code)
        writeInt(dataLen)
        for (s in pcm) writeShort(s.toInt())
        return baos.toByteArray()
    }

    /** 下载音频（带 B 站头），支持进度：回调 0..100 */
    private fun downloadAudio(urlStr: String, dest: File, onProgress: (Int) -> Unit = {}) {
        val conn = URL(urlStr).openConnection() as HttpURLConnection
        try {
            conn.connectTimeout = 20_000
            conn.readTimeout = 60_000
            conn.setRequestProperty("Referer", "https://www.bilibili.com/")
            conn.setRequestProperty("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36")
            conn.instanceFollowRedirects = true
            if (conn.responseCode !in 200..299) throw AiNotesException("音频下载失败（HTTP ${conn.responseCode}）")
            val total = conn.contentLengthLong
            conn.inputStream.use { input ->
                BufferedOutputStream(FileOutputStream(dest)).use { out ->
                    val buf = ByteArray(32 * 1024)
                    var n: Int
                    var got = 0L
                    var lastPct = -1
                    while (input.read(buf).also { n = it } > 0) {
                        out.write(buf, 0, n)
                        got += n
                        if (total > 0) {
                            val pct = (got * 100 / total).toInt().coerceIn(0, 100)
                            if (pct != lastPct) { onProgress(pct); lastPct = pct }
                        }
                    }
                }
            }
        } finally {
            conn.disconnect()
        }
    }
}

/** MiMo V2.5 ASR：OpenAI 兼容 input_audio，返回纯文本 */
internal object MiMoAsr {
    /** v1.2.0: 后端 ASR 通道（Key 在云端）。 */
    suspend fun transcribeViaBackend(ctx: android.content.Context, wavBytes: ByteArray): String {
        val b64 = android.util.Base64.encodeToString(wavBytes, android.util.Base64.NO_WRAP)
        val audioPart = JSONObject()
            .put("type", "input_audio")
            .put("input_audio", JSONObject().put("data", "data:audio/wav;base64,$b64"))
        val messages = JSONArray().put(
            JSONObject().put("role", "user").put("content", JSONArray().put(audioPart)))
        val resp = com.bililite.core.BackendApi.aiChat(ctx, "asr", messages)
        return com.bililite.core.BackendApi.extractText(resp)
    }

    fun transcribe(wavBytes: ByteArray): String {
        val b64 = Base64.encodeToString(wavBytes, Base64.NO_WRAP)
        val audioPart = JSONObject()
            .put("type", "input_audio")
            .put("input_audio", JSONObject().put("data", "data:audio/wav;base64,$b64"))
        val body = JSONObject()
            .put("model", AiEndpointPolicy.ASR_MODEL)
            .put("messages", JSONArray().put(
                JSONObject().put("role", "user").put("content", JSONArray().put(audioPart))))
            .put("asr_options", JSONObject().put("language", "zh"))
            .toString().toByteArray(Charsets.UTF_8)

        val conn = URL(AiEndpointPolicy.ASR_ENDPOINT.trimEnd('/') + "/chat/completions").openConnection() as HttpURLConnection
        try {
            conn.connectTimeout = 20_000
            conn.readTimeout = 120_000
            conn.requestMethod = "POST"
            conn.doOutput = true
            conn.useCaches = false
            conn.setRequestProperty("api-key", AiEndpointPolicy.ASR_KEY)
            conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            conn.setFixedLengthStreamingMode(body.size)
            conn.outputStream.use { it.write(body) }
            if (conn.responseCode !in 200..299) {
                val err = conn.errorStream?.use { String(it.readBytes(), Charsets.UTF_8) } ?: ""
                throw AiNotesException("语音识别失败（HTTP ${conn.responseCode}）${err.take(120)}")
            }
            val json = JSONObject(String(conn.inputStream.use { it.readBytes() }, Charsets.UTF_8))
            return json.optJSONArray("choices")?.optJSONObject(0)?.optJSONObject("message")?.optString("content", "") ?: ""
        } finally {
            conn.disconnect()
        }
    }
}
