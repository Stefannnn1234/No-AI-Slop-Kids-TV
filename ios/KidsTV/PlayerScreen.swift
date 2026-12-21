import SwiftUI
import WebKit

final class PlayerController: ObservableObject {
    weak var web: WKWebView?
    @Published var failed = false
    func js(_ s: String) { web?.evaluateJavaScript(s, completionHandler: nil) }
}

struct PlayerScreen: View {
    @Environment(\.dismiss) private var dismiss
    @StateObject private var ctl = PlayerController()
    let ids: [String]
    @State private var paused = false
    @State private var showControls = true

    var body: some View {
        ZStack {
            Color.black.ignoresSafeArea()
            YouTubePlayer(ids: ids, ctl: ctl).ignoresSafeArea()

            // Swallows every touch so a child can't reach YouTube's own buttons.
            Color.black.opacity(0.001).ignoresSafeArea()
                .onTapGesture { withAnimation { showControls.toggle() } }

            if showControls {
                VStack {
                    HStack {
                        GlassButton(systemImage: "chevron.backward", title: nil) { dismiss() }
                        Spacer()
                    }
                    Spacer()
                    GlassGroup(spacing: 20) {
                        HStack(spacing: 18) {
                            GlassButton(systemImage: "backward.fill", title: nil) { ctl.js("pv()") }
                            GlassButton(systemImage: paused ? "play.fill" : "pause.fill", title: nil) {
                                ctl.js("toggle()"); paused.toggle()
                            }
                            GlassButton(systemImage: "forward.fill", title: nil) { ctl.js("nx()") }
                        }
                    }
                }
                .padding(24)
                .transition(.opacity)
            }
        }
        .statusBarHidden(true)
        .onChange(of: ctl.failed) { _, f in if f { dismiss() } }
        .task {
            try? await Task.sleep(nanoseconds: 4_000_000_000)
            withAnimation { showControls = false }
        }
    }
}

struct YouTubePlayer: UIViewRepresentable {
    let ids: [String]
    let ctl: PlayerController

    func makeCoordinator() -> Coord { Coord(ctl) }

    final class Coord: NSObject, WKScriptMessageHandler, WKNavigationDelegate {
        let ctl: PlayerController
        init(_ c: PlayerController) { ctl = c }
        func userContentController(_ u: WKUserContentController, didReceive m: WKScriptMessage) {
            DispatchQueue.main.async { self.ctl.failed = true }
        }
        func webView(_ w: WKWebView, decidePolicyFor a: WKNavigationAction,
                     decisionHandler: @escaping (WKNavigationActionPolicy) -> Void) {
            // Only the first page load; the child can never navigate away.
            decisionHandler(a.navigationType == .other ? .allow : .cancel)
        }
    }

    func makeUIView(context: Context) -> WKWebView {
        let cfg = WKWebViewConfiguration()
        cfg.allowsInlineMediaPlayback = true
        cfg.mediaTypesRequiringUserActionForPlayback = []
        cfg.userContentController.add(context.coordinator, name: "kids")
        let w = WKWebView(frame: .zero, configuration: cfg)
        w.isOpaque = false
        w.backgroundColor = .black
        w.scrollView.isScrollEnabled = false
        w.navigationDelegate = context.coordinator
        w.isUserInteractionEnabled = false
        ctl.web = w
        let first = ids.first ?? ""
        let rest = ids.dropFirst().joined(separator: ",")
        let html = Self.page.replacingOccurrences(of: "__VID__", with: first)
            .replacingOccurrences(of: "__REST__", with: rest)
        w.loadHTMLString(html, baseURL: URL(string: "https://www.youtube.com"))
        return w
    }

    func updateUIView(_ uiView: WKWebView, context: Context) {}

    static let page = """
    <!DOCTYPE html><html><head><meta name='viewport' content='width=device-width,initial-scale=1'>
    <style>html,body{margin:0;height:100%;background:#000;overflow:hidden}
    #p{position:absolute;left:0;top:0;width:100%;height:100%;border:0}</style></head>
    <body><div id='p'></div><script>
    var player=null,errs=0,stuck=0;
    var tag=document.createElement('script');tag.src='https://www.youtube.com/iframe_api';document.head.appendChild(tag);
    function fail(){try{window.webkit.messageHandlers.kids.postMessage('failed');}catch(x){}}
    function onYouTubeIframeAPIReady(){
     player=new YT.Player('p',{width:'100%',height:'100%',videoId:'__VID__',
      playerVars:{playlist:'__REST__',autoplay:1,controls:0,disablekb:1,fs:0,rel:0,
       modestbranding:1,iv_load_policy:3,playsinline:1,loop:1,origin:'https://www.youtube.com'},
      events:{
       onReady:function(e){try{e.target.playVideo();}catch(x){}},
       onStateChange:function(e){if(e.data===1){errs=0;stuck=0;}},
       onError:function(e){errs++;if(errs>=6){fail();}else{try{player.nextVideo();}catch(x){}}}
      }});
    }
    function toggle(){try{var s=player.getPlayerState();if(s===1||s===3){player.pauseVideo();}else{player.playVideo();}}catch(x){}}
    function nx(){try{player.nextVideo();}catch(x){}}
    function pv(){try{player.previousVideo();}catch(x){}}
    setInterval(function(){
     if(!player||!player.getPlayerState){stuck++;}
     else{var s=player.getPlayerState();if(s===-1||s===5||s===0){stuck++;}else{stuck=0;}}
     if(stuck>=5){fail();}
    },10000);
    </script></body></html>
    """
}
