package com.pockettrader.mt5terminal

import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.os.IBinder
import android.view.Gravity
import android.view.WindowManager
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

class FloatingTerminalService : Service() {
    private var window: LinearLayout? = null
    private var web: WebView? = null
    private lateinit var manager: WindowManager
    override fun onBind(intent: Intent?): IBinder? = null
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (window != null) return START_NOT_STICKY
        manager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val panel = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(0xFF101820.toInt()); setPadding(4,4,4,4) }
        val bar = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        bar.addView(TextView(this).apply { text = "MT5 FLOATING TERMINAL"; setTextColor(-1); setPadding(8,12,8,12) }, LinearLayout.LayoutParams(0,-2,1f))
        bar.addView(Button(this).apply { text = "CLOSE"; setOnClickListener { stopSelf() } })
        panel.addView(bar)
        val view = WebView(this)
        web = view
        view.settings.javaScriptEnabled = true
        view.settings.domStorageEnabled = true
        view.settings.useWideViewPort = true
        view.settings.loadWithOverviewMode = true
        view.webChromeClient = WebChromeClient()
        view.webViewClient = WebViewClient()
        panel.addView(view, LinearLayout.LayoutParams(-1,0,1f))
        val p = WindowManager.LayoutParams((resources.displayMetrics.widthPixels * .94f).toInt(), (resources.displayMetrics.heightPixels * .72f).toInt(), WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN, PixelFormat.TRANSLUCENT)
        p.gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
        p.y = 70
        manager.addView(panel,p)
        window = panel
        view.loadUrl("https://mt5-demo-web.deriv.com/terminal/chart")
        return START_NOT_STICKY
    }
    override fun onDestroy() {
        try { window?.let { manager.removeView(it) } } catch (_: Exception) {}
        web?.destroy(); web = null; window = null
        super.onDestroy()
    }
}
