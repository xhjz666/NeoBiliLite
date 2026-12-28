import SwiftUI

enum LearnPrompts {
    static let system = "你是「BiliLearn-AI」的资深学习助教，擅长把视频课程内容整理成结构化学习笔记。所有时间戳必须使用 HH:MM:SS 格式，且必须来自提供的字幕时间戳，禁止编造。数学公式用 LaTeX 表示：行内 $...$，独立公式 $$...$$。中文输出。"

    static func notePrompt(title: String, transcript: String, subject: String = "general") -> String {
        var p = "请根据下面的课程讲稿（学科：\(LearnSubjects.label(subject))），整理一份可以直接复习的「教材精编」学习笔记，只输出 Markdown 正文（不要代码块包裹）。\n"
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

// MARK: - BiliLearn 主页面（对齐 Android 版：搜索 / 继续学习 / 我的笔记 / 全部笔记）

struct LearnView: View {
    let onPlayAt: (Video, Double) -> Void

    @EnvironmentObject private var app: AppModel
    @Environment(\.palette) private var C

    @State private var query = ""
    @State private var stageIndex = 0
    @State private var pickedSubject = "general"
    @State private var searching = false
    @State private var hits: [Video] = []
    @State private var notes: [LearnNote] = []
    @State private var history: [(bvid: String, record: WatchRecord)] = []
    @State private var generating = false
    @State private var stage = ""
    @State private var progress: Double = 0
    @State private var genTitle = ""
    @State private var errorText = ""
    @State private var openedNote: LearnNote?
    @State private var showLibrary = false
    // v3.6.3: BiliLearn 笔记生成可自选模型（场景 learn），不选=跟随后端默认
    @State private var models: [ModelInfo] = []
    @State private var learnModel: String?
    @FocusState private var searchFocused: Bool

    var body: some View {
        ScrollView {
            LazyVStack(alignment: .leading, spacing: 12) {
                header
                subjectCard
                pickerCard
                if generating { generatingCard }
                if !errorText.isEmpty {
                    Text(errorText)
                        .font(.system(size: 12))
                        .foregroundStyle(C.brand)
                        .padding(.horizontal, 2)
                }
                if !hits.isEmpty {
                    sectionTitle("搜索结果", trailing: "\(hits.count) 门")
                    ForEach(hits) { hit in
                        rowCard(title: hit.title, meta: hitMeta(hit)) {
                            searchFocused = false
                            Task { await startGenerate(bvid: hit.bvid, title: hit.title, cid: hit.cid) }
                        }
                    }
                }
                if !history.isEmpty {
                    sectionTitle("继续学习", trailing: "最近 \(history.count) 条 · 左右滑动")
                    // v3.6.3: 历史记录改成横向滑动的单条封面/标题卡片（与 Android 对齐）
                    ScrollView(.horizontal, showsIndicators: false) {
                        HStack(alignment: .top, spacing: 12) {
                            ForEach(Array(history.enumerated()), id: \.element.bvid) { _, item in
                                let rec = item.record
                                let pct = rec.duration > 0 ? Int(min(100, max(0, rec.secs / rec.duration * 100))) : 0
                                historyCard(
                                    title: rec.title.isEmpty ? item.bvid : rec.title,
                                    pic: rec.pic,
                                    progress: pct
                                ) {
                                    searchFocused = false
                                    Task { await startGenerate(bvid: item.bvid, title: rec.title, cid: rec.cid) }
                                }
                            }
                        }
                        .padding(.trailing, 6)
                    }
                }
                HStack(alignment: .center, spacing: 8) {
                    Text("我的学习笔记")
                        .font(.system(size: 14, weight: .semibold))
                        .foregroundStyle(C.t1)
                    Text("\(notes.count) 份")
                        .font(.system(size: 11))
                        .foregroundStyle(C.t3)
                    Spacer()
                    Button {
                        showLibrary = true
                    } label: {
                        Text("全部")
                            .font(.system(size: 12, weight: .medium))
                            .foregroundStyle(C.brand)
                            .padding(.horizontal, 10)
                            .padding(.vertical, 4)
                            .background(C.brandSoft, in: Capsule())
                    }
                    .buttonStyle(.plain)
                }
                .padding(.top, 6)

                if notes.isEmpty {
                    Text("还没有笔记。选一门课，生成后章节、自测都会出现在这里。")
                        .font(.system(size: 12))
                        .foregroundStyle(C.t2)
                        .padding(.vertical, 6)
                } else {
                    ForEach(notes) { n in
                        rowCard(title: n.title, meta: noteMeta(n)) {
                            openedNote = n
                        }
                    }
                }
                howToCard
                Color.clear.frame(height: 104)
            }
            .padding(.horizontal, 14)
            .padding(.top, 6)
        }
        .background(C.bg.ignoresSafeArea())
        .task {
            reload()
            if SessionStore.shared.isLoggedIn { await app.bili.ensureBuvid() }
            await loadModels()
        }
        .fullScreenCover(item: $openedNote, onDismiss: { reload() }) { note in
            // v3.6.2：结构化笔记走六大分区详情；旧版 markdown 笔记走兼容详情。
            if note.isStructured {
                LearnStructuredDetailView(
                    note: note,
                    onPlayAt: onPlayAt,
                    onClose: { openedNote = nil }
                )
                .environmentObject(app)
            } else {
                LearnNoteDetailView(note: note, onPlayAt: onPlayAt)
                    .environmentObject(app)
            }
        }
        .fullScreenCover(isPresented: $showLibrary) {
            LearnLibraryView(
                onClose: { showLibrary = false },
                onOpen: { n in
                    showLibrary = false
                    DispatchQueue.main.asyncAfter(deadline: .now() + 0.35) {
                        openedNote = n
                    }
                }
            )
            .environmentObject(app)
        }
    }

    private var header: some View {
        VStack(alignment: .leading, spacing: 4) {
            Text("BiliLearn")
                .font(.system(size: 26, weight: .bold))
                .foregroundStyle(C.t1)
            Text("把 B 站学习视频转成结构化笔记、自测题与复习资料")
                .font(.system(size: 12))
                .foregroundStyle(C.t2)
        }
        .padding(.top, 4)
    }

    private var subjectCard: some View {
        let stage = LearnSubjects.stages[min(stageIndex, LearnSubjects.stages.count - 1)]
        let cols = Array(repeating: GridItem(.flexible(), spacing: 8), count: 3)
        return GlassCard(padding: 14) {
            VStack(alignment: .leading, spacing: 10) {
                Text("按学段选科目")
                    .font(.system(size: 15, weight: .semibold))
                    .foregroundStyle(C.t1)
                Text("先选高中生或大学生，再点科目，直接搜对应网课。")
                    .font(.system(size: 12))
                    .foregroundStyle(C.t2)
                HStack(spacing: 10) {
                    ForEach(LearnSubjects.stages.indices, id: \.self) { idx in
                        let st = LearnSubjects.stages[idx]
                        let on = idx == stageIndex
                        Button {
                            stageIndex = idx
                        } label: {
                            VStack(alignment: .leading, spacing: 3) {
                                Text(st.title)
                                    .font(.system(size: 14, weight: .semibold))
                                    .foregroundStyle(on ? C.brand : C.t1)
                                Text(st.subtitle)
                                    .font(.system(size: 10))
                                    .foregroundStyle(C.t2)
                                    .lineLimit(1)
                            }
                            .frame(maxWidth: .infinity, alignment: .leading)
                            .padding(.horizontal, 12)
                            .padding(.vertical, 10)
                            .background(
                                RoundedRectangle(cornerRadius: 14, style: .continuous)
                                    .fill(on ? C.brand.opacity(0.14) : C.card)
                            )
                            .overlay(
                                RoundedRectangle(cornerRadius: 14, style: .continuous)
                                    .strokeBorder(on ? C.brand.opacity(0.6) : C.line, lineWidth: on ? 1.2 : 1)
                            )
                        }
                        .buttonStyle(.plain)
                    }
                }
                LazyVGrid(columns: cols, spacing: 8) {
                    ForEach(stage.subjects) { opt in
                        let on = pickedSubject == opt.id
                        Button {
                            pickedSubject = opt.id
                            query = opt.searchHint
                            submit()
                        } label: {
                            Text(opt.label)
                                .font(.system(size: 13, weight: on ? .semibold : .regular))
                                .foregroundStyle(on ? C.onBrand : C.t1)
                                .frame(maxWidth: .infinity)
                                .padding(.vertical, 8)
                                .background(on ? C.brand : C.card, in: Capsule(style: .continuous))
                                .overlay(Capsule(style: .continuous).strokeBorder(on ? C.brand : C.line, lineWidth: 1))
                        }
                        .buttonStyle(.plain)
                    }
                }
            }
        }
    }

    private var pickerCard: some View {
        GlassCard(padding: 14) {
            VStack(alignment: .leading, spacing: 8) {
                Text("选择要学的网课")
                    .font(.system(size: 15, weight: .semibold))
                    .foregroundStyle(C.t1)
                Text("粘贴 B 站链接 / BV 号，或输入课程名搜索；也可以用下面的历史记录。")
                    .font(.system(size: 12))
                    .foregroundStyle(C.t2)
                HStack(spacing: 8) {
                    TextField("BV1xx411c7mD / 课程名 / 链接", text: $query)
                        .font(.system(size: 13))
                        .foregroundStyle(C.t1)
                        .autocapitalization(.none)
                        .disableAutocorrection(true)
                        .submitLabel(.search)
                        .focused($searchFocused)
                        .onSubmit { submit() }
                    Button {
                        submit()
                    } label: {
                        if searching {
                            ProgressView().controlSize(.small)
                        } else {
                            Image(systemName: "magnifyingglass")
                                .font(.system(size: 14, weight: .semibold))
                                .foregroundStyle(C.brand)
                        }
                    }
                    .buttonStyle(.plain)
                    .disabled(searching || query.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
                }
                .padding(.horizontal, 12)
                .padding(.vertical, 10)
                .background(C.soft, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
                // v3.6.3: 生成模型自选（场景 learn），与 Android 学习页一致
                if !models.isEmpty {
                    HStack(spacing: 8) {
                        Text("生成模型")
                            .font(.system(size: 12))
                            .foregroundStyle(C.t2)
                        Spacer()
                        Menu {
                            Button("跟随默认") { pickModel(nil) }
                            ForEach(models) { m in
                                Button(m.name) { pickModel(m.id) }
                            }
                        } label: {
                            HStack(spacing: 4) {
                                Image(systemName: "cpu")
                                    .font(.system(size: 11))
                                Text(learnModelName)
                                    .font(.system(size: 12, weight: .medium))
                                    .lineLimit(1)
                                Image(systemName: "chevron.down")
                                    .font(.system(size: 9))
                            }
                            .foregroundStyle(C.brand)
                        }
                    }
                    .padding(.top, 2)
                }
                if SessionStore.shared.guest && !SessionStore.shared.isLoggedIn {
                    Text("游客模式不能调用 AI，选课与笔记仍可查看")
                        .font(.system(size: 11))
                        .foregroundStyle(C.t3)
                }
            }
        }
    }

    private var generatingCard: some View {
        GlassCard(padding: 14) {
            VStack(alignment: .leading, spacing: 8) {
                HStack(spacing: 8) {
                    ProgressView().controlSize(.small)
                    VStack(alignment: .leading, spacing: 2) {
                        Text(genTitle.isEmpty ? "正在生成学习笔记…" : genTitle)
                            .font(.system(size: 13, weight: .semibold))
                            .foregroundStyle(C.t1)
                            .lineLimit(1)
                        Text("\(stage.isEmpty ? "正在生成学习笔记…" : stage) · \(Int(progress * 100))%")
                            .font(.system(size: 11))
                            .foregroundStyle(C.t2)
                            .lineLimit(1)
                    }
                }
                ProgressView(value: min(max(progress, 0), 1))
                    .tint(C.brand)
            }
        }
    }

    private var howToCard: some View {
        GlassCard(padding: 14) {
            VStack(alignment: .leading, spacing: 6) {
                HStack(spacing: 8) {
                    Image(systemName: "book.closed.fill")
                        .font(.system(size: 14))
                        .foregroundStyle(C.brand)
                    Text("BiliLearn 怎么用")
                        .font(.system(size: 14, weight: .semibold))
                        .foregroundStyle(C.t1)
                }
                Text("输入一门课（历史记录 / 搜索 / BV 号或链接都行），程序自动提取字幕、调用模型生成教材精编笔记。知识点配合时间戳，点击可跳到视频对应片段；配套阶梯自测与学习状态。所有数据只保存在本机，API Key 不上传。")
                    .font(.system(size: 12))
                    .foregroundStyle(C.t2)
                    .lineSpacing(4)
            }
        }
    }

    private func sectionTitle(_ title: String, trailing: String) -> some View {
        HStack(spacing: 8) {
            Text(title)
                .font(.system(size: 14, weight: .semibold))
                .foregroundStyle(C.t1)
            if !trailing.isEmpty {
                Text(trailing)
                    .font(.system(size: 11))
                    .foregroundStyle(C.t3)
            }
        }
        .padding(.top, 4)
    }

    private func rowCard(title: String, meta: String, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            VStack(alignment: .leading, spacing: 3) {
                Text(title)
                    .font(.system(size: 14, weight: .medium))
                    .foregroundStyle(C.t1)
                    .lineLimit(2)
                    .multilineTextAlignment(.leading)
                if !meta.isEmpty {
                    Text(meta)
                        .font(.system(size: 11))
                        .foregroundStyle(C.t2)
                        .lineLimit(1)
                }
            }
            .padding(14)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(C.card, in: RoundedRectangle(cornerRadius: 18, style: .continuous))
            .overlay(RoundedRectangle(cornerRadius: 18, style: .continuous).strokeBorder(C.line.opacity(0.6), lineWidth: 0.8))
        }
        .buttonStyle(.plain)
    }

    /// v3.6.3: 「继续学习」单条卡片——封面在上、标题在下，横向排布可左右滑动。
    private func historyCard(title: String, pic: String, progress: Int, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            VStack(alignment: .leading, spacing: 0) {
                ZStack(alignment: .bottomLeading) {
                    CoverImage(url: URL(string: fixURL(pic)))
                        .frame(width: 188, height: 106)
                        .clipShape(RoundedRectangle(cornerRadius: 0, style: .continuous))
                    if progress > 0 {
                        GeometryReader { geo in
                            ZStack(alignment: .leading) {
                                Rectangle()
                                    .fill(C.line.opacity(0.55))
                                Rectangle()
                                    .fill(C.brand)
                                    .frame(width: geo.size.width * CGFloat(min(max(progress, 1), 100)) / 100)
                            }
                        }
                        .frame(height: 3)
                    }
                }
                .frame(width: 188, height: 106)
                .background(C.soft)

                VStack(alignment: .leading, spacing: 3) {
                    Text(title)
                        .font(.system(size: 13, weight: .medium))
                        .foregroundStyle(C.t1)
                        .lineLimit(2)
                        .multilineTextAlignment(.leading)
                    Text(progress > 0 ? "看到 \(progress)%" : "继续学习")
                        .font(.system(size: 11))
                        .foregroundStyle(progress > 0 ? C.brand : C.t3)
                        .lineLimit(1)
                }
                .padding(.horizontal, 12)
                .padding(.vertical, 10)
            }
            .frame(width: 188, alignment: .leading)
            .background(C.card, in: RoundedRectangle(cornerRadius: 18, style: .continuous))
            .overlay(
                RoundedRectangle(cornerRadius: 18, style: .continuous)
                    .strokeBorder(C.line.opacity(0.6), lineWidth: 0.8)
            )
            .clipShape(RoundedRectangle(cornerRadius: 18, style: .continuous))
        }
        .buttonStyle(.plain)
    }

    private func hitMeta(_ v: Video) -> String {
        var parts: [String] = []
        if !v.upName.isEmpty { parts.append(v.upName) }
        if v.durationSec > 0 { parts.append(formatDuration(v.durationSec)) }
        return parts.joined(separator: " · ")
    }

    private func noteMeta(_ n: LearnNote) -> String {
        var parts: [String] = [LearnSubjects.label(n.subject)]
        let chapters = n.isStructured
            ? n.chapters.count
            : n.markdown.components(separatedBy: "\n").filter { $0.hasPrefix("## ") }.count
        if chapters > 0 { parts.append("\(chapters) 章") }
        let quizCount = n.isStructured ? n.quizzes.count : n.quiz.count
        if quizCount > 0 { parts.append("\(quizCount) 题") }
        parts.append(LearnSubjects.statusLabel(n.status))
        return parts.joined(separator: " · ")
    }

    private func reload() {
        notes = NoteStore.load().sorted { $0.updatedAt > $1.updatedAt }
        history = WatchStore.recent(limit: 12)
    }

    // MARK: - v3.6.3 模型选择（场景 learn）

    private var learnModelName: String {
        if let id = learnModel, let m = models.first(where: { $0.id == id }) { return m.name }
        return "默认模型"
    }

    private func pickModel(_ id: String?) {
        learnModel = id
        SessionStore.shared.setModelChoice("learn", id)
    }

    /// 拉后端模型列表；本地存的选择若已下架则自动回落默认（与 Android reconcile 一致）。
    private func loadModels() async {
        guard let sc = try? await app.backend.scenes() else { return }
        models = sc.models
        let saved = SessionStore.shared.modelChoice("learn")
        if let saved, !sc.models.contains(where: { $0.id == saved }) {
            SessionStore.shared.setModelChoice("learn", nil)
            learnModel = nil
        } else {
            learnModel = saved
        }
    }

    private func submit() {
        let raw = query.trimmingCharacters(in: .whitespacesAndNewlines)
        if raw.isEmpty { return }
        searchFocused = false
        let bv = extractBvid(raw)
        if !bv.isEmpty {
            Task { await startGenerate(bvid: bv, title: "", cid: 0) }
            return
        }
        searching = true
        errorText = ""
        hits = []
        Task {
            do {
                let res = try await app.bili.searchVideo(keyword: raw)
                hits = Array(res.prefix(20))
                if hits.isEmpty { errorText = "没有搜到课程，换个关键词或直接粘贴 BV 号" }
            } catch {
                errorText = error.localizedDescription
            }
            searching = false
        }
    }

    private func startGenerate(bvid: String, title: String, cid: Int64) async {
        if generating { return }
        errorText = ""
        generating = true
        genTitle = title.isEmpty ? bvid : title
        progress = 0.04
        stage = "正在读取视频信息…"
        do {
            if SessionStore.shared.guest && !SessionStore.shared.isLoggedIn {
                throw AppError("游客模式不能调用 AI，请先登录 B 站账号")
            }
            let res = try await app.bili.videoView(bvid: bvid)
            let video = res.video
            let pageCid = cid > 0 ? cid : (res.pages.first?.cid ?? video.cid)
            genTitle = video.title
            progress = 0.12
            stage = "正在获取视频讲稿…"
            let transcript = await app.bili.transcript(bvid: bvid, cid: pageCid)
            let material: String
            if transcript.isEmpty {
                material = "视频标题：\(video.title)\n视频简介：\(video.desc)\n（该视频没有字幕，请仅依据标题与简介整理要点，不要编造细节。）"
            } else {
                material = transcript
            }
            if SessionStore.shared.backendToken.isEmpty {
                _ = await app.backend.ensureRegistered()
            }
            progress = 0.2
            let subjectId = pickedSubject == "general"
                ? LearnSubjects.detect(video.title + " " + video.desc)
                : pickedSubject
            // v3.6.2：改用与 Android 一致的 map-reduce 结构化管线
            // （分段小节 → 汇总章节 + 考点 + 脑图 → 阶梯自测；英语课自动补词汇/听写）。
            let gen = LearnGenerator(backend: app.backend)
            var note = try await gen.generateNote(
                bvid: bvid,
                cid: pageCid,
                title: video.title,
                subject: subjectId,
                transcript: material,
                onStage: { s in stage = s },
                onProgress: { p in progress = p }
            )
            note.keyPoints = note.examPoints
            do {
                let list = try await gen.generateQuiz(note: note) { s in stage = s }
                note.quizzes = list
            } catch { }
            NoteStore.add(note)
            reload()
            query = ""
            hits = []
            generating = false
            stage = ""
            progress = 0
            openedNote = note
            await app.refreshCredits()
        } catch {
            errorText = error.localizedDescription
            generating = false
            stage = ""
            progress = 0
        }
    }
}

// MARK: - 笔记库（搜索 + 状态筛选）

struct LearnLibraryView: View {
    let onClose: () -> Void
    let onOpen: (LearnNote) -> Void

    @Environment(\.palette) private var C
    @State private var notes: [LearnNote] = []
    @State private var query = ""
    @State private var statusFilter = "all"

    private let filters: [(String, String)] = [
        ("all", "全部"), ("unread", "未学"), ("learning", "学习中"), ("done", "已学完")
    ]

    var body: some View {
        NavigationStack {
            ZStack {
                C.bg.ignoresSafeArea()
                VStack(spacing: 10) {
                    HStack(spacing: 8) {
                        Image(systemName: "magnifyingglass")
                            .font(.system(size: 13))
                            .foregroundStyle(C.t3)
                        TextField("搜索笔记标题 / BV 号", text: $query)
                            .font(.system(size: 13))
                            .foregroundStyle(C.t1)
                            .autocapitalization(.none)
                    }
                    .padding(.horizontal, 12)
                    .padding(.vertical, 10)
                    .background(C.soft, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
                    .padding(.horizontal, 14)

                    ScrollView(.horizontal, showsIndicators: false) {
                        HStack(spacing: 8) {
                            ForEach(filters, id: \.0) { key, label in
                                Button {
                                    statusFilter = key
                                } label: {
                                    Text(label)
                                        .font(.system(size: 12, weight: .medium))
                                        .foregroundStyle(statusFilter == key ? C.onBrand : C.t2)
                                        .padding(.horizontal, 12)
                                        .padding(.vertical, 6)
                                        .background(statusFilter == key ? C.brand : C.soft, in: Capsule())
                                }
                                .buttonStyle(.plain)
                            }
                            Spacer(minLength: 0)
                        }
                        .padding(.horizontal, 14)
                    }

                    ScrollView {
                        LazyVStack(spacing: 10) {
                            if filtered.isEmpty {
                                VStack(spacing: 8) {
                                    Image(systemName: "book.closed")
                                        .font(.system(size: 34))
                                        .foregroundStyle(C.t3.opacity(0.35))
                                    Text(query.isEmpty && statusFilter == "all" ? "还没有学习笔记" : "没有匹配的笔记")
                                        .font(.system(size: 13, weight: .medium))
                                        .foregroundStyle(C.t2)
                                }
                                .padding(.top, 60)
                            }
                            ForEach(filtered) { n in
                                Button {
                                    onOpen(n)
                                } label: {
                                    VStack(alignment: .leading, spacing: 6) {
                                        Text(n.title)
                                            .font(.system(size: 14, weight: .semibold))
                                            .foregroundStyle(C.t1)
                                            .lineLimit(2)
                                            .multilineTextAlignment(.leading)
                                        if !n.sourceTitle.isEmpty && n.sourceTitle != n.title {
                                            Text(n.sourceTitle)
                                                .font(.system(size: 11))
                                                .foregroundStyle(C.t2)
                                                .lineLimit(1)
                                        }
                                        HStack(spacing: 6) {
                                            Text(LearnSubjects.label(n.subject))
                                            if !n.quiz.isEmpty { Text("· \(n.quiz.count) 题") }
                                            Text("· \(LearnSubjects.statusLabel(n.status))")
                                            Spacer()
                                            Text(n.createdAt.formatted(date: .numeric, time: .omitted))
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
                        }
                        .padding(.horizontal, 14)
                        .padding(.bottom, 30)
                    }
                }
            }
            .navigationTitle("学习笔记库")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .navigationBarLeading) {
                    Button("关闭") { onClose() }
                        .foregroundStyle(C.brand)
                }
            }
        }
        .task { notes = NoteStore.load().sorted { $0.updatedAt > $1.updatedAt } }
    }

    private var filtered: [LearnNote] {
        let q = query.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        return notes.filter { n in
            if statusFilter != "all" && n.status != statusFilter { return false }
            if q.isEmpty { return true }
            return n.title.lowercased().contains(q) || n.bvid.lowercased().contains(q) || n.sourceTitle.lowercased().contains(q)
        }
    }
}

// MARK: - 笔记详情（笔记 / 自测 / 学习状态 / 回原视频）

struct LearnNoteDetailView: View {
    let onPlayAt: (Video, Double) -> Void

    @EnvironmentObject private var app: AppModel
    @Environment(\.palette) private var C
    @Environment(\.dismiss) private var dismiss

    @State private var note: LearnNote
    @State private var showQuiz = false
    @State private var answers: [String: String] = [:]
    @State private var results: [String: Bool] = [:]
    @State private var genQuiz = false
    @State private var quizError = ""

    init(note: LearnNote, onPlayAt: @escaping (Video, Double) -> Void) {
        self.onPlayAt = onPlayAt
        _note = State(initialValue: note)
    }

    var body: some View {
        NavigationStack {
            ZStack {
                C.bg.ignoresSafeArea()
                ScrollView {
                    VStack(alignment: .leading, spacing: 14) {
                        metaCard
                        HStack(spacing: 10) {
                            GhostButton(title: "播放原视频", icon: "play.fill") {
                                playOriginal(sec: 0)
                            }
                            GhostButton(title: showQuiz ? "查看笔记" : "开始自测", icon: showQuiz ? "doc.text" : "checkmark.circle") {
                                withAnimation(.easeInOut(duration: 0.2)) { showQuiz.toggle() }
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

    private var metaCard: some View {
        HStack(spacing: 10) {
            Button {
                note.status = LearnSubjects.nextStatus(note.status)
                note.updatedAt = Date()
                NoteStore.update(note)
            } label: {
                HStack(spacing: 5) {
                    Image(systemName: note.status == "done" ? "checkmark.seal.fill" : (note.status == "learning" ? "book.fill" : "circle"))
                        .font(.system(size: 12))
                    Text(LearnSubjects.statusLabel(note.status))
                        .font(.system(size: 12, weight: .semibold))
                }
                .foregroundStyle(note.status == "unread" ? C.t2 : C.onBrand)
                .padding(.horizontal, 12)
                .padding(.vertical, 7)
                .background(note.status == "unread" ? C.soft : C.brand, in: Capsule())
            }
            .buttonStyle(.plain)
            Text(LearnSubjects.label(note.subject))
                .font(.system(size: 11))
                .foregroundStyle(C.t2)
                .padding(.horizontal, 8)
                .padding(.vertical, 4)
                .background(C.soft, in: Capsule())
            Spacer()
            Text(note.bvid)
                .font(.system(size: 11))
                .foregroundStyle(C.t3)
        }
    }

    private func playOriginal(sec: Double) {
        let video = Video(
            id: 0, bvid: note.bvid, cid: note.cid,
            title: note.sourceTitle.isEmpty ? note.title : note.sourceTitle
        )
        dismiss()
        DispatchQueue.main.asyncAfter(deadline: .now() + 0.35) {
            onPlayAt(video, sec)
        }
    }

    private var quizSection: some View {
        VStack(alignment: .leading, spacing: 12) {
            if note.quiz.isEmpty {
                VStack(alignment: .leading, spacing: 10) {
                    Text("这份笔记还没有自测题。")
                        .font(.system(size: 13))
                        .foregroundStyle(C.t2)
                    BrandButton(title: genQuiz ? "正在出题…" : "生成自测题", icon: "sparkles") {
                        Task { await generateQuiz() }
                    }
                    .disabled(genQuiz)
                    .opacity(genQuiz ? 0.6 : 1)
                    if !quizError.isEmpty {
                        Text(quizError)
                            .font(.system(size: 12))
                            .foregroundStyle(C.brand)
                    }
                }
                .padding(.top, 10)
            }
            ForEach(Array(note.quiz.enumerated()), id: \.element.id) { index, q in
                quizCard(index: index, q: q)
            }
        }
    }

    private func generateQuiz() async {
        if genQuiz { return }
        genQuiz = true
        quizError = ""
        do {
            if SessionStore.shared.backendToken.isEmpty {
                _ = await app.backend.ensureRegistered()
            }
            let payload: [JSON] = [
                ["role": "system", "content": LearnPrompts.system],
                ["role": "user", "content": LearnPrompts.quizPrompt(noteMarkdown: note.markdown)]
            ]
            let reply = try await app.backend.aiChatStream(
                // v3.6.3: BiliLearn 内所有生成统一走 learn 场景，并带上用户自选模型
                feature: "learn", messages: payload,
                modelId: SessionStore.shared.modelChoice("learn"), cacheKey: nil,
                onThinking: { _ in }, onDelta: { _ in }
            )
            let qs = parseQuizJSON(reply)
            if qs.isEmpty {
                quizError = "没有生成有效题目，请重试"
            } else {
                note.quiz = qs
                note.updatedAt = Date()
                NoteStore.update(note)
                answers = [:]
                results = [:]
            }
        } catch {
            quizError = error.localizedDescription
        }
        genQuiz = false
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

// MARK: - 解析辅助

func extractTitle(_ markdown: String, fallback: String) -> String {
    for line in markdown.split(separator: "\n") {
        let s = line.trimmingCharacters(in: .whitespaces)
        if s.hasPrefix("# ") {
            let t = String(s.dropFirst(2)).trimmingCharacters(in: .whitespaces)
            if !t.isEmpty { return t }
        }
    }
    return fallback
}

func extractKeyPoints(_ markdown: String) -> [String] {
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
            } else if let dot = s.range(of: ". "), s.first?.isNumber == true {
                points.append(String(s[dot.upperBound...]))
            }
        }
    }
    return points
}

func parseQuizJSON(_ reply: String) -> [QuizQuestion] {
    var s = reply.trimmingCharacters(in: .whitespacesAndNewlines)
    if let fence = s.range(of: "```json"), let end = s.range(of: "```", range: fence.upperBound..<s.endIndex) {
        s = String(s[fence.upperBound..<end.lowerBound])
    }
    if let start = s.firstIndex(of: "{"), let end = s.lastIndex(of: "}") {
        s = String(s[start...end])
    }
    s = s.trimmingCharacters(in: .whitespacesAndNewlines)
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
