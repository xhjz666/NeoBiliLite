import SwiftUI

extension Color {
    init(hex: UInt32) {
        let r = Double((hex >> 16) & 0xFF) / 255.0
        let g = Double((hex >> 8) & 0xFF) / 255.0
        let b = Double(hex & 0xFF) / 255.0
        self.init(.sRGB, red: r, green: g, blue: b, opacity: 1.0)
    }
}

struct NeoPalette {
    let bg: Color
    let card: Color
    let soft: Color
    let line: Color
    let t1: Color
    let t2: Color
    let t3: Color
    let block: Color
    let onBlock: Color
    let brand: Color
    let brand2: Color
    let onBrand: Color

    var brandSoft: Color { brand.opacity(0.14) }
    var brandLine: Color { brand.opacity(0.26) }
}

private func pal(
    bg: UInt32, card: UInt32, soft: UInt32, line: UInt32,
    t1: UInt32, t2: UInt32, t3: UInt32,
    block: UInt32, onBlock: UInt32,
    brand: UInt32, brand2: UInt32, onBrand: UInt32
) -> NeoPalette {
    NeoPalette(
        bg: Color(hex: bg), card: Color(hex: card), soft: Color(hex: soft), line: Color(hex: line),
        t1: Color(hex: t1), t2: Color(hex: t2), t3: Color(hex: t3),
        block: Color(hex: block), onBlock: Color(hex: onBlock),
        brand: Color(hex: brand), brand2: Color(hex: brand2), onBrand: Color(hex: onBrand)
    )
}

enum NeoTheme: String, CaseIterable, Identifiable {
    case teak = "teak"
    case teakBlue = "teak_blue"
    case obsidian = "obsidian"
    case cloud = "cloud"
    case indigo = "indigo"
    case moss = "moss"
    case amber = "amber"
    case sakura = "sakura"

    var id: String { rawValue }

    var label: String {
        switch self {
        case .teak: return "Teak 粉"
        case .teakBlue: return "Teak 蓝"
        case .obsidian: return "曜石黑"
        case .cloud: return "云雾白"
        case .indigo: return "靛青"
        case .moss: return "苔绿"
        case .amber: return "琥珀"
        case .sakura: return "樱粉"
        }
    }

    var hint: String {
        switch self {
        case .teak: return "bdFun 同款"
        case .teakBlue: return "bdFun HyperBlue"
        case .obsidian: return "纯黑高对比"
        case .cloud: return "干净留白"
        case .indigo: return "品牌紫青"
        case .moss: return "低饱和护眼"
        case .amber: return "暖色纸感"
        case .sakura: return "柔粉点缀"
        }
    }

    var light: NeoPalette {
        switch self {
        case .teak:
            return pal(bg: 0xF3F3F3, card: 0xFFFFFF, soft: 0xECECEC, line: 0xE0E0E0,
                       t1: 0x191919, t2: 0x6F6F6F, t3: 0x191919,
                       block: 0x191919, onBlock: 0xFFFFFF,
                       brand: 0xFB7299, brand2: 0xE45C82, onBrand: 0xFFFFFF)
        case .teakBlue:
            return pal(bg: 0xF3F3F3, card: 0xFFFFFF, soft: 0xECECEC, line: 0xE0E0E0,
                       t1: 0x191919, t2: 0x6F6F6F, t3: 0x191919,
                       block: 0x191919, onBlock: 0xFFFFFF,
                       brand: 0x3482FF, brand2: 0x1D63D8, onBrand: 0xFFFFFF)
        case .obsidian:
            return pal(bg: 0xF6F6F8, card: 0xFFFFFF, soft: 0xEFEFF3, line: 0xE3E4E9,
                       t1: 0x0C0D10, t2: 0x5A5F6B, t3: 0x33363D,
                       block: 0x0C0D10, onBlock: 0xFFFFFF,
                       brand: 0x7C5CFF, brand2: 0x22D3EE, onBrand: 0xFFFFFF)
        case .cloud:
            return pal(bg: 0xFBFCFE, card: 0xFFFFFF, soft: 0xF2F4F8, line: 0xE6E9EF,
                       t1: 0x131720, t2: 0x5C6472, t3: 0x39404D,
                       block: 0x16181D, onBlock: 0xFFFFFF,
                       brand: 0x6D5CF6, brand2: 0x0FB8D4, onBrand: 0xFFFFFF)
        case .indigo:
            return pal(bg: 0xF4F6FF, card: 0xFFFFFF, soft: 0xE9EDFF, line: 0xDCE2F5,
                       t1: 0x101A33, t2: 0x55617F, t3: 0x33405F,
                       block: 0x1A2340, onBlock: 0xFFFFFF,
                       brand: 0x4C6FFF, brand2: 0x7C5CFF, onBrand: 0xFFFFFF)
        case .moss:
            return pal(bg: 0xF5F8F3, card: 0xFFFFFF, soft: 0xEAF0E6, line: 0xDDE6D8,
                       t1: 0x16201A, t2: 0x5A6A5E, t3: 0x36443A,
                       block: 0x1E2B22, onBlock: 0xFFFFFF,
                       brand: 0x4F8A5B, brand2: 0x8FBF6A, onBrand: 0xFFFFFF)
        case .amber:
            return pal(bg: 0xFDF9F2, card: 0xFFFFFF, soft: 0xF6EEE0, line: 0xE9DECB,
                       t1: 0x241A0F, t2: 0x6B5B47, t3: 0x453626,
                       block: 0x2A1F14, onBlock: 0xFFFFFF,
                       brand: 0xC2761F, brand2: 0xE0A33C, onBrand: 0xFFFFFF)
        case .sakura:
            return pal(bg: 0xFFF7F9, card: 0xFFFFFF, soft: 0xFDECF1, line: 0xF3DCE4,
                       t1: 0x2A141B, t2: 0x7A5561, t3: 0x4E3038,
                       block: 0x3A1C25, onBlock: 0xFFFFFF,
                       brand: 0xD6437A, brand2: 0xF08FB0, onBrand: 0xFFFFFF)
        }
    }

