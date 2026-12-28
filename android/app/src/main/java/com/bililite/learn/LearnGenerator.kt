// ============================================================================
// NeoBiliLite v3.0.0 — BiliLearn-AI 生成管线（map-reduce）
// ----------------------------------------------------------------------------
// 对应原仓库 backend/app/services/note_generator.py 的完整流程：
//   字幕 → 6000 字符按行切块 → 逐段 chunk_prompt 生成小节 → reduce_prompt 汇总
//   （章节 + 概述 + 考点 + 箭头脑图）→ 可继续生成：阶梯自测 / 逐题批改 / 变式题 /
//   复盘 / 英语专项 / 精听听写 / 换种讲法 / 基于笔记的答疑。
// 所有 JSON 输出都做容错解析（剥代码围栏、截取首尾大括号）。
// ============================================================================
package com.bililite.learn

import com.bililite.ainotes.AiClient
import com.bililite.ainotes.AiRequestMode
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

class LearnException(message: String, cause: Throwable? = null) : Exception(message, cause)

object LearnGenerator {

    /** 按行边界切块：不把一句字幕切成两半，时间戳始终跟着内容走（对齐 note_generator.py 的分块策略）。 */
    internal fun chunkTranscript(transcript: String, chunkChars: Int = 6000): List<String> {
        if (transcript.length <= chunkChars) return listOf(transcript)
        val lines = transcript.split('\n')
        val chunks = mutableListOf<String>()
        val buf = StringBuilder()
        for (line in lines) {
            if (buf.isNotEmpty() && buf.length + line.length + 1 > chunkChars) {
                chunks += buf.toString(); buf.setLength(0)
            }
            if (buf.isNotEmpty()) buf.append('\n')
            buf.append(line)
        }
        if (buf.isNotEmpty()) chunks += buf.toString()
        return chunks
    }

