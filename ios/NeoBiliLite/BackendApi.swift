import Foundation

struct BackendError: LocalizedError {
    let status: Int
    let message: String
    var errorDescription: String? { message }
}

@MainActor
final class BackendApi {
    static let baseURL = "https://api.375969.xyz"

    private let session: URLSession

    init() {
        let cfg = URLSessionConfiguration.default
        cfg.timeoutIntervalForRequest = 120
        cfg.timeoutIntervalForResource = 600
        cfg.httpShouldSetCookies = false
        cfg.httpCookieAcceptPolicy = .never
        cfg.requestCachePolicy = .reloadIgnoringLocalCacheData
        session = URLSession(configuration: cfg)
    }

    private func friendlyError(_ text: String, _ json: JSON) -> String {
        let m = json.jstr("message")
        if !m.isEmpty { return m }
        let e = json.jstr("error")
        if !e.isEmpty { return e }
        let raw = text.trimmingCharacters(in: .whitespacesAndNewlines)
        if !raw.isEmpty { return String(raw.prefix(200)) }
        return "请求失败"
    }

    private func rawRequest(
        _ path: String,
        method: String = "POST",
        body: JSON? = nil,
        auth: Bool = true,
        query: [String: String] = [:]
    ) async throws -> (Int, String) {
        var comps = URLComponents(string: BackendApi.baseURL + path)
        if !query.isEmpty {
            comps?.queryItems = query.map { URLQueryItem(name: $0.key, value: $0.value) }
        }
        guard let url = comps?.url else { throw BackendError(status: 0, message: "后端地址无效") }
        var req = URLRequest(url: url)
        req.httpMethod = method
        req.timeoutInterval = 60
        req.setValue("application/json", forHTTPHeaderField: "Accept")
        req.setValue("NeoBiliLite/3.5.1 (iOS)", forHTTPHeaderField: "User-Agent")
        if auth {
            let token = SessionStore.shared.backendToken
            if !token.isEmpty { req.setValue("Bearer \(token)", forHTTPHeaderField: "Authorization") }
        }
        if let body = body {
            let data = try JSONSerialization.data(withJSONObject: body, options: [])
            req.httpBody = data
            req.setValue("application/json; charset=utf-8", forHTTPHeaderField: "Content-Type")
        } else if method == "POST" {
            req.httpBody = Data("{}".utf8)
            req.setValue("application/json; charset=utf-8", forHTTPHeaderField: "Content-Type")
        }
        let (data, resp) = try await session.data(for: req)
        let status = (resp as? HTTPURLResponse)?.statusCode ?? 0
        let text = String(data: data, encoding: .utf8) ?? ""
        return (status, text)
    }

    func call(
        _ path: String,
        method: String = "POST",
        body: JSON? = nil,
        auth: Bool = true,
        query: [String: String] = [:]
    ) async throws -> JSON {
        var (status, text) = try await rawRequest(path, method: method, body: body, auth: auth, query: query)
        if status == 401 && auth {
            SessionStore.shared.backendToken = ""
            if await ensureRegistered() {
                (status, text) = try await rawRequest(path, method: method, body: body, auth: auth, query: query)
            }
        }
        let json = (try? JSONSerialization.jsonObject(with: Data(text.utf8))) as? JSON ?? [:]
        if status == 402 {
            throw BackendError(status: 402, message: friendlyError(text, json).isEmpty ? "积分不足，请签到或查看积分规则" : friendlyError(text, json))
        }
        if !(200...299).contains(status) {
            throw BackendError(status: status, message: friendlyError(text, json))
        }
        let code = json.jint("code")
        if code != 0 {
            let msg = json.jstr("message")
            throw BackendError(status: code == 402 ? 402 : 400, message: msg.isEmpty ? "请求失败" : msg)
        }
        return json
    }

    // MARK: - Account

