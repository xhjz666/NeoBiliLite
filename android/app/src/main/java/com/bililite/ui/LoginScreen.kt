package com.bililite.ui

import com.bililite.core.LoginSession
import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import org.json.JSONObject
import com.bililite.core.TeakTextField

/** 登录界面(白主题):扫码 / 验证码 / 密码 三个标签。
 *  v0.8.0: 支持「游客进入」——不登录也能看热门/排行榜/全网搜索视频,
 *  仅云端收藏与账号相关功能需登录。 */
@Composable
fun LoginScreen(vm: LoginViewModel, onDone: () -> Unit, onGuest: () -> Unit = {}, onPinLogin: () -> Unit = {},
                forceRelogin: Boolean = false) {
    val ctx = LocalContextSafe()
    LaunchedEffect(Unit) {
        // v2.3.6: 强制重登模式（账号标识缺失/主动重登）——跳过「本地有 cookie 就直接 onDone」，
        // 否则会闪回首页、永远补不回 mid。onLogin 已提前清掉本地 cookie。
        if (!forceRelogin) {
            vm.applySavedCookie()
            if (LoginSession.isLoggedIn(ctx)) { onDone(); return@LaunchedEffect }
        }
        vm.generate()
        vm.onLoggedIn = onDone
    }
    // 切后台暂停轮询,回前台恢复,避免后台超时"轮询失败"
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val obs = LifecycleEventObserver { _, e ->
            when (e) {
                Lifecycle.Event.ON_PAUSE -> vm.pausePoll()
                Lifecycle.Event.ON_RESUME -> {
                    if (forceRelogin) { vm.resumePoll() }   // 强制重登：不认本地 cookie，保持登录页
                    else { vm.applySavedCookie(); if (!LoginSession.isLoggedIn(ctx)) vm.resumePoll() else vm.onLoggedIn?.invoke() }
                }
                else -> {}
            }
        }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs); vm.pausePoll() }
    }

    var tab by remember { mutableStateOf(0) } // 0 PIN 1 扫码 2 密码 3 验证码

    Column(
        Modifier.fillMaxSize().background(com.bililite.core.C.bg).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(Modifier.height(28.dp))
        // v0.9.0: 品牌标识——竖条渐变 + 渐变字标，与应用图标同一条色带
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.width(4.dp).height(24.dp)
                    .clip(androidx.compose.foundation.shape.RoundedCornerShape(2.dp))
                    .background(com.bililite.core.Neo.brandGradient)
            )
            Spacer(Modifier.width(10.dp))
            NeoWordmark(fontSize = 27.sp)
        }
        Spacer(Modifier.height(10.dp))
        Text("把视频变成可复习的笔记", fontSize = 13.sp,
            color = com.bililite.core.C.t2, letterSpacing = 0.4.sp)
        Spacer(Modifier.height(28.dp))

        // v2.5.2: PIN 码登录作为主入口（默认选中），扫码/密码/验证码并列备选
        // v3.1.0：M3 TabRow（下划线 + 等宽 Tab）换成 bdFun 的胶囊分段控件
        val loginTabs = listOf("PIN 码登录", "扫码登录", "密码登录", "验证码登录")
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            com.bililite.core.TeakSegmented(
                options = loginTabs,
                selected = tab,
                onSelect = { tab = it },
            )
        }
        Spacer(Modifier.height(8.dp))

        when (tab) {
            0 -> PinTab(onDone)
            1 -> QrTab(vm)
            2 -> PasswordTab(vm)
            3 -> SmsTab(vm)
        }

        // 登录错误提示(全局)
        val st = vm.state.value
        if (st is LoginState.Error) {
            Spacer(Modifier.height(12.dp))
            Text(st.msg, color = Color(0xFFFF3B30), textAlign = TextAlign.Center, fontSize = 12.sp)
        }

        // v0.8.0: 游客进入——免登录看视频
        Spacer(Modifier.height(20.dp))
        Row(verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()) {
            Box(Modifier.weight(1f).height(1.dp).background(com.bililite.core.C.line))
            Text("  或  ", color = com.bililite.core.C.t3, fontSize = 12.sp)
            Box(Modifier.weight(1f).height(1.dp).background(com.bililite.core.C.line))
        }
        Spacer(Modifier.height(12.dp))
        OutlinedButton(onClick = onGuest,
            colors = ButtonDefaults.outlinedButtonColors(contentColor = com.bililite.core.C.t1),
            border = androidx.compose.foundation.BorderStroke(1.dp, com.bililite.core.C.t2),
            modifier = Modifier.fillMaxWidth().height(46.dp)) {
            Text("游客进入 · 免登录使用", fontSize = 14.sp)
        }
        Spacer(Modifier.height(8.dp))
        Text("游客可订阅、追更、播放并使用本地笔记和番茄钟。\n在线 AI 需要服务授权或自定义 API 配置。",
            color = com.bililite.core.C.t3, fontSize = 11.sp,
            textAlign = TextAlign.Center, lineHeight = 16.sp)


    }
}

