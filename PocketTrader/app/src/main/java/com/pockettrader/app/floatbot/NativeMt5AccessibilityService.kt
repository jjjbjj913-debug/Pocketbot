package com.pockettrader.app.floatbot

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Rect
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.LinearLayout
import android.widget.TextView
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.util.concurrent.Executors
import kotlin.math.abs

/**
 * Native MT5 companion. It observes the real MetaTrader app, reads visible text and
 * screenshots, and only sends an order after an explicit tap on this overlay.
 * Unknown account/UI state always blocks execution.
 */
class NativeMt5AccessibilityService : AccessibilityService() {
    private val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor()
    private val recognizer: TextRecognizer by lazy {
        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    }
    private var wm: WindowManager? = null
    private var panel: LinearLayout? = null
    private var statusView: TextView? = null
    private var mt5Foreground = false
    private var observing = false
    private var busy = false
    private var lastReadMs = 0L
    private var lastSignal: String? = null
    private var lastSignalAt = 0L
    private var lastScreenText = ""
    private var lastScreenTextAt = 0L
    private var lastSymbol = ""
    private var lastTimeframe = ""
    private var lastPrice = ""
    private var lastCandleCount = 0
    private var pendingOrder: String? = null
    private var lastOrderDirection: String? = null
    private var lastOrderAtMs = 0L
    private val scanRunnable = object : Runnable {
        override fun run() {
            if (!observing || !mt5Foreground) return
            readVisibleScreen()
            main.postDelayed(this, 2000L)
        }
    }

    override fun onServiceConnected() {
        serviceInfo = AccessibilityServiceInfo().apply {
            eventTypes = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED or
                AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED
            feedbackType = AccessibilityServiceInfo.FEEDBACK_GENERIC
            flags = AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS or
                AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS
            notificationTimeout = 250
        }
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        showPanel()
        setStatus("Ready · open the normal MT5 app")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val e = event ?: return
        val pkg = e.packageName?.toString().orEmpty()
        if (pkg == packageName) return
        val isMt5 = pkg.contains("metatrader", true) || pkg.contains("deriv", true)
        if (e.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            mt5Foreground = isMt5
            if (!mt5Foreground) {
                observing = false
                main.removeCallbacks(scanRunnable)
                pendingOrder = null
                lastSignal = null
                lastSignalAt = 0L
                lastScreenText = ""
                lastScreenTextAt = 0L
                lastSymbol = ""
                lastTimeframe = ""
                lastPrice = ""
                setStatus("⚠ MT5 NOT ACTIVE · trading paused")
            } else {
                setStatus("MT5 active · tap OBSERVE to read chart")
            }
        }
        if (isMt5 && observing && System.currentTimeMillis() - lastReadMs > 1800) {
            lastReadMs = System.currentTimeMillis()
            readVisibleScreen()
        }
    }

    override fun onInterrupt() {
        observing = false
        main.removeCallbacks(scanRunnable)
        pendingOrder = null
        setStatus("Accessibility interrupted · trading paused")
    }

