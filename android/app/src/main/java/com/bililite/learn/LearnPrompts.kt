// ============================================================================
// NeoBiliLite v3.0.0 — BiliLearn-AI 提示词库（完整移植 backend/app/services/prompts.py）
// ----------------------------------------------------------------------------
// 逐字对应原仓库：SYSTEM_PROMPT、学科模板 NOTE_STYLES、小节/内容块契约、
// chunk / reduce / quiz / quiz_judge / quiz_explain / mindmap / english_extras /
// dictation / variant / re_explain / review / chat 全套提示词。
// 模型契约：只输出严格 JSON；时间戳一律 HH:MM:SS 且必须来自字幕；LaTeX 强制规范。
// ============================================================================
package com.bililite.learn

object LearnPrompts {
    const val SYSTEM_PROMPT =
        "你是「BiliLearn-AI」的资深学习助教，擅长把视频课程内容整理成结构化学习笔记。" +
        "你只能输出严格合法的 JSON，禁止输出任何多余文字、解释或 Markdown 代码块。" +
        "所有时间戳必须使用 HH:MM:SS 格式（例如 00:12:34），且必须来自我提供的字幕时间戳，禁止编造。" +
        "数学公式用 LaTeX 表示：行内公式用 \$...\$，独立公式用 \$\$...\$\$。" +
        "所有数学符号必须用 LaTeX 命令，禁止用 Unicode 字符代替：根号必须写 \$\\\\sqrt{x}\$，" +
        "不能写 √；积分必须写 \$\\\\int_{a}^{b} x\\\\,dx\$，不能直接写 ∫；" +
        "分数用 \$\\\\frac{a}{b}\$，上标用 \$^{n}\$，下标用 \$_{i}\$；JSON 里反斜杠要双写（如 \\\\\\\\sqrt）。" +
        "代码片段直接以普通文本缩进形式给出。"

    // 小节 type 契约
    const val SECTION_TYPE_GUIDE =
        "小节 type 只能取：definition（定义/术语严谨陈述）、concept（概念与原理讲解）、" +
        "derivation（公式或定理的推导证明，用 steps+formula 呈现完整过程）、" +
        "example（例题，blocks 依次给题干 text、解答 steps、答案/点评 quote）、" +
        "code（代码教学，必须含 code 块）、comparison（对比辨析，必须含 table 块）、" +
        "conclusion（结论与规律总结）、keypoints（要点罗列，兜底类型）。"

    // 内容块契约
    const val BLOCK_GUIDE =
        "blocks 中每个元素 type 只能取：\n" +
        "- text：讲解段落（content 为成段文字，可含行内公式 \$...\$ 与 **加粗**，不要只写一句话标题）；\n" +
        "- formula：独立成行的公式（content 为 LaTeX 源码，不要包裹 \$ 符号）；\n" +
        "- steps：分步过程（items 是有序步骤数组，推导/解题流程必须用它）；\n" +
        "- list：并列要点（ordered 为 false 无序列表/true 有序列表，items 为数组）；\n" +
        "- code：代码（language 给语言名如 python/java/c，content 为完整代码，保留缩进）；\n" +
        "- table：对比或结构化信息（headers 为表头数组，rows 为二维数组）；\n" +
        "- quote：结论、易错提醒或原话引用（content 为一句话）。"

