import Foundation

typealias JSON = [String: Any]

struct AppError: LocalizedError {
    let message: String
    init(_ message: String) { self.message = message }
    var errorDescription: String? { message }
}

func jsonInt(_ v: Any?) -> Int {
    if let n = v as? NSNumber { return n.intValue }
    if let s = v as? String { return Int(s) ?? 0 }
    return 0
}

func jsonInt64(_ v: Any?) -> Int64 {
    if let n = v as? NSNumber { return n.int64Value }
    if let s = v as? String { return Int64(s) ?? 0 }
    return 0
}

func jsonDouble(_ v: Any?) -> Double {
    if let n = v as? NSNumber { return n.doubleValue }
    if let s = v as? String { return Double(s) ?? 0 }
    return 0
}

extension Dictionary where Key == String, Value == Any {
    func jstr(_ k: String) -> String {
        if let s = self[k] as? String { return s }
        if let n = self[k] as? NSNumber { return n.stringValue }
        return ""
    }
    func jint(_ k: String) -> Int { jsonInt(self[k]) }
    func jlong(_ k: String) -> Int64 { jsonInt64(self[k]) }
    func jdouble(_ k: String) -> Double { jsonDouble(self[k]) }
    func jbool(_ k: String) -> Bool {
        if let n = self[k] as? NSNumber { return n.boolValue }
        if let b = self[k] as? Bool { return b }
        return false
    }
    func jobj(_ k: String) -> JSON? { self[k] as? JSON }
    func jarr(_ k: String) -> [JSON] {
        (self[k] as? [Any])?.compactMap { $0 as? JSON } ?? []
    }
    func jarrAny(_ k: String) -> [Any] { self[k] as? [Any] ?? [] }
}

func fixURL(_ raw: String) -> String {
    let s = raw.trimmingCharacters(in: .whitespacesAndNewlines)
    if s.hasPrefix("//") { return "https:" + s }
    return s
}

func formatDuration(_ sec: Int) -> String {
    let s = max(0, sec)
    let h = s / 3600
    let m = (s % 3600) / 60
    let ss = s % 60
    return h > 0 ? String(format: "%d:%02d:%02d", h, m, ss) : String(format: "%02d:%02d", m, ss)
}

func formatCount(_ n: Int64) -> String {
    if n >= 100_000_000 { return String(format: "%.1f亿", Double(n) / 100_000_000) }
    if n >= 10_000 { return String(format: "%.1f万", Double(n) / 10_000) }
    return "\(n)"
}

func stripHTML(_ s: String) -> String {
    var out = s
    if let regex = try? NSRegularExpression(pattern: "<[^>]+>") {
        out = regex.stringByReplacingMatches(
            in: out,
            range: NSRange(out.startIndex..., in: out),
            withTemplate: ""
        )
    }
    return out
        .replacingOccurrences(of: "&amp;", with: "&")
        .replacingOccurrences(of: "&lt;", with: "<")
        .replacingOccurrences(of: "&gt;", with: ">")
        .replacingOccurrences(of: "&quot;", with: "\"")
        .replacingOccurrences(of: "&#39;", with: "'")
        .replacingOccurrences(of: "&apos;", with: "'")
}

func parseDurationText(_ s: String) -> Int {
    let parts = s.split(separator: ":").compactMap { Int($0) }
    if parts.count == 2 { return parts[0] * 60 + parts[1] }
    if parts.count == 3 { return parts[0] * 3600 + parts[1] * 60 + parts[2] }
    return parts.first ?? 0
}

func extractBvid(_ text: String) -> String {
    let pattern = "BV[0-9A-Za-z]{10}"
    guard let regex = try? NSRegularExpression(pattern: pattern) else { return "" }
    let ns = text as NSString
    if let m = regex.firstMatch(in: text, range: NSRange(location: 0, length: ns.length)) {
        return ns.substring(with: m.range)
    }
    return ""
}

struct Video: Identifiable, Hashable, Codable {
    let id: Int64
    let bvid: String
    var cid: Int64
    let upId: String
    var upName: String
    let title: String
    let durationSec: Int
    let pic: String
    let playCount: Int64
    let pubdate: Int64
    let desc: String

    init(
        id: Int64,
        bvid: String,
        cid: Int64 = 0,
        upId: String = "",
        upName: String = "",
        title: String,
        durationSec: Int = 0,
        pic: String = "",
        playCount: Int64 = 0,
        pubdate: Int64 = 0,
        desc: String = ""
    ) {
        self.id = id
        self.bvid = bvid
        self.cid = cid
        self.upId = upId
        self.upName = upName
        self.title = title
        self.durationSec = durationSec
        self.pic = pic
        self.playCount = playCount
        self.pubdate = pubdate
        self.desc = desc
    }

    var coverURL: URL? { URL(string: fixURL(pic)) }
    var durationText: String { formatDuration(durationSec) }
}

