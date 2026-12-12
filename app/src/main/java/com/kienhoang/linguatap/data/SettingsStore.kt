package com.kienhoang.linguatap.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** The tabs that were open when the app was last used, with each tab's zoom level. */
internal data class BrowserSession(
    val urls: List<String>,
    val zooms: List<Int>,
    val activeIndex: Int,
) {
    fun zoomAt(index: Int): Int = zooms.getOrNull(index) ?: DEFAULT_ZOOM_PERCENT
}

/** The zoom a fresh tab starts at, as a percentage. */
internal const val DEFAULT_ZOOM_PERCENT = 100

private const val MIN_ZOOM_PERCENT = 10
private const val MAX_ZOOM_PERCENT = 1000

/** Small, readable preferences; the vocabulary book deliberately lives in its own database. */
internal class SettingsStore(context: Context) {
    private val preferences = context.applicationContext.getSharedPreferences("settings", Context.MODE_PRIVATE)

    var learnMode: Boolean
        get() = preferences.getBoolean(KEY_LEARN_MODE, true)
        set(value) = preferences.edit().putBoolean(KEY_LEARN_MODE, value).apply()

    /** Full screen is a reading preference, so it survives leaving and reopening the app. */
    var fullscreen: Boolean
        get() = preferences.getBoolean(KEY_FULLSCREEN, false)
        set(value) = preferences.edit().putBoolean(KEY_FULLSCREEN, value).apply()

    /** Remembers the open tabs so a cold start comes back to the same pages, like a browser. */
    fun saveSession(
        urls: List<String>,
        zooms: List<Int>,
        activeIndex: Int,
    ) {
        val clean =
            urls
                .mapIndexed { index, url ->
                    url.trim() to
                        zooms.getOrElse(index) { DEFAULT_ZOOM_PERCENT }
                            .coerceIn(MIN_ZOOM_PERCENT, MAX_ZOOM_PERCENT)
                }
                .filter { it.first.isNotEmpty() }
                .take(MAX_SESSION_TABS)
        if (clean.isEmpty()) return
        val payload =
            JSONObject()
                .put("urls", JSONArray(clean.map { it.first }))
                .put("zooms", JSONArray(clean.map { it.second }))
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
            if (urls.isEmpty()) return null
            // Older sessions have no zoom list; those tabs simply start at 100%.
            val zoomArray = json.optJSONArray("zooms")
            val zooms =
                urls.indices.map { index ->
                    (zoomArray?.optInt(index, DEFAULT_ZOOM_PERCENT) ?: DEFAULT_ZOOM_PERCENT)
                        .coerceIn(MIN_ZOOM_PERCENT, MAX_ZOOM_PERCENT)
                }
            BrowserSession(urls, zooms, json.optInt("active", 0))
        }.getOrNull()
    }

    private companion object {
        const val KEY_LEARN_MODE = "learn_mode"
        const val KEY_FULLSCREEN = "fullscreen"
        const val KEY_SESSION = "session"
        const val MAX_SESSION_TABS = 20
    }
}
