import SwiftUI

/// v3.6.2：结构化学习笔记详情（与 Android LearnNoteScreen 六大分区对齐）：
/// 笔记 / 自测 / 脑图 / 复习 / 答疑 / 英语专项 + LaTeX 导出 + 换一种讲法 + 变式题 + 错题本。
struct LearnStructuredDetailView: View {
    let onPlayAt: (Video, Double) -> Void
    let onClose: () -> Void

    @EnvironmentObject private var app: AppModel
    @Environment(\.palette) private var C
    @Environment(\.colorScheme) private var scheme

    @State private var note: LearnNote
    @State private var tab = 0
    @State private var busy = false
    @State private var busyText = ""
    @State private var errorText = ""
    @State private var wrong: [LearnWrongRecord] = []
    @State private var answers: [String: String] = [:]
    @State private var variants: [String: LearnQuizItem] = [:]
    @State private var reExplains: [String: String] = [:]
    @State private var chatInput = ""
    @State private var chatLog: [ChatLine] = []

    @State private var dictInputs: [String: String] = [:]
    @State private var dictChecked: [String: Bool] = [:]
    @State private var latexText = ""
    @State private var showLatex = false

    init(note: LearnNote, onPlayAt: @escaping (Video, Double) -> Void, onClose: @escaping () -> Void) {
        _note = State(initialValue: note)
        self.onPlayAt = onPlayAt
        self.onClose = onClose
    }

    struct ChatLine: Identifiable {
        let id: Int
        let role: String
        let text: String
    }

    struct MindNode: Identifiable {
        let id: String
        let ts: String
        let label: String
    }

    private var generator: LearnGenerator { LearnGenerator(backend: app.backend) }

    private var tabs: [String] {
        var t = ["笔记", "自测", "脑图", "复习", "答疑"]
        if note.subject == "english" { t.append("英语") }
        return t
    }

    var body: some View {
        VStack(spacing: 0) {
            topBar
            tabBar
            if busy {
                HStack(spacing: 8) {
                    ProgressView().controlSize(.small)
                    Text(busyText.isEmpty ? "处理中…" : busyText)
                        .font(.system(size: 12))
                        .foregroundStyle(C.t2)
                }
                .padding(.vertical, 8)
            }
            if !errorText.isEmpty {
                Text(errorText)
                    .font(.system(size: 12))
                    .foregroundStyle(.red)
                    .padding(.horizontal, 16)
                    .padding(.bottom, 6)
            }
            ScrollView {
                VStack(alignment: .leading, spacing: 12) {
                    switch tab {
                    case 0: noteTab
                    case 1: quizTab
                    case 2: mindmapTab
                    case 3: reviewTab
                    case 4: chatTab
                    default: englishTab
                    }
                    Color.clear.frame(height: 40)
                }
                .padding(.horizontal, 14)
                .padding(.top, 10)
            }
        }
        .background(C.bg.ignoresSafeArea())
        .task { wrong = WrongBookStore.load().filter { $0.bvid == note.bvid } }
        .sheet(isPresented: $showLatex) {
            NavigationStack {
                ScrollView {
                    Text(latexText)
                        .font(.system(size: 11, design: .monospaced))
                        .foregroundStyle(C.t1)
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .padding(14)
                }
                .navigationTitle("LaTeX 导出")
                .navigationBarTitleDisplayMode(.inline)
                .toolbar {
                    ToolbarItem(placement: .confirmationAction) {
                        ShareLink(item: latexText) { Text("分享") }
                    }
                }
            }
        }
    }

    // MARK: - 顶栏 / Tab

    private var topBar: some View {
        HStack(spacing: 10) {
            Button(action: onClose) {
                Image(systemName: "chevron.left")
                    .font(.system(size: 16, weight: .semibold))
                    .foregroundStyle(C.t1)
            }
            .buttonStyle(.plain)
            VStack(alignment: .leading, spacing: 2) {
                Text(note.title)
                    .font(.system(size: 15, weight: .bold))
                    .foregroundStyle(C.t1)
                    .lineLimit(1)
                Text("\(LearnSubjects.label(note.subject)) · BiliLearn 教材精编")
                    .font(.system(size: 11))
                    .foregroundStyle(C.t2)
            }
            Spacer(minLength: 4)
            Button {
                latexText = LearnGenerator.latex(note)
                showLatex = true
            } label: {
                Text("LaTeX")
                    .font(.system(size: 12, weight: .semibold))
                    .foregroundStyle(C.brand)
                    .padding(.horizontal, 10)
                    .padding(.vertical, 6)
                    .background(C.brandSoft, in: Capsule())
            }
            .buttonStyle(.plain)
            Button {
                let next = LearnSubjects.nextStatus(note.status)
                note.status = next
                note.updatedAt = Date()
                persist()
            } label: {
                Text(LearnSubjects.statusLabel(note.status))
                    .font(.system(size: 12, weight: .semibold))
                    .foregroundStyle(C.onBrand)
                    .padding(.horizontal, 10)
                    .padding(.vertical, 6)
                    .background(C.brand, in: Capsule())
            }
            .buttonStyle(.plain)
            Button {
                onPlayAt(videoStub, 0)
            } label: {
                Image(systemName: "play.circle.fill")
                    .font(.system(size: 20))
                    .foregroundStyle(C.brand)
            }
            .buttonStyle(.plain)
        }
        .padding(.horizontal, 14)
        .padding(.vertical, 10)
    }