    func register(mid: String, name: String) async throws -> (uid: String, token: String) {
        var body: JSON = ["mid": mid]
        if !name.isEmpty { body["name"] = name }
        let json = try await call("/api/user/register", method: "POST", body: body, auth: false)
        let d = json.jobj("data") ?? json
        var uid = d.jstr("uid")
        if uid.isEmpty { uid = json.jstr("uid") }
        var token = d.jstr("token")
        if token.isEmpty { token = json.jstr("token") }
        if token.isEmpty {
            throw BackendError(status: 401, message: "云端未返回授权（token 为空），请检查后端 /api/user/register 返回")
        }
        let store = SessionStore.shared
        store.backendUid = uid
        store.backendToken = token
        store.cloudMid = mid
        return (uid, token)
    }

    func ensureRegistered() async -> Bool {
        let store = SessionStore.shared
        guard store.isLoggedIn else { return false }
        var mid = store.cloudMid
        if mid.isEmpty { mid = store.dedeUserId }
        if mid.isEmpty || mid == "0" {
            if let nav = try? await BiliApi().nav(), nav.isLogin, !nav.mid.isEmpty, nav.mid != "0" {
                mid = nav.mid
                store.dedeUserId = mid
                if store.uname.isEmpty {
                    store.uname = nav.uname
                    store.face = nav.face
                    store.sign = nav.sign
                }
            }
        }
        guard !mid.isEmpty, mid != "0" else { return false }
        if store.cloudMid != mid {
            store.cloudMid = mid
            store.backendToken = ""
            store.backendUid = ""
        }
        if !store.backendToken.isEmpty {
            // 刷新昵称，失败静默
            if !store.uname.isEmpty {
                _ = try? await rawRequest("/api/user/register", method: "POST", body: ["mid": mid, "name": store.uname], auth: false)
            }
            return true
        }
        do {
            _ = try await register(mid: mid, name: store.uname)
            return !store.backendToken.isEmpty
        } catch {
            return false
        }
    }

    func credits() async throws -> CreditsInfo {
        let j = try await call("/api/credits", method: "GET")
        let limits = j.jobj("tierLimits") ?? [:]
        return CreditsInfo(
            credits: j.jdouble("credits"),
            streak: j.jint("streak"),
            lastCheck: j.jstr("lastCheck"),
            tier: j.jstr("tier").isEmpty ? "free" : j.jstr("tier"),
            fiveHour: limits.jdouble("fiveHour"),
            week: limits.jdouble("week"),
            fiveHourUsed: limits.jdouble("fiveHourUsed"),
            weekUsed: limits.jdouble("weekUsed")
        )
    }

    func checkin() async throws -> (gained: Int, credits: Double, streak: Int) {
        let j = try await call("/api/credits/checkin", method: "POST")
        return (gained: j.jint("gained"), credits: j.jdouble("credits"), streak: j.jint("streak"))
    }

    func scenes() async throws -> (models: [ModelInfo], defaults: [String: String]) {
        let j = try await call("/api/config/scenes", method: "GET")
        let d = j.jobj("data") ?? j
        var models: [ModelInfo] = []
        for o in d.jarr("models") {
            var id = o.jstr("id")
            if id.isEmpty { id = o.jstr("modelId") }
            if id.isEmpty { continue }
            var name = o.jstr("name")
            if name.isEmpty { name = id }
            models.append(ModelInfo(id: id, name: name, multiplier: o.jdouble("multiplier"), label: o.jstr("label")))
        }
        var defaults: [String: String] = [:]
        for f in d.jarr("features") {
            let feature = f.jstr("feature")
            let mid = f.jstr("defaultModelId")
            if !feature.isEmpty && !mid.isEmpty { defaults[feature] = mid }
        }
        return (models, defaults)
    }

    // MARK: - PIN

    func pinSetup(pin1: String, pin2: String, pin3: String, cookie: String) async throws {
        let body: JSON = ["pin1": pin1, "pin2": pin2, "pin3": pin3, "cookie": cookie]
        _ = try await call("/api/pin/setup", method: "POST", body: body)
        SessionStore.shared.pinSet = true
    }

