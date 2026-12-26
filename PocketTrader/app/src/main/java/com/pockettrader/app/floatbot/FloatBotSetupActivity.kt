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
            text = "Opens the Deriv MT5 demo web terminal in a floating window. " +
                "The Native MT5 observer is a separate companion for the normal MetaTrader 5 Android app. " +
                "It reads the visible chart and shows guarded Buy/Sell controls.\n\n" +
                "Use a DEMO account only. Your saved credentials remain encrypted on this phone."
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
        col.addView(button("Connect floating web terminal") { onConnect() })
        col.addView(button("Enable Native MT5 observer") {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            toast("Enable Goldfinch Native MT5, then open the normal MT5 app")
        })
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
            text = "\nNative MT5: enable its Accessibility service in Android Settings, open the normal MT5 app, and tap OBSERVE in the Goldfinch floating panel. Chart reading is visual and may be uncertain. BUY/SELL buttons stay blocked unless a fresh matching signal, visible DEMO evidence, 0.01 lot and a Stop Loss field are detected. After an order tap, Goldfinch checks for visible position details; if it cannot confirm, it pauses and asks you to verify MT5 manually. Test on DEMO only."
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
        if (!Settings.canDrawOverlays(this)) {
            AlertDialog.Builder(this)
                .setTitle("Allow floating window")
                .setMessage("FloatBot needs the Display over other apps permission.")
                .setPositiveButton("Open settings") { _, _ ->
                    pendingConnect = true
                    startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
                }
                .setNegativeButton("Cancel", null)
                .show()
            return
        }

        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
            return
        }

        val pm = getSystemService(POWER_SERVICE) as PowerManager
        val prefs = getSharedPreferences("app", MODE_PRIVATE)
        if (!pm.isIgnoringBatteryOptimizations(packageName) && !prefs.getBoolean("batteryAsked", false)) {
            prefs.edit().putBoolean("batteryAsked", true).apply()
            AlertDialog.Builder(this)
                .setTitle("Keep running in the background")
                .setMessage("Android may stop FloatBot to save battery. Allow it to run without battery restrictions?")
                .setPositiveButton("Allow") { _, _ ->
                    pendingConnect = true
                    startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName")))
                }
                .setNegativeButton("Not now") { _, _ -> startOverlay() }
                .show()
            return
        }
        startOverlay()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 1) ensurePermissionsThenStartAfterNotification()
    }

    private fun ensurePermissionsThenStartAfterNotification() {
        val granted = Build.VERSION.SDK_INT < 33 ||
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        if (!granted) toast("Without notifications, Android may close the floating window sooner")
        val pm = getSystemService(POWER_SERVICE) as PowerManager
        val prefs = getSharedPreferences("app", MODE_PRIVATE)
        if (!pm.isIgnoringBatteryOptimizations(packageName) && !prefs.getBoolean("batteryAsked", false)) {
            prefs.edit().putBoolean("batteryAsked", true).apply()
            AlertDialog.Builder(this)
                .setTitle("Keep running in the background")
                .setMessage("Android may stop FloatBot to save battery. Allow it to run without battery restrictions?")
                .setPositiveButton("Allow") { _, _ ->
                    pendingConnect = true
                    startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName")))
                }
                .setNegativeButton("Not now") { _, _ -> startOverlay() }
                .show()
        } else startOverlay()
    }

    private fun startOverlay() {
        startForegroundService(Intent(this, OverlayService::class.java).setAction(OverlayService.ACTION_START))
        moveTaskToBack(true)
    }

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
