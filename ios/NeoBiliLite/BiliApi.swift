import Foundation
import CryptoKit

enum WbiSign {
    private static let mixinTab: [Int] = [
        46, 47, 18, 2, 53, 8, 23, 32, 15, 50, 10, 31, 58, 3, 45, 35, 27, 43, 5, 49,
        33, 9, 42, 19, 29, 28, 14, 39, 12, 38, 41, 13, 37, 48, 7, 16, 24, 55, 40, 61,
        26, 17, 0, 1, 60, 51, 30, 4, 22, 25, 54, 21, 56, 59, 6, 63, 57, 62, 11, 36,
        20, 34, 44, 52
    ]

    static func md5(_ s: String) -> String {
        let digest = Insecure.MD5.hash(data: Data(s.utf8))
        return digest.map { String(format: "%02x", $0) }.joined()
    }

    private static func percentEncode(_ s: String) -> String {
        var out = ""
        for b in s.utf8 {
            let c = Int(b)
            let unreserved = (c >= 97 && c <= 122) || (c >= 65 && c <= 90) ||
                (c >= 48 && c <= 57) || c == 45 || c == 95 || c == 46 || c == 126
            if unreserved {
                out.append(Character(UnicodeScalar(UInt8(c))))
            } else {
                out += String(format: "%%%02X", c)
            }
        }
        return out
    }

    static func mixinKey(imgKey: String, subKey: String) -> String {
        let raw = imgKey + subKey
        let chars = Array(raw)
        var out = ""
        for i in mixinTab where i < chars.count {
            out.append(chars[i])
        }
        return String(out.prefix(32))
    }

    private static func randomB64(_ n: Int) -> String {
        var bytes = [UInt8](repeating: 0, count: n)
        for i in 0..<n { bytes[i] = UInt8.random(in: 0...255) }
        return Data(bytes).base64EncodedString()
    }

    static func sign(_ params: [String: String], imgKey: String, subKey: String) -> String {
        let mixin = mixinKey(imgKey: imgKey, subKey: subKey)
        var p: [String: String] = [:]
        for (k, v) in params where k != "wts" && k != "w_rid" { p[k] = v }
        let w = Int.random(in: 1000...5000)
        let h = Int.random(in: 1000...5000)
        let o1 = Int.random(in: 100...900)
        let o2 = Int.random(in: 100...900)
        p["dm_img_list"] = "[]"
        p["dm_img_str"] = randomB64(32)
        p["dm_cover_img_str"] = randomB64(48)
        p["dm_img_inter"] = "{\"ds\":[],\"wh\":[\(w),\(h),10],\"of\":[\(o1),\(o2),\(o1)]}"
        p["wts"] = "\(Int(Date().timeIntervalSince1970))"
        let keys = p.keys.sorted()
        let query = keys.map { "\(percentEncode($0))=\(percentEncode(p[$0] ?? ""))" }.joined(separator: "&")
        let wrid = md5(query + mixin)
        return query + "&w_rid=" + wrid
    }
}

final class DanmakuXMLParser: NSObject, XMLParserDelegate {
    private var items: [DanmakuItem] = []
    private var currentP = ""
    private var currentText = ""
    private var inD = false

    func parse(data: Data) -> [DanmakuItem] {
        let parser = XMLParser(data: data)
        parser.delegate = self
        parser.parse()
        return items
    }

    func parser(_ parser: XMLParser, didStartElement elementName: String, namespaceURI: String?, qualifiedName qName: String?, attributes attributeDict: [String: String] = [:]) {
        if elementName == "d" {
            inD = true
            currentP = attributeDict["p"] ?? ""
            currentText = ""
        }
    }

    func parser(_ parser: XMLParser, foundCharacters string: String) {
        if inD { currentText += string }
    }

    func parser(_ parser: XMLParser, didEndElement elementName: String, namespaceURI: String?, qualifiedName qName: String?) {
        if elementName == "d" && inD {
            inD = false
            let parts = currentP.split(separator: ",")
            if parts.count >= 4 {
                let t = Double(String(parts[0])) ?? 0
                let mode = Int(String(parts[1])) ?? 1
                let color = UInt32(String(parts[3])) ?? 0xFFFFFF
                let text = currentText.trimmingCharacters(in: .whitespacesAndNewlines)
                if !text.isEmpty {
                    items.append(DanmakuItem(time: t, mode: mode, color: color, text: text))
                }
            }
        }
    }
}

