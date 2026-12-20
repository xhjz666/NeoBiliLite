// ============================================================================
// NeoBiliLite — 官方主题插件导入（v1.1.0）
//
// 兼容官方 BiliLite 的插件包结构：
//   plugin.json            { id, name, version, type:"theme", theme:{ bg, card, ...,
//                            radius, backgroundImage, backgroundImageTablet } }
//   assets/phone_bg.jpg    手机背景
//   assets/tablet_bg.jpg   平板背景
//
// 导入后把图片解到私有目录、颜色写进 BiliTheme，并把插件信息持久化，
// 下次启动由 BiliTheme.init 自动恢复。
// ============================================================================
package com.bililite.core

import android.content.Context
import android.net.Uri
import org.json.JSONObject
import java.io.File
import java.util.zip.ZipInputStream

object ThemePluginImporter {
    private const val PREF = "bililite_pref"
    private const val K_ID = "theme_plugin_id"
    private const val K_NAME = "theme_plugin_name"
    private const val K_JSON = "theme_plugin_json"
    private const val K_BG = "theme_plugin_bg"
    private const val K_BG_TABLET = "theme_plugin_bg_tablet"
    private const val MAX_ENTRY_BYTES = 12 * 1024 * 1024   // 单张图上限
    private val THEME_KEYS = listOf("radius", "backgroundImage", "backgroundImageTablet")

    data class Result(val ok: Boolean, val name: String, val message: String)

    /** 从 zip 导入主题。失败返回原因，不抛异常。 */
    fun import(ctx: Context, uri: Uri): Result {
        var id = ""
        var name = ""
        var themeJson = ""
        val files = HashMap<String, File>()
        try {
            val dir = File(ctx.filesDir, "theme_plugins").apply { mkdirs() }
            val tmp = File(dir, "importing").apply { deleteRecursively(); mkdirs() }

            ctx.contentResolver.openInputStream(uri)?.use { raw ->
                ZipInputStream(raw.buffered()).use { zip ->
                    var entry = zip.nextEntry
                    var guard = 0
                    while (entry != null) {
                        if (++guard > 96) break
                        val entryName = entry.name.replace('\\', '/').trimStart('/')
                        val lower = entryName.lowercase()
                        // v1.1.1: 兼容「zip 里再套一层目录」的打包方式（plugin.json 不在根目录）。
                        val isManifest = lower == "plugin.json" || lower.endsWith("/plugin.json")
                        // 防 zip slip：文件名只取最后一段，绝不拼到上层目录
                        val safeName = entryName.substringAfterLast('/')
                        if (isManifest) {
                            if (themeJson.isBlank()) {
                                val text = readLimited(zip, MAX_ENTRY_BYTES)
                                    .toString(Charsets.UTF_8)
                                    .trim()
                                    .removePrefix("\uFEFF")   // 去掉 Windows 记事本写出的 BOM
                                val root = JSONObject(text)
                                id = root.optString("id", "").ifBlank { "theme_${System.currentTimeMillis()}" }
                                name = root.optString("name", "未命名主题")
                                val theme = root.optJSONObject("theme")
                                    ?: throw IllegalStateException("插件不含 theme 配置（不是主题插件）")
                                themeJson = theme.toString()
                                BiliLog.i("Theme", "读到插件清单 id=$id name=$name entry=$entryName")
                            }
                        } else if ((lower.startsWith("assets/") || lower.contains("/assets/")) &&
                            safeName.isNotEmpty()) {
                            val target = File(tmp, safeName)
                            target.outputStream().use { out ->
                                copyLimited(zip, out, MAX_ENTRY_BYTES)
                            }
                            files[safeName] = target
                            BiliLog.d("Theme", "解出资源 $safeName (${target.length()}B) ← $entryName")
                        }
                        try { zip.closeEntry() } catch (_: Exception) { com.bililite.core.BiliLog.d("Swallow", "已忽略异常: " + "(空异常体)") }
                        entry = try { zip.nextEntry } catch (_: Exception) { null }
                    }
                }
            } ?: throw IllegalStateException("无法读取文件")

            if (themeJson.isBlank()) throw IllegalStateException("插件包缺少 plugin.json")
            val theme = JSONObject(themeJson)

            // 移动图片到 <id>/ 目录
            val targetDir = File(dir, id.replace(Regex("[^A-Za-z0-9._-]"), "_"))
                .apply { deleteRecursively(); mkdirs() }
            files.forEach { (n, f) -> f.renameTo(File(targetDir, n)) }
            tmp.deleteRecursively()

            val bgName = theme.optString("backgroundImage", "")
            val bgTabName = theme.optString("backgroundImageTablet", "")
            val bg = File(targetDir, bgName).takeIf { bgName.isNotBlank() && it.exists() }
            val bgTab = File(targetDir, bgTabName).takeIf { bgTabName.isNotBlank() && it.exists() }

            applyToTheme(theme, bg?.absolutePath, bgTab?.absolutePath)

            ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit()
                .putString(K_ID, id)
                .putString(K_NAME, name)
                .putString(K_JSON, themeJson)
                .putString(K_BG, bg?.absolutePath ?: "")
                .putString(K_BG_TABLET, bgTab?.absolutePath ?: "")
                .apply()

            BiliLog.i("Theme", "已导入主题插件 $name($id)")
            val missing = when {
                bg == null && bgName.isNotBlank() -> "（背景图未找到，仅应用配色）"
                else -> ""
            }
            return Result(true, name, "已启用「$name」$missing")
        } catch (e: Exception) {
            BiliLog.e("Theme", "主题插件导入失败: ${e.message}", e)
            return Result(false, name, "导入失败：${e.message ?: "文件格式不正确"}")
        }
    }

