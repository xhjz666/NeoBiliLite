import SwiftUI

struct ProfileView: View {
    let onOpenScreenshots: () -> Void
    let onOpenLearn: () -> Void
    let onPlayAt: (Video, Double) -> Void

    @EnvironmentObject private var app: AppModel
    @Environment(\.palette) private var C

    @State private var showPinSetup = false
    @State private var showWatchHistory = false
    @State private var showAiNotes = false
    @State private var updateMessage = ""
    @State private var showUpdateAlert = false
    @State private var showLogoutConfirm = false
    @State private var showBeta = false
    @State private var betaOn = SessionStore.shared.betaUser
    @State private var betaBusy = false
    @State private var betaMsg = ""
    @State private var noteCount = 0
    @State private var shotCount = 0
    @State private var chatCount = 0

    var body: some View {
        ScrollView {
            VStack(spacing: 16) {
                accountCard
                if app.loggedIn && !app.guest {
                    creditsCard
                }
                contentCard
                appearanceCard
                backendCard
                aboutCard
                Color.clear.frame(height: 96)
            }
            .padding(.horizontal, 14)
            .padding(.top, 8)
        }
        .task {
            await app.refreshCredits()
            // v3.6.3: 与云端对齐一次内测身份（后端为准）
            if app.loggedIn && !app.guest {
                betaOn = await app.backend.betaGet()
            }
        }
        .onAppear {
            noteCount = NoteStore.load().count
            shotCount = ShotStore.load().count
            chatCount = ChatStore.load().count
        }
        .sheet(isPresented: $showPinSetup) {
            PinSetupSheet()
                .environmentObject(app)
        }
        // v3.6.3: 内测通道开关
        .sheet(isPresented: $showBeta) {
            NavigationStack {
                VStack(alignment: .leading, spacing: 14) {
                    Text(betaOn
                         ? "退出后，你将只收到正式版更新，不再提前拿到 beta 包。"
                         : "加入后可以更快拿到更新、提前体验新功能。beta 版可能存在意料之外的 bug，适合愿意帮忙试错的人。随时可以退出。")
                        .font(.system(size: 13))
                        .foregroundStyle(C.t2)
                        .fixedSize(horizontal: false, vertical: true)

                    if app.guest {
                        Text("当前是游客模式，请先登录 B 站账号后再加入内测。")
                            .font(.system(size: 12))
                            .foregroundStyle(C.brand)
                    }
                    if !betaMsg.isEmpty {
                        Text(betaMsg)
                            .font(.system(size: 12))
                            .foregroundStyle(C.t2)
                    }

                    Button {
                        Task { await toggleBeta() }
                    } label: {
                        Text(betaBusy ? "处理中…" : (betaOn ? "退出内测" : "加入内测"))
                            .font(.system(size: 14, weight: .semibold))
                            .foregroundStyle(.white)
                            .frame(maxWidth: .infinity)
                            .padding(.vertical, 12)
                            .background(C.brand, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
                    }
                    .buttonStyle(.plain)
                    .disabled(betaBusy || app.guest)

                    Spacer()
                }
                .padding(18)
                .background(C.bg)
                .navigationTitle(betaOn ? "退出内测" : "成为内测用户")
                .navigationBarTitleDisplayMode(.inline)
                .toolbar {
                    ToolbarItem(placement: .cancellationAction) {
                        Button("关闭") { showBeta = false }
                    }
                }
            }
            .environmentObject(app)
        }
        .sheet(isPresented: $showWatchHistory) {
            WatchHistorySheet()
                .environmentObject(app)
        }
        .sheet(isPresented: $showAiNotes) {
            AINotesLibraryView(onPlayAt: { v, sec in
                showAiNotes = false
                DispatchQueue.main.asyncAfter(deadline: .now() + 0.45) {
                    onPlayAt(v, sec)
                }
            })
            .environmentObject(app)
        }
        .alert("检查更新", isPresented: $showUpdateAlert) {
            Button("好的") {}
        } message: {
            Text(updateMessage)
        }
        .confirmationDialog("确定退出当前账号？本地聊天记录、学习笔记会保留，B 站登录态与云端绑定会清除。", isPresented: $showLogoutConfirm, titleVisibility: .visible) {
            Button("退出登录", role: .destructive) {
                app.logout()
            }
            Button("取消", role: .cancel) {}
        }
    }

    // MARK: - Account

    private var accountCard: some View {
        GlassCard(padding: 16) {
            VStack(alignment: .leading, spacing: 14) {
                HStack(spacing: 12) {
                    avatar
                    VStack(alignment: .leading, spacing: 4) {
                        Text(SessionStore.shared.isLoggedIn ? (SessionStore.shared.uname.isEmpty ? "已登录 B 站" : SessionStore.shared.uname) : (app.guest ? "游客模式" : "未登录"))
                            .font(.system(size: 17, weight: .bold))
                            .foregroundStyle(C.t1)
                            .lineLimit(1)
                        if SessionStore.shared.isLoggedIn {
                            Text("B站 UID：\(SessionStore.shared.dedeUserId.isEmpty ? "—" : SessionStore.shared.dedeUserId)")
                                .font(.system(size: 11))
                                .foregroundStyle(C.t2)
                            if !SessionStore.shared.backendUid.isEmpty {
                                Text("云端账号：\(String(SessionStore.shared.backendUid.prefix(12)))…")
                                    .font(.system(size: 11))
                                    .foregroundStyle(C.t3)
                            }
                        } else {
                            Text("登录后可同步积分、使用 AI 与学习工具")
                                .font(.system(size: 11))
                                .foregroundStyle(C.t2)
                        }
                    }
                    Spacer(minLength: 0)
                }
                HStack(spacing: 10) {
                    if SessionStore.shared.isLoggedIn {
                        GhostButton(title: "重新登录", icon: "arrow.triangle.2.circlepath") {
                            app.goLogin()
                        }
                        GhostButton(title: "退出登录", icon: "rectangle.portrait.and.arrow.right") {
                            showLogoutConfirm = true
                        }
                    } else {
                        BrandButton(title: "登录 B 站账号", icon: "person.fill") {
                            app.goLogin()
                        }
                    }
                }
            }
        }
    }

    private var avatar: some View {
        ZStack {
            Circle().fill(C.brand.opacity(0.18))
            if let url = URL(string: fixURL(SessionStore.shared.face)), !SessionStore.shared.face.isEmpty {
                AsyncImage(url: url) { phase in
                    if let img = phase.image {
                        img.resizable().scaledToFill()
                    } else {
                        Image(systemName: "person.fill")
                            .font(.system(size: 24))
                            .foregroundStyle(C.brand)
                    }
                }
            } else {
                Image(systemName: "person.fill")
                    .font(.system(size: 24))
                    .foregroundStyle(C.brand)
            }
        }
        .frame(width: 56, height: 56)
        .clipShape(Circle())
    }

    // MARK: - Credits

    private var creditsCard: some View {
        GlassCard(padding: 16) {
            VStack(alignment: .leading, spacing: 12) {
                HStack {
                    VStack(alignment: .leading, spacing: 2) {
                        Text("积分余额")
                            .font(.system(size: 12))
                            .foregroundStyle(C.t2)
                        Text(app.credits.map { String(format: "%.2f", $0.credits) } ?? "—")
                            .font(.system(size: 28, weight: .bold, design: .rounded))
                            .foregroundStyle(C.t1)
                            .monospacedDigit()
                    }
                    Spacer()
                    if let c = app.credits {
                        Text(tierLabel(c.tier))
                            .font(.system(size: 11, weight: .semibold))
                            .foregroundStyle(C.brand)
                            .padding(.horizontal, 9)
                            .padding(.vertical, 4)
                            .background(C.brandSoft, in: Capsule())
                    }
                    Button {
                        Task { await app.checkin() }
                    } label: {
                        Text("签到")
                            .font(.system(size: 13, weight: .semibold))
                            .foregroundStyle(C.onBrand)
                            .padding(.horizontal, 14)
                            .padding(.vertical, 8)
                            .background(C.brand, in: Capsule())
                    }
                    .buttonStyle(.plain)
                }

                if let c = app.credits {
                    HStack(spacing: 12) {
                        Text("连签 \(c.streak) 天")
                        if !c.lastCheck.isEmpty {
                            Text("上次签到 \(c.lastCheck)")
                        }
                    }
                    .font(.system(size: 11))
                    .foregroundStyle(C.t2)

                    if c.fiveHour > 0 {
                        VStack(alignment: .leading, spacing: 4) {
                            HStack {
                                Text("5 小时额度")
                                Spacer()
                                Text("\(String(format: "%.2f", c.fiveHourUsed)) / \(String(format: "%.2f", c.fiveHour))")
                            }
                            .font(.system(size: 11))
                            .foregroundStyle(C.t2)
                            ProgressView(value: min(1.0, max(0.0, c.fiveHourUsed / c.fiveHour)))
                                .tint(C.brand)
                        }
                        if c.week > 0 {
                            VStack(alignment: .leading, spacing: 4) {
                                HStack {
                                    Text("周额度")
                                    Spacer()
                                    Text("\(String(format: "%.2f", c.weekUsed)) / \(String(format: "%.2f", c.week))")
                                }
                                .font(.system(size: 11))
                                .foregroundStyle(C.t2)
                                ProgressView(value: min(1.0, max(0.0, c.weekUsed / c.week)))
                                    .tint(C.brand2)
                            }
                        }
                    }
                } else {
                    Text("云端账号尚未连接，点击下方「重新连接」或使用 AI 功能时自动重试。")
                        .font(.system(size: 11))
                        .foregroundStyle(C.t2)
                    GhostButton(title: "重新连接", icon: "arrow.clockwise") {
                        Task {
                            if await app.backend.ensureRegistered() {
                                await app.refreshCredits()
                                app.showToast("云端账号已连接")
                            } else {
                                app.showToast("连接失败，请检查网络或重新登录")
                            }
                        }
                    }
                }
            }
        }
    }

    private func tierLabel(_ tier: String) -> String {
        switch tier {
        case "pro": return "Pro 档"
        case "plus": return "Plus 档"
        default: return "Free 档"
        }
    }

    // MARK: - Content

    private var contentCard: some View {
        GlassCard(padding: 14) {
            VStack(alignment: .leading, spacing: 4) {
                SectionHeader(title: "我的内容")
                    .padding(.bottom, 6)
                entryRow(icon: "photo.on.rectangle.angled", title: "截图", value: "\(shotCount) 张") {
                    onOpenScreenshots()
                }
                entryRow(icon: "book.closed", title: "BiliLearn 学习笔记", value: "\(noteCount) 篇") {
                    onOpenLearn()
                }
                entryRow(icon: "clock.arrow.circlepath", title: "观看历史", value: "\(WatchStore.load().count) 条") {
                    showWatchHistory = true
                }
                entryRow(icon: "bubble.left.and.bubble.right", title: "AI 笔记库", value: "\(chatCount) 条") {
                    showAiNotes = true
                }
            }
        }
    }

    private func entryRow(icon: String, title: String, value: String, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            HStack(spacing: 10) {
                Image(systemName: icon)
                    .font(.system(size: 14, weight: .semibold))
                    .foregroundStyle(C.brand)
                    .frame(width: 26)
                Text(title)
                    .font(.system(size: 14))
                    .foregroundStyle(C.t1)
                Spacer()
                Text(value)
                    .font(.system(size: 12))
                    .foregroundStyle(C.t2)
                Image(systemName: "chevron.right")
                    .font(.system(size: 11, weight: .semibold))
                    .foregroundStyle(C.t3.opacity(0.6))
            }
            .padding(.vertical, 9)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
    }

    // MARK: - Appearance

    private var appearanceCard: some View {
        GlassCard(padding: 14) {
            VStack(alignment: .leading, spacing: 12) {
                SectionHeader(title: "主题与外观")
                LazyVGrid(columns: [GridItem(.adaptive(minimum: 68), spacing: 10)], spacing: 12) {
                    ForEach(NeoTheme.allCases) { t in
                        Button {
                            app.setTheme(t)
                        } label: {
                            VStack(spacing: 6) {
                                ZStack {
                                    Circle().fill(t.light.brand)
                                    Circle().fill(t.dark.bg.opacity(0.55)).frame(width: 20, height: 20)
                                    if app.themeId == t.rawValue {
                                        Circle().strokeBorder(C.t1, lineWidth: 2).frame(width: 44, height: 44)
                                    }
                                }
                                .frame(width: 40, height: 40)
                                Text(t.label)
                                    .font(.system(size: 10))
                                    .foregroundStyle(app.themeId == t.rawValue ? C.t1 : C.t2)
                            }
                        }
                        .buttonStyle(.plain)
                    }
                }

                VStack(alignment: .leading, spacing: 6) {
                    Text("深浅模式")
                        .font(.system(size: 12))
                        .foregroundStyle(C.t2)
                    Picker("深浅模式", selection: Binding(get: { app.darkMode }, set: { app.setDarkMode($0) })) {
                        Text("跟随系统").tag(0)
                        Text("浅色").tag(1)
                        Text("深色").tag(2)
                    }
                    .pickerStyle(.segmented)
                }

                Toggle(isOn: Binding(get: { app.liquidGlass }, set: { app.setLiquidGlass($0) })) {
                    VStack(alignment: .leading, spacing: 2) {
                        Text("液态玻璃")
                            .font(.system(size: 14))
                            .foregroundStyle(C.t1)
                        Text("底栏与卡片使用毛玻璃材质与高光描边")
                            .font(.system(size: 10))
                            .foregroundStyle(C.t2)
                    }
                }
                .tint(C.brand)
            }
        }
    }

    // MARK: - Backend

    private var backendCard: some View {
        GlassCard(padding: 14) {
            VStack(alignment: .leading, spacing: 4) {
                SectionHeader(title: "云端与账号")
                    .padding(.bottom, 6)
                entryRow(
                    icon: "lock.shield",
                    title: "PIN 恢复登录",
                    value: SessionStore.shared.isPinSet ? "已设置" : "未设置"
                ) {
                    if !SessionStore.shared.isLoggedIn {
                        app.showToast("请先登录 B 站账号")
                    } else {
                        showPinSetup = true
                    }
                }
                entryRow(icon: "arrow.down.circle", title: "检查更新", value: "") {
                    Task { await checkUpdate() }
                }
                entryRow(
                    icon: "testtube.2",
                    title: "内测通道",
                    value: betaOn ? "已加入 · 会收到 beta 版更新" : "未加入 · 只收到正式版更新"
                ) {
                    showBeta = true
                }
                entryRow(icon: "server.rack", title: "AI 后端", value: "api.375969.xyz") {
                    app.showToast("所有 AI Key 仅保存在云端后端")
                }
            }
        }
    }

    private func toggleBeta() async {
        betaBusy = true
        betaMsg = ""
        do {
            let now = try await app.backend.betaSet(!betaOn)
            betaOn = now
            betaMsg = now ? "已加入内测，下次检查更新会带上 beta 通道。" : "已退出内测。"
        } catch {
            betaMsg = "操作失败：\(error.localizedDescription)"
        }
        betaBusy = false
    }

    private func checkUpdate() async {
        do {
            // v3.6.3: 用 App 自己的 build 号（Info.plist 的 CFBundleVersion）去比，
            // 旧版写死 40，装了新版还会一直提示「发现新版本」。
            let vc = Int(Bundle.main.object(forInfoDictionaryKey: "CFBundleVersion") as? String ?? "") ?? 0
            let j = try await app.backend.updateCheck(vc: vc, platform: "ios")
            if j.jbool("update") {
                let latest = j.jobj("latest") ?? [:]
                let name = latest.jstr("name")
                let notes = latest.jstr("notes")
                let isBeta = j.jstr("channel") == "beta"
                let dl = j.jstr("downloadUrl").isEmpty ? j.jstr("apkUrl") : j.jstr("downloadUrl")
                var msg = (isBeta ? "【内测版】" : "") + "发现新版本：\(name.isEmpty ? "新版本" : name)\n\n\(notes)"
                if !dl.isEmpty { msg += "\n\n安装包：\(BackendApi.baseURL)\(dl)" }
                updateMessage = msg
            } else {
                updateMessage = "当前已是最新版本（iOS）。"
            }
        } catch {
            updateMessage = "检查更新失败：\(error.localizedDescription)"
        }
        showUpdateAlert = true
    }

    // MARK: - About

    private var aboutCard: some View {
        GlassCard(padding: 14) {
            VStack(alignment: .leading, spacing: 6) {
                SectionHeader(title: "关于")
                Text("NeoBiliLite iOS 3.5.1 (40)")
                    .font(.system(size: 13, weight: .semibold))
                    .foregroundStyle(C.t1)
                Text("由 Android 版移植：B 站推荐/搜索/播放、AI 总结与流式对话（思考过程自动折叠）、BiliLearn 学习笔记与自测、番茄钟、截图、热门与每周必看。")
                    .font(.system(size: 11))
                    .foregroundStyle(C.t2)
                    .fixedSize(horizontal: false, vertical: true)
            }
        }
    }
}

struct PinSetupSheet: View {
    @EnvironmentObject private var app: AppModel
    @Environment(\.palette) private var C
    @Environment(\.dismiss) private var dismiss

