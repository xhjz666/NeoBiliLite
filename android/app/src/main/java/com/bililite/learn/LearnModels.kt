// ============================================================================
// NeoBiliLite v3.0.0 — BiliLearn-AI 结构化笔记数据模型
// ----------------------------------------------------------------------------
// 完整移植 yxyusage/BiliLearn-AI 的笔记 JSON 契约（backend/app/services/prompts.py）：
//   章节 chapters → 小节 sections（type/heading/time_stamp/important）
//                → 内容块 blocks（text/formula/steps/list/code/table/quote/heading）
//   考点 exam_points、箭头脑图 mindmap（节点 id = t_HHMMSS，可点击跳转视频）
//   阶梯自测 quiz（basic/medium/advanced × single/judge/fill/calc + AI 逐题批改）
//   复盘 review（薄弱点 + 复习时间点 + 艾宾浩斯计划）、错题本、变式题
//   英语专项 words/pronunciations、精听听写 dictation（cloze）
// ============================================================================
package com.bililite.learn

import org.json.JSONArray
import org.json.JSONObject

// ---------------------------------------------------------------- 内容块
data class LearnBlock(
    val type: String,            // text/formula/steps/list/code/table/quote/heading
    val content: String = "",    // text/formula/code/quote/heading
    val items: List<String> = emptyList(),   // steps/list
    val ordered: Boolean = false,            // list
    val language: String = "",               // code
    val headers: List<String> = emptyList(), // table
    val rows: List<List<String>> = emptyList(), // table
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("type", type)
        if (content.isNotEmpty()) put("content", content)
        if (items.isNotEmpty()) put("items", JSONArray(items))
        if (type == "list") put("ordered", ordered)
        if (language.isNotEmpty()) put("language", language)
        if (headers.isNotEmpty()) put("headers", JSONArray(headers))
        if (rows.isNotEmpty()) put("rows", JSONArray(rows.map { JSONArray(it) }))
    }

    companion object {
        fun fromJson(o: JSONObject): LearnBlock {
            fun strArr(name: String): List<String> {
                val arr = o.optJSONArray(name) ?: return emptyList()
                return (0 until arr.length()).mapNotNull { arr.optString(it).takeIf { s -> s.isNotEmpty() } }
            }
            val rows = mutableListOf<List<String>>()
            o.optJSONArray("rows")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val line = arr.optJSONArray(i) ?: continue
                    rows += (0 until line.length()).map { line.optString(it) }
                }
            }
            return LearnBlock(
                type = o.optString("type", "text"),
                content = o.optString("content"),
                items = strArr("items"),
                ordered = o.optBoolean("ordered", false),
                language = o.optString("language"),
                headers = strArr("headers"),
                rows = rows,
            )
        }
    }
}

// ---------------------------------------------------------------- 小节
data class LearnSection(
    val type: String,          // definition/concept/derivation/example/code/comparison/conclusion/keypoints
    val heading: String,
    val timeStamp: String,     // HH:MM:SS，来自字幕，禁止编造
    val important: Boolean,
    val blocks: List<LearnBlock>,
) {
    /** 时间戳 → 秒（脑图节点与时间戳链共用）。 */
    val timeSec: Long get() = parseHms(timeStamp)

    fun toJson(): JSONObject = JSONObject().apply {
        put("type", type); put("heading", heading); put("time_stamp", timeStamp)
        put("important", important)
        put("blocks", JSONArray(blocks.map { it.toJson() }))
    }

    companion object {
        fun fromJson(o: JSONObject): LearnSection = LearnSection(
            type = o.optString("type", "concept"),
            heading = o.optString("heading"),
            timeStamp = o.optString("time_stamp"),
            important = o.optBoolean("important", false),
            blocks = o.optJSONArray("blocks")?.let { arr ->
                (0 until arr.length()).mapNotNull { arr.optJSONObject(it)?.let(LearnBlock::fromJson) }
            } ?: emptyList(),
        )
    }
}

