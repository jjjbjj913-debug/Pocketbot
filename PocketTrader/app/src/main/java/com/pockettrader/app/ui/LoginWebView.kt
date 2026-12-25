package com.pockettrader.app.ui

import android.annotation.SuppressLint
import android.os.Handler
import android.os.Looper
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.pockettrader.app.protocol.SessionInfo
import com.pockettrader.app.protocol.SsidParser

/**
 * Wraps window.WebSocket before the page's own scripts run, and reports the
 * 42["auth",{"session":..,"isDemo":..}] frame the platform sends, plus the socket URL.
 * The password never passes through the app: it is typed into pocketoption.com itself.
 */
private const val HOOK_JS = """
(function(){
  if (window.__ptHooked) return; window.__ptHooked = true;
  var Orig = window.WebSocket; if (!Orig) return;
  function Wrapped(url, protocols) {
    var ws = (protocols !== undefined) ? new Orig(url, protocols) : new Orig(url);
    var origSend = ws.send;
    ws.send = function(data) {
      try {
        if (typeof data === 'string' && data.indexOf('42["auth"') === 0 && window.PTBridge) {
          window.PTBridge.onAuth(data, String(url));
        }
      } catch (e) {}
      return origSend.apply(ws, arguments);
    };
    return ws;
  }
  Wrapped.prototype = Orig.prototype;
  Wrapped.CONNECTING = 0; Wrapped.OPEN = 1; Wrapped.CLOSING = 2; Wrapped.CLOSED = 3;
  window.WebSocket = Wrapped;
})();
"""

private const val LOGIN_URL = "https://pocketoption.com/en/login/"
private const val DEMO_URL = "https://pocketoption.com/en/cabinet/demo-quick-high-low/"
private const val REAL_URL = "https://pocketoption.com/en/cabinet/quick-high-low/"
private const val MT5_URL = "https://mt5-demo-web.deriv.com/terminal/chart"


private const val MT5_INSPECT_JS = """
(function(){
  if (window.__ptMt5Inspect) return; window.__ptMt5Inspect = true;
  function report(){
    try {
      var text = (document.body && document.body.innerText) ? document.body.innerText : "";
      if (window.PTBridge && window.PTBridge.onMt5Text) {
        window.PTBridge.onMt5Text(text.slice(0, 6000));
      }
    } catch(e) {}
  }
  report();
  window.__ptMt5InspectTimer = setInterval(report, 2000);
})();
"""

@SuppressLint("SetJavaScriptEnabled", "JavascriptInterface")
@Composable
fun LoginWebViewScreen(
    onCaptured: (SessionInfo) -> Unit,
    onClose: () -> Unit,
    isMt5: Boolean,
    onPlatformChange: (PlatformMode) -> Unit
) {
    var demoOk by remember { mutableStateOf(false) }
    var realOk by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("Sign in below. Then open Demo and/or Real so the app can capture each session.") }
    var mt5Text by remember { mutableStateOf("") }
    var webView by remember { mutableStateOf<WebView?>(null) }
    val main = remember { Handler(Looper.getMainLooper()) }

    LaunchedEffect(isMt5) {
        webView?.loadUrl(if (isMt5) MT5_URL else LOGIN_URL)
        status = if (isMt5) "Deriv MT5 terminal. Sign in using the terminal's own login."
            else "Sign in below. Then open Demo and/or Real so the app can capture each session."
    }

    Column(Modifier.fillMaxSize()) {
        Column(Modifier.padding(8.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { onPlatformChange(PlatformMode.POCKET_OPTION) }, enabled = isMt5) { Text("Pocket Option") }
                OutlinedButton(onClick = { onPlatformChange(PlatformMode.MT5) }, enabled = !isMt5) { Text("MT5") }
            }
            Text(status)
            if (isMt5) {
                Text(if (mt5Text.isBlank()) "MT5 inspection: waiting for readable terminal text…" else "MT5 inspection: ${mt5Text.length} readable characters detected", fontSize = 11.sp)
                if (mt5Text.isNotBlank()) Text(mt5Text.lines().take(5).joinToString(" · ").take(500), fontSize = 10.sp)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AssistChip(onClick = {}, label = { Text(if (demoOk) "Demo captured ✓" else "Demo: not yet") })
                AssistChip(onClick = {}, label = { Text(if (realOk) "Real captured ✓" else "Real: not yet") })
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { webView?.loadUrl(if (isMt5) MT5_URL else DEMO_URL) }) { Text("Open Demo") }
                OutlinedButton(onClick = { webView?.loadUrl(if (isMt5) MT5_URL else REAL_URL) }) { Text("Open Real") }
                Button(onClick = onClose) { Text("Done") }
            }
        }
        AndroidView(modifier = Modifier.fillMaxSize(), factory = { ctx ->
            WebView(ctx).apply {
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.databaseEnabled = true
                // Look like normal mobile Chrome (some sign-in providers refuse "; wv").
                settings.userAgentString = settings.userAgentString.replace("; wv", "")
                CookieManager.getInstance().setAcceptCookie(true)
                CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                val ua = settings.userAgentString
                addJavascriptInterface(object {
                    @JavascriptInterface
                    fun onMt5Text(text: String) {
                        main.post { mt5Text = text }
                    }
                    @JavascriptInterface
                    fun onAuth(frame: String, url: String) {
                        if (!SsidParser.looksLikeUsableAuth(frame)) return
                        val info = try { SsidParser.parse(frame, url, ua) } catch (e: Exception) { return }
                        main.post {
                            onCaptured(info)
                            if (info.isDemo) demoOk = true else realOk = true
                            status = "Captured ${info.describe()}. " + if (!demoOk || !realOk) "Open the other account too if you want both." else "Both captured, tap Done."
                        }
                    }
                }, "PTBridge")
                val docStart = WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)
                if (docStart) {
                    WebViewCompat.addDocumentStartJavaScript(this, HOOK_JS, setOf("*"))
                }
                webViewClient = object : WebViewClient() {
                    override fun onPageStarted(view: WebView, url: String?, favicon: android.graphics.Bitmap?) {
                        // Fallback for old WebView versions: inject as early as possible.
                        if (!docStart) view.evaluateJavascript(HOOK_JS, null)
                        mt5Text = ""
                    }
                    override fun onPageFinished(view: WebView, url: String?) {
                        if (isMt5) view.evaluateJavascript(MT5_INSPECT_JS, null)
                    }
                    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) = false
                }
                if (!docStart) status = "Old Android System WebView: capture may miss the session. Update WebView or use Paste."
                loadUrl(if (isMt5) MT5_URL else LOGIN_URL)
                webView = this
            }
        })
    }
}