enum BiliParser {
    static func video(fromFeed item: JSON) -> Video? {
        let bvid = item.jstr("bvid")
        if bvid.isEmpty { return nil }
        let owner = item.jobj("owner") ?? [:]
        let stat = item.jobj("stat") ?? [:]
        return Video(
            id: item.jlong("id"),
            bvid: bvid,
            cid: item.jlong("cid"),
            upId: owner.jstr("mid"),
            upName: owner.jstr("name"),
            title: stripHTML(item.jstr("title")),
            durationSec: item.jint("duration"),
            pic: item.jstr("pic"),
            playCount: stat.jlong("view"),
            pubdate: item.jlong("pubdate"),
            desc: item.jstr("desc")
        )
    }

    static func video(fromSearch item: JSON) -> Video? {
        let bvid = item.jstr("bvid")
        if bvid.isEmpty { return nil }
        return Video(
            id: item.jlong("aid"),
            bvid: bvid,
            cid: item.jlong("cid"),
            upId: item.jstr("mid"),
            upName: stripHTML(item.jstr("author")),
            title: stripHTML(item.jstr("title")),
            durationSec: parseDurationText(item.jstr("duration")),
            pic: item.jstr("pic"),
            playCount: item.jlong("play"),
            pubdate: item.jlong("pubdate"),
            desc: item.jstr("description")
        )
    }
}

struct PlayPage: Identifiable, Hashable {
    let cid: Int64
    let page: Int
    let part: String
    let duration: Int
    var id: Int64 { cid }
    var displayName: String { page <= 1 ? "正片" : "P\(page) \(part)" }
}

struct StreamInfo: Hashable {
    let videoUrl: String
    let audioUrl: String
    let backups: [String]
    let dashSrc: String
    let acceptQuality: [Int]
    let acceptDesc: [String]
}

struct SubtitleTrack: Hashable, Identifiable {
    let lan: String
    let lanDoc: String
    let url: String
    let aiType: Int
    var id: String { lan + url }
}

struct SubtitleCue: Hashable {
    let from: Double
    let to: Double
    let content: String
}

struct DanmakuItem: Identifiable, Hashable {
    let id = UUID()
    let time: Double
    let mode: Int
    let color: UInt32
    let text: String
}

struct NavInfo {
    let isLogin: Bool
    let uname: String
    let mid: String
    let face: String
    let sign: String
}

struct QRCodeInfo {
    let url: String
    let key: String
}

struct QRPollResult {
    let code: Int
    let message: String
    let sessdata: String
    let biliJct: String
    let dedeUserId: String
}

struct CreditsInfo {
    let credits: Double
    let streak: Int
    let lastCheck: String
    let tier: String
    let fiveHour: Double
    let week: Double
    let fiveHourUsed: Double
    let weekUsed: Double
}

struct ModelInfo: Identifiable, Hashable {
    let id: String
    let name: String
    let multiplier: Double
    let label: String
}

struct ChatMessage: Identifiable, Codable, Hashable {
    var id: String = UUID().uuidString
    var role: String
    var content: String
    var thinking: String = ""
    var createdAt: Date = Date()
    var kind: String = "chat"
}

struct ChatThread: Codable, Identifiable {
    var id: String = UUID().uuidString
    var title: String
    var bvid: String = ""
    var messages: [ChatMessage] = []
    var updatedAt: Date = Date()
}

struct QuizQuestion: Codable, Identifiable, Hashable {
    var id: String = UUID().uuidString
    var difficulty: String = "basic"
    var type: String = "single"
    var stem: String = ""
    var options: [String] = []
    var answer: String = ""
    var explanation: String = ""
    var knowledgePoint: String = ""
}

struct LearnNote: Codable, Identifiable {
    var id: String = UUID().uuidString
    var title: String
    var sourceTitle: String
    var bvid: String
    var cid: Int64 = 0
    var subject: String = "general"
    var status: String = "unread"
    var createdAt: Date = Date()
    var updatedAt: Date = Date()
    var markdown: String
    var keyPoints: [String] = []
    var quiz: [QuizQuestion] = []

    init(
        id: String = UUID().uuidString,
        title: String,
        sourceTitle: String,
        bvid: String,
        cid: Int64 = 0,
        subject: String = "general",
        status: String = "unread",
        createdAt: Date = Date(),
        updatedAt: Date = Date(),
        markdown: String,
        keyPoints: [String] = [],
        quiz: [QuizQuestion] = []
    ) {
        self.id = id
        self.title = title
        self.sourceTitle = sourceTitle
        self.bvid = bvid
        self.cid = cid
        self.subject = subject
        self.status = status
        self.createdAt = createdAt
        self.updatedAt = updatedAt
        self.markdown = markdown
        self.keyPoints = keyPoints
        self.quiz = quiz
    }

