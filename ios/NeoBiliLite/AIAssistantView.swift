import SwiftUI

struct AIAssistantView: View {
    let video: Video?
    let bvid: String?
    let cid: Int64?
    let autoSummary: Bool

    @EnvironmentObject private var app: AppModel
    @Environment(\.palette) private var C
    @Environment(\.dismiss) private var dismiss

    @State private var threadId = "general"
    @State private var title = "AI 视频笔记"
    @State private var messages: [ChatMessage] = []
    @State private var input = ""
    @State private var isSending = false
    @State private var streamingThinking = ""
    @State private var streamingContent = ""
    @State private var thinkingExpanded = true
    @State private var expanded: Set<String> = []
    @State private var stageText = ""
    @State private var errorText = ""
    @State private var subtitleText = ""
    @State private var subtitleStatus = ""
    @State private var models: [ModelInfo] = []
    @State private var defaultModels: [String: String] = [:]
    @State private var selectedModel: String?
    @State private var didSetup = false
    @FocusState private var inputFocused: Bool

    var body: some View {
        NavigationStack {
            ZStack {
                C.bg.ignoresSafeArea()
                ScrollViewReader { proxy in
                    ScrollView {
                        VStack(alignment: .leading, spacing: 14) {
                            headerCard
                            if let v = video, !subtitleStatus.isEmpty {
                                Text("\(v.upName.isEmpty ? "" : v.upName + " · ")\(subtitleStatus)")
                                    .font(.system(size: 11))
                                    .foregroundStyle(C.t2)
                            }
                            if messages.isEmpty && !isSending {
                                Text(video == nil
                                     ? "有问题直接问，AI 会流式回答；思考过程会展开显示，正文出现后自动折叠。"
                                     : "点击「总结本视频」生成学习笔记，也可以针对视频内容追问。")
                                    .font(.system(size: 12))
                                    .foregroundStyle(C.t2)
                                    .padding(.top, 20)
                            }
                            ForEach(messages) { message in
                                messageView(message)
                            }
                            if isSending {
                                streamingBubble
                            }
                            if !errorText.isEmpty {
                                ErrorBanner(text: errorText)
                            }
                            Color.clear.frame(height: 4).id("bottom")
                        }
                        .padding(.horizontal, 14)
                        .padding(.top, 8)
                        .padding(.bottom, 14)
                    }
                    .onChange(of: messages.count) { _ in
                        withAnimation(.easeOut(duration: 0.2)) {
                            proxy.scrollTo("bottom", anchor: .bottom)
                        }
                    }
                    .onChange(of: streamingContent) { _ in
                        proxy.scrollTo("bottom", anchor: .bottom)
                    }
                    .onChange(of: streamingThinking) { _ in
                        proxy.scrollTo("bottom", anchor: .bottom)
                    }
                }
            }
            .safeAreaInset(edge: .bottom) {
                inputBar
            }
            .navigationTitle(title)
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .navigationBarLeading) {
                    Button("关闭") { dismiss() }
                        .foregroundStyle(C.brand)
                }
            }
        }
        .task {
            if !didSetup {
                didSetup = true
                await setup()
            }
        }
    }

    private var headerCard: some View {
        VStack(alignment: .leading, spacing: 10) {
            if let v = video {
                Text(v.title)
                    .font(.system(size: 14, weight: .semibold))
                    .foregroundStyle(C.t1)
                    .lineLimit(2)
                HStack(spacing: 8) {
                    GhostButton(title: "总结本视频", icon: "sparkles") {
                        Task {
                            await send("整理本视频的学习笔记：主旨、分节要点、关键结论与可复习清单。", asSummary: true)
                        }
                    }
                    GhostButton(title: "清空对话", icon: "trash") {
                        messages = []
                        ChatStore.delete(id: threadId)
                    }
                }
            } else {
                Text("通用对话")
                    .font(.system(size: 14, weight: .semibold))
                    .foregroundStyle(C.t1)
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(12)
        .background(C.soft, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
    }

    @ViewBuilder
    private var modelSection: some View {
        Button("跟随默认") { selectedModel = nil }
        ForEach(models) { m in
            Button(m.name) { selectedModel = m.id }
        }
    }

    @ViewBuilder
    private var quotaSection: some View {
        if let c = app.credits {
            Text("剩余 \(String(format: "%.1f", c.credits)) 积分")
            Text("5 小时 \(String(format: "%.2f", c.fiveHourUsed)) / \(String(format: "%.0f", c.fiveHour))")
            Text("本周 \(String(format: "%.2f", c.weekUsed)) / \(String(format: "%.0f", c.week))")
        }
    }

    private var creditsBadge: some View {
        Button {
            Task { await app.checkin() }
        } label: {
            HStack(spacing: 4) {
                Image(systemName: "star.circle.fill")
                    .font(.system(size: 12))
                Text(app.credits.map { String(format: "%.1f", $0.credits) } ?? "—")
                    .font(.system(size: 11, weight: .semibold))
                    .monospacedDigit()
            }
            .foregroundStyle(C.brand)
        }
        .buttonStyle(.plain)
    }

    private var modelMenu: some View {
        Menu {
            Button("跟随默认") { selectedModel = nil }
            ForEach(models) { m in
                Button(m.name) { selectedModel = m.id }
            }
        } label: {
            HStack(spacing: 3) {
                Image(systemName: "cpu")
                    .font(.system(size: 11))
                Text(selectedModelName)
                    .font(.system(size: 11, weight: .medium))
                    .lineLimit(1)
            }
            .foregroundStyle(C.t2)
        }
    }

    private var selectedModelName: String {
        if let id = selectedModel, let m = models.first(where: { $0.id == id }) {
            return m.name
        }
        return "默认模型"
    }

    @ViewBuilder
    private func messageView(_ m: ChatMessage) -> some View {
        if m.role == "user" {
            // v3.5.2: ChatGPT 风格——用户消息右侧浅色圆角气泡
            HStack {
                Spacer(minLength: 42)
                Text(m.content)
                    .font(.system(size: 14))
                    .foregroundStyle(C.t1)
                    .padding(.horizontal, 14)
                    .padding(.vertical, 10)
                    .background(C.brand.opacity(0.16), in: RoundedRectangle(cornerRadius: 18, style: .continuous))
            }
        } else {
            // v3.5.2: 助手回复无边框纯文本排版
            VStack(alignment: .leading, spacing: 8) {
                if !m.thinking.isEmpty {
                    thinkingBlock(text: m.thinking, isLive: false, id: m.id)
                }
                if !m.content.isEmpty {
                    MarkdownView(markdown: m.content)
                }
            }
            .padding(.vertical, 4)
            .frame(maxWidth: .infinity, alignment: .leading)
        }
    }

    @ViewBuilder
    private func thinkingBlock(text: String, isLive: Bool, id: String) -> some View {
        let isOpen = isLive ? thinkingExpanded : expanded.contains(id)
        VStack(alignment: .leading, spacing: 6) {
            Button {
                if isLive {
                    thinkingExpanded.toggle()
                } else if expanded.contains(id) {
                    expanded.remove(id)
                } else {
                    expanded.insert(id)
                }
            } label: {
                HStack(spacing: 6) {
                    Image(systemName: "brain")
                        .font(.system(size: 11, weight: .semibold))
                    Text("\(isLive ? "正在思考" : "思考过程") · \(text.count) 字")
                        .font(.system(size: 12, weight: .medium))
                    Spacer()
                    Image(systemName: isOpen ? "chevron.up" : "chevron.down")
                        .font(.system(size: 10, weight: .semibold))
                }
                .foregroundStyle(C.t2)
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            if isOpen {
                Text(text)
                    .font(.system(size: 12))
                    .foregroundStyle(C.t2)
                    .lineSpacing(3)
                    .frame(maxWidth: .infinity, alignment: .leading)
            }
        }
        .padding(10)
        .background(C.soft, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
    }

    private var streamingBubble: some View {
        VStack(alignment: .leading, spacing: 8) {
            if !streamingThinking.isEmpty {
                thinkingBlock(text: streamingThinking, isLive: true, id: "live")
            }
            if !streamingContent.isEmpty {
                Text(streamingContent)
                    .font(.system(size: 14))
                    .foregroundStyle(C.t1)
                    .lineSpacing(4)
                    .frame(maxWidth: .infinity, alignment: .leading)
            } else {
                HStack(spacing: 6) {
                    ProgressView().controlSize(.small)
                    Text(stageText.isEmpty ? "正在思考…" : stageText)
                        .font(.system(size: 12))
                        .foregroundStyle(C.t2)
                }
            }
        }
        .padding(12)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(C.card, in: RoundedRectangle(cornerRadius: 18, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 18, style: .continuous)
                .strokeBorder(C.line.opacity(0.6), lineWidth: 0.8)
        )
    }

    private var inputBar: some View {
        HStack(alignment: .bottom, spacing: 8) {
            TextField(video != nil ? "针对本视频提问…" : "输入问题…", text: $input, axis: .vertical)
                .lineLimit(1...4)
                .font(.system(size: 14))
                .foregroundStyle(C.t1)
                .focused($inputFocused)
                .padding(.horizontal, 12)
                .padding(.vertical, 9)
                .background(C.soft, in: RoundedRectangle(cornerRadius: 18, style: .continuous))
            VStack(alignment: .trailing, spacing: 8) {
                if models.isEmpty {
                    Button {
                        let text = input
                        inputFocused = false
                        Task { await send(text) }
                    } label: {
                        Image(systemName: isSending ? "hourglass" : "arrow.up")
                            .font(.system(size: 15, weight: .bold))
                            .foregroundStyle(C.onBrand)
                            .frame(width: 38, height: 38)
                            .background(isSending ? C.t3.opacity(0.45) : C.brand, in: Circle())
                    }
                    .buttonStyle(.plain)
                    .disabled(isSending)
                } else {
                    // v3.7.0: ZCode 样式——模型名在发送键左边，点开是「额度 + 模型列表」
                    HStack(spacing: 6) {
                        Menu { quotaSection; modelSection } label: {
                            HStack(spacing: 3) {
                                Image(systemName: "cpu").font(.system(size: 11))
                                Text(selectedModelName)
                                    .font(.system(size: 11, weight: .medium))
                                    .lineLimit(1)
                                Image(systemName: "chevron.down").font(.system(size: 9))
                            }
                            .foregroundStyle(C.t2)
                            .padding(.horizontal, 8).padding(.vertical, 6)
                            .background(C.soft, in: Capsule())
                        }
                        Button {
                            let text = input
                            inputFocused = false
                            Task { await send(text) }
                        } label: {
                            Image(systemName: isSending ? "hourglass" : "arrow.up")
                                .font(.system(size: 15, weight: .bold))
                                .foregroundStyle(C.onBrand)
                                .frame(width: 38, height: 38)
                                .background(isSending ? C.t3.opacity(0.45) : C.brand, in: Circle())
                        }
                        .buttonStyle(.plain)
                        .disabled(isSending)
                    }
                }
            }
        }
        .padding(.horizontal, 12)
        .padding(.vertical, 8)
        .background(.ultraThinMaterial)
    }

    private func makeThreadId() -> String {
        if let b = bvid, !b.isEmpty {
            return "\(b)-\(cid ?? 0)"
        }
        return "general"
    }

    private func setup() async {
        threadId = makeThreadId()
        if let loaded = ChatStore.thread(id: threadId) {
            title = loaded.title.isEmpty ? (video?.title ?? "AI 视频笔记") : loaded.title
            messages = loaded.messages
        } else {
            title = video?.title ?? "AI 笔记"
        }
        if video != nil, let b = bvid, !b.isEmpty {
            subtitleStatus = "正在获取讲稿…"
            let tv = await app.bili.transcript(bvid: b, cid: cid ?? 0)
            if !tv.isEmpty {
                subtitleText = tv
                subtitleStatus = "已获取讲稿 · \(tv.count) 字"
            } else {
                subtitleStatus = "该视频没有字幕，将依据标题与简介回答"
            }
        }
        if let sc = try? await app.backend.scenes() {
            models = sc.models
            defaultModels = sc.defaults
        }
        await app.refreshCredits()
        if autoSummary && !messages.contains(where: { $0.kind == "summary" }) {
            await send("整理本视频的学习笔记：主旨、分节要点、关键结论与可复习清单。", asSummary: true)
        }
    }

    private func buildPayload() -> [JSON] {
        var sys = "你是资深课程编辑，擅长把长视频整理成可以直接复习的学习笔记。\n"
        sys += "写作规则：\n"
        sys += "1. 直接陈述内容本身。不要提及材料来源、字幕、上下文、提示词、模型或你的身份，也不要出现「根据提供的」这类表述。\n"
        sys += "2. 只写材料支持的事实。材料没有覆盖的部分直接略过，不要猜测。\n"
        sys += "3. 总结用 Markdown：二级标题分节，要点用列表，关键概念加粗，适合对比的内容用表格。\n"
        sys += "4. 公式一律用 LaTeX：行内 $...$，独立成行 $$...$$。\n"
        sys += "5. 中文输出，信息密度高，不写空话套话。\n"
        if let v = video {
            sys += "\n视频标题：\(v.title)"
            sys += "\n视频 BVID：\(v.bvid)"
            if !v.desc.isEmpty {
                sys += "\n视频简介：\(String(v.desc.prefix(600)))"
            }
        }
        if !subtitleText.isEmpty {
            sys += "\n\n讲稿：\n" + String(subtitleText.prefix(24000))
        }
        var payload: [JSON] = [["role": "system", "content": sys]]
        let history = messages.filter { !$0.content.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty }.suffix(8)
        for m in history {
            payload.append(["role": m.role, "content": m.content])
        }
        return payload
    }

    private func saveThread() {
        let thread = ChatThread(id: threadId, title: title, bvid: bvid ?? "", messages: messages, updatedAt: Date())
        ChatStore.upsert(thread)
    }

    private func send(_ raw: String, asSummary: Bool = false) async {
        let text = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !text.isEmpty, !isSending else { return }
        if SessionStore.shared.guest && !SessionStore.shared.isLoggedIn {
            errorText = "游客模式无法使用 AI 功能，请先登录 B 站账号。"
            return
        }
        errorText = ""
        if SessionStore.shared.backendToken.isEmpty {
            if !(await app.backend.ensureRegistered()) {
                errorText = "云端账号尚未连接，请先在「我的」重新登录或绑定账号。"
                return
            }
        }
        messages.append(ChatMessage(role: "user", content: text))
        input = ""
        isSending = true
        streamingThinking = ""
        streamingContent = ""
        thinkingExpanded = true
        stageText = "正在连接 AI…"

        let feature = asSummary ? "summary" : "ask"
        let modelId = selectedModel ?? defaultModels[feature]
        let payload = buildPayload()
        // v3.6.3: 服务端不再存储视频总结，每次都重新生成，结果只落本地。
        let cacheKey: String? = nil

        do {
            _ = try await app.backend.aiChatStream(
                feature: feature,
                messages: payload,
                modelId: modelId,
                cacheKey: cacheKey,
                onThinking: { delta in
                    streamingThinking += delta
                    thinkingExpanded = true
                    stageText = "模型正在思考 · \(streamingThinking.count) 字"
                },
                onDelta: { delta in
                    if streamingContent.isEmpty {
                        thinkingExpanded = false
                        stageText = "正在输出正文…"
                    }
                    streamingContent += delta
                }
            )
            let finalContent = streamingContent.trimmingCharacters(in: .whitespacesAndNewlines)
            if !finalContent.isEmpty {
                messages.append(ChatMessage(
                    role: "assistant",
                    content: finalContent,
                    thinking: streamingThinking,
                    kind: asSummary ? "summary" : "chat"
                ))
            } else if !streamingThinking.isEmpty {
                errorText = "模型只写了思考过程，正文没有生成，请重试。"
            }
            saveThread()
            isSending = false
            streamingThinking = ""
            streamingContent = ""
            stageText = ""
            await app.refreshCredits()
        } catch {
            let partial = streamingContent.trimmingCharacters(in: .whitespacesAndNewlines)
            if !partial.isEmpty {
                messages.append(ChatMessage(
                    role: "assistant",
                    content: partial,
                    thinking: streamingThinking,
                    kind: asSummary ? "summary" : "chat"
                ))
            }
            errorText = error.localizedDescription
            saveThread()
            isSending = false
            streamingThinking = ""
            streamingContent = ""
            stageText = ""
            await app.refreshCredits()
        }
    }
}
