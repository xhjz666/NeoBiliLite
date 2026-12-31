import SwiftUI
import UIKit
import AVFoundation

final class PlayerLayerView: UIView {
    override class var layerClass: AnyClass { AVPlayerLayer.self }
    var playerLayer: AVPlayerLayer { layer as! AVPlayerLayer }
}

struct PlayerSurface: UIViewRepresentable {
    let player: AVPlayer

    func makeUIView(context: Context) -> PlayerLayerView {
        let v = PlayerLayerView()
        v.backgroundColor = .black
        v.playerLayer.player = player
        v.playerLayer.videoGravity = .resizeAspect
        return v
    }

    func updateUIView(_ uiView: PlayerLayerView, context: Context) {
        if uiView.playerLayer.player !== player {
            uiView.playerLayer.player = player
        }
    }
}

@MainActor
final class PlayerEngine: ObservableObject {
    @Published var player: AVPlayer?
    @Published var asset: AVAsset?
    @Published var currentTime: Double = 0
    @Published var duration: Double = 0
    @Published var isPlaying: Bool = false
    @Published var loading: Bool = false
    @Published var errorText: String = ""
    @Published var stream: StreamInfo?

    private var timeObserver: Any?
    private var failObserver: NSObjectProtocol?
    private var endObserver: NSObjectProtocol?
    private var loadToken = UUID()
    private var onProgress: ((Double, Double) -> Void)?
    private var playbackRate: Float = 1.0

    private func headers() -> [String: String] {
        var h: [String: String] = [
            "Referer": "https://www.bilibili.com/",
            "Origin": "https://www.bilibili.com",
            "User-Agent": BiliApi.ua
        ]
        let ck = SessionStore.shared.biliCookie
        if !ck.isEmpty { h["Cookie"] = ck }
        return h
    }

    private func configureAudio() {
        do {
            let session = AVAudioSession.sharedInstance()
            try session.setCategory(.playback, mode: .moviePlayback, options: [])
            try session.setActive(true)
        } catch {
            // 音频会话配置失败不阻塞播放
        }
    }

    private func buildAsset(_ spec: String) async throws -> AVAsset {
        if spec.hasPrefix("dash:") {
            let rest = String(spec.dropFirst(5))
            let parts = rest.split(separator: "|", maxSplits: 1).map(String.init)
            guard let first = parts.first, let vURL = URL(string: first) else {
                throw AppError("播放地址无效")
            }
            let options: [String: Any] = ["AVURLAssetHTTPHeaderFieldsKey": headers()]
            let vAsset = AVURLAsset(url: vURL, options: options)
            guard parts.count > 1, let aURL = URL(string: parts[1]) else {
                return vAsset
            }
            // v3.6.2：DASH 分离音视频只在 durl 不可用时才走；合成失败一律退回纯视频轨，
            // 绝不让「合成失败」变成黑屏。
            let aAsset = AVURLAsset(url: aURL, options: options)
            guard let vTracks = try? await vAsset.loadTracks(withMediaType: .video),
                  let aTracks = try? await aAsset.loadTracks(withMediaType: .audio),
                  let vTrack = vTracks.first, let aTrack = aTracks.first,
                  let vDur = try? await vAsset.load(.duration),
                  let aDur = try? await aAsset.load(.duration),
                  vDur.isValid, !vDur.isIndefinite, CMTimeGetSeconds(vDur) > 0
            else {
                return vAsset
            }
            let comp = AVMutableComposition()
            guard let cv = comp.addMutableTrack(withMediaType: .video, preferredTrackID: kCMPersistentTrackID_Invalid),
                  let ca = comp.addMutableTrack(withMediaType: .audio, preferredTrackID: kCMPersistentTrackID_Invalid)
            else {
                return vAsset
            }
            do {
                try cv.insertTimeRange(CMTimeRange(start: .zero, duration: vDur), of: vTrack, at: .zero)
                let ad = (aDur.isValid && !aDur.isIndefinite && CMTimeCompare(aDur, vDur) <= 0) ? aDur : vDur
                try ca.insertTimeRange(CMTimeRange(start: .zero, duration: ad), of: aTrack, at: .zero)
                return comp
            } catch {
                return vAsset
            }
        }
        guard let url = URL(string: spec) else { throw AppError("播放地址无效") }
        let options: [String: Any] = ["AVURLAssetHTTPHeaderFieldsKey": headers()]
        return AVURLAsset(url: url, options: options)
    }

