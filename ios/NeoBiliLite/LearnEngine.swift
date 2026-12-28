import Foundation

/// v3.6.2：BiliLearn-AI 全套提示词（与 Android LearnPrompts 逐条对齐）。
enum LearnPromptsV2 {
    static let system = "你是「BiliLearn-AI」的资深学习助教，擅长把视频课程内容整理成结构化学习笔记。" +
        "你只能输出严格合法的 JSON，禁止输出任何多余文字、解释或 Markdown 代码块。" +
        "所有时间戳必须使用 HH:MM:SS 格式（例如 00:12:34），且必须来自我提供的字幕时间戳，禁止编造。" +
        "数学公式用 LaTeX 表示：行内公式用 $...$，独立公式用 $$...$$。" +
        "所有数学符号必须用 LaTeX 命令，禁止用 Unicode 字符代替：根号必须写 $\\sqrt{x}$，不能写 √；" +
        "积分必须写 $\\int_{a}^{b} x\\,dx$，不能直接写 ∫；分数用 $\\frac{a}{b}$，上标用 $^{n}$，下标用 $_{i}$；" +
        "JSON 里反斜杠要双写。代码片段直接以普通文本缩进形式给出。"

    static let sectionTypeGuide = "小节 type 只能取：definition（定义/术语严谨陈述）、concept（概念与原理讲解）、" +
        "derivation（公式或定理的推导证明，用 steps+formula 呈现完整过程）、" +
        "example（例题，blocks 依次给题干 text、解答 steps、答案/点评 quote）、" +
        "code（代码教学，必须含 code 块）、comparison（对比辨析，必须含 table 块）、" +
        "conclusion（结论与规律总结）、keypoints（要点罗列，兜底类型）。"

    static let blockGuide = """
    blocks 中每个元素 type 只能取：
    - text：讲解段落（content 为成段文字，可含行内公式 $...$ 与 **加粗**，不要只写一句话标题）；
    - formula：独立成行的公式（content 为 LaTeX 源码，不要包裹 $ 符号）；
    - steps：分步过程（items 是有序步骤数组，推导/解题流程必须用它）；
    - list：并列要点（ordered 为 false 无序列表/true 有序列表，items 为数组）；
    - code：代码（language 给语言名如 python/java/c，content 为完整代码，保留缩进）；
    - table：对比或结构化信息（headers 为表头数组，rows 为二维数组）；
    - quote：结论、易错提醒或原话引用（content 为一句话）。
    """

    static let noteStyles: [String: String] = [
        "general": "按「概念定义 → 原理讲解 → 示例 → 结论小结」的教材顺序组织小节",
        "english": "按「语言点/语法概念 → 例句讲解 → 用法归纳 → 易错提醒」组织，不要照抄听力原文",
        "math": "严格按「核心定义 → 定理/公式推导（分步）→ 经典例题（题干+完整解答）→ 结论与适用条件 → 易错易混点」组织",
        "cs": "按「核心概念 → 原理/代码逻辑（给代码与分步讲解）→ 运行示例 → 易错坑点」组织",
        "liberal": "按「核心概念 → 理论框架 → 对比辨析（表格）→ 案例分析 → 结论考点」组织",
        "chinese": "按「文本/题型梳理 → 手法与论证分析 → 例题或题干拆解 → 答题模板 → 易错提醒」组织",
        "physics": "按「物理模型 → 定律与公式推导（分步，标明适用条件）→ 典型例题（过程分析+完整解答）→ 易错实验/单位提醒」组织",
        "chemistry": "按「物质与反应规律 → 方程式/原理推导 → 实验现象与例题 → 易错辨析」组织",
        "biology": "按「概念定义 → 过程与机理（分步）→ 结构与功能图解要点 → 典型题型 → 易错概念辨析」组织",
        "history": "按「时间线 → 背景与原因 → 经过/主要内容 → 影响与评价 → 材料题答题要点」组织",
        "geography": "按「区域与原理 → 图表判读 → 成因分析（分步）→ 典型例题 → 易错点」组织",
        "politics": "按「核心概念 → 原理框架（表格对比）→ 材料对应分析 → 答题术语模板 → 易错辨析」组织"
    ]

    static func style(_ subject: String) -> String {
        noteStyles[subject] ?? noteStyles["general"]!
    }

    static func chunk(subject: String, transcript: String, chunkNo: Int, total: Int) -> String {
        return """
        下面是一段带时间戳的课程字幕（第 \(chunkNo)/\(total) 段，学科：\(LearnSubjects.label(subject))）。
        请把这段内容整理成「教材精编」式的小节笔记，目标是让没看过视频的学生照着就能学会，只输出 JSON：
        {"sections":[{"type":"definition","heading":"小节标题","time_stamp":"HH:MM:SS","important":false,"blocks":[{"type":"text","content":"成段讲解"}]}]}
        小节要求：
        1. \(sectionTypeGuide)
        2. \(style(subject))；
        3. 每个小节必须携带该小节开始处字幕的 time_stamp（HH:MM:SS），必须来自字幕，禁止编造；
        4. important 只给真正的重点/考点小节，每段字幕最多 1 个；
        内容块要求：
        \(blockGuide)
        质量红线：
        1. 必须是成体系的讲解（定义讲严谨、推导给完整步骤、例题给题干和完整解答），严禁把字幕改写成一堆零碎短句要点；
        2. 公式、术语、结论必须保留，口语化铺垫可以删；
        3. 代码、公式中的字符必须准确，不要臆造。

        字幕：
        \(transcript)
        """
    }

