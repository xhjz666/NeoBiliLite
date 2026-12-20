import SwiftUI

struct HomeView: View {
    let onPlay: (Video) -> Void
    @EnvironmentObject private var app: AppModel
    @Environment(\.palette) private var C

    @State private var videos: [Video] = []
    @State private var loading = false
    @State private var loadingMore = false
    @State private var errorText = ""
    @State private var freshIdx = 1
    @State private var query = ""
    @State private var searchResults: [Video]?
    @State private var searching = false
    @State private var searchError = ""
    @State private var showAI = false
    @FocusState private var searchFocused: Bool

    var body: some View {
        ScrollView {
            VStack(spacing: 14) {
                header
                if let results = searchResults {
                    searchSection(results)
                } else {
                    feedSection
                }
                Color.clear.frame(height: 96)
            }
            .padding(.horizontal, 14)
            .padding(.top, 8)
        }
        .refreshable {
            await load(refresh: true)
        }
        .task {
            await load(refresh: true)
        }
        .sheet(isPresented: $showAI) {
            AIAssistantView(video: nil, bvid: nil, cid: nil, autoSummary: false)
                .environmentObject(app)
        }
    }

    private var header: some View {
        VStack(spacing: 12) {
            HStack(spacing: 10) {
                VStack(alignment: .leading, spacing: 2) {
                    Text("NeoBiliLite")
                        .font(.system(size: 24, weight: .bold))
                        .foregroundStyle(C.t1)
                    Text(app.guest || app.loggedIn ? "发现值得看的内容" : "请先登录")
                        .font(.system(size: 11))
                        .foregroundStyle(C.t2)
                }
                Spacer()
                Button {
                    if app.guest && !app.loggedIn {
                        app.showToast("AI 功能需要登录 B 站账号")
                    } else {
                        showAI = true
                    }
                } label: {
                    HStack(spacing: 6) {
                        Image(systemName: "sparkles")
                            .font(.system(size: 14, weight: .semibold))
                        Text("AI 助手")
                            .font(.system(size: 13, weight: .semibold))
                    }
                    .foregroundStyle(C.onBrand)
                    .padding(.horizontal, 12)
                    .padding(.vertical, 8)
                    .background(C.brand, in: Capsule(style: .continuous))
                }
                .buttonStyle(.plain)
            }

            HStack(spacing: 8) {
                Image(systemName: "magnifyingglass")
                    .foregroundStyle(C.t2)
                TextField("搜索视频或输入 BV 号", text: $query)
                    .font(.system(size: 14))
                    .foregroundStyle(C.t1)
                    .focused($searchFocused)
                    .submitLabel(.search)
                    .autocapitalization(.none)
                    .disableAutocorrection(true)
                    .onSubmit {
                        Task { await doSearch() }
                    }
                if !query.isEmpty {
                    Button {
                        query = ""
                        searchResults = nil
                        searchError = ""
                    } label: {
                        Image(systemName: "xmark.circle.fill")
                            .foregroundStyle(C.t3.opacity(0.6))
                    }
                    .buttonStyle(.plain)
                }
                Button {
                    Task { await doSearch() }
                } label: {
                    Text("搜索")
                        .font(.system(size: 13, weight: .semibold))
                        .foregroundStyle(C.brand)
                }
                .buttonStyle(.plain)
            }
            .padding(.horizontal, 14)
            .padding(.vertical, 11)
            .background(C.card.opacity(0.92), in: Capsule(style: .continuous))
            .overlay(Capsule(style: .continuous).strokeBorder(C.line.opacity(0.7), lineWidth: 0.8))
        }
    }

    private var feedSection: some View {
        VStack(spacing: 14) {
            if !errorText.isEmpty && videos.isEmpty {
                ErrorBanner(text: errorText) {
                    Task { await load(refresh: true) }
                }
            }
            if loading && videos.isEmpty {
                ProgressView()
                    .padding(.top, 60)
            }
            LazyVStack(spacing: 18) {
                ForEach(videos) { video in
                    VideoCard(video: video) {
                        onPlay(video)
                    }
                    .onAppear {
                        if video.id == videos.last?.id {
                            Task { await loadMore() }
                        }
                    }
                }
            }
            if loadingMore {
                ProgressView().padding(.vertical, 10)
            }
            if videos.isEmpty && !loading && errorText.isEmpty {
                Text("暂时没有推荐内容，下拉刷新试试")
                    .font(.system(size: 13))
                    .foregroundStyle(C.t2)
                    .padding(.top, 40)
            }
        }
    }

    private func searchSection(_ results: [Video]) -> some View {
        VStack(alignment: .leading, spacing: 12) {
            HStack {
                Text("搜索结果")
                    .font(.system(size: 14, weight: .semibold))
                    .foregroundStyle(C.t1)
                Spacer()
                Button("返回推荐") {
                    query = ""
                    searchResults = nil
                    searchError = ""
                }
                .font(.system(size: 12, weight: .medium))
                .foregroundStyle(C.brand)
            }
            if searching {
                ProgressView().padding(.top, 40)
            }
            if !searchError.isEmpty {
                Text(searchError)
                    .font(.system(size: 12))
                    .foregroundStyle(C.t2)
                    .padding(.top, 12)
            }
            LazyVStack(spacing: 14) {
                ForEach(results) { video in
                    VideoRow(video: video) {
                        onPlay(video)
                    }
                }
            }
        }
    }

    private func doSearch() async {
        let kw = query.trimmingCharacters(in: .whitespacesAndNewlines)
        if kw.isEmpty {
            searchResults = nil
            return
        }
        searchFocused = false
        searching = true
        searchError = ""
        let bv = extractBvid(kw)
        do {
            if !bv.isEmpty && kw.count <= 48 {
                let res = try await app.bili.videoView(bvid: bv)
                searchResults = [res.video]
            } else {
                searchResults = try await app.bili.searchVideo(keyword: kw)
            }
            if searchResults?.isEmpty == true {
                searchError = "没有找到相关视频，换个关键词试试"
            }
        } catch {
            searchError = error.localizedDescription
            searchResults = []
        }
        searching = false
    }

    private func load(refresh: Bool) async {
        if loading { return }
        loading = true
        errorText = ""
        if refresh { freshIdx = Int.random(in: 1...50) }
        let list = await app.bili.recommendFeed(ps: 12, freshIdx: freshIdx)
        if refresh {
            videos = list
        } else {
            let existing = Set(videos.map { $0.bvid })
            videos += list.filter { !existing.contains($0.bvid) }
        }
        if list.isEmpty && videos.isEmpty {
            errorText = "推荐加载失败，请检查网络后重试"
        }
        loading = false
    }

    private func loadMore() async {
        if loadingMore || loading { return }
        loadingMore = true
        freshIdx += 1
        let list = await app.bili.recommendFeed(ps: 12, freshIdx: freshIdx)
        let existing = Set(videos.map { $0.bvid })
        videos += list.filter { !existing.contains($0.bvid) }
        loadingMore = false
    }
}
