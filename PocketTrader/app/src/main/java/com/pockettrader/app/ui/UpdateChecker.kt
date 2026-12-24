package com.pockettrader.app.ui
import android.content.Context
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

@Composable
fun UpdateChecker(engine: TradingEngine) {
    val context = LocalContext.current
    var update by remember { mutableStateOf<RemoteUpdate?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var appliedMessage by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        try {
            val latest = withContext(Dispatchers.IO) { fetchRemoteUpdate() }
            val applied = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt(APPLIED_VERSION, 0)
            if (latest != null && latest.version > applied) update = latest
        } catch (_: Exception) {
            // Remote updates are optional; offline operation remains available.
        }
    }
    update?.let { remote ->
        AlertDialog(
            onDismissRequest = { update = null },
            title = { Text(remote.title) },
            text = {
                androidx.compose.foundation.layout.Column {
                    Text("Version \${remote.version} is ready. Apply these changes inside PocketTrader without installing an APK?")
                    remote.notes.forEach { Text("• $it") }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    try {
                        engine.updateStrategy(remote.config)
                        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putInt(APPLIED_VERSION, remote.version).apply()
                        update = null
                        appliedMessage = "Remote update \${remote.version} applied. Strategy settings have been updated."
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