@Composable
private fun QrTab(vm: LoginViewModel) {
    val state = vm.state.value
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Spacer(Modifier.height(12.dp))
        when (state) {
            is LoginState.Loading -> CircularProgressIndicator(color = com.bililite.core.C.t1)
            is LoginState.NeedScan -> {
                val url = state.url
                val bmp = remember(url) { if (url.isNotEmpty()) encodeQr(url) else null }
                if (bmp != null) {
                    Image(bitmap = bmp.asImageBitmap(), contentDescription = "登录二维码",
                        modifier = Modifier.size(220.dp))
                } else {
                    Box(Modifier.size(220.dp).background(Color.White)){}
                }
                Spacer(Modifier.height(16.dp))
                Text("用 B 站 App 扫码登录", fontSize = 14.sp, color = com.bililite.core.C.t1)
                Text("扫码后在手机确认,等待自动跳转", fontSize = 11.sp, color = com.bililite.core.C.t2)
                Spacer(Modifier.height(14.dp))
                Button(colors = ButtonDefaults.buttonColors(containerColor = com.bililite.core.C.t1),
                    onClick = { vm.startPoll() }) { Text("我已扫码,刷新状态", color = Color.White) }
            }
            is LoginState.Scanned -> {
                Text("✓", fontSize = 34.sp, color = com.bililite.core.C.t1)
                Spacer(Modifier.height(10.dp))
                Text(state.msg, fontSize = 14.sp, color = com.bililite.core.C.t1)
                Spacer(Modifier.height(12.dp))
                CircularProgressIndicator(color = com.bililite.core.C.t1, strokeWidth = 3.dp)
            }
            is LoginState.Success -> { }
            is LoginState.Expired -> {
                Text("二维码已失效", color = com.bililite.core.C.t2)
                Spacer(Modifier.height(14.dp))
                Button(onClick = { vm.generate() }, colors = ButtonDefaults.buttonColors(containerColor = com.bililite.core.C.t1)) { Text("重新获取", color = Color.White) }
            }
            is LoginState.Error -> { } // 错误在全局显示
        }
    }
}

@Composable
private fun SmsTab(vm: LoginViewModel) {
    var tel by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    var captchaToken by remember { mutableStateOf("") }
    var captchaGt by remember { mutableStateOf("") }
    var captchaChallenge by remember { mutableStateOf("") }
    var showCaptcha by remember { mutableStateOf(false) }
    var countdown by remember { mutableIntStateOf(0) }

    LaunchedEffect(countdown) { if (countdown > 0) { delay(1000); countdown-- } }

    if (showCaptcha) {
        GeetestCaptcha(gt = captchaGt, challenge = captchaChallenge,
            onResult = { r -> showCaptcha = false; vm.sendSms(tel, captchaToken, r) },
            onDismiss = { showCaptcha = false })
    }

    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Spacer(Modifier.height(12.dp))
        TeakTextField(value = tel, onValueChange = { tel = it.filter { c -> c.isDigit() }.take(11) },
            label = { Text("手机号") }, singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
            modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            TeakTextField(value = code, onValueChange = { code = it.filter { c -> c.isDigit() }.take(6) },
                label = { Text("验证码") }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.weight(1f))
            Spacer(Modifier.width(8.dp))
            OutlinedButton(onClick = {
                if (tel.length != 11) { vm.smsMsg = "请输入 11 位手机号"; return@OutlinedButton }
                vm.viewModelScopeLaunchCaptcha { c ->
                    captchaToken = c.first; captchaGt = c.second; captchaChallenge = c.third; showCaptcha = true
                }
            }, enabled = countdown == 0) {
                Text(if (countdown > 0) "${countdown}s" else "获取验证码", color = com.bililite.core.C.t1)
            }
        }
        if (vm.smsMsg.isNotEmpty()) {
            Spacer(Modifier.height(6.dp))
            Text(vm.smsMsg, color = com.bililite.core.C.t2, fontSize = 12.sp)
        }
        Spacer(Modifier.height(16.dp))
        Button(onClick = { vm.smsLogin(tel, code) },
            enabled = code.length >= 4 && tel.length == 11,
            colors = ButtonDefaults.buttonColors(containerColor = com.bililite.core.C.t1),
            modifier = Modifier.fillMaxWidth()) { Text("登录", color = Color.White) }
    }
}

