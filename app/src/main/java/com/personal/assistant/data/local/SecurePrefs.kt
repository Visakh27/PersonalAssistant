package com.personal.assistant.data.local

import android.content.Context
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

class SecurePrefs(context: Context) {

    private val masterKey = MasterKey.Builder(context.applicationContext)
        .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
        .build()

    private val prefs = EncryptedSharedPreferences.create(
        context.applicationContext,
        "assistant_secure_prefs",
        masterKey,
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
    )

    var gmailAddress: String
        get() = prefs.getString(KEY_GMAIL_ADDRESS, "") ?: ""
        set(value) = prefs.edit().putString(KEY_GMAIL_ADDRESS, value.trim()).apply()

    var gmailAppPassword: String
        get() = prefs.getString(KEY_GMAIL_APP_PASSWORD, "") ?: ""
        set(value) = prefs.edit().putString(KEY_GMAIL_APP_PASSWORD, value.replace(" ", "")).apply()

    var allowedNotificationPackages: Set<String>
        get() = prefs.getStringSet(KEY_ALLOWED_PACKAGES, DEFAULT_PACKAGES) ?: DEFAULT_PACKAGES
        set(value) = prefs.edit().putStringSet(KEY_ALLOWED_PACKAGES, value).apply()

    var autoLogThreshold: Float
        get() = prefs.getFloat(KEY_AUTO_LOG_THRESHOLD, 0.78f)
        set(value) = prefs.edit().putFloat(KEY_AUTO_LOG_THRESHOLD, value).apply()

    companion object {
        private const val KEY_GMAIL_ADDRESS = "gmail_address"
        private const val KEY_GMAIL_APP_PASSWORD = "gmail_app_password"
        private const val KEY_ALLOWED_PACKAGES = "allowed_notif_packages"
        private const val KEY_AUTO_LOG_THRESHOLD = "auto_log_threshold"

        val DEFAULT_PACKAGES = setOf(
            "com.whatsapp",
            "org.telegram.messenger",
            "com.google.android.apps.messaging",
            "com.google.android.apps.nbu.paisa.user", // Google Pay
            "com.phonepe.app",
            "net.one97.paytm",
            "in.org.npci.upiapp"
        )
    }
}
