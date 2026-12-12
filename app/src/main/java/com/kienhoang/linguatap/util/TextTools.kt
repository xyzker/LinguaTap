package com.kienhoang.linguatap.util

import java.net.URI
import java.util.Locale

internal const val MAX_LOOKUP_CHARS = 80
internal const val MAX_LOOKUP_WORDS = 10

/** A word or phrase as the app looks it up: one line, no edge punctuation, at most 80 characters. */
internal fun cleanLookupText(raw: String): String {
    val collapsed = raw.replace(Regex("\\s+"), " ").trim()
    val stripped = collapsed.replace(Regex("^[^\\p{L}\\p{N}]+|[^\\p{L}\\p{N}]+$"), "")
    return stripped.take(MAX_LOOKUP_CHARS).trim()
}

/** The key that makes a saved word unique regardless of case and spacing. */
internal fun vocabularyId(word: String): String = "en:" + word.trim().replace(Regex("\\s+"), " ").lowercase(Locale.ROOT)

/** A page title on one line, cut to 200 characters. */
internal fun cleanPageTitle(title: String?): String? =
    title
        ?.replace(Regex("\\s+"), " ")
        ?.trim()
        ?.take(200)
        ?.takeIf { it.isNotEmpty() }

/** A sentence from a page: one line and short enough to translate. */
internal fun cleanPageSentence(raw: String?): String? =
    raw
        ?.replace(Regex("\\s+"), " ")
        ?.trim()
        ?.take(500)
        ?.takeIf { it.isNotEmpty() }

internal fun isPhrase(word: String): Boolean = word.trim().contains(Regex("\\s+"))

/** The display host of a saved source URL, without a leading www. */
internal fun hostOf(url: String?): String? {
    val raw = url?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    return runCatching {
        URI(raw).host?.removePrefix("www.")?.takeIf { it.isNotEmpty() }
    }.getOrNull()
}

internal fun isHttpUrl(url: String?): Boolean {
    val raw = url?.trim() ?: return false
    return raw.startsWith("http://", ignoreCase = true) || raw.startsWith("https://", ignoreCase = true)
}
