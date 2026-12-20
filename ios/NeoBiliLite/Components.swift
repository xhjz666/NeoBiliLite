import SwiftUI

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

    var body: some View {
        HStack(spacing: 2) {
            ForEach(items) { item in
                Button {
                    withAnimation(.spring(response: 0.32, dampingFraction: 0.82)) {
                        selection = item.id
                    }
                } label: {
                    VStack(spacing: 3) {
                        Image(systemName: item.icon)
                            .font(.system(size: 17, weight: .semibold))
                        Text(item.title)
                            .font(.system(size: 9, weight: .medium))
                    }
                    .foregroundStyle(selection == item.id ? C.onBrand : C.t2)
                    .frame(maxWidth: .infinity)
                    .padding(.vertical, 7)
                    .background(
                        Group {
                            if selection == item.id {
                                Capsule(style: .continuous).fill(C.brand)
                            } else {
                                Color.clear
                            }
                        }
                    )
                    .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
            }
        }
        .padding(.horizontal, 8)
        .padding(.vertical, 6)
        .background(
            RoundedRectangle(cornerRadius: 28, style: .continuous)
                .fill(AnyShapeStyle(app.liquidGlass ? AnyShapeStyle(Material.ultraThinMaterial) : AnyShapeStyle(C.card)))
                .overlay(
                    RoundedRectangle(cornerRadius: 28, style: .continuous)
                        .strokeBorder(Color.white.opacity(0.28), lineWidth: 0.8)
                )
                .shadow(color: Color.black.opacity(0.18), radius: 16, y: 6)
        )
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