    private func waitReady(_ item: AVPlayerItem) async -> Bool {
        for _ in 0..<80 {
            if item.status == .readyToPlay { return true }
            if item.status == .failed { return false }
            try? await Task.sleep(nanoseconds: 150_000_000)
        }
        return item.status == .readyToPlay
    }

    private func detachObservers() {
        if let obs = timeObserver, let p = player {
            p.removeTimeObserver(obs)
        }
        timeObserver = nil
        if let f = failObserver {
            NotificationCenter.default.removeObserver(f)
            failObserver = nil
        }
        if let e = endObserver {
            NotificationCenter.default.removeObserver(e)
            endObserver = nil
        }
    }

    private func attach(_ p: AVPlayer) {
        let interval = CMTime(seconds: 0.4, preferredTimescale: 600)
        timeObserver = p.addPeriodicTimeObserver(forInterval: interval, queue: .main) { [weak self] t in
            let sec = CMTimeGetSeconds(t)
            var dur: Double = 0
            if let item = p.currentItem {
                let d = item.duration
                if d.isValid && !d.isIndefinite {
                    let ds = CMTimeGetSeconds(d)
                    if ds.isFinite { dur = ds }
                }
            }
            Task { @MainActor [weak self] in
                guard let self = self else { return }
                if sec.isFinite && sec >= 0 {
                    self.currentTime = sec
                    if dur > 0 { self.duration = dur }
                    self.onProgress?(sec, self.duration)
                }
            }
        }
        if let item = p.currentItem {
            failObserver = NotificationCenter.default.addObserver(
                forName: .AVPlayerItemFailedToPlayToEndTime, object: item, queue: .main
            ) { [weak self] _ in
                Task { @MainActor [weak self] in
                    self?.errorText = "播放中断，请检查网络后重试"
                }
            }
            endObserver = NotificationCenter.default.addObserver(
                forName: .AVPlayerItemDidPlayToEndTime, object: item, queue: .main
            ) { [weak self] _ in
                Task { @MainActor [weak self] in
                    self?.isPlaying = false
                }
            }
        }
    }

    func load(
        bili: BiliApi,
        bvid: String,
        cid: Int64,
        qn: Int,
        startAt: Double,
        onProgress: @escaping (Double, Double) -> Void
    ) async {
        let token = UUID()
        loadToken = token
        loading = true
        errorText = ""
        self.onProgress = onProgress
        do {
            let info = try await bili.playStream(bvid: bvid, cid: cid, qn: qn)
            if loadToken != token { return }
            stream = info
            var specs: [String] = []
            if !info.videoUrl.isEmpty {
                specs.append(info.audioUrl.isEmpty ? info.videoUrl : "dash:\(info.videoUrl)|\(info.audioUrl)")
            }
            for b in info.backups where !specs.contains(b) {
                specs.append(b)
            }
            if specs.isEmpty { throw AppError("没有可用的播放地址，请稍后重试") }
            var lastErr = "播放失败，请稍后重试"
            for spec in specs {
                if loadToken != token { return }
                do {
                    let asset = try await buildAsset(spec)
                    if loadToken != token { return }
                    let item = AVPlayerItem(asset: asset)
                    let p = AVPlayer(playerItem: item)
                    p.automaticallyWaitsToMinimizeStalling = true
                    let ready = await waitReady(item)
                    if loadToken != token { return }
                    if !ready {
                        lastErr = "播放源加载失败，已尝试切换线路"
                        p.replaceCurrentItem(with: nil)
                        continue
                    }
                    configureAudio()
                    detachObservers()
                    self.asset = asset
                    self.player = p
                    let dur = (try? await asset.load(.duration)).map { CMTimeGetSeconds($0) } ?? 0
                    self.duration = (dur.isFinite && dur > 0) ? dur : 0
                    attach(p)
                    if startAt > 1 {
                        let target = CMTime(seconds: startAt, preferredTimescale: 600)
                        p.seek(to: target, toleranceBefore: .zero, toleranceAfter: .zero) { _ in }
                    }
                    p.playImmediately(atRate: playbackRate)
                    self.isPlaying = true
                    self.currentTime = startAt > 1 ? startAt : 0
                    self.loading = false
                    return
                } catch {
                    lastErr = error.localizedDescription
                }
            }
            self.loading = false
            self.errorText = lastErr
        } catch {
            if loadToken != token { return }
            self.loading = false
            self.errorText = error.localizedDescription
        }
    }

