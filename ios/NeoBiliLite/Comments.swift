import SwiftUI

// ============================================================================
// v3.6.3 — 评论区（与 Android 端 VideoSocialPanels 对齐）
// ----------------------------------------------------------------------------
// 之前 iOS 完全没有评论功能；这里补齐：
//  1. 顶层评论列表（/x/v2/reply，失败回退 /x/v2/reply/main）
//  2. 楼中楼回复：列表里先带前几条预览，点击「共 N 条回复」可展开并分页加载
//     （/x/v2/reply/reply?type=1&oid=<aid>&root=<rpid>&pn=<页>）
// ============================================================================

struct CommentReply: Identifiable, Hashable {
    let id: Int64
    let author: String
    let content: String
    let isUp: Bool
    /// 回复对象昵称（楼中楼里「A 回复 B」），为空表示直接回根评论
    let replyTo: String
}

struct CommentItem: Identifiable, Hashable {
    let id: Int64
    let author: String
    let avatar: String
    let content: String
    let like: Int
    let ctime: Int64
    let replyCount: Int
    let isUp: Bool
    var replies: [CommentReply] = []
}

enum CommentParser {
    static func parse(_ data: JSON?, upMid: String) -> [CommentItem] {
        guard let arr = data?.jarr("replies") else { return [] }
        return arr.compactMap { o in
            let content = o.jobj("content")?.jstr("message") ?? ""
            if content.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty { return nil }
            let member = o.jobj("member")
            let mid = member?.jstr("mid") ?? ""
            let replies: [CommentReply] = (o.jarr("replies")).compactMap { ro in
                let rc = ro.jobj("content")?.jstr("message") ?? ""
                if rc.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty { return nil }
                let rm = ro.jobj("member")
                return CommentReply(
                    id: ro.jlong("rpid"),
                    author: (rm?.jstr("uname")).flatMap { $0.isEmpty ? nil : $0 } ?? "匿名",
                    content: rc,
                    isUp: !upMid.isEmpty && rm?.jstr("mid") == upMid,
                    replyTo: ro.jobj("reply_to_member")?.jstr("uname") ?? ""
                )
            }
            return CommentItem(
                id: o.jlong("rpid"),
                author: (member?.jstr("uname")).flatMap { $0.isEmpty ? nil : $0 } ?? "匿名",
                avatar: member?.jstr("avatar") ?? "",
                content: content,
                like: o.jint("like"),
                ctime: o.jlong("ctime"),
                replyCount: o.jint("rcount"),
                isUp: !upMid.isEmpty && mid == upMid,
                replies: replies
            )
        }
    }

    static func parseReplies(_ data: JSON?, upMid: String) -> [CommentReply] {
        guard let arr = data?.jarr("replies") else { return [] }
        return arr.compactMap { ro in
            let rc = ro.jobj("content")?.jstr("message") ?? ""
            if rc.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty { return nil }
            let rm = ro.jobj("member")
            return CommentReply(
                id: ro.jlong("rpid"),
                author: (rm?.jstr("uname")).flatMap { $0.isEmpty ? nil : $0 } ?? "匿名",
                content: rc,
                isUp: !upMid.isEmpty && rm?.jstr("mid") == upMid,
                replyTo: ro.jobj("reply_to_member")?.jstr("uname") ?? ""
            )
        }
    }
}

extension BiliApi {
    /// 顶层评论。旧接口在部分网络下会 -404，第一页失败时回退 main（结构一致）。
    func videoReplies(aid: Int64, pn: Int = 1, sort: Int = 2) async throws -> JSON {
        let primary = try await get(
            "https://api.bilibili.com/x/v2/reply?type=1&oid=\(aid)&sort=\(sort)&pn=\(pn)&ps=20&nohot=0"
        )
        if primary.jint("code") == 0 || pn > 1 { return primary }
        let mode = sort == 2 ? 3 : 2
        if let fallback = try? await get(
            "https://api.bilibili.com/x/v2/reply/main?type=1&oid=\(aid)&mode=\(mode)&next=0&ps=20"
        ), fallback.jint("code") == 0 {
            return fallback
        }
        return primary
    }

    /// 楼中楼回复分页。
    func replyThread(aid: Int64, root: Int64, pn: Int = 1, ps: Int = 20) async throws -> JSON {
        try await get(
            "https://api.bilibili.com/x/v2/reply/reply?type=1&oid=\(aid)&root=\(root)&pn=\(pn)&ps=\(ps)"
        )
    }
}