    static func reduce(subject: String, sectionSummaries: String, videoTitle: String) -> String {
        let title = videoTitle.isEmpty ? "未命名课程" : videoTitle
        return """
        课程《\(title)》（学科：\(LearnSubjects.label(subject))）已被分成若干段整理，下面是各段的「教材精编」小节笔记 JSON：
        \(sectionSummaries)

        请汇总生成整节课的最终笔记（同样是教材精编风格），只输出 JSON：
        {"title":"笔记标题","summary":"4到8句内容概述","chapters":[{"title":"章节标题","time_stamp":"HH:MM:SS","intro":"本章一句话导读","sections":[{"type":"definition","heading":"小节标题","time_stamp":"HH:MM:SS","important":false,"blocks":[{"type":"text","content":"..."}]}],"summary":"本章小结","key_points":["本章必须掌握的结论"]}],"exam_points":["全节课高频考点短句"],"mindmap":["graph TD","  t_000137[\"知识点短语\"] --> t_000156[\"知识点短语\"]"]}
        章节与小节要求：
        1. 按学习逻辑把各段小节合并、重排为 3-8 个章节，章节顺序就是学习顺序；
        2. 每个章节含 intro（可选导读）、若干 sections、章末 summary 与 key_points（2-5 条）；
        3. \(sectionTypeGuide)
        4. 学科组织方式：\(style(subject))；
        5. 完整保留各小节真实 time_stamp（HH:MM:SS），章节 time_stamp 取其第一个小节的时间，禁止编造；
        6. blocks 规则：
        \(blockGuide)
        7. exam_points 汇总全节课 5-12 条考点短句；
        8. 质量红线：内容必须是讲解而非字幕要点罗列；推导和例题要完整；宁可少而精，不要灌水。
        mindmap 要求：字符串数组，每行一条 Mermaid flowchart 代码（第一行 graph TD），用箭头 --> 把 10-20 个节点串联成树状知识框架；节点 id 必须是 t_ 加该知识点真实时间的 HHMMSS 六位数字（如 t_000137），节点显示文字用方括号括起的简短中文短语（如 t_000137["电子位置不确定"]），不要输出注释。
        """
    }

    static func quiz(subject: String, noteJson: String, perTier: Int = 3) -> String {
        return """
        以下是一份课程「教材精编」笔记（学科：\(LearnSubjects.label(subject))）的 JSON：
        \(noteJson)

        请基于笔记内容生成阶梯式自测题：基础档（判断题、单选题、填空题）、中档（单选题、填空题、计算题）、拔高档（计算题、综合填空题），每档 \(perTier) 道，只输出 JSON：
        {"questions":[{"difficulty":"basic","type":"fill","stem":"题目中用 ____ 标记空位","answer":"第一空答案 / 第一空等价说法 | 第二空答案","explanation":"解析","knowledge_point":"对应知识点","time_stamp":"HH:MM:SS"}]}
        要求：
        1. difficulty 只能取 basic / medium / advanced，且必须覆盖全部三档；
        2. type 只能取 single（单选）/ judge（判断）/ fill（填空）/ calc（计算），不要出简答题、证明题；
        3. 单选题 options 是 4 个不带 A./B./C./D. 前缀的纯选项文本，answer 只输出正确选项的字母（A/B/C/D）；判断题 answer 只能输出“正确”或“错误”；计算题 answer 给出最终结果；
        4. 填空题规则：题干 stem 中每个空位用连续 4 个下划线 ____ 标记（每题 1-3 个空，空位应落在关键术语、公式结果或结论上）；answer 按空位顺序给出，同一空位的多个等价答案用“ / ”分隔，不同空位用“ | ”分隔；公式空直接给 LaTeX；
        5. 每题必须携带笔记中真实存在的 time_stamp（HH:MM:SS），找不到对应时间点时输出空字符串，严禁编造；
        6. explanation 要说明解题思路并指出常见错误；题干、选项和解答中的数学公式一律用 LaTeX（行内 $...$）。
        """
    }

