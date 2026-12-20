// ============================================================================
// NeoBiliLite v3.4.0 — AI 门禁与「BiliLearn 总结」提醒
// ----------------------------------------------------------------------------
// 规则（用户定）：
//  · 娱乐模式完全不能用 AI；
//  · 学习场景里「AI 总结」默认走 BiliLearn，并在开始时提醒一次
//    「笔记在 BiliLearn 里看，也会同步进 LaTeX 笔记」，可勾选不再提示；
//  · 「问此刻」仍走原来的 LaTeX 笔记线程；
//  · BiliLearn 生成完的内容再抄一份进 LaTeX 笔记，避免用户在两处找不到。
// ============================================================================
package com.bililite.learn

import android.content.Context
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bililite.ainotes.AiChatMessage
import com.bililite.ainotes.AiMessageKind
import com.bililite.ainotes.AiNotesStore
import com.bililite.ainotes.AiRole
import com.bililite.core.C

object LearnGate {
    private const val PREF = "bililite_pref"
    private const val KEY_MUTE = "learn_summary_notice_muted"

    fun muted(ctx: Context): Boolean =
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).getBoolean(KEY_MUTE, false)

    fun setMuted(ctx: Context, muted: Boolean) {
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().putBoolean(KEY_MUTE, muted).apply()
    }
}

/** 开始生成前的提醒。勾选「不再提示」后长期生效。 */
@Composable
fun LearnSummaryNoticeDialog(
    onDismiss: () -> Unit,
    onConfirm: (mute: Boolean) -> Unit,
) {
    var mute by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(24.dp),
        containerColor = C.card,
        title = { Text("这次总结走 BiliLearn", color = C.t1, fontSize = 17.sp, fontWeight = FontWeight.Bold) },
        text = {
            Column {
                Text(
                    "章节、时间戳、自测、脑图都在 BiliLearn 里，不在 LaTeX 笔记的对话里。" +
                        "生成完会自动往 LaTeX 笔记抄一份摘要，两边都能看。",
                    color = C.t2, fontSize = 13.sp, lineHeight = 20.sp
                )
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()) {
                    Checkbox(checked = mute, onCheckedChange = { mute = it },
                        colors = CheckboxDefaults.colors(checkedColor = C.brand))
                    Text("不再提示", color = C.t2, fontSize = 13.sp)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(mute) }) { Text("开始总结", color = C.brand) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消", color = C.t2) } },
    )
}

/**
 * 把 BiliLearn 的笔记抄进 AI 笔记（LaTeX）线程：
 * 作为一条 assistant 消息追加到本视频的线程里，导出 LaTeX / Markdown 时自然带上。
 */
object LearnNoteBridge {

    fun markdown(note: LearnNote): String = buildString {
        append("【BiliLearn 学习笔记】").append(note.title).append('\n')
        if (note.summary.isNotBlank()) {
            append('\n').append(note.summary.trim()).append('\n')
        }
        if (note.chapters.isNotEmpty()) {
            append("\n## 章节\n")
            note.chapters.take(12).forEach { ch ->
                append("\n### ").append(ch.timeStamp).append(' ').append(ch.title).append('\n')
                if (ch.intro.isNotBlank()) append(ch.intro.trim()).append('\n')
                ch.sections.take(6).forEach { s ->
                    append("- ").append(s.timeStamp).append(' ').append(s.heading)
                    val body = s.blocks.firstOrNull { it.type == "text" || it.type == "formula" }
                        ?.content?.trim().orEmpty()
                    if (body.isNotBlank()) {
                        append("：").append(body.take(160).replace('\n', ' '))
                    }
                    append('\n')
                }
            }
        }
        val points = note.examPoints.ifEmpty { note.chapters.flatMap { it.keyPoints } }
        if (points.isNotEmpty()) {
            append("\n## 考点\n")
            points.take(12).forEach { append("- ").append(it).append('\n') }
        }
        append("\n> 这份笔记由 BiliLearn 生成，可在「BiliLearn」里查看自测、脑图与复盘。")
    }

    /** 返回 true 表示已经写进 LaTeX 笔记线程。 */
    fun publishToAiNotes(ctx: Context, note: LearnNote): Boolean = try {
        val store = AiNotesStore(ctx.applicationContext)
        store.appendMessage(
            note.bvid, note.cid, note.title,
            AiChatMessage(
                role = AiRole.ASSISTANT,
                content = markdown(note),
                kind = AiMessageKind.SUMMARY,
            )
        )
        true
    } catch (_: Exception) {
        false
    }
}