    var dark: NeoPalette {
        switch self {
        case .teak:
            return pal(bg: 0x000000, card: 0x242424, soft: 0x333333, line: 0x393939,
                       t1: 0xF2F2F2, t2: 0xA6A6A6, t3: 0xF2F2F2,
                       block: 0xF2F2F2, onBlock: 0x000000,
                       brand: 0xFB7299, brand2: 0xE45C82, onBrand: 0xFFFFFF)
        case .teakBlue:
            return pal(bg: 0x000000, card: 0x242424, soft: 0x333333, line: 0x393939,
                       t1: 0xF2F2F2, t2: 0xA6A6A6, t3: 0xF2F2F2,
                       block: 0xF2F2F2, onBlock: 0x000000,
                       brand: 0x3482FF, brand2: 0x1D63D8, onBrand: 0xFFFFFF)
        case .obsidian:
            return pal(bg: 0x0A0A0C, card: 0x141519, soft: 0x1C1D23, line: 0x24262E,
                       t1: 0xF2F3F7, t2: 0xA3A9B6, t3: 0xC9CED8,
                       block: 0xF2F3F7, onBlock: 0x0A0A0C,
                       brand: 0x9D8CFF, brand2: 0x4FE3F5, onBrand: 0x0A0A0C)
        case .cloud:
            return pal(bg: 0x101319, card: 0x181C24, soft: 0x1F242E, line: 0x262C38,
                       t1: 0xEDF0F6, t2: 0xA6AEC0, t3: 0xCBD3E0,
                       block: 0xEDF0F6, onBlock: 0x101319,
                       brand: 0x8878FF, brand2: 0x4FE3F5, onBrand: 0x101319)
        case .indigo:
            return pal(bg: 0x0C1222, card: 0x141C31, soft: 0x1B2440, line: 0x232D49,
                       t1: 0xEAF0FF, t2: 0x9FADCB, t3: 0xC4D0E8,
                       block: 0xEAF0FF, onBlock: 0x0C1222,
                       brand: 0x6E8CFF, brand2: 0xA78BFF, onBrand: 0x0C1222)
        case .moss:
            return pal(bg: 0x0D1410, card: 0x151E18, soft: 0x1D2A21, line: 0x24332A,
                       t1: 0xECF3EE, t2: 0xA2B3A7, t3: 0xC7D6CB,
                       block: 0xECF3EE, onBlock: 0x0D1410,
                       brand: 0x7CC08A, brand2: 0xB7DE8B, onBrand: 0x0D1410)
        case .amber:
            return pal(bg: 0x15100A, card: 0x1E1710, soft: 0x2A2016, line: 0x33271A,
                       t1: 0xF7EFE2, t2: 0xBFAE97, t3: 0xDCCBB2,
                       block: 0xF7EFE2, onBlock: 0x15100A,
                       brand: 0xE8A54A, brand2: 0xF0C878, onBrand: 0x15100A)
        case .sakura:
            return pal(bg: 0x170C11, card: 0x201217, soft: 0x2C1A20, line: 0x37202A,
                       t1: 0xFDEDF2, t2: 0xC6A3AF, t3: 0xE4C4D0,
                       block: 0xFDEDF2, onBlock: 0x170C11,
                       brand: 0xF06C9B, brand2: 0xFFB0C8, onBrand: 0x170C11)
        }
    }
}

private struct PaletteKey: EnvironmentKey {
    static let defaultValue: NeoPalette = NeoTheme.teak.light
}

extension EnvironmentValues {
    var palette: NeoPalette {
        get { self[PaletteKey.self] }
        set { self[PaletteKey.self] = newValue }
    }
}