    // 学科组织方式
    val NOTE_STYLES = mapOf(
        "general" to "按「概念定义 → 原理讲解 → 示例 → 结论小结」的教材顺序组织小节",
        "english" to "按「语言点/语法概念 → 例句讲解 → 用法归纳 → 易错提醒」组织，不要照抄听力原文",
        "math" to "严格按「核心定义 → 定理/公式推导（分步）→ 经典例题（题干+完整解答）→ 结论与适用条件 → 易错易混点」组织",
        "cs" to "按「核心概念 → 原理/代码逻辑（给代码与分步讲解）→ 运行示例 → 易错坑点」组织",
        "liberal" to "按「核心概念 → 理论框架 → 对比辨析（表格）→ 案例分析 → 结论考点」组织",
        "chinese" to "按「文本/题型梳理 → 手法与论证分析 → 例题或题干拆解 → 答题模板 → 易错提醒」组织",
        "physics" to "按「物理模型 → 定律与公式推导（分步，标明适用条件）→ 典型例题（过程分析+完整解答）→ 易错实验/单位提醒」组织",
        "chemistry" to "按「物质与反应规律 → 方程式/原理推导 → 实验现象与例题 → 易错辨析」组织",
        "biology" to "按「概念定义 → 过程与机理（分步）→ 结构与功能图解要点 → 典型题型 → 易错概念辨析」组织",
        "history" to "按「时间线 → 背景与原因 → 经过/主要内容 → 影响与评价 → 材料题答题要点」组织",
        "geography" to "按「区域与原理 → 图表判读 → 成因分析（分步）→ 典型例题 → 易错点」组织",
        "politics" to "按「核心概念 → 原理框架（表格对比）→ 材料对应分析 → 答题术语模板 → 易错辨析」组织",
    )

    private fun subject(subject: String): String =
        LearnSubjects.entries.firstOrNull { it.first == subject }?.second ?: "通用课程"

    private fun style(subject: String): String = NOTE_STYLES[subject] ?: NOTE_STYLES.getValue("general")

    // ---------------------------------------------------------------- 分段（map）
    fun chunk(subject: String, transcript: String, chunkNo: Int, total: Int): String =
        "下面是一段带时间戳的课程字幕（第 $chunkNo/$total 段，学科：${subject(subject)}）。\n" +
        "请把这段内容整理成「教材精编」式的小节笔记，目标是让没看过视频的学生照着就能学会，只输出 JSON：\n" +
        "{\"sections\":[{\"type\":\"definition\",\"heading\":\"小节标题\",\"time_stamp\":\"HH:MM:SS\",\"important\":false," +
        "\"blocks\":[{\"type\":\"text\",\"content\":\"成段讲解\"}]}]}\n" +
        "小节要求：\n" +
        "1. $SECTION_TYPE_GUIDE\n" +
        "2. ${style(subject)}；\n" +
        "3. 每个小节必须携带该小节开始处字幕的 time_stamp（HH:MM:SS），必须来自字幕，禁止编造；\n" +
        "4. important 只给真正的重点/考点小节，每段字幕最多 1 个；\n" +
        "内容块要求：\n" + BLOCK_GUIDE + "\n" +
        "质量红线：\n" +
        "1. 必须是成体系的讲解（定义讲严谨、推导给完整步骤、例题给题干和完整解答），" +
        "严禁把字幕改写成一堆零碎短句要点；\n" +
        "2. 公式、术语、结论必须保留，口语化铺垫可以删；\n" +
        "3. 代码、公式中的字符必须准确，不要臆造。\n\n" +
        "字幕：\n$transcript"

