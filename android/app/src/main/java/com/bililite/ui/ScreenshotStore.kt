// ============================================================================
// NeoBiliLite v2.8.0 — 视频截图存取
// ----------------------------------------------------------------------------
// 职责单一：把播放器里抓到的一帧 Bitmap 变成三样东西——
//   1) 一张本地图片（app 私有目录，永远可读，DB 只存这里的路径）
//   2) 系统相册里的一个条目（API 29+ 走 MediaStore 无需权限；
//      API 28- 尝试公共 Pictures 目录 + 扫描，失败不影响本地留档）
//   3) DB 里的一条 Screenshot 记录（bvid/cid/timeSec，用于按视频分组与跳回进度）
// ============================================================================
package com.bililite.ui

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import android.provider.MediaStore
import com.bililite.core.BiliLog
import com.bililite.data.Screenshot
import java.io.File

object ScreenshotStore {

    /** 截图根目录：Pictures/NeoBiliLite/<bvid>/，按视频归文件夹，方便翻找。 */
    fun dirFor(ctx: Context, bvid: String): File {
        val safe = bvid.ifBlank { "local" }.replace(Regex("[^A-Za-z0-9_-]"), "_")
        val dir = File(ctx.getExternalFilesDir(android.os.Environment.DIRECTORY_PICTURES) ?: ctx.filesDir, "NeoBiliLite/$safe")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    /**
     * 保存一张截图。返回入库后的记录（含 id），失败抛异常。
     * @param toAlbum 是否同步写系统相册（默认 true）。
     */
    fun save(
        ctx: Context, bitmap: Bitmap, bvid: String, videoTitle: String,
        cid: Long, pageIndex: Int, pageTitle: String, timeSec: Long,
        toAlbum: Boolean = true
    ): Screenshot {
        val dir = dirFor(ctx, bvid)
        val name = "shot_${timeSec}_${java.util.UUID.randomUUID()}.jpg"
        val file = File(dir, name)
        try {
            file.outputStream().use { out ->
                check(bitmap.compress(Bitmap.CompressFormat.JPEG, 92, out)) { "无法编码截图" }
            }
        } catch (e: Exception) {
            file.delete()
            throw e
        }
        var albumSaved = false
        if (toAlbum) {
            albumSaved = try { insertIntoAlbum(ctx, file, name) } catch (e: Exception) {
                BiliLog.w("Screenshot", "写入系统相册失败(本地留档不受影响): ${e.message}")
                false
            }
        }
        val rec = Screenshot(
            bvid = bvid, videoTitle = videoTitle, cid = cid,
            pageIndex = pageIndex, pageTitle = pageTitle, timeSec = timeSec,
            filePath = file.absolutePath, albumSaved = albumSaved,
            width = bitmap.width, height = bitmap.height
        )
        return rec
    }

    /** 把已落盘的文件再登记进系统相册（用户点「保存到相册」时用）。 */
    fun saveToAlbum(ctx: Context, filePath: String): Boolean = try {
        val f = File(filePath)
        if (!f.exists()) false else insertIntoAlbum(ctx, f, f.name)
    } catch (e: Exception) {
        BiliLog.w("Screenshot", "保存到相册失败: ${e.message}")
        false
    }

    private fun insertIntoAlbum(ctx: Context, file: File, displayName: String): Boolean {
        if (Build.VERSION.SDK_INT >= 29) {
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, displayName)
                put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/NeoBiliLite")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
            val resolver = ctx.contentResolver
            val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return false
            var published = false
            try {
                resolver.openOutputStream(uri)?.use { out ->
                    file.inputStream().use { it.copyTo(out) }
                } ?: return false
                values.clear()
                values.put(MediaStore.Images.Media.IS_PENDING, 0)
                published = resolver.update(uri, values, null, null) > 0
                return published
            } finally {
                if (!published) runCatching { resolver.delete(uri, null, null) }
            }
        } else {
            // API 28-：公共 Pictures 目录 + 媒体扫描。没有存储权限时静默失败（本地留档仍在）。
            val pub = android.os.Environment
                .getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_PICTURES)
            val dir = File(pub, "NeoBiliLite")
            if (!dir.exists() && !dir.mkdirs()) return false
            val dst = File(dir, displayName)
            java.io.FileInputStream(file).use { input ->
                java.io.FileOutputStream(dst).use { input.copyTo(it) }
            }
            android.media.MediaScannerConnection.scanFile(
                ctx, arrayOf(dst.absolutePath), arrayOf("image/jpeg"), null)
            return true
        }
    }
}
