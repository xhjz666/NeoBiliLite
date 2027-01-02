package com.bililite.study

/**
 * v3.7.3：学习工作台提示词（照搬 CoursePilot / MIT 的教材精编提示词，保持口径与产出格式一致）。
 * 讲稿统一是 "[mm:ss] 文本" 格式，模型输出里带时间戳时可直接点击跳转。
 */
object StudyPrompts {
    private const val FORMULA_RULE =
        "数学、物理、化学公式写成 LaTeX：行内用 \\( ... \\)，独立的长公式用 \\[ ... \\]；只把公式部分写成 LaTeX，其余照常写中文，不要整句包成公式。"

    private const val CONTEXT_HEADER =
        "以下是课程视频的完整内容（每行格式 [mm:ss] 文本）。标了 (板书) 的行是课件页上认出来的文字，其余是老师讲的话。定义、公式、术语的写法以板书为准，理解、举例与推导以讲稿为准；板书文字可能有识别错漏，明显不通就以讲稿为准：\n"

    fun context(transcript: String): String = CONTEXT_HEADER + transcript

    const val SYSTEM_JSON = "你是课程结构分析助手。只输出 JSON 数组，不要任何解释或代码围栏。"
    const val SYSTEM_PLAIN = "你是资深课程助教，擅长把课堂内容整理成可复习的结构化笔记。只输出要求的内容，不要寒暄。"

    fun chaptersPrompt(): String =
        "通读整篇字幕，按讲解主题的自然切换把视频划分为 4-8 个章节，覆盖从开头到结尾、不留空档。" +
            "输出 JSON 数组，每项 {\"title\":不超过 14 字的精炼标题,\"summary\":一句话说明这一段具体讲了什么," +
            "\"start_ms\":整数,\"end_ms\":整数}。要求：" +
            "1. 章节按时间升序排列，互不重叠；前一章的 end_ms 等于后一章的 start_ms。" +
            "2. 第一章 start_ms 从视频开头附近开始，最后一章 end_ms 接近视频结尾。" +
            "3. start_ms/end_ms 取自字幕里对应句子的毫秒时间，不要凭空编造。" +
            "4. 标题要具体，写出该段的主题，避免「介绍」「内容」这类空泛词。"

    fun summaryPrompt(): String =
        "为这段课程视频写一份整体摘要，帮助学习者快速把握全貌。结构：" +
            "先用 2-3 句话概括视频主旨与讲了什么（一段文字，写清主题和落点）；" +
            "再用 ## 核心要点 列出 4-8 条最重要的知识点，每条一行短句、用名词性短语写清「讲了什么/结论是什么」，" +
            "并在每条末尾附上该要点对应的 [mm:ss] 时间戳（照抄字幕里那一行行首的时间，便于点击跳转）。" +
            "只讲内容本身，紧扣字幕、不展开无关知识，不要寒暄。" + FORMULA_RULE

    fun notesPrompt(): String =
        "写给「课后复习 + 考前速查」的人看：他没时间重看视频，要能直接拿去用。规则：" +
            "1. 只写视频真讲过的。每一条都要能在讲稿里找到出处，找不到就不写；宁可整节缺失，也不要用常识补一个看起来合理的说法。" +
            "2. 每条要点末尾附 [mm:ss]，取自讲稿里该内容所在行的时间，不要编造时间。" +
            "3. 用「## 主题」分节，节内用「- 」列要点。要点写成可执行的动作或可判断的结论，不要写成「介绍了 X」这类目录式空话。" +
            "4. 老师给的口诀、答题模板、固定表述、判分点，逐字保留，不要改写成同义句——这些是拿分的东西，换个说法就废了。" +
            "5. 例题只在老师完整讲了解法时才写，固定三行：题目 → 关键判断（他是怎么看出该用这个方法的）→ 答法。不要抄整道题面。" +
            "6. 结尾写一节「## 速查表」，Markdown 表格，列为：考点 | 怎么判 | 怎么答。只收本视频真正讲到的考点，三到八行。" +
            "7. " + FORMULA_RULE

