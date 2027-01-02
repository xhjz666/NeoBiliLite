package com.bililite.study

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.bililite.core.BackendApi
import com.bililite.core.BiliApi
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * v3.7.3：学习工作台仓库层。
 *  - 课程导入：B 站视频（BV 号/链接，自动拆多 P）、本地视频（SAF 复制进应用私有目录）、纯文本讲稿
 *  - 讲稿：B 站 CC 字幕自动抓取（[mm:ss] 文本），失败可手动粘贴
 *  - AI：走后端 /api/ai/chat 的 learn 场景（积分/档位限额与 App 内其它 AI 一致），
 *        提示词与输出契约照搬 CoursePilot；无登录时明确提示先登录
 *  - 复习：FSRS-6 排期（Fsrs6）
 */
object StudyRepo {
    const val FEATURE = "learn"

    fun dao(ctx: Context): StudyDao = StudyDb.get(ctx).dao()

    // ------------------------------------------------------------------ 导入
    private val BV_RE = Regex("""BV[0-9A-Za-z]{10}""")

    fun parseBvid(input: String): String? = BV_RE.find(input.trim())?.value

    suspend fun importBilibili(ctx: Context, input: String): Long = withContext(Dispatchers.IO) {
        val bvid = parseBvid(input) ?: throw IllegalArgumentException("没有识别到 BV 号，请粘贴 BV 号或视频链接")
        val d = BiliApi(ctx).videoView(bvid).optJSONObject("data")
            ?: throw IllegalStateException("读取视频信息失败")
        val title = d.optString("title", bvid)
        val cover = d.optString("pic", "").let { if (it.startsWith("//")) "https:$it" else it }
        val author = d.optJSONObject("owner")?.optString("name", "").orEmpty()
        val pages = d.optJSONArray("pages") ?: JSONArray()
        val dao = dao(ctx)
        val cid0 = d.optLong("cid", 0L)
        val courseId = dao.insertCourse(StudyCourse(title = title, source = "bilibili", bvid = bvid, cover = cover, author = author))
        if (pages.length() > 0) {
            for (i in 0 until pages.length()) {
                val p = pages.optJSONObject(i) ?: continue
                val part = p.optString("part", "").ifBlank { "P${i + 1}" }
                val cid = p.optLong("cid", 0L)
                val dur = p.optInt("duration", 0)
                dao.insertLecture(
                    StudyLecture(
                        courseId = courseId,
                        title = if (pages.length() > 1) "$part" else title,
                        bvid = bvid, cid = cid, durationSec = dur
                    )
                )
            }
        } else {
            dao.insertLecture(StudyLecture(courseId = courseId, title = title, bvid = bvid, cid = cid0, durationSec = d.optInt("duration", 0)))
        }
        courseId
    }

