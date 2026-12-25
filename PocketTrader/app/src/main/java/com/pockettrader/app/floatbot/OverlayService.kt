package com.pockettrader.app.floatbot

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.LinearLayout
import android.widget.TextView
import org.json.JSONObject

/**
 * Foreground service that shows a floating, draggable, resizable window containing the
 * Deriv MT5 demo web terminal. The page stays visible, so its scripts keep running while
 * you use other apps. A small script (assets/bot.js) handles login, "teach the buttons",
 * and the strategy loop.
 */
class OverlayService : Service() {

    companion object {
        const val ACTION_START = "com.example.floatbot.START"
        const val ACTION_STOP = "com.example.floatbot.STOP"
        private const val CHANNEL_ID = "floatbot"
        private const val NOTIF_ID = 1
        private const val TERMINAL_URL = "https://mt5-demo-web.deriv.com/terminal/chart"
        private val TEACH_ORDER = listOf("", "price", "buy", "sell", "close")
    }

    private val ui = Handler(Looper.getMainLooper())
    private lateinit var wm: WindowManager
    private lateinit var params: WindowManager.LayoutParams
    private lateinit var store: CredentialStore
    private lateinit var selPrefs: SharedPreferences
    private var root: LinearLayout? = null
    private var web: WebView? = null
    private lateinit var statusTv: TextView
    private lateinit var botBtn: TextView
    private lateinit var teachBtn: TextView
    private lateinit var focusBtn: TextView
    private var wakeLock: PowerManager.WakeLock? = null

