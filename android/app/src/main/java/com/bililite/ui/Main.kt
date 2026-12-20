package com.bililite.app

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.material3.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.Timer
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.bililite.ui.BiliViewModel
import com.bililite.ui.BiliVMFactory
import androidx.lifecycle.viewmodel.compose.viewModel
import com.bililite.core.BiliLog
import com.bililite.core.C
import com.bililite.core.LoginSession
import com.bililite.core.TeakDialog
import com.bililite.core.glass.LiquidGlassHost
import com.bililite.data.Video
import com.bililite.ui.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // 捕获崩溃并把堆栈写进 logcat + 文件,便于定位
        Thread.setDefaultUncaughtExceptionHandler { _, e ->
            Log.e("BiliLite", "UNCATCHED", e)
            try {
                val f = java.io.File(filesDir, "bililite_crash.txt")
                f.writeText(Log.getStackTraceString(e))
            } catch (_: Throwable) {}
            try {
                com.bililite.core.BiliLog.e("Crash", "uncaught exception", e)
            } catch (_: Throwable) {}
            // v1.0.0: 连续崩溃检测 + 自愈。
            // 原来直接 killProcess，用户看到的是「闪一下回到桌面」，也拿不到任何信息。
            // 现在记录堆栈后自动拉起主界面；90 秒内第二次崩溃则进入安全模式。
            try {
                val p = getSharedPreferences("bililite_pref", MODE_PRIVATE)
                val now = System.currentTimeMillis()
                val last = p.getLong("crash_at", 0L)
                val streak = if (now - last in 1..90_000L) p.getInt("crash_streak", 0) + 1 else 1
                p.edit()
                    .putLong("crash_at", now)
                    .putInt("crash_streak", streak)
                    .putBoolean("safe_mode_next", streak >= 2)
                    .apply()
                // 连崩 4 次以上不再自动重启，避免「闪一下又闪一下」的死循环
                if (streak <= 4) {
                    val intent = Intent(this, MainActivity::class.java).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                    }
                    val pi = PendingIntent.getActivity(
                        this, 1001, intent,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
                    (getSystemService(Context.ALARM_SERVICE) as? android.app.AlarmManager)
                        ?.set(android.app.AlarmManager.RTC, now + 500L, pi)
                }
            } catch (_: Throwable) {}
            android.os.Process.killProcess(android.os.Process.myPid())
        }
        // v0.4.4: 初始化文件日志(崩溃/网络错误/播放错误都会记录,可在「我的」→数据同步里导出)
        com.bililite.core.BiliLog.init(this)
        // v1.0.0: 读取上一次崩溃留下的安全模式标记
        val pref = getSharedPreferences("bililite_pref", MODE_PRIVATE)
        val safeMode = pref.getBoolean("safe_mode_next", false)
        val crashStreak = pref.getInt("crash_streak", 0)
        if (safeMode) {
            pref.edit().putBoolean("safe_mode_next", false).apply()
            BiliLog.i("Startup", "安全模式启动（连续崩溃 $crashStreak 次）")
            // 连崩 3 次：外观设置多半是元凶，回到默认外观（不动数据库与登录态）
            if (crashStreak >= 3) {
                pref.edit()
                    .putBoolean("liquid_glass", false)
                    .putInt("glass_quality", 0)
                    .putInt("glass_engine", 0)
                    .putInt("theme_mode", 0)
                    .apply()
                BiliLog.i("Startup", "外观设置已重置为默认")
            }
        }
        com.bililite.core.BiliTheme.setSafeMode(safeMode)
        // 启动 8 秒后仍存活，视为启动成功，清零连崩计数
        android.os.Handler(mainLooper).postDelayed({
            pref.edit().putInt("crash_streak", 0).apply()
        }, 8000L)
        // v0.4.9: 初始化主题(深色模式)
        com.bililite.core.BiliTheme.init(this)
        // v0.4.9: 平板保留系统状态栏(平板状态栏适配),手机保持沉浸模式
        val isTablet = (resources.configuration.smallestScreenWidthDp >= 600)
        if (!isTablet) hideSystemBars()
        // v3.1.0：根节点统一套 Teak 主题（Material3 的对话框/输入框/按钮跟着变）
        setContent { com.bililite.core.TeakTheme { BiliLiteApp() } }
    }

    private fun hideSystemBars() {
        try {
            if (Build.VERSION.SDK_INT >= 30) {
                window.setDecorFitsSystemWindows(false)
                window.insetsController?.apply {
                    hide(WindowInsets.Type.statusBars() or WindowInsets.Type.navigationBars())
                    systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                }
            } else {
                @Suppress("DEPRECATION")
                window.decorView.systemUiVisibility =
                    android.view.View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
                    android.view.View.SYSTEM_UI_FLAG_FULLSCREEN or
                    android.view.View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                    android.view.View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
                    android.view.View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or
                    android.view.View.SYSTEM_UI_FLAG_LAYOUT_STABLE
            }
        } catch (_: Exception) { com.bililite.core.BiliLog.d("Swallow", "已忽略异常: " + "(空异常体)") }
    }
}

@Composable
fun BiliLiteApp() {
    // v2.3.1: 主题插件的 radius 设置现在真正生效——按 radiusOverride 构造全局 Shapes。
    // 之前 radiusOverride 只被赋值、无人消费，官方主题插件里的 "radius":16 被忽略。
    val pluginRadius = com.bililite.core.BiliTheme.radiusOverride
    val appShapes = when {
        pluginRadius != null && pluginRadius > 0f -> {
            val r = androidx.compose.ui.unit.Dp(pluginRadius)
            Shapes(
                extraSmall = RoundedCornerShape(r * 0.5f),
                small = RoundedCornerShape(r * 0.75f),
                medium = RoundedCornerShape(r),
                large = RoundedCornerShape(r * 1.4f),
                extraLarge = RoundedCornerShape(r * 1.8f)
            )
        }
        com.bililite.core.BiliTheme.liquidGlass -> com.bililite.core.LiquidGlassShapes
        else -> Shapes()
    }
    MaterialTheme(
        colorScheme = com.bililite.core.BiliTheme.colorScheme,
        shapes = appShapes
    ) {
        BiliAppContent()
    }
}

