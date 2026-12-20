package com.bililite.ainotes

import android.annotation.SuppressLint
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.bililite.core.BiliTheme
import java.io.IOException

/**
 * Markdown + LaTeX 渲染器。
 * 渲染引擎（marked.js / KaTeX）为第三方开源库，作为 assets 离线内置；
 * 这里的 HTML 模板、主题适配与 Compose 封装均为本项目自行实现。
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun MarkdownView(
    markdown: String,
    modifier: Modifier = Modifier,
    imageBaseUrl: String? = null,
    autoHeight: Boolean = false,
    // v3.3.0: AI 总结/分类出的时间片段可以点，点了跳视频进度
    onSeek: ((Long) -> Unit)? = null,
) {
    val context = LocalContext.current
    val dark = BiliTheme.dark
    val seekable = onSeek != null
    // v3.5.3 fix：AI 面板在播放器里会随播放进度频繁重组，调用方每次都会传入新的
    // onSeek lambda；旧实现把 buildNoteHtml 写在 AndroidView 的 update 里并直接捕获
    // onSeek，导致每次重组都重新 loadDataWithBaseURL，WebView 永远渲染不出正文
    // （气泡里只剩一片空白）。这里只按内容缓存 HTML，update 仅在 HTML 真正变化时加载。
    val html = remember(context, markdown, dark, imageBaseUrl, seekable) {
        buildNoteHtml(context, markdown, dark, imageBaseUrl, seekable = seekable)
    }
    val currentOnSeek = rememberUpdatedState(onSeek)
    // v2.6.0 fix: 高度必须随内容重置。旧实现 remember{} 不带 key，同一条消息内容变化
    // （流式收尾、重新生成）时会沿用上一次的高度，多出来的部分就是用户看到的「好大一块空白」。
    var measuredHeight by remember(markdown, dark) { mutableStateOf(0) }
    // 对话气泡等 LazyColumn 场景需要 WebView 自报高度，避免被压缩成一行。
    val heightMod = if (autoHeight && measuredHeight > 0) Modifier.height(measuredHeight.dp) else Modifier
    AndroidView(
        modifier = modifier.then(heightMod).background(Color.Transparent),
        factory = { ctx ->
            WebView(ctx).apply {
                settings.javaScriptEnabled = true
                // v2.6.0 fix: 关掉整页缩放。loadWithOverviewMode 在内容比屏宽（宽表格/长公式）时
                // 会把整页缩小，此时 scrollHeight 的 CSS 像素数与 dp 不再 1:1，
                // 直接把数值当 dp 用会得到实际高度两三倍的空白。
                settings.loadWithOverviewMode = false
                settings.useWideViewPort = true
                settings.allowFileAccess = false
                settings.blockNetworkLoads = true
                setBackgroundColor(android.graphics.Color.TRANSPARENT)
                // 用 JS 桥持续上报高度：图片/字体/公式渲染完都会改变高度，只靠 onPageFinished 会漏。
                addJavascriptInterface(object {
                    @android.webkit.JavascriptInterface
                    fun report(h: Int) {
                        // JS 桥运行在后台线程：Compose 状态必须切回主线程更新。
                        post { if (h > 0) measuredHeight = h.coerceAtMost(24000) }
                    }

                    /** v3.3.0: 正文里的时间戳被点中，回传秒数给播放器跳转。 */
                    @android.webkit.JavascriptInterface
                    fun seek(sec: Int) {
                        if (sec >= 0) post { currentOnSeek.value?.invoke(sec.toLong()) }
                    }
                }, "NeoNote")
                webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean = true
                    override fun onPageFinished(view: WebView?, url: String?) {
                        super.onPageFinished(view, url)
                        if (autoHeight) view?.evaluateJavascript(MEASURE_HEIGHT_JS, null)
                    }
                }
            }
        },
        update = { web ->
            if (web.tag != html) {
                web.tag = html
                web.loadDataWithBaseURL("file:///android_asset/md/", html, "text/html", "utf-8", null)
            }
        }
    )
}

/**
 * v2.6.0: 内容高度上报。
 * · 页面若被横向压缩，按 innerWidth/scrollWidth 折算回显示高度，避免把 CSS px 当 dp。
 * · ResizeObserver + load + 两次延时兜底，覆盖公式与图片的异步排版。
 */
private const val MEASURE_HEIGHT_JS = """
(function(){
  function measure(){
    try{
      var d=document.documentElement, b=document.body;
      var h=Math.max(d.scrollHeight||0,b.scrollHeight||0,b.offsetHeight||0);
      var vw=window.innerWidth||0, cw=d.scrollWidth||0;
      if(cw>vw+1&&vw>0){ h=Math.round(h*vw/cw); }
      if(window.NeoNote&&window.NeoNote.report) window.NeoNote.report(h);
    }catch(e){}
  }
  measure();
  try{ if(window.ResizeObserver){ new ResizeObserver(measure).observe(document.body); } }catch(e){}
  window.addEventListener('load',measure);
  setTimeout(measure,120); setTimeout(measure,400); setTimeout(measure,1000);
})();
"""

