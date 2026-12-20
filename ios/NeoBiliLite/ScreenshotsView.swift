import SwiftUI

struct ScreenshotsView: View {
    let onPlayAt: (Video, Double) -> Void

    @Environment(\.palette) private var C
    @State private var items: [ShotItem] = []
    @State private var preview: ShotItem?

    private let columns = [
        GridItem(.flexible(), spacing: 10),
        GridItem(.flexible(), spacing: 10)
    ]

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 14) {
                VStack(alignment: .leading, spacing: 4) {
                    Text("截图")
                        .font(.system(size: 24, weight: .bold))
                        .foregroundStyle(C.t1)
                    Text("播放器内一键截图，按视频归档")
                        .font(.system(size: 11))
                        .foregroundStyle(C.t2)
                }
                .padding(.top, 6)

                if items.isEmpty {
                    VStack(spacing: 8) {
                        Image(systemName: "photo.on.rectangle.angled")
                            .font(.system(size: 34))
                            .foregroundStyle(C.t3.opacity(0.35))
                        Text("还没有截图")
                            .font(.system(size: 13, weight: .medium))
                            .foregroundStyle(C.t2)
                        Text("在播放器底部点相机按钮即可截图")
                            .font(.system(size: 11))
                            .foregroundStyle(C.t3)
                    }
                    .frame(maxWidth: .infinity)
                    .padding(.top, 80)
                } else {
                    LazyVGrid(columns: columns, spacing: 12) {
                        ForEach(items) { item in
                            shotCell(item)
                        }
                    }
                }
                Color.clear.frame(height: 96)
            }
            .padding(.horizontal, 14)
        }
        .onAppear {
            items = ShotStore.load()
        }
        .fullScreenCover(item: $preview) { item in
            ShotPreviewView(item: item, onDelete: {
                ShotStore.delete(item)
                items = ShotStore.load()
                preview = nil
            }, onPlayAt: { sec in
                preview = nil
                onPlayAt(Video(id: 0, bvid: item.bvid, title: item.title), sec)
            })
            .environment(\.palette, C)
        }
    }

    private func shotCell(_ item: ShotItem) -> some View {
        Button {
            preview = item
        } label: {
            VStack(alignment: .leading, spacing: 6) {
                ZStack(alignment: .bottomTrailing) {
                    if let img = ShotStore.image(for: item) {
                        Image(uiImage: img)
                            .resizable()
                            .scaledToFill()
                    } else {
                        Rectangle().fill(C.soft)
                    }
                }
                .frame(height: 105)
                .frame(maxWidth: .infinity)
                .clipped()
                .clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous))
                .overlay(alignment: .bottomTrailing) {
                    Text(formatDuration(Int(item.secs)))
                        .font(.system(size: 10, weight: .semibold))
                        .foregroundStyle(.white)
                        .padding(.horizontal, 5)
                        .padding(.vertical, 2)
                        .background(Color.black.opacity(0.6), in: RoundedRectangle(cornerRadius: 5, style: .continuous))
                        .padding(6)
                }
                Text(item.title)
                    .font(.system(size: 12, weight: .medium))
                    .foregroundStyle(C.t1)
                    .lineLimit(2)
                    .multilineTextAlignment(.leading)
            }
        }
        .buttonStyle(.plain)
    }
}

struct ShotPreviewView: View {
    let item: ShotItem
    let onDelete: () -> Void
    let onPlayAt: (Double) -> Void

    @Environment(\.palette) private var C
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        ZStack {
            Color.black.ignoresSafeArea()
            VStack(spacing: 16) {
                Spacer()
                if let img = ShotStore.image(for: item) {
                    Image(uiImage: img)
                        .resizable()
                        .scaledToFit()
                        .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
                        .padding(.horizontal, 12)
                }
                Text(item.title)
                    .font(.system(size: 14, weight: .semibold))
                    .foregroundStyle(.white)
                    .multilineTextAlignment(.center)
                    .padding(.horizontal, 20)
                Text("\(item.bvid) · \(formatDuration(Int(item.secs)))")
                    .font(.system(size: 12))
                    .foregroundStyle(.white.opacity(0.7))
                Spacer()
                HStack(spacing: 12) {
                    Button {
                        onPlayAt(item.secs)
                    } label: {
                        HStack(spacing: 6) {
                            Image(systemName: "play.fill")
                            Text("跳到视频此处")
                        }
                        .font(.system(size: 14, weight: .semibold))
                        .foregroundStyle(C.onBrand)
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 13)
                        .background(C.brand, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
                    }
                    .buttonStyle(.plain)

                    Button {
                        onDelete()
                    } label: {
                        Image(systemName: "trash")
                            .font(.system(size: 15, weight: .semibold))
                            .foregroundStyle(.white)
                            .frame(width: 48, height: 46)
                            .background(Color.white.opacity(0.14), in: RoundedRectangle(cornerRadius: 16, style: .continuous))
                    }
                    .buttonStyle(.plain)
                }
                .padding(.horizontal, 20)
                .padding(.bottom, 26)
            }
            VStack {
                HStack {
                    Button {
                        dismiss()
                    } label: {
                        Image(systemName: "xmark")
                            .font(.system(size: 15, weight: .semibold))
                            .foregroundStyle(.white)
                            .frame(width: 36, height: 36)
                            .background(Color.white.opacity(0.14), in: Circle())
                    }
                    .buttonStyle(.plain)
                    Spacer()
                }
                .padding(.horizontal, 16)
                .padding(.top, 10)
                Spacer()
            }
        }
    }
}
