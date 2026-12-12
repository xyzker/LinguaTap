package com.kienhoang.linguatap.data

import com.kienhoang.linguatap.lookup.DictionaryExample
import com.kienhoang.linguatap.lookup.DictionaryMeaning
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneId

class VocabularyDataTest {
    private val entry =
        SavedEntry(
            id = "en:word",
            word = "word, \"quoted\"",
            ipa = "/wɜːrd/",
            meanings = listOf(DictionaryMeaning("n.", listOf("单词", "话语"))),
            examples = listOf(DictionaryExample("A word is enough.", "word", "一个词就够了。")),
            sentence = "Tap a word.",
            sentenceTranslation = "点击一个词。",
            sourceUrl = "https://example.com/article",
            sourceTitle = "Example",
            savedAt = Instant.parse("2026-01-02T03:04:00Z").toEpochMilli(),
        )

    @Test
    fun csvIsQuotedAndHasABom() {
        assertEquals("\"a,b\"", csvCell("a,b"))
        assertEquals("\"a\"\"b\"", csvCell("a\"b"))
        assertEquals("plain", csvCell("plain"))
        val csv = vocabularyCsv(listOf(entry), ZoneId.of("UTC"))
        assertTrue(csv.startsWith("\uFEFFWord,IPA"))
        assertTrue(csv.contains("\"word, \"\"quoted\"\"\""))
        assertTrue(csv.contains("2026-01-02 03:04"))
        assertTrue(csv.contains("A word is enough."))
    }

    @Test
    fun jsonRoundTripKeepsTheCard() {
        val decoded = savedEntryFromJson(entry.toJson().toString())
        assertEquals(entry.word, decoded?.word)
        assertEquals(entry.ipa, decoded?.ipa)
        assertEquals(entry.meanings, decoded?.meanings)
        assertEquals(entry.examples, decoded?.examples)
        assertEquals(entry.sentence, decoded?.sentence)
        assertEquals(entry.sourceUrl, decoded?.sourceUrl)
        assertEquals(entry.savedAt, decoded?.savedAt)
        assertEquals("en:word, \"quoted\"", decoded?.id)
        assertNull(savedEntryFromJson("not json"))
    }

    @Test
    fun searchAndKindFiltersWork() {
        val phrase =
            SavedEntry(
                id = "en:give up",
                word = "give up",
                meanings = listOf(DictionaryMeaning("v.", listOf("放弃"))),
                savedAt = 2L,
            )
        val plainWord = entry.copy(word = "word", id = "en:word")
        val entries = listOf(plainWord, phrase)
        assertEquals(2, filterVocabulary(entries, "", VocabularyKind.ALL).size)
        assertEquals(1, filterVocabulary(entries, "", VocabularyKind.WORDS).size)
        assertEquals(1, filterVocabulary(entries, "", VocabularyKind.PHRASES).size)
        assertEquals(listOf(phrase), filterVocabulary(entries, "放弃", VocabularyKind.ALL))
        assertTrue(entry.matches("quoted"))
        assertTrue(entry.matches("一个词"))
    }
}