@MainActor
final class BiliApi {
    static let ua = "Mozilla/5.0 (iPhone; CPU iPhone OS 17_0 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/17.0 Mobile/15E148 Safari/604.1"

    private var buvid3 = ""
    private var buvid4 = ""
    private var imgKey = ""
    private var subKey = ""
    private var wbiAt: TimeInterval = 0
    private let session: URLSession

    init() {
        let cfg = URLSessionConfiguration.default
        cfg.timeoutIntervalForRequest = 15
        cfg.timeoutIntervalForResource = 30
        cfg.httpShouldSetCookies = false
        cfg.httpCookieAcceptPolicy = .never
        cfg.requestCachePolicy = .reloadIgnoringLocalCacheData
        session = URLSession(configuration: cfg)
    }

    private func fullCookie() -> String {
        var parts: [String] = []
        if !buvid3.isEmpty { parts.append("buvid3=\(buvid3)") }
        if !buvid4.isEmpty { parts.append("buvid4=\(buvid4)") }
        let ck = SessionStore.shared.biliCookie
        if !ck.isEmpty { parts.append(ck) }
        return parts.joined(separator: "; ")
    }

    func ensureBuvid() async {
        if !buvid3.isEmpty && !buvid4.isEmpty { return }
        let store = SessionStore.shared
        if buvid3.isEmpty { buvid3 = store.buvid3 }
        if buvid4.isEmpty { buvid4 = store.buvid4 }
        if !buvid3.isEmpty && !buvid4.isEmpty { return }
        var req = URLRequest(url: URL(string: "https://api.bilibili.com/x/frontend/finger/spi")!)
        req.httpMethod = "GET"
        req.setValue(BiliApi.ua, forHTTPHeaderField: "User-Agent")
        req.setValue("https://www.bilibili.com/", forHTTPHeaderField: "Referer")
        req.setValue("https://www.bilibili.com", forHTTPHeaderField: "Origin")
        guard let (data, _) = try? await session.data(for: req),
              let j = (try? JSONSerialization.jsonObject(with: data)) as? JSON,
              let d = j.jobj("data") else { return }
        let b3 = d.jstr("b_3")
        let b4 = d.jstr("b_4")
        if !b3.isEmpty { buvid3 = b3; store.buvid3 = b3 }
        if !b4.isEmpty { buvid4 = b4; store.buvid4 = b4 }
    }

    private func makeGetRequest(_ urlString: String, referer: String? = nil, space: Bool = false) -> URLRequest? {
        guard let url = URL(string: urlString) else { return nil }
        var req = URLRequest(url: url)
        req.httpMethod = "GET"
        req.timeoutInterval = 12
        req.setValue(BiliApi.ua, forHTTPHeaderField: "User-Agent")
        req.setValue(referer ?? (space ? "https://space.bilibili.com/" : "https://www.bilibili.com/"), forHTTPHeaderField: "Referer")
        req.setValue("https://www.bilibili.com", forHTTPHeaderField: "Origin")
        let ck = fullCookie()
        if !ck.isEmpty { req.setValue(ck, forHTTPHeaderField: "Cookie") }
        return req
    }

    private func getRaw(_ urlString: String, referer: String? = nil, space: Bool = false) async throws -> JSON {
        guard let req = makeGetRequest(urlString, referer: referer, space: space) else {
            throw AppError("地址无效")
        }
        let (data, resp) = try await session.data(for: req)
        guard let http = resp as? HTTPURLResponse, (200...299).contains(http.statusCode) else {
            throw AppError("B站接口请求失败")
        }
        guard let obj = (try? JSONSerialization.jsonObject(with: data)) as? JSON else {
            throw AppError("B站返回格式异常")
        }
        return obj
    }

    func get(_ urlString: String, referer: String? = nil, space: Bool = false) async throws -> JSON {
        await ensureBuvid()
        return try await getRaw(urlString, referer: referer, space: space)
    }

    // MARK: - WBI

