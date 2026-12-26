package com.pockettrader.mt5terminal

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.Bitmap
import android.graphics.Canvas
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
import android.webkit.WebChromeClient
import android.webkit.ConsoleMessage
import android.webkit.WebResourceRequest
import android.webkit.WebResourceError
import android.webkit.WebResourceResponse
import android.app.AlertDialog
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.ScrollView
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import org.json.JSONObject

/**
 * Foreground service that keeps the Deriv MT5 demo terminal in a floating WebView.
 * The bot script discovers supported terminal controls after the user presses Start.
 */
class OverlayService : Service() {

    companion object {
        const val ACTION_START = "com.example.floatbot.START"
        const val ACTION_STOP = "com.example.floatbot.STOP"
        private const val CHANNEL_ID = "floatbot"
        private const val NOTIF_ID = 1
        private const val TERMINAL_URL = "https://mt5-demo-web.deriv.com/terminal/chart"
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
    private lateinit var focusBtn: TextView
    private lateinit var errorBtn: TextView
    private val errorLog = java.util.Collections.synchronizedList(mutableListOf<String>())
    private var wakeLock: PowerManager.WakeLock? = null

    private var botRunning = false
    private var minimized = false
    private var savedW = 0
    private var savedH = 0
    private var focusable = false
    private var pendingLogin = true
    private var ocrRecognizer: TextRecognizer? = null
    private var ocrBusy = false
    private val ocrRunnable = object : Runnable {
        override fun run() {
            if (!botRunning) return
            requestOcrPriceIfNeeded()
            // OCR is expensive; only use it as a throttled fallback when JS has no fresh quote.
            ui.postDelayed(this, 6000L)
        }
    }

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

        val row1 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val title = TextView(this).apply {
            text = "≡  FloatBot  (drag here)"
            setTextColor(Color.WHITE)
            textSize = 14f
            setPadding(dp(8), dp(8), dp(8), dp(8))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        title.setOnTouchListener(object : View.OnTouchListener {
            var sx = 0
            var sy = 0
            var tx = 0f
            var ty = 0f
            override fun onTouch(v: View, e: MotionEvent): Boolean {
                when (e.action) {
                    MotionEvent.ACTION_DOWN -> {
                        sx = params.x; sy = params.y; tx = e.rawX; ty = e.rawY
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val maxX = (dm.widthPixels - params.width).coerceAtLeast(0)
                        val maxY = (dm.heightPixels - dp(56)).coerceAtLeast(0)
                        params.x = (sx + (e.rawX - tx).toInt()).coerceIn(0, maxX)
                        params.y = (sy + (e.rawY - ty).toInt()).coerceIn(0, maxY)
                        wm.updateViewLayout(container, params)
                    }
                }
                return true
            }
        })
        row1.addView(title)
        row1.addView(smallBtn("—") { toggleMinimize(container) })
        row1.addView(smallBtn("✕") { closeAnimated(container) })
        container.addView(row1)

        val row2 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        botBtn = smallBtn("▶ Start") { toggleBot() }
        focusBtn = smallBtn("⌨ off") { toggleFocusable(container) }
        val loginBtn = smallBtn("Login") { doLogin() }
        errorBtn = smallBtn("Errors 0") { showErrorLog() }
        listOf(botBtn, focusBtn, loginBtn, errorBtn).forEach { row2.addView(it) }
        container.addView(row2)

        statusTv = TextView(this).apply {
            text = "Loading terminal…"
            setTextColor(Color.parseColor("#F2B134"))
            textSize = 12f
            setPadding(dp(8), dp(2), dp(8), dp(4))
        }
        container.addView(statusTv)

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
            loadsImagesAutomatically = true
            cacheMode = WebSettings.LOAD_DEFAULT
        }
        w.setBackgroundColor(Color.BLACK)
        CookieManager.getInstance().apply {
            setAcceptCookie(true)
            setAcceptThirdPartyCookies(w, true)
        }
        w.addJavascriptInterface(Bridge(), "FloatBot")
        // Install the WebSocket observer before the terminal's own scripts run.
        // It only mirrors incoming text frames into a short in-memory queue; it
        // does not modify, delay, or send anything on the MT5 connection.
        if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            try {
                val tap = assets.open("market_tap.js").bufferedReader().use { it.readText() }
                WebViewCompat.addDocumentStartJavaScript(
                    w, tap, setOf("https://mt5-demo-web.deriv.com")
                )
            } catch (e: Exception) {
                setStatus("Market feed observer unavailable: " + (e.message ?: "setup error"))
            }
        } else {
            setStatus("This Android WebView does not support early market-feed observation.")
        }
        w.webChromeClient = object : WebChromeClient() {
            override fun onConsoleMessage(message: ConsoleMessage): Boolean {
                if (message.messageLevel() == ConsoleMessage.MessageLevel.ERROR) {
                    addError("JS console", message.message() + " (" + message.sourceId() + ":" + message.lineNumber() + ")")
                }
                return true
            }
        }
        w.webViewClient = object : WebViewClient() {
            override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                if (request.isForMainFrame) addError("WebView", "Load error " + error.errorCode + ": " + error.description)
            }
            override fun onReceivedHttpError(view: WebView, request: WebResourceRequest, response: WebResourceResponse) {
                if (request.isForMainFrame || response.statusCode >= 400) {
                    addError("HTTP", response.statusCode.toString() + " " + response.reasonPhrase + " · " + request.url)
                }
            }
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