    @State private var pin1 = ""
    @State private var pin2 = ""
    @State private var pin3 = ""
    @State private var busy = false
    @State private var message = ""
    @State private var succeeded = false

    var body: some View {
        NavigationStack {
            ZStack {
                C.bg.ignoresSafeArea()
                VStack(alignment: .leading, spacing: 14) {
                    Text("设置 3 个 PIN 后，换设备或清数据时输入云端 UID / B站 UID 与这 3 个密码即可免扫码恢复登录。")
                        .font(.system(size: 12))
                        .foregroundStyle(C.t2)
                    SecureField("PIN 1", text: $pin1)
                        .keyboardType(.numberPad)
                        .padding(12)
                        .background(C.soft, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                        .foregroundStyle(C.t1)
                    SecureField("PIN 2", text: $pin2)
                        .keyboardType(.numberPad)
                        .padding(12)
                        .background(C.soft, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                        .foregroundStyle(C.t1)
                    SecureField("PIN 3", text: $pin3)
                        .keyboardType(.numberPad)
                        .padding(12)
                        .background(C.soft, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                        .foregroundStyle(C.t1)
                    BrandButton(title: busy ? "正在保存…" : "保存 PIN", icon: "lock.fill") {
                        Task { await save() }
                    }
                    .disabled(busy)
                    .opacity(busy ? 0.6 : 1)
                    if !message.isEmpty {
                        Text(message)
                            .font(.system(size: 12))
                            .foregroundStyle(succeeded ? Color.green : C.brand)
                    }
                    Spacer()
                }
                .padding(18)
            }
            .navigationTitle("PIN 恢复登录")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .navigationBarTrailing) {
                    Button("关闭") { dismiss() }
                        .foregroundStyle(C.brand)
                }
            }
        }
    }

    private func save() async {
        let a = pin1.trimmingCharacters(in: .whitespacesAndNewlines)
        let b = pin2.trimmingCharacters(in: .whitespacesAndNewlines)
        let c = pin3.trimmingCharacters(in: .whitespacesAndNewlines)
        if a.isEmpty || b.isEmpty || c.isEmpty {
            message = "请填完 3 个 PIN 密码"
            succeeded = false
            return
        }
        let cookie = SessionStore.shared.biliCookie
        if cookie.isEmpty {
            message = "当前没有 B 站登录 Cookie，请先登录"
            succeeded = false
            return
        }
        busy = true
        message = ""
        do {
            try await app.backend.pinSetup(pin1: a, pin2: b, pin3: c, cookie: cookie)
            succeeded = true
            message = "PIN 已设置，可在新设备用 UID + 3 个 PIN 恢复登录"
        } catch {
            succeeded = false
            message = error.localizedDescription
        }
        busy = false
    }
}

struct WatchHistorySheet: View {
    @EnvironmentObject private var app: AppModel
    @Environment(\.palette) private var C
    @Environment(\.dismiss) private var dismiss

