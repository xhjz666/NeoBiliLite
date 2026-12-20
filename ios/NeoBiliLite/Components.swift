import SwiftUI
import UIKit

struct GlassCard<Content: View>: View {
    @EnvironmentObject private var app: AppModel
    @Environment(\.palette) private var C

    let padding: CGFloat
    let content: Content

    init(padding: CGFloat = 14, @ViewBuilder content: () -> Content) {
        self.padding = padding
        self.content = content()
    }

    var body: some View {
        content
            .padding(padding)
            .background(
                RoundedRectangle(cornerRadius: 22, style: .continuous)
                    .fill(AnyShapeStyle(app.liquidGlass ? AnyShapeStyle(Material.ultraThinMaterial) : AnyShapeStyle(C.card)))
                    .overlay(
                        RoundedRectangle(cornerRadius: 22, style: .continuous)
                            .strokeBorder(
                                LinearGradient(
                                    colors: [Color.white.opacity(0.42), Color.white.opacity(0.04)],
                                    startPoint: .topLeading,
                                    endPoint: .bottomTrailing
                                ),
                                lineWidth: 1
                            )
                    )
                    .shadow(color: Color.black.opacity(0.08), radius: 12, y: 5)
            )
    }
}

struct BrandButton: View {
    let title: String
    var icon: String? = nil
    let action: () -> Void
    @Environment(\.palette) private var C

    var body: some View {
        Button(action: action) {
            HStack(spacing: 6) {
                if let icon = icon {
                    Image(systemName: icon).font(.system(size: 14, weight: .semibold))
                }
                Text(title).font(.system(size: 15, weight: .semibold))
            }
            .foregroundStyle(C.onBrand)
            .frame(maxWidth: .infinity)
            .padding(.vertical, 13)
            .background(C.brand, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
        }
        .buttonStyle(.plain)
    }
}

struct GhostButton: View {
    let title: String
    var icon: String? = nil
    let action: () -> Void
    @Environment(\.palette) private var C

    var body: some View {
        Button(action: action) {
            HStack(spacing: 6) {
                if let icon = icon {
                    Image(systemName: icon).font(.system(size: 13, weight: .semibold))
                }
                Text(title).font(.system(size: 14, weight: .medium))
            }
            .foregroundStyle(C.t1)
            .padding(.horizontal, 14)
            .padding(.vertical, 9)
            .background(C.soft, in: Capsule(style: .continuous))
        }
        .buttonStyle(.plain)
    }
}

struct CoverImage: View {
    let url: URL?
    @Environment(\.palette) private var C

    var body: some View {
        GeometryReader { geo in
            AsyncImage(url: url) { phase in
                if let image = phase.image {
                    image
                        .resizable()
                        .scaledToFill()
                        .frame(width: geo.size.width, height: geo.size.height)
                        .clipped()
                } else {
                    ZStack {
                        C.soft
                        Image(systemName: "play.rectangle.fill")
                            .font(.system(size: 32))
                            .foregroundStyle(C.t3.opacity(0.28))
                    }
                    .frame(width: geo.size.width, height: geo.size.height)
                }
            }
        }
        .aspectRatio(16.0 / 9.0, contentMode: .fit)
    }
}

struct VideoCard: View {
    let video: Video
    let onTap: () -> Void
    @Environment(\.palette) private var C

    var body: some View {
        Button(action: onTap) {
            VStack(alignment: .leading, spacing: 8) {
                ZStack(alignment: .bottomTrailing) {
                    CoverImage(url: video.coverURL)
                        .clipShape(RoundedRectangle(cornerRadius: 16, style: .continuous))
                    Text(video.durationText)
                        .font(.system(size: 11, weight: .semibold))
                        .foregroundStyle(.white)
                        .padding(.horizontal, 6)
                        .padding(.vertical, 3)
                        .background(Color.black.opacity(0.62), in: RoundedRectangle(cornerRadius: 6, style: .continuous))
                        .padding(8)
                }
                Text(video.title)
                    .font(.system(size: 15, weight: .semibold))
                    .foregroundStyle(C.t1)
                    .lineLimit(2)
                    .multilineTextAlignment(.leading)
                    .fixedSize(horizontal: false, vertical: true)
                HStack(spacing: 6) {
                    Image(systemName: "person.crop.circle")
                        .font(.system(size: 12))
                    Text(video.upName)
                        .lineLimit(1)
                    Spacer(minLength: 6)
                    Image(systemName: "play.fill")
                        .font(.system(size: 10))
                    Text(formatCount(video.playCount))
                }
                .font(.system(size: 12))
                .foregroundStyle(C.t2)
            }
        }
        .buttonStyle(.plain)
    }
}

struct VideoRow: View {
    let video: Video
    let onTap: () -> Void
    @Environment(\.palette) private var C