        val handle = TextView(this).apply {
            text = "◢  resize"
            setTextColor(Color.LTGRAY)
            textSize = 12f
            gravity = Gravity.END
            setPadding(dp(8), dp(6), dp(8), dp(2))
        }
        handle.setOnTouchListener(object : View.OnTouchListener {
            var sw = 0
            var sh = 0
            var tx = 0f
            var ty = 0f
            override fun onTouch(v: View, e: MotionEvent): Boolean {
                when (e.action) {
                    MotionEvent.ACTION_DOWN -> {
                        sw = params.width; sh = params.height; tx = e.rawX; ty = e.rawY
                    }
                    MotionEvent.ACTION_MOVE -> {
                        params.width = (sw + (e.rawX - tx).toInt()).coerceIn(dp(220), dm.widthPixels)
                        params.height = (sh + (e.rawY - ty).toInt()).coerceIn(dp(180), (dm.heightPixels - dp(56)).coerceAtLeast(dp(180)))
                        params.x = params.x.coerceIn(0, (dm.widthPixels - params.width).coerceAtLeast(0))
                        params.y = params.y.coerceIn(0, (dm.heightPixels - dp(56)).coerceAtLeast(0))
                        wm.updateViewLayout(container, params)
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        container.animate().scaleX(1.015f).scaleY(1.015f).setDuration(75L)
                            .withEndAction {
                                container.animate().scaleX(1f).scaleY(1f).setDuration(100L).start()
                            }.start()
                    }
                }
                return true
            }
        })
        container.addView(handle)

