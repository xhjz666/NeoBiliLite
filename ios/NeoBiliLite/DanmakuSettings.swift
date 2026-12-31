import SwiftUI

// ============================================================================
// v3.6.3 — 弹幕设置（与 Android 端 DanmakuConfig 一一对应）
// ----------------------------------------------------------------------------
// 描边宽度按「字号的百分比」计算，而不是固定像素：字越大描边越粗，
// 这样任何字号下描边都不会把白字压糊（Android 端旧 bug 的根因就是固定 dp）。
// 设置实时生效并写入 UserDefaults。
// ============================================================================

struct DanmakuConfig: Codable, Equatable {
    var opacity: Double = 1.0
    var showArea: Double = 0.5
    var fontScale: Double = 1.0
    /// 0..8，对应字重 100..900
    // v3.7.0: 默认 400（B 站网页端就是 normal）。粗体 + 描边会糊成一坨。
    var fontWeight: Int = 3
    /// 描边宽度 = 字号的百分比；0 = 关闭描边
    // v3.7.0: 描边更细，贴近 B 站网页端那圈细黑边
    var strokeWidth: Double = 3.0
    /// 0 黑 / 1 白 / 2 深灰
    var strokeColor: Int = 0
    var strokeAlpha: Double = 0.9
    var scrollDuration: Double = 7.0
    var staticDuration: Double = 4.0
    var lineHeight: Double = 1.6
    /// 2=滚动 4=底部 5=顶部 6=彩色 7=高级
    var blockTypes: Set<Int> = []
    var massiveMode: Bool = false
    var static2Scroll: Bool = false
    var fixedVelocity: Bool = false

    var strokeOn: Bool { strokeWidth > 0.05 && strokeAlpha > 0.01 }

    var strokeColorValue: Color {
        switch strokeColor {
        case 1: return .white
        case 2: return Color(hex: 0x333333)
        default: return .black
        }
    }

    var swiftFontWeight: Font.Weight {
        switch max(0, min(8, fontWeight)) {
        case 0: return .ultraLight
        case 1: return .thin
        case 2: return .light
        case 3: return .regular
        case 4: return .medium
        case 5: return .semibold
        case 6: return .bold
        case 7: return .heavy
        default: return .black
        }
    }
}

enum DanmakuConfigStore {
    private static let key = "neobililite.danmaku.config"

    static func load() -> DanmakuConfig {
        guard let data = UserDefaults.standard.data(forKey: key),
              let cfg = try? JSONDecoder().decode(DanmakuConfig.self, from: data) else {
            return DanmakuConfig()
        }
        return cfg
    }

    static func save(_ cfg: DanmakuConfig) {
        guard let data = try? JSONEncoder().encode(cfg) else { return }
        UserDefaults.standard.set(data, forKey: key)
    }
}

private let blockTypeItems: [(Int, String)] = [
    (2, "滚动"), (5, "顶部"), (4, "底部"), (6, "彩色"), (7, "高级")
]

/// 带描边的弹幕文字：先画描边层，再画填充层。
/// 描边用多次偏移叠加模拟（SwiftUI 没有 Canvas stroke 文本的便捷 API），
/// 半径 = 字号 × strokeWidth% / 2。
struct DanmakuText: View {
    let text: String
    let color: Color
    let config: DanmakuConfig
    /// v3.7.0: 画布高度。字号跟它走（1080p 下 25px ≈ 高度 2.3%），对齐 B 站网页端。
    var canvasHeight: CGFloat = 0

    private var fontSize: CGFloat {
        let base = canvasHeight > 0 ? canvasHeight * 0.023 : 15
        return base * CGFloat(config.fontScale)
    }

    private var strokeRadius: CGFloat {
        guard config.strokeOn else { return 0 }
        return max(0.4, fontSize * CGFloat(config.strokeWidth) / 100.0 / 2.0)
    }

