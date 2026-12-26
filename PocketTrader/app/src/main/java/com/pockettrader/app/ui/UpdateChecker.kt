package com.pockettrader.app.ui
import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import android.os.Build
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import com.pockettrader.app.signals.StrategyConfig
import com.pockettrader.app.signals.StrategyType
import com.pockettrader.app.signals.TrendTrigger
import com.pockettrader.app.trading.TradingEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

private const val CHANNEL_URL = "https://raw.githubusercontent.com/jjjbjj913-debug/Pocketbot/fix/demo-build/updates/channel.json"
private const val PREFS = "pockettrader_remote_updates"
private const val APPLIED_VERSION = "applied_config_version"
private data class RemoteUpdate(val version: Int, val title: String, val notes: List<String>, val config: StrategyConfig)
private data class ApkUpdate(val versionCode: Long, val versionName: String, val downloadUrl: String)

@Composable
fun UpdateChecker(engine: TradingEngine) {
    val context = LocalContext.current
    var update by remember { mutableStateOf<RemoteUpdate?>(null) }
    var apkUpdate by remember { mutableStateOf<ApkUpdate?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var appliedMessage by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        try {
            val latest = withContext(Dispatchers.IO) { fetchRemoteUpdate() }
            val applied = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt(APPLIED_VERSION, 0)
            if (latest != null && latest.version > applied) update = latest
        } catch (_: Exception) {
            // Remote configuration updates are optional.
        }
        try {
            val currentVersion = if (Build.VERSION.SDK_INT >= 28) {
                context.packageManager.getPackageInfo(context.packageName, 0).longVersionCode
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(context.packageName, 0).versionCode.toLong()
            }
            apkUpdate = withContext(Dispatchers.IO) { fetchLatestApk(currentVersion) }
        } catch (_: Exception) {
            // APK update checks are optional; keep the installed app usable offline.
        }
    }
    apkUpdate?.let { remote ->
        AlertDialog(
            onDismissRequest = { apkUpdate = null },
            title = { Text("PocketTrader update available") },
            text = {
                Text("Version ${remote.versionName} is available. Download the new APK, open it, and confirm Install to update PocketTrader. Your app data should remain in place.")
            },
            confirmButton = {
                TextButton(onClick = {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !context.packageManager.canRequestPackageInstalls()) {
                        context.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}")))
                        Toast.makeText(context, "Allow PocketTrader to install updates, then tap DOWNLOAD UPDATE again.", Toast.LENGTH_LONG).show()
                    } else {
                        val request = DownloadManager.Request(Uri.parse(remote.downloadUrl))
                            .setTitle("PocketTrader ${remote.versionName}")
                            .setDescription("Downloading app update…")
                            .setMimeType("application/vnd.android.package-archive")
                            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                            .setAllowedOverMetered(true)
                            .setAllowedOverRoaming(false)
                            .setDestinationInExternalFilesDir(context, android.os.Environment.DIRECTORY_DOWNLOADS, "pockettrader-update.apk")
                        val manager = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
                        val downloadId = manager.enqueue(request)
                        context.getSharedPreferences("pockettrader_apk_update", Context.MODE_PRIVATE)
                            .edit().putLong("pending_download_id", downloadId).apply()
                        Toast.makeText(context, "Update downloading. Android will open the installer when it finishes.", Toast.LENGTH_LONG).show()
                        apkUpdate = null
                    }
                }) { Text("DOWNLOAD UPDATE") }
            },
            dismissButton = { TextButton(onClick = { apkUpdate = null }) { Text("LATER") } }
        )
    }
    update?.let { remote ->
        AlertDialog(
            onDismissRequest = { update = null },
            title = { Text(remote.title) },
            text = {
                androidx.compose.foundation.layout.Column {
                    Text("Version ${remote.version} is ready. Apply these changes inside PocketTrader without installing an APK?")
                    remote.notes.forEach { Text("• $it") }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    try {
                        engine.updateStrategy(remote.config)
                        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putInt(APPLIED_VERSION, remote.version).apply()
                        update = null
                        appliedMessage = "Remote update ${remote.version} applied. Strategy settings have been updated."
                    } catch (_: Exception) {
                        error = "The update could not be applied. Your existing settings were kept."
                    }
                }) { Text("UPDATE NOW") }
            },
            dismissButton = { TextButton(onClick = { update = null }) { Text("LATER") } }
        )
    }
    appliedMessage?.let { message ->
        AlertDialog(onDismissRequest = { appliedMessage = null }, title = { Text("Update complete") },
            text = { Text(message) }, confirmButton = { TextButton(onClick = { appliedMessage = null }) { Text("OK") } })
    }
    error?.let { message ->
        AlertDialog(onDismissRequest = { error = null }, title = { Text("Update failed") },
            text = { Text(message) }, confirmButton = { TextButton(onClick = { error = null }) { Text("OK") } })
    }
}

