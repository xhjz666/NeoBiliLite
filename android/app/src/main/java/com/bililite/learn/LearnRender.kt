// ============================================================================
// NeoBiliLite v3.0.0 — BiliLearn-AI 笔记渲染层
// ----------------------------------------------------------------------------
// 1) blocks → Markdown（结构化 JSON 转「教材精编」正文，公式走 KaTeX 离线管线）
// 2) LearnMarkdownView：KaTeX 渲染 + [HH:MM:SS] 时间戳链接点击 → seek 回调
// 3) LearnMindMapView：箭头脑图（mermaid 离线渲染），节点 id = t_HHMMSS，
//    点击节点跳转视频对应进度（对应原仓库「箭头脑图 · 节点点击跳转视频」）
// ============================================================================
package com.bililite.learn

import android.annotation.SuppressLint
import android.content.Context
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.bililite.core.BiliTheme
import java.io.IOException
import org.json.JSONObject

// ---------------------------------------------------------------- blocks → Markdown
/** 结构化内容块数组 → Markdown 文本（KaTeX 管线直接渲染 $...$ / $$...$$）。 */
fun blocksToMarkdown(blocks: List<LearnBlock>): String = buildString {
    blocks.forEach { b ->
        when (b.type) {
            "heading" -> append("\n### ").append(b.content).append('\n')
            "text" -> append("\n").append(b.content).append('\n')
            "formula" -> append("\n$$\n").append(b.content).append("\n$$\n")
            "steps" -> {
                append('\n')
                b.items.forEachIndexed { i, s -> append(i + 1).append(". ").append(s).append('\n') }
            }
            "list" -> {
                append('\n')
                b.items.forEach { s -> append(if (b.ordered) "- " else "· ").append(s).append('\n') }
            }
            "code" -> append("\n```").append(b.language.ifBlank { "" }).append('\n')
                .append(b.content).append("\n```\n")
            "table" -> {
                append('\n')
                if (b.headers.isNotEmpty()) {
                    append("| ").append(b.headers.joinToString(" | ")).append(" |\n")
                    append("|").append(b.headers.joinToString("") { " --- |" }).append('\n')
                    b.rows.forEach { r ->
                        append("| ").append(r.joinToString(" | ") { it.ifBlank { "—" } }).append(" |\n")
                    }
                }
            }
            "quote" -> append("\n> ").append(b.content).append('\n')
            else -> if (b.content.isNotBlank()) append("\n").append(b.content).append('\n')
        }
    }
}

/** 小节 → Markdown（标题 + 重点标记 + 时间戳锚点 + 正文块）。 */
fun sectionToMarkdown(section: LearnSection): String = buildString {
    append("\n#### ").append(if (section.important) "⭐ " else "").append(section.heading)
    if (section.timeStamp.isNotBlank()) append("  ").append(section.timeStamp)
    append('\n')
    append(blocksToMarkdown(section.blocks))
}

// ---------------------------------------------------------------- WebView 渲染资源（复用 assets/md 的 KaTeX）
private fun readAsset(context: Context, name: String): String = try {
    context.assets.open(name).bufferedReader(Charsets.UTF_8).use { it.readText() }
} catch (_: IOException) { "" }

private object LearnAssets {
    @Volatile private var ctx: Context? = null
    private fun ensure(c: Context) { if (ctx == null) ctx = c.applicationContext }
    private fun get(v: String?, c: Context, name: String, cache: (String) -> Unit, load: (Context, String) -> String): String {
        ensure(c)
        return v ?: load(ctx!!, name).also(cache)
    }
    private var markedV: String? = null
    private var katexV: String? = null
    private var autoV: String? = null
    private var cssV: String? = null
    private var fontsV: String? = null
    private var mermaidV: String? = null
    fun marked(c: Context) = get(markedV, c, "md/marked.min.js", { markedV = it }, ::readAsset)
    fun katexJs(c: Context) = get(katexV, c, "md/katex/katex.min.js", { katexV = it }, ::readAsset)
    fun autoRender(c: Context) = get(autoV, c, "md/katex/contrib/auto-render.min.js", { autoV = it }, ::readAsset)
    fun katexCss(c: Context) = get(cssV, c, "md/katex/katex-nofonts.css", { cssV = it }, ::readAsset)
    fun katexFontsCss(c: Context) = get(fontsV, c, "md/katex/katex-fonts.css", { fontsV = it }, ::readAsset)
    fun mermaid(c: Context) = get(mermaidV, c, "md/mermaid/mermaid.min.js", { mermaidV = it }, ::readAsset)
}