/// 评论区面板。
struct CommentsSheet: View {
    @EnvironmentObject private var app: AppModel
    @Environment(\.palette) private var C
    @Environment(\.dismiss) private var dismiss

    let aid: Int64
    let upMid: String

    @State private var items: [CommentItem] = []
    @State private var page = 0
    @State private var loading = false
    @State private var noMore = false
    @State private var errorText = ""

    var body: some View {
        NavigationStack {
            Group {
                if items.isEmpty && loading {
                    ProgressView().tint(C.brand)
                        .frame(maxWidth: .infinity, maxHeight: .infinity)
                } else if items.isEmpty {
                    VStack(spacing: 10) {
                        Image(systemName: "bubble.left.and.bubble.right")
                            .font(.system(size: 28))
                            .foregroundStyle(C.t3)
                        Text(errorText.isEmpty ? "还没有评论" : errorText)
                            .font(.system(size: 13))
                            .foregroundStyle(C.t2)
                        if !errorText.isEmpty {
                            Button("重试") { Task { await loadMore(reset: true) } }
                                .font(.system(size: 13, weight: .semibold))
                                .foregroundStyle(C.brand)
                        }
                    }
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
                } else {
                    ScrollView {
                        LazyVStack(spacing: 0) {
                            ForEach(items) { item in
                                CommentRow(item: item, aid: aid, upMid: upMid)
                                Divider().overlay(C.line)
                            }
                            if !noMore {
                                Button {
                                    Task { await loadMore(reset: false) }
                                } label: {
                                    Text(loading ? "加载中…" : "加载更多")
                                        .font(.system(size: 13))
                                        .foregroundStyle(C.brand)
                                        .frame(maxWidth: .infinity)
                                        .padding(.vertical, 14)
                                }
                                .buttonStyle(.plain)
                                .disabled(loading)
                            }
                        }
                        .padding(.horizontal, 14)
                    }
                }
            }
            .background(C.bg)
            .navigationTitle("评论")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .confirmationAction) {
                    Button("关闭") { dismiss() }
                }
            }
        }
        .task { await loadMore(reset: true) }
    }

    private func loadMore(reset: Bool) async {
        if loading { return }
        loading = true
        errorText = ""
        let next = reset ? 1 : page + 1
        do {
            let j = try await app.bili.videoReplies(aid: aid, pn: next)
            if j.jint("code") != 0 {
                errorText = "评论加载失败（\(j.jint("code"))），可能触发风控"
            } else {
                let fresh = CommentParser.parse(j.jobj("data"), upMid: upMid)
                if reset { items = fresh } else { items += fresh }
                page = next
                noMore = fresh.isEmpty
            }
        } catch {
            errorText = "评论加载失败：\(error.localizedDescription)"
        }
        loading = false
    }
}

/// 单条评论：头像 + 昵称 + 正文 + 楼中楼（可展开、可翻页）。
struct CommentRow: View {
    @EnvironmentObject private var app: AppModel
    @Environment(\.palette) private var C

    let item: CommentItem
    let aid: Int64
    let upMid: String

    @State private var replies: [CommentReply] = []
    @State private var expanded = false
    @State private var page = 0
    @State private var loading = false
    @State private var errorText = ""

