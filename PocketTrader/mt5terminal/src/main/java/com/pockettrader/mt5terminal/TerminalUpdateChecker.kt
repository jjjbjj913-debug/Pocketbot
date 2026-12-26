package com.pockettrader.mt5terminal

import android.app.Activity
import android.app.AlertDialog
import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.widget.Toast
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread

object TerminalUpdateChecker {
    fun check(activity: Activity) {
        thread {
            val update = runCatching {
                val c = URL("https://api.github.com/repos/jjjbjj913-debug/Pocketbot/releases/latest").openConnection() as HttpURLConnection
                c.connectTimeout = 8000; c.readTimeout = 10000
                c.setRequestProperty("Accept", "application/vnd.github+json")
                c.setRequestProperty("User-Agent", "MT5-Terminal-Android")
                try {
                    if (c.responseCode !in 200..299) return@runCatching null
                    val root = JSONObject(c.inputStream.bufferedReader().use { it.readText() })
                    if (root.optBoolean("draft") || root.optBoolean("prerelease")) return@runCatching null
                    val tag = root.optString("tag_name")
                    val code = tag.substringAfterLast('.').toLongOrNull() ?: return@runCatching null
                    val current = if (android.os.Build.VERSION.SDK_INT >= 28) activity.packageManager.getPackageInfo(activity.packageName,0).longVersionCode else { @Suppress("DEPRECATION") activity.packageManager.getPackageInfo(activity.packageName,0).versionCode.toLong() }
                    if (code <= current) return@runCatching null
                    val assets = root.optJSONArray("assets") ?: return@runCatching null
                    for (i in 0 until assets.length()) {
                        val a = assets.optJSONObject(i) ?: continue
                        if (a.optString("name") == "mt5-terminal.apk") return@runCatching a.optString("browser_download_url")
                    }
                    null
                } finally { c.disconnect() }
            }.getOrNull()?.takeIf { it.startsWith("https://github.com/") }
            if (update != null && !activity.isFinishing) activity.runOnUiThread {
                AlertDialog.Builder(activity).setTitle("MT5 Terminal update available")
                    .setMessage("A newer standalone MT5 Terminal APK is available. Download it and confirm installation in Android.")
                    .setNegativeButton("Later", null)
                    .setPositiveButton("Download") { _, _ ->
                        val request = DownloadManager.Request(Uri.parse(update)).setTitle("MT5 Terminal update")
                            .setMimeType("application/vnd.android.package-archive")
                            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                            .setAllowedOverMetered(true).setDestinationInExternalFilesDir(activity, Environment.DIRECTORY_DOWNLOADS, "mt5-terminal-update.apk")
                        (activity.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager).enqueue(request)
                        Toast.makeText(activity, "Download started. Open the completed download to install.", Toast.LENGTH_LONG).show()
                    }.show()
            }
        }
    }
}
