import SwiftUI

enum LearnPrompts {
    static let system = "你是「BiliLearn-AI」的资深学习助教，擅长把视频课程内容整理成结构化学习笔记。所有时间戳必须使用 HH:MM:SS 格式，且必须来自提供的字幕时间戳，禁止编造。数学公式用 LaTeX 表示：行内 $...$，独立公式 $$...$$。中文输出。"

    static func notePrompt(title: String, transcript: String) -> String {
        var p = "请根据下面的课程讲稿，整理一份可以直接复习的「教材精编」学习笔记，只输出 Markdown 正文（不要代码块包裹）。\n"
        p += "结构要求：\n"
        p += "1. 第一行用 `# 标题` 给出笔记标题；随后用 > 引用写出 4-8 句内容概述。\n"
        p += "2. 正文按学习逻辑分 3-8 个 `## 章节`；每个章节内部用小节标题 `###` 组织：先给严谨的定义/概念，再讲原理推导（步骤分条列出），再给例题与完整解答（如讲稿中有），最后给易错提醒。\n"
        p += "3. 关键公式必须用 LaTeX：行内 $...$，独立公式 $$...$$；推导过程不能省略。\n"
        p += "4. 讲稿里出现的时间点用 `MM:SS` 或 `HH:MM:SS` 标在对应知识点后面。\n"
        p += "5. 最后加一个 `## 重点速记` 章节，用无序列表列出 5-10 条必须掌握的结论。\n"
        p += "6. 只写讲稿支持的事实，不要编造，不要出现「根据字幕」等元话语。\n\n"
        p += "课程标题：\(title)\n\n讲稿：\n\(String(transcript.prefix(20000)))"
        return p
    }

    static func quizPrompt(noteMarkdown: String) -> String {
        var p = "以下是一份课程学习笔记。请基于笔记内容出 5 道自测题（基础/中档/拔高都要有），只输出 JSON：\n"
        p += "{\"questions\":[{\"difficulty\":\"basic\",\"type\":\"single\",\"stem\":\"题干\",\"options\":[\"选项1\",\"选项2\",\"选项3\",\"选项4\"],\"answer\":\"A\",\"explanation\":\"解析\",\"knowledge_point\":\"知识点\"}]}\n"
        p += "规则：type 只能取 single（单选，options 给 4 个纯文本选项，answer 给字母 A/B/C/D）、judge（判断，options 为空，answer 只能为“正确”或“错误”）、fill（填空，题干用 ____ 标空，answer 给答案，多个空用 | 分隔）、calc（计算，answer 给最终结果）；difficulty 只能取 basic/medium/advanced；explanation 说明解题思路与易错点；公式用 LaTeX。\n\n笔记：\n\(String(noteMarkdown.prefix(8000)))"
        return p
    }
}

struct LearnView: View {
    let onPlayAt: (Video, Double) -> Void

    @EnvironmentObject private var app: AppModel
    @Environment(\.palette) private var C