// ---------------------------------------------------------------- 章节
data class LearnChapter(
    val title: String,
    val timeStamp: String,
    val intro: String,
    val sections: List<LearnSection>,
    val summary: String,
    val keyPoints: List<String>,
) {
    val timeSec: Long get() = parseHms(timeStamp)

    fun toJson(): JSONObject = JSONObject().apply {
        put("title", title); put("time_stamp", timeStamp); put("intro", intro)
        put("sections", JSONArray(sections.map { it.toJson() }))
        put("summary", summary); put("key_points", JSONArray(keyPoints))
    }

    companion object {
        fun fromJson(o: JSONObject): LearnChapter = LearnChapter(
            title = o.optString("title"),
            timeStamp = o.optString("time_stamp"),
            intro = o.optString("intro"),
            sections = o.optJSONArray("sections")?.let { arr ->
                (0 until arr.length()).mapNotNull { arr.optJSONObject(it)?.let(LearnSection::fromJson) }
            } ?: emptyList(),
            summary = o.optString("summary"),
            keyPoints = o.optJSONArray("key_points")?.let { a -> (0 until a.length()).mapNotNull { a.optString(it) } } ?: emptyList(),
        )
    }
}

// ---------------------------------------------------------------- 自测题
data class LearnQuiz(
    val no: Int,
    val difficulty: String,    // basic/medium/advanced
    val type: String,          // single/judge/fill/calc/short
    val stem: String,
    val options: List<String>,
    val answer: String,
    val explanation: String,
    val knowledgePoint: String,
    val timeStamp: String,
    // 本地作答状态
    var userAnswer: String = "",
    var correct: Boolean? = null,
    var feedback: String = "",
) {
    val timeSec: Long get() = parseHms(timeStamp)
    val tierLabel: String get() = when (difficulty) {
        "basic" -> "基础"; "medium" -> "中档"; "advanced" -> "拔高"; else -> difficulty
    }
    val typeLabel: String get() = when (type) {
        "single" -> "单选"; "judge" -> "判断"; "fill" -> "填空"; "calc" -> "计算"; "short" -> "简答"; else -> type
    }

    fun toJson(): JSONObject = JSONObject().apply {
        put("no", no); put("difficulty", difficulty); put("type", type)
        put("stem", stem)
        if (options.isNotEmpty()) put("options", JSONArray(options))
        put("answer", answer); put("explanation", explanation)
        put("knowledge_point", knowledgePoint); put("time_stamp", timeStamp)
        if (userAnswer.isNotEmpty()) put("user_answer", userAnswer)
        correct?.let { put("correct", it) }
        if (feedback.isNotEmpty()) put("feedback", feedback)
    }

    companion object {
        fun fromJson(o: JSONObject): LearnQuiz = LearnQuiz(
            no = o.optInt("no", 0),
            difficulty = o.optString("difficulty", "basic"),
            type = o.optString("type", "single"),
            stem = o.optString("stem"),
            options = o.optJSONArray("options")?.let { a -> (0 until a.length()).mapNotNull { a.optString(it) } } ?: emptyList(),
            answer = o.optString("answer"),
            explanation = o.optString("explanation"),
            knowledgePoint = o.optString("knowledge_point"),
            timeStamp = o.optString("time_stamp"),
            userAnswer = o.optString("user_answer"),
            correct = if (o.has("correct")) o.optBoolean("correct") else null,
            feedback = o.optString("feedback"),
        )
    }
}

