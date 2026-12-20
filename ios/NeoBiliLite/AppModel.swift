import SwiftUI
import Combine

@MainActor
final class AppModel: ObservableObject {
    @Published var loggedIn: Bool = SessionStore.shared.isLoggedIn
    @Published var guest: Bool = SessionStore.shared.guest
    @Published var themeId: String = UserDefaults.standard.string(forKey: "theme_id") ?? NeoTheme.teak.rawValue
    @Published var darkMode: Int = UserDefaults.standard.integer(forKey: "dark_mode")
    @Published var liquidGlass: Bool = true
    @Published var credits: CreditsInfo?
    @Published var toast: String?
    @Published var showLogin: Bool = false

    let bili = BiliApi()
    let backend = BackendApi()

    var theme: NeoTheme { NeoTheme(rawValue: themeId) ?? .teak }

    func palette(dark: Bool) -> NeoPalette {
        dark ? theme.dark : theme.light
    }

    var colorScheme: ColorScheme? {
        if darkMode == 2 { return .dark }
        if darkMode == 1 { return .light }
        return nil
    }

    init() {
        if let saved = UserDefaults.standard.object(forKey: "liquid_glass") as? Bool {
            liquidGlass = saved
        }
        if !loggedIn && !guest {
            showLogin = true
        }
    }

    func setTheme(_ t: NeoTheme) {
        themeId = t.rawValue
        UserDefaults.standard.set(themeId, forKey: "theme_id")
    }

    func setDarkMode(_ m: Int) {
        darkMode = m
        UserDefaults.standard.set(m, forKey: "dark_mode")
    }

    func setLiquidGlass(_ v: Bool) {
        liquidGlass = v
        UserDefaults.standard.set(v, forKey: "liquid_glass")
    }

    func showToast(_ s: String) {
        toast = s
        let current = s
        Task {
            try? await Task.sleep(nanoseconds: 2_200_000_000)
            if self.toast == current { self.toast = nil }
        }
    }

    func bootstrap() async {
        if loggedIn {
            if let nav = try? await bili.nav(), nav.isLogin {
                SessionStore.shared.uname = nav.uname
                SessionStore.shared.face = nav.face
                SessionStore.shared.sign = nav.sign
                if !nav.mid.isEmpty && nav.mid != "0" { SessionStore.shared.dedeUserId = nav.mid }
            }
            if await backend.ensureRegistered() {
                await refreshCredits()
            }
        }
    }

    func enterGuest() {
        guest = true
        loggedIn = false
        SessionStore.shared.guest = true
        showLogin = false
    }

    func afterBiliLogin() async {
        do {
            let nav = try await bili.nav()
            if nav.isLogin {
                SessionStore.shared.uname = nav.uname
                SessionStore.shared.face = nav.face
                SessionStore.shared.sign = nav.sign
                if !nav.mid.isEmpty && nav.mid != "0" { SessionStore.shared.dedeUserId = nav.mid }
            }
        } catch {
            // nav 可能被风控；cookie 已保存，后续请求会自动带
        }
        SessionStore.shared.guest = false
        _ = await backend.ensureRegistered()
        loggedIn = SessionStore.shared.isLoggedIn
        guest = false
        showLogin = false
        await refreshCredits()
    }

    func refreshCredits() async {
        guard !SessionStore.shared.backendToken.isEmpty else {
            credits = nil
            return
        }
        do {
            credits = try await backend.credits()
        } catch {
            // 保留旧值，静默失败
        }
    }

    func checkin() async {
        do {
            let r = try await backend.checkin()
            showToast("签到成功 +\(r.gained) 积分")
            await refreshCredits()
        } catch {
            showToast(error.localizedDescription)
        }
    }

    func logout() {
        SessionStore.shared.clearAll()
        loggedIn = false
        guest = false
        credits = nil
        showLogin = true
    }

    func goLogin() {
        guest = false
        loggedIn = false
        SessionStore.shared.guest = false
        showLogin = true
    }
}
