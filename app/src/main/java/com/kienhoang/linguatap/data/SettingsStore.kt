package com.kienhoang.linguatap.data

import android.content.Context

/** Small, readable preferences; the vocabulary book deliberately lives in its own database. */
internal class SettingsStore(context: Context) {
    private val preferences = context.applicationContext.getSharedPreferences("settings", Context.MODE_PRIVATE)

    var learnMode: Boolean
        get() = preferences.getBoolean(KEY_LEARN_MODE, true)
        set(value) = preferences.edit().putBoolean(KEY_LEARN_MODE, value).apply()

    private companion object {
        const val KEY_LEARN_MODE = "learn_mode"
    }
}
