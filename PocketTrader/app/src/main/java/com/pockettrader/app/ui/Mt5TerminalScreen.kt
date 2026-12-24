package com.pockettrader.app.ui

import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowForward
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import android.widget.Toast

private const val DERIV_HUB_URL = "https://home.deriv.com/"

/**
 * Embedded Deriv Trader's Hub / MT5 web access.
 * Credentials are entered directly on Deriv pages and are not read by PocketTrader.
 * This is a browser wrapper only; Deriv's web terminal does not run MT5 Expert Advisors.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun Mt5TerminalScreen() {
    val context = LocalContext.current
    var webView by remember { mutableStateOf<WebView?>(null) }
    var pageTitle by remember { mutableStateOf("Deriv Trader's Hub") }
    var pageUrl by remember { mutableStateOf(DERIV_HUB_URL) }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("DERIV MT5 WEB ACCESS", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            Text("Sign in to Deriv, open your MT5 account from Trader's Hub, then enter your MT5 login details on Deriv's own terminal.", style = MaterialTheme.typography.bodySmall)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedButton(onClick = { if (webView?.canGoBack() == true) webView?.goBack() }, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Default.ArrowBack, contentDescription = "Back")
                }
                OutlinedButton(onClick = { if (webView?.canGoForward() == true) webView?.goForward() }, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Default.ArrowForward, contentDescription = "Forward")
                }
                OutlinedButton(onClick = { webView?.reload() }, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Default.Refresh, contentDescription = "Reload")
                }
                Button(onClick = {
                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(pageUrl))) }
                        .onFailure { Toast.makeText(context, "Could not open browser", Toast.LENGTH_SHORT).show() }
                }, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Default.OpenInBrowser, contentDescription = "Open in browser")
                }
            }
            Text(pageTitle, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.secondary)
        }

        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                WebView(ctx).apply {
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.databaseEnabled = true
                    settings.loadsImagesAutomatically = true
                    settings.javaScriptCanOpenWindowsAutomatically = true
                    settings.setSupportMultipleWindows(false)
                    settings.userAgentString = settings.userAgentString.replace("; wv", "")
                    CookieManager.getInstance().setAcceptCookie(true)
                    CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                    webChromeClient = object : WebChromeClient() {
                        override fun onReceivedTitle(view: WebView?, title: String?) {
                            if (!title.isNullOrBlank()) pageTitle = title.take(90)
                        }
                    }
                    webViewClient = object : WebViewClient() {
                        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean = false
                        override fun onPageFinished(view: WebView, url: String) {
                            pageUrl = url
                            pageTitle = view.title?.take(90) ?: "Deriv MT5 Web"
                        }
                    }
                    loadUrl(DERIV_HUB_URL)
                    webView = this
                }
            }
        )
    }

    DisposableEffect(Unit) {
        onDispose {
            webView?.stopLoading()
            webView?.destroy()
            webView = null
        }
    }
}
