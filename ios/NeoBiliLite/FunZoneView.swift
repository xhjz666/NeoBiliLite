import SwiftUI

struct WeeklyItem: Identifiable {
    let number: Int
    let subject: String
    var id: Int { number }
}

struct FunZoneView: View {
    let onPlay: (Video) -> Void

    @EnvironmentObject private var app: AppModel
    @Environment(\.palette) private var C

    @State private var tab = 0
    @State private var popular: [Video] = []
    @State private var weeklyList: [WeeklyItem] = []
    @State private var selectedWeek: Int = 0
    @State private var weeklyVideos: [Video] = []
    @State private var loading = false
    @State private var loadingWeekly = false
    @State private var errorText = ""

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 14) {
                VStack(alignment: .leading, spacing: 4) {
                    Text("娱乐")
                        .font(.system(size: 24, weight: .bold))
                        .foregroundStyle(C.t1)
                    Text("热门视频与每周必看")
                        .font(.system(size: 11))
                        .foregroundStyle(C.t2)
                }
                .padding(.top, 6)

                Picker("分区", selection: $tab) {
                    Text("热门").tag(0)
                    Text("每周必看").tag(1)
                }
                .pickerStyle(.segmented)

                if tab == 0 {
                    popularSection
                } else {
                    weeklySection
                }

                Color.clear.frame(height: 96)
            }
            .padding(.horizontal, 14)
        }
        .task {
            await loadPopular()
        }
        .task {
            await loadWeeklyList()
        }
    }

    private var popularSection: some View {
        VStack(spacing: 14) {
            if loading && popular.isEmpty {
                ProgressView().padding(.top, 50)
            }
            if !errorText.isEmpty && popular.isEmpty {
                ErrorBanner(text: errorText) {
                    Task { await loadPopular() }
                }
            }
            LazyVStack(spacing: 14) {
                ForEach(Array(popular.enumerated()), id: \.element.id) { idx, v in
                    HStack(alignment: .top, spacing: 8) {
                        Text("\(idx + 1)")
                            .font(.system(size: 15, weight: .bold))
                            .foregroundStyle(idx < 3 ? C.brand : C.t3)
                            .frame(width: 24, alignment: .leading)
                        VideoRow(video: v) {
                            onPlay(v)
                        }
                    }
                }
            }
        }
    }

    private var weeklySection: some View {
        VStack(alignment: .leading, spacing: 12) {
            if !weeklyList.isEmpty {
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 8) {
                        ForEach(weeklyList) { item in
                            Button {
                                selectedWeek = item.number
                                Task { await loadWeekly(number: item.number) }
                            } label: {
                                Text(item.subject)
                                    .font(.system(size: 12, weight: .medium))
                                    .foregroundStyle(selectedWeek == item.number ? C.onBrand : C.t1)
                                    .padding(.horizontal, 12)
                                    .padding(.vertical, 7)
                                    .background(
                                        selectedWeek == item.number ? C.brand : C.soft,
                                        in: Capsule(style: .continuous)
                                    )
                                    .lineLimit(1)
                            }
                            .buttonStyle(.plain)
                        }
                    }
                }
            }
            if loadingWeekly && weeklyVideos.isEmpty {
                ProgressView().padding(.top, 40)
            }
            LazyVStack(spacing: 14) {
                ForEach(weeklyVideos) { v in
                    VideoCard(video: v) {
                        onPlay(v)
                    }
                }
            }
        }
    }

    private func loadPopular() async {
        if loading { return }
        loading = true
        errorText = ""
        let list = await app.bili.popular(pn: 1, ps: 20)
        popular = list
        if list.isEmpty {
            errorText = "热门加载失败，请检查网络后重试"
        }
        loading = false
    }

    private func loadWeeklyList() async {
        let list = await app.bili.weeklyList()
        weeklyList = list.map { WeeklyItem(number: $0.number, subject: $0.subject) }
        if let first = weeklyList.first {
            selectedWeek = first.number
            await loadWeekly(number: first.number)
        }
    }

    private func loadWeekly(number: Int) async {
        loadingWeekly = true
        let list = await app.bili.weeklyOne(number: number)
        if selectedWeek == number {
            weeklyVideos = list
        }
        loadingWeekly = false
    }
}
