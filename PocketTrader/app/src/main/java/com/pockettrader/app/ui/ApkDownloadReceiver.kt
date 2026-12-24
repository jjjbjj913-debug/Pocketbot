package com.pockettrader.app.ui

import android.app.DownloadManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.widget.Toast

class ApkDownloadReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != DownloadManager.ACTION_DOWNLOAD_COMPLETE) return
        val id = intent.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1L)
        val prefs = context.getSharedPreferences("pockettrader_apk_update", Context.MODE_PRIVATE)
        if (id <= 0L || id != prefs.getLong("pending_download_id", -2L)) return

        val manager = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        val query = DownloadManager.Query().setFilterById(id)
        manager.query(query).use { cursor ->
            if (!cursor.moveToFirst()) {
                Toast.makeText(context, "Update download could not be found.", Toast.LENGTH_LONG).show()
                return
            }
            val status = cursor.getInt(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
            if (status != DownloadManager.STATUS_SUCCESSFUL) {
                val reason = cursor.getInt(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_REASON))
                Toast.makeText(context, "Update download failed (code $reason). Please try again.", Toast.LENGTH_LONG).show()
                prefs.edit().remove("pending_download_id").apply()
                return
            }
        }

        val apkUri = manager.getUriForDownloadedFile(id)
        if (apkUri == null) {
            Toast.makeText(context, "Downloaded APK could not be opened. Please download again.", Toast.LENGTH_LONG).show()
            prefs.edit().remove("pending_download_id").apply()
            return
        }
        val installIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(apkUri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            context.startActivity(installIntent)
        } catch (_: Exception) {
            Toast.makeText(context, "Android could not open the APK installer. Open Downloads and tap pockettrader-update.apk.", Toast.LENGTH_LONG).show()
        } finally {
            prefs.edit().remove("pending_download_id").apply()
        }
    }
}
