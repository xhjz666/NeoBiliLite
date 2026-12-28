import Foundation
import UIKit

@MainActor
final class SessionStore {
    static let shared = SessionStore()
    private let d = UserDefaults.standard

    var sessdata: String {
        get { d.string(forKey: "sessdata") ?? "" }
        set { d.set(newValue, forKey: "sessdata") }
    }
    var biliJct: String {
        get { d.string(forKey: "bili_jct") ?? "" }
        set { d.set(newValue, forKey: "bili_jct") }
    }
    var dedeUserId: String {
        get { d.string(forKey: "dede_userid") ?? "" }
        set { d.set(newValue, forKey: "dede_userid") }
    }
    var buvid3: String {
        get { d.string(forKey: "buvid3") ?? "" }
        set { d.set(newValue, forKey: "buvid3") }
    }
    var buvid4: String {
        get { d.string(forKey: "buvid4") ?? "" }
        set { d.set(newValue, forKey: "buvid4") }
    }
    var backendToken: String {
        get { d.string(forKey: "backend_token") ?? "" }
        set { d.set(newValue, forKey: "backend_token") }
    }
    var backendUid: String {
        get { d.string(forKey: "backend_uid") ?? "" }
        set { d.set(newValue, forKey: "backend_uid") }
    }
    var cloudMid: String {
        get { d.string(forKey: "cloud_mid") ?? "" }
        set { d.set(newValue, forKey: "cloud_mid") }
    }
    var pinSet: Bool {
        get { d.bool(forKey: "pin_set") }
        set { d.set(newValue, forKey: "pin_set") }
    }
    /// v3.6.3: 内测身份本地缓存（后端 user:<uid>.beta 为准）。
    var betaUser: Bool {
        get { d.bool(forKey: "beta_user") }
        set { d.set(newValue, forKey: "beta_user") }
    }

    /// v3.6.3: 各 AI 场景自选的模型（summary / ask / learn）。
    /// 返回 nil = 跟随后端默认；模型下架时由调用方回落。
    func modelChoice(_ feature: String) -> String? {
        let v = d.string(forKey: "model_choice_" + feature) ?? ""
        return v.isEmpty ? nil : v
    }

    func setModelChoice(_ feature: String, _ modelId: String?) {
        d.set(modelId ?? "", forKey: "model_choice_" + feature)
    }
    var uname: String {
        get { d.string(forKey: "uname") ?? "" }
        set { d.set(newValue, forKey: "uname") }
    }
    var face: String {
        get { d.string(forKey: "face") ?? "" }
        set { d.set(newValue, forKey: "face") }
    }
    var sign: String {
        get { d.string(forKey: "sign") ?? "" }
        set { d.set(newValue, forKey: "sign") }
    }
    var guest: Bool {
        get { d.bool(forKey: "guest_mode") }
        set { d.set(newValue, forKey: "guest_mode") }
    }

    var isLoggedIn: Bool { !sessdata.isEmpty }
    var isPinSet: Bool { pinSet }

    var biliCookie: String {
        var parts: [String] = []
        if !sessdata.isEmpty { parts.append("SESSDATA=\(sessdata)") }
        if !biliJct.isEmpty { parts.append("bili_jct=\(biliJct)") }
        if !dedeUserId.isEmpty { parts.append("DedeUserID=\(dedeUserId)") }
        return parts.joined(separator: "; ")
    }

    func saveCookies(sessdata: String, biliJct: String, dedeUserId: String) {
        if !sessdata.isEmpty { self.sessdata = sessdata }
        if !biliJct.isEmpty { self.biliJct = biliJct }
        let clean = dedeUserId.trimmingCharacters(in: .whitespacesAndNewlines)
        if !clean.isEmpty && clean != "0" { self.dedeUserId = clean }
        guest = false
    }

    func parseCookieString(_ raw: String) {
        var s = ""
        var j = ""
        var dede = ""
        for part in raw.split(separator: ";") {
            let kv = part.trimmingCharacters(in: .whitespacesAndNewlines)
            guard let eq = kv.firstIndex(of: "=") else { continue }
            let key = String(kv[..<eq]).trimmingCharacters(in: .whitespaces)
            let value = String(kv[kv.index(after: eq)...]).trimmingCharacters(in: .whitespaces)
            switch key {
            case "SESSDATA": s = value
            case "bili_jct": j = value
            case "DedeUserID": dede = value
            default: break
            }
        }
        saveCookies(sessdata: s, biliJct: j, dedeUserId: dede)
    }

    func clearBili() {
        sessdata = ""
        biliJct = ""
        dedeUserId = ""
        uname = ""
        face = ""
        sign = ""
    }

    func clearAll() {
        let keys = [
            "sessdata", "bili_jct", "dede_userid", "backend_token", "backend_uid",
            "cloud_mid", "pin_set", "uname", "face", "sign", "guest_mode"
        ]
        for k in keys { d.removeObject(forKey: k) }
    }
}

struct WatchRecord: Codable {
    var cid: Int64
    var secs: Double
    var duration: Double
    var updated: Double
    var title: String = ""
    /// v3.6.3: 封面地址，给 BiliLearn「继续学习」的横向卡片用；老记录没有这个字段也能解码。
    var pic: String = ""

    private enum CodingKeys: String, CodingKey {
        case cid, secs, duration, updated, title, pic
    }

    init(cid: Int64, secs: Double, duration: Double, updated: Double, title: String = "", pic: String = "") {
        self.cid = cid
        self.secs = secs
        self.duration = duration
        self.updated = updated
        self.title = title
        self.pic = pic
    }

