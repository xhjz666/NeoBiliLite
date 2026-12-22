import SwiftUI

struct PlaybackRequest: Identifiable {
    let id = UUID()
    let video: Video
    var startSec: Double = 0
}

struct RootView: View {
    @EnvironmentObject private var app: AppModel
    @Environment(\.colorScheme) private var scheme
    @State private var showSplash = true
    @State private var tab = 0
    @State private var playback: PlaybackRequest?

    private let dockItems = [
        GlassDockItem(id: 0, title: "首页", icon: "house.fill"),
        GlassDockItem(id: 1, title: "截图", icon: "photo.on.rectangle.angled"),
        GlassDockItem(id: 2, title: "番茄钟", icon: "timer"),
        GlassDockItem(id: 3, title: "娱乐", icon: "gamecontroller.fill"),
        GlassDockItem(id: 4, title: "BiliLearn", icon: "graduationcap.fill"),
        GlassDockItem(id: 5, title: "我的", icon: "person.fill")
    ]

    var body: some View {
        let palette = app.palette(dark: scheme == .dark)
        ZStack(alignment: .bottom) {
            palette.bg.ignoresSafeArea()
            if showSplash {
                SplashView()
            } else if app.showLogin && !app.loggedIn && !app.guest {
                LoginView()
            } else {
                tabContent
            }
            if let toast = app.toast {
                ToastView(text: toast)
                    .padding(.bottom, 108)
                    .transition(.opacity.combined(with: .move(edge: .bottom)))
                    .zIndex(10)
            }
        }
        .environment(\.palette, palette)
        .preferredColorScheme(app.colorScheme)
        .task {
            if showSplash {
                try? await Task.sleep(nanoseconds: 800_000_000)
                withAnimation(.easeOut(duration: 0.35)) { showSplash = false }
            }
        }
        .task {
            await app.bootstrap()
        }
        .fullScreenCover(item: $playback) { req in
            PlayerView(video: req.video, initialSec: req.startSec)
                .environmentObject(app)
                .environment(\.palette, palette)
        }
    }

    private var tabContent: some View {
        ZStack(alignment: .bottom) {
            Group {
                switch tab {
                case 0:
                    HomeView(onPlay: { video in playback = PlaybackRequest(video: video) }, bili: app.bili)
                case 1:
                    ScreenshotsView(onPlayAt: { video, sec in
                        playback = PlaybackRequest(video: video, startSec: sec)
                    })
                case 2:
                    PomodoroView()
                case 3:
                    FunZoneView(onPlay: { video in playback = PlaybackRequest(video: video) })
                case 4:
                    LearnView(onPlayAt: { video, sec in
                        playback = PlaybackRequest(video: video, startSec: sec)
                    })
                default:
                    ProfileView(
                        onOpenScreenshots: { tab = 1 },
                        onOpenLearn: { tab = 4 },
                        onPlayAt: { video, sec in
                            playback = PlaybackRequest(video: video, startSec: sec)
                        }
                    )
                }
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity)

            GlassDock(items: dockItems, selection: $tab)
                .padding(.horizontal, 12)
                .padding(.bottom, 4)
        }
    }
}
