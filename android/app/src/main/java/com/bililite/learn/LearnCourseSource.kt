// ============================================================================
// NeoBiliLite v3.4.0 — BiliLearn 选课：把 BV 号 / 链接 / 历史记录变成一份可学的课
// ----------------------------------------------------------------------------
// 原仓库 BiliLearn-AI 的第一步是「粘贴视频链接」，这里换成「选一门网课」：
// 历史记录、自己搜索、粘贴 BV / 链接，最终都落到同一个 Course 上——标题、分 P、
// 带时间戳的字幕全文。之后的学习闭环（章节 / 自测 / 脑图 / 复盘 / 答疑）与
// learn/ 下已有实现完全一致。
// ============================================================================
package com.bililite.learn

import android.content.Context
import com.bililite.ainotes.AiSubtitleCache
import com.bililite.core.BiliApi
import org.json.JSONObject
import java.util.Locale

object LearnCourseSource {

    data class Page(val cid: Long, val title: String, val durationSec: Int)

    data class Course(
        val bvid: String,
        val aid: Long,
        val cid: Long,
        val title: String,
        val upName: String,
        val pic: String,
        val durationSec: Int,
        val pages: List<Page>,
        val transcript: String,
        val subtitleOrigin: String,   // 人工字幕 / AI 字幕 / 本地识别
    ) {
        val partTitle: String get() = pages.firstOrNull { it.cid == cid }?.title.orEmpty()
    }

    class CourseError(message: String) : Exception(message)

    private val BV = Regex("BV[0-9A-Za-z]{10}")

    /** 从一段文字里抠出 BV 号：分享文案、完整链接、裸 BV 都能认。 */
    fun extractBvid(text: String): String? = BV.find(text.trim())?.value

    suspend fun load(
        api: BiliApi,
        ctx: Context,
        bvid: String,
        preferCid: Long? = null,
    ): Course {
        val view = api.videoView(bvid)
        if (view.optInt("code", -1) != 0) {
            throw CourseError(view.optString("message").ifBlank { "视频不存在或不可访问" })
        }
        val data = view.optJSONObject("data") ?: throw CourseError("接口没有返回视频信息")
        val title = data.optString("title")
        val duration = data.optInt("duration")
        val pages = buildList {
            val arr = data.optJSONArray("pages")
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    add(Page(o.optLong("cid"), o.optString("part"), o.optInt("duration")))
                }
            }
        }.ifEmpty { listOf(Page(data.optLong("cid"), title, duration)) }
        val cid = preferCid?.takeIf { c -> pages.any { it.cid == c } } ?: pages.first().cid
        val pageDur = pages.firstOrNull { it.cid == cid }?.durationSec ?: duration

        val (transcript, origin) = transcript(api, ctx, bvid, cid, pageDur)
        return Course(
            bvid = bvid,
            aid = data.optLong("aid"),
            cid = cid,
            title = title,
            upName = data.optJSONObject("owner")?.optString("name").orEmpty(),
            pic = data.optString("pic").let { if (it.startsWith("//")) "https:$it" else it },
            durationSec = pageDur,
            pages = pages,
            transcript = transcript,
            subtitleOrigin = origin,
        )
    }

    private suspend fun transcript(
        api: BiliApi, ctx: Context, bvid: String, cid: Long, durationSec: Int,
    ): Pair<String, String> {
        val tracks = runCatching { api.subtitleTracks(bvid, cid) }.getOrDefault(emptyList())
        val track = tracks.firstOrNull { it.lan.contains("zh", true) && it.aiType == 0 }
            ?: tracks.firstOrNull { it.lan.contains("zh", true) }
            ?: tracks.firstOrNull()
        val cues = mutableListOf<AiSubtitleCache.Cue>()
        var origin = ""
        if (track != null && track.subtitleUrl.isNotBlank()) {
            val json = runCatching { api.downloadText(track.subtitleUrl) }.getOrDefault("")
            cues += parseCues(json, durationSec)
            if (cues.isNotEmpty()) {
                origin = if (track.lan.startsWith("ai-", true) || track.aiType != 0) "AI 字幕" else "人工字幕"
            }
        }
        if (cues.isEmpty()) {
            val cached = AiSubtitleCache.load(ctx, bvid, cid)
            if (cached.isNotEmpty()) {
                cues += cached
                origin = "本地识别"
            }
        }
        if (cues.isEmpty()) {
            throw CourseError(
                "这门课没有可用字幕。B 站字幕多为 UP 主上传或 AI 生成；\n" +
                    "可以在播放器里用「AI 字幕」识别一次，再回来生成笔记。"
            )
        }
        val text = cues.joinToString("\n") { c ->
            val sec = c.fromMs.coerceAtLeast(0L) / 1000
            val stamp = String.format(Locale.ROOT, "%02d:%02d:%02d", sec / 3600, sec / 60 % 60, sec % 60)
            "[$stamp] ${c.text}"
        }
        return text to origin
    }

    /** B 站字幕 JSON（body[].from/to/content），秒与毫秒两种单位都见过。 */
    fun parseCues(json: String, videoDurSec: Int): List<AiSubtitleCache.Cue> {
        if (json.isBlank()) return emptyList()
        return try {
            val body = JSONObject(json).optJSONArray("body") ?: return emptyList()
            val raw = (0 until body.length()).mapNotNull { i ->
                val o = body.optJSONObject(i) ?: return@mapNotNull null
                Triple(o.optDouble("from", 0.0), o.optDouble("to", 0.0), o.optString("content").trim())
            }.filter { it.third.isNotEmpty() }
            val maxTo = raw.maxOfOrNull { it.second } ?: 0.0
            val inMillis = if (videoDurSec > 0) maxTo > videoDurSec * 2L else maxTo > 5000
            raw.map { (from, to, content) ->
                AiSubtitleCache.Cue(
                    if (inMillis) from.toLong() else (from * 1000).toLong(),
                    if (inMillis) to.toLong() else (to * 1000).toLong(),
                    content,
                )
            }
        } catch (_: Exception) {
            emptyList()
        }
    }
}