    var body: some View {
        HStack(alignment: .top, spacing: 10) {
            if !item.avatar.isEmpty, let url = URL(string: item.avatar) {
                AsyncImage(url: url) { img in
                    img.resizable().scaledToFill()
                } placeholder: {
                    C.line
                }
                .frame(width: 30, height: 30)
                .clipShape(Circle())
            }

            VStack(alignment: .leading, spacing: 4) {
                HStack(spacing: 6) {
                    Text(item.author)
                        .font(.system(size: 12, weight: .medium))
                        .foregroundStyle(C.t2)
                        .lineLimit(1)
                    if item.isUp {
                        Text("UP")
                            .font(.system(size: 10, weight: .bold))
                            .foregroundStyle(C.brand)
                            .padding(.horizontal, 4)
                            .padding(.vertical, 1)
                            .background(C.brandSoft, in: RoundedRectangle(cornerRadius: 4))
                    }
                }

                Text(item.content)
                    .font(.system(size: 13))
                    .foregroundStyle(C.t1)
                    .fixedSize(horizontal: false, vertical: true)

                let shown = expanded ? replies : Array(item.replies.prefix(3))
                if !shown.isEmpty {
                    VStack(alignment: .leading, spacing: 6) {
                        ForEach(shown) { r in
                            HStack(alignment: .top, spacing: 6) {
                                Text(r.author)
                                    .font(.system(size: 11, weight: .semibold))
                                    .foregroundStyle(r.isUp ? C.brand : C.t2)
                                    .lineLimit(1)
                                if r.isUp {
                                    Text("UP")
                                        .font(.system(size: 8, weight: .bold))
                                        .foregroundStyle(C.brand)
                                        .padding(.horizontal, 3)
                                        .padding(.vertical, 1)
                                        .background(C.brandSoft, in: RoundedRectangle(cornerRadius: 3))
                                }
                                if !r.replyTo.isEmpty {
                                    Text("回复")
                                        .font(.system(size: 11))
                                        .foregroundStyle(C.t3)
                                    Text(r.replyTo)
                                        .font(.system(size: 11, weight: .semibold))
                                        .foregroundStyle(C.t2)
                                        .lineLimit(1)
                                }
                                Text(r.content)
                                    .font(.system(size: 12))
                                    .foregroundStyle(C.t2)
                                    .fixedSize(horizontal: false, vertical: true)
                            }
                        }

                        if item.replyCount > 0 {
                            Button {
                                Task { await toggleOrLoadMore() }
                            } label: {
                                Text(buttonLabel)
                                    .font(.system(size: 11, weight: .medium))
                                    .foregroundStyle(C.brand)
                            }
                            .buttonStyle(.plain)
                            .disabled(loading)
                        }
                        if !errorText.isEmpty {
                            Text(errorText)
                                .font(.system(size: 11))
                                .foregroundStyle(C.t3)
                        }
                    }
                    .padding(.horizontal, 9)
                    .padding(.vertical, 7)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .background(C.line.opacity(0.3), in: RoundedRectangle(cornerRadius: 10))
                    .padding(.top, 3)
                } else if item.replyCount > 0 {
                    Button {
                        Task { await toggleOrLoadMore() }
                    } label: {
                        Text(buttonLabel)
                            .font(.system(size: 11, weight: .medium))
                            .foregroundStyle(C.brand)
                    }
                    .buttonStyle(.plain)
                    .disabled(loading)
                    .padding(.top, 2)
                }

                HStack(spacing: 12) {
                    if item.like > 0 {
                        Text("👍 \(item.like)")
                            .font(.system(size: 11))
                            .foregroundStyle(C.t2)
                    }
                    if item.replyCount > 0 {
                        Text("\(item.replyCount) 条回复")
                            .font(.system(size: 11))
                            .foregroundStyle(C.t2)
                    }
                }
                .padding(.top, 3)
            }
        }
        .padding(.vertical, 9)
        .onAppear {
            if replies.isEmpty { replies = item.replies }
        }
    }

    private var buttonLabel: String {
        if loading { return "加载中…" }
        if !expanded { return item.replyCount > item.replies.count ? "共 \(item.replyCount) 条回复 · 展开" : "展开回复" }
        return replies.count < item.replyCount ? "加载更多回复（已显示 \(replies.count)/\(item.replyCount)）" : "收起回复"
    }

    private func toggleOrLoadMore() async {
        if expanded && replies.count >= item.replyCount {
            expanded = false
            return
        }
        if !expanded {
            expanded = true
            if !item.replies.isEmpty && replies.count >= item.replyCount { return }
        }
        await loadMore()
    }

    private func loadMore() async {
        if loading { return }
        loading = true
        errorText = ""
        // 预览已经带了前几条：第一页补齐时仍从第 1 页拉，靠 id 去重
        let next = expanded && page > 0 ? page + 1 : 1
        do {
            let j = try await app.bili.replyThread(aid: aid, root: item.id, pn: next)
            if j.jint("code") != 0 {
                errorText = "回复加载失败（\(j.jint("code"))）"
            } else {
                let fresh = CommentParser.parseReplies(j.jobj("data"), upMid: upMid)
                var seen = Set<Int64>()
                replies = (replies + fresh).filter { seen.insert($0.id).inserted }
                page = next
                if fresh.isEmpty { errorText = "没有更多回复了" }
            }
        } catch {
            errorText = "回复加载失败，点一下重试"
        }
        loading = false
    }
}