    private func keyFromURL(_ u: String) -> String {
        if let idx = u.range(of: "wbi/") {
            let rest = u[idx.upperBound...]
            let base = rest.split(separator: ".").first ?? ""
            return String(base.prefix(32))
        }
        let base = u.split(separator: "/").last?.split(separator: ".").first ?? ""
        return String(base.prefix(32))
    }

    private func fetchWbiKeys() async {
        guard let j = try? await getRaw("https://api.bilibili.com/x/web-interface/nav"),
              let wbi = j.jobj("data")?.jobj("wbi_img") else { return }
        let ik = keyFromURL(wbi.jstr("img_url"))
        let sk = keyFromURL(wbi.jstr("sub_url"))
        if !ik.isEmpty && !sk.isEmpty {
            imgKey = ik
            subKey = sk
            wbiAt = Date().timeIntervalSince1970
        }
    }

    private func wbiGet(_ path: String, _ params: [String: String], space: Bool = false) async throws -> JSON {
        if imgKey.isEmpty || Date().timeIntervalSince1970 - wbiAt > 86400 {
            await fetchWbiKeys()
        }
        let q = WbiSign.sign(params, imgKey: imgKey, subKey: subKey)
        return try await get(path + "?" + q, space: space)
    }

    // MARK: - Login

    func nav() async throws -> NavInfo {
        let j = try await get("https://api.bilibili.com/x/web-interface/nav")
        let d = j.jobj("data") ?? [:]
        let ok = j.jint("code") == 0 && d.jbool("isLogin")
        return NavInfo(
            isLogin: ok,
            uname: d.jstr("uname"),
            mid: d.jstr("mid"),
            face: d.jstr("face"),
            sign: d.jstr("sign")
        )
    }

    func qrcodeGenerate() async throws -> QRCodeInfo {
        let j = try await get("https://passport.bilibili.com/x/passport-login/web/qrcode/generate")
        guard j.jint("code") == 0, let d = j.jobj("data") else {
            throw AppError(j.jstr("message").isEmpty ? "二维码生成失败" : j.jstr("message"))
        }
        let url = d.jstr("url")
        let key = d.jstr("qrcode_key")
        if url.isEmpty || key.isEmpty { throw AppError("二维码生成失败") }
        return QRCodeInfo(url: url, key: key)
    }

    func qrcodePoll(key: String) async throws -> QRPollResult {
        let encoded = key.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? key
        let urlString = "https://passport.bilibili.com/x/passport-login/web/qrcode/poll?qrcode_key=\(encoded)"
        guard let req = makeGetRequest(urlString) else { throw AppError("地址无效") }
        let (data, resp) = try await session.data(for: req)
        let http = resp as? HTTPURLResponse
        guard let obj = (try? JSONSerialization.jsonObject(with: data)) as? JSON else {
            throw AppError("二维码状态解析失败")
        }
        let d = obj.jobj("data") ?? [:]
        let code = d.jint("code")
        var sess = ""
        var jct = ""
        var dede = ""
        let urlField = d.jstr("url")
        if !urlField.isEmpty, let comps = URLComponents(string: urlField) {
            for item in comps.queryItems ?? [] {
                let v = item.value ?? ""
                switch item.name {
                case "SESSDATA": sess = v
                case "bili_jct": jct = v
                case "DedeUserID": dede = v
                default: break
                }
            }
        }
        if sess.isEmpty, let headers = http?.allHeaderFields as? [String: String] {
            let cookies = HTTPCookie.cookies(withResponseHeaderFields: headers, for: URL(string: "https://www.bilibili.com")!)
            for c in cookies {
                switch c.name {
                case "SESSDATA": sess = c.value
                case "bili_jct": jct = c.value
                case "DedeUserID": dede = c.value
                default: break
                }
            }
        }
        return QRPollResult(code: code, message: d.jstr("message"), sessdata: sess, biliJct: jct, dedeUserId: dede)
    }

    // MARK: - Video