private fun readAsset(context: Context, name: String): String = try {
    context.assets.open("md/$name").bufferedReader(Charsets.UTF_8).use { it.readText() }
} catch (_: IOException) {
    ""
}

// 渲染资源只读取一次，避免每次重组都 IO。
private object NoteAssets {
    @Volatile private var ctx: Context? = null
    private fun ensure(c: Context) { if (ctx == null) ctx = c.applicationContext }
    fun marked(c: Context): String { ensure(c); return markedV ?: readAsset(c, "marked.min.js").also { markedV = it } }
    fun katexJs(c: Context): String { ensure(c); return katexV ?: readAsset(c, "katex/katex.min.js").also { katexV = it } }
    fun autoRender(c: Context): String { ensure(c); return autoV ?: readAsset(c, "katex/contrib/auto-render.min.js").also { autoV = it } }
    fun katexCss(c: Context): String { ensure(c); return cssV ?: readAsset(c, "katex/katex-nofonts.css").also { cssV = it } }
    // katex-nofonts.css 只有样式没有字体;必须再注入 fonts.css(base64 内嵌字形),
    // 否则希腊字母/花体/运算符号会用系统字体错误显示,公式看起来"不对"。
    fun katexFontsCss(c: Context): String { ensure(c); return fontsV ?: readAsset(c, "katex/katex-fonts.css").also { fontsV = it } }
    private var markedV: String? = null
    private var katexV: String? = null
    private var autoV: String? = null
    private var cssV: String? = null
    private var fontsV: String? = null
}

/**
 * 兼容旧版 AI 输出的非标准公式写法。
 * 旧 prompt 下 AI 常把公式写成 (a_n=q^(n-1))、[ S_n=\frac{...}\ ] 这类括号形式，
 * KaTeX 不认识，就会把 \frac / \ne 等命令原样显示出来。
 * 这里扫描括号对：仅当括号内含 LaTeX 特征（反斜杠命令、上下标）时才转成 $...$ / $$...$$，
 * 正文里的普通括号（如 (注意)）保持原样。新 prompt 生成的标准 $...$ 不受影响。
 */
private fun normalizeLegacyLatex(md: String): String {
    // v2.3.1 fix: 先标记所有 $...$ / $$...$$ 公式区间，括号转换时跳过它们。
    // 旧实现会把 $P(x_0,y_0)$ 里的 (x_0,y_0) 误判为旧式括号公式再包一层 $，
    // 得到 $Px_0,y_0$$ —— 分隔符错乱后 KaTeX 解析失败，整段公式原样显示（用户截图的问题）。
    val inMath = BooleanArray(md.length)
    var k = 0
    while (k < md.length) {
        if (md[k] == '\\') { k += 2; continue }            // 转义字符（如 \$）不算分隔符
        if (md[k] != '$') { k++; continue }
        val double = k + 1 < md.length && md[k + 1] == '$'
        val dlen = if (double) 2 else 1
        inMath[k] = true
        if (double) inMath[k + 1] = true
        var j = k + dlen
        while (j < md.length) {
            if (md[j] == '\\') { inMath[j] = true; if (j + 1 < md.length) inMath[j + 1] = true; j += 2; continue }
            inMath[j] = true
            if (md[j] == '$') {
                if (double) {
                    if (j + 1 < md.length && md[j + 1] == '$') { inMath[j + 1] = true; j++; break }
                } else break
            }
            j++
        }
        k = j + 1
    }

    val out = StringBuilder(md.length + 32)
    var i = 0
    while (i < md.length) {
        val c = md[i]
        if (!inMath[i] && (c == '[' || c == '(')) {
            val close = if (c == '[') ']' else ')'
            val end = matchingClose(md, i, c, close)
            if (end > i) {
                // 括号区间若与任何公式区间重叠，说明它是公式的一部分，跳过转换
                var crossesMath = false
                for (t in i..end) { if (inMath[t]) { crossesMath = true; break } }
                if (!crossesMath) {
                    val inner = md.substring(i + 1, end).trim().trimEnd('\\').trimEnd()
                    if (inner.isNotEmpty() && (inner.contains('\\') || inner.contains('_') || inner.contains('^'))) {
                        val delim = if (c == '[') "\$\$" else "\$"
                        out.append(delim).append(inner).append(delim)
                        i = end + 1
                        continue
                    }
                }
            }
        }
        out.append(c)
        i++
    }
    return out.toString()
}