    func togglePlay() {
        guard let p = player else { return }
        if p.rate == 0 {
            if duration > 0 && currentTime >= duration - 0.5 {
                p.seek(to: .zero) { _ in }
                currentTime = 0
            }
            p.playImmediately(atRate: playbackRate)
            isPlaying = true
        } else {
            p.pause()
            isPlaying = false
        }
    }

    func seek(_ t: Double) {
        guard let p = player else { return }
        let upper = duration > 0 ? duration : t
        let clamped = max(0, min(t, upper))
        p.seek(to: CMTime(seconds: clamped, preferredTimescale: 600), toleranceBefore: .zero, toleranceAfter: .zero) { _ in }
        currentTime = clamped
    }

    func setRate(_ r: Float) {
        playbackRate = r
        if isPlaying {
            player?.rate = r
        }
    }

    func teardown() {
        loadToken = UUID()
        detachObservers()
        player?.pause()
        player?.replaceCurrentItem(with: nil)
        player = nil
        isPlaying = false
    }
}

struct AISheetMode: Identifiable {
    let id = UUID()
    let autoSummary: Bool
}

struct FlyingDanmaku: Identifiable {
    let id = UUID()
    let text: String
    let color: Color
    let lane: Int
    let born: Date
    /// 0=滚动 1=顶部固定 2=底部固定
    let kind: Int
}

struct DanmakuOverlay: View {
    let items: [DanmakuItem]
    let currentTime: Double
    let config: DanmakuConfig
    @State private var flying: [FlyingDanmaku] = []
    @State private var index = 0
    @State private var lastTime: Double = 0
    var body: some View {
        GeometryReader { geo in
            // v3.7.0: 单行高度跟画布高度走（与 DanmakuText 内同一条公式）
            let laneHeight = (geo.size.height > 0 ? geo.size.height * 0.023 : 15)
                * CGFloat(config.fontScale) * CGFloat(config.lineHeight)
            TimelineView(.animation) { ctx in
                ZStack(alignment: .topLeading) {
                    ForEach(flying) { f in
                        let elapsed = ctx.date.timeIntervalSince(f.born)
                        if f.kind == 0 {
                            let total = max(1.0, config.scrollDuration)
                            let progress = min(1.0, max(0.0, elapsed / total))
                            let x = geo.size.width - CGFloat(progress) * (geo.size.width + 340)
                            DanmakuText(text: f.text, color: f.color, config: config, canvasHeight: geo.size.height)
                                .offset(x: x, y: CGFloat(f.lane) * laneHeight + 46)
                                .opacity(progress >= 1.0 ? 0 : 1)
                        } else {
                            let total = max(1.0, config.staticDuration)
                            let fade = 0.12
                            let a: Double = {
                                if elapsed < fade { return max(0, elapsed / fade) }
                                if elapsed > total - fade { return max(0, (total - elapsed) / fade) }
                                return 1
                            }()
                            DanmakuText(text: f.text, color: f.color, config: config, canvasHeight: geo.size.height)
                                .frame(width: geo.size.width, alignment: .center)
                                .offset(y: f.kind == 1
                                        ? CGFloat(f.lane) * laneHeight + 46
                                        : geo.size.height - CGFloat(f.lane + 1) * laneHeight - 46)
                                .opacity(elapsed >= total ? 0 : a)
                        }
                    }
                }
                .frame(width: geo.size.width, height: geo.size.height, alignment: .topLeading)
            }
        }
        .clipped()
        .allowsHitTesting(false)
        .onAppear {
            index = firstIndex(after: currentTime)
            lastTime = currentTime
        }
        .onChange(of: currentTime) { t in
            if t + 1.0 < lastTime {
                index = firstIndex(after: t)
                flying.removeAll()
            }
            lastTime = t
            let lanes = max(1, min(32, Int(geoLanes())))
            while index < items.count && items[index].time <= t {
                let item = items[index]
                index += 1
                if t - item.time > 1.5 { continue }
                guard shouldShow(item) else { continue }
                let mode = effectiveMode(item.mode)
                let kind: Int
                switch mode {
                case 4: kind = 2
                case 5: kind = 1
                default: kind = 0
                }
                let lane = kind == 0 ? Int.random(in: 0..<lanes) : Int.random(in: 0..<max(1, lanes / 2))
                let f = FlyingDanmaku(
                    text: item.text,
                    color: Color(hex: item.color),
                    lane: lane,
                    born: Date(),
                    kind: kind
                )
                flying.append(f)
                let fid = f.id
                let life = (kind == 0 ? config.scrollDuration : config.staticDuration) + 0.3
                DispatchQueue.main.asyncAfter(deadline: .now() + life) {
                    flying.removeAll { $0.id == fid }
                }
            }
            let cap = config.massiveMode ? 120 : 60
            if flying.count > cap {
                flying.removeFirst(flying.count - cap)
            }
        }
    }

