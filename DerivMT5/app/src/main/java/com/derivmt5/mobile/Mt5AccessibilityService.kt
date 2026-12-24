package com.derivmt5.mobile

import android.accessibilityservice.AccessibilityService
import android.graphics.Rect
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

/**
 * One-shot, user-approved assist for the visible Deriv MT5 page in Chrome.
 * It deliberately fails closed: no page marker, no unique accessible button,
 * expired approval, or failed click means no trade action.
 */
class Mt5AccessibilityService : AccessibilityService() {
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        val eventPackage = event.packageName?.toString()
        if (eventPackage != "com.android.chrome" && eventPackage != packageName) return
        val prefs = getSharedPreferences("mt5_assist", MODE_PRIVATE)
        val direction = prefs.getString("pending_direction", null) ?: return
        val approvedAt = prefs.getLong("pending_since", 0L)
        if (approvedAt <= 0L || System.currentTimeMillis() - approvedAt > 60_000L) {
            prefs.edit().remove("pending_direction").putString("last_result", "APPROVAL_EXPIRED").apply()
            return
        }
        val root = rootInActiveWindow ?: return
        val pageText = StringBuilder()
        collectText(root, pageText)
        val page = pageText.toString()
        if (!page.contains("MetaTrader", ignoreCase = true) &&
            !page.contains("Deriv", ignoreCase = true)) return

        val wanted = if (direction.equals("BUY", true)) "BUY" else if (direction.equals("SELL", true)) "SELL" else return
        val candidates = linkedMapOf<String, AccessibilityNodeInfo>()
        collectButtons(root, wanted, candidates)
        if (candidates.size != 1) {
            if (candidates.size > 1) {
                prefs.edit().putString("last_result", "AMBIGUOUS_BUTTONS_NO_CLICK").apply()
            }
            return
        }

        // Consume the approval before invoking the click to prevent duplicate events.
        prefs.edit().remove("pending_direction").putString("last_result", "CLICK_ATTEMPTED").apply()
        val clicked = candidates.values.first().performAction(AccessibilityNodeInfo.ACTION_CLICK)
        prefs.edit().putString("last_result", if (clicked) "CLICK_SENT_CHECK_MT5" else "CLICK_FAILED_NO_ORDER_CONFIRMED").apply()
    }

    private fun collectText(node: AccessibilityNodeInfo, out: StringBuilder) {
        node.text?.let { out.append(it).append(' ') }
        node.contentDescription?.let { out.append(it).append(' ') }
        for (i in 0 until node.childCount) node.getChild(i)?.let { collectText(it, out) }
    }

    private fun collectButtons(
        node: AccessibilityNodeInfo,
        wanted: String,
        out: MutableMap<String, AccessibilityNodeInfo>
    ) {
        val label = node.text?.toString()?.trim()?.uppercase()
        val description = node.contentDescription?.toString()?.trim()?.uppercase()
        if (label == wanted || description == wanted) {
            var clickable: AccessibilityNodeInfo? = node
            while (clickable != null && !clickable.isClickable) clickable = clickable.parent
            if (clickable != null) {
                val bounds = Rect()
                clickable.getBoundsInScreen(bounds)
                val key = bounds.flattenToString() + "|" + (clickable.viewIdResourceName ?: "")
                out[key] = clickable
            }
        }
        for (i in 0 until node.childCount) {
            node.getChild(i)?.let { collectButtons(it, wanted, out) }
        }
    }

    override fun onInterrupt() {
        // No background retry: any pending approval expires after one minute.
    }
}