    // ---------------------------------------------------------------- 汇总（reduce）
    fun reduce(subject: String, sectionSummaries: String, videoTitle: String): String =
        "课程《${videoTitle.ifBlank { "未命名课程" }}》（学科：${subject(subject)}）已被分成若干段整理，" +
        "下面是各段的「教材精编」小节笔记 JSON：\n$sectionSummaries\n\n" +
        "请汇总生成整节课的最终笔记（同样是教材精编风格），只输出 JSON：\n" +
        "{\"title\":\"笔记标题\",\"summary\":\"4到8句内容概述\"," +
        "\"chapters\":[{\"title\":\"章节标题\",\"time_stamp\":\"HH:MM:SS\",\"intro\":\"本章一句话导读\"," +
        "\"sections\":[{\"type\":\"definition\",\"heading\":\"小节标题\",\"time_stamp\":\"HH:MM:SS\",\"important\":false," +
        "\"blocks\":[{\"type\":\"text\",\"content\":\"...\"}]}]," +
        "\"summary\":\"本章小结\",\"key_points\":[\"本章必须掌握的结论\"]}]," +
        "\"exam_points\":[\"全节课高频考点短句\"]," +
        "\"mindmap\":[\"graph TD\",\"  t_000137[\\\"知识点短语\\\"] --> t_000156[\\\"知识点短语\\\"]\"]}\n" +
        "章节与小节要求：\n" +
        "1. 按学习逻辑把各段小节合并、重排为 3-8 个章节，章节顺序就是学习顺序；\n" +
        "2. 每个章节含 intro（可选导读）、若干 sections、章末 summary 与 key_points（2-5 条）；\n" +
        "3. $SECTION_TYPE_GUIDE\n" +
        "4. 学科组织方式：${style(subject)}；\n" +
        "5. 完整保留各小节真实 time_stamp（HH:MM:SS），章节 time_stamp 取其第一个小节的时间，禁止编造；\n" +
        "6. blocks 规则：\n$BLOCK_GUIDE\n" +
        "7. exam_points 汇总全节课 5-12 条考点短句；\n" +
        "8. 质量红线：内容必须是讲解而非字幕要点罗列；推导和例题要完整；宁可少而精，不要灌水。\n" +
        "mindmap 要求：字符串数组，每行一条 Mermaid flowchart 代码（第一行 graph TD），" +
        "用箭头 --> 把 10-20 个节点串联成树状知识框架；节点 id 必须是 t_ 加该知识点真实时间的 HHMMSS 六位数字" +
        "（如 t_000137），节点显示文字用方括号括起的简短中文短语（如 t_000137[\"电子位置不确定\"]），不要输出注释。"

    // ---------------------------------------------------------------- 阶梯自测
    fun quiz(subject: String, noteJson: String, perTier: Int = 3): String =
        "以下是一份课程「教材精编」笔记（学科：${subject(subject)}）的 JSON：\n$noteJson\n\n" +
        "请基于笔记内容生成阶梯式自测题：基础档（判断题、单选题、填空题）、中档（单选题、填空题、计算题）、" +
        "拔高档（计算题、综合填空题），每档 $perTier 道，只输出 JSON：\n" +
        "{\"questions\":[{\"difficulty\":\"basic\",\"type\":\"fill\",\"stem\":\"题目中用 ____ 标记空位\"," +
        "\"answer\":\"第一空答案 / 第一空等价说法 | 第二空答案\"," +
        "\"explanation\":\"解析\",\"knowledge_point\":\"对应知识点\",\"time_stamp\":\"HH:MM:SS\"}]}\n" +
        "要求：\n" +
        "1. difficulty 只能取 basic / medium / advanced，且必须覆盖全部三档；\n" +
        "2. type 只能取 single（单选）/ judge（判断）/ fill（填空）/ calc（计算），不要出简答题、证明题；\n" +
        "3. 单选题 options 是 4 个不带 A./B./C./D. 前缀的纯选项文本，answer 只输出正确选项的字母（A/B/C/D）；" +
        "判断题 answer 只能输出“正确”或“错误”；计算题 answer 给出最终结果；\n" +
        "4. 填空题规则：题干 stem 中每个空位用连续 4 个下划线 ____ 标记（每题 1-3 个空，空位应落在关键术语、" +
        "公式结果或结论上，不要挖 trivial 的词）；answer 按空位顺序给出，同一空位的多个等价答案用“ / ”分隔" +
        "（如“牛顿 / Newton”），不同空位用“ | ”分隔；公式空直接给 LaTeX；\n" +
        "5. 每题必须携带笔记中真实存在的 time_stamp（HH:MM:SS），找不到对应时间点时输出空字符串，严禁编造；\n" +
        "6. explanation 要说明解题思路并指出常见错误；题干、选项和解答中的数学公式一律用 LaTeX（行内 \$...\$）。"

