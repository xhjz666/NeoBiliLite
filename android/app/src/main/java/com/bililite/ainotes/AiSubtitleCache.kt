// ============================================================================
// BiliLite — AI 字幕本地缓存
// 生成的 AI 字幕按 bvid+cid 存到应用私有目录（不上传、不联网）。
// 下次打开同一视频时自动加载，无需重新生成。
// ============================================================================
package com.bililite.ainotes

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

object AiSubtitleCache {

    data class Cue(val fromMs: Long, val toMs: Long, val text: String)

    private fun dir(ctx: Context): File = File(ctx.applicationContext.filesDir, "ai_subtitles")

    private fun keyOf(bvid: String, cid: Long): String {
        val raw = "$bvid|$cid"
        // 用稳定 hash 当文件名，避免 bvid 里的特殊字符
        var h = 1469598103934665603L
        for (b in raw.toByteArray(Charsets.UTF_8)) {
            h = h xor b.toLong()
            h *= 1099511628211L
        }
        return java.lang.Long.toUnsignedString(h, 36)
    }

    fun save(ctx: Context, bvid: String, cid: Long, cues: List<Cue>) {
        if (cues.isEmpty()) return
        try {
            val d = dir(ctx)
            if (!d.exists()) d.mkdirs()
            val arr = JSONArray()
            for (c in cues) {
                arr.put(JSONObject()
                    .put("f", c.fromMs)
                    .put("t", c.toMs)
                    .put("x", c.text))
            }
            val meta = JSONObject()
                .put("bvid", bvid)
                .put("cid", cid)
                .put("savedAt", System.currentTimeMillis())
                .put("cues", arr)
            val f = File(d, "${keyOf(bvid, cid)}.json")
            val tmp = File(d, "${keyOf(bvid, cid)}.json.tmp")
            tmp.writeText(meta.toString(), Charsets.UTF_8)
            if (f.exists()) f.delete()
            tmp.renameTo(f)
        } catch (_: Exception) { com.bililite.core.BiliLog.d("Swallow", "已忽略异常: " + "(空异常体)") }
    }

    fun load(ctx: Context, bvid: String, cid: Long): List<Cue> {
        return try {
            val f = File(dir(ctx), "${keyOf(bvid, cid)}.json")
            if (!f.exists()) return emptyList()
            val obj = JSONObject(f.readText(Charsets.UTF_8))
            val arr = obj.optJSONArray("cues") ?: return emptyList()
            val out = ArrayList<Cue>(arr.length())
            for (i in 0 until arr.length()) {
                val c = arr.getJSONObject(i)
                out += Cue(
                    c.optLong("f"),
                    c.optLong("t"),
                    c.optString("x")
                )
            }
            out
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun clear(ctx: Context, bvid: String, cid: Long) {
        try { File(dir(ctx), "${keyOf(bvid, cid)}.json").delete() } catch (_: Exception) { com.bililite.core.BiliLog.d("Swallow", "已忽略异常: " + "(空异常体)") }
    }
}