    static func quizJudge(stem: String, qtype: String, options: [String],
                          referenceAnswer: String, userAnswer: String, knowledgePoint: String) -> String {
        var s = "你是一名大学课程助教，负责批改学生的自测题并讲解。\n题目：\(stem)\n题型：\(qtype)\n"
        if !options.isEmpty { s += "选项：" + options.joined(separator: "；") + "\n" }
        s += """
        参考答案：\(referenceAnswer)
        学生答案：\(userAnswer)
        知识点：\(knowledgePoint)

        请判断学生答案是否正确，并给出讲解。只输出 JSON：
        {"correct":true,"feedback":"判断理由 + 解题思路讲解：对在哪里/错在哪里、如何一步步得到正确答案、易错点提醒"}
        """
        return s
    }

    static func quizExplain(stem: String, options: [String], correctAnswer: String, isCorrect: Bool) -> String {
        var s = "请为下面这道已批改的自测题给出讲解。只输出 JSON：\n{\"feedback\":\"讲解文字\"}\n\n题目：\(stem)\n"
        if !options.isEmpty { s += "选项：" + options.joined(separator: "；") + "\n" }
        s += "正确答案：\(correctAnswer)\n"
        s += "学生本次" + (isCorrect ? "答对" : "答错") + "。请讲解：为什么正确选项是对的、其余选项错在哪里、涉及的核心概念。"
        return s
    }

    static func mindmap(noteJson: String) -> String {
        return """
        以下是一份课程结构化笔记的 JSON：
        \(noteJson)

        请基于笔记生成知识框架图（Mermaid flowchart），只输出 JSON：
        {"mindmap":["graph TD","  t_000137[\"知识点短语\"] --> t_000156[\"知识点短语\"]"]}
        要求：
        1. 第一行是 graph TD，用箭头 --> 把 10-20 个节点串联成树状知识框架；
        2. 每个节点 id 必须是 t_ 加该知识点真实时间戳的 HHMMSS 六位数字（如 t_000137），节点显示文字用方括号括起的简短中文短语；
        3. 按「先主干后分支」组织层级，同一主题的节点放在一起；
        4. 不要输出任何注释或代码块标记。
        """
    }

    static func englishExtras(transcript: String, noteJson: String) -> String {
        return """
        以下是英语课程的笔记（JSON）与带时间戳的字幕节选：
        \(noteJson)

        字幕节选：
        \(String(transcript.prefix(8000)))

        请输出英语专项内容，只输出 JSON：
        {"words":[{"word":"单词","phonetic":"音标","meaning":"中文释义","sentence":"文中原句","time_stamp":"HH:MM:SS"}],"pronunciations":[{"phenomenon":"连读/弱读/失去爆破","sentence":"原句","time_stamp":"HH:MM:SS"}]}
        要求：
        1. words 提取 10 到 20 个核心/高频/考点词汇，sentence 必须是字幕原句，time_stamp 为该句时间；
        2. pronunciations 标注连读、弱读、失去爆破等语音现象，对应到具体句子与时间戳；
        3. 所有 time_stamp 必须是字幕中真实存在的时间，格式 HH:MM:SS。
        """
    }

    static func dictation(transcript: String) -> String {
        return """
        下面是带时间戳的英语听力字幕：
        \(transcript)

        请设计英语精听听写练习（cloze），只输出 JSON：
        {"items":[{"sentence":"原文完整句子","blanks":["挖空的关键词，按顺序"],"answers":["第1空的参考答案，可含多个等价写法用 / 分隔"],"translation":"整句中文翻译","hint":"挖空讲解（为什么这个词重要、易错点）","time_stamp":"HH:MM:SS"}]}
        要求：
        1. 选 8-12 个句子：信息密度高、有学习价值的句子，句子长度 8-30 个词，避免重复挖同类的词；
        2. 每句挖 1-2 个空，优先挖核心实词（名词/动词/形容词/短语/数字），不要挖介词、冠词等虚词；
        3. sentence 必须是字幕原句（可去掉口误/语气词），blanks 给出被挖掉的词，answers 与 blanks 一一对应，同一空位多个等价写法用“ / ”分隔；
        4. time_stamp 必须来自字幕真实时间（HH:MM:SS）；
        5. 不要整段翻译，translation 给一句自然的中文翻译即可。
        """
    }

    static func variant(subject: String, noteJson: String, questionJson: String) -> String {
        return """
        以下是课程笔记（学科：\(LearnSubjects.label(subject))）的 JSON 节选：
        \(noteJson)

        请基于这道题生成 1 道「同类变式题」——考察同一个知识点，但：换数字/换参数、换情境表述、改变已知与未知（单选则换掉正确项与干扰项，填空则换空位位置或换等价问法），难度保持一致。只输出 JSON：
        {"stem":"题干（填空用 ____ 标记空位）","type":"single/judge/fill/calc","options":["选项（单选4个，不带A./B.前缀）"],"answer":"答案","explanation":"解析","knowledge_point":"知识点","time_stamp":"HH:MM:SS"}
        原题：
        \(questionJson)
        要求：
        1. type 必须与原题一致；
        2. 单选 answer 只给正确选项字母；判断 answer 只给“正确/错误”；填空 answer 按空位顺序，同空等价答案用“ / ”分隔，不同空用“ | ”分隔；计算题 answer 给最终结果；
        3. 题干中公式用 LaTeX；
        4. time_stamp 沿用原题时间戳，不编造；
        5. 不要出与原题雷同的题目（数字、情境至少一项不同）。
        """
    }

