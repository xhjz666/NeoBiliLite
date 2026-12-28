package com.bililite.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bililite.core.C
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.util.Locale
import com.bililite.core.teakClickable

/**
 * v2.5：弹幕与评论的数据层。
 *
 * 放在播放器信息面板里展示，不叠加在画面上——学习场景需要的是「可读、可跳转、
 * 只看 UP 主说了什么」，而不是把弹幕糊在公式上。
 */

/** 一条弹幕。timeSec 是相对当前分P的秒数。 */
data class DanmakuItem(
    val timeSec: Int,
    val text: String,
    val uid: String,
    val isUp: Boolean,
    val color: Int,
    /** 弹幕模式：1/2/3 滚动，4 底部，5 顶部，6 逆向滚动，7 高级，8/9 代码/自定义。 */
    val mode: Int = 1,
)

/** 楼中楼的一条回复。v3.3.0：B 站列表接口本来就会带前几条回复，直接展示。 */
data class CommentReply(
    val id: Long,
    val author: String,
    val content: String,
    val isUp: Boolean,
    val avatar: String = "",
    val like: Int = 0,
    val ctime: Long = 0L,
    /** 回复对象昵称（「回复 @某某」），自己开楼时为空。 */
    val replyTo: String = "",
)

/** 一条评论（顶层评论，带楼中楼数量与预览回复）。 */
data class CommentItem(
    val id: Long,
    val author: String,
    val avatar: String,
    val content: String,
    val like: Int,
    val ctime: Long,
    val replyCount: Int,
    val isUp: Boolean,
    val replies: List<CommentReply> = emptyList(),
)

/**
 * 解析 B 站弹幕 XML。
 *
 * 结构：`<d p="出现时间,模式,字号,颜色,时间戳,池,用户UID,行号,弹幕ID">正文</d>`
 * 正文里可能有 `&amp;` `&lt;` 之类的实体，这里统一反转义。
 * 用正则而不是 XmlPullParser：弹幕文件动辄几 MB、几万条，正则一遍扫完比分词法快，
 * 且 B 站这份 XML 结构极其固定（没有嵌套、没有属性转义）。
 */
object DanmakuParser {
    private val ENTRY = Regex("<d\\s+p=\"([^\"]*)\"[^>]*>(.*?)</d>", setOf(RegexOption.DOT_MATCHES_ALL))

    fun parse(xml: String, upMid: String): List<DanmakuItem> {
        if (xml.isBlank()) return emptyList()
        val out = ArrayList<DanmakuItem>(256)
        for (m in ENTRY.findAll(xml)) {
            val attrs = m.groupValues[1].split(',')
            if (attrs.size < 7) continue
            val sec = attrs[0].toDoubleOrNull() ?: continue
            val uid = attrs[6].trim()
            val text = unescape(m.groupValues[2]).trim()
            if (text.isEmpty()) continue
            val color = attrs.getOrNull(3)?.toIntOrNull() ?: 0xFFFFFF
            val mode = attrs.getOrNull(1)?.toIntOrNull() ?: 1
            out.add(
                DanmakuItem(
                    timeSec = sec.toInt().coerceAtLeast(0),
                    text = text,
                    uid = uid,
                    isUp = upMid.isNotBlank() && uid == upMid,
                    color = color,
                    mode = mode,
                )
            )
        }
        out.sortBy { it.timeSec }
        return out
    }

    private fun unescape(s: String): String {
        if (!s.contains('&')) return s
        return s.replace("&lt;", "<").replace("&gt;", ">")
            .replace("&quot;", "\"").replace("&#39;", "'")
            .replace("&apos;", "'").replace("&amp;", "&")
    }
}