    func videoView(bvid: String) async throws -> (video: Video, pages: [PlayPage]) {
        let j = try await get("https://api.bilibili.com/x/web-interface/view?bvid=\(bvid)")
        guard j.jint("code") == 0, let d = j.jobj("data") else {
            let msg = j.jstr("message")
            throw AppError(msg.isEmpty ? "视频信息获取失败" : msg)
        }
        let owner = d.jobj("owner") ?? [:]
        let stat = d.jobj("stat") ?? [:]
        let pages = d.jarr("pages").map { p in
            PlayPage(cid: p.jlong("cid"), page: p.jint("page"), part: p.jstr("part"), duration: p.jint("duration"))
        }
        let v = Video(
            id: d.jlong("aid"),
            bvid: bvid,
            cid: d.jlong("cid"),
            upId: owner.jstr("mid"),
            upName: owner.jstr("name"),
            title: d.jstr("title"),
            durationSec: d.jint("duration"),
            pic: d.jstr("pic"),
            playCount: stat.jlong("view"),
            pubdate: d.jlong("pubdate"),
            desc: d.jstr("desc")
        )
        return (v, pages)
    }

    func pagelist(bvid: String) async throws -> [PlayPage] {
        let j = try await get("https://api.bilibili.com/x/player/pagelist?bvid=\(bvid)")
        return j.jarr("data").map { p in
            PlayPage(cid: p.jlong("cid"), page: p.jint("page"), part: p.jstr("part"), duration: p.jint("duration"))
        }
    }

    func recommendFeed(ps: Int = 12, freshIdx: Int = 1) async -> [Video] {
        let params: [String: String] = [
            "ps": "\(ps)", "fresh_type": "4", "feed_version": "V8",
            "fresh_idx": "\(freshIdx)", "fresh_idx_1h": "\(freshIdx)",
            "brush": "\(freshIdx)", "homepage_ver": "1", "screen": "1"
        ]
        guard let j = try? await wbiGet("https://api.bilibili.com/x/web-interface/wbi/index/top/feed/rcmd", params) else {
            return []
        }
        let items = j.jobj("data")?.jarr("item") ?? []
        return items.compactMap { BiliParser.video(fromFeed: $0) }
    }

    func searchVideo(keyword: String) async throws -> [Video] {
        let j = try await wbiGet(
            "https://api.bilibili.com/x/web-interface/wbi/search/type",
            ["search_type": "video", "keyword": keyword]
        )
        if j.jint("code") != 0 {
            let msg = j.jstr("message")
            if !msg.isEmpty { throw AppError(msg) }
            return []
        }
        let items = j.jobj("data")?.jarr("result") ?? []
        return items.compactMap { BiliParser.video(fromSearch: $0) }
    }

    func popular(pn: Int = 1, ps: Int = 20) async -> [Video] {
        guard let j = try? await get("https://api.bilibili.com/x/web-interface/popular?ps=\(ps)&pn=\(pn)") else {
            return []
        }
        let items = j.jobj("data")?.jarr("list") ?? []
        return items.compactMap { BiliParser.video(fromFeed: $0) }
    }

    func weeklyList() async -> [(number: Int, subject: String)] {
        guard let j = try? await get("https://api.bilibili.com/x/web-interface/popular/series/list") else {
            return []
        }
        let list = j.jobj("data")?.jarr("list") ?? []
        return list.map { (number: $0.jint("number"), subject: $0.jstr("subject")) }
    }

    func weeklyOne(number: Int) async -> [Video] {
        guard let j = try? await get("https://api.bilibili.com/x/web-interface/popular/series/one?number=\(number)") else {
            return []
        }
        let list = j.jobj("data")?.jarr("archives") ?? []
        return list.compactMap { BiliParser.video(fromFeed: $0) }
    }

    func related(bvid: String) async -> [Video] {
        guard let j = try? await get("https://api.bilibili.com/x/web-interface/archive/related?bvid=\(bvid)") else {
            return []
        }
        return j.jarr("data").compactMap { BiliParser.video(fromFeed: $0) }
    }

    // MARK: - UP 主 / 订阅

