// ============================================================================
// NeoBiliLite v3.1.0 — BiliLearn 笔记导出
// ----------------------------------------------------------------------------
// 对齐 BiliLearn-AI 的「LaTeX 笔记」交付形态：一份能直接 xelatex 编译的
// ctexart 文档。正文里的 $...$ / $$...$$ 原样保留，普通文字做 TeX 转义，
// 表格转 tabularx，代码转 verbatim，步骤转 enumerate。
// ============================================================================
package com.bililite.learn

import android.content.Context
import android.content.Intent
import android.os.Environment
import androidx.core.content.FileProvider
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object LearnExport {

    fun latex(note: LearnNote): String = buildString {
        append("\\documentclass[11pt,a4paper]{ctexart}\n")
        append("\\usepackage[margin=2.2cm]{geometry}\n")
        append("\\usepackage{amsmath,amssymb,graphicx,tabularx,booktabs,xcolor,hyperref}\n")
        append("\\hypersetup{colorlinks=true,linkcolor=blue,urlcolor=blue}\n")
        append("\\title{").append(tex(note.title.ifBlank { "学习笔记" })).append("}\n")
        append("\\author{BiliLearn-AI \\textperiodcentered{} NeoBiliLite}\n")
        append("\\date{").append(SimpleDateFormat("yyyy 年 M 月 d 日", Locale.CHINA).format(Date(note.updatedAtMs))).append("}\n")
        append("\\begin{document}\n\\maketitle\n")

        if (note.summary.isNotBlank()) {
            append("\\section*{课程概览}\n")
            append(tex(note.summary)).append("\n\n")
        }

        note.chapters.forEach { ch ->
            append("\\section{").append(tex(ch.title.ifBlank { "章节" })).append("}\n")
            if (ch.timeStamp.isNotBlank()) {
                append("\\noindent\\textcolor{gray}{\\small 对应视频 ").append(tex(ch.timeStamp)).append("}")
                append("  ").append(videoBackLink(note.bvid, ch.timeStamp)).append("\n\n")
            }
            if (ch.intro.isNotBlank()) {
                append("\\noindent\\textit{").append(tex(ch.intro)).append("}\n\n")
            }
            ch.sections.forEach { sec ->
                append("\\subsection{").append(tex(sec.heading.ifBlank { "小节" })).append("}")
                if (sec.timeStamp.isNotBlank()) {
                    append("\\hfill\\textcolor{gray}{\\small ").append(tex(sec.timeStamp)).append("}")
                    append("  ").append(videoBackLink(note.bvid, sec.timeStamp))
                }
                append("\n")
                appendBlocks(sec.blocks)
                append("\n")
            }
            if (ch.summary.isNotBlank()) {
                append("\\paragraph{本章小结} ").append(tex(ch.summary)).append("\n\n")
            }
            if (ch.keyPoints.isNotEmpty()) {
                append("\\paragraph{本章必须掌握}\n\\begin{itemize}\n")
                ch.keyPoints.forEach { append("  \\item ").append(tex(it)).append("\n") }
                append("\\end{itemize}\n\n")
            }
        }

        if (note.examPoints.isNotEmpty()) {
            append("\\section*{高频考点}\n\\begin{enumerate}\n")
            note.examPoints.forEach { append("  \\item ").append(tex(it)).append("\n") }
            append("\\end{enumerate}\n")
        }
        append("\\end{document}\n")
    }

    private fun StringBuilder.appendBlocks(blocks: List<LearnBlock>) {
        blocks.forEach { b ->
            when (b.type) {
                "heading" -> append("\\paragraph{").append(tex(b.content)).append("}\n")
                "text" -> append(tex(b.content)).append("\n\n")
                "formula" -> {
                    val body = b.content.trim().removePrefix("$$").removeSuffix("$$").trim()
                    append("\\[").append(body).append("\\]\n")
                }
                "steps" -> {
                    append("\\begin{enumerate}\n")
                    b.items.forEach { append("  \\item ").append(tex(it)).append("\n") }
                    append("\\end{enumerate}\n")
                }
                "list" -> {
                    val env = if (b.ordered) "enumerate" else "itemize"
                    append("\\begin{").append(env).append("}\n")
                    b.items.forEach { append("  \\item ").append(tex(it)).append("\n") }
                    append("\\end{").append(env).append("}\n")
                }
                "code" -> {
                    append("\\begin{verbatim}\n").append(b.content).append("\n\\end{verbatim}\n")
                }
                "table" -> if (b.headers.isNotEmpty()) {
                    append("\\begin{tabularx}{\\linewidth}{").append("X".repeat(b.headers.size)).append("}\n\\toprule\n")
                    append(b.headers.joinToString(" & ") { tex(it) }).append(" \\\\\n\\midrule\n")
                    b.rows.forEach { row ->
                        append(row.joinToString(" & ") { tex(it.ifBlank { "" }) }).append(" \\\\\n")
                    }
                    append("\\bottomrule\n\\end{tabularx}\n")
                }
                "quote" -> append("\\begin{quote}").append(tex(b.content)).append("\\end{quote}\n")
                else -> if (b.content.isNotBlank()) append(tex(b.content)).append("\n\n")
            }
        }
    }

    /**
     * v3.5.1: LaTeX 笔记里的「回到原视频」超链接。
     * [HH:MM:SS] / MM:SS 解析成 B 站 ?t=秒 参数，编译出的 PDF 可直接点回原视频。
     */
    private fun videoBackLink(bvid: String, timeStamp: String): String {
        if (bvid.isBlank()) return ""
        val secs = Regex("(\\d{1,2}):(\\d{2}):(\\d{2})").find(timeStamp)?.let { m ->
            m.groupValues[1].toLong() * 3600 + m.groupValues[2].toLong() * 60 + m.groupValues[3].toLong()
        } ?: Regex("(?:^|\\D)(\\d{1,3}):(\\d{2})(?=\\D|$)").find(timeStamp)?.let { m ->
            m.groupValues[1].toLong() * 60 + m.groupValues[2].toLong()
        } ?: 0L
        val url = if (secs > 0) "https://www.bilibili.com/video/$bvid?t=$secs"
                  else "https://www.bilibili.com/video/$bvid"
        return "\\href{$url}{\\textcolor{blue}{回到原视频}}"
    }

    /** 普通文字转义；$...$ 与 $$...$$ 原样保留，**加粗** 转 textbf。 */
    fun tex(raw: String): String {
        val out = StringBuilder(raw.length + 16)
        var i = 0
        while (i < raw.length) {
            val c = raw[i]
            if (c == '$') {
                val end = raw.indexOf('$', i + 1)
                if (end > i) {
                    out.append(raw, i, end + 1)
                    i = end + 1
                    continue
                }
            }
            out.append(
                when (c) {
                    '\\' -> "\\textbackslash{}"
                    '&' -> "\\&"
                    '%' -> "\\%"
                    '#' -> "\\#"
                    '_' -> "\\_"
                    '{' -> "\\{"
                    '}' -> "\\}"
                    '~' -> "\\textasciitilde{}"
                    '^' -> "\\textasciicircum{}"
                    '\n' -> "\n\n"
                    else -> c.toString()
                }
            )
            i++
        }
        return out.toString().replace(Regex("\\*\\*(.+?)\\*\\*"), "\\\\textbf{\$1}")
    }

    /**
     * v3.3.0: 答疑内容存进 LaTeX。
     * 只有用户主动点「存入 LaTeX 笔记」时才调用——AI 总结/答疑本身不落盘，
     * 保持「生成归生成，入档归用户」的边界。
     */
    fun qaDocument(title: String, pairs: List<Pair<String, String>>): String = buildString {
        append(
            """\documentclass[11pt,a4paper]{ctexart}
\usepackage[margin=2.2cm]{geometry}
\usepackage{amsmath,amssymb,hyperref}
\hypersetup{colorlinks=true,linkcolor=blue}
"""
        )
        append("\\title{").append(tex(title.ifBlank { "学习答疑" })).append("}\n")
        append("\\author{BiliLearn-AI \\textperiodcentered{} NeoBiliLite}\n")
        append("\\date{").append(SimpleDateFormat("yyyy 年 M 月 d 日", Locale.CHINA).format(Date())).append("}\n")
        append("\\begin{document}\n\\maketitle\n")
        pairs.forEachIndexed { i, (q, a) ->
            append("\\section*{问题 ").append(i + 1).append(": ").append(tex(q)).append("}\n")
            append(tex(a)).append("\n\\medskip\n")
        }
        append("\\end{document}\n")
    }

    fun shareQa(ctx: Context, title: String, pairs: List<Pair<String, String>>) {
        if (pairs.isEmpty()) return
        val base = ctx.getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS) ?: ctx.filesDir
        val dir = File(base, "BiliLearn").apply { mkdirs() }
        val safe = (title.ifBlank { "答疑" } + "-答疑").replace(Regex("""[\\/:*?"<>|]"""), "_").take(60)
        val file = File(dir, "$safe.tex")
        file.writeText(qaDocument(title, pairs), Charsets.UTF_8)
        val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".fileprovider", file)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "application/x-tex"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, title)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        ctx.startActivity(Intent.createChooser(send, "存入 LaTeX 笔记").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    /** 写到应用文档目录并调起系统分享，用户可直接发给 TeX 编辑器或电脑。 */
    fun shareLatex(ctx: Context, note: LearnNote) {
        val base = ctx.getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS) ?: ctx.filesDir
        val dir = File(base, "BiliLearn").apply { mkdirs() }
        val safe = note.title.replace(Regex("[\\\\/:*?\"<>|]"), "_").ifBlank { "note" }.take(60)
        val file = File(dir, "$safe.tex")
        file.writeText(latex(note), Charsets.UTF_8)
        val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".fileprovider", file)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "application/x-tex"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, note.title)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        ctx.startActivity(
            Intent.createChooser(send, "导出 LaTeX 笔记")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }
}