    private fun showPanel() {
        if (panel != null) return
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), dp(8), dp(10), dp(8))
            setBackgroundColor(Color.argb(238, 12, 19, 30))
        }
        val title = TextView(this).apply {
            text = "GOLDFINCH · NATIVE MT5"
            setTextColor(Color.WHITE); textSize = 13f
        }
        statusView = TextView(this).apply {
            text = "Waiting for MT5"
            setTextColor(Color.rgb(242, 201, 76)); textSize = 11f
            setPadding(0, dp(5), 0, dp(5))
        }
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        row.addView(actionButton("OBSERVE") {
            if (!mt5Foreground) setStatus("Open MT5 first")
            else {
                observing = true
                main.removeCallbacks(scanRunnable)
                main.post(scanRunnable)
                setStatus("Chart observation started")
            }
        })
        row.addView(actionButton("PAUSE") {
            observing = false
            main.removeCallbacks(scanRunnable)
            pendingOrder = null
            setStatus("Paused")
        })
        row.addView(actionButton("BUY") { requestOrder("BUY") })
        row.addView(actionButton("SELL") { requestOrder("SELL") })
        box.addView(title); box.addView(statusView); box.addView(row)
        val p = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            android.graphics.PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = dp(72)
        }
        try { wm?.addView(box, p); panel = box } catch (_: Exception) { panel = null }
    }

    private fun actionButton(label: String, click: () -> Unit) = TextView(this).apply {
        text = label; textSize = 11f; setTextColor(Color.WHITE)
        setPadding(dp(9), dp(9), dp(9), dp(9))
        setBackgroundColor(Color.rgb(39, 55, 77))
        setOnClickListener { click() }
        val lp = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        lp.setMargins(dp(2), 0, dp(2), 0); layoutParams = lp
    }

    private fun readVisibleScreen() {
        if (!mt5Foreground || Build.VERSION.SDK_INT < 30 || busy) return
        busy = true
        try {
            takeScreenshot(
                android.view.Display.DEFAULT_DISPLAY,
                worker,
                object : TakeScreenshotCallback {
                    override fun onSuccess(screenshot: ScreenshotResult) {
                        val bitmap = try {
                            Bitmap.wrapHardwareBuffer(screenshot.hardwareBuffer, screenshot.colorSpace)
                        } catch (_: Exception) { null }
                        screenshot.hardwareBuffer.close()
                        if (bitmap == null) { busy = false; return }
                        val software = bitmap.copy(Bitmap.Config.ARGB_8888, false)
                        bitmap.recycle()
                        if (software == null) { busy = false; return }
                        val candles = CandlePixels.detect(software)
                        lastCandleCount = candles.size
                        val signal = CandlePixels.signal(candles)
                        if (signal != null) { lastSignal = signal; lastSignalAt = System.currentTimeMillis() }
                        recognizer.process(InputImage.fromBitmap(software, 0))
                            .addOnSuccessListener(worker) { result ->
                                val text = result.text
                                lastScreenText = text
                                lastScreenTextAt = System.currentTimeMillis()
                                val symbolMatch = Regex("""(?i)\b(?:[A-Z]{6}|US30|NAS100|US100|GER40|UK100|JP225|Boom\s+\d+|Crash\s+\d+|Volatility\s+\d+)\b""")
                                    .find(text)?.value?.uppercase().orEmpty()
                                lastSymbol = if (symbolMatch in setOf("VOLUME", "PROFIT", "BALANCE", "ORDERS", "MARKET", "SYMBOL")) "" else symbolMatch
                                lastTimeframe = Regex("""(?i)\b(M1|M5|M15|M30|H1|H4|D1|W1|MN1)\b""").find(text)?.value?.uppercase().orEmpty()
                                lastPrice = Regex("""\b\d{1,6}[.,]\d{2,5}\b""").find(text)?.value.orEmpty()
                                if (lastSymbol.isNotEmpty() && lastTimeframe.isNotEmpty() && signal != null) {
                                    lastSignal = signal
                                    lastSignalAt = System.currentTimeMillis()
                                } else {
                                    lastSignal = null
                                    lastSignalAt = 0L
                                }
                                val compact = text.replace('\n', ' ').take(110)
                                setStatus("Chart: ${lastSymbol.ifEmpty { "symbol?" }} ${lastTimeframe.ifEmpty { "TF?" }} · ${lastPrice.ifEmpty { "price?" }} · ${candles.size} bars · ${lastSignal ?: "no setup"} · ${compact}")
                            }
                            .addOnFailureListener(worker) { setStatus("Chart OCR failed · execution blocked") }
                            .addOnCompleteListener(worker) {
                                software.recycle()
                                busy = false
                            }
                    }
                    override fun onFailure(errorCode: Int) {
                        busy = false
                        setStatus("Screen read failed ($errorCode) · execution blocked")
                    }
                }
            )
        } catch (_: Exception) {
            busy = false
            setStatus("Screen capture unavailable · execution blocked")
        }
    }

    private fun requestOrder(direction: String) {
        if (pendingOrder != null) {
            setStatus("Blocked · waiting for previous order check")
            return
        }
        if (!mt5Foreground || !observing) {
            setStatus("Blocked · MT5 must be active and OBSERVE on")
            return
        }
        val now = System.currentTimeMillis()
        val age = now - lastSignalAt
        val textAge = now - lastScreenTextAt
        if (lastSignal != direction || age > 5000 || textAge > 5000 || lastCandleCount < 5 || lastSymbol.isEmpty() || lastTimeframe.isEmpty() || lastPrice.isEmpty()) {
            setStatus("Blocked · no fresh $direction chart signal")
            return
        }
        val text = lastScreenText.lowercase()
        val demoEvidence = text.contains("demo") || text.contains("deriv-demo")
        val lotEvidence = Regex("""(?:volume|lot|lots)\D{0,12}0[.,]01|0[.,]01\s*(?:lot|lots)""").containsMatchIn(text)
        val slEvidence = text.contains("s/l") || text.contains("stop loss")
        if (!demoEvidence || !lotEvidence || !slEvidence) {
            setStatus("BLOCKED · needs visible DEMO account, 0.01 lot and Stop Loss")
            return
        }
        val root = rootInActiveWindow ?: run { setStatus("Blocked · MT5 controls unavailable"); return }
        val target = findClickable(root, direction)
        if (target == null) {
            setStatus("Blocked · could not positively identify $direction button")
            return
        }
        if (lastOrderDirection == direction && now - lastOrderAtMs < 60_000L) {
            setStatus("Blocked · duplicate $direction within the 60-second safety window")
            return
        }
        pendingOrder = direction
        val clicked = try { target.performAction(AccessibilityNodeInfo.ACTION_CLICK) } catch (_: Exception) { false }
        if (!clicked) {
            pendingOrder = null
            setStatus("Order not sent · MT5 rejected the button action")
            return
        }
        lastOrderDirection = direction
        lastOrderAtMs = System.currentTimeMillis()
        setStatus("$direction tapped · checking MT5 order result…")
        main.postDelayed({ verifyOrderResult(direction) }, 1800)
    }

    private fun verifyOrderResult(direction: String) {
        if (!mt5Foreground || pendingOrder != direction) {
            pendingOrder = null
            setStatus("Order state unknown · trading paused")
            return
        }
        val root = rootInActiveWindow
        val text = collectText(root).lowercase()
        val looksConfirmed = text.contains("position") && (
            text.contains("profit") && text.contains("ticket")
        )
        pendingOrder = null
        if (looksConfirmed) {
            setStatus("$direction · position details detected. Verify ticket, SL and volume in MT5.")
        } else {
            observing = false
            setStatus("⚠ $direction result NOT confirmed · paused. Check MT5 manually.")
        }
    }

    private fun findClickable(root: AccessibilityNodeInfo, label: String): AccessibilityNodeInfo? {
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        while (queue.isNotEmpty()) {
            val node = queue.removeFirst()
            val t = (node.text?.toString() + " " + node.contentDescription?.toString()).trim()
            if (t.equals(label, true) || t.equals("$label by market", true)) {
                var candidate: AccessibilityNodeInfo? = node
                repeat(5) {
                    if (candidate?.isClickable == true) return candidate
                    candidate = candidate?.parent
                }
            }
            for (i in 0 until node.childCount) node.getChild(i)?.let(queue::add)
        }
        return null
    }

    private fun collectText(root: AccessibilityNodeInfo?): String {
        if (root == null) return ""
        val out = StringBuilder()
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        while (queue.isNotEmpty()) {
            val n = queue.removeFirst()
            n.text?.let { out.append(it).append(' ') }
            n.contentDescription?.let { out.append(it).append(' ') }
            for (i in 0 until n.childCount) n.getChild(i)?.let(queue::add)
        }
        return out.toString()
    }

    private fun setStatus(message: String) {
        main.post { statusView?.text = message }
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    override fun onDestroy() {
        try { panel?.let { wm?.removeView(it) } } catch (_: Exception) {}
        panel = null
        recognizer.close()
        worker.shutdown()
        super.onDestroy()
    }
}

