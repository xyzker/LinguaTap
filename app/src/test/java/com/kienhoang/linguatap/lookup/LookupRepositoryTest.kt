package com.kienhoang.linguatap.lookup

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LookupRepositoryTest {
    private class FakeDictionary(private val result: DictionaryResult) : DictionaryClient {
        override suspend fun lookup(word: String): DictionaryResult = result
    }

    private val entry =
        DictionaryEntry(
            word = "word",
            ipa = "/wɜːrd/",
            meanings = listOf(DictionaryMeaning("n.", listOf("单词"))),
            examples = emptyList(),
        )

    @Test
    fun foundEntryComesFromYoudao() = runTest {
        val outcome = LookupRepository(FakeDictionary(DictionaryResult.Found(entry))).lookup("word")
        assertEquals(entry, outcome.entry)
        assertNull(outcome.problem)
    }

    @Test
    fun missingEntryIsReported() = runTest {
        val outcome = LookupRepository(FakeDictionary(DictionaryResult.NotFound)).lookup("word")
        assertNull(outcome.entry)
        assertEquals(LookupProblem.NOT_FOUND, outcome.problem)
    }

    @Test
    fun unreachableDictionaryIsReportedAsNetwork() = runTest {
        val outcome = LookupRepository(FakeDictionary(DictionaryResult.Unavailable)).lookup("word")
        assertNull(outcome.entry)
        assertEquals(LookupProblem.NETWORK, outcome.problem)
    }
}