private fun escapeHtml(s: String): String = buildString(s.length + 16) {
    for (c in s) when (c) {
        '<' -> append("&lt;"); '>' -> append("&gt;"); '&' -> append("&amp;"); else -> append(c)
    }
}

/** [HH:MM:SS] → 可点击时间戳链接（TimeLink 的 Compose 端等价物）。 */
private fun linkTimestamps(md: String): String =
    Regex("\\[(\\d{1,2}:\\d{2}:\\d{2})]").replace(md) { m ->
        "[${m.groupValues[1]}](learnseek://${m.groupValues[1]})"
    }

// ---------------------------------------------------------------- Markdown 视图
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun LearnMarkdownView(
    markdown: String,
    modifier: Modifier = Modifier,
    autoHeight: Boolean = true,
    onSeek: ((Long) -> Unit)? = null,
) {
    val context = LocalContext.current
    val dark = BiliTheme.dark
    val html = remember(context, markdown, dark) { buildLearnHtml(context, markdown, dark) }
    var measuredHeight by remember(markdown, dark) { mutableStateOf(0) }
    val heightMod = if (autoHeight && measuredHeight > 0) Modifier.height(measuredHeight.dp) else Modifier
    AndroidView(
        modifier = modifier.then(heightMod).background(Color.Transparent),
        factory = { ctx ->
            WebView(ctx).apply {
                settings.javaScriptEnabled = true
                settings.loadWithOverviewMode = false
                settings.useWideViewPort = true
                settings.allowFileAccess = false
                settings.blockNetworkLoads = true
                setBackgroundColor(android.graphics.Color.TRANSPARENT)
                addJavascriptInterface(object {
                    @JavascriptInterface
                    fun report(h: Int) { post { if (h > 0) measuredHeight = h.coerceAtMost(24000) } }
                    @JavascriptInterface
                    fun seek(sec: Long) { post { if (sec >= 0) onSeek?.invoke(sec) } }
                }, "NeoLearn")
                webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                        val url = request?.url?.toString().orEmpty()
                        if (url.startsWith("learnseek://")) {
                            onSeek?.invoke(parseHms(url.removePrefix("learnseek://")))
                            return true
                        }
                        return true
                    }
                    override fun onPageFinished(view: WebView?, url: String?) {
                        super.onPageFinished(view, url)
                        if (autoHeight) view?.evaluateJavascript(LEARN_MEASURE_JS, null)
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

private const val LEARN_MEASURE_JS = """
(function(){
  function measure(){
    try{
      var d=document.documentElement, b=document.body;
      var h=Math.max(d.scrollHeight||0,b.scrollHeight||0,b.offsetHeight||0);
      var vw=window.innerWidth||0, cw=d.scrollWidth||0;
      if(cw>vw+1&&vw>0){ h=Math.round(h*vw/cw); }
      if(window.NeoLearn&&window.NeoLearn.report) window.NeoLearn.report(h);
    }catch(e){}
  }
  measure();
  try{ if(window.ResizeObserver){ new ResizeObserver(measure).observe(document.body); } }catch(e){}
  window.addEventListener('load',measure);
  setTimeout(measure,120); setTimeout(measure,400); setTimeout(measure,1000);
})();
"""

/** 笔记主题 HTML（BiliLearn 教材精编观感：章节导览条、重点徽标、时间戳链接高亮）。 */
private fun buildLearnHtml(context: Context, markdownRaw: String, dark: Boolean): String {
    val markedJs = LearnAssets.marked(context)
    val katexJsRaw = LearnAssets.katexJs(context)
    val autoRenderJs = LearnAssets.autoRender(context)
    val katexCssRaw = LearnAssets.katexCss(context)
    val katexFontsCssRaw = LearnAssets.katexFontsCss(context)
    val accent = if (dark) "#FB7299" else "#E45C82"
    val textColor = if (dark) "#F2F2F2" else "#191919"
    val subColor = if (dark) "#A6A6A6" else "#6F6F6F"
    val codeBg = if (dark) "#2D2D2D" else "#F0F0F0"
    val border = if (dark) "#404040" else "#D9D9D9"
    val md = linkTimestamps(markdownRaw)

    return buildString(md.length + 4096) {
        append("<!DOCTYPE html><html><head><meta charset='utf-8'>")
        append("<meta name='viewport' content='width=device-width,initial-scale=1,maximum-scale=3'>")
        append("<style>")
        append(":root{color-scheme:").append(if (dark) "dark" else "light").append("}")
        append("html,body{margin:0;padding:0;background:transparent;}")
        append("body{font-family:-apple-system,BlinkMacSystemFont,'Segoe UI','PingFang SC','Microsoft YaHei',sans-serif;")
        append("color:").append(textColor).append(";font-size:15px;line-height:1.75;")
        append("font-variant-numeric:tabular-nums;}")
        append(".wrap{padding:4px 16px 24px;}")
        append("h1,h2,h3,h4{line-height:1.35;margin:20px 0 10px;font-weight:700;letter-spacing:-0.02em;}")
        append("h2{font-size:20px;border-left:4px solid ").append(accent).append(";padding-left:10px;}")
        append("h3{font-size:17px;}h4{font-size:16px;}")
        append("p{margin:10px 0;max-width:65ch;}")
        append("a{color:").append(accent).append(";text-decoration:none;}")
        append("a[href^='learnseek:']{background:").append(accent).append("22;padding:1px 8px;border-radius:999px;}")
        append("ul,ol{padding-left:22px;margin:10px 0;}")
        append("li{margin:5px 0;}")
        append("blockquote{margin:12px 0;padding:8px 14px;border-left:3px solid ")
        append(accent).append(";background:").append(codeBg).append(";border-radius:0 8px 8px 0;color:").append(subColor).append(";}")
        append("code{font-family:ui-monospace,'SF Mono',Consolas,monospace;background:")
        append(codeBg).append(";padding:2px 6px;border-radius:5px;font-size:0.9em;}")
        append("pre{background:").append(codeBg).append(";padding:14px;border-radius:12px;overflow-x:auto;border:1px solid ").append(border).append(";}")
        append("pre code{background:none;padding:0;color:").append(textColor).append(";}")
        append("table{display:block;overflow-x:auto;border-collapse:collapse;width:100%;max-width:100%;margin:14px 0;font-size:14px;}")
        append("th,td{border:1px solid ").append(border).append(";padding:8px 10px;text-align:left;}")
        append("th{background:").append(codeBg).append(";font-weight:700;}")
        append("hr{border:none;height:1px;background:").append(border).append(";margin:18px 0;}")
        append(".katex-display{background:transparent;border:1px solid ").append(border)
        append(";border-radius:10px;padding:12px;margin:14px 0;overflow-x:auto;}")
        append("</style>")
        if (katexCssRaw.isNotBlank()) append("<style>").append(katexCssRaw).append("</style>")
        if (katexFontsCssRaw.isNotBlank()) append("<style>").append(katexFontsCssRaw).append("</style>")
        append("</head><body><div class='wrap' id='content'></div>")
        append("<textarea id='src' style='display:none'>").append(escapeHtml(md)).append("</textarea>")
        append("<script>").append(markedJs).append("</script>")
        if (katexJsRaw.isNotBlank()) append("<script>").append(katexJsRaw).append("</script>")
        if (autoRenderJs.isNotBlank()) append("<script>").append(autoRenderJs).append("</script>")
        append("<script>")
        append("var md=document.getElementById('src').value;var el=document.getElementById('content');")
        append("if(window.marked&&marked.use){marked.use({renderer:{html:function(){return '';}}});}")
        append("try{el.innerHTML=(window.marked&&marked.parse)?marked.parse(md):marked(md);}catch(e){el.textContent=md;}")
        append("if(window.renderMathInElement){try{renderMathInElement(el,{delimiters:[")
        append("{left:'\$\$',right:'\$\$',display:true},")
        append("{left:'\\\\[',right:'\\\\]',display:true},")
        append("{left:'\\\\(',right:'\\\\)',display:false},")
        append("{left:'\$',right:'\$',display:false}")
        append("],throwOnError:false});}catch(e){}}")
        // 时间戳链接点击 → 原生 seek（TimeLink）
        append("el.addEventListener('click',function(ev){")
        append("var a=null;var t=ev.target;")
        append("while(t&&t!==el){if(t.tagName==='A'&&t.getAttribute('href')&&t.getAttribute('href').indexOf('learnseek:')===0){a=t;break;}t=t.parentNode;}")
        append("if(a){ev.preventDefault();var ts=a.getAttribute('href').replace('learnseek://','');")
        append("var p=ts.split(':');var s=0;for(var i=0;i<p.length;i++){s=s*60+(parseInt(p[i],10)||0);}")
        append("if(window.NeoLearn&&window.NeoLearn.seek)window.NeoLearn.seek(s);}});")
        append("</script></body></html>")
    }
}

// ---------------------------------------------------------------- 脑图（mermaid）
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun LearnMindMapView(
    mermaidLines: List<String>,
    modifier: Modifier = Modifier,
    onSeek: ((Long) -> Unit)? = null,
) {
    val context = LocalContext.current
    val dark = BiliTheme.dark
    var height by remember(dark) { mutableStateOf(0) }
    AndroidView(
        modifier = modifier.then(if (height > 0) Modifier.height(height.dp) else Modifier.height(360.dp)),
        factory = { ctx ->
            WebView(ctx).apply {
                settings.javaScriptEnabled = true
                settings.allowFileAccess = false
                settings.blockNetworkLoads = true
                setBackgroundColor(android.graphics.Color.TRANSPARENT)
                addJavascriptInterface(object {
                    @JavascriptInterface
                    fun report(h: Int) { post { if (h > 0) height = h.coerceAtMost(6000) } }
                    @JavascriptInterface
                    fun seek(sec: Long) { post { if (sec >= 0) onSeek?.invoke(sec) } }
                }, "NeoLearn")
                loadDataWithBaseURL("file:///android_asset/md/",
                    buildMermaidHtml(ctx, mermaidLines, dark), "text/html", "utf-8", null)
            }
        },
        update = { web ->
            web.loadDataWithBaseURL("file:///android_asset/md/",
                buildMermaidHtml(context, mermaidLines, dark), "text/html", "utf-8", null)
        }
    )
}

private fun buildMermaidHtml(context: Context, lines: List<String>, dark: Boolean): String {
    val mermaidJs = LearnAssets.mermaid(context)
    val textColor = if (dark) "#F2F2F2" else "#191919"
    val accent = "#FB7299"
    val code = lines.joinToString("\n") { it.trimEnd() }
    return buildString {
        append("<!DOCTYPE html><html><head><meta charset='utf-8'>")
        append("<meta name='viewport' content='width=device-width,initial-scale=1'>")
        append("<style>html,body{margin:0;padding:0;background:transparent;}")
        append("body{color:").append(textColor).append(";font-family:'PingFang SC','Microsoft YaHei',sans-serif;}")
        append("#graph svg{max-width:100%;height:auto;}")
        append("#graph .node rect,#graph .node circle,#graph .node ellipse{stroke:").append(accent).append(";}")
        append("#graph .nodeLabel{color:").append(textColor).append(";cursor:pointer;font-size:13px;}")
        append("</style></head><body><div id='graph'></div>")
        if (mermaidJs.isNotBlank()) {
            append("<script>").append(mermaidJs).append("</script>")
            append("<script>")
            append("mermaid.initialize({startOnLoad:false,theme:'").append(if (dark) "dark" else "neutral")
            append("',flowchart:{useMaxWidth:true,htmlLabels:true}});")
            append("var code=").append(JSONObject.quote(code)).append(";")
            append("try{mermaid.render('mm',code).then(function(r){")
            append("document.getElementById('graph').innerHTML=r.svg;")
            // 节点 id = t_HHMMSS → 点击跳转视频进度
            append("var nodes=document.querySelectorAll('#graph [id]');")
            append("nodes.forEach(function(n){var id=n.getAttribute('id')||'';")
            append("var m=id.match(/t_(\\\\d{6})/);")
            append("if(m){n.style.cursor='pointer';n.addEventListener('click',function(){")
            append("var v=m[1];var s=parseInt(v.slice(0,2),10)*3600+parseInt(v.slice(2,4),10)*60+parseInt(v.slice(4,6),10);")
            append("if(window.NeoLearn&&window.NeoLearn.seek)window.NeoLearn.seek(s);});}});")
            append("setTimeout(function(){try{var d=document.documentElement;var h=Math.max(d.scrollHeight,document.body.scrollHeight);")
            append("if(window.NeoLearn)window.NeoLearn.report(h);}catch(e){}},200);")
            append("}).catch(function(e){document.getElementById('graph').textContent='脑图渲染失败：'+e;});")
            append("}catch(e){document.getElementById('graph').textContent='脑图渲染失败：'+e;}")
            append("</script>")
        } else {
            append("<div style='padding:16px;color:#888'>mermaid 资源缺失</div>")
        }
        append("</body></html>")
    }
}