/** Conservative pixel-based candle extraction from the chart's central area. */
private object CandlePixels {
    data class Candle(val bullish: Boolean, val body: Int, val range: Int)

    fun detect(bitmap: Bitmap): List<Candle> {
        val left = (bitmap.width * 0.12f).toInt()
        val right = (bitmap.width * 0.88f).toInt()
        val top = (bitmap.height * 0.12f).toInt()
        val bottom = (bitmap.height * 0.68f).toInt()
        val xs = mutableListOf<Pair<Int, Int>>()
        for (x in left until right) {
            var green = 0; var red = 0
            for (y in top until bottom step 2) {
                val c = bitmap.getPixel(x, y)
                val r = Color.red(c); val g = Color.green(c); val b = Color.blue(c)
                if (g > 125 && g > r * 1.25 && g > b * 1.12) green++
                if (r > 145 && r > g * 1.35 && r > b * 1.2) red++
            }
            val count = maxOf(green, red)
            if (count >= 3) xs.add(x to if (green > red) 1 else -1)
        }
        if (xs.isEmpty()) return emptyList()
        val groups = mutableListOf<MutableList<Pair<Int, Int>>>()
        xs.forEach { p ->
            val last = groups.lastOrNull()
            if (last == null || p.first - last.last().first > 4) groups.add(mutableListOf(p))
            else last.add(p)
        }
        return groups.filter { it.size >= 1 }.map { group ->
            Candle(group.sumOf { it.second } >= 0, group.size, group.size * 2)
        }.takeLast(80)
    }

    fun signal(candles: List<Candle>): String? {
        if (candles.size < 5) return null
        val last = candles.takeLast(5)
        val up = last.count { it.bullish }
        val down = last.size - up
        val recent = last.takeLast(3)
        return when {
            up >= 4 && recent.count { it.bullish } == 3 -> "BUY"
            down >= 4 && recent.count { !it.bullish } == 3 -> "SELL"
            else -> null
        }
    }
}