    static let chatSystem = """
    你是「BiliLearn-AI」的学习助教。基于下面的笔记回答学生问题，必须遵守：
    1. 先给一句话结论，再分点展开；简单问题简短回答，复杂问题（推导、原理、对比）要分步详细讲解；
    2. 严格用规范 Markdown：要点用无序列表、步骤用编号列表、公式行内用 $...$、独立公式用 $$...$$ 并独占一行、代码用代码块、重要术语用 **加粗**；表格每行列数必须与表头一致，不适用的单元格写“—”；
    3. 禁止输出原始 HTML；Mermaid 节点标签不要用 <br>、未转义引号或括号；
    4. 仅当问题确实涉及流程、分类、层级或对比关系，且图示明显比文字更清晰时，才附 Mermaid 代码块；
    5. 输出前自检：代码围栏成对、$$ 成对、表格每行列数一致；不确定时改用列表或纯文本；
    6. 概念以教材通用定义为准；如果笔记中的表述明显不准确，先按通用定义解释，并注明“笔记此处表述可能需要修正”；
    7. 中文回答，通俗易懂；笔记中没有依据的内容要明确说明属于一般性补充。

    笔记内容：
    {note}
    """

    static func reExplain(sectionText: String, noteJson: String) -> String {
        let system = chatSystem.replacingOccurrences(of: "{note}", with: String(noteJson.prefix(3000)))
        return "@@SYSTEM@@\(system)@@USER@@学生看视频时卡在下面这个小节没看懂，请你「换一种讲法」帮他打通：\n" +
            "规则：\n" +
            "1. 先用 1-2 句话点破这个知识点最本质的一句话；\n" +
            "2. 再用一个生活化类比或更简单的例子重新讲一遍；\n" +
            "3. 最后给出一个 3 步以内的自查小问题，确认他真的懂了；\n" +
            "4. 中文回答，用 Markdown（要点列表、**加粗**、公式 $...$），不要输出 JSON，不要复述笔记原文。\n\n" +
            "卡住的小节内容：\n\(sectionText)\n\n" +
            "所在笔记全文（供参考上下文）：\n\(String(noteJson.prefix(6000)))"
    }

    static func chat(question: String, noteJson: String, history: String) -> String {
        let system = chatSystem.replacingOccurrences(of: "{note}", with: String(noteJson.prefix(6000)))
        let hist = history.isEmpty ? "" : "\n最近对话（供参考）：\n\(history)\n\n"
        return "@@SYSTEM@@\(system)@@USER@@\(hist)学生问题：\(question)"
    }

    static func review(noteJson: String, wrongJson: String) -> String {
        return """
        以下是课程笔记（JSON）和用户的错题记录（JSON）：
        笔记：
        \(noteJson)

        错题：
        \(wrongJson)

        请做学习复盘分析，只输出 JSON：
        {"weak_points":[{"point":"薄弱知识点","reason":"错题表现分析","priority":"high","replay_timestamps":["HH:MM:SS"],"suggestion":"复习建议"}],"summary":"总体评价与鼓励"}
        要求：
        1. 找出错误背后的共性薄弱知识点，priority 取 high / medium / low；
        2. replay_timestamps 给出笔记中对应知识点的复习时间点（HH:MM:SS）；
        3. 按优先级从高到低排列 weak_points。
        """
    }

    /// 艾宾浩斯复习计划（本地生成，不耗 AI）。
    static func ebbinghausPlan(_ wrong: [LearnWrongRecord]) -> String {
        if wrong.isEmpty { return "错题本为空，暂不安排复习。" }
        let now = Date().timeIntervalSince1970
        let intervals: [Double] = [1, 2, 4, 7, 15]
        var sb = "艾宾浩斯复习计划（按错题最近一次出错时间排期）：\n"
        for rec in wrong.sorted(by: { $0.wrongAt > $1.wrongAt }).prefix(12) {
            let days = max(0, (now - rec.wrongAt) / 86400)
            let next = intervals.first(where: { $0 > days }) ?? 15
            let point = rec.quiz.knowledgePoint.isEmpty ? String(rec.quiz.stem.prefix(24)) : rec.quiz.knowledgePoint
            sb += "· D+\(Int(next)) 回看「\(point)」→ 视频 \(String(rec.videoTitle.prefix(20)))"
            if !rec.quiz.timeStamp.isEmpty { sb += " \(rec.quiz.timeStamp)" }
            sb += "\n"
        }
        return sb
    }
}

/// v3.6.2：BiliLearn 生成管线（map-reduce + 自测/批改/变式/复盘/英语专项/答疑），与 Android LearnGenerator 对齐。
@MainActor
struct LearnGenerator {
    let backend: BackendApi

