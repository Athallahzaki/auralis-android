package me.auralis.client

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import org.json.JSONArray

/** Server address, API token, appearance settings, and local search history. */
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

    var displayName: String
        get() = sp.getString("displayName", "") ?: ""
        set(v) { sp.edit().putString("displayName", v).apply() }

    var email: String
        get() = sp.getString("email", "") ?: ""
        set(v) { sp.edit().putString("email", v).apply() }

    var avatarUrl: String
        get() = sp.getString("avatarUrl", "") ?: ""
        set(v) { sp.edit().putString("avatarUrl", v).apply() }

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

    /** "system" | "light" | "dark" */
    var themeMode: String
        get() = sp.getString("themeMode", "system") ?: "system"
        set(v) { sp.edit().putString("themeMode", v).apply() }

    /** "dynamic" | "indigo" | "emerald" | "rose" | "amber" | "teal" */
    var colorScheme: String
        get() = sp.getString("colorScheme", "dynamic") ?: "dynamic"
        set(v) { sp.edit().putString("colorScheme", v).apply() }

    fun getSearchHistory(): List<String> {
        val raw = sp.getString("searchHistory", null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { arr.optString(it).takeIf { s -> s.isNotBlank() } }
        }.getOrDefault(emptyList())
    }

    fun addSearchHistory(query: String): List<String> {
        val q = query.trim()
        if (q.isEmpty()) return getSearchHistory()
        val next = (listOf(q) + getSearchHistory().filterNot { it.equals(q, ignoreCase = true) }).take(25)
        saveSearchHistory(next)
        return next
    }

    fun removeSearchHistory(query: String): List<String> {
        val next = getSearchHistory().filterNot { it.equals(query, ignoreCase = true) }
        saveSearchHistory(next)
        return next
    }

    fun clearSearchHistory(): List<String> {
        sp.edit().remove("searchHistory").apply()
        return emptyList()
    }

    private fun saveSearchHistory(list: List<String>) {
        val arr = JSONArray()
        list.forEach { arr.put(it) }
        sp.edit().putString("searchHistory", arr.toString()).apply()
    }

    fun clearProfile() {
        sp.edit().remove("displayName").remove("email").remove("avatarUrl").apply()
    }

    val loggedIn: Boolean get() = !token.isNullOrEmpty()
}
