import SwiftUI

/// 首页 = 本地订阅库（与 Android 一致）：订阅 UP 主的视频、未看/已看筛选、
/// 继续学习、检查更新、管理 UP 主；「推荐」收进右上角入口，不再霸占首页。
struct HomeView: View {
    let onPlay: (Video) -> Void
    @EnvironmentObject private var app: AppModel
    @Environment(\.palette) private var C

    @StateObject private var sub: SubscriptionModel
    @State private var watchFilter = 0            // 0 全部 1 未看 2 已看
    @State private var query = ""
    @State private var bvidResult: Video?
    @State private var searchingBV = false
    @State private var searchError = ""
    @State private var showManage = false
    @State private var showDiscover = false
    @State private var showAI = false
    @State private var continueItems: [ContinueItem] = []
    @State private var watchedMap: [String: WatchRecord] = [:]
    @FocusState private var searchFocused: Bool

    struct ContinueItem: Identifiable {
        let bvid: String
        let record: WatchRecord
        var id: String { bvid }
    }

    init(onPlay: @escaping (Video) -> Void, bili: BiliApi) {
        self.onPlay = onPlay
        _sub = StateObject(wrappedValue: SubscriptionModel(bili: bili))
    }

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 14) {
                header
                if let v = bvidResult { bvidSection(v) }
                statusRow
                if !continueItems.isEmpty { continueSection }
                feedSection
                Color.clear.frame(height: 96)
            }
            .padding(.horizontal, 14)
            .padding(.top, 8)
        }
        .refreshable { await refresh() }
        .task { await refresh() }
        .sheet(isPresented: $showManage) {
            ManageUpsSheet(sub: sub).environmentObject(app)
        }
        .sheet(isPresented: $showDiscover) {
            DiscoverSheet(onPlay: onPlay).environmentObject(app)
        }
        .sheet(isPresented: $showAI) {
            AIAssistantView(video: nil, bvid: nil, cid: nil, autoSummary: false)
                .environmentObject(app)
        }
    }

    // MARK: - 顶部

    private var header: some View {
        VStack(spacing: 12) {
            HStack(spacing: 10) {
                VStack(alignment: .leading, spacing: 2) {
                    Text("订阅")
                        .font(.system(size: 24, weight: .bold))
                        .foregroundStyle(C.t1)
                    Text(app.guest && !app.loggedIn ? "未登录 · 订阅与笔记都存在本机" : "订阅 UP 主的最新投稿")
                        .font(.system(size: 11))
                        .foregroundStyle(C.t2)
                }
                Spacer()
                iconChip("person.badge.plus") { showManage = true }
                iconChip("flame") { showDiscover = true }
                iconChip("sparkles") {
                    if app.guest && !app.loggedIn {
                        app.showToast("AI 功能需要登录 B 站账号")
                    } else {
                        showAI = true
                    }
                }
            }

            // 未看 / 已看 筛选
            HStack(spacing: 8) {
                ForEach(["全部", "未看", "已看"].indices, id: \.self) { idx in
                    let on = watchFilter == idx
                    Button {
                        watchFilter = idx
                    } label: {
                        Text(["全部", "未看", "已看"][idx])
                            .font(.system(size: 13, weight: on ? .semibold : .regular))
                            .foregroundStyle(on ? C.onBrand : C.t1)
                            .padding(.horizontal, 14)
                            .padding(.vertical, 7)
                            .background(on ? C.brand : C.card, in: Capsule(style: .continuous))
                            .overlay(Capsule(style: .continuous).strokeBorder(on ? C.brand : C.line, lineWidth: 1))
                    }
                    .buttonStyle(.plain)
                }
                Spacer()
            }

            // 搜索订阅视频 / BV 号
            HStack(spacing: 8) {
                Image(systemName: "magnifyingglass")
                    .foregroundStyle(C.t2)
                TextField("搜索订阅视频 / BV 号", text: $query)
                    .font(.system(size: 14))
                    .foregroundStyle(C.t1)
                    .focused($searchFocused)
                    .submitLabel(.search)
                    .autocapitalization(.none)
                    .disableAutocorrection(true)
                    .onSubmit { Task { await submitSearch() } }
                if !query.isEmpty {
                    Button {
                        query = ""
                        bvidResult = nil
                        searchError = ""
                    } label: {
                        Image(systemName: "xmark.circle.fill")
                            .foregroundStyle(C.t3.opacity(0.6))
                    }
                    .buttonStyle(.plain)
                }
                Button {
                    Task { await submitSearch() }
                } label: {
                    if searchingBV {
                        ProgressView().tint(C.brand)
                    } else {
                        Image(systemName: "arrow.right.circle.fill")
                            .font(.system(size: 22))
                            .foregroundStyle(C.brand)
                    }
                }
                .buttonStyle(.plain)
            }
            .padding(.horizontal, 14)
            .padding(.vertical, 10)
            .background(C.card.opacity(0.92), in: Capsule(style: .continuous))
            .overlay(Capsule(style: .continuous).strokeBorder(C.line.opacity(0.7), lineWidth: 0.8))

            if !searchError.isEmpty {
                Text(searchError)
                    .font(.system(size: 12))
                    .foregroundStyle(.red)
            }
        }
    }

    private func iconChip(_ icon: String, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Image(systemName: icon)
                .font(.system(size: 15, weight: .semibold))
                .foregroundStyle(C.t1)
                .frame(width: 36, height: 36)
                .background(C.card, in: Circle())
                .overlay(Circle().strokeBorder(C.line, lineWidth: 0.8))
        }
        .buttonStyle(.plain)
    }

    private var statusRow: some View {
        HStack(spacing: 8) {
            Text(statusText)
                .font(.system(size: 12))
                .foregroundStyle(C.t2)
            Spacer()
            Button {
                Task { await sub.checkUpdates() }
            } label: {
                HStack(spacing: 4) {
                    if sub.checking {
                        ProgressView().controlSize(.mini).tint(C.brand)
                    }
                    Text(sub.checking ? "正在检查…" : "检查更新")
                        .font(.system(size: 13, weight: .medium))
                        .foregroundStyle(C.brand)
                }
            }
            .buttonStyle(.plain)
            .disabled(sub.checking || sub.syncing)
        }
    }

    private var statusText: String {
        if sub.syncing { return sub.msg.isEmpty ? "正在同步…" : sub.msg }
        if sub.checking { return "正在检查订阅更新…" }
        if sub.updateFailed && sub.newCount > 0 { return "发现 \(sub.newCount) 个新视频 · 部分订阅更新失败" }
        if sub.updateFailed { return "订阅更新失败，可重试" }
        if sub.newCount > 0 { return "发现 \(sub.newCount) 个新视频 · \(sub.ups.count) 位订阅 UP 主" }
        return "\(sub.ups.count) 位订阅 UP 主 · \(sub.videos.count) 个视频"
    }

    // MARK: - BV 直达

    private func bvidSection(_ v: Video) -> some View {
        GlassCard(padding: 12) {
            VStack(alignment: .leading, spacing: 8) {
                Text("BV 直达").font(.system(size: 13, weight: .semibold)).foregroundStyle(C.t2)
                VideoRow(video: v) { onPlay(v) }
            }
        }
    }

    // MARK: - 继续学习

    private var continueSection: some View {
        VStack(alignment: .leading, spacing: 8) {
            HStack {
                Text("继续学习")
                    .font(.system(size: 17, weight: .bold))
                    .foregroundStyle(C.t1)
                Spacer()
                Text("\(continueItems.count) 个")
                    .font(.system(size: 12))
                    .foregroundStyle(C.t3)
            }
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 10) {
                    ForEach(continueItems) { item in
                        continueCard(item)
                    }
                }
            }
        }
    }

    private func continueCard(_ item: ContinueItem) -> some View {
        let known = sub.videos.first { $0.bvid == item.bvid }
        let title = known?.title ?? item.record.title
        let pic = known?.pic ?? ""
        let ratio = item.record.duration > 0
            ? min(max(item.record.secs / item.record.duration, 0), 1) : 0
        return ZStack(alignment: .topTrailing) {
            Button {
                if let v = known {
                    onPlay(v)
                } else {
                    onPlay(Video(
                        id: 0, bvid: item.bvid, cid: item.record.cid,
                        upId: "", upName: "", title: title,
                        durationSec: Int(item.record.duration), pic: pic
                    ))
                }
            } label: {
                VStack(alignment: .leading, spacing: 6) {
                    ZStack(alignment: .bottomLeading) {
                        CoverImage(url: URL(string: fixURL(pic)))
                            .frame(width: 168, height: 96)
                            .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
                        GeometryReader { geo in
                            ZStack(alignment: .leading) {
                                Rectangle().fill(Color.black.opacity(0.35))
                                Rectangle()
                                    .fill(C.brand)
                                    .frame(width: geo.size.width * ratio)
                            }
                            .frame(height: 3)
                            .frame(maxHeight: .infinity, alignment: .bottom)
                        }
                        .frame(width: 168, height: 96)
                        Text(formatDuration(Int(item.record.secs)))
                            .font(.system(size: 10, weight: .semibold))
                            .foregroundStyle(.white)
                            .padding(.horizontal, 5)
                            .padding(.vertical, 2)
                            .background(Color.black.opacity(0.62), in: RoundedRectangle(cornerRadius: 5))
                            .padding(6)
                    }
                    Text(title)
                        .font(.system(size: 12, weight: .medium))
                        .foregroundStyle(C.t1)
                        .lineLimit(2)
                        .multilineTextAlignment(.leading)
                        .frame(width: 168, alignment: .leading)
                }
            }
            .buttonStyle(.plain)

            Button {
                WatchStore.remove(item.bvid)
                reloadWatch()
            } label: {
                Image(systemName: "xmark")
                    .font(.system(size: 10, weight: .bold))
                    .foregroundStyle(.white)
                    .frame(width: 20, height: 20)
                    .background(Color.black.opacity(0.55), in: Circle())
            }
            .buttonStyle(.plain)
            .padding(6)
        }
    }

    // MARK: - 订阅视频

    private var filtered: [Video] {
        var list = sub.videos
        let q = query.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        if !q.isEmpty && extractBvid(q).isEmpty {
            list = list.filter {
                $0.title.lowercased().contains(q) || $0.upName.lowercased().contains(q)
            }
        }
        switch watchFilter {
        case 1: list = list.filter { !isWatched($0.bvid) }
        case 2: list = list.filter { isWatched($0.bvid) }
        default: break
        }
        return list
    }

    private func isWatched(_ bvid: String) -> Bool {
        guard let r = watchedMap[bvid] else { return false }
        return r.secs > 5
    }

    private var feedSection: some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack {
                Text("订阅视频")
                    .font(.system(size: 17, weight: .bold))
                    .foregroundStyle(C.t1)
                Spacer()
                if !filtered.isEmpty {
                    Text("\(filtered.count) 个")
                        .font(.system(size: 12))
                        .foregroundStyle(C.t3)
                }
            }

            if sub.ups.isEmpty {
                GlassCard(padding: 18) {
                    VStack(spacing: 10) {
                        Image(systemName: "person.badge.plus")
                            .font(.system(size: 30))
                            .foregroundStyle(C.t3)
                        Text("还没有订阅 UP 主")
                            .font(.system(size: 15, weight: .semibold))
                            .foregroundStyle(C.t1)
                        Text("订阅后这里会按发布时间排出新投稿；也可以直接搜索 BV 号看单个视频。")
                            .font(.system(size: 12))
                            .foregroundStyle(C.t2)
                            .multilineTextAlignment(.center)
                        BrandButton(title: "管理 UP 主", icon: "person.badge.plus") { showManage = true }
                    }
                }
            } else if filtered.isEmpty {
                GlassCard(padding: 18) {
                    VStack(spacing: 8) {
                        Text(watchFilter == 1 ? "没有未看的视频" : (watchFilter == 2 ? "还没有已看的视频" : "没有匹配的视频"))
                            .font(.system(size: 14, weight: .semibold))
                            .foregroundStyle(C.t1)
                        Text("可以换个筛选，或点右上角「检查更新」。")
                            .font(.system(size: 12))
                            .foregroundStyle(C.t2)
                    }
                }
            } else {
                LazyVGrid(
                    columns: [GridItem(.adaptive(minimum: 210), spacing: 12)],
                    spacing: 18
                ) {
                    ForEach(filtered) { v in
                        VideoCard(video: decorated(v)) { onPlay(decorated(v)) }
                    }
                }
            }
        }
    }

    private func decorated(_ v: Video) -> Video {
        var out = v
        if out.upName.isEmpty { out.upName = sub.upName(v.upId) }
        return out
    }

    // MARK: - 数据

    private func refresh() async {
        reloadWatch()
        await sub.checkUpdates()
        reloadWatch()
    }

    private func reloadWatch() {
        let map = WatchStore.load()
        watchedMap = map
        continueItems = map
            .filter { $0.value.secs > 1 }
            .sorted { $0.value.updated > $1.value.updated }
            .prefix(12)
            .map { ContinueItem(bvid: $0.key, record: $0.value) }
    }

    private func submitSearch() async {
        let text = query.trimmingCharacters(in: .whitespacesAndNewlines)
        searchError = ""
        bvidResult = nil
        guard !text.isEmpty else { return }
        let bv = extractBvid(text)
        guard !bv.isEmpty else { return }
        searchingBV = true
        defer { searchingBV = false }
        do {
            let res = try await app.bili.videoView(bvid: bv)
            bvidResult = res.video
        } catch {
            searchError = "未找到该 BV：\(error.localizedDescription)"
        }
    }
}