    /// UP 主投稿列表。优先 WBI `space/wbi/arc/search`（最小参数集，实测不会被风控），
    /// 失败回退非 WBI `space/arc/list`（返回 data.archives）。
    func userVideos(mid: String, pn: Int = 1, ps: Int = 30) async throws -> (videos: [Video], total: Int) {
        let params: [String: String] = [
            "mid": mid, "pn": "\(pn)", "ps": "\(ps)", "order": "pubdate"
        ]
        var data: JSON?
        if let w = try? await wbiGet("https://api.bilibili.com/x/space/wbi/arc/search", params, space: true),
           w.jint("code") == 0 {
            data = w.jobj("data")
        } else if let g = try? await get(
            "https://api.bilibili.com/x/space/arc/list?mid=\(mid)&pn=\(pn)&ps=\(ps)&order=pubdate",
            space: true
        ), g.jint("code") == 0 {
            data = g.jobj("data")
        }
        guard let data = data else {
            throw AppError("获取 UP 主视频失败，可能被风控，请稍后重试")
        }
        var list = data.jobj("list")?.jarr("vlist") ?? []
        if list.isEmpty { list = data.jarr("archives") }
        if list.isEmpty { list = data.jarr("vlist") }
        var total = data.jobj("page")?.jint("count") ?? 0
        if total == 0 { total = data.jint("count") }
        if total == 0 { total = data.jint("total_count") }

        let videos: [Video] = list.compactMap { o in
            let bvid = o.jstr("bvid")
            if bvid.isEmpty { return nil }
            let author = o.jobj("author") ?? [:]
            let dur = o.jint("duration")
            let created = o.jlong("created")
            return Video(
                id: o.jlong("aid"),
                bvid: bvid,
                cid: 0,
                upId: mid,
                upName: author.jstr("name"),
                title: stripHTML(o.jstr("title")),
                durationSec: dur > 0 ? dur : parseDurationText(o.jstr("length")),
                pic: fixURL(o.jstr("pic")),
                playCount: o.jlong("play"),
                pubdate: created != 0 ? created : o.jlong("pubdate"),
                desc: o.jstr("description")
            )
        }
        return (videos, total)
    }

    /// 搜索 UP 主（带粉丝数，防止选错）。
    func searchUps(keyword: String) async throws -> [SubUp] {
        let j = try await wbiGet(
            "https://api.bilibili.com/x/web-interface/wbi/search/type",
            ["search_type": "bili_user", "keyword": keyword, "page": "1"]
        )
        guard j.jint("code") == 0 else {
            let m = j.jstr("message")
            throw AppError(m.isEmpty ? "搜索 UP 主失败" : m)
        }
        let items = j.jobj("data")?.jarr("result") ?? []
        return items.compactMap { o in
            let mid = o.jstr("mid")
            if mid.isEmpty { return nil }
            return SubUp(
                id: mid,
                name: stripHTML(o.jstr("uname")),
                face: fixURL(o.jstr("upic")),
                fans: o.jlong("fans")
            )
        }
    }

    /// B 站关注列表（用于一键导入订阅；需要登录）。
    func followings(mid: String, pn: Int = 1) async throws -> [SubUp] {
        let j = try await get(
            "https://api.bilibili.com/x/relation/followings?vmid=\(mid)&pn=\(pn)&ps=50&order=desc"
        )
        guard j.jint("code") == 0 else {
            let m = j.jstr("message")
            throw AppError(m.isEmpty ? "获取关注列表失败" : m)
        }
        return (j.jobj("data")?.jarr("list") ?? []).compactMap { o in
            let id = o.jstr("mid")
            if id.isEmpty { return nil }
            return SubUp(id: id, name: o.jstr("uname"), face: fixURL(o.jstr("face")))
        }
    }

    // MARK: - Play stream

    private func isEdgeNode(_ urlString: String) -> Bool {
        guard let host = URL(string: urlString)?.host?.lowercased() else { return true }
        if host.contains("mcdn") || host.contains("szbdyd") || host.contains("edge") { return true }
        if host.hasPrefix("cn-") || host.contains(".cn-") { return true }
        return false
    }

    private func pickDashUrl(_ o: JSON) -> String? {
        var base = o.jstr("baseUrl")
        if base.isEmpty { base = o.jstr("base_url") }
        var backups: [String] = []
        for listKey in ["backupUrl", "backup_url"] {
            for item in o.jarrAny(listKey) {
                if let s = item as? String, !s.isEmpty { backups.append(s) }
            }
        }
        let all = ([base] + backups).filter { !$0.isEmpty }
        return all.first { !isEdgeNode($0) } ?? all.first
    }