    /// 手写解码：老版本存下来的记录没有 `pic`（甚至没有 `title`）字段，
    /// 缺字段时不能整条解码失败，否则用户的历史记录会一次性全丢。
    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        cid = try c.decode(Int64.self, forKey: .cid)
        secs = try c.decode(Double.self, forKey: .secs)
        duration = try c.decode(Double.self, forKey: .duration)
        updated = try c.decode(Double.self, forKey: .updated)
        title = try c.decodeIfPresent(String.self, forKey: .title) ?? ""
        pic = try c.decodeIfPresent(String.self, forKey: .pic) ?? ""
    }
}

enum WatchStore {
    private static let key = "watch_records"

    static func load() -> [String: WatchRecord] {
        guard let data = UserDefaults.standard.data(forKey: key),
              let map = try? JSONDecoder().decode([String: WatchRecord].self, from: data)
        else { return [:] }
        return map
    }

    static func save(_ map: [String: WatchRecord]) {
        if let data = try? JSONEncoder().encode(map) {
            UserDefaults.standard.set(data, forKey: key)
        }
    }

    static func record(bvid: String, cid: Int64, secs: Double, duration: Double, title: String = "", pic: String = "") {
        var map = load()
        let old = map[bvid]
        map[bvid] = WatchRecord(
            cid: cid, secs: secs, duration: duration,
            updated: Date().timeIntervalSince1970,
            title: title.isEmpty ? (old?.title ?? "") : title,
            pic: pic.isEmpty ? (old?.pic ?? "") : pic
        )
        save(map)
    }

    static func get(_ bvid: String) -> WatchRecord? { load()[bvid] }

    static func recent(limit: Int = 20) -> [(bvid: String, record: WatchRecord)] {
        load().sorted { $0.value.updated > $1.value.updated }.prefix(limit).map { ($0.key, $0.value) }
    }

    static func remove(_ bvid: String) {
        var map = load()
        map.removeValue(forKey: bvid)
        save(map)
    }
}

enum NoteStore {
    static var documents: URL {
        FileManager.default.urls(for: .documentDirectory, in: .userDomainMask)[0]
    }
    static var url: URL { documents.appendingPathComponent("learn_notes.json") }

    static func load() -> [LearnNote] {
        guard let data = try? Data(contentsOf: url),
              let notes = try? JSONDecoder().decode([LearnNote].self, from: data)
        else { return [] }
        return notes
    }

    static func save(_ notes: [LearnNote]) {
        if let data = try? JSONEncoder().encode(notes) {
            try? data.write(to: url, options: .atomic)
        }
    }

    static func add(_ note: LearnNote) {
        var notes = load()
        notes.removeAll { $0.id == note.id }
        notes.insert(note, at: 0)
        save(notes)
    }

    static func update(_ note: LearnNote) {
        var notes = load()
        if let idx = notes.firstIndex(where: { $0.id == note.id }) {
            notes[idx] = note
        } else {
            notes.insert(note, at: 0)
        }
        save(notes)
    }

    static func delete(id: String) {
        save(load().filter { $0.id != id })
    }
}

enum ChatStore {
    static var documents: URL {
        FileManager.default.urls(for: .documentDirectory, in: .userDomainMask)[0]
    }
    static var url: URL { documents.appendingPathComponent("ai_threads.json") }

    static func load() -> [ChatThread] {
        guard let data = try? Data(contentsOf: url),
              let threads = try? JSONDecoder().decode([ChatThread].self, from: data)
        else { return [] }
        return threads
    }

    static func save(_ threads: [ChatThread]) {
        if let data = try? JSONEncoder().encode(threads) {
            try? data.write(to: url, options: .atomic)
        }
    }

    static func thread(id: String) -> ChatThread? {
        load().first { $0.id == id }
    }

    static func upsert(_ thread: ChatThread) {
        var all = load()
        all.removeAll { $0.id == thread.id }
        all.insert(thread, at: 0)
        save(Array(all.prefix(60)))
    }

    static func delete(id: String) {
        save(load().filter { $0.id != id })
    }
}

struct ShotItem: Codable, Identifiable {
    var id: String = UUID().uuidString
    var file: String
    var title: String
    var bvid: String
    var secs: Double
    var createdAt: Date = Date()
}

enum ShotStore {
    static var documents: URL {
        FileManager.default.urls(for: .documentDirectory, in: .userDomainMask)[0]
    }
    static var dir: URL {
        let u = documents.appendingPathComponent("shots", isDirectory: true)
        if !FileManager.default.fileExists(atPath: u.path) {
            try? FileManager.default.createDirectory(at: u, withIntermediateDirectories: true)
        }
        return u
    }
    static var metaURL: URL { documents.appendingPathComponent("shots.json") }

    static func load() -> [ShotItem] {
        guard let data = try? Data(contentsOf: metaURL),
              let items = try? JSONDecoder().decode([ShotItem].self, from: data)
        else { return [] }
        return items
    }

    static func save(_ items: [ShotItem]) {
        if let data = try? JSONEncoder().encode(items) {
            try? data.write(to: metaURL, options: .atomic)
        }
    }

    static func add(image: UIImage, title: String, bvid: String, secs: Double) {
        guard let data = image.jpegData(compressionQuality: 0.9) else { return }
        let fname = UUID().uuidString + ".jpg"
        try? data.write(to: dir.appendingPathComponent(fname))
        var items = load()
        items.insert(ShotItem(file: fname, title: title, bvid: bvid, secs: secs), at: 0)
        save(items)
    }

    static func delete(_ item: ShotItem) {
        try? FileManager.default.removeItem(at: dir.appendingPathComponent(item.file))
        save(load().filter { $0.id != item.id })
    }

    static func image(for item: ShotItem) -> UIImage? {
        UIImage(contentsOfFile: dir.appendingPathComponent(item.file).path)
    }
}