private fun matchingClose(s: String, start: Int, open: Char, close: Char): Int {
    var depth = 0
    for (i in start until s.length) {
        when (s[i]) {
            open -> depth++
            close -> { depth--; if (depth == 0) return i }
        }
    }
    return -1
}

private fun escapeHtml(s: String): String = buildString(s.length + 16) {
    for (c in s) when (c) {
        '<' -> append("&lt;")
        '>' -> append("&gt;")
        '&' -> append("&amp;")
        else -> append(c)
    }
}

// ============================================================================
// v2.8.0: 行内代码保护（参照 BiliLearn-AI 的双重转义修复）。
// 把 `...` 行内代码与 ``` 围栏代码块先摘成占位符，再走旧式括号公式的括号扫描，
// 最后统一还原——代码里出现 _ ^ \( 这类字符时不会再被误判成 LaTeX 公式，
// 也不会被 HTML 转义二次污染。
// ============================================================================
private fun protectInlineCode(md: String): Pair<String, List<String>> {
    val spans = mutableListOf<String>()
    val out = StringBuilder(md.length)
    var i = 0
    while (i < md.length) {
        // 围栏代码块整体原样保留
        if (md.startsWith("```", i)) {
            val end = md.indexOf("```", i + 3)
            if (end < 0) { out.append(md.substring(i)); i = md.length; break }
            out.append(md.substring(i, end + 3))
            i = end + 3
            continue
        }
        if (md[i] == '`') {
            val end = md.indexOf('`', i + 1)
            if (end > i) {
                spans += md.substring(i, end + 1)
                out.append("%%NEOCODE").append(spans.size - 1).append("%%")
                i = end + 1
                continue
            }
        }
        out.append(md[i]); i++
    }
    return out.toString() to spans
}

private fun restoreInlineCode(md: String, spans: List<String>): String {
    var out = md
    spans.forEachIndexed { idx, s -> out = out.replace("%%NEOCODE$idx%%", s) }
    return out
}