    /// 依据显示区域估算可用行数（用固定参考高度，避免在 body 里读 GeometryProxy）。
    private func geoLanes() -> CGFloat {
        let refHeight: CGFloat = 420
        // v3.7.0: 与 body 里同一条字号基准（高度 × 2.3%）
        let base = refHeight * 0.023
        let lh = max(1, base * CGFloat(config.fontScale) * CGFloat(config.lineHeight))
        return max(1, refHeight * CGFloat(config.showArea) / lh)
    }

    private func shouldShow(_ d: DanmakuItem) -> Bool {
        let mode = d.mode
        if mode == 7 || mode == 8 || mode == 9 { return !config.blockTypes.contains(7) }
        if mode == 4 { return !config.blockTypes.contains(4) }
        if mode == 5 { return !config.blockTypes.contains(5) }
        if config.blockTypes.contains(2) { return false }
        if config.blockTypes.contains(6) && d.color != 0 && d.color != 0xFFFFFF { return false }
        return !d.text.trimmingCharacters(in: .whitespaces).isEmpty
    }

    private func effectiveMode(_ mode: Int) -> Int {
        if config.static2Scroll && (mode == 4 || mode == 5) { return 1 }
        return mode
    }

    private func firstIndex(after t: Double) -> Int {
        var lo = 0
        var hi = items.count
        while lo < hi {
            let mid = (lo + hi) / 2
            if items[mid].time < t { lo = mid + 1 } else { hi = mid }
        }
        return lo
    }
}

struct PlaylistSheet: View {
    let videos: [Video]
    let currentBvid: String
    let onPick: (Video) -> Void
    @Environment(\.palette) private var C
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        NavigationStack {
            ScrollView {
                LazyVStack(spacing: 14) {
                    ForEach(Array(videos.enumerated()), id: \.offset) { idx, v in
                        HStack(spacing: 8) {
                            Text("\(idx + 1)")
                                .font(.system(size: 12, weight: .semibold))
                                .foregroundStyle(v.bvid == currentBvid ? C.brand : C.t3)
                                .frame(width: 22, alignment: .leading)
                            VideoRow(video: v) { onPick(v) }
                        }
                        .padding(.horizontal, 14)
                    }
                    Color.clear.frame(height: 20)
                }
                .padding(.top, 8)
            }
            .background(C.bg.ignoresSafeArea())
            .navigationTitle("播放列表")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .navigationBarTrailing) {
                    Button("关闭") { dismiss() }
                        .foregroundStyle(C.brand)
                }
            }
        }
    }
}

struct PlayerView: View {
    let video: Video
    var initialSec: Double = 0

    @EnvironmentObject private var app: AppModel
    @Environment(\.palette) private var C
    @Environment(\.dismiss) private var dismiss

    @StateObject private var engine = PlayerEngine()
    @State private var activeVideo: Video
    @State private var pages: [PlayPage] = []
    @State private var cid: Int64 = 0
    @State private var selectedQn: Int = 64
    @State private var stream: StreamInfo?
    @State private var showControls = true
    @State private var aiSheet: AISheetMode?
    @State private var showPlaylist = false
    @State private var playlist: [Video] = []
    @State private var danmakuOn = true
    @State private var danmaku: [DanmakuItem] = []
    @State private var dmConfig = DanmakuConfigStore.load()
    @State private var showDmSettings = false
    @State private var showComments = false
    @State private var seeking = false
    @State private var seekValue: Double = 0
    @State private var toast: String?

