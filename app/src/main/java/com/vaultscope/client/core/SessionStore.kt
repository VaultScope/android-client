package com.vaultscope.client.core

import android.content.Context
import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.core.content.edit
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Stores the session token encrypted with an AES-256-GCM key that never leaves the Android Keystore
 * (hardware-backed where the device supports it). The key and token are excluded from backups, so a
 * session never moves to another device.
 */
class SessionStore(context: Context) {
    private val prefs: SharedPreferences = context.getSharedPreferences("session", Context.MODE_PRIVATE)
    private val settings: SharedPreferences = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    var token: String?
        get() = prefs.getString(TOKEN, null)?.let(::decrypt)
        set(value) {
            prefs.edit {
                if (value == null) remove(TOKEN) else putString(TOKEN, encrypt(value))
            }
        }

    var appLockEnabled: Boolean
        get() = settings.getBoolean(APP_LOCK, false)
        set(value) = settings.edit { putBoolean(APP_LOCK, value) }

    /** Background checks for account changes that post notifications. On unless turned off. */
    var notificationsEnabled: Boolean
        get() = settings.getBoolean(NOTIFICATIONS, true)
        set(value) = settings.edit { putBoolean(NOTIFICATIONS, value) }

    /** Whether the app has asked for the notification permission after the first sign-in. */
    var askedForNotifications: Boolean
        get() = settings.getBoolean(ASKED_NOTIFICATIONS, false)
        set(value) = settings.edit { putBoolean(ASKED_NOTIFICATIONS, value) }

    private fun key(): SecretKey {
        val keyStore = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        (keyStore.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return generator.generateKey()
    }

    private fun encrypt(plain: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val sealed = cipher.iv + cipher.doFinal(plain.toByteArray())
        return Base64.encodeToString(sealed, Base64.NO_WRAP)
    }

    private fun decrypt(stored: String): String? = try {
        val sealed = Base64.decode(stored, Base64.NO_WRAP)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, sealed, 0, IV_LENGTH))
        String(cipher.doFinal(sealed, IV_LENGTH, sealed.size - IV_LENGTH))
    } catch (e: Exception) {
        // A missing or replaced key (for example after a device reset) means the session is gone.
        prefs.edit { remove(TOKEN) }
        null
    }

    private companion object {
        const val KEYSTORE = "AndroidKeyStore"
        const val ALIAS = "vaultscope.session"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val IV_LENGTH = 12
        const val TOKEN = "token"
        const val APP_LOCK = "app_lock"
        const val NOTIFICATIONS = "notifications"
        const val ASKED_NOTIFICATIONS = "asked_notifications"
    }
}