private fun buildNoteHtml(
    context: Context,
    markdownRaw: String,
    dark: Boolean,
    imageBaseUrl: String?,
    seekable: Boolean = false,
): String {
    val (protected, codeSpans) = protectInlineCode(markdownRaw)
    val markdown = restoreInlineCode(normalizeLegacyLatex(protected), codeSpans)
    val markedJs = NoteAssets.marked(context)
    val katexJsRaw = NoteAssets.katexJs(context)
    val autoRenderJs = NoteAssets.autoRender(context)
    val katexCssRaw = NoteAssets.katexCss(context)
    val katexFontsCssRaw = NoteAssets.katexFontsCss(context)
    val textColor = if (dark) "#ECEFF3" else "#1C2430"
    val subColor = if (dark) "#9AA6B6" else "#63708A"
    val linkColor = if (dark) "#7FD8CE" else "#146B63"
    val cardBg = if (dark) "#232A36" else "#FFFFFF"
    val codeBg = if (dark) "#1A2029" else "#F3F5F8"
    val border = if (dark) "#333C4A" else "#E4E9F0"

    return buildString(markdown.length + 4096) {
        append("<!DOCTYPE html><html><head><meta charset='utf-8'>")
        append("<meta name='viewport' content='width=device-width,initial-scale=1,maximum-scale=3'>")
        append("<style>")
        append(":root{color-scheme:").append(if (dark) "dark" else "light").append("}")
        append("html,body{margin:0;padding:0;background:transparent;}")
        append("body{font-family:-apple-system,BlinkMacSystemFont,'Segoe UI','PingFang SC','Microsoft YaHei',sans-serif;")
        append("color:").append(textColor).append(";font-size:15px;line-height:1.75;}")
        append(".wrap{padding:4px 16px 24px;}")
        append("h1,h2,h3,h4{line-height:1.35;margin:20px 0 10px;font-weight:700;}")
        append("h1{font-size:23px;border-bottom:2px solid ").append(linkColor).append(";padding-bottom:8px;}")
        append("h2{font-size:19px;}h3{font-size:16px;}")
        append("p{margin:10px 0;}")
        append("a{color:").append(linkColor).append(";text-decoration:none;}")
        append("ul,ol{padding-left:22px;margin:10px 0;}")
        append("li{margin:5px 0;}")
        append("blockquote{margin:12px 0;padding:8px 14px;border-left:3px solid ")
        append(linkColor).append(";background:").append(codeBg).append(";border-radius:0 8px 8px 0;color:").append(subColor).append(";}")
        append("code{font-family:ui-monospace,'SF Mono',Consolas,monospace;background:")
        append(codeBg).append(";padding:2px 6px;border-radius:5px;font-size:0.9em;color:").append(linkColor).append(";}")
        append("pre{background:").append(codeBg).append(";padding:14px;border-radius:12px;overflow-x:auto;border:1px solid ").append(border).append(";}")
        append("pre code{background:none;padding:0;color:").append(textColor).append(";}")
        // v2.6.0: 表格与长公式改为自身横向滚动，不再把整页撑宽触发缩放（撑宽会让高度测量失真）。
        append("table{display:block;overflow-x:auto;border-collapse:collapse;width:100%;max-width:100%;margin:14px 0;font-size:14px;}")
        append("th,td{border:1px solid ").append(border).append(";padding:8px 10px;text-align:left;}")
        append("th{background:").append(codeBg).append(";font-weight:700;}")
        append("img{max-width:100%;height:auto;border-radius:10px;margin:10px 0;}")
        append("hr{border:none;height:1px;background:linear-gradient(90deg,transparent,")
        append(border).append(",transparent);margin:18px 0;}")
        append(".katex-display{background:").append(cardBg).append(";border:1px solid ").append(border)
        append(";border-radius:10px;padding:12px;margin:14px 0;overflow-x:auto;}")
        // v3.3.0: 时间戳胶囊，和「可点」的观感一致（浅蓝底、圆角、等宽数字）
        append(".ts{display:inline-block;padding:0 6px;margin:0 1px;border-radius:6px;")
        append("background:").append(if (dark) "rgba(77,124,254,.22)" else "rgba(47,107,255,.12)")
        append(";color:").append(if (dark) "#8FB0FF" else "#2F6BFF")
        append(";font-variant-numeric:tabular-nums;font-weight:600;cursor:pointer;}")
        append("</style>")
        if (katexCssRaw.isNotBlank()) append("<style>").append(katexCssRaw).append("</style>")
        if (katexFontsCssRaw.isNotBlank()) append("<style>").append(katexFontsCssRaw).append("</style>")
        append("</head><body><div class='wrap' id='content'></div>")
        append("<textarea id='src' style='display:none'>").append(escapeHtml(markdown)).append("</textarea>")
        if (markedJs.isNotBlank()) append("<script>").append(markedJs).append("</script>")
        if (katexJsRaw.isNotBlank()) append("<script>").append(katexJsRaw).append("</script>")
        if (autoRenderJs.isNotBlank()) append("<script>").append(autoRenderJs).append("</script>")
        append("<script>")
        append("var md=document.getElementById('src').value;var el=document.getElementById('content');")
        append("try{el.innerHTML=(window.marked&&marked.parse)?marked.parse(md):marked(md);}catch(e){el.textContent=md;}")
        append("if(window.renderMathInElement){try{renderMathInElement(el,{delimiters:[")
        append("{left:'\$\$',right:'\$\$',display:true},")
        append("{left:'\\\\[',right:'\\\\]',display:true},")
        append("{left:'\\\\(',right:'\\\\)',display:false},")
        append("{left:'\$',right:'\$',display:false}")
        append("],throwOnError:false});}catch(e){}}")
        // v3.3.0：把正文里的时间戳变成可点的小胶囊。
        // AI 分类出的「00:12 引子 / 03:41 定义」这类片段，点一下就跳到视频那一刻。
        if (seekable) {
            append("<script>")
            append("(function(){")
            append("""var re=/(^|[\s（(【\[,，、])((?:\d{1,2}:)?\d{1,2}:\d{2})(?=[\s）)】\],，、。;；:：]|$)/g;""")
            append("function toSec(t){var p=t.split(':').map(Number);return p.length===3?p[0]*3600+p[1]*60+p[2]:p.length===2?p[0]*60+p[1]:0;}")
            append("var w=document.createTreeWalker(el,NodeFilter.SHOW_TEXT,null);var nodes=[];")
            append("while(w.nextNode()){var n=w.currentNode;if(n.parentNode&&(n.parentNode.classList&&n.parentNode.classList.contains('katex')))continue;")
            append("if(re.test(n.nodeValue))nodes.push(n);re.lastIndex=0;}")
            append("nodes.forEach(function(n){var f=document.createDocumentFragment();var last=0;var t=n.nodeValue;var m;")
            append("while((m=re.exec(t))){var start=m.index+m[1].length;f.appendChild(document.createTextNode(t.slice(last,start)));")
            append("var sp=document.createElement('span');sp.className='ts';sp.dataset.sec=toSec(m[2]);sp.textContent=t.slice(start,m.index+m[0].length);")
            append("f.appendChild(sp);last=m.index+m[0].length;}")
            append("f.appendChild(document.createTextNode(t.slice(last)));if(n.parentNode)n.parentNode.replaceChild(f,n);re.lastIndex=0;});")
            append("document.addEventListener('click',function(e){var t=e.target;if(t&&t.classList&&t.classList.contains('ts')){")
            append("if(window.NeoNote&&window.NeoNote.seek)window.NeoNote.seek(parseInt(t.dataset.sec,10));}});")
            append("})();")
            append("</script>")
        }
        append("</script></body></html>")
    }
}