    init(video: Video, initialSec: Double = 0) {
        self.video = video
        self.initialSec = initialSec
        _activeVideo = State(initialValue: video)
    }

    var body: some View {
        ZStack {
            Color.black.ignoresSafeArea()

            if let p = engine.player {
                PlayerSurface(player: p)
                    .ignoresSafeArea()
                    .onTapGesture {
                        withAnimation(.easeInOut(duration: 0.2)) {
                            showControls.toggle()
                        }
                    }
                if danmakuOn && !danmaku.isEmpty {
                    DanmakuOverlay(items: danmaku, currentTime: engine.currentTime, config: dmConfig)
                        .ignoresSafeArea()
                        .allowsHitTesting(false)
                }
            }

            if engine.loading {
                VStack(spacing: 10) {
                    ProgressView().tint(.white)
                    Text("正在获取播放地址…")
                        .font(.system(size: 12))
                        .foregroundStyle(.white.opacity(0.85))
                }
            }

            if !engine.errorText.isEmpty {
                VStack(spacing: 12) {
                    Image(systemName: "exclamationmark.triangle.fill")
                        .font(.system(size: 30))
                        .foregroundStyle(C.brand)
                    Text(engine.errorText)
                        .font(.system(size: 13))
                        .foregroundStyle(.white)
                        .multilineTextAlignment(.center)
                        .padding(.horizontal, 30)
                    Button("重试") {
                        let resume = engine.currentTime
                        Task { await loadStream(start: resume) }
                    }
                    .font(.system(size: 14, weight: .semibold))
                    .foregroundStyle(.white)
                    .padding(.horizontal, 22)
                    .padding(.vertical, 9)
                    .background(C.brand, in: Capsule())
                }
            }

            controlsOverlay

            if let t = toast {
                VStack {
                    ToastView(text: t).padding(.top, 64)
                    Spacer()
                }
            }
        }
        .statusBarHidden(true)
        .persistentSystemOverlays(.hidden)
        .task {
            await start(video: activeVideo, startSec: initialSec)
        }
        .onDisappear {
            engine.teardown()
        }
        .sheet(item: $aiSheet) { mode in
            AIAssistantView(
                video: activeVideo,
                bvid: activeVideo.bvid,
                cid: cid,
                autoSummary: mode.autoSummary
            )
            .environmentObject(app)
        }
        .sheet(isPresented: $showComments) {
            CommentsSheet(aid: activeVideo.id, upMid: activeVideo.upId)
                .environmentObject(app)
        }
        .sheet(isPresented: $showDmSettings) {
            DanmakuSettingsSheet(initial: dmConfig) { cfg in
                dmConfig = cfg
            }
            .environmentObject(app)
        }
        .sheet(isPresented: $showPlaylist) {
            PlaylistSheet(videos: playlist, currentBvid: activeVideo.bvid) { picked in
                showPlaylist = false
                switchVideo(picked)
            }
            .environmentObject(app)
        }
    }