    private func dashTracks(_ dash: JSON?, _ key: String) -> [JSON] {
        dash?.jarr(key) ?? []
    }

    private func pickDashVideoTrack(_ list: [JSON], qn: Int) -> JSON? {
        if list.isEmpty { return nil }
        let ids = Array(Set(list.map { $0.jint("id") }.filter { $0 > 0 })).sorted()
        if ids.isEmpty { return list.max { $0.jlong("bandwidth") < $1.jlong("bandwidth") } }
        let targetId: Int
        if qn > 0 {
            targetId = ids.last(where: { $0 <= qn }) ?? ids.first ?? 0
        } else {
            targetId = ids.last ?? 0
        }
        let tier = list.filter { $0.jint("id") == targetId }
        func best(_ codec: Int) -> JSON? {
            tier.filter { $0.jint("codecid") == codec }.max { $0.jlong("bandwidth") < $1.jlong("bandwidth") }
        }
        return best(7) ?? best(12) ?? best(13) ?? tier.max { $0.jlong("bandwidth") < $1.jlong("bandwidth") }
    }

    private func pickDashAudioTrack(_ list: [JSON]) -> JSON? {
        if list.isEmpty { return nil }
        let aac = list.filter { $0.jstr("codecs").hasPrefix("mp4a") || $0.jint("codecid") == 0 }
        return (aac.isEmpty ? list : aac).max { $0.jlong("bandwidth") < $1.jlong("bandwidth") }
    }

    private func dashHasQuality(_ dash: JSON?, _ qn: Int) -> Bool {
        dashTracks(dash, "video").contains { $0.jint("id") == qn }
    }

    private func acceptHasQuality(_ data: JSON?, _ qn: Int) -> Bool {
        (data?.jarrAny("accept_quality") ?? []).contains { jsonInt($0) == qn }
    }