    fun mindmapPrompt(): String =
        "把视频知识结构整理成层级脑图（Markdown 大纲）。要求：" +
            "1. 用一个一级标题（# 视频主题）作根节点；二级标题（##）是主要模块，对应各章节/大主题。" +
            "2. 在每个模块下用 - 列表展开具体知识点，必要时再嵌套子列表，整体保持 3-4 层。" +
            "3. 每个节点用精炼短语（不超过 14 字，不要整句、不要标点结尾）。" +
            "4. 只放讲稿真讲过的内容；宁可少一个分支，不要为了对称补一个。" +
            "5. 最底层的叶子节点（具体知识点）末尾空一格附 [mm:ss]，照抄讲稿里讲到这一点那一行行首的时间，便于点击跳转；标题节点不加时间，找不到对应行就不加，不要编造。"

    fun quizStyle(style: String): String = when (style) {
        "apply" -> "风格：理解应用。出 5-7 道题，题型用 single / multi / judge / fill，可以有 1-2 道 short。" +
            "fill 每题 1-3 个空，答案必须能从讲稿推导。题干要设置课上没出现过的新情境（新例子、新数据、换一个领域的类比），" +
            "但判断依据必须是课上讲过的原理：学生只靠回忆老师的原话答不出来，理解了原理才答得对。" +
            "ref_ms 指向讲这条原理的那一行，explanation 说明怎样用这条原理推出答案。"
        "correct" -> "风格：找错改错。出 4-6 道 correct 题，再加 1-2 道 judge。" +
            "correct 的题干是一段只含一处错误的陈述，错误要是学这部分时真会犯的：概念混淆、条件遗漏、因果颠倒、公式或步骤用错、把特例当通例。不要错在错别字或无关细节上。" +
            "answer 写改正后的完整说法；key_points 写 1-3 条判分要点（错在哪、应改成什么）；explanation 一句话说明错因。"
        "contrast" -> "风格：易混辨析。出 5-7 道题，题型用 single / multi / judge / fill。" +
            "fill 用于辨析术语、条件或方法的关键差异；每道题围绕课上一组容易混淆的概念、条件或方法，问在具体情形下该用哪个、两者差在哪；干扰项就是它的「近亲」。"
        "reason" -> "风格：考理解。出 5-7 道题，题型用 single / multi / judge，可以有 1-2 道 short；不出 fill。" +
            "每道题只考一种推理，写在 skill 字段里（照抄英文词）：compare / counterfactual / diagnose / predict / gap。" +
            "五种尽量都覆盖，同一种不超过两题；讲稿撑不起的那种就跳过，不要硬凑。" +
            "题干只给情形，不点明该用哪条原理；判断依据必须是课上讲过的原理。ref_ms 指向讲这条原理的那一行，explanation 写清从哪条原理、怎么推到答案。"
        else -> "风格：记忆巩固。出 5-8 道题，题型用 single / multi / judge / fill，覆盖不同章节，" +
            "fill 用于考查关键术语、公式和结论；考定义、结论、条件和步骤的准确理解；题干尽量给具体情境，问该怎么判断或怎么处理。"
    }