    private var controlsOverlay: some View {
        VStack(spacing: 0) {
            HStack(spacing: 8) {
                Button {
                    engine.teardown()
                    dismiss()
                } label: {
                    Image(systemName: "chevron.left")
                        .font(.system(size: 17, weight: .semibold))
                        .foregroundStyle(.white)
                        .frame(width: 36, height: 36)
                        .background(Color.black.opacity(0.35), in: Circle())
                }
                .buttonStyle(.plain)
                Text(activeVideo.title)
                    .font(.system(size: 14, weight: .semibold))
                    .foregroundStyle(.white)
                    .lineLimit(1)
                Spacer(minLength: 4)
                Button {
                    aiSheet = AISheetMode(autoSummary: true)
                } label: {
                    HStack(spacing: 4) {
                        Image(systemName: "sparkles")
                            .font(.system(size: 12, weight: .semibold))
                        Text("AI 总结")
                            .font(.system(size: 12, weight: .semibold))
                    }
                    .foregroundStyle(.white)
                    .padding(.horizontal, 10)
                    .padding(.vertical, 7)
                    .background(Color.black.opacity(0.35), in: Capsule())
                }
                .buttonStyle(.plain)
                if let s = stream, !s.acceptQuality.isEmpty {
                    qualityMenu(s)
                }
            }
            .padding(.horizontal, 12)
            .padding(.top, 12)

            Spacer()

            Button {
                engine.togglePlay()
            } label: {
                Image(systemName: engine.isPlaying ? "pause.circle.fill" : "play.circle.fill")
                    .font(.system(size: 54))
                    .foregroundStyle(.white.opacity(0.92))
                    .shadow(color: .black.opacity(0.45), radius: 8)
            }
            .buttonStyle(.plain)

            Spacer()

            VStack(spacing: 8) {
                HStack(spacing: 8) {
                    Text(formatDuration(Int(seeking ? seekValue : engine.currentTime)))
                        .font(.system(size: 11))
                        .foregroundStyle(.white)
                        .monospacedDigit()
                        .frame(width: 46, alignment: .leading)
                    Slider(
                        value: Binding(
                            get: { seeking ? seekValue : engine.currentTime },
                            set: { v in
                                seekValue = v
                                seeking = true
                            }
                        ),
                        in: 0...max(engine.duration, 0.1),
                        onEditingChanged: { editing in
                            if editing {
                                seekValue = engine.currentTime
                            } else {
                                engine.seek(seekValue)
                                seeking = false
                            }
                        }
                    )
                    .tint(C.brand)
                    Text(formatDuration(Int(engine.duration)))
                        .font(.system(size: 11))
                        .foregroundStyle(.white)
                        .monospacedDigit()
                        .frame(width: 46, alignment: .trailing)
                }
                HStack(spacing: 16) {
                    iconButton(engine.isPlaying ? "pause.fill" : "play.fill") {
                        engine.togglePlay()
                    }
                    iconButton(danmakuOn ? "text.bubble.fill" : "text.bubble") {
                        danmakuOn.toggle()
                    }
                    iconButton("slider.horizontal.3") {
                        showDmSettings = true
                    }
                    iconButton("bubble.left.and.bubble.right") {
                        showComments = true
                    }
                    iconButton("camera.fill") {
                        takeShot()
                    }
                    if pages.count > 1 {
                        pageMenu
                    }
                    if !playlist.isEmpty {
                        iconButton("list.bullet") {
                            showPlaylist = true
                        }
                    }
                    speedMenu
                    Spacer(minLength: 0)
                    Text(activeVideo.upName)
                        .font(.system(size: 11))
                        .foregroundStyle(.white.opacity(0.72))
                        .lineLimit(1)
                }
            }
            .padding(.horizontal, 14)
            .padding(.top, 28)
            .padding(.bottom, 14)
            .background(
                LinearGradient(
                    colors: [Color.clear, Color.black.opacity(0.75)],
                    startPoint: .top,
                    endPoint: .bottom
                )
            )
        }
        .opacity(showControls ? 1 : 0)
        .allowsHitTesting(showControls)
    }

