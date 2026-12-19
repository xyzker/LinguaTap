package com.kienhoang.linguatap.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BookmarkDataTest {
    private val page =
        Bookmark(
            url = "https://example.com/article",
            title = "An example article",
            savedAt = 1_700_000_000_000L,
        )

    @Test
    fun jsonRoundTripKeepsThePage() {
        val decoded = bookmarksFromJson(bookmarksToJson(listOf(page)))
        assertEquals(listOf(page), decoded)
    }

    @Test
    fun onlyWebPagesAndOneCopyOfEachAreKept() {
        val raw =
            """
            [
              {"url":"https://example.com/a","title":"A","savedAt":2},
              {"url":"https://example.com/a","title":"A again","savedAt":1},
              {"url":"file:///android_asset/home.html","title":"Local","savedAt":3},
              {"url":"javascript:alert(1)","title":"Script","savedAt":4},
              {"url":"https://example.com/b","title":"B","savedAt":5}
            ]
            """.trimIndent()
        val decoded = bookmarksFromJson(raw)
        assertEquals(listOf("https://example.com/a", "https://example.com/b"), decoded.map { it.url })
        assertEquals("A", decoded.first().title)
    }

    @Test
    fun emptyOrBrokenJsonIsAnEmptyList() {
        assertTrue(bookmarksFromJson(null).isEmpty())
        assertTrue(bookmarksFromJson("").isEmpty())
        assertTrue(bookmarksFromJson("not json").isEmpty())
        assertTrue(bookmarksFromJson("""{"url":"https://example.com"}""").isEmpty())
    }

    @Test
    fun labelFallsBackToTheHost() {
        assertEquals("example.com", Bookmark("https://www.example.com/path").label)
        assertEquals("My page", Bookmark("https://example.com", "My page").label)
    }

    @Test
    fun movingABookmarkChangesTheOrder() {
        val bookmarks =
            listOf(
                Bookmark("https://example.com/a", "A"),
                Bookmark("https://example.com/b", "B"),
                Bookmark("https://example.com/c", "C"),
            )
        assertEquals(listOf("B", "C", "A"), moveBookmark(bookmarks, 0, 2).map { it.title })
        assertEquals(listOf("C", "A", "B"), moveBookmark(bookmarks, 2, 0).map { it.title })
        assertEquals(bookmarks, moveBookmark(bookmarks, 1, 1))
        assertEquals(bookmarks, moveBookmark(bookmarks, -1, 2))
        assertEquals(bookmarks, moveBookmark(bookmarks, 0, 9))
    }
}