// ---------------------------------------------------------------- 复盘（薄弱点 + 艾宾浩斯）
data class LearnWeakPoint(
    val point: String,
    val reason: String,
    val priority: String,     // high/medium/low
    val replayTimestamps: List<String>,
    val suggestion: String,
) {
    val timeSecs: List<Long> get() = replayTimestamps.map { parseHms(it) }
    fun toJson(): JSONObject = JSONObject().apply {
        put("point", point); put("reason", reason); put("priority", priority)
        put("replay_timestamps", JSONArray(replayTimestamps)); put("suggestion", suggestion)
    }
    companion object {
        fun fromJson(o: JSONObject): LearnWeakPoint = LearnWeakPoint(
            point = o.optString("point"), reason = o.optString("reason"),
            priority = o.optString("priority", "medium"),
            replayTimestamps = o.optJSONArray("replay_timestamps")?.let { a -> (0 until a.length()).mapNotNull { a.optString(it) } } ?: emptyList(),
            suggestion = o.optString("suggestion"),
        )
    }
}

data class LearnReview(
    val summary: String,
    val weakPoints: List<LearnWeakPoint>,
    val generatedAtMs: Long,
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("summary", summary)
        put("weak_points", JSONArray(weakPoints.map { it.toJson() }))
        put("generated_at", generatedAtMs)
    }
    companion object {
        fun fromJson(o: JSONObject): LearnReview = LearnReview(
            summary = o.optString("summary"),
            weakPoints = o.optJSONArray("weak_points")?.let { a ->
                (0 until a.length()).mapNotNull { a.optJSONObject(it)?.let(LearnWeakPoint::fromJson) }
            } ?: emptyList(),
            generatedAtMs = o.optLong("generated_at", 0L),
        )
    }
}

// ---------------------------------------------------------------- 英语专项
data class LearnWord(
    val word: String, val phonetic: String, val meaning: String,
    val sentence: String, val timeStamp: String,
) {
    val timeSec: Long get() = parseHms(timeStamp)
}

data class LearnDictation(
    val sentence: String,
    val blanks: List<String>,
    val answers: List<String>,
    val translation: String,
    val hint: String,
    val timeStamp: String,
) {
    val timeSec: Long get() = parseHms(timeStamp)
}

// ---------------------------------------------------------------- 错题记录（跨笔记全局错题本）
data class LearnWrongRecord(
    val bvid: String,
    val videoTitle: String,
    val quiz: LearnQuiz,
    val wrongAtMs: Long,
)