    private var botRunning = false
    private var teachIdx = 0
    private var minimized = false
    private var savedW = 0
    private var savedH = 0
    private var focusable = false
    private var pendingLogin = true

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP || intent == null) {
            stopSelf()
            return START_NOT_STICKY
        }
        startInForeground()
        if (root == null) createWindow()
        return START_NOT_STICKY
    }

    private fun startInForeground() {
        val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "FloatBot running", NotificationManager.IMPORTANCE_LOW)
            )
        }
        val stopIntent = PendingIntent.getService(
            this, 0,
            Intent(this, OverlayService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val notif = Notification.Builder(this, CHANNEL_ID)
            .setContentTitle("FloatBot is running")
            .setContentText("Floating terminal window is open")
            .setSmallIcon(android.R.drawable.ic_menu_info_details)
            .setOngoing(true)
            .addAction(Notification.Action.Builder(android.R.drawable.ic_delete, "Stop", stopIntent).build())
            .build()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIF_ID, notif)
        }
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "floatbot:run").apply { acquire() }
    }

    @SuppressLint("SetJavaScriptEnabled", "ClickableViewAccessibility")
    private fun createWindow() {
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        store = CredentialStore(this)
        selPrefs = getSharedPreferences("selectors", MODE_PRIVATE)
        val dm = resources.displayMetrics

        params = WindowManager.LayoutParams(
            (dm.widthPixels * 0.94).toInt(), dp(440),
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = (dm.widthPixels * 0.03).toInt()
            y = dp(70)
            softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_PAN
        }

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#E6101826"))
            setPadding(dp(4), dp(4), dp(4), dp(4))
        }

        // ---- row 1: drag handle, minimise, close ----
        val row1 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val title = TextView(this).apply {
            text = "≡  FloatBot  (drag here)"
            setTextColor(Color.WHITE)
            textSize = 14f
            setPadding(dp(8), dp(8), dp(8), dp(8))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        title.setOnTouchListener(object : View.OnTouchListener {
            var sx = 0; var sy = 0; var tx = 0f; var ty = 0f
            override fun onTouch(v: View, e: MotionEvent): Boolean {
                when (e.action) {
                    MotionEvent.ACTION_DOWN -> { sx = params.x; sy = params.y; tx = e.rawX; ty = e.rawY }
                    MotionEvent.ACTION_MOVE -> {
                        params.x = sx + (e.rawX - tx).toInt()
                        params.y = sy + (e.rawY - ty).toInt()
                        wm.updateViewLayout(container, params)
                    }
                }
                return true
            }
        })
        row1.addView(title)
        row1.addView(smallBtn("—") { toggleMinimize(container) })
        row1.addView(smallBtn("✕") { stopSelf() })
        container.addView(row1)

        // ---- row 2: bot controls ----
        val row2 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        botBtn = smallBtn("▶ Start") { toggleBot() }
        teachBtn = smallBtn("Teach: –") { cycleTeach() }
        focusBtn = smallBtn("⌨ off") { toggleFocusable(container) }
        val loginBtn = smallBtn("Login") { doLogin() }
        listOf(botBtn, teachBtn, focusBtn, loginBtn).forEach { row2.addView(it) }
        container.addView(row2)

        statusTv = TextView(this).apply {
            text = "Loading terminal…"
            setTextColor(Color.parseColor("#F2B134"))
            textSize = 12f
            setPadding(dp(8), dp(2), dp(8), dp(4))
        }
        container.addView(statusTv)

        // ---- web view ----
        val w = WebView(this)
        web = w
        w.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            useWideViewPort = true
            loadWithOverviewMode = true
            setSupportZoom(true)
            builtInZoomControls = true
            displayZoomControls = false
        }
        CookieManager.getInstance().apply {
            setAcceptCookie(true)
            setAcceptThirdPartyCookies(w, true)
        }
        w.addJavascriptInterface(Bridge(), "FloatBot")
        w.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView, url: String) {
                injectBotScript(view)
                if (pendingLogin) {
                    pendingLogin = false
                    doLogin()
                }
            }
        }
        w.layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
        )
        container.addView(w)

        // ---- resize handle ----
        val handle = TextView(this).apply {
            text = "◢  resize"
            setTextColor(Color.LTGRAY)
            textSize = 12f
            gravity = Gravity.END
            setPadding(dp(8), dp(6), dp(8), dp(2))
        }
        handle.setOnTouchListener(object : View.OnTouchListener {
            var sw = 0; var sh = 0; var tx = 0f; var ty = 0f
            override fun onTouch(v: View, e: MotionEvent): Boolean {
                when (e.action) {
                    MotionEvent.ACTION_DOWN -> { sw = params.width; sh = params.height; tx = e.rawX; ty = e.rawY }
                    MotionEvent.ACTION_MOVE -> {
                        params.width = (sw + (e.rawX - tx).toInt()).coerceAtLeast(dp(220))
                        params.height = (sh + (e.rawY - ty).toInt()).coerceAtLeast(dp(180))
                        wm.updateViewLayout(container, params)
                    }
                }
                return true
            }
        })
        container.addView(handle)

        root = container
        wm.addView(container, params)
        w.loadUrl(TERMINAL_URL)
    }

    // ---------- controls ----------
    private fun toggleBot() {
        botRunning = !botRunning
        botBtn.text = if (botRunning) "■ Stop" else "▶ Start"
        js(if (botRunning) "window.__fb && window.__fb.start()" else "window.__fb && window.__fb.stop()")
    }

    private fun cycleTeach() {
        teachIdx = (teachIdx + 1) % TEACH_ORDER.size
        val name = TEACH_ORDER[teachIdx]
        teachBtn.text = if (name.isEmpty()) "Teach: –" else "Teach: $name"
        if (name.isNotEmpty()) setStatus("Now tap the '$name' element in the terminal")
        js("window.__fb && window.__fb.teach(${JSONObject.quote(name)})")
    }

    private fun toggleFocusable(container: View) {
        focusable = !focusable
        params.flags = if (focusable) {
            params.flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE.inv()
        } else {
            params.flags or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
        }
        focusBtn.text = if (focusable) "⌨ on" else "⌨ off"
        wm.updateViewLayout(container, params)
        if (focusable) setStatus("Keyboard on. Other apps can't type until you turn it off.")
    }

    private fun toggleMinimize(container: View) {
        if (!minimized) {
            savedW = params.width
            savedH = params.height
            params.width = dp(260)
            params.height = dp(170)
        } else {
            params.width = savedW
            params.height = savedH
        }
        minimized = !minimized
        wm.updateViewLayout(container, params)
    }

    private fun doLogin() {
        if (!store.hasCredentials()) {
            setStatus("No saved credentials. Open the app and save them.")
            return
        }
        val call = "window.__fb && window.__fb.autologin(" +
            "${JSONObject.quote(store.login())}," +
            "${JSONObject.quote(store.password())}," +
            "${JSONObject.quote(store.server())})"
        js(call)
        setStatus("Logging in…")
    }

    private fun injectBotScript(view: WebView) {
        val script = assets.open("bot.js").bufferedReader().use { it.readText() }
        view.evaluateJavascript(script, null)
    }

    private fun js(code: String) {
        web?.evaluateJavascript(code, null)
    }

    private fun setStatus(msg: String) {
        ui.post { if (::statusTv.isInitialized) statusTv.text = msg }
    }

    // ---------- bridge used by bot.js ----------
    inner class Bridge {
        @JavascriptInterface
        fun getSelectors(): String {
            val o = JSONObject()
            for ((k, v) in selPrefs.all) o.put(k, v.toString())
            return o.toString()
        }

        @JavascriptInterface
        fun saveSelector(name: String, selector: String) {
            selPrefs.edit().putString(name, selector).apply()
        }

        @JavascriptInterface
        fun status(msg: String) = setStatus(msg)

        @JavascriptInterface
        fun teachDone() {
            ui.post {
                teachIdx = 0
                teachBtn.text = "Teach: –"
            }
        }
    }

    // ---------- helpers ----------
    private fun smallBtn(label: String, onClick: () -> Unit): TextView = TextView(this).apply {
        text = label
        setTextColor(Color.WHITE)
        textSize = 13f
        setBackgroundColor(Color.parseColor("#2C3D57"))
        gravity = Gravity.CENTER
        setPadding(dp(10), dp(8), dp(10), dp(8))
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { setMargins(dp(2), dp(2), dp(2), dp(2)) }
        setOnClickListener { onClick() }
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    override fun onDestroy() {
        try { root?.let { wm.removeView(it) } } catch (_: Exception) {}
        web?.destroy()
        web = null
        root = null
        wakeLock?.let { if (it.isHeld) it.release() }
        super.onDestroy()
    }
}