@Composable
private fun BiliAppContent() {
    val ctx = LocalContext.current.applicationContext
    // v0.6.8: 深色模式"跟随系统"——监听系统深浅色变化，实时刷新
    val configuration = androidx.compose.ui.platform.LocalConfiguration.current
    LaunchedEffect(configuration.uiMode) {
        com.bililite.core.BiliTheme.refreshSystemDark(ctx)
    }
    // v0.4.9: 平板保留状态栏,内容区加状态栏 padding
    val isTablet = ctx.resources.configuration.smallestScreenWidthDp >= 600
    val activity = LocalContext.current as? ComponentActivity
    // v0.4.10: 系统栏(状态栏/手势导航栏)背景与图标颜色跟随主题。
    // v0.4.12: 华为(HarmonyOS API31-34)与标准 Android 15 机制不同,双通道兼容:
    //  ① statusBarColor/navigationBarColor——华为等传统窗口设备生效(需 FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
    //  ② decorView 背景——API35 强制 edge-to-edge 的设备生效
    val dark = com.bililite.core.BiliTheme.dark
    val liquidGlass = com.bililite.core.BiliTheme.liquidGlass
    DisposableEffect(activity, dark, liquidGlass) {
        val w = activity?.window
        if (w != null) {
            val isDarkNow = com.bililite.core.BiliTheme.dark
            // 系统栏区域背景:与页面背景一致(深色 #141416 / 浅色 #FAFAFA)
            val bgArgb = com.bililite.core.BiliTheme.colorScheme.background.toArgb()
            w.addFlags(android.view.WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
            w.statusBarColor = bgArgb
            w.navigationBarColor = bgArgb
            w.decorView.setBackgroundColor(bgArgb)
            if (Build.VERSION.SDK_INT >= 30) {
                val ctrl = w.insetsController
                ctrl?.setSystemBarsAppearance(
                    if (!isDarkNow) (WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or
                                     WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS)
                    else 0,
                    (WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or
                     WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS))
            } else {
                @Suppress("DEPRECATION")
                val flags = if (!isDarkNow)
                    (android.view.View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or
                     android.view.View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR)
                else 0
                @Suppress("DEPRECATION")
                w.decorView.systemUiVisibility = flags
            }
        }
        onDispose { }
    }
    // 开屏动画
    var showSplash by remember { mutableStateOf(true) }
    if (showSplash && !com.bililite.core.BiliTheme.safeMode) {
        SplashScreen { showSplash = false }
        return
    }
    // v1.0.0: 崩溃回执。上次启动若在 10 分钟内崩过，这里直接把堆栈显示出来，
    // 用户截图即可定位，不必再靠猜（也不会再出现"闪一下什么都没了"）。
    var crashText by remember { mutableStateOf(CrashReport.recent(ctx)) }
    val crashNow = crashText
    if (crashNow != null) {
        CrashReportScreen(crashNow, onDismiss = {
            CrashReport.clear(ctx)
            crashText = null
        })
        return
    }
    // v0.4.19: 已去除首次进入的"使用须知"弹窗(用户要求),直接进入登录/主界面
    val loginVm: LoginViewModel = viewModel(factory = LoginVMFactory(ctx))
    // v2.3.6: 强制重新登录标志——「我的」页点「重新登录 B站」时置 true。
    // 登录页据此跳过「本地有 cookie 就直接 onDone」的自动登录，避免闪回首页。
    var forceRelogin by remember { mutableStateOf(false) }
    // v0.8.0: 游客模式——未登录但选择"游客进入"也可使用主界面(看热门/排行榜/搜索/播放)
    var loggedIn by remember { mutableStateOf(LoginSession.isLoggedIn(ctx)) }
    var guestMode by remember { mutableStateOf(!loggedIn && LoginSession.isGuest(ctx)) }
    // v0.4.6: VM 提前创建(未登录也可),登录成功后必须 rebind() 注入 cookie,
    // 否则主界面 API 无登录态(云端收藏夹 -400 / nav -101 / 用户名不显示)
    val vm: BiliViewModel = viewModel(factory = BiliVMFactory(ctx))
    // 插件系统:注入 VM 到运行时上下文,供插件 data.* API 访问
    com.bililite.plugin.PluginRuntime.vm = vm
    // v0.8.0: 游客态进入主界面时,加载公开视频源作为首页内容
    LaunchedEffect(guestMode) {
        if (guestMode && !loggedIn) vm.enterGuest()
    }
    // v2.0 fix: 登录后自动向后端注册，换取 AI / 云备份用的 Bearer token。
    // v1.2.1 从未调用 register，导致登录用户也拿不到内置 AI 授权（一直提示"暂无服务授权"）。
    // v2.3: PIN 首次引导（问一次，"暂不"后不再打扰）
    var showPinInvite by remember { mutableStateOf(false) }
    var showPinLogin by remember { mutableStateOf(false) }
    var showPinSetup by remember { mutableStateOf(false) }
    // v2.4.1: 主动绑定引导 —— 之前云端连不上只在积分卡上显示一个「—」，
    // 用户不知道是自己没绑上，只能反复重登。现在改成：本地确定拿不到 UID 就直接弹引导页，
    // 让用户自己填（UID 是公开数字 ID，比解释「nav 被风控」有用得多）。
    // bindSkipped 只存在内存里 —— 跳过只在本次启动有效，下次启动还会提醒，
    // 避免用户点一次「跳过」就永久失去修复机会。
    var needBind by remember { mutableStateOf(false) }
    var bindSkipped by remember { mutableStateOf(false) }
    var bindChecked by remember { mutableStateOf(false) }
    var bindTick by remember { mutableIntStateOf(0) }
    LaunchedEffect(loggedIn, bindTick) {
        var linked = false
        if (loggedIn) {
            // 快路径：本地已有 token + mid 就直接放行，完全不等网络（否则每次启动都要卡一下）
            linked = com.bililite.core.AccountBinding.isLinked(ctx)
            if (!linked) {
                // v2.4: 统一走 ensureRegistered —— 内部已处理 mid 三级来源（cookies DedeUserID →
                // cloud_mid → nav）、换号纠正、以及 register 后 token 非空校验，比这里各写一套更可靠。
                linked = try {
                    // 最多等 8 秒：弱网时别让用户对着空白页发呆，超时就当未连接、直接进引导页
                    kotlinx.coroutines.withTimeoutOrNull(8_000L) {
                        com.bililite.core.BackendApi.ensureRegistered(ctx) &&
                            com.bililite.core.AccountBinding.isLinked(ctx)
                    } ?: false
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    // 网络失败不阻断登录；真正调用 AI 时会给出更明确的提示
                    BiliLog.w("Backend", "后端注册失败，稍后可在使用 AI 时重试")
                    false
                }
            }
        }
        // 只有「本地确实没有可用账号」才弹；一次网络失败不打扰用户
        needBind = loggedIn && !linked && com.bililite.core.AccountBinding.needsGuide(ctx)
        bindChecked = true
        // v2.3: B 站登录 = 自动云端账号。首次使用问一次是否设置 PIN（免扫码恢复）
        if (loggedIn && com.bililite.core.BackendApi.isAuthed(ctx) &&
            !com.bililite.core.BackendApi.isPinSet(ctx) &&
            !ctx.getSharedPreferences("pin_ui", 0).getBoolean("invite_dismissed", false)) {
            showPinInvite = true
        }
    }
    if (showPinLogin) {
        com.bililite.ui.PinLoginDialog(
            onDismiss = { showPinLogin = false },
            onDone = {
                showPinLogin = false
                forceRelogin = false
                LoginSession.setGuest(ctx, false); guestMode = false
                vm.exitGuest(); vm.rebind(); loggedIn = true
                bindChecked = false   // v2.4.1: PIN 恢复登录后同样重新校验绑定
            })
    }
    if (showPinSetup) {
        com.bililite.ui.PinSetupDialog(onDismiss = { showPinSetup = false }, onDone = { showPinSetup = false })
    }
    if (showPinInvite) {
        com.bililite.core.TeakDialog(
            onDismissRequest = {
                showPinInvite = false
                ctx.getSharedPreferences("pin_ui", 0).edit().putBoolean("invite_dismissed", true).apply()
            },
            title = { androidx.compose.material3.Text("设置 PIN 码？") },
            text = {
                androidx.compose.material3.Text(
                    "设置 3 个密码后，换设备或清数据时输入即可免扫码/验证码恢复登录和云端数据。现在设置吗？",
                    fontSize = 13.sp, lineHeight = 19.sp)
            },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = {
                    showPinInvite = false; showPinSetup = true
                }) { androidx.compose.material3.Text("设置 PIN") }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = {
                    showPinInvite = false
                    ctx.getSharedPreferences("pin_ui", 0).edit().putBoolean("invite_dismissed", true).apply()
                }) { androidx.compose.material3.Text("暂不") }
            })
    }
    if (!loggedIn && !guestMode) {
        LoginScreen(loginVm,
            forceRelogin = forceRelogin,
            onDone = {
                forceRelogin = false
                LoginSession.setGuest(ctx, false); guestMode = false; vm.exitGuest(); vm.rebind(); loggedIn = true
                bindChecked = false   // v2.4.1: 刚登录，重新校验一次绑定状态（失败就弹引导页）
            },
            onGuest = { forceRelogin = false; LoginSession.setGuest(ctx, true); guestMode = true },
            onPinLogin = { showPinLogin = true })
        return
    }
    // v2.4.1: 首次校验还没跑完时给一个安静等待页。
    // 否则「已登录但没绑定」的用户会先看到主界面，两秒后被踢到引导页，观感很糟。
    // 已连通的用户走快路径（本地读 prefs），这里根本不会出现。
    if (loggedIn && !guestMode && !bindChecked) {
        Box(
            Modifier.fillMaxSize().background(com.bililite.core.C.bg),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                androidx.compose.material3.CircularProgressIndicator(
                    color = com.bililite.core.C.t2,
                    strokeWidth = 2.dp,
                    modifier = Modifier.size(26.dp)
                )
                Spacer(Modifier.height(12.dp))
                Text("正在校验云端账号…", color = com.bililite.core.C.t2, fontSize = 12.sp)
            }
        }
        return
    }
    // v2.4.1: 主动绑定引导页。放在登录页之后、主界面之前 ——
    // 用户已经是登录态（能看视频），但云端账号建不起来，卡在这一页把 UID 补齐即可。
    if (needBind && !bindSkipped) {
        AccountGuideScreen(
            onDone = { _, _ ->
                needBind = false
                bindSkipped = false
                vm.api.assignCookie(LoginSession.cookieString(ctx))
                vm.api.dedeUserId = LoginSession.dedeUserId(ctx)
                bindTick++
            },
            onSkip = { bindSkipped = true },
            onLogout = {
                LoginSession.clear(ctx)
                com.bililite.core.BackendApi.clearAll(ctx)
                com.bililite.core.AccountBinding.clearManualFlag(ctx)
                LoginSession.setGuest(ctx, false)
                vm.exitGuest(); vm.rebind()
                loggedIn = false; guestMode = false
                needBind = false; bindSkipped = false
            }
        )
        return
    }
    var tab by rememberSaveable { mutableIntStateOf(0) } // 0 首页 1 截图 2 番茄钟 3 娱乐 4 BiliLearn 5 我的
    var showAiNotesLibrary by rememberSaveable { mutableStateOf(false) }
    val aiOpenScope = rememberCoroutineScope()
    // v3.4.0：BiliLearn 学习页打开时把底栏收起来，笔记占满整屏。
    var learnActive by rememberSaveable { mutableStateOf(false) }
    val glassNavItems = listOf(
        GlassNavItem("首页", Icons.Filled.Home),
        GlassNavItem("截图", Icons.Filled.PhotoCamera),
        GlassNavItem("番茄钟", Icons.Filled.Timer),
        GlassNavItem("娱乐", Icons.Filled.SportsEsports),
        // v3.4.0：BiliLearn 升为一级分栏——选课、笔记、自测、脑图、答疑都在这一栏里。
        GlassNavItem("BiliLearn", Icons.Filled.School),
        GlassNavItem("我的", Icons.Filled.Person)
    )
    // v3.5.2: Agent 找课页已移除，AI 岛改为「总结当前视频」
    var showAiLoginPrompt by rememberSaveable { mutableStateOf(false) }
    val tabState = rememberSaveableStateHolder()
    var updateNotes by remember { mutableStateOf<Pair<String, String>?>(null) }
    var updateApkUrl by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        try {
            @Suppress("DEPRECATION")
            val pkg = ctx.packageManager.getPackageInfo(ctx.packageName, 0)
            @Suppress("DEPRECATION")
            val vc = if (Build.VERSION.SDK_INT >= 28) pkg.longVersionCode.toInt() else pkg.versionCode
            val result = com.bililite.core.BackendApi.updateCheck(ctx, vc)
            if (result.optBoolean("update", false)) {
                val latest = result.optJSONObject("latest")
                val name = latest?.optString("name").orEmpty()
                val notes = latest?.optString("notes").orEmpty()
                val installed = pkg.versionName.orEmpty().ifBlank { vc.toString() }
                val versions = if (name.isBlank()) "当前版本 $installed" else "当前版本 $installed → $name"
                updateNotes = versions to notes.ifBlank { "有新版本可用，请前往下载更新。" }
                // v3.5.1: 后端 update/check 原本就返回 apkUrl，但旧弹窗只有「知道了」用不上；
                // 这里对齐上：能拿到下载地址时给出「下载更新」按钮。
                val apk = result.optString("apkUrl", "")
                updateApkUrl = when {
                    apk.isBlank() -> null
                    apk.startsWith("http://") || apk.startsWith("https://") -> apk
                    else -> com.bililite.core.BackendApi.BASE_URL + apk
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) { /* 检查更新失败不影响主流程 */ }
    }
    updateNotes?.let { (versions, notes) ->
        TeakDialog(
            onDismissRequest = { updateNotes = null; updateApkUrl = null },
            title = { Text("发现新版本") },
            text = {
                Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                    Text(versions, color = C.t1, style = MaterialTheme.typography.labelLarge)
                    Spacer(Modifier.height(8.dp))
                    Text(notes, fontSize = 13.sp, color = C.t2)
                }
            },
            confirmButton = {
                val url = updateApkUrl
                if (url != null) {
                    TextButton(onClick = {
                        try {
                            val intent = Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url))
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            ctx.startActivity(intent)
                        } catch (_: Exception) {
                        }
                        updateNotes = null; updateApkUrl = null
                    }) { Text("下载更新") }
                } else {
                    TextButton(onClick = { updateNotes = null }) { Text("知道了") }
                }
            },
            dismissButton = if (updateApkUrl != null) {
                { TextButton(onClick = { updateNotes = null; updateApkUrl = null }) { Text("知道了") } }
            } else null
        )
    }
    // v2.0 fix: 游客点击任何 AI 入口时的统一提示（AI 找课在首页，AI 笔记库在「我的」）
    if (showAiLoginPrompt) {
        TeakDialog(
            onDismissRequest = { showAiLoginPrompt = false },
            title = { Text("AI 功能需要登录") },
            text = {
                Text(
                    "AI 总结、AI 笔记、AI 字幕都需要先登录 B 站账号。\n\n" +
                        "游客模式可以看视频、管理订阅、使用番茄钟，但 AI 请求需要账号身份与用量统计，" +
                        "因此不对游客开放。",
                    fontSize = 13.sp, color = C.t1, lineHeight = 20.sp
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showAiLoginPrompt = false
                    LoginSession.setGuest(ctx, false)
                    vm.exitGuest(); vm.rebind(); loggedIn = false; guestMode = false
                }) { Text("去登录", color = C.t1) }
            },
            dismissButton = {
                TextButton(onClick = { showAiLoginPrompt = false }) {
                    Text("继续游客", color = C.t2)
                }
            },
            containerColor = C.card
        )
    }

    var playing by remember { mutableStateOf<PlaybackEntry?>(null) }
    // v3.5.0: UP 主主页（从播放页点 UP 头像/名字进入）与 AI 岛可调状态
    var viewingUp by remember { mutableStateOf<UpTarget?>(null) }
    var exitHintAt by remember { mutableLongStateOf(0L) }
    fun navigateBack() {
        when {
            viewingUp != null -> viewingUp = null
            playing != null -> playing = null
            showAiNotesLibrary -> showAiNotesLibrary = false
            tab != 0 -> tab = 0
            else -> {
                val now = android.os.SystemClock.elapsedRealtime()
                if (exitHintAt > 0 && now - exitHintAt < 2000) activity?.finish()
                else {
                    exitHintAt = now
                    Toast.makeText(ctx, "再按一次返回退出", Toast.LENGTH_SHORT).show()
                }
                return
            }
        }
        exitHintAt = 0L
    }
    BackHandler { navigateBack() }
    val dispatchBack = rememberUpdatedState<() -> Unit>({
        if (activity != null) activity.onBackPressedDispatcher.onBackPressed() else navigateBack()
    })
    val homeListState = androidx.compose.foundation.lazy.rememberLazyListState()
    val homeGridState = androidx.compose.foundation.lazy.grid.rememberLazyGridState()
    val cur = playing
    val islandState = rememberAgentIslandState()
    Box(Modifier.fillMaxSize().leftEdgeBack { dispatchBack.value() }) {
        viewingUp?.let { target ->
            key(target.mid) {
                PageEnter {
                    UpProfileScreen(
                        api = vm.api,
                        target = target,
                        onBack = { viewingUp = null },
                        onPlay = { video, list ->
                            viewingUp = null
                            playing = PlaybackEntry(PlayReq(video, list))
                        }
                    )
                }
            }
            return@Box
        }
        if (cur != null) {
            key(cur) {
                val v = cur.request.video
                val up = vm.ups.firstOrNull { it.id == v.upId }
                var start by remember { mutableStateOf<PlaybackStart?>(null) }
                var seasonName by remember { mutableStateOf("") }
                var seasonSections by remember { mutableStateOf(emptyList<BiliViewModel.SeasonSection>()) }
                LaunchedEffect(Unit) {
                    val saved = if (cur.seekSec == null && cur.resume) {
                        try { vm.lastWatch(v.id) }
                        catch (e: CancellationException) { throw e }
                        catch (_: Exception) { null }
                    } else null
                    val entryCid = cur.cid.takeIf { it > 0 } ?: v.cid
                    val savedCid = saved?.cid?.takeIf { it > 0 }
                    val startCid = if (cur.request.localPath != null || cur.seekSec != null) entryCid
                        else savedCid ?: entryCid
                    val startSec = cur.seekSec ?: saved?.takeIf {
                        it.cid == startCid || (it.cid == 0L && startCid == entryCid && cur.request.localPath == null)
                    }?.secs ?: 0L
                    start = PlaybackStart(startCid, startSec.coerceAtLeast(0L))
                }
                LaunchedEffect(v.bvid) {
                    val (name, sections) = vm.fetchSeasonSectioned(v.bvid)
                    seasonName = name
                    seasonSections = sections
                }
                val seasonPlaylist = remember(seasonSections) {
                    seasonSections.flatMap { it.videos }.distinctBy { it.bvid }
                }
                val playlist = cur.request.playlist.takeIf { it.size > 1 }
                    ?: seasonPlaylist.ifEmpty { cur.request.playlist }
                val entry = start
                // v3.3.0：从被点开的卡片原地长到全屏（澎湃 OS 4 的窗口展开）
                val openSource = remember(cur) { VideoOpenMotion.take() }
                if (entry == null) {
                    Surface(Modifier.fillMaxSize(), color = BILIBLACK) {
                        Box(Modifier.fillMaxSize()) {
                            IconButton(onClick = { navigateBack() }, modifier = Modifier.align(Alignment.TopStart)) {
                                Icon(Icons.Filled.ArrowBack, contentDescription = "返回", tint = C.t1)
                            }
                            CircularProgressIndicator(Modifier.align(Alignment.Center))
                        }
                    }
                } else {
                    Box(Modifier.fillMaxSize().videoOpenReveal(openSource)) {
                    PlayerScreen(ctx = ctx, api = vm.api, bvid = v.bvid,
                        cid = entry.cid, initialSec = entry.sec,
                        title = v.title, upName = up?.name.orEmpty(), upFace = up?.face.orEmpty(),
                        upId = v.upId,
                        onOpenUp = { mid, name, face -> viewingUp = UpTarget(mid, name, face) },
                        islandState = islandState,
                        onIslandOpen = {
                            if (guestMode) { showAiLoginPrompt = true; false } else true
                        },
                        onBack = ::navigateBack, durationSec = v.durationSec,
                        playCount = v.playCount, pubdate = v.pubdate,
                        resolveCid = { vm.resolveCid(it) },
                        onProgress = { secs, cid, duration -> vm.recordProgress(v.id, secs, duration, cid) },
                        onFlush = { secs, cid, duration -> vm.flushProgress(v.id, secs, duration, cid) },
                        relatedVideos = vm.vids.filter { it.upId == v.upId && it.id != v.id }
                            .sortedByDescending { it.pubdate }.take(30),
                        onPlayOther = { other ->
                            if (other.bvid != v.bvid) {
                                val nextList = playlist.takeIf { list -> list.any { it.bvid == other.bvid } }
                                    ?: seasonPlaylist.takeIf { list -> list.any { it.bvid == other.bvid } }
                                    ?: listOf(other)
                                playing = PlaybackEntry(PlayReq(other, nextList), funMode = cur.funMode)
                            }
                        },
                        playlist = playlist,
                        onEnded = {
                            val idx = playlist.indexOfFirst { it.bvid == v.bvid }
                            if (idx >= 0) playlist.getOrNull(idx + 1)?.let { next ->
                                playing = PlaybackEntry(PlayReq(next, playlist), resume = false,
                                    funMode = cur.funMode)
                            }
                        },
                        bookmarks = vm.bookmarks,
                        onAddBookmark = { bvid, t, cid, idx, pt, ts -> vm.addBookmark(bvid, t, cid, idx, pt, ts) },
                        onRenameBookmark = { id, note -> vm.renameBookmark(id, note) },
                        onDeleteBookmark = { id -> vm.deleteBookmark(id) },
                        localPath = cur.request.localPath,
                        cachedPathResolver = { vm.cachedPath(v.bvid, it) },
                        onCache = { qn, cid -> vm.cacheVideo(v, cid, qn) },
                        caching = vm.caching, cacheMsg = vm.cacheMsg,
                        seasonName = seasonName, seasonVideos = seasonPlaylist,
                        seasonSections = seasonSections,
                        // v2.8.0: 截图——播放器内一键截图，入库后可在「我的 → 截图」与播放器分栏查看
                        screenshots = vm.screenshots,
                        onAddScreenshot = { rec -> vm.addScreenshot(rec) },
                        onDeleteScreenshot = { rec -> vm.deleteScreenshot(rec) },
                        funMode = cur.funMode)
                    }
                }
            }
            return@Box
        }
        if (showAiNotesLibrary) {
            PageEnter {
                com.bililite.ainotes.AiNotesLibraryScreen(
                    onDismiss = ::navigateBack,
                    onOpenVideo = { bvid, cid, title, posMs ->
                        showAiNotesLibrary = false
                        aiOpenScope.launch {
                            val known = vm.vids.firstOrNull { it.bvid == bvid }
                            val data = runCatching {
                                withContext(Dispatchers.IO) { vm.api.videoView(bvid) }.optJSONObject("data")
                            }.getOrNull()
                            val video = Video(
                                id = data?.optLong("aid")?.takeIf { it > 0L } ?: known?.id ?: 0L,
                                bvid = bvid,
                                cid = cid.takeIf { it > 0L }
                                    ?: data?.optLong("cid")?.takeIf { it > 0L }
                                    ?: known?.cid ?: 0L,
                                upId = data?.optJSONObject("owner")?.optString("mid")
                                    ?: known?.upId.orEmpty(),
                                title = data?.optString("title")?.ifBlank { title }
                                    ?: known?.title ?: title,
                                durationSec = data?.optInt("duration")
                                    ?: known?.durationSec ?: 0,
                                pic = data?.optString("pic")?.let {
                                    if (it.startsWith("//")) "https:$it" else it
                                } ?: known?.pic.orEmpty(),
                            )
                            playing = PlaybackEntry(
                                PlayReq(video, listOf(video)),
                                cid = video.cid,
                                seekSec = ((posMs ?: 0L) / 1000L).coerceAtLeast(0L),
                                resume = posMs == null,
                            )
                        }
                    },
                )
            }
            return@Box
        }
        val tabContent: @Composable (Boolean, Int) -> Unit = { wide, tabIndex ->
            tabState.SaveableStateProvider(tabIndex) {
                when (tabIndex) {
                    0 -> HomeScreen(vm,
                        onPlay = { video, list -> playing = PlaybackEntry(PlayReq(video, list)) },
                        isTablet = wide, listState = homeListState, gridState = homeGridState,
                        onOpenAgent = {
                            // v3.5.2: 游客不能使用 AI 功能；非游客跳到 BiliLearn 选视频总结
                            if (guestMode) showAiLoginPrompt = true else tab = 4
                        })
                    // v3.1.0：截图升为一级分栏。按视频分组，点缩略图直接跳回当时进度。
                    1 -> ScreenshotGalleryScreen(
                        vm = vm,
                        onPlayAt = { video, cid, sec ->
                            playing = PlaybackEntry(PlayReq(video, listOf(video)), cid, sec)
                        }
                    )
                    2 -> com.bililite.pomodoro.PomodoroScreen(
                        onDismiss = ::navigateBack,
                        onOpenFunZone = { tab = 3 }
                    )
                    // v2.5：娱乐独立分区。从这里播放的视频带 funMode，播放器才开放全部弹幕。
                    3 -> FunZoneScreen(vm, isTablet = wide, onPlay = { video, list ->
                        playing = PlaybackEntry(PlayReq(video, list), funMode = true)
                    })
                    // v3.4.0：BiliLearn 一级分栏——选课、历史、笔记、自测都从这里进。
                    4 -> com.bililite.learn.BiliLearnTabScreen(
                        vm = vm,
                        isTablet = wide,
                        guestMode = guestMode,
                        onPlayAt = { video, sec ->
                            playing = PlaybackEntry(PlayReq(video, listOf(video)), video.cid, sec)
                        },
                        onLearnActive = { learnActive = it },
                    )
                    5 -> ProfileScreen(vm, onLoggedOut = {
                        LoginSession.setGuest(ctx, false)
                        vm.exitGuest(); vm.rebind(); loggedIn = false; guestMode = false; tab = 0
                        tabState.removeState(5)
                    },
                        onPlay = { video, list -> playing = PlaybackEntry(PlayReq(video, list)) },
                        onPlayWithCid = { video, cid, sec, list ->
                            playing = PlaybackEntry(PlayReq(video, list), cid, sec)
                        },
                        onPlayBookmark = { video, cid, sec, list ->
                            playing = PlaybackEntry(PlayReq(video, list), cid, sec)
                        },
                        onPlayCache = { video, path ->
                            playing = PlaybackEntry(PlayReq(video, listOf(video), path))
                        },
                        onOpenAiNotes = { showAiNotesLibrary = true },
                        onOpenScreenshots = { tab = 1 },
                        guestMode = guestMode,
                        // v2.3.6 fix: 原来只设 guestMode=false，但登录页显示条件是 !loggedIn && !guestMode。
                        // 用户在「我的」页点「重新登录/去登录」时 loggedIn 仍是 true，登录页根本不出现——
                        // 表现为「点不进去/点了没反应」。这里同步把 loggedIn 置 false，真正跳到登录页。
                        onLogin = {
                            // v2.3.6b: 强制重登——清掉本地失效 cookie，否则登录页一进来
                            // 检测到 isLoggedIn 就直接 onDone 闪回首页（用户反馈的「一点就闪到首页」）。
                            forceRelogin = true
                            LoginSession.clear(ctx)
                            com.bililite.core.BackendApi.clearAll(ctx)
                            LoginSession.setGuest(ctx, false)
                            guestMode = false
                            loggedIn = false
                        })
                }
            }
        }
    // v3.5.0: 液态玻璃真采样。
    // 页面内容录进离屏图层；底栏 / AI 岛通过 overlay 挂载 —— 与采样层是兄弟节点，
    // 但仍在同一个 LocalLiquidGlass 下，才能拿到真实背景（旧版写在宿主外只能走兜底）。
    Box(Modifier.fillMaxSize()) {
    LiquidGlassHost(
        Modifier.fillMaxSize(),
        active = com.bililite.core.BiliTheme.liquidGlass,
        overlay = {
            // AI 悬浮岛：可拖动/缩放/线性透明度，视频页由 PlayerScreen 自己绘制
            // v3.5.1 fix：播放页不再叠加这一层，否则与 PlayerScreen 的岛重叠，
            // 表现为「AI 岛有显示 bug」（两个岛互相盖住、拖动错位）。
            if (!learnActive && playing == null) {
                AgentIslandOverlay(
                    state = islandState,
                    onOpenAgent = {
                        if (guestMode) showAiLoginPrompt = true else tab = 4
                    },
                )
            }
            // v3.5.3：BiliLearn 后台生成进度（离开学习页也持续显示）
            if (!learnActive) {
                com.bililite.learn.LearnJobBanner(
                    modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 108.dp),
                    onClick = { tab = 4 },
                )
            }
            // v3.2.0：手机与平板共用同一个浮动 Dock。平板居中限宽成岛，手机贴底满宽。
            // 长按可拖动（沿底边平移 + 向上抬起），双击回中；玻璃开关只决定材质，形状和手势一致。
            if (!learnActive) {
                DraggableDockHost(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .then(if (isTablet) Modifier.widthIn(max = 560.dp) else Modifier),
                ) {
                    // v3.4.0：底栏换成 PiliGlass 同款——真采样玻璃 + 跟手透镜 + 橡胶拉伸。
                    PiliGlassNavigationBar(
                        selectedIndex = tab,
                        items = glassNavItems,
                        onSelect = { tab = it },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    ) {
    Box(Modifier.fillMaxSize().then(if (isTablet) Modifier.statusBarsPadding() else Modifier)) {
        // v0.4.19 插件系统: 主题插件的背景图(若有)铺满
        val bgPath = if (isTablet) com.bililite.core.BiliTheme.backgroundImagePathTablet
                     else com.bililite.core.BiliTheme.backgroundImagePath
        if (bgPath != null) {
            val bmp = remember(bgPath) {
                try { BitmapFactory.decodeFile(bgPath)?.asImageBitmap() } catch (_: Exception) { null }
            }
            if (bmp != null) {
                Image(bitmap = bmp, contentDescription = null,
                    modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            }
        }
        // 底色：玻璃模式不再靠「彩色光斑」假装背景，直接铺主题底色。
        if (com.bililite.core.BiliTheme.liquidGlass) {
            Box(Modifier.fillMaxSize().background(C.bg))
        }
        Surface(Modifier.fillMaxSize(),
            color = if (bgPath != null || com.bililite.core.BiliTheme.liquidGlass) Color.Transparent else BILIBLACK) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val isTabletLocal = maxWidth >= 600.dp
            if (isTabletLocal) {
                // v3.2.0：平板导航从右侧竖栏挪到底部，变成居中的悬浮岛。
                // 和手机同一套 bdFun Dock（长按可拖动、可抬起、双击回中），只是限宽 560dp、居中。
                // 首页/截图/娱乐自带底部留白；番茄钟与我的补 96dp，避免最后一行被岛压住。
                Box(Modifier.fillMaxSize().padding(
                    bottom = if (tab == 0 || tab == 1 || tab == 3 || tab == 4) 0.dp else 96.dp)) {
                    TabPager(tab) { index -> tabContent(true, index) }
                }
            } else {
                // 手机: 页面铺满整屏，底栏浮在上面。首页/娱乐列表自带 104/96dp 底部留白，
                // 其余两页补 84dp，保证最后一行不被底栏压住。
                Box(Modifier.fillMaxSize().then(
                    if (tab == 0 || tab == 1 || tab == 3 || tab == 4) Modifier else Modifier.padding(bottom = 84.dp)
                )) {
                    TabPager(tab) { index -> tabContent(false, index) }
                }
            }
        }
        }
    }
    }
    }
    } // 导航容器（播放器 / 全屏页 / 主界面都在这个 Box 里）
}

/**
 * v2.5：全屏覆盖页的进场。
 *
 * 淡入 + 从下方 28dp 推上来，缓动「快出慢入」。之前的硬切在高刷屏上很扎眼——
 * 尤其是从播放器返回、再进 AI 找课时，连续两次硬切会像画面闪断。
 * v2.8.0: 动效参数收敛到 NeoMotion（emil skills 准则：进场 ease-out、可中断）。
 */
@Composable
private fun PageEnter(content: @Composable () -> Unit) {
    val anim = remember { androidx.compose.animation.core.Animatable(0f) }
    LaunchedEffect(Unit) {
        anim.animateTo(1f, tween(NeoMotion.DUR_ENTER, easing = NeoMotion.emphasized))
    }
    Box(
        Modifier.fillMaxSize().graphicsLayer {
            alpha = anim.value
            translationY = (1f - anim.value) * 28.dp.toPx()
        }
    ) { content() }
}

/**
 * v2.5：tab 切换的平滑过渡。
 *
 * 淡入 + 极小幅度的横向轻推，缓动取「快出慢入」——切换是"滑进来"而不是"闪一下"。
 * 位移刻意只给 1/14 屏宽：底部导航之间是平级关系，大幅滑动会显得像页面跳转，
 * 反而让人误以为层级变深了。
 * v2.8.0: 参数收敛到 NeoMotion；AnimatedContent 天然可中断（动画中途再点 tab，
 * 从当前位置继续，不跳回起点）。
 */
@Composable
private fun TabPager(selected: Int, content: @Composable (Int) -> Unit) {
    AnimatedContent(
        targetState = selected,
        transitionSpec = {
            val forward = targetState >= initialState
            val enter = fadeIn(tween(NeoMotion.DUR_MICRO, easing = NeoMotion.snappy)) +
                slideInHorizontally(
                    animationSpec = tween(NeoMotion.DUR_ENTER, easing = NeoMotion.emphasized),
                    initialOffsetX = { full -> if (forward) full / 14 else -full / 14 }
                )
            enter togetherWith fadeOut(tween(NeoMotion.DUR_EXIT / 2))
        },
        label = "tab"
    ) { index -> content(index) }
}

private data class PlaybackEntry(
    val request: PlayReq,
    val cid: Long = 0L,
    val seekSec: Long? = null,
    val resume: Boolean = true,
    // v2.5: 播放来源是否为娱乐区块。决定播放器是否开放「全部弹幕」。
    val funMode: Boolean = false
)

private data class PlaybackStart(val cid: Long, val sec: Long)

/** 左缘侧滑和系统返回共用 dispatcher，让当前页面先处理返回。 */
private fun Modifier.leftEdgeBack(onBack: () -> Unit): Modifier = pointerInput(Unit) {
    val edge = 24.dp.toPx()
    val distance = 48.dp.toPx()
    val slop = viewConfiguration.touchSlop
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        if (down.position.x > edge) return@awaitEachGesture
        var dragging = false
        var completed = false
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            if (event.changes.count { it.pressed } > 1) return@awaitEachGesture
            val change = event.changes.firstOrNull { it.id == down.id } ?: return@awaitEachGesture
            val delta = change.position - down.position
            if (!dragging) {
                if (delta.x < -slop || (abs(delta.y) > slop && abs(delta.y) >= delta.x)) return@awaitEachGesture
                dragging = delta.x > slop && delta.x > abs(delta.y)
            }
            if (dragging) {
                change.consume()
                if (!completed && delta.x >= distance) {
                    completed = true
                    onBack()
                }
            }
            if (!change.pressed) break
        }
    }
}