    func pinLogin(uidOrMid: String, pin1: String, pin2: String, pin3: String) async throws {
        var body: JSON = ["pin1": pin1, "pin2": pin2, "pin3": pin3]
        let raw = uidOrMid.trimmingCharacters(in: .whitespacesAndNewlines)
        // v3.7.0: 传空串时不带 uid/mid，后端用三个密码的索引定位账号。
        if !raw.isEmpty {
            if raw.range(of: "^\\d{1,20}$", options: .regularExpression) != nil && !raw.allSatisfy({ $0 == "0" }) {
                body["mid"] = raw
            } else {
                body["uid"] = raw
            }
        }
        let json = try await call("/api/pin/login", method: "POST", body: body, auth: false)
        let d = json.jobj("data") ?? json
        let cookie = d.jstr("cookie")
        if !cookie.isEmpty {
            SessionStore.shared.parseCookieString(cookie)
        }
        let token = d.jstr("token")
        let uid = d.jstr("uid")
        let mid = d.jstr("mid")
        if !token.isEmpty {
            let store = SessionStore.shared
            store.backendToken = token
            if !uid.isEmpty { store.backendUid = uid }
            if !mid.isEmpty { store.cloudMid = mid }
        }
        SessionStore.shared.pinSet = true
    }

    // MARK: - Misc

    /// v3.6.3: 分平台 + 分通道。带 platform=ios 与登录 token，
    /// 后端按用户的内测身份决定是否给 beta 包。
    func updateCheck(vc: Int, platform: String = "ios") async throws -> JSON {
        try await call(
            "/api/update/check", method: "GET",
            auth: !SessionStore.shared.backendToken.isEmpty,
            query: ["vc": "\(vc)", "platform": platform]
        )
    }

    // MARK: - 内测（beta）通道

    /// 读取云端内测身份并同步到本地缓存。
    func betaGet() async -> Bool {
        guard let j = try? await call("/api/user/beta", method: "GET", auth: true) else {
            return SessionStore.shared.betaUser
        }
        let on = j.jbool("beta")
        SessionStore.shared.betaUser = on
        return on
    }

    /// 切换内测身份，成功后写回本地缓存。
    func betaSet(_ on: Bool) async throws -> Bool {
        let j = try await call("/api/user/beta", method: "POST", body: ["beta": on] as JSON)
        let v = j.jbool("beta")
        SessionStore.shared.betaUser = v
        return v
    }

    // MARK: - AI chat

    private func extractText(_ value: Any?) -> String {
        if let s = value as? String { return s }
        if let arr = value as? [Any] {
            var out = ""
            for item in arr {
                if let obj = item as? JSON, obj.jstr("type") == "text" {
                    out += obj.jstr("text")
                }
            }
            return out
        }
        return ""
    }

