package com.pockettrader.mt5terminal

import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.View
import android.webkit.ConsoleMessage
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : Activity() {
    private lateinit var web: WebView
    private lateinit var progress: ProgressBar
    private lateinit var status: TextView
    private lateinit var errorsButton: Button
    private val handler = Handler(Looper.getMainLooper())
    private val errors = mutableListOf<String>()
    private var pageLoading = false
    private val slowLoadNotice = Runnable {
        if (pageLoading) setStatus("Still loading Deriv terminal… Check your connection. The app will not refresh the page.")
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.WHITE)
        }
        val bar = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        bar.addView(TextView(this).apply {
            text = "MT5 TERMINAL"
            textSize = 16f
            setTextColor(Color.BLACK)
            setPadding(14, 14, 8, 14)
        }, LinearLayout.LayoutParams(0, -2, 1f))
        errorsButton = Button(this).apply {
            text = "ERRORS 0"
            setOnClickListener { showErrors() }
        }
        bar.addView(errorsButton)
        bar.addView(Button(this).apply {
            text = "BOT CONTROLS"
            setOnClickListener { startActivity(Intent(this@MainActivity, FloatBotSetupActivity::class.java)) }
        })
        bar.addView(Button(this).apply {
            text = "FLOAT"
            setOnClickListener { openFloating() }
        })
        root.addView(bar)

        progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            progress = 0
        }
        root.addView(progress, LinearLayout.LayoutParams(-1, 3))
        status = TextView(this).apply {
            text = "Connecting to Deriv MT5…"
            textSize = 12f
            setTextColor(Color.DKGRAY)
            setPadding(10, 4, 10, 4)
        }
        root.addView(status)

        web = WebView(this)
        web.setBackgroundColor(Color.WHITE)
        web.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            useWideViewPort = true
            loadWithOverviewMode = true
            setSupportZoom(true)
            builtInZoomControls = true
            displayZoomControls = false
            loadsImagesAutomatically = true
            cacheMode = android.webkit.WebSettings.LOAD_DEFAULT
        }
        CookieManager.getInstance().apply {
            setAcceptCookie(true)
            setAcceptThirdPartyCookies(web, true)
        }
        web.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView, newProgress: Int) {
                progress.progress = newProgress
                progress.visibility = if (newProgress >= 100) View.GONE else View.VISIBLE
                if (newProgress in 1..99) setStatus("Loading terminal… $newProgress%")
            }

            override fun onConsoleMessage(message: ConsoleMessage): Boolean {
                if (message.messageLevel() == ConsoleMessage.MessageLevel.ERROR) {
                    addError("JavaScript console", "${message.message()} (${message.sourceId()}:${message.lineNumber()})")
                }
                return true
            }
        }
        web.webViewClient = object : WebViewClient() {
            override fun onPageStarted(view: WebView, url: String, favicon: android.graphics.Bitmap?) {
                pageLoading = true
                progress.visibility = View.VISIBLE
                progress.progress = 0
                setStatus("Connecting to Deriv terminal…")
                handler.removeCallbacks(slowLoadNotice)
                handler.postDelayed(slowLoadNotice, 20000L)
            }

            override fun onPageFinished(view: WebView, url: String) {
                pageLoading = false
                handler.removeCallbacks(slowLoadNotice)
                progress.progress = 100
                progress.visibility = View.GONE
                setStatus("Terminal page loaded · waiting for live account and quote data")
                view.evaluateJavascript("""
                    (function(){
                      if(window.__mt5AppErrorHooks) return;
                      window.__mt5AppErrorHooks=true;
                      window.addEventListener('error',function(e){
                        try{console.error('[MT5_APP_JS_ERROR] '+String(e.message||'Script error')+' at '+String(e.filename||'')+':'+String(e.lineno||0));}catch(_){}
                      });
                      window.addEventListener('unhandledrejection',function(e){
                        try{console.error('[MT5_APP_PROMISE_ERROR] '+String(e.reason&&e.reason.stack||e.reason||'Unhandled promise rejection'));}catch(_){}
                      });
                    })();
                """.trimIndent(), null)
            }

            override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                if (request.isForMainFrame) {
                    pageLoading = false
                    handler.removeCallbacks(slowLoadNotice)
                    progress.visibility = View.GONE
                    setStatus("Page load failed · open ERRORS for details")
                    addError("WebView load", "Code ${error.errorCode}: ${error.description} · ${request.url}")
                }
            }

            override fun onReceivedHttpError(view: WebView, request: WebResourceRequest, response: WebResourceResponse) {
                if (request.isForMainFrame || response.statusCode >= 400) {
                    addError("HTTP", "${response.statusCode} ${response.reasonPhrase} · ${request.url}")
                    if (request.isForMainFrame) setStatus("Server returned HTTP ${response.statusCode} · open ERRORS for details")
                }
            }
        }
        root.addView(web, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
        web.loadUrl("https://mt5-demo-web.deriv.com/terminal/chart")
        TerminalUpdateChecker.check(this)
    }

    private fun setStatus(message: String) {
        if (::status.isInitialized) status.text = message
    }

    private fun addError(type: String, message: String) {
        val stamp = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())
        val line = "[$stamp] [$type] " + message.replace(Regex("\\s+"), " ").take(1200)
        synchronized(errors) {
            errors.add(line)
            while (errors.size > 300) errors.removeAt(0)
            val count = errors.size
            runOnUiThread { if (::errorsButton.isInitialized) errorsButton.text = "ERRORS $count" }
        }
    }

    private fun showErrors() {
        val snapshot = synchronized(errors) { errors.toList() }
        val body = TextView(this).apply {
            text = if (snapshot.isEmpty()) "No WebView or JavaScript errors captured yet. If Quotes still show zero values, copy this log after reproducing the issue." else snapshot.joinToString("\n\n")
            textSize = 12f
            setTextColor(Color.WHITE)
            setPadding(12, 12, 12, 12)
        }
        val scroll = ScrollView(this).apply {
            setBackgroundColor(Color.rgb(16, 24, 38))
            addView(body)
        }
        val dialog = AlertDialog.Builder(this)
            .setTitle("MT5 loading errors (${snapshot.size})")
            .setView(scroll)
            .setNegativeButton("Close", null)
            .setNeutralButton("Clear", null)
            .setPositiveButton("Copy All", null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val text = if (snapshot.isEmpty()) "No WebView or JavaScript errors captured." else snapshot.joinToString("\n")
                val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(ClipData.newPlainText("MT5 loading errors", text))
                dialog.getButton(AlertDialog.BUTTON_POSITIVE).text = "Copied"
            }
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener {
                synchronized(errors) { errors.clear() }
                errorsButton.text = "ERRORS 0"
                body.text = "No errors captured yet."
                dialog.setTitle("MT5 loading errors (0)")
            }
        }
        dialog.show()
    }

    private fun openFloating() {
        if (!Settings.canDrawOverlays(this)) {
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            return
        }
        startActivity(Intent(this, FloatBotSetupActivity::class.java))
    }

    @Deprecated("Deprecated in Android")
    override fun onBackPressed() {
        if (web.canGoBack()) web.goBack() else super.onBackPressed()
    }

    override fun onDestroy() {
        handler.removeCallbacks(slowLoadNotice)
        super.onDestroy()
    }
}
