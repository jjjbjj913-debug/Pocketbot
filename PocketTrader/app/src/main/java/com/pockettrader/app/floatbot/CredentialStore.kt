package com.pockettrader.app.floatbot

import android.content.Context
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

/** Saves login details encrypted on this device only (Android Keystore + AES-256). */
class CredentialStore(context: Context) {

    private val prefs = EncryptedSharedPreferences.create(
        context,
        "secure_credentials",
        MasterKey.Builder(context).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build(),
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
    )

    fun save(login: String, password: String, server: String) {
        prefs.edit()
            .putString("login", login)
            .putString("password", password)
            .putString("server", server)
            .apply()
    }

    fun login(): String = prefs.getString("login", "") ?: ""
    fun password(): String = prefs.getString("password", "") ?: ""
    fun server(): String = prefs.getString("server", "") ?: ""
    fun hasCredentials(): Boolean = login().isNotEmpty() && password().isNotEmpty()

    fun clear() {
        prefs.edit().clear().apply()
    }
}