    private var tabBar: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 8) {
                ForEach(tabs.indices, id: \.self) { idx in
                    let on = tab == idx
                    Button { tab = idx } label: {
                        Text(tabs[idx])
                            .font(.system(size: 13, weight: on ? .semibold : .regular))
                            .foregroundStyle(on ? C.onBrand : C.t1)
                            .padding(.horizontal, 14)
                            .padding(.vertical, 7)
                            .background(on ? C.brand : C.card, in: Capsule())
                            .overlay(Capsule().strokeBorder(on ? C.brand : C.line, lineWidth: 1))
                    }
                    .buttonStyle(.plain)
                }
            }
            .padding(.horizontal, 14)
        }
        .padding(.bottom, 4)
    }

    private var videoStub: Video {
        Video(id: 0, bvid: note.bvid, cid: note.cid, upId: "", upName: "",
              title: note.sourceTitle.isEmpty ? note.title : note.sourceTitle)
    }

    private func seek(_ ts: String) {
        let sec = parseHms(ts)
        onPlayAt(videoStub, sec)
    }

    private func persist() {
        var all = NoteStore.load()
        if let idx = all.firstIndex(where: { $0.id == note.id }) {
            all[idx] = note
        } else {
            all.insert(note, at: 0)
        }
        NoteStore.save(all)
    }

    private func run(_ text: String, _ work: @escaping () async throws -> Void) {
        guard !busy else { return }
        busy = true
        busyText = text
        errorText = ""
        Task {
            do { try await work() } catch { errorText = error.localizedDescription }
            busy = false
            busyText = ""
        }
    }

    // MARK: - 笔记

    private var noteTab: some View {
        VStack(alignment: .leading, spacing: 12) {
            if !note.summary.isEmpty {
                GlassCard(padding: 14) {
                    VStack(alignment: .leading, spacing: 6) {
                        Text("内容概述")
                            .font(.system(size: 13, weight: .semibold))
                            .foregroundStyle(C.brand)
                        Text(note.summary)
                            .font(.system(size: 13))
                            .foregroundStyle(C.t1)
                            .lineSpacing(4)
                    }
                }
            }
            if !note.examPoints.isEmpty {
                GlassCard(padding: 14) {
                    VStack(alignment: .leading, spacing: 6) {
                        Text("高频考点")
                            .font(.system(size: 13, weight: .semibold))
                            .foregroundStyle(C.brand)
                        ForEach(note.examPoints, id: \.self) { p in
                            HStack(alignment: .top, spacing: 6) {
                                Text("•").foregroundStyle(C.brand)
                                Text(p).font(.system(size: 13)).foregroundStyle(C.t1)
                            }
                        }
                    }
                }
            }
            ForEach(note.chapters) { ch in
                ChapterCard(
                    chapter: ch,
                    dark: scheme == .dark,
                    reExplains: $reExplains,
                    onSeek: { seek($0) },
                    onReExplain: { sec in
                        run("换一种讲法…") {
                            let text = try await generator.reExplain(
                                note: note, sectionText: LearnGenerator.sectionText(sec)
                            )
                            reExplains[sec.id] = text
                        }
                    }
                )
            }
        }
    }

    // MARK: - 自测

    private var quizTab: some View {
        VStack(alignment: .leading, spacing: 12) {
            if note.quizzes.isEmpty {
                GlassCard(padding: 18) {
                    VStack(spacing: 10) {
                        Text("还没有自测题")
                            .font(.system(size: 15, weight: .semibold))
                            .foregroundStyle(C.t1)
                        Text("基于笔记生成阶梯式自测：基础 / 中档 / 拔高三档，涵盖单选、判断、填空与计算题")
                            .font(.system(size: 12))
                            .foregroundStyle(C.t2)
                            .multilineTextAlignment(.center)
                        BrandButton(title: busy ? "正在出题…" : "生成自测题", icon: "sparkles") {
                            run("生成自测题…") {
                                let list = try await generator.generateQuiz(note: note)
                                note.quizzes = list
                                note.updatedAt = Date()
                                persist()
                            }
                        }
                    }
                }
            } else {
                ForEach(note.quizzes) { q in
                    quizCard(q)
                }
                BrandButton(title: busy ? "正在出题…" : "重新生成自测题", icon: "arrow.clockwise") {
                    run("生成自测题…") {
                        let list = try await generator.generateQuiz(note: note)
                        note.quizzes = list
                        answers = [:]
                        persist()
                    }
                }
            }
        }
    }

    private func quizCard(_ q: LearnQuizItem) -> some View {
        let current = note.quizzes.first(where: { $0.id == q.id }) ?? q
        return GlassCard(padding: 14) {
            VStack(alignment: .leading, spacing: 10) {
                HStack(spacing: 6) {
                    Text("第 \(current.no) 题")
                        .font(.system(size: 12, weight: .semibold))
                        .foregroundStyle(C.t2)
                    tag(current.tierLabel)
                    tag(current.typeLabel)
                    Spacer()
                    if !current.timeStamp.isEmpty {
                        Button { seek(current.timeStamp) } label: {
                            Text("回看 \(current.timeStamp)")
                                .font(.system(size: 11, weight: .medium))
                                .foregroundStyle(C.brand)
                        }
                        .buttonStyle(.plain)
                    }
                }
                Text(current.stem)
                    .font(.system(size: 14, weight: .medium))
                    .foregroundStyle(C.t1)
                    .fixedSize(horizontal: false, vertical: true)

                if current.type == "single" && !current.options.isEmpty {
                    ForEach(Array(current.options.enumerated()), id: \.offset) { idx, opt in
                        let letter = String(UnicodeScalar(65 + idx)!)
                        Button {
                            answers[current.id] = letter
                        } label: {
                            HStack(spacing: 8) {
                                Text(letter)
                                    .font(.system(size: 12, weight: .bold))
                                    .frame(width: 22, height: 22)
                                    .background(
                                        answers[current.id] == letter ? C.brand : C.soft,
                                        in: Circle()
                                    )
                                    .foregroundStyle(answers[current.id] == letter ? C.onBrand : C.t1)
                                Text(opt).font(.system(size: 13)).foregroundStyle(C.t1)
                                Spacer(minLength: 0)
                            }
                            .padding(.vertical, 4)
                        }
                        .buttonStyle(.plain)
                    }
                } else if current.type == "judge" {
                    HStack(spacing: 10) {
                        ForEach(["正确", "错误"], id: \.self) { v in
                            Button { answers[current.id] = v } label: {
                                Text(v)
                                    .font(.system(size: 13, weight: .medium))
                                    .foregroundStyle(answers[current.id] == v ? C.onBrand : C.t1)
                                    .padding(.horizontal, 16)
                                    .padding(.vertical, 8)
                                    .background(answers[current.id] == v ? C.brand : C.soft, in: Capsule())
                            }
                            .buttonStyle(.plain)
                        }
                    }
                } else {
                    TextField(
                        current.type == "fill" ? "按空顺序填，多空用 | 分隔" : "填写答案",
                        text: Binding(
                            get: { answers[current.id] ?? "" },
                            set: { answers[current.id] = $0 }
                        )
                    )
                    .font(.system(size: 13))
                    .padding(.horizontal, 12)
                    .padding(.vertical, 9)
                    .background(C.soft, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                }

                HStack(spacing: 10) {
                    Button {
                        let ua = answers[current.id] ?? ""
                        guard !ua.isEmpty else { return }
                        run("AI 批改中…") {
                            let r = try await generator.judge(quiz: current, userAnswer: ua)
                            updateQuiz(current.id) { item in
                                item.userAnswer = ua
                                item.correct = r.correct
                                item.feedback = r.feedback
                            }
                            if !r.correct {
                                var rec = LearnWrongRecord(bvid: note.bvid, videoTitle: note.sourceTitle, quiz: current)
                                rec.quiz.userAnswer = ua
                                rec.quiz.feedback = r.feedback
                                WrongBookStore.add(rec)
                                wrong = WrongBookStore.load().filter { $0.bvid == note.bvid }
                            }
                        }
                    } label: {
                        Text("提交")
                            .font(.system(size: 13, weight: .semibold))
                            .foregroundStyle(C.onBrand)
                            .padding(.horizontal, 18)
                            .padding(.vertical, 8)
                            .background(C.brand, in: Capsule())
                    }
                    .buttonStyle(.plain)

                    Button {
                        run("生成变式题…") {
                            let v = try await generator.variant(note: note, quiz: current)
                            variants[current.id] = v
                        }
                    } label: {
                        Text("同类变式题")
                            .font(.system(size: 12, weight: .medium))
                            .foregroundStyle(C.brand)
                    }
                    .buttonStyle(.plain)
                    Spacer()
                }

                if let ok = current.correct {
                    VStack(alignment: .leading, spacing: 4) {
                        Text(ok ? "回答正确" : "回答有误")
                            .font(.system(size: 13, weight: .semibold))
                            .foregroundStyle(ok ? Color.green : Color.red)
                        if !current.feedback.isEmpty {
                            Text(current.feedback)
                                .font(.system(size: 12))
                                .foregroundStyle(C.t1)
                        }
                        if !current.explanation.isEmpty {
                            Text("解析：\(current.explanation)")
                                .font(.system(size: 12))
                                .foregroundStyle(C.t2)
                        }
                        Text("参考答案：\(current.answer)")
                            .font(.system(size: 12))
                            .foregroundStyle(C.t2)
                    }
                }

                if let v = variants[current.id] {
                    VStack(alignment: .leading, spacing: 6) {
                        Text("变式题")
                            .font(.system(size: 12, weight: .semibold))
                            .foregroundStyle(C.brand)
                        Text(v.stem).font(.system(size: 13)).foregroundStyle(C.t1)
                        if !v.options.isEmpty {
                            ForEach(Array(v.options.enumerated()), id: \.offset) { idx, opt in
                                Text("\(String(UnicodeScalar(65 + idx)!)). \(opt)")
                                    .font(.system(size: 12))
                                    .foregroundStyle(C.t2)
                            }
                        }
                        Text("答案：\(v.answer)").font(.system(size: 12)).foregroundStyle(C.t2)
                        if !v.explanation.isEmpty {
                            Text("解析：\(v.explanation)").font(.system(size: 12)).foregroundStyle(C.t2)
                        }
                    }
                    .padding(10)
                    .background(C.soft, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                }
            }
        }
    }

    private func updateQuiz(_ id: String, _ mutate: (inout LearnQuizItem) -> Void) {
        guard let idx = note.quizzes.firstIndex(where: { $0.id == id }) else { return }
        var item = note.quizzes[idx]
        mutate(&item)
        note.quizzes[idx] = item
        note.updatedAt = Date()
        persist()
    }

    private func tag(_ text: String) -> some View {
        Text(text)
            .font(.system(size: 10, weight: .semibold))
            .foregroundStyle(C.t2)
            .padding(.horizontal, 7)
            .padding(.vertical, 3)
            .background(C.soft, in: Capsule())
    }

    // MARK: - 脑图

    private var mindmapTab: some View {
        return VStack(alignment: .leading, spacing: 12) {
            if note.mindmap.isEmpty {
                GlassCard(padding: 18) {
                    VStack(spacing: 10) {
                        Text("笔记生成时未产出脑图")
                            .font(.system(size: 14, weight: .semibold))
                            .foregroundStyle(C.t1)
                        BrandButton(title: busy ? "生成中…" : "生成脑图", icon: "point.3.connected.arrowpath") {
                            run("生成脑图…") {
                                note.mindmap = try await generator.mindmap(note: note)
                                persist()
                            }
                        }
                    }
                }
            } else {
                Text("点击时间点 → 跳转视频对应进度")
                    .font(.system(size: 12))
                    .foregroundStyle(C.t2)
                let nodes = mindmapNodes(note.mindmap)
                if !nodes.isEmpty {
                    ScrollView(.horizontal, showsIndicators: false) {
                        HStack(spacing: 8) {
                            ForEach(nodes) { n in
                                Button { seek(n.ts) } label: {
                                    Text("\(n.label) · \(n.ts)")
                                        .font(.system(size: 11, weight: .medium))
                                        .foregroundStyle(C.t1)
                                        .padding(.horizontal, 10)
                                        .padding(.vertical, 6)
                                        .background(C.soft, in: Capsule())
                                }
                                .buttonStyle(.plain)
                            }
                        }
                    }
                }
                MarkdownBlock(
                    markdown: "```mermaid\n" + note.mindmap.joined(separator: "\n") + "\n```",
                    dark: scheme == .dark
                )
            }
        }
    }

    private func mindmapNodes(_ lines: [String]) -> [MindNode] {
        var out: [MindNode] = []
        let pattern = "t_([0-9]{6})\\[\\\"?([^\\]\\\"]+)\\\"?\\]"
        guard let regex = try? NSRegularExpression(pattern: pattern) else { return [] }
        for line in lines {
            let ns = line as NSString
            for m in regex.matches(in: line, range: NSRange(location: 0, length: ns.length)) {
                let raw = ns.substring(with: m.range(at: 1))
                let label = ns.substring(with: m.range(at: 2))
                let h = String(raw.prefix(2))
                let mm = String(raw.dropFirst(2).prefix(2))
                let ss = String(raw.suffix(2))
                let ts = "\(h):\(mm):\(ss)"
                out.append(MindNode(id: ts + label, ts: ts, label: label))
            }
        }
        return out
    }

    // MARK: - 复习

    private var reviewTab: some View {
        let answered = note.quizzes.filter { $0.correct != nil }
        let correct = answered.filter { $0.correct == true }.count
        return VStack(alignment: .leading, spacing: 12) {
            GlassCard(padding: 14) {
                VStack(alignment: .leading, spacing: 6) {
                    Text("掌握情况")
                        .font(.system(size: 13, weight: .semibold))
                        .foregroundStyle(C.brand)
                    Text(answered.isEmpty
                         ? "还没有作答记录，先去「自测」做几道题。"
                         : "已作答 \(answered.count) 题 · 正确 \(correct) 题 · 正确率 \(Int(Double(correct) / Double(answered.count) * 100))%")
                        .font(.system(size: 13))
                        .foregroundStyle(C.t1)
                }
            }

            GlassCard(padding: 14) {
                VStack(alignment: .leading, spacing: 8) {
                    HStack {
                        Text("错题本 · \(wrong.count) 题")
                            .font(.system(size: 13, weight: .semibold))
                            .foregroundStyle(C.t2)
                        Spacer()
                        if !wrong.isEmpty {
                            Button {
                                WrongBookStore.save(WrongBookStore.load().filter { $0.bvid != note.bvid })
                                wrong = []
                            } label: {
                                Text("清空").font(.system(size: 12)).foregroundStyle(C.t3)
                            }
                            .buttonStyle(.plain)
                        }
                    }
                    if wrong.isEmpty {
                        Text("还没有错题。答错的题会自动进这里。")
                            .font(.system(size: 12))
                            .foregroundStyle(C.t3)
                    }
                    ForEach(wrong) { rec in
                        VStack(alignment: .leading, spacing: 3) {
                            Text(rec.quiz.stem)
                                .font(.system(size: 13))
                                .foregroundStyle(C.t1)
                                .lineLimit(2)
                            Text("我的答案：\(rec.quiz.userAnswer.isEmpty ? "—" : rec.quiz.userAnswer) · 正确：\(rec.quiz.answer)")
                                .font(.system(size: 11))
                                .foregroundStyle(C.t2)
                            if !rec.quiz.timeStamp.isEmpty {
                                Button { seek(rec.quiz.timeStamp) } label: {
                                    Text("回看 \(rec.quiz.timeStamp)")
                                        .font(.system(size: 11, weight: .medium))
                                        .foregroundStyle(C.brand)
                                }
                                .buttonStyle(.plain)
                            }
                        }
                        .padding(.vertical, 2)
                    }
                }
            }

            GlassCard(padding: 14) {
                VStack(alignment: .leading, spacing: 8) {
                    Text("学习复盘")
                        .font(.system(size: 13, weight: .semibold))
                        .foregroundStyle(C.brand)
                    if let rv = note.review {
                        if !rv.summary.isEmpty {
                            Text(rv.summary).font(.system(size: 13)).foregroundStyle(C.t1)
                        }
                        ForEach(rv.weakPoints) { w in
                            VStack(alignment: .leading, spacing: 3) {
                                Text("\(w.point)（\(w.priority)）")
                                    .font(.system(size: 13, weight: .semibold))
                                    .foregroundStyle(C.t1)
                                if !w.reason.isEmpty {
                                    Text(w.reason).font(.system(size: 12)).foregroundStyle(C.t2)
                                }
                                if !w.suggestion.isEmpty {
                                    Text("建议：\(w.suggestion)").font(.system(size: 12)).foregroundStyle(C.t2)
                                }
                                HStack(spacing: 8) {
                                    ForEach(w.replayTimestamps, id: \.self) { ts in
                                        Button { seek(ts) } label: {
                                            Text("回看 \(ts)")
                                                .font(.system(size: 11, weight: .medium))
                                                .foregroundStyle(C.brand)
                                        }
                                        .buttonStyle(.plain)
                                    }
                                }
                            }
                        }
                    }
                    Button {
                        run("生成学习复盘…") {
                            note.review = try await generator.review(note: note, wrong: wrong)
                            persist()
                        }
                    } label: {
                        Text(busy ? "生成中…" : (note.review == nil ? "生成学习复盘" : "重新生成复盘"))
                            .font(.system(size: 13, weight: .semibold))
                            .foregroundStyle(C.brand)
                    }
                    .buttonStyle(.plain)
                }
            }

            GlassCard(padding: 14) {
                VStack(alignment: .leading, spacing: 6) {
                    Text("艾宾浩斯复习计划")
                        .font(.system(size: 13, weight: .semibold))
                        .foregroundStyle(C.brand)
                    Text(LearnPromptsV2.ebbinghausPlan(WrongBookStore.load()))
                        .font(.system(size: 12))
                        .foregroundStyle(C.t1)
                }
            }
        }
    }

    // MARK: - 答疑

    private var chatTab: some View {
        VStack(alignment: .leading, spacing: 12) {
            Text("基于整份笔记答疑。可直接问「这一章的推导没看懂」「考点 xx 怎么理解」。")
                .font(.system(size: 12))
                .foregroundStyle(C.t2)

            ForEach(chatLog) { m in
                GlassCard(padding: 12) {
                    VStack(alignment: .leading, spacing: 6) {
                        Text(m.role == "me" ? "我" : "助教")
                            .font(.system(size: 11, weight: .semibold))
                            .foregroundStyle(m.role == "me" ? C.t3 : C.brand)
                        if m.role == "me" {
                            Text(m.text).font(.system(size: 13)).foregroundStyle(C.t1)
                        } else {
                            MarkdownBlock(markdown: m.text, dark: scheme == .dark)
                        }
                    }
                }
            }

            HStack(spacing: 8) {
                TextField("问点什么…", text: $chatInput)
                    .font(.system(size: 14))
                    .foregroundStyle(C.t1)
                    .padding(.horizontal, 12)
                    .padding(.vertical, 10)
                    .background(C.soft, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
                Button {
                    let q = chatInput.trimmingCharacters(in: .whitespacesAndNewlines)
                    guard !q.isEmpty else { return }
                    chatInput = ""
                    chatLog.append(ChatLine(id: chatLog.count, role: "me", text: q))
                    let history = chatLog.suffix(6).map { "\($0.role == "me" ? "学生" : "助教")：\($0.text)" }
                        .joined(separator: "\n")
                    run("助教思考中…") {
                        let reply = try await generator.chat(note: note, question: q, history: history)
                        chatLog.append(ChatLine(id: chatLog.count, role: "ai", text: reply))
                    }
                } label: {
                    Image(systemName: "paperplane.fill")
                        .font(.system(size: 16))
                        .foregroundStyle(C.onBrand)
                        .frame(width: 40, height: 40)
                        .background(C.brand, in: Circle())
                }
                .buttonStyle(.plain)
                .disabled(busy)
            }
        }
    }

    // MARK: - 英语专项

    private var englishTab: some View {
        VStack(alignment: .leading, spacing: 12) {
            if note.words.isEmpty && note.dictation.isEmpty {
                GlassCard(padding: 18) {
                    VStack(spacing: 10) {
                        Text("英语专项还没有生成")
                            .font(.system(size: 14, weight: .semibold))
                            .foregroundStyle(C.t1)
                        Text("提取核心词汇、语音现象与精听听写（cloze）")
                            .font(.system(size: 12))
                            .foregroundStyle(C.t2)
                        BrandButton(title: busy ? "生成中…" : "生成英语专项", icon: "text.book.closed") {
                            run("生成英语专项…") {
                                let transcript = await app.bili.transcript(bvid: note.bvid, cid: note.cid)
                                let extras = try await generator.englishExtras(note: note, transcript: transcript)
                                note.words = extras.words
                                note.pronunciations = extras.pronunciations
                                note.dictation = try await generator.dictation(transcript: transcript)
                                persist()
                            }
                        }
                    }
                }
            } else {
                if !note.words.isEmpty {
                    GlassCard(padding: 14) {
                        VStack(alignment: .leading, spacing: 8) {
                            Text("核心词汇 · \(note.words.count)")
                                .font(.system(size: 13, weight: .semibold))
                                .foregroundStyle(C.brand)
                            ForEach(note.words) { w in
                                VStack(alignment: .leading, spacing: 2) {
                                    HStack(spacing: 6) {
                                        Text(w.word)
                                            .font(.system(size: 14, weight: .semibold))
                                            .foregroundStyle(C.t1)
                                        if !w.phonetic.isEmpty {
                                            Text("/\(w.phonetic)/")
                                                .font(.system(size: 12))
                                                .foregroundStyle(C.t2)
                                        }
                                        Spacer()
                                        if !w.timeStamp.isEmpty {
                                            Button { seek(w.timeStamp) } label: {
                                                Text(w.timeStamp)
                                                    .font(.system(size: 11))
                                                    .foregroundStyle(C.brand)
                                            }
                                            .buttonStyle(.plain)
                                        }
                                    }
                                    Text(w.meaning).font(.system(size: 12)).foregroundStyle(C.t2)
                                    if !w.sentence.isEmpty {
                                        Text(w.sentence)
                                            .font(.system(size: 12))
                                            .foregroundStyle(C.t3)
                                    }
                                }
                            }
                        }
                    }
                }
                if !note.pronunciations.isEmpty {
                    GlassCard(padding: 14) {
                        VStack(alignment: .leading, spacing: 6) {
                            Text("语音现象")
                                .font(.system(size: 13, weight: .semibold))
                                .foregroundStyle(C.brand)
                            ForEach(note.pronunciations) { p in
                                VStack(alignment: .leading, spacing: 2) {
                                    Text(p.phenomenon)
                                        .font(.system(size: 13, weight: .medium))
                                        .foregroundStyle(C.t1)
                                    Text(p.sentence).font(.system(size: 12)).foregroundStyle(C.t2)
                                }
                            }
                        }
                    }
                }
                if !note.dictation.isEmpty {
                    GlassCard(padding: 14) {
                        VStack(alignment: .leading, spacing: 10) {
                            Text("精听听写 · \(note.dictation.count) 句")
                                .font(.system(size: 13, weight: .semibold))
                                .foregroundStyle(C.brand)
                            ForEach(note.dictation) { d in
                                VStack(alignment: .leading, spacing: 6) {
                                    Text(d.sentence)
                                        .font(.system(size: 13))
                                        .foregroundStyle(C.t1)
                                    TextField("按空顺序填，多空用 | 分隔", text: Binding(
                                        get: { dictInputs[d.id] ?? "" },
                                        set: { dictInputs[d.id] = $0 }
                                    ))
                                    .font(.system(size: 12))
                                    .padding(.horizontal, 10)
                                    .padding(.vertical, 8)
                                    .background(C.soft, in: RoundedRectangle(cornerRadius: 10, style: .continuous))
                                    HStack(spacing: 10) {
                                        Button {
                                            let input = (dictInputs[d.id] ?? "")
                                                .split(separator: "|").map { $0.trimmingCharacters(in: .whitespaces) }
                                            var ok = !d.answers.isEmpty
                                            for (i, ans) in d.answers.enumerated() {
                                                let allowed = ans.split(separator: "/").map {
                                                    $0.trimmingCharacters(in: .whitespaces).lowercased()
                                                }
                                                let mine = i < input.count ? input[i].lowercased() : ""
                                                if !allowed.contains(mine) { ok = false }
                                            }
                                            dictChecked[d.id] = ok
                                        } label: {
                                            Text("检查")
                                                .font(.system(size: 12, weight: .semibold))
                                                .foregroundStyle(C.brand)
                                        }
                                        .buttonStyle(.plain)
                                        if let ok = dictChecked[d.id] {
                                            Text(ok ? "正确" : "有误")
                                                .font(.system(size: 12, weight: .semibold))
                                                .foregroundStyle(ok ? Color.green : Color.red)
                                            Text("答案：\(d.answers.joined(separator: " | "))")
                                                .font(.system(size: 12))
                                                .foregroundStyle(C.t2)
                                        }
                                        Spacer()
                                        if !d.timeStamp.isEmpty {
                                            Button { seek(d.timeStamp) } label: {
                                                Text("原句 \(d.timeStamp)")
                                                    .font(.system(size: 11))
                                                    .foregroundStyle(C.brand)
                                            }
                                            .buttonStyle(.plain)
                                        }
                                    }
                                    if !d.translation.isEmpty {
                                        Text("译：\(d.translation)").font(.system(size: 12)).foregroundStyle(C.t2)
                                    }
                                    if !d.hint.isEmpty {
                                        Text("提示：\(d.hint)").font(.system(size: 12)).foregroundStyle(C.t3)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

// MARK: - 章节卡片（Markdown 渲染 + 时间戳跳转 + 换一种讲法）

private struct ChapterCard: View {
    let chapter: LearnChapter
    let dark: Bool
    @Binding var reExplains: [String: String]
    let onSeek: (String) -> Void
    let onReExplain: (LearnSection) -> Void
    @Environment(\.palette) private var C

    var body: some View {
        GlassCard(padding: 14) {
            VStack(alignment: .leading, spacing: 10) {
                HStack(spacing: 8) {
                    Text(chapter.title)
                        .font(.system(size: 15, weight: .bold))
                        .foregroundStyle(C.t1)
                    Spacer()
                    if !chapter.timeStamp.isEmpty {
                        Button { onSeek(chapter.timeStamp) } label: {
                            Text("▶ \(chapter.timeStamp)")
                                .font(.system(size: 11, weight: .semibold))
                                .foregroundStyle(C.brand)
                        }
                        .buttonStyle(.plain)
                    }
                }
                if !chapter.intro.isEmpty {
                    Text(chapter.intro)
                        .font(.system(size: 12))
                        .foregroundStyle(C.t2)
                }
                MarkdownBlock(markdown: chapterMarkdown, dark: dark)
                ForEach(chapter.sections) { sec in
                    VStack(alignment: .leading, spacing: 6) {
                        HStack(spacing: 8) {
                            if !sec.timeStamp.isEmpty {
                                Button { onSeek(sec.timeStamp) } label: {
                                    Text("▶ \(sec.timeStamp)")
                                        .font(.system(size: 11, weight: .medium))
                                        .foregroundStyle(C.brand)
                                }
                                .buttonStyle(.plain)
                            }
                            Button { onReExplain(sec) } label: {
                                Text("没看懂？换一种讲法")
                                    .font(.system(size: 11, weight: .medium))
                                    .foregroundStyle(C.t2)
                            }
                            .buttonStyle(.plain)
                        }
                        if let text = reExplains[sec.id], !text.isEmpty {
                            MarkdownBlock(markdown: text, dark: dark)
                        }
                    }
                }
                if !chapter.summary.isEmpty {
                    Text("本章小结：\(chapter.summary)")
                        .font(.system(size: 12))
                        .foregroundStyle(C.t2)
                }
                if !chapter.keyPoints.isEmpty {
                    VStack(alignment: .leading, spacing: 3) {
                        Text("要点")
                            .font(.system(size: 12, weight: .semibold))
                            .foregroundStyle(C.brand)
                        ForEach(chapter.keyPoints, id: \.self) { p in
                            Text("· \(p)").font(.system(size: 12)).foregroundStyle(C.t1)
                        }
                    }
                }
            }
        }
    }

    private var chapterMarkdown: String {
        var md = ""
        for sec in chapter.sections {
            md += "### \(sec.heading)\(sec.important ? " ⭐️" : "")\n\n"
            for b in sec.blocks {
                switch b.type {
                case "formula":
                    md += "$$\n\(b.content)\n$$\n\n"
                case "steps":
                    md += b.items.enumerated().map { "\($0.offset + 1). \($0.element)" }.joined(separator: "\n") + "\n\n"
                case "list":
                    md += b.items.map { "- \($0)" }.joined(separator: "\n") + "\n\n"
                case "code":
                    md += "```\(b.language)\n\(b.content)\n```\n\n"
                case "table":
                    if !b.headers.isEmpty {
                        md += "| " + b.headers.joined(separator: " | ") + " |\n"
                        md += "|" + b.headers.map { _ in " --- " }.joined(separator: "|") + "|\n"
                    }
                    for r in b.rows { md += "| " + r.joined(separator: " | ") + " |\n" }
                    md += "\n"
                case "quote":
                    md += "> \(b.content)\n\n"
                case "heading":
                    md += "#### \(b.content)\n\n"
                default:
                    if !b.content.isEmpty { md += "\(b.content)\n\n" }
                }
            }
        }
        return md
    }
}

// MARK: - Markdown 渲染块（自适应高度）

struct MarkdownBlock: View {
    let markdown: String
    let dark: Bool
    @State private var height: CGFloat = 0
    @Environment(\.palette) private var C

    var body: some View {
        MarkdownWebView(markdown: markdown, dark: dark) { h in
            if abs(h - height) > 1 { height = h }
        }
        .frame(height: max(height, 1))
        .frame(maxWidth: .infinity, alignment: .leading)
    }
}