// 纯黑白主题(v0.4.9: 动态跟随深色模式)
val BILIBLACK: Color get() = com.bililite.core.C.bg
val BILICARD: Color get() = com.bililite.core.C.card
val BILILINE: Color get() = com.bililite.core.C.line

// ============================================================================
// v0.4.19: 首次使用同意弹窗(免责 + 隐私)
// ============================================================================
private fun readAsset(ctx: Context, name: String): String =
    try { ctx.assets.open(name).bufferedReader(Charsets.UTF_8).use { it.readText() } }
    catch (_: Exception) { "" }

@Composable
private fun TosDialog(onAgree: () -> Unit, onDisagree: () -> Unit) {
    val ctx = LocalContext.current
    val legal = remember { readAsset(ctx, "legal.md") }
    val privacy = remember { readAsset(ctx, "privacy.md") }
    Dialog(onDismissRequest = { /* 必须明确选择,点外部不可关闭 */ }) {
        com.bililite.core.TeakCard(
            shape = com.bililite.core.Teak.sheetShape,
            color = com.bililite.core.C.card,
            contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)
        ) {
            Column(Modifier.padding(16.dp)) {
                Text("使用须知", color = com.bililite.core.C.t1, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
                Text("请阅读并同意以下《开源致谢与法律声明》与《隐私政策》后继续使用。",
                    color = com.bililite.core.C.t2, fontSize = 12.sp)
                Spacer(Modifier.height(8.dp))
                Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                    Text(legal, color = com.bililite.core.C.t3, fontSize = 12.sp, lineHeight = 18.sp)
                    Spacer(Modifier.height(12.dp))
                    Text(privacy, color = com.bililite.core.C.t3, fontSize = 12.sp, lineHeight = 18.sp)
                }
                Spacer(Modifier.height(12.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedButton(onClick = onDisagree, modifier = Modifier.weight(1f)) {
                        Text("不同意并退出", color = com.bililite.core.C.t2)
                    }
                    Button(onClick = onAgree, modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(containerColor = com.bililite.core.C.block)) {
                        Text("同意并继续", color = com.bililite.core.C.onBlock)
                    }
                }
            }
        }
    }
}