private fun fetchRemoteUpdate(): RemoteUpdate? {
    val connection = URL(CHANNEL_URL).openConnection() as HttpURLConnection
    try {
        connection.requestMethod = "GET"
        connection.connectTimeout = 8000
        connection.readTimeout = 12000
        connection.setRequestProperty("Cache-Control", "no-cache")
        connection.setRequestProperty("User-Agent", "PocketTrader-Android")
        if (connection.responseCode !in 200..299) return null
        val root = JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
        val version = root.optInt("configVersion", 0)
        if (version <= 0) return null
        val strategy = root.optJSONObject("strategy") ?: return null
        val notesJson = root.optJSONArray("notes")
        val notes = (0 until (notesJson?.length() ?: 0)).mapNotNull { i -> notesJson?.optString(i)?.takeIf { it.isNotBlank() } }
        return RemoteUpdate(version, root.optString("title", "PocketTrader update available"), notes, parseStrategy(strategy))
    } finally { connection.disconnect() }
}


private fun fetchLatestApk(currentVersionCode: Long): ApkUpdate? {
    val connection = URL("https://api.github.com/repos/jjjbjj913-debug/Pocketbot/releases/latest")
        .openConnection() as HttpURLConnection
    try {
        connection.requestMethod = "GET"
        connection.connectTimeout = 8000
        connection.readTimeout = 12000
        connection.setRequestProperty("Accept", "application/vnd.github+json")
        connection.setRequestProperty("User-Agent", "PocketTrader-Android")
        if (connection.responseCode !in 200..299) return null
        val root = JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
        if (root.optBoolean("draft", true) || root.optBoolean("prerelease", true)) return null
        val tag = root.optString("tag_name")
        val versionCode = tag.substringAfterLast('.').toLongOrNull() ?: return null
        if (versionCode <= currentVersionCode) return null
        val assets = root.optJSONArray("assets") ?: return null
        var apkUrl: String? = null
        for (i in 0 until assets.length()) {
            val asset = assets.optJSONObject(i) ?: continue
            if (asset.optString("name") == "pockettrader.apk" || asset.optString("name") == "app-release.apk") {
                apkUrl = asset.optString("browser_download_url").takeIf { it.startsWith("https://github.com/") }
                break
            }
        }
        val url = apkUrl ?: return null
        return ApkUpdate(versionCode, root.optString("name", tag), url)
    } finally {
        connection.disconnect()
    }
}

private fun parseStrategy(json: JSONObject): StrategyConfig {
    val d = StrategyConfig()
    val type = runCatching { StrategyType.valueOf(json.optString("type", d.type.name)) }.getOrDefault(d.type)
    val trigger = runCatching { TrendTrigger.valueOf(json.optString("trendTrigger", d.trendTrigger.name)) }.getOrDefault(d.trendTrigger)
    return StrategyConfig(
        type=type, timeframeSec=json.optInt("timeframeSec",d.timeframeSec).coerceIn(5,3600),
        higherTimeframeSec=json.optInt("higherTimeframeSec",d.higherTimeframeSec).coerceIn(5,86400),
        expirySec=json.optInt("expirySec",d.expirySec).coerceIn(5,86400),
        htfEmaPeriod=json.optInt("htfEmaPeriod",d.htfEmaPeriod).coerceIn(2,500), trendTrigger=trigger,
        pullbackEma=json.optInt("pullbackEma",d.pullbackEma).coerceIn(2,300),
        pullbackLookback=json.optInt("pullbackLookback",d.pullbackLookback).coerceIn(1,100),
        macdFast=json.optInt("macdFast",d.macdFast).coerceIn(2,100), macdSlow=json.optInt("macdSlow",d.macdSlow).coerceIn(3,200),
        macdSignal=json.optInt("macdSignal",d.macdSignal).coerceIn(2,100),
        supertrendPeriod=json.optInt("supertrendPeriod",d.supertrendPeriod).coerceIn(2,100),
        supertrendMult=json.optDouble("supertrendMult",d.supertrendMult).coerceIn(0.1,20.0),
        bbPeriod=json.optInt("bbPeriod",d.bbPeriod).coerceIn(2,200), bbK=json.optDouble("bbK",d.bbK).coerceIn(0.1,10.0),
        rsiPeriod=json.optInt("rsiPeriod",d.rsiPeriod).coerceIn(2,100),
        rsiOversold=json.optDouble("rsiOversold",d.rsiOversold).coerceIn(1.0,49.0),
        rsiOverbought=json.optDouble("rsiOverbought",d.rsiOverbought).coerceIn(51.0,99.0),
        donchianPeriod=json.optInt("donchianPeriod",d.donchianPeriod).coerceIn(2,300),
        volumeAvgPeriod=json.optInt("volumeAvgPeriod",d.volumeAvgPeriod).coerceIn(2,300),
        volumeMult=json.optDouble("volumeMult",d.volumeMult).coerceIn(0.1,20.0),
        requireVolume=json.optBoolean("requireVolume",d.requireVolume),
        sweepLookback=json.optInt("sweepLookback",d.sweepLookback).coerceIn(2,300),
        adxPeriod=json.optInt("adxPeriod",d.adxPeriod).coerceIn(2,100),
        adxTrend=json.optDouble("adxTrend",d.adxTrend).coerceIn(1.0,100.0),
        adxRange=json.optDouble("adxRange",d.adxRange).coerceIn(1.0,100.0),
        emaFast=json.optInt("emaFast",d.emaFast).coerceIn(2,100),
        emaSlow=json.optInt("emaSlow",d.emaSlow).coerceIn(3,300),
        minPayout=json.optInt("minPayout",d.minPayout).coerceIn(0,100)
    )
}