    @State private var notes: [LearnNote] = []
    @State private var input = ""
    @State private var generating = false
    @State private var stage = ""
    @State private var errorText = ""
    @State private var openedNote: LearnNote?

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 16) {
                VStack(alignment: .leading, spacing: 4) {
                    Text("BiliLearn")
                        .font(.system(size: 24, weight: .bold))
                        .foregroundStyle(C.t1)
                    Text("输入视频 BV 号 / 链接 / 关键词，AI 自动整理教材精编笔记与自测题")
                        .font(.system(size: 11))
                        .foregroundStyle(C.t2)
                }
                .padding(.top, 6)

                GlassCard(padding: 14) {
                    VStack(alignment: .leading, spacing: 10) {
                        HStack(spacing: 8) {
                            Image(systemName: "graduationcap.fill")
                                .foregroundStyle(C.brand)
                            TextField("BV 号 / 视频链接 / 关键词", text: $input)
                                .font(.system(size: 14))
                                .foregroundStyle(C.t1)
                                .autocapitalization(.none)
                                .disableAutocorrection(true)
                                .submitLabel(.go)
                                .onSubmit {
                                    Task { await generate() }
                                }
                        }
                        .padding(.horizontal, 12)
                        .padding(.vertical, 10)
                        .background(C.soft, in: RoundedRectangle(cornerRadius: 14, style: .continuous))

                        BrandButton(title: generating ? "正在整理…" : "生成学习笔记", icon: "sparkles") {
                            Task { await generate() }
                        }
                        .disabled(generating)
                        .opacity(generating ? 0.6 : 1)

                        if generating && !stage.isEmpty {
                            HStack(spacing: 8) {
                                ProgressView().controlSize(.small)
                                Text(stage)
                                    .font(.system(size: 12))
                                    .foregroundStyle(C.t2)
                            }
                        }
                        if !errorText.isEmpty {
                            Text(errorText)
                                .font(.system(size: 12))
                                .foregroundStyle(C.brand)
                        }
                    }
                }

                if notes.isEmpty && !generating {
                    VStack(spacing: 8) {
                        Image(systemName: "book.closed")
                            .font(.system(size: 34))
                            .foregroundStyle(C.t3.opacity(0.35))
                        Text("还没有学习笔记")
                            .font(.system(size: 13, weight: .medium))
                            .foregroundStyle(C.t2)
                        Text("在上方输入视频，生成第一份笔记")
                            .font(.system(size: 11))
                            .foregroundStyle(C.t3)
                    }
                    .frame(maxWidth: .infinity)
                    .padding(.top, 40)
                }

                ForEach(notes) { note in
                    noteCard(note)
                }

                Color.clear.frame(height: 96)
            }
            .padding(.horizontal, 14)
        }
        .task {
            notes = NoteStore.load()
        }
        .fullScreenCover(item: $openedNote, onDismiss: {
            notes = NoteStore.load()
        }) { note in
            LearnNoteDetailView(note: note, onPlayAt: onPlayAt)
                .environmentObject(app)
        }
    }

    private func noteCard(_ note: LearnNote) -> some View {
        Button {
            openedNote = note
        } label: {
            VStack(alignment: .leading, spacing: 8) {
                HStack(alignment: .top) {
                    Text(note.title)
                        .font(.system(size: 15, weight: .semibold))
                        .foregroundStyle(C.t1)
                        .lineLimit(2)
                        .multilineTextAlignment(.leading)
                    Spacer(minLength: 6)
                    Button {
                        NoteStore.delete(id: note.id)
                        notes = NoteStore.load()
                    } label: {
                        Image(systemName: "trash")
                            .font(.system(size: 12))
                            .foregroundStyle(C.t3)
                            .padding(4)
                    }
                    .buttonStyle(.plain)
                }
                if !note.keyPoints.isEmpty {
                    Text(note.keyPoints.prefix(2).joined(separator: " · "))
                        .font(.system(size: 12))
                        .foregroundStyle(C.t2)
                        .lineLimit(2)
                        .multilineTextAlignment(.leading)
                }
                HStack(spacing: 8) {
                    Label(note.bvid, systemImage: "play.rectangle")
                    if !note.quiz.isEmpty {
                        Label("\(note.quiz.count) 道自测", systemImage: "checkmark.circle")
                    }
                    Spacer()
                    Text(note.createdAt.formatted(date: .numeric, time: .shortened))
                }
                .font(.system(size: 11))
                .foregroundStyle(C.t3)
            }
            .padding(14)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(C.card, in: RoundedRectangle(cornerRadius: 18, style: .continuous))
            .overlay(RoundedRectangle(cornerRadius: 18, style: .continuous).strokeBorder(C.line.opacity(0.6), lineWidth: 0.8))
        }
        .buttonStyle(.plain)
    }

    private func generate() async {
        guard !generating else { return }
        errorText = ""
        let raw = input.trimmingCharacters(in: .whitespacesAndNewlines)
        if raw.isEmpty {
            errorText = "请输入 BV 号、视频链接或关键词"
            return
        }
        if SessionStore.shared.guest && !SessionStore.shared.isLoggedIn {
            errorText = "AI 功能需要登录 B 站账号"
            return
        }
        generating = true
        stage = "正在解析视频…"
        do {
            var bvid = extractBvid(raw)
            if bvid.isEmpty {
                stage = "正在搜索相关视频…"
                let results = try await app.bili.searchVideo(keyword: raw)
                if let first = results.first {
                    bvid = first.bvid
                }
            }
            if bvid.isEmpty {
                throw AppError("没有找到对应的视频，请检查 BV 号或关键词")
            }
            stage = "正在获取视频信息…"
            let res = try await app.bili.videoView(bvid: bvid)
            let video = res.video
            let cid = res.pages.first?.cid ?? video.cid
            stage = "正在获取视频讲稿…"
            let transcript = await app.bili.transcript(bvid: bvid, cid: cid)
            let material: String
            if transcript.isEmpty {
                material = "视频标题：\(video.title)\n视频简介：\(video.desc)\n（该视频没有字幕，请仅依据标题与简介整理要点，不要编造细节。）"
            } else {
                material = transcript
            }
            if SessionStore.shared.backendToken.isEmpty {
                _ = await app.backend.ensureRegistered()
            }
            stage = "AI 正在整理教材精编笔记…"
            let notePayload: [JSON] = [
                ["role": "system", "content": LearnPrompts.system],
                ["role": "user", "content": LearnPrompts.notePrompt(title: video.title, transcript: material)]
            ]
            let reply = try await app.backend.aiChatStream(
                feature: "summary",
                messages: notePayload,
                modelId: nil,
                cacheKey: "learn-\(bvid)",
                onThinking: { delta in
                    stage = "AI 正在思考 · \(delta.count) 字"
                },
                onDelta: { _ in }
            )
            let markdown = reply.trimmingCharacters(in: .whitespacesAndNewlines)
            if markdown.isEmpty {
                throw AppError("AI 没有生成笔记，请重试")
            }
            stage = "正在生成自测题…"
            let quizPayload: [JSON] = [
                ["role": "system", "content": LearnPrompts.system],
                ["role": "user", "content": LearnPrompts.quizPrompt(noteMarkdown: markdown)]
            ]
            var questions: [QuizQuestion] = []
            if let quizReply = try? await app.backend.aiChatStream(
                feature: "quiz",
                messages: quizPayload,
                modelId: nil,
                cacheKey: nil,
                onThinking: { _ in },
                onDelta: { _ in }
            ) {
                questions = parseQuiz(quizReply)
            }
            let title = extractTitle(markdown, fallback: video.title)
            let note = LearnNote(
                title: title,
                sourceTitle: video.title,
                bvid: bvid,
                markdown: markdown,
                keyPoints: extractKeyPoints(markdown),
                quiz: questions
            )
            NoteStore.add(note)
            notes = NoteStore.load()
            input = ""
            generating = false
            stage = ""
            openedNote = note
            await app.refreshCredits()
        } catch {
            errorText = error.localizedDescription
            generating = false
            stage = ""
        }
    }

    private func extractTitle(_ markdown: String, fallback: String) -> String {
        for line in markdown.split(separator: "\n") {
            let s = line.trimmingCharacters(in: .whitespaces)
            if s.hasPrefix("# ") {
                let t = String(s.dropFirst(2)).trimmingCharacters(in: .whitespaces)
                if !t.isEmpty { return t }
            }
        }
        return fallback
    }

    private func extractKeyPoints(_ markdown: String) -> [String] {
        var points: [String] = []
        var inSection = false
        for line in markdown.split(separator: "\n") {
            let s = line.trimmingCharacters(in: .whitespaces)
            if s.hasPrefix("## ") {
                inSection = s.contains("重点")
                continue
            }
            if inSection {
                if s.hasPrefix("- ") || s.hasPrefix("* ") {
                    points.append(String(s.dropFirst(2)))
                } else if let dot = s.range(of: ". ") , s.first?.isNumber == true {
                    points.append(String(s[dot.upperBound...]))
                }
            }
        }
        return points
    }

    private func parseQuiz(_ reply: String) -> [QuizQuestion] {
        var s = reply.trimmingCharacters(in: .whitespacesAndNewlines)
        if let start = s.firstIndex(of: "{"), let end = s.lastIndex(of: "}") {
            s = String(s[start...end])
        }
        guard let data = s.data(using: .utf8),
              let obj = (try? JSONSerialization.jsonObject(with: data)) as? JSON else { return [] }
        return obj.jarr("questions").compactMap { q in
            let stem = q.jstr("stem")
            if stem.isEmpty { return nil }
            var options: [String] = []
            for o in q.jarrAny("options") {
                if let str = o as? String { options.append(str) }
            }
            return QuizQuestion(
                difficulty: q.jstr("difficulty").isEmpty ? "basic" : q.jstr("difficulty"),
                type: q.jstr("type").isEmpty ? "single" : q.jstr("type"),
                stem: stem,
                options: options,
                answer: q.jstr("answer"),
                explanation: q.jstr("explanation"),
                knowledgePoint: q.jstr("knowledge_point")
            )
        }
    }
}