    /** 启动时恢复上次启用的主题插件。 */
    fun restore(ctx: Context) {
        try {
            val p = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE)
            val json = p.getString(K_JSON, "") ?: ""
            if (json.isBlank()) return
            val theme = JSONObject(json)
            val bg = p.getString(K_BG, "")?.takeIf { it.isNotBlank() && File(it).exists() }
            val bgTab = p.getString(K_BG_TABLET, "")?.takeIf { it.isNotBlank() && File(it).exists() }
            applyToTheme(theme, bg, bgTab)
            BiliLog.i("Theme", "已恢复主题插件 ${p.getString(K_NAME, "")}")
        } catch (e: Exception) {
            BiliLog.e("Theme", "恢复主题插件失败: ${e.message}")
        }
    }

    /** 关闭并清除主题插件，回到内置外观。 */
    fun disable(ctx: Context) {
        BiliTheme.clearPluginTheme()
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit()
            .remove(K_ID).remove(K_NAME).remove(K_JSON).remove(K_BG).remove(K_BG_TABLET)
            .apply()
    }

    fun currentName(ctx: Context): String =
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).getString(K_NAME, "") ?: ""

    private fun applyToTheme(theme: JSONObject, bg: String?, bgTab: String?) {
        val colors = mutableMapOf<String, androidx.compose.ui.graphics.Color>()
        val keys = theme.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            if (k in THEME_KEYS) continue
            BiliTheme.parseColor(theme.optString(k))?.let { colors[k] = it }
        }
        val radius = theme.optDouble("radius", -1.0).toFloat().takeIf { it > 0f }
        BiliTheme.applyPluginTheme(colors, radius, bg, bgTab)
    }

    private fun readLimited(input: java.io.InputStream, limit: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        copyLimited(input, out, limit)
        return out.toByteArray()
    }

    private fun copyLimited(input: java.io.InputStream, out: java.io.OutputStream, limit: Int) {
        val buf = ByteArray(16 * 1024)
        var total = 0
        while (true) {
            val n = input.read(buf)
            if (n <= 0) break
            total += n
            if (total > limit) throw IllegalStateException("插件内单个文件过大")
            out.write(buf, 0, n)
        }
    }
}