    var body: some View {
        Button(action: onTap) {
            HStack(alignment: .top, spacing: 10) {
                ZStack(alignment: .bottomTrailing) {
                    CoverImage(url: video.coverURL)
                        .frame(width: 132, height: 76)
                        .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
                    Text(video.durationText)
                        .font(.system(size: 10, weight: .semibold))
                        .foregroundStyle(.white)
                        .padding(.horizontal, 4)
                        .padding(.vertical, 2)
                        .background(Color.black.opacity(0.62), in: RoundedRectangle(cornerRadius: 4, style: .continuous))
                        .padding(4)
                }
                .frame(width: 132, height: 76)
                VStack(alignment: .leading, spacing: 5) {
                    Text(video.title)
                        .font(.system(size: 14, weight: .semibold))
                        .foregroundStyle(C.t1)
                        .lineLimit(2)
                        .multilineTextAlignment(.leading)
                    if !video.upName.isEmpty {
                        Text(video.upName)
                            .font(.system(size: 11))
                            .foregroundStyle(C.t2)
                            .lineLimit(1)
                    }
                    if video.playCount > 0 {
                        Text("\(formatCount(video.playCount)) 播放")
                            .font(.system(size: 11))
                            .foregroundStyle(C.t3)
                    }
                }
                Spacer(minLength: 0)
            }
        }
        .buttonStyle(.plain)
    }
}

struct GlassDockItem: Identifiable {
    let id: Int
    let title: String
    let icon: String
}

struct GlassDock: View {
    let items: [GlassDockItem]
    @Binding var selection: Int
    @EnvironmentObject private var app: AppModel
    @Environment(\.palette) private var C
    @Environment(\.colorScheme) private var scheme

    // PiliGlass LiquidGlassNavigationBar 的状态与弹簧（stiffness / ratio 同 Dart 原版）
    @State private var pos: CGFloat = 0
    @State private var press: CGFloat = 0
    @State private var scaleX: CGFloat = 1
    @State private var scaleY: CGFloat = 1
    @State private var pull: CGFloat = 0
    @State private var jelly: CGFloat = 0
    @State private var active = false
    @State private var dragging = false
    @State private var pressedIndex = 0
    @State private var dragStartX: CGFloat = 0
    @State private var lastX: CGFloat = 0
    @State private var lastTime: TimeInterval = 0
    @State private var velocityX: CGFloat = 0

    private let barH: CGFloat = 64
    private let pillH: CGFloat = 56
    private let pad: CGFloat = 4
    private let pressedScale: CGFloat = 78.0 / 56.0

    private var travel: Animation { .interpolatingSpring(stiffness: 886, damping: 50.6) }
    private var dragSpring: Animation { .interpolatingSpring(stiffness: 1024, damping: 57.6) }
    private var pressSpring: Animation { .interpolatingSpring(stiffness: 1000, damping: 63.2) }
    private var scaleXSpring: Animation { .interpolatingSpring(stiffness: 150, damping: 14.7) }
    private var scaleYSpring: Animation { .interpolatingSpring(stiffness: 150, damping: 17.1) }
    private var jellySpring: Animation { .interpolatingSpring(stiffness: 100, damping: 8.0) }
    private var pullSpring: Animation { .interpolatingSpring(stiffness: 2400, damping: 98.0) }

    private func saturate(_ v: CGFloat) -> CGFloat {
        CGFloat(1 - 2 / (Foundation.exp(Double(2 * v)) + 1))
    }

    private func rubberBand(_ overshoot: CGFloat, _ limit: CGFloat) -> CGFloat {
        guard limit > 0, overshoot != 0 else { return 0 }
        let sign: CGFloat = overshoot >= 0 ? 1 : -1
        let p = 1 - 1 / (abs(overshoot) * 0.55 / limit + 1)
        return limit * p * sign
    }

    private func banded(_ value: CGFloat, _ last: Int) -> CGFloat {
        if value < 0 { return rubberBand(value, 0.35) }
        if value > CGFloat(last) { return CGFloat(last) + rubberBand(value - CGFloat(last), 0.35) }
        return value
    }