struct LearnNoteDetailView: View {
    let note: LearnNote
    let onPlayAt: (Video, Double) -> Void

    @EnvironmentObject private var app: AppModel
    @Environment(\.palette) private var C
    @Environment(\.dismiss) private var dismiss

    @State private var showQuiz = false
    @State private var answers: [String: String] = [:]
    @State private var results: [String: Bool] = [:]

    var body: some View {
        NavigationStack {
            ZStack {
                C.bg.ignoresSafeArea()
                ScrollView {
                    VStack(alignment: .leading, spacing: 14) {
                        HStack(spacing: 10) {
                            GhostButton(title: "播放原视频", icon: "play.fill") {
                                let video = Video(id: 0, bvid: note.bvid, title: note.sourceTitle)
                                dismiss()
                                DispatchQueue.main.asyncAfter(deadline: .now() + 0.35) {
                                    onPlayAt(video, 0)
                                }
                            }
                            GhostButton(title: showQuiz ? "查看笔记" : "开始自测", icon: showQuiz ? "doc.text" : "checkmark.circle") {
                                withAnimation(.easeInOut(duration: 0.2)) {
                                    showQuiz.toggle()
                                }
                            }
                        }
                        if showQuiz {
                            quizSection
                        } else {
                            GlassCard(padding: 12) {
                                MarkdownView(markdown: note.markdown)
                            }
                        }
                        Color.clear.frame(height: 30)
                    }
                    .padding(.horizontal, 14)
                    .padding(.top, 8)
                }
            }
            .navigationTitle(note.title)
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .navigationBarLeading) {
                    Button("关闭") { dismiss() }
                        .foregroundStyle(C.brand)
                }
            }
        }
    }

    private var quizSection: some View {
        VStack(alignment: .leading, spacing: 12) {
            if note.quiz.isEmpty {
                Text("这份笔记没有生成自测题，可以重新生成笔记。")
                    .font(.system(size: 13))
                    .foregroundStyle(C.t2)
                    .padding(.top, 20)
            }
            ForEach(Array(note.quiz.enumerated()), id: \.element.id) { index, q in
                quizCard(index: index, q: q)
            }
        }
    }

    private func quizCard(index: Int, q: QuizQuestion) -> some View {
        let submitted = results[q.id] != nil
        return VStack(alignment: .leading, spacing: 10) {
            HStack(spacing: 6) {
                Text("第 \(index + 1) 题")
                    .font(.system(size: 12, weight: .semibold))
                    .foregroundStyle(C.brand)
                Text(difficultyLabel(q.difficulty))
                    .font(.system(size: 10, weight: .medium))
                    .foregroundStyle(C.t2)
                    .padding(.horizontal, 6)
                    .padding(.vertical, 2)
                    .background(C.soft, in: Capsule())
                Spacer()
                if submitted {
                    Image(systemName: results[q.id] == true ? "checkmark.circle.fill" : "xmark.circle.fill")
                        .foregroundStyle(results[q.id] == true ? Color.green : C.brand)
                }
            }
            Text(q.stem)
                .font(.system(size: 14))
                .foregroundStyle(C.t1)
                .fixedSize(horizontal: false, vertical: true)
            if q.type == "single" || q.type == "judge" {
                let options = q.type == "judge" ? ["正确", "错误"] : q.options
                ForEach(Array(options.enumerated()), id: \.offset) { idx, option in
                    let letter = optionLetter(idx)
                    let chosen = answers[q.id] == letter || answers[q.id] == option
                    Button {
                        guard !submitted else { return }
                        answers[q.id] = optionKey(idx: idx, option: option, qType: q.type)
                        results[q.id] = checkChoice(q: q, idx: idx, option: option)
                    } label: {
                        HStack(alignment: .top, spacing: 8) {
                            Text(letter)
                                .font(.system(size: 12, weight: .semibold))
                                .foregroundStyle(chosen ? C.onBrand : C.t2)
                                .frame(width: 22, height: 22)
                                .background(chosen ? C.brand : C.soft, in: Circle())
                            Text(option)
                                .font(.system(size: 13))
                                .foregroundStyle(C.t1)
                                .multilineTextAlignment(.leading)
                            Spacer(minLength: 0)
                        }
                        .padding(10)
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .background(C.soft.opacity(chosen ? 0.9 : 0.5), in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                        .overlay(RoundedRectangle(cornerRadius: 12, style: .continuous).strokeBorder(chosen ? C.brand : Color.clear, lineWidth: 1))
                    }
                    .buttonStyle(.plain)
                }
            } else {
                let binding = Binding<String>(
                    get: { answers[q.id] ?? "" },
                    set: { answers[q.id] = $0 }
                )
                HStack(spacing: 8) {
                    TextField("输入答案", text: binding)
                        .font(.system(size: 13))
                        .foregroundStyle(C.t1)
                        .padding(.horizontal, 10)
                        .padding(.vertical, 9)
                        .background(C.soft, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                        .disabled(submitted)
                    Button("提交") {
                        results[q.id] = checkText(q: q, input: answers[q.id] ?? "")
                    }
                    .font(.system(size: 13, weight: .semibold))
                    .foregroundStyle(C.brand)
                    .disabled(submitted)
                }
            }
            if submitted {
                VStack(alignment: .leading, spacing: 6) {
                    Text(results[q.id] == true ? "回答正确" : "参考答案：\(q.answer)")
                        .font(.system(size: 12, weight: .semibold))
                        .foregroundStyle(results[q.id] == true ? Color.green : C.brand)
                    if !q.explanation.isEmpty {
                        Text(q.explanation)
                            .font(.system(size: 12))
                            .foregroundStyle(C.t2)
                            .fixedSize(horizontal: false, vertical: true)
                    }
                }
                .padding(10)
                .frame(maxWidth: .infinity, alignment: .leading)
                .background(C.soft, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
            }
        }
        .padding(14)
        .background(C.card, in: RoundedRectangle(cornerRadius: 18, style: .continuous))
        .overlay(RoundedRectangle(cornerRadius: 18, style: .continuous).strokeBorder(C.line.opacity(0.6), lineWidth: 0.8))
    }

    private func difficultyLabel(_ d: String) -> String {
        switch d {
        case "medium": return "中档"
        case "advanced": return "拔高"
        default: return "基础"
        }
    }

    private func optionLetter(_ idx: Int) -> String {
        let letters = ["A", "B", "C", "D", "E", "F"]
        return idx < letters.count ? letters[idx] : "\(idx + 1)"
    }

    private func optionKey(idx: Int, option: String, qType: String) -> String {
        if qType == "judge" { return option }
        return optionLetter(idx)
    }

    private func checkChoice(q: QuizQuestion, idx: Int, option: String) -> Bool {
        let ans = q.answer.trimmingCharacters(in: .whitespacesAndNewlines).uppercased()
        if ans.isEmpty { return false }
        if q.type == "judge" {
            return ans == option.uppercased() || ans == option
        }
        if ans == optionLetter(idx) { return true }
        if ans == option.trimmingCharacters(in: .whitespacesAndNewlines).uppercased() { return true }
        return false
    }

    private func checkText(q: QuizQuestion, input: String) -> Bool {
        let user = input.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        if user.isEmpty { return false }
        let ans = q.answer.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        if user == ans { return true }
        let blanks = ans.split(separator: "|").map { String($0).trimmingCharacters(in: .whitespaces) }
        let users = user.split(separator: "|").map { String($0).trimmingCharacters(in: .whitespaces) }
        if blanks.count == users.count && blanks.count > 0 {
            for (b, u) in zip(blanks, users) {
                let alts = b.split(separator: "/").map { String($0).trimmingCharacters(in: .whitespaces) }
                if !alts.contains(u) { return false }
            }
            return true
        }
        return false
    }
}
