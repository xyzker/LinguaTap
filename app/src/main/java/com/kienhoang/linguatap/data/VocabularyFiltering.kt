package com.kienhoang.linguatap.data

internal enum class VocabularyKind {
    ALL,
    WORDS,
    PHRASES,
}

/** Search across the word, its meanings, examples and saved sentence, then apply the kind filter. */
internal fun filterVocabulary(
    entries: List<SavedEntry>,
    query: String,
    kind: VocabularyKind,
): List<SavedEntry> =
    entries.filter { entry ->
        val kindMatches =
            when (kind) {
                VocabularyKind.ALL -> true
                VocabularyKind.WORDS -> !entry.isPhrase
                VocabularyKind.PHRASES -> entry.isPhrase
            }
        kindMatches && entry.matches(query)
    }