/** 把 /x/v2/reply 的 data 解析成顶层评论列表。 */
fun parseComments(data: JSONObject?, upMid: String): List<CommentItem> {
    val arr = data?.optJSONArray("replies") ?: return emptyList()
    val out = ArrayList<CommentItem>(arr.length())
    for (i in 0 until arr.length()) {
        val o = arr.optJSONObject(i) ?: continue
        val member = o.optJSONObject("member")
        val content = o.optJSONObject("content")?.optString("message", "").orEmpty()
        if (content.isBlank()) continue
        val mid = member?.optString("mid", "").orEmpty()
        // v3.3.0: 楼中楼。B 站 /x/v2/reply 会在每条评论里带最多 3 条 replies，
        // 不额外请求就能让用户看到回复内容（大up主的置顶回复通常就在里面）。
        out.add(
            CommentItem(
                id = o.optLong("rpid", 0L),
                author = member?.optString("uname", "匿名").orEmpty().ifBlank { "匿名" },
                avatar = member?.optString("avatar", "").orEmpty(),
                content = content,
                like = o.optInt("like", 0),
                ctime = o.optLong("ctime", 0L),
                replyCount = o.optInt("rcount", 0),
                isUp = upMid.isNotBlank() && mid == upMid,
                replies = parseReplyList(o.optJSONArray("replies"), upMid),
            )
        )
    }
    return out
}

/** 把一段 replies 数组解析成楼中楼回复列表（主评论与楼中楼分页共用同一结构）。 */
fun parseReplyList(arr: org.json.JSONArray?, upMid: String): List<CommentReply> {
    if (arr == null) return emptyList()
    val out = ArrayList<CommentReply>(arr.length())
    for (j in 0 until arr.length()) {
        val ro = arr.optJSONObject(j) ?: continue
        val rm = ro.optJSONObject("member")
        val rc = ro.optJSONObject("content")?.optString("message", "").orEmpty()
        if (rc.isBlank()) continue
        // 回复对象：reply_to_member 是被回复的人；自己开楼时该字段为空
        val replyTo = ro.optJSONObject("reply_to_member")?.optString("uname", "").orEmpty()
        out.add(
            CommentReply(
                id = ro.optLong("rpid", 0L),
                author = rm?.optString("uname", "匿名").orEmpty().ifBlank { "匿名" },
                content = rc,
                isUp = upMid.isNotBlank() && rm?.optString("mid", "") == upMid,
                avatar = rm?.optString("avatar", "").orEmpty(),
                like = ro.optInt("like", 0),
                ctime = ro.optLong("ctime", 0L),
                replyTo = replyTo,
            )
        )
    }
    return out
}

/** 评论总数（分页用）。 */
fun commentCount(data: JSONObject?): Int =
    data?.optJSONObject("page")?.optInt("acount", 0) ?: 0

internal fun fmtClock(sec: Int): String {
    val s = sec.coerceAtLeast(0)
    return String.format(Locale.US, "%d:%02d", s / 60, s % 60)
}

/** 弹幕行：时间戳 + 内容；UP 主的弹幕加「UP」徽标并使用品牌色。点击跳转到该时间。 */
@Composable
internal fun DanmakuRow(item: DanmakuItem, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .teakClickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 7.dp),
        verticalAlignment = Alignment.Top
    ) {
        Text(
            fmtClock(item.timeSec),
            color = if (item.isUp) C.brand else C.t2,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.width(42.dp)
        )
        Text(
            item.text,
            color = if (item.isUp) C.t1 else C.t2,
            fontSize = 13.sp,
            lineHeight = 18.sp,
            modifier = Modifier.weight(1f)
        )
        if (item.isUp) {
            Spacer(Modifier.width(6.dp))
            Surface(shape = RoundedCornerShape(4.dp), color = C.brandSoft) {
                Text("UP", color = C.brand, fontSize = 10.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp))
            }
        }
    }
}