    suspend fun importLocalVideo(ctx: Context, uri: Uri): Long = withContext(Dispatchers.IO) {
        val resolver = ctx.contentResolver
        var name = "本地视频"
        resolver.query(uri, null, null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0) c.getString(idx)?.let { if (it.isNotBlank()) name = it }
            }
        }
        val ext = name.substringAfterLast('.', "mp4").takeIf { it.length in 1..5 } ?: "mp4"
        val dir = File(ctx.filesDir, "study/media").apply { mkdirs() }
        val dest = File(dir, "v_${System.currentTimeMillis()}.$ext")
        resolver.openInputStream(uri)?.use { ins -> dest.outputStream().use { out -> ins.copyTo(out) } }
            ?: throw IllegalStateException("无法读取所选文件")
        if (dest.length() <= 0L) throw IllegalStateException("复制失败：文件为空")
        val dao = dao(ctx)
        val title = name.substringBeforeLast('.').ifBlank { "本地视频" }
        val courseId = dao.insertCourse(StudyCourse(title = title, source = "local"))
        dao.insertLecture(StudyLecture(courseId = courseId, title = title, localPath = dest.absolutePath))
        courseId
    }

    suspend fun createTextCourse(ctx: Context, title: String, rawTranscript: String): Long = withContext(Dispatchers.IO) {
        val txt = StudyPrompts.normalizeTranscript(rawTranscript)
        if (txt.isBlank()) throw IllegalArgumentException("讲稿内容为空")
        val dao = dao(ctx)
        val courseId = dao.insertCourse(StudyCourse(title = title.ifBlank { "文字讲稿" }, source = "text"))
        dao.insertLecture(
            StudyLecture(courseId = courseId, title = title.ifBlank { "文字讲稿" }, transcript = txt, transcriptAt = System.currentTimeMillis())
        )
        courseId
    }

    suspend fun deleteCourse(ctx: Context, courseId: Long) = withContext(Dispatchers.IO) {
        val dao = dao(ctx)
        dao.lectures(courseId).forEach { l ->
            if (l.localPath.isNotBlank()) runCatching { File(l.localPath).delete() }
            dao.deleteQuestions(l.id)
        }
        dao.deleteLecturesOf(courseId)
        dao.course(courseId)?.let { dao.deleteCourse(it.id) }
    }

    // ------------------------------------------------------------------ 讲稿
    suspend fun ensureTranscript(ctx: Context, lectureId: Long): String = withContext(Dispatchers.IO) {
        val dao = dao(ctx)
        val lec = dao.lecture(lectureId) ?: throw IllegalStateException("讲义不存在")
        if (lec.transcript.isNotBlank()) return@withContext lec.transcript
        if (lec.bvid.isBlank() || lec.cid <= 0L) throw IllegalStateException("该讲义没有讲稿，请先粘贴字幕/讲稿")
        val api = BiliApi(ctx)
        val tracks = api.subtitleTracks(lec.bvid, lec.cid)
        if (tracks.isEmpty()) throw IllegalStateException("该视频没有 CC 字幕，请手动粘贴讲稿")
        val prefer = tracks.firstOrNull { it.lan.startsWith("zh-CN", true) || it.lan.equals("zh-Hans", true) }
            ?: tracks.firstOrNull { it.lan.startsWith("ai-zh", true) }
            ?: tracks.firstOrNull { it.lan.startsWith("zh", true) }
            ?: tracks.first()
        val raw = api.downloadText(prefer.subtitleUrl)
        val txt = parseBiliSubtitle(raw)
        if (txt.isBlank()) throw IllegalStateException("字幕内容为空")
        val updated = lec.copy(transcript = txt, transcriptAt = System.currentTimeMillis())
        dao.updateLecture(updated)
        txt
    }

    /** 解析 B 站字幕 JSON：{"body":[{"from":12.34,"to":...,"content":"..."}]} → "[mm:ss] 文本"。 */
    fun parseBiliSubtitle(raw: String): String {
        val arr = JSONObject(raw).optJSONArray("body") ?: return ""
        val sb = StringBuilder()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val from = o.optDouble("from", 0.0).toLong().coerceAtLeast(0)
            val content = o.optString("content", "").trim()
            if (content.isEmpty()) continue
            sb.append("[").append(StudyPrompts.fmtTime(from)).append("] ").append(content).append("\n")
        }
        return sb.toString().trim()
    }

    suspend fun saveTranscript(ctx: Context, lectureId: Long, raw: String) = withContext(Dispatchers.IO) {
        val txt = StudyPrompts.normalizeTranscript(raw)
        if (txt.isBlank()) throw IllegalArgumentException("讲稿内容为空")
        val dao = dao(ctx)
        val lec = dao.lecture(lectureId) ?: throw IllegalStateException("讲义不存在")
        dao.updateLecture(lec.copy(transcript = txt, transcriptAt = System.currentTimeMillis()))
    }

    // ------------------------------------------------------------------ AI
    private suspend fun ask(ctx: Context, system: String, user: String): String {
        if (BackendApi.token(ctx).isBlank()) throw IllegalStateException("请先登录 NeoBiliLite 账号后再使用 AI")
        val msgs = JSONArray()
            .put(JSONObject().put("role", "system").put("content", system))
            .put(JSONObject().put("role", "user").put("content", user))
        val resp = BackendApi.aiChat(ctx, FEATURE, msgs)
        val text = BackendApi.extractText(resp)
        if (text.isBlank()) throw IllegalStateException("AI 没有返回有效内容，请稍后重试")
        return text.trim()
    }

    private fun stripFences(s: String): String =
        s.trim().removePrefix("```json").removePrefix("```").removeSuffix("```").trim()

    fun extractJsonArray(text: String): JSONArray? {
        val s = stripFences(text)
        val start = s.indexOf('[')
        val end = s.lastIndexOf(']')
        if (start < 0 || end <= start) return null
        return try { JSONArray(s.substring(start, end + 1)) } catch (_: Exception) { null }
    }

    private fun parseChapters(text: String): String {
        val arr = extractJsonArray(text) ?: throw IllegalStateException("章节解析失败，模型输出不是 JSON 数组")
        val out = JSONArray()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            out.put(JSONObject()
                .put("title", o.optString("title", "章节 ${i + 1}"))
                .put("summary", o.optString("summary", ""))
                .put("start_ms", o.optLong("start_ms", 0L))
                .put("end_ms", o.optLong("end_ms", 0L)))
        }
        if (out.length() == 0) throw IllegalStateException("章节解析失败：数组为空")
        return out.toString()
    }

    fun parseQuestions(lecture: StudyLecture, text: String): List<StudyQuestion> {
        val arr = extractJsonArray(text) ?: throw IllegalStateException("题目解析失败，模型输出不是 JSON 数组")
        val out = ArrayList<StudyQuestion>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val stem = o.optString("stem", "").trim()
            if (stem.isEmpty()) continue
            val type = o.optString("type", "single").lowercase().let {
                if (it in setOf("single", "multi", "judge", "fill", "correct", "short")) it else "single"
            }
            val options = o.optJSONArray("options") ?: JSONArray()
            val answer: String = when (type) {
                "single" -> JSONArray().put(o.optString("answer", "")).toString()
                "multi" -> (o.opt("answer") as? JSONArray)?.toString() ?: JSONArray().toString()
                "judge" -> {
                    val a = o.opt("answer")
                    (a == true || a == "true").toString()
                }
                else -> JSONArray().put(o.optString("answer", if (o.opt("answer") is JSONArray) o.optJSONArray("answer")!!.join(" / ") else "")).toString()
            }
            out.add(
                StudyQuestion(
                    lectureId = lecture.id, courseId = lecture.courseId, type = type, stem = stem,
                    optionsJson = options.toString(), answerJson = answer,
                    explanation = o.optString("explanation", ""), refMs = o.optLong("ref_ms", 0L)
                )
            )
        }
        return out
    }

    /** 把题目转成记忆卡（与上游「题目转卡」同思路：正面题干、背面答案 + 解析）。 */
    fun questionToCard(lec: StudyLecture, q: StudyQuestion): StudyCard {
        val ans = answerDisplay(q)
        val back = if (q.explanation.isNotBlank()) "$ans\n${q.explanation}" else ans
        return StudyCard(lectureId = lec.id, courseId = lec.courseId, front = q.stem, back = back, sourceMs = q.refMs)
    }

    fun answerDisplay(q: StudyQuestion): String {
        val raw = q.answerJson
        return try {
            when (q.type) {
                "multi" -> JSONArray(raw).let { a -> (0 until a.length()).joinToString("、") { a.optString(it) } }
                "judge" -> if (raw == "true") "正确" else "错误"
                else -> JSONArray(raw).optString(0, raw)
            }
        } catch (_: Exception) { raw }
    }

    data class GenProgress(val stage: String, val done: Int, val total: Int)

    /**
     * 一键生成该讲的全套学习资料：章节 → 摘要 → 笔记 → 脑图 → 自测题（并自动把题目转成记忆卡）。
     * 每一步成功就立刻落库，后面某一步失败也不会丢已完成的内容。
     */
    suspend fun generateAll(ctx: Context, lectureId: Long, refresh: Boolean = false, onStage: suspend (GenProgress) -> Unit = {}) = withContext(Dispatchers.IO) {
        val dao = dao(ctx)
        var lec = dao.lecture(lectureId) ?: throw IllegalStateException("讲义不存在")
        val transcript = ensureTranscript(ctx, lectureId)
        if (!refresh && lec.aiAt > 0 && lec.notesMd.isNotBlank()) throw IllegalStateException("已生成过，可点「重新生成」覆盖")
        val ctxText = StudyPrompts.context(transcript)
        var errors = ArrayList<String>()
        val steps = 5
        suspend fun step(n: Int, name: String, block: suspend () -> Unit) {
            onStage(GenProgress(name, n, steps))
            try { block() } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) {
                errors.add("$name：${e.message ?: "失败"}")
            }
        }
        step(1, "划分章节") {
            val txt = ask(ctx, StudyPrompts.SYSTEM_JSON, ctxText + "\n\n" + StudyPrompts.chaptersPrompt())
            lec = lec.copy(chaptersJson = parseChapters(txt)); dao.updateLecture(lec)
        }
        step(2, "提炼摘要") {
            val txt = ask(ctx, StudyPrompts.SYSTEM_PLAIN, ctxText + "\n\n" + StudyPrompts.summaryPrompt())
            lec = lec.copy(summary = txt); dao.updateLecture(lec)
        }
        step(3, "整理笔记") {
            val txt = ask(ctx, StudyPrompts.SYSTEM_PLAIN, ctxText + "\n\n" + StudyPrompts.notesPrompt())
            lec = lec.copy(notesMd = txt); dao.updateLecture(lec)
        }
        step(4, "生成脑图") {
            val txt = ask(ctx, StudyPrompts.SYSTEM_PLAIN, ctxText + "\n\n" + StudyPrompts.mindmapPrompt())
            lec = lec.copy(mindmapMd = stripFences(txt)); dao.updateLecture(lec)
        }
        step(5, "出题与记忆卡") {
            val txt = ask(ctx, StudyPrompts.SYSTEM_JSON, ctxText + "\n\n" + StudyPrompts.quizPrompt("recall"))
            val qs = parseQuestions(lec, txt)
            if (qs.isEmpty()) throw IllegalStateException("没有解析出题目")
            dao.deleteQuestions(lectureId)
            dao.insertQuestions(qs)
            // 题目自动转记忆卡（已有卡不重复生成）
            val existing = dao.cardsOfLecture(lectureId).map { it.front }.toSet()
            val newCards = qs.filter { it.stem !in existing }.map { questionToCard(lec, it) }
            if (newCards.isNotEmpty()) dao.insertCards(newCards)
        }
        lec = lec.copy(aiAt = System.currentTimeMillis())
        dao.updateLecture(lec)
        if (errors.isNotEmpty() && lec.notesMd.isBlank() && lec.summary.isBlank() && lec.chaptersJson == "[]") {
            throw IllegalStateException(errors.joinToString("；"))
        }
        if (errors.isNotEmpty()) throw PartialAiException(errors.joinToString("；"))
    }

    class PartialAiException(message: String) : Exception(message)

    suspend fun generateQuiz(ctx: Context, lectureId: Long, style: String): Int = withContext(Dispatchers.IO) {
        val dao = dao(ctx)
        val lec = dao.lecture(lectureId) ?: throw IllegalStateException("讲义不存在")
        val transcript = ensureTranscript(ctx, lectureId)
        val txt = ask(ctx, StudyPrompts.SYSTEM_JSON, StudyPrompts.context(transcript) + "\n\n" + StudyPrompts.quizPrompt(style))
        val qs = parseQuestions(lec, txt)
        if (qs.isEmpty()) throw IllegalStateException("没有解析出题目")
        dao.deleteQuestions(lectureId)
        dao.insertQuestions(qs)
        val existing = dao.cardsOfLecture(lectureId).map { it.front }.toSet()
        val newCards = qs.filter { it.stem !in existing }.map { questionToCard(lec, it) }
        if (newCards.isNotEmpty()) dao.insertCards(newCards)
        qs.size
    }

    suspend fun generateExtraCards(ctx: Context, lectureId: Long): Int = withContext(Dispatchers.IO) {
        val dao = dao(ctx)
        val lec = dao.lecture(lectureId) ?: throw IllegalStateException("讲义不存在")
        val transcript = ensureTranscript(ctx, lectureId)
        val txt = ask(ctx, StudyPrompts.SYSTEM_JSON, StudyPrompts.context(transcript) + "\n\n" + StudyPrompts.cardsPrompt())
        val arr = extractJsonArray(txt) ?: throw IllegalStateException("记忆卡解析失败")
        val existing = dao.cardsOfLecture(lectureId).map { it.front }.toSet()
        val cards = ArrayList<StudyCard>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val front = o.optString("front", "").trim(); val back = o.optString("back", "").trim()
            if (front.isEmpty() || back.isEmpty() || front in existing) continue
            cards.add(StudyCard(lectureId = lec.id, courseId = lec.courseId, front = front, back = back, sourceMs = o.optLong("ref_ms", 0L)))
        }
        if (cards.isNotEmpty()) dao.insertCards(cards)
        cards.size
    }

    // ------------------------------------------------------------------ 复习 / 错题
    suspend fun dueCards(ctx: Context, limit: Int = 50): List<StudyCard> = withContext(Dispatchers.IO) {
        dao(ctx).dueCards(System.currentTimeMillis(), limit)
    }

    suspend fun reviewCard(ctx: Context, cardId: Long, rating: Int) = withContext(Dispatchers.IO) {
        val dao = dao(ctx)
        val card = dao.card(cardId) ?: return@withContext
        val next = Fsrs6.review(card, rating, System.currentTimeMillis())
        dao.updateCard(card.copy(
            stability = next.stability, difficulty = next.difficulty, intervalDays = next.intervalDays,
            dueAt = next.dueAt, reps = next.reps, lapses = next.lapses, lastReviewedAt = System.currentTimeMillis()
        ))
    }

    suspend fun recordWrong(ctx: Context, q: StudyQuestion, userAnswer: String) = withContext(Dispatchers.IO) {
        val dao = dao(ctx)
        val open = dao.openWrong(q.id)
        if (open != null) dao.updateWrong(open.copy(userAnswer = userAnswer, wrongCount = open.wrongCount + 1, lastWrongAt = System.currentTimeMillis()))
        else dao.insertWrong(StudyWrong(questionId = q.id, lectureId = q.lectureId, userAnswer = userAnswer))
    }

    suspend fun resolveWrong(ctx: Context, wrongId: Long) = withContext(Dispatchers.IO) {
        val list = dao(ctx).wrongs()
        list.firstOrNull { it.id == wrongId }?.let { dao(ctx).updateWrong(it.copy(resolved = true)) }
    }
}
