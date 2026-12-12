package com.kienhoang.linguatap.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** The tabs that were open when the app was last used. */
internal data class BrowserSession(
    val urls: List<String>,
    val activeIndex: Int,
)

/** Small, readable preferences; the vocabulary book deliberately lives in its own database. */
internal class SettingsStore(context: Context) {
    private val preferences = context.applicationContext.getSharedPreferences("settings", Context.MODE_PRIVATE)

    var learnMode: Boolean
        get() = preferences.getBoolean(KEY_LEARN_MODE, true)
        set(value) = preferences.edit().putBoolean(KEY_LEARN_MODE, value).apply()

    /** Remembers the open tabs so a cold start comes back to the same pages, like a browser. */
    fun saveSession(
        urls: List<String>,
        activeIndex: Int,
    ) {
        val clean = urls.map { it.trim() }.filter { it.isNotEmpty() }.take(MAX_SESSION_TABS)
        if (clean.isEmpty()) return
        val payload =
            JSONObject()
                .put("urls", JSONArray(clean))
                .put("active", activeIndex.coerceIn(0, clean.lastIndex))
        preferences.edit().putString(KEY_SESSION, payload.toString()).apply()
    }

    fun restoredSession(): BrowserSession? {
        val raw = preferences.getString(KEY_SESSION, null) ?: return null
        return runCatching {
            val json = JSONObject(raw)
            val array = json.optJSONArray("urls") ?: return null
            val urls =
                (0 until array.length())
                    .mapNotNull { index -> array.optString(index).trim().takeIf { it.isNotEmpty() } }
                    .take(MAX_SESSION_TABS)
            if (urls.isEmpty()) null else BrowserSession(urls, json.optInt("active", 0))
        }.getOrNull()
    }

    private companion object {
        const val KEY_LEARN_MODE = "learn_mode"
        const val KEY_SESSION = "session"
        const val MAX_SESSION_TABS = 20
    }
}