// ---------------------------------------------------------------- 总笔记
data class LearnNote(
    val bvid: String,
    val cid: Long,
    val title: String,
    val subject: String,          // general/english/math/cs/liberal
    val createdAtMs: Long,
    val updatedAtMs: Long,
    var summary: String = "",
    var chapters: List<LearnChapter> = emptyList(),
    var examPoints: List<String> = emptyList(),
    var mindmap: List<String> = emptyList(),   // mermaid 行，节点 id = t_HHMMSS
    var quiz: List<LearnQuiz> = emptyList(),
    var review: LearnReview? = null,
    var words: List<LearnWord> = emptyList(),
    var pronunciations: List<String> = emptyList(),
    var dictation: List<LearnDictation> = emptyList(),
    /** v3.5.3: 学习状态 unread 未学 / learning 学习中 / done 已学完 */
    var status: String = "unread",
) {
    /** 笔记内所有时间戳锚点（章节 + 小节 + 考点跳转用）。 */
    val anchors: List<Pair<String, Long>>
        get() = (chapters.map { it.timeStamp to it.timeSec } +
                chapters.flatMap { ch -> ch.sections.map { s -> s.timeStamp to s.timeSec } })
            .filter { it.second > 0L }.distinctBy { it.second }

    fun toJson(): JSONObject = JSONObject().apply {
        put("bvid", bvid); put("cid", cid); put("title", title); put("subject", subject)
        put("created_at", createdAtMs); put("updated_at", updatedAtMs)
        put("summary", summary)
        put("chapters", JSONArray(chapters.map { it.toJson() }))
        put("exam_points", JSONArray(examPoints))
        put("mindmap", JSONArray(mindmap))
        put("quiz", JSONArray(quiz.map { it.toJson() }))
        review?.let { put("review", it.toJson()) }
        put("words", JSONArray(words.map { w ->
            JSONObject().put("word", w.word).put("phonetic", w.phonetic).put("meaning", w.meaning)
                .put("sentence", w.sentence).put("time_stamp", w.timeStamp)
        }))
        put("pronunciations", JSONArray(pronunciations))
        put("dictation", JSONArray(dictation.map { d ->
            JSONObject().put("sentence", d.sentence).put("blanks", JSONArray(d.blanks))
                .put("answers", JSONArray(d.answers)).put("translation", d.translation)
                .put("hint", d.hint).put("time_stamp", d.timeStamp)
        }))
        put("status", status)
    }

    companion object {
        fun fromJson(o: JSONObject): LearnNote {
            fun strList(name: String): List<String> =
                o.optJSONArray(name)?.let { a -> (0 until a.length()).mapNotNull { a.optString(it) } } ?: emptyList()
            return LearnNote(
                bvid = o.optString("bvid"), cid = o.optLong("cid", 0L),
                title = o.optString("title"), subject = o.optString("subject", "general"),
                createdAtMs = o.optLong("created_at", 0L), updatedAtMs = o.optLong("updated_at", 0L),
                summary = o.optString("summary"),
                chapters = o.optJSONArray("chapters")?.let { a ->
                    (0 until a.length()).mapNotNull { a.optJSONObject(it)?.let(LearnChapter::fromJson) }
                } ?: emptyList(),
                examPoints = strList("exam_points"),
                mindmap = strList("mindmap"),
                quiz = o.optJSONArray("quiz")?.let { a ->
                    (0 until a.length()).mapNotNull { a.optJSONObject(it)?.let(LearnQuiz::fromJson) }
                } ?: emptyList(),
                review = o.optJSONObject("review")?.let(LearnReview::fromJson),
                words = o.optJSONArray("words")?.let { a ->
                    (0 until a.length()).mapNotNull { i ->
                        a.optJSONObject(i)?.let { obj ->
                            LearnWord(obj.optString("word"), obj.optString("phonetic"),
                                obj.optString("meaning"), obj.optString("sentence"), obj.optString("time_stamp"))
                        }
                    }
                } ?: emptyList(),
                pronunciations = strList("pronunciations"),
                dictation = o.optJSONArray("dictation")?.let { a ->
                    (0 until a.length()).mapNotNull { d ->
                        a.optJSONObject(d)?.let { obj ->
                            fun strArr(name: String): List<String> =
                                obj.optJSONArray(name)?.let { x -> (0 until x.length()).mapNotNull { x.optString(it) } } ?: emptyList()
                            LearnDictation(obj.optString("sentence"), strArr("blanks"), strArr("answers"),
                                obj.optString("translation"), obj.optString("hint"), obj.optString("time_stamp"))
                        }
                    }
                } ?: emptyList(),
                status = o.optString("status", "unread").ifBlank { "unread" },
            )
        }
    }
}

/** HH:MM:SS（或 MM:SS）→ 秒。非法输入返回 0。 */
fun parseHms(s: String): Long = try {
    val parts = s.trim().split(":").map { it.trim().toLong() }
    when (parts.size) {
        3 -> parts[0] * 3600 + parts[1] * 60 + parts[2]
        2 -> parts[0] * 60 + parts[1]
        else -> 0L
    }
} catch (_: Exception) { 0L }

/** 秒 → HH:MM:SS（字幕时间戳统一格式）。 */
fun formatHms(totalSec: Long): String {
    val s = totalSec.coerceAtLeast(0L)
    return "%02d:%02d:%02d".format(s / 3600, (s % 3600) / 60, s % 60)
}

/** 学科列表（与 BiliLearn-AI SUBJECTS 一致）。 */
object LearnSubjects {
    val entries = listOf(
        "general" to "通用课程",
        "english" to "英语",
        "math" to "数理类（高数/线代/概率论/物理）",
        "cs" to "计算机类（组成原理/数据结构/算法/编程）",
        "liberal" to "文科类",
    )
    fun label(id: String): String = entries.firstOrNull { it.first == id }?.second ?: "通用课程"
}
