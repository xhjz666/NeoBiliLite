import SwiftUI
import CoreImage
import CoreImage.CIFilterBuiltins

struct LoginView: View {
    @EnvironmentObject private var app: AppModel
    @Environment(\.palette) private var C

    @State private var mode = 0
    @State private var qr: QRCodeInfo?
    @State private var qrImage: UIImage?
    @State private var qrStatus = "正在生成二维码…"
    @State private var cookieInput = ""
    @State private var pinUid = ""
    @State private var pin1 = ""
    @State private var pin2 = ""
    @State private var pin3 = ""
    @State private var busy = false
    @State private var errorText = ""

    var body: some View {
        ZStack {
            LinearGradient(
                colors: [C.bg, C.brand.opacity(0.16), C.bg],
                startPoint: .top,
                endPoint: .bottom
            )
            .ignoresSafeArea()

            ScrollView {
                VStack(spacing: 18) {
                    VStack(spacing: 8) {
                        ZStack {
                            Circle().fill(C.brand.opacity(0.18)).frame(width: 76, height: 76)
                            Image(systemName: "play.tv.fill")
                                .font(.system(size: 34, weight: .bold))
                                .foregroundStyle(C.brand)
                        }
                        Text("NeoBiliLite")
                            .font(.system(size: 26, weight: .bold))
                            .foregroundStyle(C.t1)
                        Text("登录 B 站账号，开启视频、AI 笔记与学习工具")
                            .font(.system(size: 12))
                            .foregroundStyle(C.t2)
                    }
                    .padding(.top, 56)

                    GlassCard(padding: 16) {
                        VStack(spacing: 14) {
                            Picker("登录方式", selection: $mode) {
                                Text("扫码登录").tag(0)
                                Text("Cookie").tag(1)
                                Text("PIN 恢复").tag(2)
                            }
                            .pickerStyle(.segmented)

                            if mode == 0 {
                                qrLoginContent
                            } else if mode == 1 {
                                cookieContent
                            } else {
                                pinContent
                            }

                            if !errorText.isEmpty {
                                Text(errorText)
                                    .font(.system(size: 12))
                                    .foregroundStyle(C.brand)
                                    .frame(maxWidth: .infinity, alignment: .leading)
                            }
                        }
                    }
                    .padding(.horizontal, 18)

                    Button {
                        app.enterGuest()
                    } label: {
                        Text("游客模式进入（仅浏览视频）")
                            .font(.system(size: 13, weight: .medium))
                            .foregroundStyle(C.t2)
                    }
                    .buttonStyle(.plain)
                    .padding(.top, 4)

                    Text("登录态仅保存在本机；AI 功能需要通过 Cloudflare 后端账号计费")
                        .font(.system(size: 10))
                        .foregroundStyle(C.t3.opacity(0.8))
                        .multilineTextAlignment(.center)
                        .padding(.horizontal, 30)
                }
                .padding(.bottom, 40)
            }
            .scrollDismissesKeyboard(.interactively)

            if busy {
                Color.black.opacity(0.15).ignoresSafeArea()
                ProgressView()
                    .padding(18)
                    .background(C.card, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
            }
        }
        .task(id: mode) {
            if mode == 0 {
                await refreshQR()
            }
        }
    }

    private var qrLoginContent: some View {
        VStack(spacing: 12) {
            if let img = qrImage {
                Image(uiImage: img)
                    .interpolation(.none)
                    .resizable()
                    .scaledToFit()
                    .frame(width: 190, height: 190)
                    .padding(10)
                    .background(Color.white, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
            } else {
                RoundedRectangle(cornerRadius: 16, style: .continuous)
                    .fill(C.soft)
                    .frame(width: 190, height: 190)
                    .overlay(ProgressView())
            }
            Text(qrStatus)
                .font(.system(size: 12))
                .foregroundStyle(C.t2)
            Button {
                Task { await refreshQR() }
            } label: {
                Text("刷新二维码")
                    .font(.system(size: 13, weight: .semibold))
                    .foregroundStyle(C.brand)
            }
            .buttonStyle(.plain)
        }
        .frame(maxWidth: .infinity)
    }

    private var cookieContent: some View {
        VStack(alignment: .leading, spacing: 10) {
            Text("从浏览器登录 B 站后复制完整 Cookie（需包含 SESSDATA、bili_jct、DedeUserID）")
                .font(.system(size: 12))
                .foregroundStyle(C.t2)
            ZStack(alignment: .topLeading) {
                TextEditor(text: $cookieInput)
                    .font(.system(size: 13))
                    .foregroundStyle(C.t1)
                    .scrollContentBackground(.hidden)
                    .frame(height: 110)
                    .padding(6)
                    .background(C.soft, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                if cookieInput.isEmpty {
                    Text("SESSDATA=...; bili_jct=...; DedeUserID=...")
                        .font(.system(size: 13))
                        .foregroundStyle(C.t3.opacity(0.6))
                        .padding(14)
                        .allowsHitTesting(false)
                }
            }
            BrandButton(title: "解析并登录", icon: "key.fill") {
                Task { await loginWithCookie() }
            }
        }
    }

    private var pinContent: some View {
        VStack(alignment: .leading, spacing: 10) {
            Text("输入云端 UID 或 B 站 UID，以及之前设置的 3 个 PIN 密码，换设备免扫码恢复登录。")
                .font(.system(size: 12))
                .foregroundStyle(C.t2)
            TextField("UID / B站 UID", text: $pinUid)
                .keyboardType(.asciiCapable)
                .autocapitalization(.none)
                .disableAutocorrection(true)
                .padding(11)
                .background(C.soft, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                .foregroundStyle(C.t1)
            HStack(spacing: 8) {
                SecureField("PIN 1", text: $pin1)
                    .keyboardType(.numberPad)
                    .padding(11)
                    .background(C.soft, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                SecureField("PIN 2", text: $pin2)
                    .keyboardType(.numberPad)
                    .padding(11)
                    .background(C.soft, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                SecureField("PIN 3", text: $pin3)
                    .keyboardType(.numberPad)
                    .padding(11)
                    .background(C.soft, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
            }
            .foregroundStyle(C.t1)
            BrandButton(title: "PIN 登录", icon: "lock.open.fill") {
                Task { await loginWithPin() }
            }
        }
    }

    private func makeQRImage(_ text: String) -> UIImage? {
        let context = CIContext()
        let filter = CIFilter.qrCodeGenerator()
        filter.message = Data(text.utf8)
        filter.correctionLevel = "M"
        guard let output = filter.outputImage?.transformed(by: CGAffineTransform(scaleX: 10, y: 10)) else {
            return nil
        }
        guard let cg = context.createCGImage(output, from: output.extent) else { return nil }
        return UIImage(cgImage: cg)
    }

    private func refreshQR() async {
        qrImage = nil
        qrStatus = "正在生成二维码…"
        errorText = ""
        do {
            let info = try await app.bili.qrcodeGenerate()
            qr = info
            qrImage = makeQRImage(info.url)
            qrStatus = "请使用 B 站手机客户端扫码"
            for _ in 0..<90 {
                try? await Task.sleep(nanoseconds: 2_000_000_000)
                if Task.isCancelled { return }
                let r = try await app.bili.qrcodePoll(key: info.key)
                if r.code == 0 {
                    if r.sessdata.isEmpty {
                        errorText = "登录成功但未获取到凭证，请改用 Cookie 登录"
                        return
                    }
                    SessionStore.shared.saveCookies(
                        sessdata: r.sessdata,
                        biliJct: r.biliJct,
                        dedeUserId: r.dedeUserId
                    )
                    qrStatus = "登录成功"
                    await app.afterBiliLogin()
                    return
                } else if r.code == 86090 {
                    qrStatus = "已扫码，请在手机上确认登录"
                } else if r.code == 86038 {
                    qrStatus = "二维码已过期，请点击刷新"
                    return
                }
            }
            qrStatus = "二维码已过期，请点击刷新"
        } catch {
            if Task.isCancelled { return }
            qrStatus = "二维码生成失败，请点击重试"
            errorText = error.localizedDescription
        }
    }

    private func loginWithCookie() async {
        errorText = ""
        let raw = cookieInput.trimmingCharacters(in: .whitespacesAndNewlines)
        if !raw.contains("SESSDATA") {
            errorText = "请粘贴包含 SESSDATA 的完整 Cookie"
            return
        }
        busy = true
        SessionStore.shared.parseCookieString(raw)
        if SessionStore.shared.sessdata.isEmpty {
            errorText = "未解析到 SESSDATA，请检查 Cookie 格式"
            busy = false
            return
        }
        do {
            let nav = try await app.bili.nav()
            if !nav.isLogin {
                errorText = "Cookie 已失效或无效，请重新获取"
                SessionStore.shared.clearBili()
                busy = false
                return
            }
        } catch {
            errorText = "校验登录态失败：\(error.localizedDescription)"
            SessionStore.shared.clearBili()
            busy = false
            return
        }
        await app.afterBiliLogin()
        busy = false
    }

    private func loginWithPin() async {
        errorText = ""
        let uid = pinUid.trimmingCharacters(in: .whitespacesAndNewlines)
        if uid.isEmpty || pin1.isEmpty || pin2.isEmpty || pin3.isEmpty {
            errorText = "请填完 UID 和 3 个 PIN 密码"
            return
        }
        busy = true
        do {
            try await app.backend.pinLogin(uidOrMid: uid, pin1: pin1, pin2: pin2, pin3: pin3)
            await app.afterBiliLogin()
        } catch {
            errorText = error.localizedDescription
        }
        busy = false
    }
}
