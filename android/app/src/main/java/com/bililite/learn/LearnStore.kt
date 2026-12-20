// ============================================================================
// NeoBiliLite v3.0.0 — BiliLearn-AI 笔记持久化
// ----------------------------------------------------------------------------
// 对应原仓库「SQLite + data/notes/*.md 自动落盘」的本地化策略：
// 每个视频一份 JSON（filesDir/learn/<bvid>.json），全部数据仅存本机；
// 错题记录集中在 wrongbook.json（跨视频全局错题本）。
// ============================================================================
package com.bililite.learn

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

object LearnStore {

    // v3.5.3: 笔记增删改后发出通知，BiliLearn 底栏与笔记库会自动刷新，
    // 在播放器/后台生成的新笔记切回来自动可见。
    private val _revision = MutableStateFlow(0)
    val revision = _revision.asStateFlow()

    private fun bump() { _revision.value = _revision.value + 1 }

    private fun dir(ctx: Context): File =
        File(ctx.applicationContext.filesDir, "learn").apply { if (!exists()) mkdirs() }

    private fun noteFile(ctx: Context, bvid: String): File =
        File(dir(ctx), "$bvid.json")

    private fun wrongFile(ctx: Context): File = File(dir(ctx), "wrongbook.json")

    // ---------------------------------------------------------------- 笔记
    fun save(ctx: Context, note: LearnNote): Boolean = try {
        noteFile(ctx, note.bvid).writeText(note.toJson().toString(), Charsets.UTF_8)
        bump()
        true
    } catch (_: Exception) { false }

    fun load(ctx: Context, bvid: String): LearnNote? = try {
        val f = noteFile(ctx, bvid)
        if (!f.exists()) null else LearnNote.fromJson(JSONObject(f.readText(Charsets.UTF_8)))
    } catch (_: Exception) { null }

    fun list(ctx: Context): List<LearnNote> = try {
        dir(ctx).listFiles()?.filter { it.name.endsWith(".json") && it.name != "wrongbook.json" }
            ?.mapNotNull { f ->
                runCatching { LearnNote.fromJson(JSONObject(f.readText(Charsets.UTF_8))) }.getOrNull()
            }
            ?.sortedByDescending { it.updatedAtMs } ?: emptyList()
    } catch (_: Exception) { emptyList() }

    fun delete(ctx: Context, bvid: String): Boolean = try { noteFile(ctx, bvid).delete().also { bump() } } catch (_: Exception) { false }

    fun exists(ctx: Context, bvid: String): Boolean = noteFile(ctx, bvid).exists()

    // ---------------------------------------------------------------- 错题本（全局）
    fun wrongAll(ctx: Context): List<LearnWrongRecord> = try {
        val f = wrongFile(ctx)
        if (!f.exists()) emptyList()
        else JSONArray(f.readText(Charsets.UTF_8)).let { arr ->
            (0 until arr.length()).mapNotNull { i ->
                arr.optJSONObject(i)?.let { o ->
                    LearnWrongRecord(
                        bvid = o.optString("bvid"), videoTitle = o.optString("video_title"),
                        quiz = LearnQuiz.fromJson(o.optJSONObject("quiz") ?: JSONObject()),
                        wrongAtMs = o.optLong("wrong_at", 0L),
                    )
                }
            }
        }
    } catch (_: Exception) { emptyList() }

    /** 记录一次答错（同一题只保留最近一次）。 */
    fun addWrong(ctx: Context, bvid: String, videoTitle: String, quiz: LearnQuiz) {
        try {
            val list = wrongAll(ctx).toMutableList()
            list.removeAll { it.bvid == bvid && it.quiz.stem == quiz.stem }
            list += LearnWrongRecord(bvid, videoTitle, quiz.copy(userAnswer = quiz.userAnswer,
                correct = quiz.correct, feedback = quiz.feedback), System.currentTimeMillis())
            val arr = JSONArray()
            list.takeLast(200).forEach { rec ->
                arr.put(JSONObject().put("bvid", rec.bvid).put("video_title", rec.videoTitle)
                    .put("quiz", rec.quiz.toJson()).put("wrong_at", rec.wrongAtMs))
            }
            wrongFile(ctx).writeText(arr.toString(), Charsets.UTF_8)
        } catch (_: Exception) { }
    }

    /** 移除错题（重做答对后）。 */
    fun removeWrong(ctx: Context, bvid: String, stem: String) {
        try {
            val list = wrongAll(ctx).filterNot { it.bvid == bvid && it.quiz.stem == stem }
            val arr = JSONArray()
            list.forEach { rec ->
                arr.put(JSONObject().put("bvid", rec.bvid).put("video_title", rec.videoTitle)
                    .put("quiz", rec.quiz.toJson()).put("wrong_at", rec.wrongAtMs))
            }
            wrongFile(ctx).writeText(arr.toString(), Charsets.UTF_8)
        } catch (_: Exception) { }
    }
}
