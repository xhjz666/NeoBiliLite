import Foundation
import SwiftUI

/// 订阅的 UP 主（本地库；游客与登录用户用同一套，和 Android 一致）。
struct SubUp: Codable, Identifiable, Hashable {
    var id: String            // B 站 mid
    var name: String
    var face: String = ""
    var fans: Int64 = 0
    var grp: String = ""
    var addedAt: Double = Date().timeIntervalSince1970
}

/// 本地订阅库：UP 主 + 视频，JSON 存 Documents。
enum SubscriptionStore {
    private static var dir: URL {
        FileManager.default.urls(for: .documentDirectory, in: .userDomainMask)[0]
    }
    private static var upsURL: URL { dir.appendingPathComponent("sub_ups.json") }
    private static var vidsURL: URL { dir.appendingPathComponent("sub_videos.json") }

    static func loadUps() -> [SubUp] { read([SubUp].self, upsURL) ?? [] }
    static func saveUps(_ v: [SubUp]) { write(v, upsURL) }
    static func loadVideos() -> [Video] { read([Video].self, vidsURL) ?? [] }
    static func saveVideos(_ v: [Video]) { write(v, vidsURL) }

    private static func read<T: Codable>(_ t: T.Type, _ url: URL) -> T? {
        guard let data = try? Data(contentsOf: url) else { return nil }
        return try? JSONDecoder().decode(t, from: data)
    }
    private static func write<T: Codable>(_ v: T, _ url: URL) {
        guard let data = try? JSONEncoder().encode(v) else { return }
        try? data.write(to: url, options: .atomic)
    }
}

/// 订阅数据模型：与 Android HomeViewModel 的订阅部分一一对应。
@MainActor
final class SubscriptionModel: ObservableObject {
    @Published var ups: [SubUp] = []
    @Published var videos: [Video] = []
    @Published var checking = false
    @Published var syncing = false
    @Published var newCount = 0
    @Published var updateFailed = false
    @Published var msg = ""

    private let bili: BiliApi

    init(bili: BiliApi) {
        self.bili = bili
        ups = SubscriptionStore.loadUps()
        videos = SubscriptionStore.loadVideos()
    }

    func persist() {
        SubscriptionStore.saveUps(ups)
        SubscriptionStore.saveVideos(videos)
    }

    /// 拉某个 UP 的全部投稿（最多 maxPages 页，每页 30）。
    func fetchAll(mid: String, maxPages: Int = 20) async throws -> [Video] {
        var out: [Video] = []
        var pn = 1
        while pn <= maxPages {
            let res = try await bili.userVideos(mid: mid, pn: pn)
            let list = res.videos
            if list.isEmpty { break }
            out.append(contentsOf: list)
            if res.total > 0 && out.count >= res.total { break }
            if list.count < 30 { break }
            pn += 1
        }
        var seen = Set<String>()
        return out.filter { seen.insert($0.bvid).inserted }
    }

    func addUp(_ up: SubUp) async {
        if ups.contains(where: { $0.id == up.id }) {
            msg = "\(up.name) 已在订阅中"
            return
        }
        var u = up
        u.addedAt = Date().timeIntervalSince1970
        ups.append(u)
        persist()
        await sync(up: u)
    }

    func sync(up: SubUp) async {
        syncing = true
        msg = "同步 \(up.name) …"
        defer { syncing = false }
        do {
            let all = try await fetchAll(mid: up.id)
            if all.isEmpty {
                msg = "该 UP 暂无公开视频"
                return
            }
            merge(all)
            msg = "已同步 \(all.count) 个视频"
        } catch {
            msg = "同步失败：\(error.localizedDescription)"
        }
    }

    func removeUp(_ up: SubUp) {
        ups.removeAll { $0.id == up.id }
        videos.removeAll { $0.upId == up.id }
        persist()
    }

    func rename(up: SubUp, to name: String) {
        guard let idx = ups.firstIndex(where: { $0.id == up.id }) else { return }
        ups[idx].name = name
        persist()
    }

    private func merge(_ fresh: [Video]) {
        var map: [String: Video] = [:]
        for v in videos { map[v.bvid] = v }
        for v in fresh { map[v.bvid] = v }
        videos = Array(map.values).sorted { $0.pubdate > $1.pubdate }
        persist()
    }

    /// 检查更新：每个 UP 只取近期投稿（与 Android 一致，避免启动全量同步）。
    func checkUpdates() async {
        guard !checking, !syncing, !ups.isEmpty else { return }
        checking = true
        updateFailed = false
        newCount = 0
        defer { checking = false }
        var added = 0
        for u in ups {
            do {
                let fresh = try await fetchAll(mid: u.id, maxPages: 3)
                let existing = Set(videos.filter { $0.upId == u.id }.map { $0.bvid })
                let newOnes = fresh.filter { !existing.contains($0.bvid) }
                added += newOnes.count
                if !newOnes.isEmpty { merge(newOnes) }
            } catch {
                updateFailed = true
            }
        }
        newCount = added
    }

    func upName(_ id: String) -> String {
        ups.first { $0.id == id }?.name ?? ""
    }
}