    var body: some View {
        let base = Text(text)
            .font(.system(size: fontSize, weight: config.swiftFontWeight))
            .lineLimit(1)
            .fixedSize()
            // v3.7.0: 柔和黑色阴影（B 站 text-shadow 的等价物），描边调细后仍保证亮背景可读
            .shadow(color: Color.black.opacity(0.55 * (config.strokeAlpha)), radius: fontSize * 0.05, x: 0, y: 0)

        if config.strokeOn {
            let r = strokeRadius
            let stroke = config.strokeColorValue.opacity(config.strokeAlpha)
            ZStack {
                ForEach(0..<8, id: \.self) { i in
                    let angle = Double(i) * .pi / 4
                    base
                        .foregroundStyle(stroke)
                        .offset(x: CGFloat(cos(angle)) * r, y: CGFloat(sin(angle)) * r)
                }
                base.foregroundStyle(color)
            }
            .opacity(config.opacity)
        } else {
            base
                .foregroundStyle(color)
                .opacity(config.opacity)
        }
    }
}

/// 弹幕设置面板：所有滑块实时生效并落盘。
struct DanmakuSettingsSheet: View {
    @Environment(\.palette) private var C
    @Environment(\.dismiss) private var dismiss

    @State private var cfg: DanmakuConfig
    let onChange: (DanmakuConfig) -> Void

    init(initial: DanmakuConfig, onChange: @escaping (DanmakuConfig) -> Void) {
        _cfg = State(initialValue: initial)
        self.onChange = onChange
    }