        root = container
        container.alpha = 0f
        container.scaleX = 0.94f
        container.scaleY = 0.94f
        wm.addView(container, params)
        container.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(220L).start()
        w.loadUrl(TERMINAL_URL)
    }

    private fun toggleBot() {
        botRunning = !botRunning
        botBtn.text = if (botRunning) "■ Stop" else "▶ Start"
        if (botRunning) {
            if (ocrRecognizer == null) ocrRecognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
            ui.removeCallbacks(ocrRunnable)
            ui.post(ocrRunnable)
        } else {
            ui.removeCallbacks(ocrRunnable)
        }
        js(if (botRunning) "window.__fb && window.__fb.start()" else "window.__fb && window.__fb.stop()")
    }

    private fun requestOcrPriceIfNeeded() {
        val view = web ?: return
        if (!view.isShown || view.width < 100 || view.height < 100) return
        view.evaluateJavascript(
            "window.__fb && window.__fb.needsOcrPrice && window.__fb.needsOcrPrice()"
        ) { result ->
            if (result == "true" && botRunning) captureChartPrice()
        }
    }

    // MT5 can draw the live quote inside its chart canvas, where DOM text scanning
    // cannot see it. OCR the rendered WebView and select the numeric label sitting
    // on the red live-price badge rather than static axis ticks.
    private fun captureChartPrice() {
        val view = web ?: return
        if (ocrBusy || !view.isShown || view.width < 100 || view.height < 100) return
        // The live-price badge is on the chart's right edge. Capture only that
        // region instead of rasterizing the entire WebView for every OCR fallback.
        val cropLeft = (view.width * 0.58f).toInt().coerceIn(0, view.width - 1)
        val cropTop = (view.height * 0.20f).toInt().coerceIn(0, view.height - 1)
        val bitmap = try {
            Bitmap.createBitmap(view.width - cropLeft, view.height - cropTop, Bitmap.Config.ARGB_8888).also {
                val canvas = Canvas(it)
                canvas.translate(-cropLeft.toFloat(), -cropTop.toFloat())
                view.draw(canvas)
            }
        } catch (_: Exception) { return }
        ocrBusy = true
        val recognizer = ocrRecognizer ?: TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS).also {
            ocrRecognizer = it
        }
        recognizer.process(InputImage.fromBitmap(bitmap, 0))
            .addOnSuccessListener { result ->
                var best: Pair<String, Int>? = null
                var fallback: Pair<String, Int>? = null
                for (block in result.textBlocks) {
                    for (line in block.lines) {
                        for (element in line.elements) {
                            val number = element.text.replace(",", "").trim()
                            if (!Regex("""^\d{1,8}\.\d{1,8}$""").matches(number)) continue
                            // Ignore zero/quote placeholders and numbers in the upper
                            // trade-ticket strip (SELL/BUY buttons commonly show 0.000).
                            val numericPrice = number.toDoubleOrNull() ?: continue
                            if (!numericPrice.isFinite() || numericPrice <= 0.0) continue
                            val rect = element.boundingBox ?: continue
                            if (rect.centerX() < bitmap.width * 0.20f) continue
                            if (rect.centerY() < bitmap.height * 0.25f) continue
                            // Expand around the digits so the red live-price badge is
                            // included even when OCR returns a tight text bounding box.
                            if (rect.width() < 18 || rect.height() < 8) continue
                            val x1 = (rect.left - 34).coerceAtLeast(0)
                            val x2 = (rect.right + 34).coerceAtMost(bitmap.width)
                            val y1 = (rect.top - 16).coerceAtLeast(0)
                            val y2 = (rect.bottom + 16).coerceAtMost(bitmap.height)
                            var redPixels = 0
                            var samples = 0
                            for (y in y1 until y2 step 2) {
                                for (x in x1 until x2 step 2) {
                                    val pixel = bitmap.getPixel(x, y)
                                    val red = Color.red(pixel)
                                    val green = Color.green(pixel)
                                    val blue = Color.blue(pixel)
                                    if (red > 145 && red > green * 1.25 && red > blue * 1.18) redPixels++
                                    samples++
                                }
                            }
                            val redScore = if (samples == 0) 0 else redPixels * 1000 / samples
                            // Never use a plain rightmost axis tick as a live quote.
                            // A valid candidate must overlap the red horizontal price badge.
                            val candidateScore = redScore * 1000 +
                                (rect.centerX() * 1000 / bitmap.width).coerceAtMost(999)
                            if (redScore >= 8 && (best == null || candidateScore > best!!.second)) {
                                best = number to candidateScore
                            }
                        }
                    }
                }
                val candidate = best
                if (candidate != null) {
                    js("window.__fb && window.__fb.setOcrPrice(" + JSONObject.quote(candidate.first) + ")")
                    setStatus(if (best != null) {
                        "Live chart price detected: " + candidate.first
                    } else {
                        "Chart price candidate read by OCR: " + candidate.first
                    })
                } else {
                    setStatus("OCR: waiting for the red live-price badge. Keep chart visible.")
                }
            }
            .addOnCompleteListener {
                bitmap.recycle()
                ocrBusy = false
            }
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
        // A short scale transition makes collapse/restore visibly animated without
        // recreating the WebView or interrupting the MT5 session.
        container.animate().scaleX(0.94f).scaleY(0.94f).alpha(0.88f).setDuration(110L)
            .withEndAction {
                if (!minimized) {
                    savedW = params.width
                    savedH = params.height
                    params.width = dp(260)
                    params.height = dp(170)
                } else {
                    params.width = savedW.coerceAtLeast(dp(220))
                    params.height = savedH.coerceAtLeast(dp(180))
                }
                minimized = !minimized
                params.x = params.x.coerceIn(0, (resources.displayMetrics.widthPixels - params.width).coerceAtLeast(0))
                params.y = params.y.coerceIn(0, (resources.displayMetrics.heightPixels - dp(56)).coerceAtLeast(0))
                try { wm.updateViewLayout(container, params) } catch (_: Exception) {}
                container.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(150L).start()
            }.start()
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
        val diagnostics = """
            (function(){
              if(window.__floatbotErrorHooks) return;
              window.__floatbotErrorHooks=true;
              window.addEventListener('error',function(e){
                try{FloatBot.logError('JavaScript',String(e.message||'Script error')+' at '+String(e.filename||'')+':'+String(e.lineno||0)+':'+String(e.colno||0));}catch(_){}
              });
              window.addEventListener('unhandledrejection',function(e){
                try{FloatBot.logError('Promise',String(e.reason&&e.reason.stack||e.reason||'Unhandled promise rejection'));}catch(_){}
              });
            })();
        """.trimIndent()
        view.evaluateJavascript(diagnostics, null)
        val script = assets.open("bot.js").bufferedReader().use { it.readText() }
        view.evaluateJavascript(script, null)
    }

    private fun js(code: String) {
        web?.evaluateJavascript(code, null)
    }

    private fun setStatus(msg: String) {
        ui.post { if (::statusTv.isInitialized) statusTv.text = msg }
    }

    private fun addError(type: String, message: String) {
        val clean = message.replace(Regex("\\s+"), " ").take(1200)
        val line = "[" + java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.getDefault()).format(java.util.Date()) + "] [" + type + "] " + clean
        errorLog.add(line)
        while (errorLog.size > 300) errorLog.removeAt(0)
        ui.post {
            if (::errorBtn.isInitialized) errorBtn.text = "Errors " + errorLog.size
        }
    }

    private fun showErrorLog() {
        val snapshot = synchronized(errorLog) { errorLog.toList() }
        val body = TextView(this).apply {
            text = if (snapshot.isEmpty()) "No errors captured yet." else snapshot.joinToString("\n\n")
            setTextColor(Color.WHITE)
            textSize = 12f
            setPadding(dp(12), dp(12), dp(12), dp(12))
        }
        val scroll = ScrollView(this).apply {
            addView(body)
            setBackgroundColor(Color.parseColor("#101826"))
        }
        val dialog = AlertDialog.Builder(this)
            .setTitle("MT5 Error Log (" + snapshot.size + ")")
            .setView(scroll)
            .setNegativeButton("Close", null)
            .setNeutralButton("Clear", null)
            .setPositiveButton("Copy All", null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val text = snapshot.joinToString("\n")
                val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(ClipData.newPlainText("MT5 Error Log", if (text.isBlank()) "No errors captured." else text))
                dialog.getButton(AlertDialog.BUTTON_POSITIVE).text = "Copied"
            }
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener {
                errorLog.clear()
                if (::errorBtn.isInitialized) errorBtn.text = "Errors 0"
                body.text = "No errors captured yet."
                dialog.setTitle("MT5 Error Log (0)")
            }
        }
        dialog.show()
    }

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
        fun logError(type: String, message: String) = addError(type.take(40), message.take(1200))
    }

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

    private fun closeAnimated(container: View) {
        container.animate().alpha(0f).scaleX(0.92f).scaleY(0.92f).setDuration(180L).withEndAction { stopSelf() }.start()
    }

    override fun onDestroy() {
        try { root?.let { wm.removeView(it) } } catch (_: Exception) {}
        ui.removeCallbacks(ocrRunnable)
        ocrRecognizer?.close()
        ocrRecognizer = null
        web?.destroy()
        web = null
        root = null
        wakeLock?.let { if (it.isHeld) it.release() }
        super.onDestroy()
    }
}