/** 评论行：头像 + 昵称 + 正文 + 点赞数。楼中楼可展开、可翻页。 */
@Composable
internal fun CommentRow(
    item: CommentItem,
    /** 拉楼中楼第 pn 页；由调用方提供（播放器持有 api 与 oid）。 */
    replyLoader: (suspend (root: Long, pn: Int) -> List<CommentReply>)? = null,
) {
    var expanded by remember(item.id) { mutableStateOf(false) }
    var replies by remember(item.id) { mutableStateOf(item.replies) }
    var loading by remember(item.id) { mutableStateOf(false) }
    var page by remember(item.id) { mutableIntStateOf(1) }
    var error by remember(item.id) { mutableStateOf("") }
    val scope = androidx.compose.runtime.rememberCoroutineScope()

    fun loadMore() {
        val loader = replyLoader ?: return
        if (loading) return
        loading = true
        error = ""
        // 预览已经带了前几条：第一页补齐时仍从第 1 页拉，靠 distinctBy 去重
        val next = if (expanded) page + 1 else 1
        scope.launch {
            try {
                val fresh = withContext(Dispatchers.IO) { loader(item.id, next) }
                val merged = (replies + fresh).distinctBy { it.id }
                replies = merged
                page = next
                if (fresh.isEmpty()) error = "没有更多回复了"
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                error = "回复加载失败，点一下重试"
            } finally {
                loading = false
            }
        }
    }

    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 8.dp), verticalAlignment = Alignment.Top) {
        if (item.avatar.isNotBlank()) {
            coil.compose.AsyncImage(
                model = item.avatar,
                contentDescription = null,
                modifier = Modifier.size(30.dp).clip(CircleShape).background(C.line)
            )
            Spacer(Modifier.width(10.dp))
        }
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(item.author, color = C.t2, fontSize = 12.sp, fontWeight = FontWeight.Medium,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                if (item.isUp) {
                    Spacer(Modifier.width(6.dp))
                    Surface(shape = RoundedCornerShape(4.dp), color = C.brandSoft) {
                        Text("UP", color = C.brand, fontSize = 10.sp, fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp))
                    }
                }
            }
            Spacer(Modifier.height(3.dp))
            Text(item.content, color = C.t1, fontSize = 13.sp, lineHeight = 19.sp)
            // v3.3.0: 楼中楼预览——回复内容直接铺在评论下面，缩进 + 浅底，
            // 一眼能看出「谁回了谁」，不用再点进二级页。
            // v3.6.3: 以前「共 N 条回复」点了没反应；现在整块可点，展开后逐页加载全部回复。
            if (item.replyCount > 0 || replies.isNotEmpty()) {
                Column(
                    Modifier.padding(top = 7.dp).fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(C.line.copy(alpha = 0.30f))
                        .padding(horizontal = 9.dp, vertical = 7.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    replies.forEach { reply ->
                        Row(verticalAlignment = Alignment.Top) {
                            Text(
                                reply.author, color = if (reply.isUp) C.brand else C.t2,
                                fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
                                maxLines = 1, overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.widthIn(max = 82.dp)
                            )
                            if (reply.isUp) {
                                Spacer(Modifier.width(4.dp))
                                Surface(shape = RoundedCornerShape(3.dp), color = C.brandSoft) {
                                    Text("UP", color = C.brand, fontSize = 8.sp, fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 3.dp, vertical = 1.dp))
                                }
                            }
                            if (reply.replyTo.isNotBlank()) {
                                Spacer(Modifier.width(4.dp))
                                Text("回复 @${reply.replyTo}", color = C.t3, fontSize = 10.sp,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.widthIn(max = 96.dp))
                            }
                            Spacer(Modifier.width(6.dp))
                            Text(reply.content, color = C.t2, fontSize = 12.sp, lineHeight = 17.sp,
                                modifier = Modifier.weight(1f))
                        }
                    }
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp))
                            .teakClickable {
                                if (!expanded) {
                                    expanded = true
                                    // 预览只有前几条时，直接补齐第一页
                                    if (replies.size < item.replyCount) loadMore()
                                } else {
                                    loadMore()
                                }
                            }
                            .padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            when {
                                loading -> "正在加载回复…"
                                error.isNotBlank() -> error
                                !expanded -> "共 ${item.replyCount} 条回复 · 点击展开"
                                replies.size < item.replyCount -> "已显示 ${replies.size}/${item.replyCount} 条 · 加载更多"
                                else -> "已显示全部 ${replies.size} 条回复"
                            },
                            color = if (error.isNotBlank()) C.t3 else C.brand,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }
            }
            Row(Modifier.padding(top = 5.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (item.like > 0) Text("👍 ${item.like}", color = C.t2, fontSize = 11.sp)
                if (item.replyCount > 0) Text("${item.replyCount} 条回复", color = C.t2, fontSize = 11.sp)
            }
        }
    }
}

/** 统一的空/异常态提示。 */
@Composable
internal fun SocialHint(text: String, color: Color = C.t2) {
    Text(text, color = color, fontSize = 13.sp, lineHeight = 19.sp,
        modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp))
}