    private func indexAt(_ x: CGFloat, _ tabW: CGFloat, _ last: Int) -> Int {
        Int((banded((x - pad) / tabW - 0.5, last)).rounded()).clamped(to: 0...last)
    }

    private func flingIndex(_ target: CGFloat, _ vTabs: CGFloat, _ pressed: Int, _ last: Int) -> Int {
        Int((target + vTabs * 0.1).rounded())
            .clamped(to: max(0, pressed - 1)...min(last, pressed + 1))
    }

    var body: some View {
        let dark = scheme == .dark
        GeometryReader { geo in
            let w = geo.size.width
            let count = max(items.count, 2)
            let tabW = min(82, max(48, (w - pad * 2) / CGFloat(count)))
            let barW = tabW * CGFloat(count) + pad * 2
            let last = count - 1

            // 整条玻璃按压放大 1 + 16/barW，拖出两端横向拉伸（PiliGlass _fullBar）
            let barScale = 1 + 16 / barW * press
            let stretch = 1 + abs(pull) / barW * 0.5
            let sx = scaleX * (1 + jelly)
            let sy = scaleY * (1 - min(max(jelly * 1.4, -0.5), 0.5))
            let pillW = tabW * sx
            let curPillH = pillH * sy
            let pillCenterX = pad + (pos + 0.5) * tabW
            let pillLeft = pillCenterX - pillW / 2
            let pillTop = barH / 2 - curPillH / 2
            let accentScale = 1 + 0.2 * press
            let radius = barH / 2

            ZStack(alignment: .topLeading) {
                // 1) 栏体玻璃：真透材质 + 左上→右下高光 rim + 形状外投影（亮色）
                ZStack {
                    if app.liquidGlass {
                        RoundedRectangle(cornerRadius: radius, style: .continuous)
                            .fill(.ultraThinMaterial)
                        RoundedRectangle(cornerRadius: radius, style: .continuous)
                            .fill(dark ? Color.black.opacity(0.10) : Color.white.opacity(0.08))
                        RoundedRectangle(cornerRadius: radius, style: .continuous)
                            .strokeBorder(
                                LinearGradient(
                                    stops: [
                                        .init(color: Color.white.opacity(0.6 * 0.75), location: 0),
                                        .init(color: Color.white.opacity(0), location: 0.35),
                                        .init(color: Color.white.opacity(0), location: 0.65),
                                        .init(color: Color.white.opacity(0.6 * 0.75 * 0.5), location: 1)
                                    ],
                                    startPoint: .topLeading, endPoint: .bottomTrailing
                                ),
                                lineWidth: 1
                            )
                        RoundedRectangle(cornerRadius: radius, style: .continuous)
                            .strokeBorder(C.line.opacity(0.8), lineWidth: 0.8)
                    } else {
                        RoundedRectangle(cornerRadius: radius, style: .continuous)
                            .fill(C.card)
                            .overlay(
                                RoundedRectangle(cornerRadius: radius, style: .continuous)
                                    .strokeBorder(C.line, lineWidth: 0.8)
                            )
                    }
                }
                .frame(width: barW, height: barH)
                .scaleEffect(x: barScale * stretch, y: barScale, anchor: .center)
                .position(x: barW / 2, y: barH / 2)
                .shadow(color: Color.black.opacity(dark ? 0 : 0.08), radius: 8, x: 0, y: 2)

                // 2) 胶囊底：dockSelected（亮 黑12% / 暗 白16%），按压渐变为清玻璃
                Capsule(style: .continuous)
                    .fill(dark ? Color.white : Color.black)
                    .opacity((dark ? 0.16 : 0.12) * (1 - press))
                    .frame(width: pillW, height: curPillH)
                    .position(x: pillCenterX, y: barH / 2)

                if press > 0.001 {
                    Capsule(style: .continuous)
                        .fill(Color.black.opacity(0.03))
                        .frame(width: pillW, height: curPillH)
                        .position(x: pillCenterX, y: barH / 2)
                }

                // 3) 胶囊外基础 tab（次要色）
                tabRow(tabW: tabW, barW: barW, barH: barH, tint: C.t2, scale: 1)

                // 4) 胶囊内强调色 tab（裁进胶囊，1 → 1.2 倍按压放大）
                tabRow(tabW: tabW, barW: barW, barH: barH, tint: C.brand, scale: accentScale)
                    .mask(
                        ZStack(alignment: .topLeading) {
                            Color.clear
                            Capsule(style: .continuous)
                                .fill(Color.white)
                                .frame(width: pillW, height: curPillH)
                                .offset(x: pillLeft, y: pillTop)
                        }
                        .frame(width: barW, height: barH, alignment: .topLeading)
                    )

                // 5) 手指下的白色光晕（亮 0.15 / 暗 0.08 × press，裁在栏体内）
                if press > 0.01 {
                    Circle()
                        .fill(
                            RadialGradient(
                                colors: [
                                    Color.white.opacity((dark ? 0.08 : 0.15) * press),
                                    Color.white.opacity(0)
                                ],
                                center: .center, startRadius: 0, endRadius: barH
                            )
                        )
                        .frame(width: barH * 2, height: barH * 2)
                        .position(x: pillCenterX, y: barH / 2)
                        .mask(
                            RoundedRectangle(cornerRadius: radius, style: .continuous)
                                .frame(width: barW, height: barH)
                                .offset(x: 0, y: 0)
                        )
                }

                // 6) 按压时胶囊上的清玻璃透镜（位于强调色 tab 之上）
                if app.liquidGlass && press > 0.01 {
                    ZStack {
                        Capsule(style: .continuous).fill(.ultraThinMaterial)
                        Capsule(style: .continuous)
                            .strokeBorder(
                                LinearGradient(
                                    colors: [Color.white.opacity(0.55), Color.white.opacity(0), Color.white.opacity(0.3)],
                                    startPoint: .topLeading, endPoint: .bottomTrailing
                                ),
                                lineWidth: 1
                            )
                        Capsule(style: .continuous)
                            .stroke(Color.black.opacity(0.15), lineWidth: 8)
                            .blur(radius: 4)
                            .clipShape(Capsule(style: .continuous))
                    }
                    .frame(width: pillW, height: curPillH)
                    .opacity(Double(min(max(press, 0), 1)))
                    .position(x: pillCenterX, y: barH / 2)
                }
            }
            .frame(width: barW, height: barH, alignment: .topLeading)
            .offset(x: pull)
            .contentShape(Rectangle())
            .gesture(
                DragGesture(minimumDistance: 0)
                    .onChanged { value in
                        let x = value.location.x
                        if !active {
                            active = true
                            dragging = false
                            dragStartX = x
                            lastX = x
                            lastTime = Date().timeIntervalSinceReferenceDate
                            velocityX = 0
                            pressedIndex = indexAt(x, tabW, last)
                            withAnimation(pressSpring) { press = 1 }
                            withAnimation(scaleXSpring) { scaleX = pressedScale }
                            withAnimation(scaleYSpring) { scaleY = pressedScale }
                            withAnimation(travel) { pos = CGFloat(pressedIndex) }
                            UIImpactFeedbackGenerator(style: .light).impactOccurred()
                            return
                        }
                        let now = Date().timeIntervalSinceReferenceDate
                        let dt = max(now - lastTime, 0.001)
                        let rawV = (x - lastX) / CGFloat(dt)
                        velocityX = velocityX * 0.35 + rawV * 0.65
                        lastX = x
                        lastTime = now
                        if !dragging, abs(x - dragStartX) > 6 {
                            dragging = true
                        }
                        guard dragging else { return }
                        let band = banded((x - pad) / tabW - 0.5, last)
                        withAnimation(dragSpring) { pos = band }
                        let overshoot = x - min(max(x, 0), barW)
                        let limit = barH * 7 / 32
                        withAnimation(pullSpring) { pull = rubberBand(overshoot, limit) }
                        let vTabs = velocityX / tabW
                        withAnimation(jellySpring) { jelly = 0.2 * saturate(abs(vTabs) / 3) }
                        let idx = Int(band.rounded()).clamped(to: 0...last)
                        if idx != pressedIndex {
                            pressedIndex = idx
                            UISelectionFeedbackGenerator().selectionChanged()
                        }
                    }
                    .onEnded { _ in
                        guard active else { return }
                        active = false
                        let wasDragging = dragging
                        dragging = false
                        var target = pressedIndex
                        if wasDragging {
                            target = flingIndex(pos, velocityX / tabW, pressedIndex, last)
                        }
                        withAnimation(travel) { pos = CGFloat(target) }
                        withAnimation(pressSpring) { press = 0 }
                        withAnimation(scaleXSpring) { scaleX = 1 }
                        withAnimation(scaleYSpring) { scaleY = 1 }
                        withAnimation(pullSpring) { pull = 0 }
                        withAnimation(jellySpring) { jelly = 0 }
                        if target != selection {
                            selection = target
                        } else if !wasDragging {
                            selection = target
                        }
                    }
            )
            .onAppear { pos = CGFloat(selection.clamped(to: 0...last)) }
            .onChange(of: selection) { newValue in
                let idx = newValue.clamped(to: 0...last)
                if abs(pos - CGFloat(idx)) > 0.001, !active {
                    withAnimation(travel) { pos = CGFloat(idx) }
                }
            }
        }
        .frame(height: barH)
    }