    // MARK: - 基础

    /// 按行边界切块（不把一句字幕切成两半）。
    static func chunkTranscript(_ transcript: String, chunkChars: Int = 6000) -> [String] {
        if transcript.count <= chunkChars { return [transcript] }
        var chunks: [String] = []
        var buf = ""
        for line in transcript.split(separator: "\n", omittingEmptySubsequences: false) {
            let l = String(line)
            if !buf.isEmpty && buf.count + l.count + 1 > chunkChars {
                chunks.append(buf)
                buf = ""
            }
            if !buf.isEmpty { buf += "\n" }
            buf += l
        }
        if !buf.isEmpty { chunks.append(buf) }
        return chunks
    }

    /// 模型回复 → JSON：剥 ```json 围栏、截取首尾大括号。
    static func parseJsonObject(_ reply: String) throws -> JSON {
        var text = reply.trimmingCharacters(in: .whitespacesAndNewlines)
        if let r = text.range(of: "```") {
            let after = text[r.upperBound...]
            let body = after.hasPrefix("json") ? String(after.dropFirst(4)) : String(after)
            if let end = body.range(of: "```") {
                text = String(body[body.startIndex..<end.lowerBound])
                    .trimmingCharacters(in: .whitespacesAndNewlines)
            }
        }
        guard let start = text.firstIndex(of: "{"), let end = text.lastIndex(of: "}"), start < end else {
            throw AppError("模型没有返回合法 JSON")
        }
        let sub = String(text[start...end])
        guard let data = sub.data(using: .utf8),
              let obj = (try? JSONSerialization.jsonObject(with: data)) as? JSON else {
            throw AppError("模型返回的 JSON 解析失败")
        }
        return obj
    }

    /// v3.6.3：BiliLearn 全链路统一走独立场景 `learn`（与 Android AiRequestMode.LEARN 对齐），
    /// 并带上用户在 App 里为该场景自选的模型；没选就传 nil，由后端回退链决定默认模型。
    private static let scene = "learn"

    private func ask(_ prompt: String, feature: String, cacheKey: String? = nil) async throws -> JSON {
        let messages: [JSON] = [
            ["role": "system", "content": LearnPromptsV2.system],
            ["role": "user", "content": prompt]
        ]
        let reply = try await backend.aiChatStream(
            feature: Self.scene, messages: messages,
            modelId: SessionStore.shared.modelChoice(Self.scene), cacheKey: cacheKey
        )
        return try LearnGenerator.parseJsonObject(reply)
    }

    private func askText(_ prompt: String, feature: String) async throws -> String {
        // @@SYSTEM@@...@@USER@@... 形式：拆成 system/user 两条消息
        var messages: [JSON] = []
        if prompt.hasPrefix("@@SYSTEM@@") {
            let rest = String(prompt.dropFirst(10))
            if let idx = rest.range(of: "@@USER@@") {
                messages.append(["role": "system", "content": String(rest[rest.startIndex..<idx.lowerBound])])
                messages.append(["role": "user", "content": String(rest[idx.upperBound...])])
            } else {
                messages.append(["role": "user", "content": rest])
            }
        } else {
            messages.append(["role": "system", "content": LearnPromptsV2.system])
            messages.append(["role": "user", "content": prompt])
        }
        let reply = try await backend.aiChatStream(
            feature: Self.scene, messages: messages,
            modelId: SessionStore.shared.modelChoice(Self.scene), cacheKey: nil
        )
        return reply.trimmingCharacters(in: .whitespacesAndNewlines)
    }

    // MARK: - 解析

    static func block(_ o: JSON) -> LearnBlock {
        var b = LearnBlock()
        b.type = o.jstr("type").isEmpty ? "text" : o.jstr("type")
        b.content = o.jstr("content")
        b.items = (o["items"] as? [Any])?.compactMap { $0 as? String } ?? []
        b.ordered = o.jbool("ordered")
        b.language = o.jstr("language")
        b.headers = (o["headers"] as? [Any])?.compactMap { $0 as? String } ?? []
        b.rows = (o["rows"] as? [Any])?.compactMap { row in
            (row as? [Any])?.compactMap { $0 as? String }
        } ?? []
        return b
    }

    static func section(_ o: JSON) -> LearnSection {
        var s = LearnSection()
        s.type = o.jstr("type").isEmpty ? "concept" : o.jstr("type")
        s.heading = o.jstr("heading")
        s.timeStamp = o.jstr("time_stamp")
        s.important = o.jbool("important")
        s.blocks = o.jarr("blocks").map { block($0) }
        return s
    }

    static func chapter(_ o: JSON) -> LearnChapter {
        var c = LearnChapter()
        c.title = o.jstr("title")
        c.timeStamp = o.jstr("time_stamp")
        c.intro = o.jstr("intro")
        c.sections = o.jarr("sections").map { section($0) }
        c.summary = o.jstr("summary")
        c.keyPoints = (o["key_points"] as? [Any])?.compactMap { $0 as? String } ?? []
        return c
    }