    enum CodingKeys: String, CodingKey {
        case id, title, sourceTitle, bvid, cid, subject, status
        case createdAt, updatedAt, markdown, keyPoints, quiz
    }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        id = try c.decodeIfPresent(String.self, forKey: .id) ?? UUID().uuidString
        title = try c.decodeIfPresent(String.self, forKey: .title) ?? "学习笔记"
        sourceTitle = try c.decodeIfPresent(String.self, forKey: .sourceTitle) ?? ""
        bvid = try c.decodeIfPresent(String.self, forKey: .bvid) ?? ""
        cid = try c.decodeIfPresent(Int64.self, forKey: .cid) ?? 0
        subject = try c.decodeIfPresent(String.self, forKey: .subject) ?? "general"
        status = try c.decodeIfPresent(String.self, forKey: .status) ?? "unread"
        createdAt = try c.decodeIfPresent(Date.self, forKey: .createdAt) ?? Date()
        updatedAt = try c.decodeIfPresent(Date.self, forKey: .updatedAt) ?? createdAt
        markdown = try c.decodeIfPresent(String.self, forKey: .markdown) ?? ""
        keyPoints = try c.decodeIfPresent([String].self, forKey: .keyPoints) ?? []
        quiz = try c.decodeIfPresent([QuizQuestion].self, forKey: .quiz) ?? []
    }
}

struct LearnSubjectOption: Identifiable, Hashable {
    let id: String
    let label: String
    let searchHint: String
}

struct LearnStage: Identifiable {
    let id: String
    let title: String
    let subtitle: String
    let subjects: [LearnSubjectOption]
}

enum LearnSubjects {
    static let highSchool = LearnStage(
        id: "high_school",
        title: "高中生",
        subtitle: "语数英 + 理化生 + 史地政",
        subjects: [
            LearnSubjectOption(id: "chinese", label: "语文", searchHint: "高中语文 课程"),
            LearnSubjectOption(id: "math", label: "数学", searchHint: "高中数学 高考"),
            LearnSubjectOption(id: "english", label: "英语", searchHint: "高中英语 课程"),
            LearnSubjectOption(id: "physics", label: "物理", searchHint: "高中物理 课程"),
            LearnSubjectOption(id: "chemistry", label: "化学", searchHint: "高中化学 课程"),
            LearnSubjectOption(id: "biology", label: "生物", searchHint: "高中生物 课程"),
            LearnSubjectOption(id: "history", label: "历史", searchHint: "高中历史 课程"),
            LearnSubjectOption(id: "geography", label: "地理", searchHint: "高中地理 课程"),
            LearnSubjectOption(id: "politics", label: "政治", searchHint: "高中政治 课程")
        ]
    )

    static let university = LearnStage(
        id: "university",
        title: "大学生",
        subtitle: "公共课 / 高数 / 计算机 / 文科",
        subjects: [
            LearnSubjectOption(id: "general", label: "通用课程", searchHint: "大学课程"),
            LearnSubjectOption(id: "english", label: "英语", searchHint: "大学英语 四六级"),
            LearnSubjectOption(id: "math", label: "数理类", searchHint: "高等数学 线性代数 概率论"),
            LearnSubjectOption(id: "cs", label: "计算机类", searchHint: "数据结构 计算机组成原理"),
            LearnSubjectOption(id: "liberal", label: "文科类", searchHint: "大学文科 通识课程")
        ]
    )

    static let stages: [LearnStage] = [highSchool, university]

    private static let labelMap: [String: String] = [
        "general": "通用课程", "english": "英语", "math": "数学",
        "cs": "计算机类", "liberal": "文科类",
        "chinese": "语文", "physics": "物理", "chemistry": "化学",
        "biology": "生物", "history": "历史", "geography": "地理", "politics": "政治"
    ]

    static func label(_ subject: String) -> String {
        labelMap[subject] ?? "通用课程"
    }

    static func statusLabel(_ status: String) -> String {
        switch status {
        case "done": return "已学完"
        case "learning": return "学习中"
        default: return "未学"
        }
    }

    static func nextStatus(_ status: String) -> String {
        switch status {
        case "unread": return "learning"
        case "learning": return "done"
        default: return "unread"
        }
    }

    static func detect(_ title: String) -> String {
        let lower = title.lowercased()
        let rules: [(String, [String])] = [
            ("english", ["英语", "english", "单词", "词汇", "语法", "口语", "听力", "四六级", "雅思", "托福"]),
            ("chinese", ["语文", "文言文", "古诗", "作文", "阅读理解"]),
            ("math", ["数学", "导数", "函数", "几何", "代数", "概率", "微积分", "高数", "线性代数"]),
            ("physics", ["物理", "力学", "电磁", "运动学", "牛顿"]),
            ("chemistry", ["化学", "方程式", "元素周期", "有机化学"]),
            ("biology", ["生物", "细胞", "遗传", "生态", "光合作用"]),
            ("history", ["历史", "朝代", "近代史", "古代史"]),
            ("geography", ["地理", "气候", "洋流", "地形", "板块"]),
            ("politics", ["政治", "哲学", "经济生活", "文化生活", "法治"])
        ]
        for (id, keys) in rules where keys.contains(where: { lower.contains($0) }) {
            return id
        }
        return "general"
    }
}