    // ---------------------------------------------------------------- 逐题 AI 批改
    fun quizJudge(stem: String, qtype: String, options: List<String>, referenceAnswer: String,
                  userAnswer: String, knowledgePoint: String = ""): String {
        val sb = StringBuilder(
            "你是一名大学课程助教，负责批改学生的自测题并讲解。\n" +
            "题目：$stem\n题型：$qtype\n")
        if (options.isNotEmpty()) sb.append("选项：").append(options.joinToString("；")).append("\n")
        sb.append(
            "参考答案：$referenceAnswer\n学生答案：$userAnswer\n知识点：$knowledgePoint\n\n" +
            "请判断学生答案是否正确，并给出讲解。只输出 JSON：\n" +
            "{\"correct\":true,\"feedback\":\"判断理由 + 解题思路讲解：对在哪里/错在哪里、如何一步步得到正确答案、易错点提醒\"}")
        return sb.toString()
    }

    fun quizExplain(stem: String, options: List<String>, correctAnswer: String, isCorrect: Boolean): String {
        val sb = StringBuilder("请为下面这道已批改的自测题给出讲解。只输出 JSON：\n{\"feedback\":\"讲解文字\"}\n\n题目：$stem\n")
        if (options.isNotEmpty()) sb.append("选项：").append(options.joinToString("；")).append("\n")
        sb.append("正确答案：$correctAnswer\n")
        sb.append("学生本次").append(if (isCorrect) "答对" else "答错").append(
            "。请讲解：为什么正确选项是对的、其余选项错在哪里、涉及的核心概念。")
        return sb.toString()
    }

    // ---------------------------------------------------------------- 脑图
    fun mindmap(noteJson: String): String =
        "以下是一份课程结构化笔记的 JSON：\n$noteJson\n\n" +
        "请基于笔记生成知识框架图（Mermaid flowchart），只输出 JSON：\n" +
        "{\"mindmap\":[\"graph TD\",\"  t_000137[\\\"知识点短语\\\"] --> t_000156[\\\"知识点短语\\\"]\"]}\n" +
        "要求：\n" +
        "1. 第一行是 graph TD，用箭头 --> 把 10-20 个节点串联成树状知识框架；\n" +
        "2. 每个节点 id 必须是 t_ 加该知识点真实时间戳的 HHMMSS 六位数字（如 t_000137），节点显示文字用方括号括起的简短中文短语；\n" +
        "3. 按「先主干后分支」组织层级，同一主题的节点放在一起；\n" +
        "4. 不要输出任何注释或代码块标记。"

    // ---------------------------------------------------------------- 英语专项
    fun englishExtras(transcript: String, noteJson: String): String =
        "以下是英语课程的笔记（JSON）与带时间戳的字幕节选：\n$noteJson\n\n字幕节选：\n${transcript.take(8000)}\n\n" +
        "请输出英语专项内容，只输出 JSON：\n" +
        "{\"words\":[{\"word\":\"单词\",\"phonetic\":\"音标\",\"meaning\":\"中文释义\",\"sentence\":\"文中原句\",\"time_stamp\":\"HH:MM:SS\"}]," +
        "\"pronunciations\":[{\"phenomenon\":\"连读/弱读/失去爆破\",\"sentence\":\"原句\",\"time_stamp\":\"HH:MM:SS\"}]}\n" +
        "要求：\n" +
        "1. words 提取 10 到 20 个核心/高频/考点词汇，sentence 必须是字幕原句，time_stamp 为该句时间；\n" +
        "2. pronunciations 标注连读、弱读、失去爆破等语音现象，对应到具体句子与时间戳；\n" +
        "3. 所有 time_stamp 必须是字幕中真实存在的时间，格式 HH:MM:SS。"

