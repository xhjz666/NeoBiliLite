import SwiftUI
import WebKit

enum MarkdownAssets {
    static func read(_ name: String, _ ext: String) -> String {
        if let u = Bundle.main.url(forResource: name, withExtension: ext),
           let s = try? String(contentsOf: u, encoding: .utf8) {
            return s
        }
        if let u = Bundle.main.url(forResource: name, withExtension: ext, subdirectory: "Resources"),
           let s = try? String(contentsOf: u, encoding: .utf8) {
            return s
        }
        return ""
    }

    static let marked: String = read("marked.min", "js")
    static let katex: String = read("katex.min", "js")
    static let autoRender: String = read("auto-render.min", "js")
    static let katexCss: String = read("katex-nofonts", "css")
    static let katexFontsCss: String = read("katex-fonts", "css")
    static let mermaid: String = read("mermaid.min", "js")
}

private func escapeHTML(_ s: String) -> String {
    var out = ""
    out.reserveCapacity(s.count + 16)
    for ch in s {
        switch ch {
        case "<": out += "&lt;"
        case ">": out += "&gt;"
        case "&": out += "&amp;"
        default: out.append(ch)
        }
    }
    return out
}

private func buildMarkdownHTML(markdown: String, dark: Bool, hasMermaid: Bool = false) -> String {
    let textColor = dark ? "#ECEFF3" : "#1C2430"
    let subColor = dark ? "#9AA6B6" : "#63708A"
    let linkColor = dark ? "#7FD8CE" : "#146B63"
    let cardBg = dark ? "#232A36" : "#FFFFFF"
    let codeBg = dark ? "#1A2029" : "#F3F5F8"
    let border = dark ? "#333C4A" : "#E4E9F0"

    var html = ""
    html += "<!DOCTYPE html><html><head><meta charset='utf-8'>"
    html += "<meta name='viewport' content='width=device-width,initial-scale=1,maximum-scale=1'>"
    html += "<style>"
    html += ":root{color-scheme:\(dark ? "dark" : "light")}"
    html += "html,body{margin:0;padding:0;background:transparent;}"
    html += "body{font-family:-apple-system,BlinkMacSystemFont,'PingFang SC',sans-serif;color:\(textColor);font-size:15px;line-height:1.72;word-wrap:break-word;}"
    html += ".wrap{padding:2px 2px 6px;}"
    html += "h1,h2,h3,h4{line-height:1.35;margin:16px 0 8px;font-weight:700;}"
    html += "h1{font-size:21px;border-bottom:2px solid \(linkColor);padding-bottom:6px;}"
    html += "h2{font-size:18px;}h3{font-size:16px;}h4{font-size:15px;}"
    html += "p{margin:8px 0;}"
    html += "a{color:\(linkColor);text-decoration:none;}"
    html += "ul,ol{padding-left:20px;margin:8px 0;}li{margin:4px 0;}"
    html += "blockquote{margin:10px 0;padding:7px 12px;border-left:3px solid \(linkColor);background:\(codeBg);border-radius:0 8px 8px 0;color:\(subColor);}"
    html += "code{font-family:ui-monospace,'SF Mono',Menlo,monospace;background:\(codeBg);padding:1px 5px;border-radius:5px;font-size:0.9em;color:\(linkColor);}"
    html += "pre{background:\(codeBg);padding:12px;border-radius:12px;overflow-x:auto;border:1px solid \(border);}"
    html += "pre code{background:none;padding:0;color:\(textColor);}"
    html += "table{display:block;overflow-x:auto;border-collapse:collapse;width:100%;max-width:100%;margin:12px 0;font-size:13px;}"
    html += "th,td{border:1px solid \(border);padding:7px 9px;text-align:left;}"
    html += "th{background:\(codeBg);font-weight:700;}"
    html += "img{max-width:100%;height:auto;border-radius:10px;margin:8px 0;}"
    html += "hr{border:none;height:1px;background:\(border);margin:16px 0;}"
    html += ".katex-display{background:\(cardBg);border:1px solid \(border);border-radius:10px;padding:10px;margin:12px 0;overflow-x:auto;}"
    html += ".mermaid{background:\(cardBg);border:1px solid \(border);border-radius:12px;padding:12px 8px;margin:12px 0;overflow-x:auto;text-align:center;}"
    html += ".mermaid svg{max-width:100%;height:auto;}"
    html += "html{-webkit-text-size-adjust:100%;}"
    html += "</style>"
    if !MarkdownAssets.katexCss.isEmpty {
        html += "<style>\(MarkdownAssets.katexCss)</style>"
    }
    if !MarkdownAssets.katexFontsCss.isEmpty {
        html += "<style>\(MarkdownAssets.katexFontsCss)</style>"
    }
    html += "</head><body><div class='wrap' id='content'></div>"
    html += "<textarea id='src' style='display:none'>\(escapeHTML(markdown))</textarea>"
    if !MarkdownAssets.marked.isEmpty {
        html += "<script>\(MarkdownAssets.marked)</script>"
    }
    if !MarkdownAssets.katex.isEmpty {
        html += "<script>\(MarkdownAssets.katex)</script>"
    }
    if !MarkdownAssets.autoRender.isEmpty {
        html += "<script>\(MarkdownAssets.autoRender)</script>"
    }
    if hasMermaid && !MarkdownAssets.mermaid.isEmpty {
        html += "<script>\(MarkdownAssets.mermaid)</script>"
    }
    html += "<script>"
    html += "var md=document.getElementById('src').value;var el=document.getElementById('content');"
    html += "try{el.innerHTML=(window.marked&&marked.parse)?marked.parse(md):marked(md);}catch(e){el.textContent=md;}"
    html += "if(window.renderMathInElement){try{renderMathInElement(el,{delimiters:["
    html += "{left:'$$',right:'$$',display:true},"
    html += "{left:'\\\\[',right:'\\\\]',display:true},"
    html += "{left:'\\\\(',right:'\\\\)',display:false},"
    html += "{left:'$',right:'$',display:false}"
    html += "],throwOnError:false});}catch(e){}}"
    html += "function report(){try{var h=Math.max(document.documentElement.scrollHeight||0,document.body.scrollHeight||0,document.body.offsetHeight||0);if(window.webkit&&window.webkit.messageHandlers&&window.webkit.messageHandlers.neo){window.webkit.messageHandlers.neo.postMessage({h:h});}}catch(e){}}"
    if hasMermaid {
        html += "var mbs=el.querySelectorAll('pre code.language-mermaid,pre code.lang-mermaid');"
        html += "for(var mi=0;mi<mbs.length;mi++){var mc=mbs[mi];var mdv=document.createElement('div');mdv.className='mermaid';mdv.textContent=mc.textContent;var mp=mc.parentNode;if(mp&&mp.parentNode){mp.parentNode.replaceChild(mdv,mp);}else if(mp){mp.replaceWith(mdv);}}"
        html += "if(window.mermaid&&el.querySelector('.mermaid')){try{mermaid.initialize({startOnLoad:false,securityLevel:'loose',theme:\(dark ? "'dark'" : "'default'"),themeVariables:{fontSize:'13px'}});mermaid.run({querySelector:'#content .mermaid'}).then(function(){report();setTimeout(report,300);setTimeout(report,800);});}catch(e){}}"
    }
    html += "report();setTimeout(report,120);setTimeout(report,400);setTimeout(report,1000);"
    html += "try{if(window.ResizeObserver){new ResizeObserver(report).observe(document.body);}}catch(e){}"
    html += "</script></body></html>"
    return html
}

