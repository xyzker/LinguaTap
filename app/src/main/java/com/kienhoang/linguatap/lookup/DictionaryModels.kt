package com.kienhoang.linguatap.lookup

/** One part of speech's meanings, or a phrase's translations when [partOfSpeech] is blank. */
internal data class DictionaryMeaning(
    val partOfSpeech: String,
    val meanings: List<String>,
)

/** A bilingual example; [highlight] is the text the dictionary marked, else the looked-up word. */
internal data class DictionaryExample(
    val english: String,
    val highlight: String?,
    val chinese: String,
)

internal data class DictionaryEntry(
    val word: String,
    val ipa: String?,
    val meanings: List<DictionaryMeaning>,
    val examples: List<DictionaryExample>,
) {
    /** "adj. 最终的；最后的" lines for each part of speech. */
    fun summary(): String =
        meanings
            .map { group ->
                val joined = group.meanings.joinToString("；")
                if (group.partOfSpeech.isBlank()) joined else "${group.partOfSpeech} $joined"
            }.filter { it.isNotBlank() }
            .joinToString("\n")
            .trim()
}

/** Why a card has no meanings. */
internal enum class LookupProblem {
    NOT_FOUND,
    NETWORK,
    OFFLINE,
}

/** The dictionary answer. Youdao is the only dictionary the card uses. */
internal data class LookupOutcome(
    val entry: DictionaryEntry? = null,
    val problem: LookupProblem? = null,
)

/**
 * The dictionary call's answer. A missing entry and an unreachable server are different: the
 * first tries the translation fallback, the second tells the learner the connection failed.
 */
internal sealed interface DictionaryResult {
    data class Found(val entry: DictionaryEntry) : DictionaryResult

    data object NotFound : DictionaryResult

    data object Unavailable : DictionaryResult
}

internal interface DictionaryClient {
    suspend fun lookup(word: String): DictionaryResult
}

