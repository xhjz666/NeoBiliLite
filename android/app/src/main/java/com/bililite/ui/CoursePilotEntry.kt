package com.bililite.ui

import android.app.Activity
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.TaskAlt
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * v3.7.3：BiliLearn 已整体替换为内嵌的 CoursePilot（Tauri / Rust + React 原版整套功能）。
 *
 * CoursePilot 以独立 Activity（dev.courseai.app.MainActivity）打包在同一 APK 里，
 * 由这里拉起；返回键直接回到 NeoBiliLite 当前页面，数据全部落在同一个应用沙箱内。
 */
object CoursePilotEntry {
    const val ACTIVITY = "dev.courseai.app.MainActivity"

    fun open(context: Context): Boolean {
        return try {
            writeHostBridge(context)
            val intent = Intent(Intent.ACTION_MAIN).apply {
                setClassName(context.packageName, ACTIVITY)
                if (context !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        } catch (_: Throwable) {
            false
        }
    }

    /**
     * v3.7.3：把 NeoBiliLite 的登录态写到宿主桥接文件（应用数据目录），
     * 内嵌 CoursePilot 启动时读取：
     *  - token → 自动注册「NeoBiliLite 云端」模型配置，AI 走我们的后端配额（/v1 OpenAI 兼容网关）；
     *  - B 站 Cookie → 同步成 CoursePilot 的 bilibili.txt，免再扫码。
     * 文件在应用私有目录内，不进系统备份（两端 manifest 均 allowBackup=false）。
     */
    private fun writeHostBridge(context: Context) {
        try {
            val json = org.json.JSONObject()
            val token = com.bililite.core.BackendApi.token(context)
            if (token.isNotBlank()) {
                json.put("token", token)
                json.put("baseUrl", com.bililite.core.BackendApi.BASE_URL + "/v1")
                json.put("model", "auto")
            }
            val sessdata = com.bililite.core.LoginSession.sessdata(context)
            val jct = com.bililite.core.LoginSession.biliJct(context)
            val dede = com.bililite.core.LoginSession.dedeUserId(context)
            if (sessdata.isNotBlank() && jct.isNotBlank() && dede.isNotBlank()) {
                json.put("sessdata", sessdata)
                json.put("biliJct", jct)
                json.put("dedeUserId", dede)
            }
            if (json.length() == 0) {
                // 没有任何可用登录态：清掉旧桥接文件，避免 CoursePilot 继续用过期 token。
                java.io.File(context.dataDir, "bililite_bridge.json").delete()
                return
            }
            java.io.File(context.dataDir, "bililite_bridge.json").writeText(json.toString())
        } catch (_: Throwable) {
        }
    }
}

private data class CpFeature(val icon: androidx.compose.ui.graphics.vector.ImageVector, val title: String, val desc: String)

private val cpFeatures = listOf(
    CpFeature(Icons.Filled.PlayCircle, "导入课程", "本地视频 / B 站在线 / 网盘 / PDF·Word·EPUB 教材"),
    CpFeature(Icons.Filled.RecordVoiceOver, "识别转写", "语音转文稿（SenseVoice / Qwen3-ASR）+ 课件逐页 OCR"),
    CpFeature(Icons.Filled.MenuBook, "整理笔记", "章节、脑图、知识点、练习题，问答带时间戳出处"),
    CpFeature(Icons.Filled.EditNote, "边看边学", "边看边记、暂停出板书、讲给 AI 听、费曼复述、考纲对照"),
    CpFeature(Icons.Filled.TaskAlt, "间隔复习", "FSRS-6 排期、错题本、模拟考、学习统计"),
    CpFeature(Icons.Filled.CloudUpload, "导出同步", "Word / Obsidian / Anki 牌组；WebDAV 端到端加密同步"),
    CpFeature(Icons.Filled.AutoAwesome, "AI 助手", "多模型可用；接入 NeoBiliLite 云端额度时无需再填 Key"),
)

/**
 * 「学习」分栏的入口页：点底部「学习」时直接进入 CoursePilot；若从旧状态恢复到本分栏，
 * 则展示这个入口页，点按钮再进。
 */
@Composable
fun CoursePilotEntryScreen(onOpen: () -> Unit) {
    val bg = com.bililite.core.C.bg
    val card = com.bililite.core.C.card
    val t1 = com.bililite.core.C.t1
    val t2 = com.bililite.core.C.t2
    val brand = com.bililite.core.C.brand2
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
            .padding(top = 56.dp, bottom = 120.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Surface(color = brand.copy(alpha = 0.16f), shape = RoundedCornerShape(14.dp)) {
                Icon(Icons.Filled.School, contentDescription = null, tint = brand,
                    modifier = Modifier.padding(10.dp).size(26.dp))
            }
            Spacer(Modifier.size(12.dp))
            Column {
                Text("CoursePilot 学习", color = t1, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Text("课程视频 → 笔记 → 复习，一站式学习工作台", color = t2, fontSize = 12.sp)
            }
        }
        Spacer(Modifier.height(16.dp))
        Surface(color = card, shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                cpFeatures.forEach { f ->
                    Row(verticalAlignment = Alignment.Top) {
                        Icon(f.icon, contentDescription = null, tint = brand, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.size(10.dp))
                        Column {
                            Text(f.title, color = t1, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                            Text(f.desc, color = t2, fontSize = 12.sp, lineHeight = 17.sp)
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(18.dp))
        Button(
            onClick = onOpen,
            modifier = Modifier.fillMaxWidth().height(52.dp),
            shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.buttonColors(containerColor = brand, contentColor = Color.White),
        ) {
            Icon(Icons.Filled.School, contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(Modifier.size(8.dp))
            Text("进入 CoursePilot 学习", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        }
        Spacer(Modifier.height(10.dp))
        Text(
            "基于 CoursePilot（MIT License）完整内置，所有功能与上游一致，数据保存在本机应用沙箱。",
            color = t2, fontSize = 11.sp, lineHeight = 16.sp,
        )
    }
}
