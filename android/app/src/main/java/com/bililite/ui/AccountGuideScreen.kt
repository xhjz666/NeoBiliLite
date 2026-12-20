package com.bililite.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bililite.core.C
import com.bililite.core.Neo
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.bililite.core.TeakTextField
import com.bililite.core.teakClickable

/**
 * v2.4.1: 账号绑定引导页（主动式）。
 *
 * 之前的问题是「被动」：云端连不上时只在积分卡上显示一个「—」，
 * 用户不知道发生了什么，只能反复重登，然后继续连不上。
 *
 * 这一版把它变成「主动」：本地确定拿不到 B 站 UID 时，直接弹这一页，
 * 让用户自己填（UID 是公开数字 ID，比解释「nav 被风控了」有用得多）。
 * 填完立刻强制在后端建号，成功后原路返回。
 *
 * 设计上保留一个逃生口（本次跳过 / 退出登录）：弱网时把用户彻底锁死在这个页面，
 * 只会让人卸载重装，反而更糟。逃生口文案里明确写了「AI 与云功能不可用」，
 * 用户知道自己在放弃什么；而且「跳过」只在本次启动有效，下次启动还会提醒。
 */
@Composable
fun AccountGuideScreen(
    onDone: (mid: String, name: String) -> Unit,
    onSkip: () -> Unit,
    onLogout: () -> Unit,
    onBack: (() -> Unit)? = null,
) {
    val ctx = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()

    var mid by remember {
        mutableStateOf(
            com.bililite.core.LoginSession.dedeUserId(ctx).let { if (it == "0") "" else it }
        )
    }
    var name by remember { mutableStateOf(com.bililite.core.LoginSession.uname(ctx)) }
    var busy by remember { mutableStateOf(false) }
    var detecting by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    var hint by remember { mutableStateOf("") }
    var showHelp by remember { mutableStateOf(false) }
    var lastError by remember { mutableStateOf(com.bililite.core.AccountBinding.lastError(ctx)) }

    val normalized = com.bililite.core.AccountBinding.normalizeMid(mid)
    val inputBad = mid.isNotBlank() && normalized == null

    // 输入完整 UID 后自动补昵称（只在昵称为空时触发，失败静默——不打扰正在打字的人）
    LaunchedEffect(normalized) {
        if (normalized != null && name.isBlank()) {
            delay(700)
            if (name.isBlank()) {
                val p = com.bililite.core.AccountBinding.fetchProfile(ctx, normalized)
                if (p != null && name.isBlank()) {
                    name = p.first
                    hint = "已从 B 站读到昵称：${p.first}"
                }
            }
        }
    }

    fun submit() {
        if (busy) return
        error = ""
        busy = true
        scope.launch {
            when (val r = com.bililite.core.AccountBinding.bind(ctx, mid, name)) {
                is com.bililite.core.AccountBinding.BindResult.Ok -> {
                    busy = false
                    onDone(r.mid, r.name)
                }
                is com.bililite.core.AccountBinding.BindResult.Fail -> {
                    busy = false
                    error = r.message
                    lastError = r.message
                }
            }
        }
    }

    Column(
        Modifier.fillMaxSize().background(C.bg).imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 22.dp, vertical = 18.dp)
    ) {
        if (onBack != null) {
            TextButton(
                onClick = onBack ?: {},
                contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)
            ) {
                Text("← 返回", color = C.t1, fontSize = 14.sp)
            }
            Spacer(Modifier.height(8.dp))
        } else {
            Spacer(Modifier.height(24.dp))
        }

        // —— 头部 ——
        Box(
            Modifier.size(56.dp)
                .background(Neo.brandGradient, RoundedCornerShape(18.dp)),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Filled.Person, contentDescription = null, tint = Color.White, modifier = Modifier.size(28.dp))
        }
        Spacer(Modifier.height(16.dp))
        Text("完善账号绑定", color = C.t1, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        Text(
            "AI 积分、云备份、多设备同步都按「B 站 UID」认人。你的账号没读到 UID，所以云端功能一直没开通。\n" +
                "填一次 UID 就能彻底修好，以后不用再登。",
            color = C.t2, fontSize = 13.sp, lineHeight = 20.sp
        )

        Spacer(Modifier.height(18.dp))

        // —— 状态卡：当前 B 站登录是谁 ——
        val curName = com.bililite.core.LoginSession.uname(ctx)
        com.bililite.core.TeakCard(
            color = C.soft,
            shape = RoundedCornerShape(16.dp),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = Color(0xFF34C759),
                    modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        if (curName.isNotBlank()) "已登录 B 站：$curName" else "已登录 B 站账号",
                        color = C.t1, fontSize = 13.sp, fontWeight = FontWeight.Medium
                    )
                    Spacer(Modifier.height(2.dp))
                    Text("只差一个 UID 就能开通云端账号", color = C.t2, fontSize = 11.sp)
                }
            }
        }

        Spacer(Modifier.height(18.dp))

        // —— UID 输入 ——
        TeakTextField(
            value = mid,
            onValueChange = {
                mid = it.take(24)
                error = ""
                hint = ""
            },
            label = { Text("B 站 UID（必填）") },
            placeholder = { Text("例如 12345678") },
            singleLine = true,
            isError = inputBad,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(4.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                when {
                    inputBad -> "只能填数字（也可以是 space.bilibili.com/数字 的链接）"
                    normalized != null -> "将绑定 UID：$normalized"
                    else -> "在 B 站 App「我的 → 点头像 → 资料页」里能看到"
                },
                color = if (inputBad) Color(0xFFE5484D) else C.t2, fontSize = 11.sp,
                modifier = Modifier.weight(1f)
            )
            TextButton(
                onClick = {
                    if (detecting) return@TextButton
                    detecting = true; hint = ""; error = ""
                    scope.launch {
                        val auto = com.bililite.core.AccountBinding.autoDetectMid(ctx)
                        if (auto != null) {
                            mid = auto
                            hint = "已自动读取到你当前的 UID"
                            val p = com.bililite.core.AccountBinding.fetchProfile(ctx, auto)
                            if (p != null && name.isBlank()) name = p.first
                        } else {
                            hint = "自动读取失败（B 站风控），请手动填写"
                        }
                        detecting = false
                    }
                },
                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 6.dp, vertical = 0.dp)
            ) {
                Icon(Icons.Filled.Refresh, contentDescription = null, tint = C.t2, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(4.dp))
                Text(if (detecting) "读取中…" else "自动读取", color = C.t2, fontSize = 11.sp)
            }
        }

        Spacer(Modifier.height(10.dp))

        // —— 昵称输入 ——
        TeakTextField(
            value = name,
            onValueChange = { name = it.take(40); hint = "" },
            label = { Text("B 站昵称（选填，用于管理台显示）") },
            placeholder = { Text("留空会自动读取") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        if (hint.isNotBlank()) {
            Spacer(Modifier.height(6.dp))
            Text("· $hint", color = C.t2, fontSize = 11.sp)
        }

        // —— 如何查找 ——
        Spacer(Modifier.height(6.dp))
        TextButton(
            onClick = { showHelp = !showHelp },
            contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)
        ) {
            Icon(Icons.Filled.Info, contentDescription = null, tint = C.t2, modifier = Modifier.size(14.dp))
            Spacer(Modifier.width(5.dp))
            Text(if (showHelp) "收起" else "怎么找到我的 UID？", color = C.t2, fontSize = 12.sp)
        }
        if (showHelp) {
            Column(
                Modifier.fillMaxWidth()
                    .background(C.soft, RoundedCornerShape(12.dp))
                    .padding(12.dp)
            ) {
                Text("① 打开 B 站 App →「我的」→ 点自己的头像", color = C.t1, fontSize = 12.sp, lineHeight = 19.sp)
                Text("② 资料页顶部名字下面那串数字就是 UID", color = C.t1, fontSize = 12.sp, lineHeight = 19.sp)
                Text("③ 也可以在浏览器打开 space.bilibili.com/你的UID 确认", color = C.t1, fontSize = 12.sp, lineHeight = 19.sp)
                Spacer(Modifier.height(6.dp))
                Text(
                    "UID 是公开信息，只用于在你自己的云端账号上做标识，不会上传你的密码或 Cookie。",
                    color = C.t2, fontSize = 11.sp, lineHeight = 17.sp
                )
            }
        }

        // —— 错误 / 上次失败原因 ——
        val shownErr = error.ifBlank { lastError }
        if (shownErr.isNotBlank()) {
            Spacer(Modifier.height(10.dp))
            Column(
                Modifier.fillMaxWidth()
                    .background(Color(0xFFE5484D).copy(alpha = 0.10f), RoundedCornerShape(12.dp))
                    .padding(12.dp)
            ) {
                Text("绑定失败", color = Color(0xFFE5484D), fontSize = 12.sp, fontWeight = FontWeight.Medium)
                Spacer(Modifier.height(3.dp))
                Text(shownErr, color = C.t1, fontSize = 12.sp, lineHeight = 18.sp)
                Spacer(Modifier.height(2.dp))
                Text("可以再点一次重试；仍然失败多半是后端或网络问题。", color = C.t2, fontSize = 11.sp)
            }
        }

        Spacer(Modifier.height(20.dp))

        // —— 主按钮 ——
        Button(
            onClick = { submit() },
            enabled = normalized != null,   // busy 时按钮保持可点（内部有 guard），避免 loading 变灰
            colors = ButtonDefaults.buttonColors(
                containerColor = if (normalized != null) C.block else C.soft,
                contentColor = if (normalized != null) C.onBlock else C.t2
            ),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth().height(50.dp)
        ) {
            if (busy) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp), strokeWidth = 2.dp,
                    color = C.onBlock
                )
                Spacer(Modifier.width(10.dp))
                Text("正在创建云端账号…", fontSize = 15.sp)
            } else {
                Text("绑定并创建云端账号", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            }
        }

        Spacer(Modifier.height(10.dp))
        Text(
            "绑定后会立即在后端建号（同一个 UID 永远对应同一个云端账号，积分不会丢）。",
            color = C.t2, fontSize = 11.sp, lineHeight = 16.sp
        )

        Spacer(Modifier.height(22.dp))
        Box(Modifier.fillMaxWidth().height(1.dp).background(C.line.copy(alpha = 0.6f)))
        Spacer(Modifier.height(14.dp))

        // —— 逃生口 ——
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
            TextButton(onClick = onSkip) {
                Text("本次先跳过（AI 与云功能不可用）", color = C.t2, fontSize = 12.sp)
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
            TextButton(onClick = onLogout) {
                Text("这不是我的账号，重新登录", color = C.t3, fontSize = 12.sp)
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

/** 设置页里的小状态条：已绑定 / 未绑定，点一下进绑定页。 */
@Composable
fun AccountBindRow(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val ctx = LocalContext.current.applicationContext
    val linked = com.bililite.core.AccountBinding.isLinked(ctx)
    val mid = com.bililite.core.BackendApi.cloudMid(ctx).ifBlank {
        com.bililite.core.LoginSession.dedeUserId(ctx)
    }
    Row(
        modifier.fillMaxWidth().background(C.card, RoundedCornerShape(14.dp))
            .teakClickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            if (linked) Icons.Filled.CheckCircle else Icons.Filled.Info,
            contentDescription = null,
            tint = if (linked) Color(0xFF34C759) else Color(0xFFFF9F0A),
            modifier = Modifier.size(17.dp)
        )
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                if (linked) "云端账号已绑定" else "云端账号未绑定",
                color = C.t1, fontSize = 13.sp, fontWeight = FontWeight.Medium
            )
            Spacer(Modifier.height(2.dp))
            val sub = if (mid.isNotBlank()) {
                "UID $mid" + if (com.bililite.core.AccountBinding.isManual(ctx)) " · 手动填写" else ""
            } else {
                "点此填写 UID 并开通 AI 积分 / 云备份"
            }
            Text(sub, color = C.t2, fontSize = 11.sp)
        }
        Text("›", color = C.t2, fontSize = 18.sp)
    }
}