/** 开屏动画：Canvas 实时绘制，平板/手机按屏幕尺寸自适应；艺术字用图标色带（蓝为主）。 */
@Composable
fun SplashScreen(onDone: () -> Unit) {
    var alpha by remember { mutableStateOf(0f) }
    val density = LocalDensity.current
    val res = LocalContext.current.resources
    val measurer = rememberTextMeasurer()
    // 软件图标替换原四角星；inScaled=false 避免 mdpi→xxhdpi 放大占内存。
    // v2.3.4: ic_launcher 在 API26+ 是自适应图标 XML，BitmapFactory 解不出来（返回 null，
    // 于是开屏中间空白）；这里改解 foreground 的 PNG 位图，保证任何系统都能画出来。
    val icon: ImageBitmap? = remember {
        try {
            val o = android.graphics.BitmapFactory.Options().apply { inScaled = false }
            android.graphics.BitmapFactory.decodeResource(res, R.mipmap.ic_launcher_foreground, o)?.asImageBitmap()
        } catch (_: Throwable) { null }
    }
    LaunchedEffect(Unit) {
        alpha = 1f
        delay(1500)          // 停留 1.5s
        alpha = 0f           // 淡出 0.3s
        delay(300)
        onDone()
    }
    Box(Modifier.fillMaxSize().background(Color.White)) {
        Canvas(Modifier.fillMaxSize().graphicsLayer { this.alpha = alpha }) {
            val w = size.width
            val h = size.height
            val unit = minOf(w, h)                  // 自适应基准：取较短边
            val cx = w / 2f
            val cy = h * 0.40f

            // v2.5.0: 纯净开屏——纯白背景（Box 已是 Color.White），去掉柔光与网格，
            // 只保留软件图标 + 图标配色（紫#7C5CFF→蓝#3B82F6→青#22D3EE）的 NeoBiliLite 标题。

            // 软件图标（居中偏上）
            val isz = unit * 0.16f
            val iconY = cy - isz * 0.62f
            icon?.let { drawImage(it, dstOffset = IntOffset((cx - isz / 2f).toInt(), iconY.toInt()), dstSize = IntSize(isz.toInt(), isz.toInt())) }

            // 标题：NeoBiliLite，单层平面字，用图标本身的紫→蓝→青配色，笔画干净清晰。
            val titleSize = with(density) { (unit * 0.10f).toSp() }
            val tStyle = TextStyle(
                fontSize = titleSize, fontWeight = FontWeight.Bold,
                letterSpacing = with(density) { (unit * 0.001f).toSp() })
            val tl = measurer.measure("NeoBiliLite", tStyle)
            val titleX = cx - tl.size.width / 2f
            val titleY = iconY + isz + unit * 0.03f
            drawText(tl, topLeft = Offset(titleX, titleY),
                brush = Brush.horizontalGradient(listOf(
                    Color(0xFF7C5CFF), Color(0xFF3B82F6), Color(0xFF22D3EE))))
        }
        // v2.3.4: 去掉屏幕底部的品牌字与「把视频变成可复习的笔记」小字，画面更干净
    }
}

