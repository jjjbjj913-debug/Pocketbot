package com.pockettrader.app.floatbot

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

class FloatBotSetupActivity : Activity() {

    private lateinit var store: CredentialStore
    private lateinit var loginEt: EditText
    private lateinit var passEt: EditText
    private lateinit var serverEt: EditText
    private var pendingConnect = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = CredentialStore(this)

        val pad = dp(20)
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad, pad, pad)
        }

        col.addView(TextView(this).apply {
            text = "FloatBot"
            textSize = 28f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
        })
        col.addView(TextView(this).apply {
            text = "Opens the Deriv MT5 demo web terminal in a floating window and can click its " +
                "Buy / Sell / Close buttons for you.\n\nUse a DEMO account only. Your details are " +
                "saved encrypted on this phone and are never sent anywhere except the Deriv login page."
            textSize = 14f
            setPadding(0, dp(8), 0, dp(16))
        })

        loginEt = input("MT5 login number", InputType.TYPE_CLASS_NUMBER)
        passEt = input("Password", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD)
        serverEt = input("Server (e.g. Deriv-Demo)", InputType.TYPE_CLASS_TEXT)
        col.addView(loginEt)
        col.addView(passEt)
        col.addView(serverEt)

        loginEt.setText(store.login())
        passEt.setText(store.password())
        serverEt.setText(store.server().ifEmpty { "Deriv-Demo" })

        col.addView(button("Save credentials") { saveFromFields(true) })
        col.addView(button("Connect") { onConnect() })
        col.addView(button("Stop and close floating window") {
            stopService(Intent(this, OverlayService::class.java))
            toast("Stopped")
        })
        col.addView(button("Forget saved credentials") {
            store.clear()
            loginEt.setText("")
            passEt.setText("")
            toast("Saved details deleted")
        })

        col.addView(TextView(this).apply {
            text = "\nFirst run: tap Connect and allow the permissions it asks for (draw over other apps, " +
                "notifications, battery). After you tap Start, FloatBot automatically scans the visible MT5 page for price, Buy, Sell, Volume, Stop Loss, open positions, floating Profit and Close controls. Keep the trade panel and positions panel visible. " +
                "Race AI is DEMO-only, uses 1-minute candles and 0.01 lot size, allows one open position, " +
                "and requests a close when floating profit is above 0.00."
            textSize = 13f
        })

        setContentView(ScrollView(this).apply { addView(col) })
    }

    override fun onResume() {
        super.onResume()
        if (pendingConnect) {
            pendingConnect = false
            ensurePermissionsThenStart()
        }
    }

    private fun onConnect() {
        if (!saveFromFields(false)) return
        ensurePermissionsThenStart()
    }

    private fun saveFromFields(showToast: Boolean): Boolean {
        val l = loginEt.text.toString().trim()
        val p = passEt.text.toString()
        val s = serverEt.text.toString().trim()
        if (l.isEmpty() || p.isEmpty()) {
            toast("Enter your login and password first")
            return false
        }
        store.save(l, p, s)
        if (showToast) toast("Saved on this device")
        return true
    }

    private fun ensurePermissionsThenStart() {
        // 1. Draw over other apps (needed for the floating window)
        if (!Settings.canDrawOverlays(this)) {
            AlertDialog.Builder(this)
                .setTitle("Allow floating window")
                .setMessage("FloatBot needs the \"Display over other apps\" permission to show its floating window. " +
                    "On the next screen, turn it on for FloatBot, then come back.")
                .setPositiveButton("Open settings") { _, _ ->
                    pendingConnect = true
                    startActivity(
                        Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))
                    )
                }
                .setNegativeButton("Cancel", null)
                .show()
            return
        }

        // 2. Notifications (Android 13+): the running notification keeps the service alive
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
            return
        }

        // 3. Battery optimisation exemption (asked once)
        val pm = getSystemService(POWER_SERVICE) as PowerManager
        val prefs = getSharedPreferences("app", MODE_PRIVATE)
        if (!pm.isIgnoringBatteryOptimizations(packageName) && !prefs.getBoolean("batteryAsked", false)) {
            prefs.edit().putBoolean("batteryAsked", true).apply()
            AlertDialog.Builder(this)
                .setTitle("Keep running in the background")
                .setMessage("Android may stop FloatBot to save battery. Allow it to run without battery restrictions?")
                .setPositiveButton("Allow") { _, _ ->
                    pendingConnect = true
                    startActivity(
                        Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName"))
                    )
                }
                .setNegativeButton("Not now") { _, _ -> startOverlay() }
                .show()
            return
        }

        startOverlay()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 1) {
            // Continue even if notifications were refused; the window still works
            ensurePermissionsThenStartAfterNotification()
        }
    }

    private fun ensurePermissionsThenStartAfterNotification() {
        val granted = Build.VERSION.SDK_INT < 33 ||
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        if (!granted) toast("Without notifications, Android may close the floating window sooner")
        // Skip re-asking notifications; go on to the battery step / start
        val pm = getSystemService(POWER_SERVICE) as PowerManager
        val prefs = getSharedPreferences("app", MODE_PRIVATE)
        if (!pm.isIgnoringBatteryOptimizations(packageName) && !prefs.getBoolean("batteryAsked", false)) {
            prefs.edit().putBoolean("batteryAsked", true).apply()
            AlertDialog.Builder(this)
                .setTitle("Keep running in the background")
                .setMessage("Android may stop FloatBot to save battery. Allow it to run without battery restrictions?")
                .setPositiveButton("Allow") { _, _ ->
                    pendingConnect = true
                    startActivity(
                        Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName"))
                    )
                }
                .setNegativeButton("Not now") { _, _ -> startOverlay() }
                .show()
        } else {
            startOverlay()
        }
    }

    private fun startOverlay() {
        val i = Intent(this, OverlayService::class.java).setAction(OverlayService.ACTION_START)
        startForegroundService(i)
        moveTaskToBack(true) // go to the home screen so the floating window is visible over other apps
    }

    // ---------- small UI helpers ----------
    private fun input(hint: String, type: Int) = EditText(this).apply {
        this.hint = hint
        inputType = type
        setSingleLine(true)
    }

    private fun button(label: String, onClick: () -> Unit) = Button(this).apply {
        text = label
        isAllCaps = false
        setOnClickListener { onClick() }
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(8) }
    }

    private fun toast(m: String) = Toast.makeText(this, m, Toast.LENGTH_SHORT).show()
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
}