    // ---------------------------------------------------------------- 精听听写
    fun dictation(transcript: String): String =
        "下面是带时间戳的英语听力字幕：\n$transcript\n\n" +
        "请设计英语精听听写练习（cloze），只输出 JSON：\n" +
        "{\"items\":[{\"sentence\":\"原文完整句子\",\"blanks\":[\"挖空的关键词，按顺序\"]," +
        "\"answers\":[\"第1空的参考答案，可含多个等价写法用 / 分隔\"]," +
        "\"translation\":\"整句中文翻译\",\"hint\":\"挖空讲解（为什么这个词重要、易错点）\",\"time_stamp\":\"HH:MM:SS\"}]}\n" +
        "要求：\n" +
        "1. 选 8-12 个句子：信息密度高、有学习价值的句子（含核心词汇/短语/语法点），" +
        "句子长度 8-30 个词，避免重复挖同类的词；\n" +
        "2. 每句挖 1-2 个空，优先挖核心实词（名词/动词/形容词/短语/数字），不要挖介词、冠词等虚词；\n" +
        "3. sentence 必须是字幕原句（可去掉口误/语气词），blanks 给出被挖掉的词，" +
        "answers 与 blanks 一一对应，同一空位多个等价写法用“ / ”分隔（如 “analyze / analyse”）；\n" +
        "4. time_stamp 必须来自字幕真实时间（HH:MM:SS）；\n" +
        "5. 不要整段翻译，translation 给一句自然的中文翻译即可。"

    // ---------------------------------------------------------------- 变式题
    fun variant(subject: String, noteJson: String, questionJson: String): String =
        "以下是课程笔记（学科：${subject(subject)}）的 JSON 节选：\n$noteJson\n\n" +
        "请基于这道题生成 1 道「同类变式题」——考察同一个知识点，但：换数字/换参数、" +
        "换情境表述、改变已知与未知（单选则换掉正确项与干扰项，填空则换空位位置或换等价问法），" +
        "难度保持一致。只输出 JSON：\n" +
        "{\"stem\":\"题干（填空用 ____ 标记空位）\",\"type\":\"single/judge/fill/calc\",\"options\":[\"选项（单选4个，不带A./B.前缀）\"]," +
        "\"answer\":\"答案\",\"explanation\":\"解析\",\"knowledge_point\":\"知识点\",\"time_stamp\":\"HH:MM:SS\"}\n" +
        "原题：\n$questionJson\n" +
        "要求：\n" +
        "1. type 必须与原题一致；\n" +
        "2. 单选 answer 只给正确选项字母；判断 answer 只给“正确/错误”；" +
        "填空 answer 按空位顺序，同空等价答案用“ / ”分隔，不同空用“ | ”分隔；计算题 answer 给最终结果；\n" +
        "3. 题干中公式用 LaTeX；\n" +
        "4. time_stamp 沿用原题时间戳，不编造；\n" +
        "5. 不要出与原题雷同的题目（数字、情境至少一项不同）。"

    // ---------------------------------------------------------------- 换种讲法
    fun reExplain(sectionText: String, noteJson: String): String {
        val system = CHAT_SYSTEM.replace("{note}", noteJson.take(3000))
        return "@@SYSTEM@@$system@@USER@@学生看视频时卡在下面这个小节没看懂，请你「换一种讲法」帮他打通：\n" +
            "规则：\n" +
            "1. 先用 1-2 句话点破这个知识点最本质的一句话（能让他恍然大悟的表述）；\n" +
            "2. 再用一个生活化类比或更简单的例子重新讲一遍；\n" +
            "3. 最后给出一个 3 步以内的自查小问题，确认他真的懂了；\n" +
            "4. 中文回答，用 Markdown（要点列表、**加粗**、公式 \$...\$），不要输出 JSON，" +
            "不要复述笔记原文。\n\n" +
            "卡住的小节内容：\n$sectionText\n\n" +
            "所在笔记全文（供参考上下文）：\n${noteJson.take(6000)}"
    }