struct MarkdownWebView: UIViewRepresentable {
    let markdown: String
    let dark: Bool
    let onHeight: (CGFloat) -> Void

    func makeCoordinator() -> Coordinator {
        Coordinator(onHeight: onHeight)
    }

    func makeUIView(context: Context) -> WKWebView {
        let cfg = WKWebViewConfiguration()
        cfg.userContentController.add(context.coordinator, name: "neo")
        let web = WKWebView(frame: .zero, configuration: cfg)
        web.isOpaque = false
        web.backgroundColor = .clear
        web.scrollView.isScrollEnabled = false
        web.scrollView.backgroundColor = .clear
        web.isUserInteractionEnabled = false
        web.navigationDelegate = context.coordinator
        context.coordinator.webView = web
        context.coordinator.load(markdown: markdown, dark: dark)
        return web
    }

    func updateUIView(_ uiView: WKWebView, context: Context) {
        context.coordinator.onHeight = onHeight
        context.coordinator.load(markdown: markdown, dark: dark)
    }

    static func dismantleUIView(_ uiView: WKWebView, coordinator: Coordinator) {
        uiView.configuration.userContentController.removeScriptMessageHandler(forName: "neo")
    }

    final class Coordinator: NSObject, WKScriptMessageHandler, WKNavigationDelegate {
        var onHeight: (CGFloat) -> Void
        weak var webView: WKWebView?
        private var lastKey = ""

        init(onHeight: @escaping (CGFloat) -> Void) {
            self.onHeight = onHeight
        }

        func load(markdown: String, dark: Bool) {
            let key = "\(dark ? "D" : "L")-\(markdown)"
            if key == lastKey { return }
            lastKey = key
            let html = buildMarkdownHTML(markdown: markdown, dark: dark, hasMermaid: markdown.contains("```mermaid"))
            webView?.loadHTMLString(html, baseURL: nil)
        }

        func userContentController(_ userContentController: WKUserContentController, didReceive message: WKScriptMessage) {
            if let body = message.body as? [String: Any], let h = body["h"] as? Double {
                let height = CGFloat(h)
                if height > 0 { onHeight(height) }
            } else if let body = message.body as? [String: Any], let h = body["h"] as? NSNumber {
                let height = CGFloat(h.doubleValue)
                if height > 0 { onHeight(height) }
            }
        }
    }
}

struct MarkdownView: View {
    let markdown: String
    @Environment(\.colorScheme) private var scheme
    @State private var height: CGFloat = 60

    var body: some View {
        MarkdownWebView(markdown: markdown, dark: scheme == .dark) { h in
            if abs(h - height) > 1 {
                height = h
            }
        }
        .frame(height: max(height, 24))
    }
}
