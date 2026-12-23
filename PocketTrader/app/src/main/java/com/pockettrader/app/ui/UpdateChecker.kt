package com.pockettrader.app.ui

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import android.os.Environment
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

private data class ReleaseUpdate(val tag: String, val apkUrl: String)

@Composable
fun UpdateChecker() {
    val context = LocalContext.current
    var update by remember { mutableStateOf<ReleaseUpdate?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var downloading by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        try {
            update = withContext(Dispatchers.IO) { findUpdate(context) }
        } catch (e: Exception) {
            error = "Couldn't check for updates. Check your internet connection and try again."
        }
    }

    update?.let { release ->
        AlertDialog(
            onDismissRequest = { update = null },
            title = { Text("PocketTrader update available") },
            text = { Text("Version ${release.tag} is available. Your current app and saved sessions will remain installed when Android installs the update.") },
            confirmButton = {
                TextButton(onClick = {
                    try {
                        enqueueApkDownload(context, release)
                        downloading = true
                        update = null
                    } catch (e: Exception) {
                        error = "Couldn't start the APK download. Please try again."
                    }
                }) { Text("Download update") }
            },
            dismissButton = { TextButton(onClick = { update = null }) { Text("Later") } }
        )
    }

    if (downloading) {
        AlertDialog(
            onDismissRequest = { downloading = false },
            confirmButton = { TextButton(onClick = { downloading = false }) { Text("OK") } },
            title = { Text("Update downloading") },
            text = { Text("Android will show a download notification. Tap the completed download notification, review the installer, and approve the update. Do not uninstall the current app.") }
        )
    }

    error?.let {
        AlertDialog(
            onDismissRequest = { error = null },
            confirmButton = { TextButton(onClick = { error = null }) { Text("OK") } },
            title = { Text("Update check") },
            text = { Text(it) }
        )
    }
}

private fun findUpdate(context: Context): ReleaseUpdate? {
    val current = context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "0.0.0"
    val connection = (URL("https://api.github.com/repos/jjjbjj913-debug/Pocketbot/releases/latest").openConnection() as HttpURLConnection)
    try {
        connection.requestMethod = "GET"
        connection.connectTimeout = 10000
        connection.readTimeout = 15000
        connection.setRequestProperty("Accept", "application/vnd.github+json")
        connection.setRequestProperty("User-Agent", "PocketTrader-Android")
        if (connection.responseCode !in 200..299) return null
        val json = JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
        val tag = json.optString("tag_name")
        val assets = json.optJSONArray("assets") ?: return null
        var apkUrl: String? = null
        for (i in 0 until assets.length()) {
            val asset = assets.optJSONObject(i) ?: continue
            val name = asset.optString("name")
            if (name.endsWith(".apk", ignoreCase = true)) {
                apkUrl = asset.optString("browser_download_url")
                break
            }
        }
        if (tag.isBlank() || apkUrl.isNullOrBlank()) return null
        return if (compareVersions(tag, current) > 0) ReleaseUpdate(tag, apkUrl) else null
    } finally {
        connection.disconnect()
    }
}

private fun compareVersions(releaseTag: String, currentVersion: String): Int {
    fun parts(value: String): List<Int> {
        val version = Regex("\\d+(?:\\.\\d+)+").find(value)?.value ?: value.trim().removePrefix("v")
        return version.split(".").map { it.toIntOrNull() ?: 0 }
    }
    val a = parts(releaseTag)
    val b = parts(currentVersion)
    for (i in 0 until maxOf(a.size, b.size)) {
        val diff = (a.getOrElse(i) { 0 }).compareTo(b.getOrElse(i) { 0 })
        if (diff != 0) return diff
    }
    return 0
}

private fun enqueueApkDownload(context: Context, release: ReleaseUpdate) {
    val request = DownloadManager.Request(Uri.parse(release.apkUrl))
        .setTitle("PocketTrader ${release.tag}")
        .setDescription("Downloading the signed PocketTrader update")
        .setMimeType("application/vnd.android.package-archive")
        .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
        .setAllowedOverMetered(true)
        .setAllowedOverRoaming(false)
        .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, "PocketTrader-${release.tag}.apk")
    val manager = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
    manager.enqueue(request)
}