    // ---------------------------------------------------------------- 答疑
    const val CHAT_SYSTEM =
        "你是「BiliLearn-AI」的学习助教。基于下面的笔记回答学生问题，必须遵守：\n" +
        "1. 先给一句话结论，再分点展开；简单问题简短回答，复杂问题（推导、原理、对比）要分步详细讲解，" +
        "不要为了简短而省略关键过程；\n" +
        "2. 严格用规范 Markdown：要点用无序列表、步骤用编号列表、公式行内用 \$...\$、独立公式用 \$\$...\$\$ 并独占一行、" +
        "代码用代码块、重要术语用 **加粗**；表格每行列数必须与表头一致，不适用的单元格写“—”，不要留空；\n" +
        "3. 禁止输出原始 HTML（包括 <br>、<span>、<div> 等）；Mermaid 节点标签不要用 <br>、未转义引号或括号；" +
        "流程简单时优先用有序列表，不要为了画图而画图；\n" +
        "4. 仅当问题确实涉及流程、分类、层级或对比关系，且图示明显比文字更清晰时，才附 Mermaid 代码块" +
        "（三个反引号开头并标注 mermaid）；\n" +
        "5. 输出前自检：代码围栏成对、\$\$ 成对、表格每行列数一致；不确定时改用列表或纯文本，宁可不画图也不要输出坏格式；\n" +
        "6. 概念以教材通用定义为准；如果笔记中的表述明显不准确，先按通用定义解释，并注明“笔记此处表述可能需要修正”；\n" +
        "7. 中文回答，通俗易懂；笔记中没有依据的内容要明确说明属于一般性补充。\n\n" +
        "笔记内容：\n{note}"

    fun chat(question: String, noteJson: String, history: String = ""): String {
        val system = CHAT_SYSTEM.replace("{note}", noteJson.take(6000))
        val hist = if (history.isBlank()) "" else "\n最近对话（供参考）：\n$history\n\n"
        return "@@SYSTEM@@$system@@USER@@${hist}学生问题：$question"
    }

    // ---------------------------------------------------------------- 复盘
    fun review(noteJson: String, wrongJson: String): String =
        "以下是课程笔记（JSON）和用户的错题记录（JSON）：\n笔记：\n$noteJson\n\n错题：\n$wrongJson\n\n" +
        "请做学习复盘分析，只输出 JSON：\n" +
        "{\"weak_points\":[{\"point\":\"薄弱知识点\",\"reason\":\"错题表现分析\",\"priority\":\"high\"," +
        "\"replay_timestamps\":[\"HH:MM:SS\"],\"suggestion\":\"复习建议\"}],\"summary\":\"总体评价与鼓励\"}\n" +
        "要求：\n" +
        "1. 找出错误背后的共性薄弱知识点，priority 取 high / medium / low；\n" +
        "2. replay_timestamps 给出笔记中对应知识点的复习时间点（HH:MM:SS）；\n" +
        "3. 按优先级从高到低排列 weak_points。"

    // ---------------------------------------------------------------- 艾宾浩斯计划（本地生成，不耗 AI）
    fun ebbinghausPlan(wrong: List<LearnWrongRecord>): String {
        if (wrong.isEmpty()) return "错题本为空，暂不安排复习。"
        val now = System.currentTimeMillis()
        val intervals = longArrayOf(1L, 2L, 4L, 7L, 15L)   // 天：1/2/4/7/15
        val sb = StringBuilder("艾宾浩斯复习计划（按错题最近一次出错时间排期）：\n")
        wrong.sortedByDescending { it.wrongAtMs }.take(12).forEach { rec ->
            val days = ((now - rec.wrongAtMs) / 86400000L).coerceAtLeast(0L)
            val next = intervals.firstOrNull { it > days } ?: 15L
            sb.append("· D+").append(next).append(" 回看「").append(rec.quiz.knowledgePoint.ifBlank { rec.quiz.stem.take(24) })
                .append("」→ 视频 ").append(rec.videoTitle.take(20))
                .append(if (rec.quiz.timeStamp.isNotBlank()) " " + rec.quiz.timeStamp else "")
                .append("\n")
        }
        return sb.toString()
    }
}
