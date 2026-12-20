// ============================================================================
// NeoBiliLite v2.8.0 — 深度笔记（分段 Map-Reduce，参照 BiliLearn-AI 的笔记生成思路）
// ----------------------------------------------------------------------------
// BiliLearn-AI 的做法：长视频字幕按 ~6000 字符切块（map 阶段），每块独立生成
// 「定义 → 推导 → 例题 → 结论」的小节笔记，再全局汇总（reduce 阶段）——合并重复
// 知识点、生成章节结构与复习清单。长视频不再因为上下文塞不下而被粗暴抽样丢内容。
//
// 本实现：
//   · 按 6000 字符切块（在字幕行边界断开，时间戳保留）
//   · map：每段一次 SUMMARY 请求，产出小节笔记（LLM 输出 LaTeX 公式、锚定时间戳）
//   · reduce：把所有小节合并成一份结构化总笔记（章节目录 + 易混辨析 + 复习自测）
//   · 每一步都通过 AiClient.send 正常落库，用户在笔记线程里能看到完整过程
// ============================================================================
package com.bililite.ainotes

private const val CHUNK_CHARS = 6_000
private const val REDUCE_PAYLOAD_MAX = 70_000

/** 按行边界切块：不把一句字幕切成两半，时间戳始终跟着内容走。 */
internal fun chunkTranscript(transcript: String, chunkChars: Int = CHUNK_CHARS): List<String> {
    if (transcript.length <= chunkChars) return listOf(transcript)
    val lines = transcript.split('\n')
    val chunks = mutableListOf<String>()
    val buf = StringBuilder()
    for (line in lines) {
        if (buf.isNotEmpty() && buf.length + line.length + 1 > chunkChars) {
            chunks += buf.toString()
            buf.setLength(0)
        }
        if (buf.isNotEmpty()) buf.append('\n')
        buf.append(line)
    }
    if (buf.isNotEmpty()) chunks += buf.toString()
    return chunks
}

/** v2.8.0: 供超长讲稿覆盖采样切块用（PlayerScreen 构建总结载荷时调用）。 */
fun chunkTranscriptForCoverage(transcript: String, chunkChars: Int): List<String> =
    chunkTranscript(transcript, chunkChars)

/**
 * v2.8.0: 块内均匀采样——保留块首块尾（时间锚点），中间按预算均匀抽行。
 * 与旧的"整块截断"相比，块内信息不再集中在前 4000 字符。
 */
fun sampleBlockUniformly(block: String, budget: Int): String {
    if (block.length <= budget) return block
    val lines = block.split('\n').filter { it.isNotBlank() }
    if (lines.size <= 2) return block.take(budget)
    val avgLine = (block.length / lines.size).coerceAtLeast(1)
    val targetLines = (budget / avgLine).coerceIn(2, lines.size)
    val keep = mutableListOf<String>()
    val step = lines.size.toDouble() / targetLines
    var cursor = 0.0
    while (keep.size < targetLines && cursor < lines.size) {
        keep += lines[cursor.toInt()]
        cursor += step
    }
    keep[0] = lines.first()
    keep[keep.lastIndex] = lines.last()
    return keep.joinToString("\n")
}

/**
 * 生成一份深度笔记。走与「视频总结」完全相同的 AiClient 通道（内置/自定义 API 均支持），
 * 每个小节与最终汇总都会写入笔记线程（可见、可导出 Markdown/LaTeX）。
 *
 * @param fullTranscript 带时间戳的完整讲稿（[mm:ss] 文本）
 * @param onStage 阶段提示（"深度笔记 · 第 2/6 段"）
 * @return 最终汇总笔记的 Markdown 文本
 */
suspend fun generateDeepNotes(
    client: AiClient,
    launch: AiNotesLaunch,
    fullTranscript: String,
    onStage: (String) -> Unit = {}
): String {
    if (fullTranscript.isBlank()) throw AiNotesException("没有可用的讲稿（字幕或识别稿），无法生成深度笔记")
    val chunks = chunkTranscript(fullTranscript)
    if (chunks.size == 1) {
        // 短视频：单次成稿（仍是结构化模板），没必要多跑一次请求
        onStage("深度笔记 · 成稿")
        val r = client.send(
            bvid = launch.bvid, cid = launch.cid, title = launch.title,
            prompt = DEEP_SINGLE_PROMPT, mode = AiRequestMode.SUMMARY,
            subtitleText = chunks[0]
        )
        return r.reply
    }
    val sections = mutableListOf<String>()
    chunks.forEachIndexed { index, chunk ->
        onStage("深度笔记 · 第 ${index + 1}/${chunks.size} 段")
        val r = client.send(
            bvid = launch.bvid, cid = launch.cid, title = launch.title,
            prompt = "$DEEP_SECTION_PROMPT（本段为第 ${index + 1}/${chunks.size} 段，" +
                "时间戳继续沿用讲稿里的 [mm:ss] 标记）",
            mode = AiRequestMode.SUMMARY,
            subtitleText = chunk
        )
        sections += r.reply
    }
    onStage("深度笔记 · 汇总")
    val merged = sections.joinToString("\n\n---\n\n")
    val final = client.send(
        bvid = launch.bvid, cid = launch.cid, title = launch.title,
        prompt = DEEP_REDUCE_PROMPT,
        mode = AiRequestMode.SUMMARY,
        subtitleText = merged.take(REDUCE_PAYLOAD_MAX)
    )
    return final.reply
}

/** 小节模板：结构化组织而不是字幕堆砌（BiliLearn-AI 学科模板的通用版）。 */
private const val DEEP_SECTION_PROMPT = "请把这段讲稿整理成小节学习笔记：" +
    "按「定义 → 推导/过程 → 例题/演示 → 结论」组织；" +
    "数学/物理等公式一律用 LaTeX（行内 \$...\$，独立公式 \$\$...\$\$）；" +
    "每个知识点末尾用 (mm:ss) 标注它出现的视频时间；只输出笔记正文。"

/** 单段成稿模板（短视频）。 */
private const val DEEP_SINGLE_PROMPT = "请把整个视频整理成一份结构化学习笔记：" +
    "生成章节目录，每章按「定义 → 推导/过程 → 例题/演示 → 结论」组织；" +
    "公式一律用 LaTeX；知识点标注视频时间；文末附 5 条复习自测题。只输出笔记正文。"

/** 汇总（reduce）模板。 */
private const val DEEP_REDUCE_PROMPT = "下面是各小节的分段笔记。请合并成一份完整的深度学习笔记：" +
    "1) 去除重复知识点、统一术语与编号；2) 生成章节目录与建议学习起点；" +
    "3) 补一节「易混概念辨析」；4) 文末生成 5 条复习自测题（附答案）；" +
    "保留全部时间戳与 LaTeX 公式。只输出笔记正文。"