    private func iconButton(_ name: String, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Image(systemName: name)
                .font(.system(size: 15, weight: .semibold))
                .foregroundStyle(.white)
                .frame(width: 34, height: 34)
                .background(Color.white.opacity(0.14), in: Circle())
        }
        .buttonStyle(.plain)
    }

    private func qualityMenu(_ s: StreamInfo) -> some View {
        Menu {
            ForEach(0..<s.acceptQuality.count, id: \.self) { i in
                let q = s.acceptQuality[i]
                let title = i < s.acceptDesc.count ? s.acceptDesc[i] : "清晰度 \(q)"
                Button {
                    selectedQn = q
                    let resume = engine.currentTime
                    Task { await loadStream(start: resume) }
                } label: {
                    Text(q == selectedQn ? "✓ \(title)" : title)
                }
            }
        } label: {
            HStack(spacing: 3) {
                Text(currentQualityLabel)
                    .font(.system(size: 12, weight: .semibold))
                    .foregroundStyle(.white)
                Image(systemName: "chevron.down")
                    .font(.system(size: 9, weight: .bold))
                    .foregroundStyle(.white)
            }
            .padding(.horizontal, 9)
            .padding(.vertical, 7)
            .background(Color.black.opacity(0.35), in: Capsule())
        }
    }

    private var currentQualityLabel: String {
        guard let s = stream, let idx = s.acceptQuality.firstIndex(of: selectedQn), idx < s.acceptDesc.count else {
            return "清晰度"
        }
        return s.acceptDesc[idx]
    }

    private var pageMenu: some View {
        Menu {
            ForEach(pages) { p in
                Button((p.cid == cid ? "✓ " : "") + p.displayName) {
                    switchPage(p)
                }
            }
        } label: {
            Image(systemName: "rectangle.stack.fill")
                .font(.system(size: 14, weight: .semibold))
                .foregroundStyle(.white)
                .frame(width: 34, height: 34)
                .background(Color.white.opacity(0.14), in: Circle())
        }
    }

    private var speedMenu: some View {
        Menu {
            ForEach([0.75, 1.0, 1.25, 1.5, 2.0] as [Double], id: \.self) { r in
                Button("\(String(format: "%.2g", r))x") {
                    engine.setRate(Float(r))
                }
            }
        } label: {
            Text("倍速")
                .font(.system(size: 11, weight: .semibold))
                .foregroundStyle(.white)
                .frame(width: 36, height: 34)
                .background(Color.white.opacity(0.14), in: Circle())
        }
    }

    private func showToast(_ text: String) {
        toast = text
        Task {
            try? await Task.sleep(nanoseconds: 1_800_000_000)
            if toast == text { toast = nil }
        }
    }

    private func start(video: Video, startSec: Double) async {
        pages = []
        cid = video.cid
        if cid == 0 {
            if let res = try? await app.bili.videoView(bvid: video.bvid) {
                pages = res.pages
                cid = res.pages.first?.cid ?? res.video.cid
            }
        } else if let list = try? await app.bili.pagelist(bvid: video.bvid) {
            pages = list
        }
        var begin = startSec
        if begin <= 0, let rec = WatchStore.get(video.bvid) {
            if let p = pages.first(where: { $0.cid == rec.cid }) {
                cid = p.cid
            }
            if rec.cid == 0 || rec.cid == cid || pages.isEmpty {
                begin = rec.secs
            }
        }
        if cid == 0 { cid = video.cid }
        await loadStream(start: begin)
        Task { await loadDanmaku() }
        Task {
            // v3.6.2：连播列表优先用本地订阅库里同一 UP 主的视频（学习场景），
            // 没有订阅记录时才退回「相关推荐」，避免一点进去全是推荐。
            let sameUp = SubscriptionStore.loadVideos()
                .filter { $0.upId == activeVideo.upId && $0.bvid != activeVideo.bvid }
                .sorted { $0.pubdate > $1.pubdate }
            if !sameUp.isEmpty {
                playlist = Array(sameUp.prefix(40))
            } else {
                let rel = await app.bili.related(bvid: activeVideo.bvid)
                playlist = rel.filter { $0.bvid != activeVideo.bvid }
            }
        }
    }

    private func loadStream(start: Double) async {
        let bvid = activeVideo.bvid
        let title = activeVideo.title
        let pic = activeVideo.pic
        let useCid = cid
        await engine.load(bili: app.bili, bvid: bvid, cid: useCid, qn: selectedQn, startAt: start) { secs, dur in
            WatchStore.record(bvid: bvid, cid: useCid, secs: secs, duration: dur, title: title, pic: pic)
        }
        stream = engine.stream
    }

    private func loadDanmaku() async {
        let c = cid
        guard c > 0 else { return }
        let list = await app.bili.danmaku(cid: c)
        if c == cid { danmaku = list }
    }

    private func switchPage(_ page: PlayPage) {
        cid = page.cid
        danmaku = []
        Task {
            await loadStream(start: 0)
            await loadDanmaku()
        }
    }

    private func switchVideo(_ v: Video) {
        activeVideo = v
        danmaku = []
        playlist = []
        Task {
            await start(video: v, startSec: 0)
        }
    }

    private func takeShot() {
        guard let asset = engine.asset else {
            showToast("当前没有可截图的画面")
            return
        }
        let generator = AVAssetImageGenerator(asset: asset)
        generator.appliesPreferredTrackTransform = true
        generator.requestedTimeToleranceBefore = .zero
        generator.requestedTimeToleranceAfter = .zero
        let t = CMTime(seconds: max(0, engine.currentTime), preferredTimescale: 600)
        do {
            let cg = try generator.copyCGImage(at: t, actualTime: nil)
            let image = UIImage(cgImage: cg)
            ShotStore.add(image: image, title: activeVideo.title, bvid: activeVideo.bvid, secs: engine.currentTime)
            showToast("已截图，可在「截图」分栏查看")
        } catch {
            showToast("截图失败：\(error.localizedDescription)")
        }
    }
}