    /**
     * 一次 AI 调用：发送 prompt，拿到纯文本回复并做 JSON 容错解析。
     *
     * v3.6.3 修复「进度一直卡在 4%」：
     *  1. 旧版不传 onThinking/onStage，等待期间界面完全没有反馈——推理模型可能先思考几分钟，
     *     用户只看到 4% 一动不动，误以为卡死。现在把思考增量透出成 stage 文案。
     *  2. 旧版没有任何超时保护：上游挂住时任务会永远停在第一段。现在单次调用 6 分钟硬超时，
     *     超时抛明确错误，任务转 failed 并提示重试，而不是无限等待。
     */
    private suspend fun askJson(
        client: AiClient, bvid: String, cid: Long, title: String,
        prompt: String,
        onStage: (String) -> Unit = {},
    ): JSONObject = try {
        val res = kotlinx.coroutines.withTimeout(ASK_TIMEOUT_MS) {
            client.send(
                bvid = bvid, cid = cid, title = title,
                prompt = LearnPrompts.SYSTEM_PROMPT + "\n\n" + prompt,
                mode = AiRequestMode.LEARN,
                onStage = onStage,
                onThinking = { delta ->
                    // 思考阶段不产出 JSON，但要让用户看见「还在跑」
                    onStage("模型正在思考 · ${delta.length} 字")
                },
            )
        }
        if (res.truncated) throw LearnException("AI 返回不完整，请重试")
        parseJsonObject(res.reply)
    } catch (e: kotlinx.coroutines.TimeoutCancellationException) {
        throw LearnException("模型响应超时（超过 6 分钟），请重试或换一个更快的模型", e)
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (e: LearnException) {
        throw e
    } catch (e: Exception) {
        throw LearnException(e.message ?: "AI 请求失败", e)
    }

    /** 单次 AI 调用硬超时。 */
    private const val ASK_TIMEOUT_MS = 6 * 60 * 1000L

    /**
     * 等待 AI 期间的心跳进度：从 [from] 缓慢线性爬到 [to]，请求返回后立即停止。
     * 只用于「不要让用户以为卡死」，真实进度仍以请求返回时的区间终点为准。
     */
    private suspend fun <T> withProgressHeartbeat(
        from: Float, to: Float, onProgress: (Float) -> Unit, block: suspend () -> T
    ): T = kotlinx.coroutines.coroutineScope {
        val ticker = launch {
            val startAt = System.currentTimeMillis()
            val span = 90_000L  // 90 秒爬满区间，够慢但能看出在动
            while (true) {
                kotlinx.coroutines.delay(1000)
                val ratio = ((System.currentTimeMillis() - startAt).toFloat() / span).coerceIn(0f, 1f)
                onProgress(from + (to - from) * ratio)
            }
        }
        try {
            block()
        } finally {
            ticker.cancel()
        }
    }

    /** 模型回复 → JSONObject：剥 ```json 围栏、截取首尾大括号。 */
    internal fun parseJsonObject(reply: String): JSONObject {
        var text = reply.trim()
        val fence = Regex("```(?:json)?\\s*([\\s\\S]*?)```").find(text)
        if (fence != null) text = fence.groupValues[1].trim()
        val start = text.indexOf('{')
        val end = text.lastIndexOf('}')
        if (start < 0 || end <= start) throw LearnException("模型没有返回合法 JSON")
        return JSONObject(text.substring(start, end + 1))
    }

    // ---------------------------------------------------------------- 生成笔记主体
    /**
     * map-reduce：逐段小节 → 汇总章节。onStage 用于界面进度（第 x/y 段）。
     */
    suspend fun generateNote(
        client: AiClient, bvid: String, cid: Long, title: String,
        subject: String, transcript: String,
        onStage: (String) -> Unit = {},
        onProgress: (Float) -> Unit = {},
    ): LearnNote {
        if (transcript.isBlank()) throw LearnException("没有可用字幕，无法生成学习笔记")
        val chunks = chunkTranscript(transcript)
        val sectionJsons = mutableListOf<JSONObject>()
        onProgress(0.04f)
        // v3.6.3: 每段占 [from, to] 的进度区间。等待模型期间用心跳把进度缓慢推到
        // 区间内的 90%，请求真正返回后再跳到区间末尾——这样即使某个分段要跑几分钟，
        // 界面上的百分比也在动，不会「一直卡在 4%」。
        chunks.forEachIndexed { index, chunk ->
            val from = 0.06f + 0.68f * index / chunks.size
            val to = 0.06f + 0.68f * (index + 1) / chunks.size
            onStage("分段整理 ${index + 1}/${chunks.size}…")
            onProgress(from)
            val obj = withProgressHeartbeat(from, (from + (to - from) * 0.9f), onProgress) {
                askJson(client, bvid, cid, title,
                    LearnPrompts.chunk(subject, chunk, index + 1, chunks.size), onStage)
            }
            val arr = obj.optJSONArray("sections") ?: JSONArray()
            for (i in 0 until arr.length()) arr.optJSONObject(i)?.let { sectionJsons += it }
            onProgress(to)
        }
        if (sectionJsons.isEmpty()) throw LearnException("分段结果为空，请重试")

        onStage("汇总章节与脑图…")
        onProgress(0.76f)
        // 段落摘要喂给 reduce：只带 heading/type/time_stamp/important，控制上下文长度
        val digest = JSONArray().apply {
            sectionJsons.take(60).forEach { s ->
                put(JSONObject().put("type", s.optString("type")).put("heading", s.optString("heading"))
                    .put("time_stamp", s.optString("time_stamp")).put("important", s.optBoolean("important", false))
                    .put("blocks", s.optJSONArray("blocks") ?: JSONArray()))
            }
        }
        val reduced = askJson(client, bvid, cid, title,
            LearnPrompts.reduce(subject, digest.toString(), title), onStage)

        val now = System.currentTimeMillis()
        val note = LearnNote(
            bvid = bvid, cid = cid, title = reduced.optString("title").ifBlank { title },
            subject = subject, createdAtMs = now, updatedAtMs = now,
            summary = reduced.optString("summary"),
            chapters = reduced.optJSONArray("chapters")?.let { a ->
                (0 until a.length()).mapNotNull { it2 -> a.optJSONObject(it2)?.let(LearnChapter::fromJson) }
            } ?: emptyList(),
            examPoints = reduced.optJSONArray("exam_points")?.let { a -> (0 until a.length()).mapNotNull { a.optString(it) } } ?: emptyList(),
            mindmap = reduced.optJSONArray("mindmap")?.let { a -> (0 until a.length()).mapNotNull { a.optString(it) } } ?: emptyList(),
        )
        if (note.chapters.isEmpty()) throw LearnException("汇总结果为空，请重试")
        onProgress(0.88f)
        // v3.5.3: 英语课程自动补齐词汇/语音现象与精听听写；并发生成失败不拖垮主笔记。
        if (subject == "english") {
            var enriched = note
            try {
                onStage("生成核心词汇与语音现象…")
                onProgress(0.9f)
                enriched = englishExtras(client, note, transcript)
            } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { }
            try {
                onStage("生成精听听写练习…")
                onProgress(0.95f)
                val dict = dictation(client, enriched, transcript)
                if (dict.isNotEmpty()) enriched = enriched.copy(dictation = dict)
            } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { }
            onProgress(0.99f)
            return enriched
        }
        return note
    }

    // ---------------------------------------------------------------- 阶梯自测
    suspend fun generateQuiz(
        client: AiClient, note: LearnNote, perTier: Int = 3,
        onStage: (String) -> Unit = {},
    ): List<LearnQuiz> {
        onStage("生成阶梯自测题…")
        val obj = askJson(client, note.bvid, note.cid, note.title,
            LearnPrompts.quiz(note.subject, compactJson(note), perTier))
        val arr = obj.optJSONArray("questions") ?: return emptyList()
        val out = mutableListOf<LearnQuiz>()
        for (i in 0 until arr.length()) {
            arr.optJSONObject(i)?.let { q ->
                out += LearnQuiz(
                    no = out.size + 1,
                    difficulty = q.optString("difficulty", "basic"),
                    type = q.optString("type", "single"),
                    stem = q.optString("stem"),
                    options = q.optJSONArray("options")?.let { a -> (0 until a.length()).mapNotNull { a.optString(it) } } ?: emptyList(),
                    answer = q.optString("answer"),
                    explanation = q.optString("explanation"),
                    knowledgePoint = q.optString("knowledge_point"),
                    timeStamp = q.optString("time_stamp"),
                )
            }
        }
        return out
    }

    // ---------------------------------------------------------------- 逐题 AI 批改
    suspend fun judge(client: AiClient, note: LearnNote, quiz: LearnQuiz, userAnswer: String): Pair<Boolean, String> {
        val obj = askJson(client, note.bvid, note.cid, note.title,
            LearnPrompts.quizJudge(quiz.stem, quiz.type, quiz.options, quiz.answer, userAnswer, quiz.knowledgePoint))
        return obj.optBoolean("correct", false) to obj.optString("feedback")
    }

    /** 已批改题目的进一步讲解（quiz_explain_prompt）。 */
    suspend fun explain(client: AiClient, note: LearnNote, quiz: LearnQuiz, isCorrect: Boolean): String {
        val obj = askJson(client, note.bvid, note.cid, note.title,
            LearnPrompts.quizExplain(quiz.stem, quiz.options, quiz.answer, isCorrect))
        return obj.optString("feedback")
    }

    // ---------------------------------------------------------------- 变式题
    suspend fun variant(client: AiClient, note: LearnNote, quiz: LearnQuiz): LearnQuiz? {
        val obj = askJson(client, note.bvid, note.cid, note.title,
            LearnPrompts.variant(note.subject, compactJson(note), quiz.toJson().toString()))
        if (!obj.has("stem")) return null
        return LearnQuiz(
            no = 0, difficulty = quiz.difficulty, type = obj.optString("type", quiz.type),
            stem = obj.optString("stem"),
            options = obj.optJSONArray("options")?.let { a -> (0 until a.length()).mapNotNull { a.optString(it) } } ?: emptyList(),
            answer = obj.optString("answer"), explanation = obj.optString("explanation"),
            knowledgePoint = obj.optString("knowledge_point").ifBlank { quiz.knowledgePoint },
            timeStamp = obj.optString("time_stamp").ifBlank { quiz.timeStamp },
        )
    }

    // ---------------------------------------------------------------- 复盘
    suspend fun review(client: AiClient, note: LearnNote, wrong: List<LearnWrongRecord>): LearnReview {
        val wrongJson = JSONArray().apply {
            wrong.forEach { rec ->
                put(JSONObject().put("stem", rec.quiz.stem).put("user_answer", rec.quiz.userAnswer)
                    .put("answer", rec.quiz.answer).put("knowledge_point", rec.quiz.knowledgePoint)
                    .put("time_stamp", rec.quiz.timeStamp))
            }
        }
        val obj = askJson(client, note.bvid, note.cid, note.title,
            LearnPrompts.review(compactJson(note), wrongJson.toString()))
        val weak = obj.optJSONArray("weak_points")?.let { a ->
            (0 until a.length()).mapNotNull { a.optJSONObject(it)?.let(LearnWeakPoint::fromJson) }
        } ?: emptyList()
        return LearnReview(obj.optString("summary"), weak, System.currentTimeMillis())
    }

    // ---------------------------------------------------------------- 英语专项
    suspend fun englishExtras(client: AiClient, note: LearnNote, transcript: String): LearnNote {
        val obj = askJson(client, note.bvid, note.cid, note.title,
            LearnPrompts.englishExtras(transcript, compactJson(note)))
        val words = obj.optJSONArray("words")?.let { a ->
            (0 until a.length()).mapNotNull { w ->
                a.optJSONObject(w)?.let { o ->
                    LearnWord(o.optString("word"), o.optString("phonetic"), o.optString("meaning"),
                        o.optString("sentence"), o.optString("time_stamp"))
                }
            }
        } ?: emptyList()
        val pron = obj.optJSONArray("pronunciations")?.let { a ->
            (0 until a.length()).mapNotNull { p ->
                a.optJSONObject(p)?.let { o -> "${o.optString("phenomenon")}：${o.optString("sentence")}（${o.optString("time_stamp")}）" }
            }
        } ?: emptyList()
        return LearnNote(
            bvid = note.bvid, cid = note.cid, title = note.title, subject = note.subject,
            createdAtMs = note.createdAtMs, updatedAtMs = System.currentTimeMillis(),
            summary = note.summary, chapters = note.chapters, examPoints = note.examPoints,
            mindmap = note.mindmap, quiz = note.quiz, review = note.review,
            words = words, pronunciations = pron, dictation = note.dictation,
            status = note.status,
        )
    }

    // ---------------------------------------------------------------- 精听听写
    suspend fun dictation(client: AiClient, note: LearnNote, transcript: String): List<LearnDictation> {
        val obj = askJson(client, note.bvid, note.cid, note.title, LearnPrompts.dictation(transcript))
        val arr = obj.optJSONArray("items") ?: return emptyList()
        return (0 until arr.length()).mapNotNull { d ->
            arr.optJSONObject(d)?.let { o ->
                fun strArr(name: String): List<String> =
                    o.optJSONArray(name)?.let { a -> (0 until a.length()).mapNotNull { a.optString(it) } } ?: emptyList()
                LearnDictation(o.optString("sentence"), strArr("blanks"), strArr("answers"),
                    o.optString("translation"), o.optString("hint"), o.optString("time_stamp"))
            }
        }
    }

    // ---------------------------------------------------------------- 换种讲法 / 答疑（Markdown 输出，不走 JSON 解析）
    suspend fun reExplain(client: AiClient, note: LearnNote, sectionText: String, onDelta: (String) -> Unit = {}): String =
        askText(client, note, LearnPrompts.reExplain(sectionText, compactJson(note)), onDelta)

    suspend fun chat(client: AiClient, note: LearnNote, question: String, history: String, onDelta: (String) -> Unit = {}): String =
        askText(client, note, LearnPrompts.chat(question, compactJson(note), history), onDelta)

    private suspend fun askText(
        client: AiClient, note: LearnNote, prompt: String, onDelta: (String) -> Unit
    ): String {
        val sb = StringBuilder()
        val res = client.send(
            bvid = note.bvid, cid = note.cid, title = note.title,
            prompt = prompt.replace("@@SYSTEM@@", "【系统身份】").replace("@@USER@@", "\n\n【任务】"),
            mode = AiRequestMode.LEARN, onDelta = { delta -> sb.append(delta); onDelta(delta) }
        )
        return res.reply.ifBlank { sb.toString() }
    }

    /** 紧凑版笔记 JSON：切块后去掉 block 的长 content，供 quiz/variant 等提示词使用。 */
    internal fun compactJson(note: LearnNote): String {
        val root = JSONObject()
        root.put("title", note.title)
        root.put("summary", note.summary)
        root.put("exam_points", JSONArray(note.examPoints))
        val chapters = JSONArray()
        note.chapters.forEach { ch ->
            val secArr = JSONArray()
            ch.sections.forEach { sec ->
                secArr.put(JSONObject().put("type", sec.type).put("heading", sec.heading)
                    .put("time_stamp", sec.timeStamp).put("important", sec.important)
                    .put("blocks", JSONArray(sec.blocks.map { it.toJson() })))
            }
            chapters.put(JSONObject().put("title", ch.title).put("time_stamp", ch.timeStamp)
                .put("summary", ch.summary).put("key_points", JSONArray(ch.keyPoints))
                .put("sections", secArr))
        }
        root.put("chapters", chapters)
        return root.toString()
    }

    /** 统计错误率档位文案（复盘页用）。 */
    fun tierNote(total: Int, correct: Int): String =
        "自测 $total 题，答对 $correct 题（正确率 ${if (total == 0) 0 else correct * 100 / total}%）"
        .let { text -> if (total > 0 && correct * 10 / total >= 8) "$text · 掌握扎实" else text }

}