    private func nonSseResult(_ body: String, onThinking: (String) -> Void, onDelta: (String) -> Void) throws -> String {
        let json = (try? JSONSerialization.jsonObject(with: Data(body.utf8))) as? JSON ?? [:]
        let d = json.jobj("data") ?? json
        if let choice = d.jarr("choices").first {
            let msg = choice.jobj("message") ?? choice.jobj("delta") ?? [:]
            let reasoning = extractText(msg["reasoning_content"] ?? msg["reasoning"])
            if !reasoning.isEmpty { onThinking(reasoning) }
            let content = extractText(msg["content"])
            if content.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
                if !reasoning.isEmpty {
                    throw BackendError(status: 422, message: "模型只写了思考过程就结束了，正文没有生成，请重试。")
                }
                throw BackendError(status: 502, message: friendlyError(body, json))
            }
            onDelta(content)
            return content
        }
        for key in ["reply", "content", "text", "answer"] {
            let v = json.jstr(key)
            if !v.isEmpty {
                onDelta(v)
                return v
            }
            let dv = d.jstr(key)
            if !dv.isEmpty {
                onDelta(dv)
                return dv
            }
        }
        throw BackendError(status: 502, message: friendlyError(body, json))
    }

    private func streamOnce(
        data: Data,
        onThinking: (String) -> Void,
        onDelta: (String) -> Void
    ) async throws -> String {
        var req = URLRequest(url: URL(string: BackendApi.baseURL + "/api/ai/chat")!)
        req.httpMethod = "POST"
        req.timeoutInterval = 300
        req.setValue("text/event-stream", forHTTPHeaderField: "Accept")
        req.setValue("application/json; charset=utf-8", forHTTPHeaderField: "Content-Type")
        req.setValue("NeoBiliLite/3.5.1 (iOS)", forHTTPHeaderField: "User-Agent")
        let token = SessionStore.shared.backendToken
        if !token.isEmpty { req.setValue("Bearer \(token)", forHTTPHeaderField: "Authorization") }
        req.httpBody = data

        let (bytes, resp) = try await session.bytes(for: req)
        let http = resp as? HTTPURLResponse
        let status = http?.statusCode ?? 0
        if status != 200 {
            var text = ""
            for try await line in bytes.lines { text += line }
            let json = (try? JSONSerialization.jsonObject(with: Data(text.utf8))) as? JSON ?? [:]
            throw BackendError(status: status, message: friendlyError(text, json))
        }
        let contentType = http?.value(forHTTPHeaderField: "Content-Type") ?? ""
        if !contentType.contains("text/event-stream") {
            var text = ""
            for try await line in bytes.lines {
                text += line
                text += "\n"
            }
            return try nonSseResult(text, onThinking: onThinking, onDelta: onDelta)
        }

        var acc = ""
        var reasoningLen = 0
        for try await line in bytes.lines {
            if !line.hasPrefix("data:") { continue }
            let payload = String(line.dropFirst(5)).trimmingCharacters(in: .whitespaces)
            if payload.isEmpty { continue }
            if payload == "[DONE]" { break }
            guard let d = payload.data(using: .utf8),
                  let chunk = (try? JSONSerialization.jsonObject(with: d)) as? JSON else { continue }
            if let errObj = chunk["error"], !(errObj is NSNull) {
                throw BackendError(status: 500, message: "AI 服务在生成过程中返回错误，请重试")
            }
            let chunkCode = chunk.jint("code")
            if chunkCode == 402 {
                throw BackendError(status: 402, message: chunk.jstr("message").isEmpty ? "积分不足" : chunk.jstr("message"))
            }
            guard let choice = chunk.jarr("choices").first else { continue }
            let delta = choice.jobj("delta") ?? choice.jobj("message") ?? [:]
            var r = extractText(delta["reasoning_content"])
            if r.isEmpty { r = extractText(delta["reasoning"]) }
            if !r.isEmpty {
                reasoningLen += r.count
                onThinking(r)
            }
            let c = extractText(delta["content"])
            if !c.isEmpty {
                acc += c
                onDelta(c)
            }
        }
        if acc.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty && reasoningLen > 0 {
            throw BackendError(status: 422, message: "模型只写了思考过程就结束了，正文没有生成，请重试。")
        }
        return acc
    }

    /// 流式调用 /api/ai/chat（SSE）。思考用 onThinking 逐段回调，正文用 onDelta 逐段回调。
    /// 后端返回非 SSE（整段 JSON）时自动降级解析，行为与同步一致。
    func aiChatStream(
        feature: String,
        messages: [JSON],
        modelId: String? = nil,
        cacheKey: String? = nil,
        onThinking: @escaping (String) -> Void = { _ in },
        onDelta: @escaping (String) -> Void = { _ in }
    ) async throws -> String {
        var payload: JSON = ["feature": feature, "messages": messages, "stream": true]
        if let m = modelId, !m.isEmpty { payload["modelId"] = m }
        if let k = cacheKey, !k.isEmpty { payload["cacheKey"] = k }
        let data = try JSONSerialization.data(withJSONObject: payload, options: [])

        var attempt = 0
        while true {
            do {
                return try await streamOnce(data: data, onThinking: onThinking, onDelta: onDelta)
            } catch let e as BackendError {
                if [502, 503, 504].contains(e.status) && attempt < 1 {
                    attempt += 1
                    try? await Task.sleep(nanoseconds: 800_000_000)
                    continue
                }
                if e.status == 401 && attempt < 2 {
                    attempt += 1
                    SessionStore.shared.backendToken = ""
                    if await ensureRegistered() { continue }
                }
                throw e
            }
        }
    }
}