    private func tabRow(tabW: CGFloat, barW: CGFloat, barH: CGFloat, tint: Color, scale: CGFloat) -> some View {
        HStack(spacing: 0) {
            ForEach(items) { item in
                VStack(spacing: 1) {
                    Image(systemName: item.icon)
                        .font(.system(size: 19, weight: .semibold))
                        .frame(height: 24)
                    Text(item.title)
                        .font(.system(size: item.title.count > 6 ? 9 : 11, weight: .medium))
                        .lineLimit(1)
                        .fixedSize(horizontal: true, vertical: false)
                }
                .foregroundStyle(tint)
                .frame(width: tabW, height: barH)
                .scaleEffect(scale)
            }
        }
        .frame(width: barW, height: barH, alignment: .leading)
    }
}

private extension Int {
    func clamped(to range: ClosedRange<Int>) -> Int {
        Swift.min(Swift.max(self, range.lowerBound), range.upperBound)
    }
}

struct ToastView: View {
    let text: String
    @Environment(\.palette) private var C

    var body: some View {
        Text(text)
            .font(.system(size: 13, weight: .medium))
            .foregroundStyle(C.card)
            .multilineTextAlignment(.center)
            .padding(.horizontal, 16)
            .padding(.vertical, 10)
            .background(C.t1.opacity(0.92), in: Capsule(style: .continuous))
            .padding(.horizontal, 28)
            .shadow(color: Color.black.opacity(0.2), radius: 10, y: 4)
    }
}

struct ErrorBanner: View {
    let text: String
    var retry: (() -> Void)? = nil
    @Environment(\.palette) private var C

