package com.pockettrader.mt5terminal

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.graphics.PixelFormat
import android.graphics.Color
import android.os.Build
import android.view.Gravity
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.LinearLayout
import android.widget.TextView

/**
 * Native MT5 companion. This build is an observer only: it never submits orders.
 * Leaving MT5 automatically disarms observation and displays a foreground-app warning.
 */
class NativeMt5AccessibilityService : AccessibilityService() {
    private var wm: WindowManager? = null
    private var panel: LinearLayout? = null
    private var status: TextView? = null
    private var armed = false
    private var mt5Foreground = false
    private var lastPackage = ""
    private var lastLabels = ""

    override fun onServiceConnected() {
        serviceInfo = serviceInfo.apply {
            eventTypes = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED or AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED
            feedbackType = AccessibilityServiceInfo.FEEDBACK_GENERIC
            flags = AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
            notificationTimeout = 250
        }
        showPanel()
        updateStatus()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        val pkg = event.packageName?.toString().orEmpty()
        if (pkg.isBlank() || pkg == packageName) return

        // Window-state events are the strongest signal that the user switched applications.
        if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            lastPackage = pkg
            mt5Foreground = isMt5Package(pkg)
            if (!mt5Foreground) armed = false
        } else if (lastPackage.isBlank()) {
            lastPackage = pkg
            mt5Foreground = isMt5Package(pkg)
        }

        if (mt5Foreground) {
            val labels = ArrayList<String>()
            collectLabels(rootInActiveWindow, labels, 0)
            lastLabels = labels.distinct().take(60).joinToString(" · ")
        } else {
            lastLabels = ""
        }
        updateStatus()
    }

    private fun isMt5Package(pkg: String): Boolean =
        pkg.contains("metatrader", true) || pkg.contains("deriv", true)

    private fun collectLabels(node: AccessibilityNodeInfo?, out: MutableList<String>, depth: Int) {
        if (node == null || depth > 18 || out.size > 180) return
        node.text?.toString()?.trim()?.takeIf { it.isNotEmpty() }?.let { out.add(it.take(90)) }
        node.contentDescription?.toString()?.trim()?.takeIf { it.isNotEmpty() }?.let { out.add(it.take(90)) }
        for (i in 0 until node.childCount) collectLabels(node.getChild(i), out, depth + 1)
    }

    private fun showPanel() {
        if (panel != null) return
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(14, 10, 14, 10)
            setBackgroundColor(Color.rgb(18, 29, 45))
        }
        box.addView(TextView(this).apply {
            text = "GOLDFINCH · NATIVE MT5"
            setTextColor(Color.WHITE); textSize = 12f
        })
        status = TextView(this).apply {
            text = "Waiting for MT5 · observer only"
            setTextColor(Color.rgb(245, 190, 70)); textSize = 11f
            setPadding(0, 6, 0, 8)
        }
        val controls = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val arm = TextView(this).apply {
            text = " OBSERVE "; setTextColor(Color.WHITE)
            setBackgroundColor(Color.rgb(39, 91, 75)); setPadding(12, 8, 12, 8)
            setOnClickListener {
                if (mt5Foreground) armed = !armed else armed = false
                text = if (armed) " PAUSE " else " OBSERVE "
                updateStatus()
            }
        }
        val hide = TextView(this).apply {
            text = " HIDE "; setTextColor(Color.WHITE)
            setBackgroundColor(Color.rgb(75, 62, 62)); setPadding(12, 8, 12, 8)
            setOnClickListener { removePanel() }
        }
        controls.addView(arm); controls.addView(hide)
        box.addView(status); box.addView(controls)
        val type = if (Build.VERSION.SDK_INT >= 26) WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY else WindowManager.LayoutParams.TYPE_PHONE
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
            type, WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.TOP or Gravity.END; x = 12; y = 110 }
        try { wm?.addView(box, lp); panel = box } catch (_: Exception) { panel = null }
    }

    private fun updateStatus() {
        val text = when {
            lastPackage.isBlank() -> "Waiting for MT5 · observer only"
            !mt5Foreground -> "⚠ MT5 NOT ACTIVE · $lastPackage · TRADING PAUSED"
            else -> {
                val buy = lastLabels.contains("buy", true)
                val sell = lastLabels.contains("sell", true)
                "MT5 active · Buy:$buy Sell:$sell · " +
                    if (armed) "OBSERVING ONLY" else "PAUSED"
            }
        }
        status?.post {
            status?.text = text
            status?.setTextColor(if (mt5Foreground) Color.rgb(120, 220, 170) else Color.rgb(255, 110, 95))
        }
    }

    private fun removePanel() {
        try { panel?.let { wm?.removeView(it) } } catch (_: Exception) {}
        panel = null
    }

    override fun onInterrupt() { armed = false; updateStatus() }
    override fun onDestroy() { armed = false; removePanel(); super.onDestroy() }
}
