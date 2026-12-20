package com.bililite.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bililite.core.C
import com.bililite.plugin.PluginInfo
import com.bililite.plugin.PluginManager
import com.bililite.core.TeakDialog
import com.bililite.core.TeakCard

/**
 * 统一插件系统 —— 阶段3：插件管理 UI。
 *
 * 列表展示所有已安装插件:名称/版本/作者/类型/状态(启用/禁用)，
 * 支持启用开关、卸载(二次确认)、详情(权限/描述/目录)。
 * 顶栏有「重新扫描」入口(方便手动放 zip 后刷新)。
 */
@Composable
fun PluginScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val manager = remember { PluginManager.get(ctx) }
    // 用可变状态驱动重绘(插件列表变化后刷新)
    var version by remember { mutableIntStateOf(0) }
    // v3.2.0 fix：version 原来只写不读，装/卸/开关之后整页不会重组——
    // 开关看起来「点不动」、卸载后列表还在。这里在组合期显式读一次。
    val renderTick = version
    val plugins = remember(renderTick) { manager.plugins }
    var confirmUninstall by remember { mutableStateOf<PluginInfo?>(null) }
    var detail by remember { mutableStateOf<PluginInfo?>(null) }
    var installMsg by remember { mutableStateOf("") }

    // SAF 文件选择器:选 zip 安装
    val pickZip = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            installMsg = try {
                val info = manager.installFromUri(uri)
                manager.scan(); version++
                "已安装「${info.name}」"
            } catch (e: Exception) {
                "安装失败: ${e.message ?: "未知错误"}"
            }
        }
    }

    fun refresh() { manager.scan(); version++ }

    BackHandler { onBack() }
    Column(Modifier.fillMaxSize()) {
        // v3.1.0：bdFun 大标题 + 圆形图标按钮，替换「← 返回 + TextButton」的老式工具条
        com.bililite.core.TeakPageHeader(
            title = "主题与插件",
            subtitle = "本地 zip 安装 · 液态玻璃主题",
            actions = {
                com.bililite.core.TeakIconBubble(
                    androidx.compose.material.icons.Icons.Filled.Add, "安装插件") { pickZip.launch("*/*") }
                Spacer(Modifier.width(8.dp))
                com.bililite.core.TeakIconBubble(
                    androidx.compose.material.icons.Icons.Filled.Refresh, "重新扫描") { refresh() }
            },
        )
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(top = 4.dp, bottom = 96.dp),
        ) {
            // v2.6.0: 主题是插件体系里的一员，和插件管理放在同一页
            item("theme") {
                ThemeSection()
            }
            item("plugins-head") {
                Column {
                    HorizontalDivider(Modifier.padding(vertical = 10.dp), color = C.line)
                    Text("已装插件 · ${plugins.size}", color = C.t1,
                        fontSize = 14.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
                    Text("插件为 zip 包（含 plugin.json）", color = C.t2, fontSize = 11.sp)
                    if (installMsg.isNotEmpty()) {
                        Text(installMsg,
                            color = if (installMsg.startsWith("安装失败")) Color(0xFFFF3B30) else C.t1,
                            fontSize = 12.sp)
                    }
                }
            }
            if (plugins.isEmpty()) {
                item("empty") {
                    Text("暂无插件。将插件 zip 放进插件目录后点「重新扫描」，或直接点右上角「安装」。",
                        color = C.t2, fontSize = 12.sp, modifier = Modifier.padding(vertical = 12.dp))
                }
            }
            items(plugins, key = { it.id }) { p ->
                val enabled = manager.isEnabled(p.id)
                // v3.2.0 fix：整张卡片只有「详情」「卸载」两个小热区，点行本身没反应，
                // 看起来就是「插件这里点不动」。现在整卡可点开详情，开关/卸载仍各自处理。
                TeakCard(color = com.bililite.core.C.card, contentPadding = PaddingValues(0.dp),
                    modifier = Modifier.fillMaxWidth(), onClick = { detail = p }) {
                    Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(p.name, color = C.t1, fontSize = 14.sp,
                                fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
                            Text("v${p.version} · ${typeLabel(p.type)}" +
                                 (if (p.author.isNotBlank()) " · ${p.author}" else ""),
                                color = C.t2, fontSize = 11.sp)
                        }
                        // 开关热区加大到 48dp，可点范围比视觉尺寸大一圈，点得动
                        Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                            Switch(checked = manager.isEnabled(p.id),
                                onCheckedChange = { on ->
                                    manager.setEnabled(p.id, on)
                                    version++
                                },
                                colors = SwitchDefaults.colors(
                                    checkedTrackColor = C.block,
                                    uncheckedTrackColor = C.line))
                        }
                        TextButton(onClick = { detail = p }) {
                            Text("详情", color = C.t2, fontSize = 12.sp)
                        }
                        TextButton(onClick = { confirmUninstall = p }) {
                            Text("卸载", color = Color(0xFFFF3B30), fontSize = 12.sp)
                        }
                    }
                }
            }
        }
    }

    // 卸载二次确认
    confirmUninstall?.let { p ->
        TeakDialog(
            onDismissRequest = { confirmUninstall = null },
            title = { Text("卸载插件", color = C.t1, fontSize = 16.sp) },
            text = { Text("确定卸载「${p.name}」吗？卸载后其功能与数据将被移除。", color = C.t2, fontSize = 13.sp) },
            confirmButton = {
                Button(onClick = {
                    manager.uninstall(p.id)
                    confirmUninstall = null
                    version++
                }, colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFF3B30))) {
                    Text("卸载", color = Color.White)
                }
            },
            dismissButton = { TextButton(onClick = { confirmUninstall = null }) { Text("取消", color = C.t2) } },
            containerColor = C.card)
    }

    // 详情弹窗
    detail?.let { p ->
        TeakDialog(
            onDismissRequest = { detail = null },
            title = { Text(p.name, color = C.t1, fontSize = 16.sp) },
            text = {
                Column {
                    Text("ID：${p.id}", color = C.t2, fontSize = 12.sp)
                    Text("版本：${p.version}", color = C.t2, fontSize = 12.sp)
                    Text("类型：${typeLabel(p.type)}", color = C.t2, fontSize = 12.sp)
                    if (p.author.isNotBlank()) Text("作者：${p.author}", color = C.t2, fontSize = 12.sp)
                    if (p.description.isNotBlank()) {
                        Spacer(Modifier.height(8.dp))
                        Text(p.description, color = C.t1, fontSize = 13.sp)
                    }
                    if (p.permissions.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        Text("权限：${p.permissions.joinToString(", ")}", color = C.t2, fontSize = 12.sp)
                    }
                }
            },
            confirmButton = { TextButton(onClick = { detail = null }) { Text("关闭", color = C.t1) } },
            containerColor = C.card)
    }
}

private fun typeLabel(t: String): String = when (t) {
    "theme" -> "主题"
    "feature" -> "功能"
    "resource" -> "资源"
    else -> t
}