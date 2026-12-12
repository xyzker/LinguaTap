package com.kienhoang.linguatap.web

import android.webkit.JavascriptInterface
import androidx.annotation.Keep

/**
 * The only thing a page can call. It forwards bounded JSON to the app and exposes no files,
 * settings, network calls or navigation: a hostile page can open a lookup card, nothing more.
 */
@Keep
internal class LookupBridge(
    private val handler: (String) -> Unit,
) {
    @Keep
    @JavascriptInterface
    fun onLookup(payload: String) {
        if (payload.isEmpty() || payload.length > 20_000) return
        handler(payload)
    }
}