    /// v3.6.2：取流改为「durl 渐进式 MP4 为主源 + WBI DASH 备选」，与 Android v3.6.1 对齐。
    ///
    /// 旧版以 DASH（音视频两条独立 fMP4）为主源，AVPlayer 必须先用 AVMutableComposition
    /// 把两条轨合成，真机上经常合成失败或一直停在加载中 —— 表现就是「所有视频都看不了」。
    /// 现在先请求 durl（platform=html5, fnval=0，单文件 MP4、音视频合一，AVPlayer 直接播），
    /// DASH 只作为清晰度列表来源和备用线路。
    func playStream(bvid: String, cid: Int64, qn: Int = 64) async throws -> StreamInfo {
        await ensureBuvid()
        let qnPart = qn > 0 ? "&qn=\(qn)" : ""
        let durlURL = "https://api.bilibili.com/x/player/playurl?bvid=\(bvid)&cid=\(cid)\(qnPart)&fnver=0&fourk=1&fnval=0&platform=html5"
        let wbiBase: [String: String] = [
            "bvid": bvid,
            "cid": "\(cid)",
            "fnval": "4048",
            "fourk": "1",
            "fnver": "0",
            "try_look": "1",
            "gaia_source": "pre-load",
            "isGaiaAvoided": "true",
            "web_location": "1315873",
            "voice_balance": "1"
        ]

        var durlData: JSON?
        var wbiData: JSON?
        var wbiDash: JSON?
        var failMsg = ""

        // ① durl：主源
        if let j = try? await get(durlURL) {
            if j.jint("code") == 0 {
                durlData = j.jobj("data")
            } else {
                failMsg = j.jstr("message")
            }
        }

        // ② WBI DASH：清晰度列表 + 备用线路（失败不影响主源播放）
        if let j = try? await wbiGet("https://api.bilibili.com/x/player/wbi/playurl",
                                     wbiBase.merging(["qn": "129"]) { $1 }, space: false),
           j.jint("code") == 0 {
            wbiData = j.jobj("data")
            wbiDash = wbiData?.jobj("dash")
        } else if failMsg.isEmpty {
            failMsg = "播放地址获取失败"
        }

        // 目标清晰度不在首批轨道里但接口声明支持 → 补拉合并
        if var dash = wbiDash, qn > 0, !dashHasQuality(dash, qn), acceptHasQuality(wbiData, qn) {
            if let j2 = try? await wbiGet("https://api.bilibili.com/x/player/wbi/playurl",
                                          wbiBase.merging(["qn": "\(qn)"]) { $1 }, space: false),
               j2.jint("code") == 0, let d2 = j2.jobj("data")?.jobj("dash") {
                var vids = dash.jarr("video")
                let seen = Set(vids.map { "\($0.jint("id")):\($0.jstr("codecs")):\($0.jlong("bandwidth"))" })
                for v in d2.jarr("video")
                where !seen.contains("\(v.jint("id")):\(v.jstr("codecs")):\(v.jlong("bandwidth"))") {
                    vids.append(v)
                }
                dash["video"] = vids
                var auds = dash.jarr("audio")
                let seenA = Set(auds.map { "\($0.jint("id")):\($0.jlong("bandwidth"))" })
                for a in d2.jarr("audio")
                where !seenA.contains("\(a.jint("id")):\(a.jlong("bandwidth"))") {
                    auds.append(a)
                }
                dash["audio"] = auds
                wbiDash = dash
            }
        }

        // DASH 候选（备用线路）
        var dashMain = ""
        var dashBackups: [String] = []
        if let dash = wbiDash, !dashTracks(dash, "video").isEmpty,
           let vTrack = pickDashVideoTrack(dashTracks(dash, "video"), qn: qn),
           let vUrl = pickDashUrl(vTrack) {
            let aUrl = pickDashAudioTrack(dashTracks(dash, "audio")).flatMap { pickDashUrl($0) } ?? ""
            dashMain = aUrl.isEmpty ? vUrl : "dash:\(vUrl)|\(aUrl)"
            var vAlts: [String] = []
            for key in ["backupUrl", "backup_url"] {
                for item in vTrack.jarrAny(key) {
                    if let s = item as? String, !s.isEmpty { vAlts.append(s) }
                }
            }
            for alt in vAlts.prefix(3) {
                dashBackups.append(aUrl.isEmpty ? alt : "dash:\(alt)|\(aUrl)")
            }
        }

        // durl 候选：正式 CDN 优先，PCDN/边缘节点排后面
        var durlCands: [String] = []
        if let obj = durlData?.jarr("durl").first {
            let u = obj.jstr("url")
            if !u.isEmpty { durlCands.append(u) }
            for item in obj.jarrAny("backup_url") {
                if let s = item as? String, !s.isEmpty, !durlCands.contains(s) { durlCands.append(s) }
            }
        }
        let orderedDurl = durlCands.filter { !isEdgeNode($0) } + durlCands.filter { isEdgeNode($0) }

        var videoUrl = ""
        var audioUrl = ""
        var backups: [String] = []
        var metaData: JSON? = durlData ?? wbiData

        if let first = orderedDurl.first {
            videoUrl = first
            audioUrl = ""
            for alt in orderedDurl.dropFirst().prefix(3) { backups.append(alt) }
            if !dashMain.isEmpty { backups.append(dashMain) }
            backups.append(contentsOf: dashBackups)
        } else if !dashMain.isEmpty {
            // 只有 DASH 的视频（部分新视频 / 互动视频）才退回分离音视频流
            let body = dashMain.hasPrefix("dash:") ? String(dashMain.dropFirst(5)) : dashMain
            let parts = body.split(separator: "|", maxSplits: 1).map(String.init)
            videoUrl = parts.first ?? ""
            audioUrl = parts.count > 1 ? parts[1] : ""
            backups.append(dashMain)
            backups.append(contentsOf: dashBackups)
            metaData = wbiData
        }

        if videoUrl.isEmpty {
            throw AppError(failMsg.isEmpty ? "获取播放地址失败，可能被风控，请稍后重试" : failMsg)
        }

        func qualityList(_ src: JSON?) -> [Int] {
            guard let src = src else { return [] }
            return src.jarrAny("accept_quality").map { jsonInt($0) }.filter { $0 > 0 }
        }
        func descList(_ src: JSON?) -> [String] {
            guard let src = src else { return [] }
            return src.jarrAny("accept_description").compactMap { $0 as? String }
        }
        var aq = qualityList(metaData)
        if aq.isEmpty { aq = qualityList(wbiData) }
        var ad = descList(metaData)
        if ad.isEmpty { ad = descList(wbiData) }

        return StreamInfo(
            videoUrl: videoUrl,
            audioUrl: audioUrl,
            backups: Array(backups.prefix(6)),
            dashSrc: audioUrl.isEmpty ? dashMain : "",
            acceptQuality: aq,
            acceptDesc: ad
        )
    }

