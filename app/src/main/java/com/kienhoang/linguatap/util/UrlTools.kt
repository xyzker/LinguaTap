package com.kienhoang.linguatap.util

import java.net.URLEncoder
import java.util.Locale

/** The page bundled in assets; it is the browser's home screen. */
internal const val HOME_URL = "file:///android_asset/home.html"

private const val SEARCH_BASE = "https://www.bing.com/search?q="

/** Only explicit http(s):// addresses are loaded; anything else typed in the bar is a search. */
private val WEB_SCHEME = Regex("^([a-zA-Z][a-zA-Z0-9+.-]*)://")

/** File extensions that are far more likely to be a search than a host name. */
private val FILE_EXTENSIONS =
    setOf(
        "js", "ts", "py", "md", "txt", "html", "htm", "css", "json", "xml",
        "zip", "rar", "png", "jpg", "jpeg", "gif", "webp", "svg", "mp4", "mp3", "pdf",
    )

private val IPV4 = Regex("^\\d{1,3}(\\.\\d{1,3}){3}(:\\d+)?(/.*)?$")

internal fun isHomeUrl(url: String?): Boolean = url == null || url == HOME_URL

/** What the address bar shows: nothing on the bundled home page. */
internal fun displayAddress(url: String?): String = if (isHomeUrl(url)) "" else url.orEmpty()

/**
 * Turns what was typed in the address bar into a URL. Text with spaces, a non-web scheme or no
 * likely host name becomes a Bing search; a bare host gets https.
 */
internal fun normalizeAddress(input: String): String {
    val text = input.trim()
    if (text.isEmpty()) return HOME_URL

    val scheme = WEB_SCHEME.find(text)?.groupValues?.get(1)?.lowercase(Locale.ROOT)
    if (scheme != null) {
        return if (scheme == "http" || scheme == "https") text else searchUrl(text)
    }

    // A typed non-web scheme (mailto:, javascript:, intent:, …) is never a host; a host with a
    // port such as example.com:8080 is, because the part before the colon contains a dot.
    val colonPrefix = Regex("^([A-Za-z][A-Za-z0-9+.-]*):").find(text)?.groupValues?.get(1)
    if (colonPrefix != null && !colonPrefix.contains('.') && !text.startsWith("localhost:", ignoreCase = true)) {
        return searchUrl(text)
    }

    val firstPart = text.substringBefore('/').substringBefore('?').substringBefore('#')
    val hostCandidate = firstPart.substringBefore(':')
    val tld = hostCandidate.substringAfterLast('.', "").lowercase(Locale.ROOT)
    val looksLikeHost =
        text.none { it.isWhitespace() } &&
            (
                text.contains('.') ||
                    text.startsWith("localhost", ignoreCase = true) ||
                    IPV4.matches(text)
            ) &&
            hostCandidate.isNotEmpty() &&
            !hostCandidate.startsWith('.') &&
            !hostCandidate.endsWith('.') &&
            tld !in FILE_EXTENSIONS
    return if (looksLikeHost) "https://$text" else searchUrl(text)
}

internal fun searchUrl(query: String): String =
    SEARCH_BASE + URLEncoder.encode(query.trim(), Charsets.UTF_8.name())

/** URLs from the app's intent filters only: an address typed in the bar goes through normalizeAddress. */
internal fun isIncomingWebUrl(url: String?): Boolean = isHttpUrl(url)
