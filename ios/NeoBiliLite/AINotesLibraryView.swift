import SwiftUI

// MARK: - AI 笔记库（对应 Android 的「AI 笔记」列表 + 回到原视频）

struct AINotesLibraryView: View {
    let onPlayAt: (Video, Double) -> Void

    @EnvironmentObject private var app: AppModel
    @Environment(\.palette) private var C
    @Environment(\.dismiss) private var dismiss

    @State private var threads: [ChatThread] = []
    @State private var query = ""
    @State private var opened: ChatThread?

    var body: some View {
        NavigationStack {
            ZStack {
                C.bg.ignoresSafeArea()
                VStack(spacing: 10) {
                    HStack(spacing: 8) {
                        Image(systemName: "magnifyingglass")
                            .font(.system(size: 13))
                            .foregroundStyle(C.t3)
                        TextField("搜索笔记标题 / BV 号 / 内容", text: $query)
                            .font(.system(size: 13))
                            .foregroundStyle(C.t1)
                            .autocapitalization(.none)
                    }
                    .padding(.horizontal, 12)
                    .padding(.vertical, 10)
                    .background(C.soft, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
                    .padding(.horizontal, 14)

                    ScrollView {
                        LazyVStack(spacing: 10) {
                            if filtered.isEmpty {
                                VStack(spacing: 8) {
                                    Image(systemName: "sparkles.rectangle.stack")
                                        .font(.system(size: 34))
                                        .foregroundStyle(C.t3.opacity(0.35))
                                    Text(threads.isEmpty ? "还没有 AI 笔记" : "没有匹配的笔记")
                                        .font(.system(size: 13, weight: .medium))
                                        .foregroundStyle(C.t2)
                                    Text("在播放页点「AI 总结」生成后会自动出现在这里")
                                        .font(.system(size: 11))
                                        .foregroundStyle(C.t3)
                                }
                                .padding(.top, 70)
                            }
                            ForEach(filtered) { t in
                                Button {
                                    opened = t
                                } label: {
                                    threadCard(t)
                                }
                                .buttonStyle(.plain)
                            }
                        }
                        .padding(.horizontal, 14)
                        .padding(.bottom, 30)
                    }
                }
            }
            .navigationTitle("AI 笔记库")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .navigationBarLeading) {
                    Button("关闭") { dismiss() }
                        .foregroundStyle(C.brand)
                }
            }
        }
        .task { threads = ChatStore.load().sorted { $0.updatedAt > $1.updatedAt } }
        .fullScreenCover(item: $opened) { t in
            AINoteThreadDetailView(thread: t, onPlayAt: onPlayAt)
                .environmentObject(app)
        }
    }

    private var filtered: [ChatThread] {
        let q = query.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        if q.isEmpty { return threads }
        return threads.filter { t in
            if t.title.lowercased().contains(q) || t.bvid.lowercased().contains(q) { return true }
            return t.messages.contains { $0.content.lowercased().contains(q) }
        }
    }

    private func threadCard(_ t: ChatThread) -> some View {
        VStack(alignment: .leading, spacing: 6) {
            HStack(alignment: .top, spacing: 8) {
                Image(systemName: "sparkles")
                    .font(.system(size: 13, weight: .semibold))
                    .foregroundStyle(C.brand)
                    .padding(7)
                    .background(C.brandSoft, in: Circle())
                VStack(alignment: .leading, spacing: 3) {
                    Text(t.title.isEmpty ? (t.bvid.isEmpty ? "AI 对话" : t.bvid) : t.title)
                        .font(.system(size: 14, weight: .semibold))
                        .foregroundStyle(C.t1)
                        .lineLimit(2)
                        .multilineTextAlignment(.leading)
                    if let last = t.messages.last(where: { $0.role == "assistant" && !$0.content.isEmpty }) {
                        Text(preview(last.content))
                            .font(.system(size: 12))
                            .foregroundStyle(C.t2)
                            .lineLimit(2)
                            .multilineTextAlignment(.leading)
                    }
                }
                Spacer(minLength: 0)
            }
            HStack(spacing: 8) {
                if !t.bvid.isEmpty {
                    Label(t.bvid, systemImage: "play.rectangle")
                }
                Label("\(t.messages.count) 条", systemImage: "bubble.left.and.bubble.right")
                Spacer()
                Text(t.updatedAt.formatted(date: .numeric, time: .shortened))
            }
            .font(.system(size: 11))
            .foregroundStyle(C.t3)
        }
        .padding(14)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(C.card, in: RoundedRectangle(cornerRadius: 18, style: .continuous))
        .overlay(RoundedRectangle(cornerRadius: 18, style: .continuous).strokeBorder(C.line.opacity(0.6), lineWidth: 0.8))
    }

    private func preview(_ text: String) -> String {
        let flat = text.replacingOccurrences(of: "\n", with: " ")
            .replacingOccurrences(of: "#", with: "")
            .replacingOccurrences(of: "*", with: "")
            .replacingOccurrences(of: ">", with: "")
        return String(flat.prefix(120))
    }
}

// MARK: - 单条 AI 笔记详情

struct AINoteThreadDetailView: View {
    let thread: ChatThread
    let onPlayAt: (Video, Double) -> Void

    @EnvironmentObject private var app: AppModel
    @Environment(\.palette) private var C
    @Environment(\.dismiss) private var dismiss

    @State private var messages: [ChatMessage] = []
    @State private var opening = false
    @State private var errorText = ""

    var body: some View {
        NavigationStack {
            ZStack {
                C.bg.ignoresSafeArea()
                ScrollView {
                    LazyVStack(alignment: .leading, spacing: 14) {
                        if !thread.bvid.isEmpty {
                            HStack(spacing: 10) {
                                GhostButton(title: opening ? "正在打开…" : "回到原视频", icon: "play.fill") {
                                    Task { await openVideo() }
                                }
                                .disabled(opening)
                                Spacer(minLength: 0)
                            }
                        }
                        if !errorText.isEmpty {
                            Text(errorText)
                                .font(.system(size: 12))
                                .foregroundStyle(C.brand)
                        }
                        ForEach(messages) { m in
                            messageView(m)
                        }
                        Color.clear.frame(height: 20)
                    }
                    .padding(.horizontal, 14)
                    .padding(.top, 8)
                }
            }
            .navigationTitle(thread.title.isEmpty ? "AI 笔记" : thread.title)
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .navigationBarLeading) {
                    Button("关闭") { dismiss() }
                        .foregroundStyle(C.brand)
                }
                ToolbarItem(placement: .navigationBarTrailing) {
                    Button {
                        ChatStore.delete(id: thread.id)
                        dismiss()
                    } label: {
                        Image(systemName: "trash")
                            .foregroundStyle(C.t3)
                    }
                }
            }
        }
        .task { messages = thread.messages }
    }

    @ViewBuilder
    private func messageView(_ m: ChatMessage) -> some View {
        if m.role == "user" {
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
            VStack(alignment: .leading, spacing: 8) {
                if !m.content.isEmpty {
                    MarkdownView(markdown: m.content)
                }
            }
            .padding(.vertical, 4)
            .frame(maxWidth: .infinity, alignment: .leading)
        }
    }

    private func openVideo() async {
        if opening { return }
        opening = true
        errorText = ""
        do {
            let res = try await app.bili.videoView(bvid: thread.bvid)
            opening = false
            dismiss()
            let v = res.video
            DispatchQueue.main.asyncAfter(deadline: .now() + 0.35) {
                onPlayAt(v, 0)
            }
        } catch {
            errorText = error.localizedDescription
            opening = false
        }
    }
}
