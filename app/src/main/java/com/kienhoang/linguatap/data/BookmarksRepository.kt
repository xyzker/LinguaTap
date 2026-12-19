package com.kienhoang.linguatap.data

import android.content.Context
import com.kienhoang.linguatap.util.hostOf
import com.kienhoang.linguatap.util.isHttpUrl
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

/** A page the learner kept, like a Chrome bookmark: the address, its title and when it was added. */
private const val MAX_TITLE_CHARS = 300

internal data class Bookmark(
    val url: String,
    val title: String = "",
    val savedAt: Long = 0L,
) {
    val host: String? get() = hostOf(url)

    /** The title, or the host when a page never sent one. */
    val label: String get() = title.trim().ifBlank { host ?: url }
}

/** Bookmarks as stored in preferences: a JSON array of {url, title, savedAt}. */
internal fun bookmarksFromJson(raw: String?): List<Bookmark> {
    if (raw.isNullOrBlank()) return emptyList()
    val array = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
    return (0 until array.length())
        .mapNotNull { index ->
            val item = array.optJSONObject(index) ?: return@mapNotNull null
            val url = item.optString("url").trim()
            if (!isHttpUrl(url)) {
                null
            } else {
                Bookmark(
                    url = url,
                    title = item.optString("title").trim().take(MAX_TITLE_CHARS),
                    savedAt = item.optLong("savedAt", 0L),
                )
            }
        }.distinctBy { it.url }
}

internal fun bookmarksToJson(bookmarks: List<Bookmark>): String =
    JSONArray().apply {
        bookmarks.forEach { bookmark ->
            put(
                JSONObject().apply {
                    put("url", bookmark.url)
                    put("title", bookmark.title)
                    put("savedAt", bookmark.savedAt)
                },
            )
        }
    }.toString()

/** Returns [bookmarks] with the item at [fromIndex] moved to [toIndex]. */
internal fun moveBookmark(
    bookmarks: List<Bookmark>,
    fromIndex: Int,
    toIndex: Int,
): List<Bookmark> {
    if (fromIndex == toIndex || fromIndex !in bookmarks.indices || toIndex !in bookmarks.indices) {
        return bookmarks
    }
    val next = bookmarks.toMutableList()
    val moved = next.removeAt(fromIndex)
    next.add(toIndex, moved)
    return next
}

/** The bookmark list, kept in preferences. */
internal class BookmarksRepository(
    context: Context,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val preferences =
        context.applicationContext.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
    private val _bookmarks = MutableStateFlow(bookmarksFromJson(preferences.getString(KEY_BOOKMARKS, null)))
    val bookmarks = _bookmarks.asStateFlow()

    /** Adds [url] to the bookmarks, or removes it when it is already saved. */
    fun toggle(
        url: String,
        title: String,
    ): Boolean {
        val cleanUrl = url.trim()
        if (!isHttpUrl(cleanUrl)) return false
        val current = _bookmarks.value
        val existing = current.any { it.url == cleanUrl }
        val next =
            if (existing) {
                current.filterNot { it.url == cleanUrl }
            } else {
                listOf(Bookmark(cleanUrl, title.trim().take(MAX_TITLE_CHARS), now())) + current
            }
        publish(next)
        return !existing
    }

    fun delete(url: String) {
        val cleanUrl = url.trim()
        if (_bookmarks.value.none { it.url == cleanUrl }) return
        publish(_bookmarks.value.filterNot { it.url == cleanUrl })
    }

    /** Moves a bookmark to a new position in the list and saves the order. */
    fun move(fromIndex: Int, toIndex: Int) {
        val current = _bookmarks.value
        val next = moveBookmark(current, fromIndex, toIndex)
        if (next === current) return
        publish(next)
    }

    private fun publish(list: List<Bookmark>) {
        _bookmarks.value = list
        preferences.edit().putString(KEY_BOOKMARKS, bookmarksToJson(list)).apply()
    }

    private companion object {
        const val PREFERENCES = "bookmarks"
        const val KEY_BOOKMARKS = "pages"
    }
}