// MARK: - 管理 UP 主

struct ManageUpsSheet: View {
    @ObservedObject var sub: SubscriptionModel
    @EnvironmentObject private var app: AppModel
    @Environment(\.palette) private var C
    @Environment(\.dismiss) private var dismiss

    @State private var keyword = ""
    @State private var results: [SubUp] = []
    @State private var searching = false
    @State private var errorText = ""
    @State private var importing = false
    // v3.6.3: 导入关注改为「先拉列表、再勾选」，不再一股脑全导进来。
    @State private var showPick = false

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 14) {
                    HStack(spacing: 8) {
                        TextField("搜索 UP 主名字", text: $keyword)
                            .font(.system(size: 14))
                            .foregroundStyle(C.t1)
                            .submitLabel(.search)
                            .onSubmit { Task { await search() } }
                            .padding(.horizontal, 14)
                            .padding(.vertical, 10)
                            .background(C.card, in: Capsule(style: .continuous))
                            .overlay(Capsule(style: .continuous).strokeBorder(C.line, lineWidth: 0.8))
                        Button {
                            Task { await search() }
                        } label: {
                            if searching {
                                ProgressView().tint(C.brand)
                            } else {
                                Text("搜索")
                                    .font(.system(size: 14, weight: .semibold))
                                    .foregroundStyle(C.brand)
                            }
                        }
                        .buttonStyle(.plain)
                    }

                    if !errorText.isEmpty {
                        Text(errorText).font(.system(size: 12)).foregroundStyle(.red)
                    }
                    if !sub.msg.isEmpty {
                        Text(sub.msg).font(.system(size: 12)).foregroundStyle(C.t2)
                    }

                    if app.loggedIn {
                        GhostButton(title: importing ? "正在拉取关注列表…" : "从 B 站关注里挑选导入", icon: "arrow.down.circle") {
                            Task { await loadFollowingsForPick() }
                        }
                    }

                    if !results.isEmpty {
                        Text("搜索结果")
                            .font(.system(size: 13, weight: .semibold))
                            .foregroundStyle(C.t2)
                        ForEach(results) { up in
                            upRow(up) { Task { await sub.addUp(up) } }
                        }
                    }

                    Text("已订阅 \(sub.ups.count) 位")
                        .font(.system(size: 13, weight: .semibold))
                        .foregroundStyle(C.t2)
                        .padding(.top, 4)
                    if sub.ups.isEmpty {
                        Text("还没有订阅任何 UP 主。")
                            .font(.system(size: 12))
                            .foregroundStyle(C.t3)
                    }
                    ForEach(sub.ups) { up in
                        upRow(up, subscribed: true) { sub.removeUp(up) }
                    }
                }
                .padding(16)
            }
            .navigationTitle("管理 UP 主")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .confirmationAction) {
                    Button("完成") { dismiss() }
                }
            }
            .sheet(isPresented: $showPick) {
                FollowingsPickSheet(sub: sub, candidates: pending)
                    .environmentObject(app)
            }
        }
    }

    private func upRow(_ up: SubUp, subscribed: Bool = false, action: @escaping () -> Void) -> some View {
        HStack(spacing: 10) {
            AsyncImage(url: URL(string: fixURL(up.face))) { phase in
                if let img = phase.image {
                    img.resizable().scaledToFill()
                } else {
                    C.soft
                }
            }
            .frame(width: 38, height: 38)
            .clipShape(Circle())

            VStack(alignment: .leading, spacing: 2) {
                Text(up.name)
                    .font(.system(size: 14, weight: .semibold))
                    .foregroundStyle(C.t1)
                    .lineLimit(1)
                if up.fans > 0 {
                    Text("\(formatCount(up.fans)) 粉丝")
                        .font(.system(size: 11))
                        .foregroundStyle(C.t3)
                }
            }
            Spacer()
            Button(action: action) {
                Text(subscribed ? "取消订阅" : "订阅")
                    .font(.system(size: 13, weight: .semibold))
                    .foregroundStyle(subscribed ? C.t2 : C.onBrand)
                    .padding(.horizontal, 14)
                    .padding(.vertical, 7)
                    .background(subscribed ? C.soft : C.brand, in: Capsule(style: .continuous))
            }
            .buttonStyle(.plain)
            .disabled(sub.syncing)
        }
        .padding(.vertical, 4)
    }

    private func search() async {
        let kw = keyword.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !kw.isEmpty else { return }
        searching = true
        errorText = ""
        defer { searching = false }
        do {
            results = try await app.bili.searchUps(keyword: kw)
            if results.isEmpty { errorText = "没有找到匹配的 UP 主" }
        } catch {
            errorText = error.localizedDescription
        }
    }

    /// 拉取关注列表后进入勾选页（不直接导入）。
    private func loadFollowingsForPick() async {
        let mid = SessionStore.shared.dedeUserId
        guard !mid.isEmpty else {
            errorText = "请先登录 B 站账号"
            return
        }
        importing = true
        errorText = ""
        defer { importing = false }
        do {
            var pn = 1
            var all: [SubUp] = []
            while pn <= 6 {
                let list = try await app.bili.followings(mid: mid, pn: pn)
                if list.isEmpty { break }
                all.append(contentsOf: list)
                if list.count < 50 { break }
                pn += 1
            }
            if all.isEmpty {
                errorText = "没有取到关注列表"
                return
            }
            pending = all
            showPick = true
        } catch {
            errorText = "拉取关注列表失败：\(error.localizedDescription)"
        }
    }

    @State private var pending: [SubUp] = []
}

// MARK: - 推荐（发现）

struct DiscoverSheet: View {
    let onPlay: (Video) -> Void
    @EnvironmentObject private var app: AppModel
    @Environment(\.palette) private var C
    @Environment(\.dismiss) private var dismiss

    @State private var videos: [Video] = []
    @State private var loading = false

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(spacing: 12) {
                    if loading && videos.isEmpty {
                        ProgressView().padding(.top, 40)
                    }
                    ForEach(videos) { v in
                        VideoRow(video: v) {
                            dismiss()
                            onPlay(v)
                        }
                    }
                }
                .padding(16)
            }
            .navigationTitle("推荐")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .confirmationAction) {
                    Button("完成") { dismiss() }
                }
            }
            .task { await load() }
            .refreshable { await load() }
        }
    }

    private func load() async {
        loading = true
        defer { loading = false }
        videos = await app.bili.recommendFeed(ps: 20, freshIdx: Int.random(in: 1...20))
    }
}