// ============================================================================
// v1.0.0: 崩溃回执
// 目的很单纯——崩了要能看见原因。堆栈由 MainActivity 的默认异常处理器写入
// filesDir/bililite_crash.txt，这里在下次启动时读出来展示（限 10 分钟内，避免老文件反复弹）。
// ============================================================================
object CrashReport {
    private const val FILE = "bililite_crash.txt"
    private const val WINDOW_MS = 10 * 60 * 1000L

    fun recent(ctx: Context): String? = try {
        val f = java.io.File(ctx.filesDir, FILE)
        if (!f.exists()) null
        else if (System.currentTimeMillis() - f.lastModified() > WINDOW_MS) null
        else {
            val txt = f.readText()
            if (txt.isBlank()) null else txt.take(6000)
        }
    } catch (_: Throwable) { null }

    fun clear(ctx: Context) {
        try { java.io.File(ctx.filesDir, FILE).delete() } catch (_: Throwable) {}
    }
}

@Composable
private fun CrashReportScreen(text: String, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    // 刻意只用最基础组件，避免这里再次崩
    Column(
        Modifier.fillMaxSize().background(Color(0xFF14161C)).padding(20.dp)
    ) {
        Text("上次启动异常退出", color = Color(0xFFEDEEF2), fontSize = 18.sp,
            fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(6.dp))
        Text("下面是崩溃堆栈，复制或截图发给开发者即可定位。不影响已保存的订阅与笔记。",
            color = Color(0xFF8A8F9C), fontSize = 12.sp, lineHeight = 18.sp)
        Spacer(Modifier.height(14.dp))
        Column(
            Modifier.weight(1f).fillMaxWidth()
                .background(Color(0xFF0C0D11), RoundedCornerShape(10.dp))
                .padding(12.dp)
                .verticalScroll(rememberScrollState())
        ) {
            Text(text, color = Color(0xFFB9BEC9), fontSize = 10.sp,
                lineHeight = 15.sp, fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace)
        }
        Spacer(Modifier.height(14.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton(
                onClick = {
                    try {
                        val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE)
                            as? android.content.ClipboardManager
                        cm?.setPrimaryClip(android.content.ClipData.newPlainText("crash", text))
                        Toast.makeText(ctx, "已复制堆栈", Toast.LENGTH_SHORT).show()
                    } catch (_: Throwable) {}
                },
                modifier = Modifier.weight(1f)
            ) { Text("复制堆栈", color = Color(0xFFEDEEF2)) }
            Button(
                onClick = onDismiss,
                modifier = Modifier.weight(1f),
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF6D5CF6))
            ) { Text("继续进入", color = Color.White) }
        }
    }
}