    private func apply(_ next: DanmakuConfig) {
        cfg = next
        DanmakuConfigStore.save(next)
        onChange(next)
    }

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 14) {
                    preview

                    group("按类型屏蔽") {
                        FlowChips(
                            items: blockTypeItems.map { ($0.0, $0.1) },
                            selected: cfg.blockTypes
                        ) { v in
                            var next = cfg.blockTypes
                            if next.contains(v) { next.remove(v) } else { next.insert(v) }
                            apply(cfg.with(\.blockTypes, next))
                        }
                    }

                    group("开关") {
                        HStack(spacing: 8) {
                            chip("海量弹幕", cfg.massiveMode) { apply(cfg.with(\.massiveMode, !$0)) }
                            chip("固定转滚动", cfg.static2Scroll) { apply(cfg.with(\.static2Scroll, !$0)) }
                            chip("固定速度", cfg.fixedVelocity) { apply(cfg.with(\.fixedVelocity, !$0)) }
                        }
                    }

                    slider("显示区域", value: cfg.showArea, range: 0.1...1.0, reset: 0.5,
                           format: { String(format: "%.0f%%", $0 * 100) }) {
                        apply(cfg.with(\.showArea, $0))
                    }
                    slider("不透明度", value: cfg.opacity, range: 0...1.0, reset: 1.0,
                           format: { String(format: "%.0f%%", $0 * 100) }) {
                        apply(cfg.with(\.opacity, $0))
                    }
                    slider("字体粗细", value: Double(cfg.fontWeight), range: 0...8, reset: 5,
                           format: { "\(Int($0) + 1)" }) {
                        apply(cfg.with(\.fontWeight, Int($0)))
                    }
                    slider(cfg.strokeOn ? "描边粗细" : "描边 · 已关闭",
                           value: cfg.strokeWidth, range: 0...16, reset: 6.0,
                           format: { String(format: "%.1f%% 字号", $0) }) {
                        apply(cfg.with(\.strokeWidth, $0))
                    }
                    group("描边颜色") {
                        HStack(spacing: 8) {
                            chip("黑描边", cfg.strokeColor == 0) { _ in apply(cfg.with(\.strokeColor, 0)) }
                            chip("白描边", cfg.strokeColor == 1) { _ in apply(cfg.with(\.strokeColor, 1)) }
                            chip("深灰", cfg.strokeColor == 2) { _ in apply(cfg.with(\.strokeColor, 2)) }
                        }
                    }
                    slider("描边不透明度", value: cfg.strokeAlpha, range: 0...1.0, reset: 0.92,
                           format: { String(format: "%.0f%%", $0 * 100) }) {
                        apply(cfg.with(\.strokeAlpha, $0))
                    }
                    slider("字体大小", value: cfg.fontScale, range: 0.5...2.5, reset: 1.0,
                           format: { String(format: "%.0f%%", $0 * 100) }) {
                        apply(cfg.with(\.fontScale, $0))
                    }
                    slider("滚动弹幕时长", value: cfg.scrollDuration, range: 1...50, reset: 7.0,
                           format: { String(format: "%.1f 秒", $0) }) {
                        apply(cfg.with(\.scrollDuration, $0))
                    }
                    slider("静态弹幕时长", value: cfg.staticDuration, range: 1...50, reset: 4.0,
                           format: { String(format: "%.1f 秒", $0) }) {
                        apply(cfg.with(\.staticDuration, $0))
                    }
                    slider("弹幕行高", value: cfg.lineHeight, range: 1...3, reset: 1.6,
                           format: { String(format: "%.1f", $0) }) {
                        apply(cfg.with(\.lineHeight, $0))
                    }

                    Text("设置实时生效并自动保存。描边按字号百分比计算，字越大描边越粗；嫌糊就把「描边粗细」调小或直接拉到 0 关闭。")
                        .font(.system(size: 11))
                        .foregroundStyle(C.t3)
                        .padding(.top, 4)
                }
                .padding(16)
            }
            .navigationTitle("弹幕设置")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .confirmationAction) {
                    Button("完成") { dismiss() }
                }
            }
        }
    }

    private var preview: some View {
        VStack(alignment: .leading, spacing: 6) {
            Text("预览")
                .font(.system(size: 10))
                .foregroundStyle(.white.opacity(0.6))
            DanmakuText(text: "前方高能预警，这条是白字", color: .white, config: cfg)
            DanmakuText(text: "彩色弹幕 · 描边是否清晰", color: Color(hex: 0xFFB030), config: cfg)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(12)
        .background(Color(hex: 0x20222A), in: RoundedRectangle(cornerRadius: 12, style: .continuous))
    }

    @ViewBuilder
    private func group(_ title: String, @ViewBuilder content: () -> some View) -> some View {
        VStack(alignment: .leading, spacing: 8) {
            Text(title)
                .font(.system(size: 13, weight: .semibold))
                .foregroundStyle(C.t1)
            content()
        }
    }

    private func chip(_ label: String, _ on: Bool, action: @escaping (Bool) -> Void) -> some View {
        Button {
            action(on)
        } label: {
            Text(label)
                .font(.system(size: 12))
                .foregroundStyle(on ? .white : C.t2)
                .padding(.horizontal, 12)
                .padding(.vertical, 6)
                .background(on ? C.brand : C.soft, in: Capsule())
        }
        .buttonStyle(.plain)
    }

    private func slider(
        _ title: String,
        value: Double,
        range: ClosedRange<Double>,
        reset: Double,
        format: (Double) -> String,
        onValue: @escaping (Double) -> Void
    ) -> some View {
        VStack(alignment: .leading, spacing: 4) {
            HStack {
                Text("\(title)  \(format(value))")
                    .font(.system(size: 12))
                    .foregroundStyle(C.t1)
                Spacer()
                Button {
                    onValue(reset)
                } label: {
                    Text("重置 \(format(reset))")
                        .font(.system(size: 10))
                        .foregroundStyle(C.t2)
                }
                .buttonStyle(.plain)
            }
            Slider(
                value: Binding(get: { value }, set: { onValue($0) }),
                in: range
            )
            .tint(C.brand)
        }
    }
}

private struct FlowChips: View {
    @Environment(\.palette) private var C
    let items: [(Int, String)]
    let selected: Set<Int>
    let onTap: (Int) -> Void

    var body: some View {
        // 5 个固定标签，一行放得下；用自适应换行保证小屏也不溢出。
        LazyVGrid(columns: [GridItem(.adaptive(minimum: 62), spacing: 8)], spacing: 8) {
            ForEach(items, id: \.0) { item in
                let on = selected.contains(item.0)
                Button {
                    onTap(item.0)
                } label: {
                    Text(item.1)
                        .font(.system(size: 12))
                        .foregroundStyle(on ? .white : C.t2)
                        .padding(.horizontal, 12)
                        .padding(.vertical, 6)
                        .background(on ? C.brand : C.soft, in: Capsule())
                }
                .buttonStyle(.plain)
            }
        }
    }
}

// 轻量「拷贝并改一个字段」工具，避免手写一堆 cfg 副本。
private extension DanmakuConfig {
    func with<T>(_ keyPath: WritableKeyPath<DanmakuConfig, T>, _ value: T) -> DanmakuConfig {
        var copy = self
        copy[keyPath: keyPath] = value
        return copy
    }
}