    @State private var rows: [(bvid: String, record: WatchRecord)] = []

    var body: some View {
        NavigationStack {
            ZStack {
                C.bg.ignoresSafeArea()
                ScrollView {
                    LazyVStack(spacing: 10) {
                        if rows.isEmpty {
                            Text("暂无观看记录")
                                .font(.system(size: 13))
                                .foregroundStyle(C.t2)
                                .padding(.top, 60)
                        }
                        ForEach(Array(rows.enumerated()), id: \.offset) { _, row in
                            HStack(spacing: 10) {
                                VStack(alignment: .leading, spacing: 6) {
                                    Text(row.record.title.isEmpty ? row.bvid : row.record.title)
                                        .font(.system(size: 13, weight: .semibold))
                                        .foregroundStyle(C.t1)
                                        .lineLimit(2)
                                    Text("\(row.bvid) · 看到 \(formatDuration(Int(row.record.secs)))")
                                        .font(.system(size: 11))
                                        .foregroundStyle(C.t2)
                                    if row.record.duration > 0 {
                                        ProgressView(value: min(1.0, max(0.0, row.record.secs / row.record.duration)))
                                            .tint(C.brand)
                                    }
                                }
                                Spacer(minLength: 4)
                                Button {
                                    WatchStore.remove(row.bvid)
                                    rows = WatchStore.recent(limit: 40)
                                } label: {
                                    Image(systemName: "trash")
                                        .font(.system(size: 12))
                                        .foregroundStyle(C.t3)
                                        .padding(6)
                                }
                                .buttonStyle(.plain)
                            }
                            .padding(12)
                            .background(C.card, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
                            .padding(.horizontal, 14)
                        }
                        Color.clear.frame(height: 20)
                    }
                    .padding(.top, 10)
                }
            }
            .navigationTitle("观看历史")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .navigationBarTrailing) {
                    Button("关闭") { dismiss() }
                        .foregroundStyle(C.brand)
                }
            }
        }
        .onAppear {
            rows = WatchStore.recent(limit: 40)
        }
    }
}
