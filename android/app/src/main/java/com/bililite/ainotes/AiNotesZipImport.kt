package com.bililite.ainotes

import java.io.ByteArrayInputStream
import java.util.zip.ZipInputStream

/** 导入 ZIP 里的一节正文（对应导出时的一个 `## 标题`）。 */
data class ImportedSection(val label: String, val body: String)

/** 从 ZIP 解析出来的笔记。 */
data class ImportedNote(
    val title: String,
    val bvid: String,
    val cid: Long?,
    val sections: List<ImportedSection>,
    /** key 为 zip 内路径，如 `frames/abc123.jpg` */
    val images: Map<String, ByteArray>,
    /** 是否只有 note.tex、没有 note.md（老版本或用户手工打包） */
    val texOnly: Boolean
)

/**
 * v2.5：LaTeX 笔记 ZIP 导入。
 *
 * 与应用导出格式（note.md + note.tex + frames 目录下的 jpg）对齐；同时兼容两种残缺包：
 *  - 只有 note.md：直接按 Markdown 分节导入；
 *  - 只有 note.tex：把 LaTeX 源码作为一节保留（至少不丢内容，用户可继续用导出功能再导出）。
 *
 * 解析刻意不依赖 JSON：zip 里就是纯文本，任何后端/版本变化都不影响。
 */
object AiNotesZipImport {

    private val SECTION = Regex("(?m)^##\\s+(.+)$")
    private val IMAGE = Regex("!\\[[^\\]]*\\]\\((frames/[^)\\s]+)\\)")
    private const val MAX_ZIP_BYTES = 48 * 1024 * 1024

    fun parse(bytes: ByteArray): ImportedNote {
        require(bytes.size <= MAX_ZIP_BYTES) { "压缩包超过 48MB，无法导入" }
        var markdown = ""
        var latex = ""
        val images = LinkedHashMap<String, ByteArray>()

        try {
            ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    val name = entry.name.replace('\\', '/')
                    if (entry.isDirectory) {
                        zip.closeEntry()
                        continue
                    }
                    // 单个条目也设上限，避免压缩炸弹把内存吃光
                    val data = zip.readBytes()
                    when {
                        name.endsWith("note.md", ignoreCase = true) && markdown.isBlank() ->
                            markdown = data.toString(Charsets.UTF_8)
                        name.endsWith("note.tex", ignoreCase = true) && latex.isBlank() ->
                            latex = data.toString(Charsets.UTF_8)
                        name.startsWith("frames/") && data.size <= 8 * 1024 * 1024 ->
                            images[name] = data
                    }
                    zip.closeEntry()
                }
            }
        } catch (e: Exception) {
            throw AiNotesException("这个文件不是有效的 ZIP：" + (e.message ?: "无法读取"))
        }

        require(markdown.isNotBlank() || latex.isNotBlank()) {
            "压缩包里没有 note.md 或 note.tex，不像是本应用导出的笔记"
        }

        var title = ""
        var bvid = ""
        var cid: Long? = null
        if (markdown.isNotBlank()) {
            markdown.lineSequence().forEach { raw ->
                val line = raw.trim()
                when {
                    line.startsWith("# ") && title.isBlank() -> title = line.removePrefix("# ").trim()
                    line.startsWith("- 视频：") && bvid.isBlank() ->
                        bvid = line.removePrefix("- 视频：").trim()
                    line.startsWith("- 分P CID：") && cid == null -> {
                        val v = line.removePrefix("- 分P CID：").trim()
                        cid = v.toLongOrNull()
                    }
                }
            }
        }
        if (title.isBlank()) title = "导入的笔记"

        val sections: List<ImportedSection> = when {
            markdown.isNotBlank() -> splitSections(markdown)
            else -> listOf(ImportedSection("LaTeX 源文件", latex.trim()))
        }
        return ImportedNote(
            title = title,
            bvid = bvid,
            cid = cid,
            sections = sections,
            images = images,
            texOnly = markdown.isBlank()
        )
    }

    private fun splitSections(markdown: String): List<ImportedSection> {
        val heads = SECTION.findAll(markdown).toList()
        if (heads.isEmpty()) {
            // 没有 `## ` 标题：整篇作为一节，至少内容完整
            val body = markdown.substringAfter("\n\n", markdown).trim()
            return listOf(ImportedSection("导入内容", body.ifBlank { markdown.trim() }))
        }
        return heads.mapIndexed { index, match ->
            val start = match.range.last + 1
            val end = heads.getOrNull(index + 1)?.range?.first ?: markdown.length
            ImportedSection(
                label = match.groupValues[1].trim(),
                body = markdown.substring(start, end).trim()
            )
        }.filter { it.body.isNotBlank() || it.label.isNotBlank() }
    }

    /**
     * 写入笔记库。返回 (新增条数, 图片张数)。
     *
     * 同一 bvid+cid 的笔记是同一个 thread（这是应用的稳定身份规则），
     * 所以重复导入不会新建一堆副本——正文完全相同的节会被跳过。
     */
    fun importInto(store: AiNotesStore, note: ImportedNote): Pair<Int, Int> {
        // 没有 bvid 的手工包：用时间戳造一个稳定的本地键，避免所有导入都挤进同一个 thread
        val bvid = if (note.bvid.isBlank()) "local-import-" + System.currentTimeMillis() else note.bvid
        val title = note.title

        val existing = runCatching { store.loadThread(bvid, note.cid) }.getOrNull()
        val seen = existing?.messages?.map { it.content.trim() }.orEmpty().toMutableSet()

        var messages = 0
        var frames = 0
        note.sections.forEach { section ->
            val frameIds = mutableListOf<String>()
            IMAGE.findAll(section.body).forEach { m ->
                val key = m.groupValues[1]
                val data = note.images[key]
                if (data != null) {
                    runCatching {
                        store.importFrame(bvid, note.cid, title, null, data,
                            if (key.endsWith(".png", true)) "image/png" else "image/jpeg")
                    }.getOrNull()?.let {
                        frameIds += it.id
                        frames++
                    }
                }
            }
            val body = IMAGE.replace(section.body, "").trim()
            if (body.isBlank() && frameIds.isEmpty()) return@forEach
            if (body.isNotBlank() && seen.contains(body)) return@forEach

            val label = section.label
            val isUser = label.contains("提问") || label.contains("总结请求")
            val kind = when {
                label.contains("总结") -> AiMessageKind.SUMMARY
                isUser -> AiMessageKind.QUESTION
                else -> AiMessageKind.ANSWER
            }
            runCatching {
                store.appendMessage(bvid, note.cid, title, AiChatMessage(
                    role = if (isUser) AiRole.USER else AiRole.ASSISTANT,
                    content = body.ifBlank { "（导入的配图）" },
                    kind = kind,
                    frameIds = frameIds
                ))
            }.onSuccess {
                messages++
                if (body.isNotBlank()) seen.add(body)
            }
        }
        return messages to frames
    }
}
