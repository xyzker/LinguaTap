package com.kienhoang.linguatap.lookup

/**
 * The card's single entry point. Youdao's English → Chinese dictionary supplies the meanings,
 * IPA and bilingual examples, the same source dual-sub-replay uses for its word card. A missing
 * entry is reported honestly; no other translation engine is consulted.
 */
internal class LookupRepository(
    private val dictionary: DictionaryClient = YoudaoDictionary(),
) {
    suspend fun lookup(word: String): LookupOutcome =
        when (val result = dictionary.lookup(word)) {
            is DictionaryResult.Found -> LookupOutcome(entry = result.entry)
            DictionaryResult.NotFound -> LookupOutcome(problem = LookupProblem.NOT_FOUND)
            DictionaryResult.Unavailable -> LookupOutcome(problem = LookupProblem.NETWORK)
        }
}