    static func quizItem(_ o: JSON, no: Int) -> LearnQuizItem {
        var q = LearnQuizItem()
        q.no = o.jint("no") != 0 ? o.jint("no") : no
        q.difficulty = o.jstr("difficulty").isEmpty ? "basic" : o.jstr("difficulty")
        q.type = o.jstr("type").isEmpty ? "single" : o.jstr("type")
        q.stem = o.jstr("stem")
        q.options = (o["options"] as? [Any])?.compactMap { $0 as? String } ?? []
        q.answer = o.jstr("answer")
        q.explanation = o.jstr("explanation")
        q.knowledgePoint = o.jstr("knowledge_point")
        q.timeStamp = o.jstr("time_stamp")
        return q
    }

    // MARK: - 笔记主体（map-reduce）

    func generateNote(
        bvid: String, cid: Int64, title: String, subject: String, transcript: String,
        onStage: @escaping (String) -> Void = { _ in },
        onProgress: @escaping (Double) -> Void = { _ in }
    ) async throws -> LearnNote {
        guard !transcript.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty else {
            throw AppError("没有可用字幕，无法生成学习笔记")
        }
        let chunks = LearnGenerator.chunkTranscript(transcript)
        var sectionJsons: [JSON] = []
        onProgress(0.04)
        for (idx, chunk) in chunks.enumerated() {
            onStage("分段整理 \(idx + 1)/\(chunks.count)…")
            let obj = try await ask(
                LearnPromptsV2.chunk(subject: subject, transcript: chunk, chunkNo: idx + 1, total: chunks.count),
                feature: "summary", cacheKey: nil
            )
            sectionJsons.append(contentsOf: obj.jarr("sections"))
            onProgress(0.06 + 0.68 * Double(idx + 1) / Double(chunks.count))
        }
        if sectionJsons.isEmpty { throw AppError("分段结果为空，请重试") }

        onStage("汇总章节与脑图…")
        onProgress(0.76)
        let digest: [Any] = sectionJsons.prefix(60).map { s -> JSON in
            [
                "type": s.jstr("type"),
                "heading": s.jstr("heading"),
                "time_stamp": s.jstr("time_stamp"),
                "important": s.jbool("important"),
                "blocks": s.jarr("blocks")
            ]
        }
        let digestStr = (try? JSONSerialization.data(withJSONObject: digest, options: []))
            .flatMap { String(data: $0, encoding: .utf8) } ?? "[]"
        let reduced = try await ask(
            LearnPromptsV2.reduce(subject: subject, sectionSummaries: digestStr, videoTitle: title),
            feature: "summary", cacheKey: nil
        )

        let now = Date()
        var note = LearnNote(
            title: reduced.jstr("title").isEmpty ? title : reduced.jstr("title"),
            sourceTitle: title,
            bvid: bvid,
            cid: cid,
            subject: subject,
            status: "unread",
            createdAt: now,
            updatedAt: now,
            markdown: "",
            keyPoints: (reduced["exam_points"] as? [Any])?.compactMap { $0 as? String } ?? []
        )
        note.summary = reduced.jstr("summary")
        note.chapters = reduced.jarr("chapters").map { LearnGenerator.chapter($0) }
        note.examPoints = (reduced["exam_points"] as? [Any])?.compactMap { $0 as? String } ?? []
        note.mindmap = (reduced["mindmap"] as? [Any])?.compactMap { $0 as? String } ?? []
        if note.chapters.isEmpty { throw AppError("汇总结果为空，请重试") }
        onProgress(0.88)

        if subject == "english" {
            do {
                onStage("生成核心词汇与语音现象…")
                onProgress(0.9)
                let extras = try await englishExtras(note: note, transcript: transcript)
                note.words = extras.words
                note.pronunciations = extras.pronunciations
            } catch { /* 失败不拖垮主笔记 */ }
            do {
                onStage("生成精听听写练习…")
                onProgress(0.95)
                note.dictation = try await dictation(transcript: transcript)
            } catch { }
            onProgress(0.99)
        }
        return note
    }

    // MARK: - 自测

    func generateQuiz(note: LearnNote, perTier: Int = 3, onStage: @escaping (String) -> Void = { _ in }) async throws -> [LearnQuizItem] {
        onStage("生成阶梯自测题…")
        let obj = try await ask(
            LearnPromptsV2.quiz(subject: note.subject, noteJson: Self.noteJson(note), perTier: perTier),
            feature: "quiz"
        )
        return obj.jarr("questions").enumerated().map { idx, q in
            LearnGenerator.quizItem(q, no: idx + 1)
        }
    }

    func judge(quiz: LearnQuizItem, userAnswer: String) async throws -> (correct: Bool, feedback: String) {
        let obj = try await ask(
            LearnPromptsV2.quizJudge(
                stem: quiz.stem, qtype: quiz.type, options: quiz.options,
                referenceAnswer: quiz.answer, userAnswer: userAnswer,
                knowledgePoint: quiz.knowledgePoint
            ),
            feature: "quiz"
        )
        return (obj.jbool("correct"), obj.jstr("feedback"))
    }

