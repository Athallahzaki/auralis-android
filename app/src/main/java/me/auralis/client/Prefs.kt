package me.auralis.client

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

/** Server address and API token, stored encrypted on-device. */
class Prefs(context: Context) {
    private val sp: SharedPreferences = createEncryptedPrefs(context)

    private fun createEncryptedPrefs(context: Context): SharedPreferences {
        fun open(): SharedPreferences {
            val key = MasterKey.Builder(context).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build()
            return EncryptedSharedPreferences.create(
                context, "secure_prefs", key,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            )
        }
        return try {
            open()
        } catch (e: Exception) {
            // Recover from invalidated Android Keystore keys instead of crash-looping on startup.
            Log.w("Prefs", "EncryptedSharedPreferences corrupted; resetting", e)
            context.deleteSharedPreferences("secure_prefs")
            open()
        }
    }

    var serverUrl: String
        get() = sp.getString("server", "") ?: ""
        set(v) { sp.edit().putString("server", v.trim().trimEnd('/')).apply() }

    var regKey: String
        get() = sp.getString("regKey", "") ?: ""
        set(v) { sp.edit().putString("regKey", v).apply() }

    var username: String
        get() = sp.getString("username", "") ?: ""
        set(v) { sp.edit().putString("username", v).apply() }

    /** "music" (YouTube Music) or "youtube" (regular YouTube). */
    var mode: String
        get() = sp.getString("mode", "music") ?: "music"
        set(v) { sp.edit().putString("mode", v).apply() }

    var token: String?
        get() = sp.getString("token", null)
        set(v) { sp.edit().apply { if (v == null) remove("token") else putString("token", v) }.apply() }

    var autoAddQueue: Boolean
        get() = sp.getBoolean("autoAddQueue", true)
        set(v) { sp.edit().putBoolean("autoAddQueue", v).apply() }

    var maxQueueSize: Int
        get() = sp.getInt("maxQueueSize", 50).coerceIn(10, 500)
        set(v) { sp.edit().putInt("maxQueueSize", v.coerceIn(10, 500)).apply() }

    val loggedIn: Boolean get() = !token.isNullOrEmpty()
}