    // MARK: - Subtitles

    func subtitleTracks(bvid: String, cid: Int64) async -> [SubtitleTrack] {
        await ensureBuvid()
        var list: [JSON] = []
        if let view = try? await videoView(bvid: bvid) {
            let aid = view.video.id
            if let j = try? await wbiGet(
                "https://api.bilibili.com/x/player/wbi/v2",
                [
                    "aid": "\(aid)", "bvid": bvid, "cid": "\(cid)",
                    "platform": "web", "web_location": "1550101"
                ]
            ), j.jint("code") == 0 {
                list = j.jobj("data")?.jobj("subtitle")?.jarr("subtitles") ?? []
            }
        }
        if list.isEmpty, let j2 = try? await get("https://api.bilibili.com/x/player/v2?bvid=\(bvid)&cid=\(cid)") {
            list = j2.jobj("data")?.jobj("subtitle")?.jarr("subtitles") ?? []
        }
        return list.compactMap { o in
            var u = o.jstr("subtitle_url")
            if u.isEmpty { u = o.jstr("subtitle_url_v2") }
            if u.isEmpty { return nil }
            let lan = o.jstr("lan")
            let aiType = o.jint("ai_type")
            return SubtitleTrack(lan: lan, lanDoc: o.jstr("lan_doc"), url: u, aiType: aiType)
        }
    }

    func fetchSubtitle(urlString: String) async throws -> [SubtitleCue] {
        let full = fixURL(urlString)
        guard let url = URL(string: full) else { throw AppError("字幕地址无效") }
        var req = URLRequest(url: url)
        req.httpMethod = "GET"
        req.timeoutInterval = 15
        req.setValue(BiliApi.ua, forHTTPHeaderField: "User-Agent")
        req.setValue("https://www.bilibili.com/", forHTTPHeaderField: "Referer")
        req.setValue("https://www.bilibili.com", forHTTPHeaderField: "Origin")
        let ck = fullCookie()
        if !ck.isEmpty { req.setValue(ck, forHTTPHeaderField: "Cookie") }
        let (data, _) = try await session.data(for: req)
        guard let j = (try? JSONSerialization.jsonObject(with: data)) as? JSON else {
            throw AppError("字幕解析失败")
        }
        return j.jarr("body").map { b in
            SubtitleCue(from: b.jdouble("from"), to: b.jdouble("to"), content: b.jstr("content"))
        }
    }

    /// 拉取整段讲稿，带 [MM:SS] 时间戳，供 AI 总结/学习笔记使用。
    func transcript(bvid: String, cid: Int64) async -> String {
        let tracks = await subtitleTracks(bvid: bvid, cid: cid)
        guard let track = tracks.first(where: { $0.lan.contains("zh") || $0.lan.contains("ai-zh") }) ?? tracks.first else {
            return ""
        }
        guard let cues = try? await fetchSubtitle(urlString: track.url) else { return "" }
        return cues.map { "[\(formatDuration(Int($0.from)))] \($0.content)" }.joined(separator: "\n")
    }

    // MARK: - Danmaku

    func danmaku(cid: Int64) async -> [DanmakuItem] {
        guard let url = URL(string: "https://comment.bilibili.com/\(cid).xml") else { return [] }
        var req = URLRequest(url: url)
        req.httpMethod = "GET"
        req.timeoutInterval = 12
        req.setValue(BiliApi.ua, forHTTPHeaderField: "User-Agent")
        req.setValue("https://www.bilibili.com/", forHTTPHeaderField: "Referer")
        guard let (data, _) = try? await session.data(for: req) else { return [] }
        let parser = DanmakuXMLParser()
        return parser.parse(data: data).sorted { $0.time < $1.time }
    }
}