    func explain(quiz: LearnQuizItem, isCorrect: Bool) async throws -> String {
        let obj = try await ask(
            LearnPromptsV2.quizExplain(
                stem: quiz.stem, options: quiz.options,
                correctAnswer: quiz.answer, isCorrect: isCorrect
            ),
            feature: "quiz"
        )
        return obj.jstr("feedback")
    }

    func variant(note: LearnNote, quiz: LearnQuizItem) async throws -> LearnQuizItem {
        let qJson = (try? JSONSerialization.data(withJSONObject: [
            "stem": quiz.stem, "type": quiz.type, "options": quiz.options,
            "answer": quiz.answer, "time_stamp": quiz.timeStamp
        ], options: [])).flatMap { String(data: $0, encoding: .utf8) } ?? "{}"
        let obj = try await ask(
            LearnPromptsV2.variant(subject: note.subject, noteJson: Self.noteJson(note), questionJson: qJson),
            feature: "quiz"
        )
        var v = LearnGenerator.quizItem(obj, no: quiz.no)
        v.difficulty = quiz.difficulty
        if v.timeStamp.isEmpty { v.timeStamp = quiz.timeStamp }
        return v
    }

    // MARK: - 脑图 / 复盘 / 英语 / 答疑

    func mindmap(note: LearnNote) async throws -> [String] {
        let obj = try await ask(LearnPromptsV2.mindmap(noteJson: Self.noteJson(note)), feature: "summary")
        return (obj["mindmap"] as? [Any])?.compactMap { $0 as? String } ?? []
    }

    func review(note: LearnNote, wrong: [LearnWrongRecord]) async throws -> LearnReview {
        let wrongJson = (try? JSONSerialization.data(withJSONObject: wrong.prefix(20).map { r -> JSON in
            [
                "stem": r.quiz.stem, "user_answer": r.quiz.userAnswer,
                "answer": r.quiz.answer, "knowledge_point": r.quiz.knowledgePoint
            ]
        }, options: [])).flatMap { String(data: $0, encoding: .utf8) } ?? "[]"
        let obj = try await ask(
            LearnPromptsV2.review(noteJson: Self.noteJson(note), wrongJson: wrongJson),
            feature: "summary"
        )
        var rv = LearnReview()
        rv.summary = obj.jstr("summary")
        rv.weakPoints = obj.jarr("weak_points").map { w in
            var p = LearnWeakPoint()
            p.point = w.jstr("point")
            p.reason = w.jstr("reason")
            p.priority = w.jstr("priority").isEmpty ? "medium" : w.jstr("priority")
            p.replayTimestamps = (w["replay_timestamps"] as? [Any])?.compactMap { $0 as? String } ?? []
            p.suggestion = w.jstr("suggestion")
            return p
        }
        rv.generatedAt = Date().timeIntervalSince1970
        return rv
    }

    func englishExtras(note: LearnNote, transcript: String) async throws -> (words: [LearnWord], pronunciations: [LearnPronunciation]) {
        let obj = try await ask(
            LearnPromptsV2.englishExtras(transcript: transcript, noteJson: Self.noteJson(note)),
            feature: "summary"
        )
        let words: [LearnWord] = obj.jarr("words").map { w in
            var x = LearnWord()
            x.word = w.jstr("word")
            x.phonetic = w.jstr("phonetic")
            x.meaning = w.jstr("meaning")
            x.sentence = w.jstr("sentence")
            x.timeStamp = w.jstr("time_stamp")
            return x
        }
        let prons: [LearnPronunciation] = obj.jarr("pronunciations").map { p in
            var x = LearnPronunciation()
            x.phenomenon = p.jstr("phenomenon")
            x.sentence = p.jstr("sentence")
            x.timeStamp = p.jstr("time_stamp")
            return x
        }
        return (words, prons)
    }

    func dictation(transcript: String) async throws -> [LearnDictation] {
        let obj = try await ask(LearnPromptsV2.dictation(transcript: transcript), feature: "summary")
        return obj.jarr("items").map { d in
            var x = LearnDictation()
            x.sentence = d.jstr("sentence")
            x.blanks = (d["blanks"] as? [Any])?.compactMap { $0 as? String } ?? []
            x.answers = (d["answers"] as? [Any])?.compactMap { $0 as? String } ?? []
            x.translation = d.jstr("translation")
            x.hint = d.jstr("hint")
            x.timeStamp = d.jstr("time_stamp")
            return x
        }
    }

    func reExplain(note: LearnNote, sectionText: String) async throws -> String {
        try await askText(
            LearnPromptsV2.reExplain(sectionText: sectionText, noteJson: Self.noteJson(note)),
            feature: "ask"
        )
    }