    fun quizOutputRules(): String =
        "输出 JSON 数组，每项字段：" +
            "type（single 单选 | multi 多选 | judge 判断 | fill 填空 | correct 找错改错 | short 简答）、stem 题干、" +
            "options（只有 single / multi 有，字符串数组）、" +
            "answer（single 为选项原文字符串，multi 为选项原文数组，judge 为 true 或 false，fill 为按空位顺序排列的答案组字符串，correct / short 为一段文字）、" +
            "option_notes（只有 single / multi 有，与 options 一一对应，每项一句：对的为什么对，错的错在哪、对应哪种误解）、" +
            "key_points（只有 correct / short 有，1-3 条判分要点）、" +
            "explanation（一句话，指出依据在讲稿的哪个说法上；不要复述题干，不要展开教学）、" +
            "ref_ms（依据所在讲稿行的毫秒时间，整数；把行首的 [mm:ss] 换算成毫秒，如 [01:13] 写成 73000，不要写成字符串或 mm:ss）。\n" +
            "要求：" +
            "1. 每道题的答案都必须能从讲稿推出来；讲稿依据不了的题不要出。" +
            "2. 干扰项要「像真的」：是学这部分时真会产生的误解或易混点；和正确项长短、句式、专业程度相近；不要用「以上都对 / 以上都不对」，不要只有错误项带「一定、总是、从不」这类绝对词；正确项的位置要分散。造不出像样干扰项的考点，改出判断题或跳过。" +
            "3. single 至少 4 个选项；multi 有 2 个及以上正确项；judge、fill、correct、short 不要给 options。" +
            "4. fill 题干每个空用连续 4 个下划线 ____ 标记，每题 1-3 个空；answer 按空位顺序给出，同一空的等价答案用「 / 」分隔，不同空用「 | 」分隔；不得漏空或多空。" +
            "5. answer 必须与 options 完全一致（用选项原文，不要用字母 A/B/C）。" +
            "6. 题干、选项、解析里的" + FORMULA_RULE + "JSON 字符串里的反斜杠要写成两个（\\\\）。"

    fun quizPrompt(style: String): String = quizStyle(style) + "\n\n" + quizOutputRules()

    fun cardsPrompt(): String =
        "从课程讲稿里提炼 6-10 张记忆卡（正面一个问题或概念，背面一行答案/关键结论），用于间隔复习。" +
            "输出 JSON 数组，每项 {\"front\":正面问题或术语,\"back\":背面答案或结论,\"ref_ms\":出处行的毫秒时间}。" +
            "要求：每张卡只考一个知识点；正面不能泄露答案；背面简短可判定对错；只出讲稿真讲过的内容；ref_ms 照抄 [mm:ss] 换算成毫秒。"

    /** 把用户粘贴的纯文本讲稿规整成 "[mm:ss] 文本" 行，缺少时间戳时按行序估算。 */
    fun normalizeTranscript(raw: String): String {
        val lines = raw.lines().map { it.trim() }.filter { it.isNotEmpty() }
        if (lines.isEmpty()) return ""
        val hasStamp = Regex("""^\[\d{1,2}:\d{2}(?::\d{2})?]""")
        if (lines.count { hasStamp.containsMatchIn(it) } >= lines.size / 2) return lines.joinToString("\n")
        // 无时间戳：每 60 字左右视作 10 秒给个估算时间，保证引用时间戳不全是 00:00
        val sb = StringBuilder()
        var sec = 0L
        for (line in lines) {
            sb.append("[").append(fmtTime(sec)).append("] ").append(line).append("\n")
            sec += 10
        }
        return sb.toString().trim()
    }

    fun fmtTime(sec: Long): String {
        val s = sec.coerceAtLeast(0)
        return if (s >= 3600) String.format(java.util.Locale.ROOT, "%02d:%02d:%02d", s / 3600, s / 60 % 60, s % 60)
        else String.format(java.util.Locale.ROOT, "%02d:%02d", s / 60, s % 60)
    }

    /** 解析 "[mm:ss]" 或 "[hh:mm:ss]" 为秒。 */
    fun parseStamp(stamp: String): Long {
        val parts = stamp.trim().trim('[', ']').split(":")
        return try {
            when (parts.size) {
                2 -> parts[0].toLong() * 60 + parts[1].toLong()
                3 -> parts[0].toLong() * 3600 + parts[1].toLong() * 60 + parts[2].toLong()
                else -> 0L
            }
        } catch (_: Exception) { 0L }
    }
}