    var body: some View {
        HStack(spacing: 8) {
            Image(systemName: "exclamationmark.triangle.fill")
                .foregroundStyle(C.brand)
            Text(text)
                .font(.system(size: 12))
                .foregroundStyle(C.t1)
                .lineLimit(3)
            Spacer(minLength: 4)
            if let retry = retry {
                Button("重试", action: retry)
                    .font(.system(size: 12, weight: .semibold))
                    .foregroundStyle(C.brand)
            }
        }
        .padding(.horizontal, 12)
        .padding(.vertical, 10)
        .background(C.card.opacity(0.9), in: RoundedRectangle(cornerRadius: 14, style: .continuous))
        .overlay(RoundedRectangle(cornerRadius: 14, style: .continuous).strokeBorder(C.brandLine, lineWidth: 1))
    }
}

struct SectionHeader: View {
    let title: String
    @Environment(\.palette) private var C

    var body: some View {
        Text(title)
            .font(.system(size: 13, weight: .semibold))
            .foregroundStyle(C.t2)
            .frame(maxWidth: .infinity, alignment: .leading)
    }
}

struct SplashView: View {
    @Environment(\.palette) private var C
    @State private var pulse = false

    var body: some View {
        ZStack {
            LinearGradient(
                colors: [C.bg, C.brand.opacity(0.25), C.bg],
                startPoint: .topLeading,
                endPoint: .bottomTrailing
            )
            .ignoresSafeArea()
            VStack(spacing: 16) {
                ZStack {
                    Circle()
                        .fill(C.brand.opacity(0.18))
                        .frame(width: pulse ? 130 : 110, height: pulse ? 130 : 110)
                    Image(systemName: "play.tv.fill")
                        .font(.system(size: 44, weight: .bold))
                        .foregroundStyle(C.brand)
                }
                .animation(.easeInOut(duration: 1.1).repeatForever(autoreverses: true), value: pulse)
                Text("NeoBiliLite")
                    .font(.system(size: 24, weight: .bold))
                    .foregroundStyle(C.t1)
                Text("iOS 版")
                    .font(.system(size: 12))
                    .foregroundStyle(C.t2)
            }
        }
        .onAppear { pulse = true }
    }
}