    func chat(note: LearnNote, question: String, history: String) async throws -> String {
        try await askText(
            LearnPromptsV2.chat(question: question, noteJson: Self.noteJson(note), history: history),
            feature: "ask"
        )
    }

    // MARK: - 工具

    /// 笔记 → 紧凑 JSON（喂给提示词）。
    static func noteJson(_ note: LearnNote) -> String {
        var root: JSON = [
            "title": note.title,
            "summary": note.summary,
            "exam_points": note.examPoints,
            "subject": note.subject
        ]
        root["chapters"] = note.chapters.map { ch -> JSON in
            [
                "title": ch.title,
                "time_stamp": ch.timeStamp,
                "intro": ch.intro,
                "summary": ch.summary,
                "key_points": ch.keyPoints,
                "sections": ch.sections.map { s -> JSON in
                    [
                        "type": s.type,
                        "heading": s.heading,
                        "time_stamp": s.timeStamp,
                        "important": s.important,
                        "blocks": s.blocks.map { b -> JSON in
                            var o: JSON = ["type": b.type]
                            if !b.content.isEmpty { o["content"] = b.content }
                            if !b.items.isEmpty { o["items"] = b.items }
                            if !b.headers.isEmpty { o["headers"] = b.headers }
                            if !b.rows.isEmpty { o["rows"] = b.rows }
                            return o
                        }
                    ]
                }
            ]
        }
        guard let data = try? JSONSerialization.data(withJSONObject: root, options: []),
              let str = String(data: data, encoding: .utf8) else { return "{}" }
        return String(str.prefix(12000))
    }

    /// 小节 → 纯文本（换种讲法/导出用）。
    static func sectionText(_ s: LearnSection) -> String {
        var out = "【\(s.heading)】\(s.timeStamp)\n"
        for b in s.blocks {
            switch b.type {
            case "steps", "list":
                out += b.items.enumerated().map { i, it in
                    (b.type == "steps" || b.ordered) ? "\(i + 1). \(it)" : "· \(it)"
                }.joined(separator: "\n") + "\n"
            case "table":
                out += b.headers.joined(separator: " | ") + "\n"
                out += b.rows.map { $0.joined(separator: " | ") }.joined(separator: "\n") + "\n"
            default:
                if !b.content.isEmpty { out += b.content + "\n" }
            }
        }
        return out
    }

    /// 笔记 → LaTeX 文档（导出）。
    static func latex(_ note: LearnNote) -> String {
        var s = "\\documentclass[11pt]{article}\n\\usepackage{ctex}\n\\usepackage{amsmath,amssymb}\n"
        s += "\\usepackage{geometry}\n\\geometry{margin=2.2cm}\n\\begin{document}\n"
        s += "\\title{\(note.title)}\n\\maketitle\n"
        if !note.summary.isEmpty { s += "\\begin{abstract}\n\(note.summary)\n\\end{abstract}\n" }
        for (i, ch) in note.chapters.enumerated() {
            s += "\\section{\(ch.title)}\n"
            if !ch.intro.isEmpty { s += "\\textit{\(ch.intro)}\n\n" }
            for sec in ch.sections {
                s += "\\subsection{\(sec.heading)}\n"
                if !sec.timeStamp.isEmpty { s += "\\textit{[\(sec.timeStamp)]}\n\n" }
                for b in sec.blocks {
                    switch b.type {
                    case "formula": s += "\\[\n\(b.content)\n\\]\n"
                    case "steps", "list":
                        s += "\\begin{itemize}\n" + b.items.map { "\\item \($0)" }.joined(separator: "\n") + "\n\\end{itemize}\n"
                    case "code": s += "\\begin{verbatim}\n\(b.content)\n\\end{verbatim}\n"
                    case "table":
                        let cols = max(b.headers.count, b.rows.first?.count ?? 1)
                        s += "\\begin{tabular}{\(String(repeating: "l", count: cols))}\n\\hline\n"
                        if !b.headers.isEmpty { s += b.headers.joined(separator: " & ") + " \\\\\n\\hline\n" }
                        for r in b.rows { s += r.joined(separator: " & ") + " \\\\\n" }
                        s += "\\hline\n\\end{tabular}\n"
                    default:
                        if !b.content.isEmpty { s += "\(b.content)\n\n" }
                    }
                }
            }
            if !ch.summary.isEmpty { s += "\\textbf{本章小结：}\(ch.summary)\n\n" }
            if !ch.keyPoints.isEmpty {
                s += "\\textbf{要点：}\n\\begin{itemize}\n"
                s += ch.keyPoints.map { "\\item \($0)" }.joined(separator: "\n")
                s += "\n\\end{itemize}\n"
            }
            _ = i
        }
        if !note.examPoints.isEmpty {
            s += "\\section{高频考点}\n\\begin{itemize}\n"
            s += note.examPoints.map { "\\item \($0)" }.joined(separator: "\n")
            s += "\n\\end{itemize}\n"
        }
        s += "\\end{document}\n"
        return s
    }
}