@Composable
private fun PasswordTab(vm: LoginViewModel) {
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var captchaToken by remember { mutableStateOf("") }
    var captchaGt by remember { mutableStateOf("") }
    var captchaChallenge by remember { mutableStateOf("") }
    var showCaptcha by remember { mutableStateOf(false) }

    if (showCaptcha) {
        GeetestCaptcha(gt = captchaGt, challenge = captchaChallenge,
            onResult = { r -> showCaptcha = false; vm.passwordLogin(username, password, captchaToken, r) },
            onDismiss = { showCaptcha = false })
    }

    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Spacer(Modifier.height(12.dp))
        TeakTextField(value = username, onValueChange = { username = it.trim() },
            label = { Text("手机号/邮箱/用户名") }, singleLine = true,
            modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(12.dp))
        TeakTextField(value = password, onValueChange = { password = it },
            label = { Text("密码") }, singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(16.dp))
        Button(onClick = {
            if (username.isBlank() || password.isBlank()) { vm.smsMsg = "请输入账号和密码"; return@Button }
            vm.viewModelScopeLaunchCaptcha { c ->
                captchaToken = c.first; captchaGt = c.second; captchaChallenge = c.third; showCaptcha = true
            }
        }, enabled = username.isNotBlank() && password.isNotBlank(),
            colors = ButtonDefaults.buttonColors(containerColor = com.bililite.core.C.t1),
            modifier = Modifier.fillMaxWidth()) { Text("登录", color = Color.White) }
    }
}

/** v2.5.2: PIN 码登录——直接内嵌在登录页作为主入口（原来是弹窗/小按钮）。
 *  换机、清数据后靠 3 个密码换回云端 cookie，免扫码免验证码。 */
@Composable
private fun PinTab(onDone: () -> Unit) {
    val ctx = LocalContextSafe()
    var who by remember { mutableStateOf("") }
    var p1 by remember { mutableStateOf("") }
    var p2 by remember { mutableStateOf("") }
    var p3 by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var msg by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()

    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Spacer(Modifier.height(12.dp))
        Text("输入设置 PIN 时的 3 个密码，免扫码直接恢复登录和云端数据。",
            color = com.bililite.core.C.t2, fontSize = 12.sp, textAlign = TextAlign.Center, lineHeight = 17.sp)
        Spacer(Modifier.height(12.dp))
        TeakTextField(who, { who = it }, label = { Text("云端 UID 或 B 站 UID") }, singleLine = true,
            modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(8.dp))
        TeakTextField(p1, { p1 = it }, label = { Text("密码 1") }, singleLine = true,
            visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(8.dp))
        TeakTextField(p2, { p2 = it }, label = { Text("密码 2") }, singleLine = true,
            visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(8.dp))
        TeakTextField(p3, { p3 = it }, label = { Text("密码 3") }, singleLine = true,
            visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(16.dp))
        Button(onClick = {
            if (who.isBlank() || p1.length < 4 || p2.length < 4 || p3.length < 4) {
                msg = "请填写 UID 和三个密码（每个至少 4 位）"; return@Button
            }
            busy = true; msg = ""
            scope.launch {
                try {
                    com.bililite.core.BackendApi.pinLogin(ctx, who.trim(), p1, p2, p3)
                    onDone()
                } catch (e: com.bililite.core.BackendApi.HttpError) {
                    msg = when (e.status) {
                        403 -> "密码错误"
                        404 -> "该账号未设置 PIN"
                        429 -> "尝试过多，请 15 分钟后再试"
                        else -> "登录失败（${e.status}）"
                    }
                } catch (_: Exception) {
                    msg = "登录失败，请检查网络"
                }
                busy = false
            }
        }, enabled = !busy,
            colors = ButtonDefaults.buttonColors(containerColor = com.bililite.core.C.t1),
            modifier = Modifier.fillMaxWidth()) {
            Text(if (busy) "登录中…" else "恢复登录", color = Color.White)
        }
        if (msg.isNotBlank()) {
            Spacer(Modifier.height(8.dp))
            Text(msg, color = Color(0xFFFF3B30), fontSize = 12.sp, textAlign = TextAlign.Center)
        }
        Spacer(Modifier.height(10.dp))
        Text("还没设置过 PIN？先用下方扫码/密码登录，登录后可在此开启。",
            color = com.bililite.core.C.t3, fontSize = 11.sp, textAlign = TextAlign.Center, lineHeight = 16.sp)
    }
}

// 简易 LocalContext 封装(避免每处 import)
@Composable
fun LocalContextSafe(): android.content.Context = androidx.compose.ui.platform.LocalContext.current
