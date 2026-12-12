package com.kienhoang.linguatap.data

import com.kienhoang.linguatap.lookup.DictionaryExample
import com.kienhoang.linguatap.lookup.DictionaryMeaning
import com.kienhoang.linguatap.util.hostOf
import com.kienhoang.linguatap.util.vocabularyId
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

/** A word or phrase saved from a page, with the meanings, examples and sentence it came from. */
internal data class SavedEntry(
    val id: String,
    val word: String,
    val ipa: String? = null,
    val meanings: List<DictionaryMeaning> = emptyList(),
    val examples: List<DictionaryExample> = emptyList(),
    /** The machine translation used when the dictionary had no entry, if any. */
    val translation: String? = null,
    /** The sentence on the page where the learner tapped the word. */
    val sentence: String? = null,
    val sentenceTranslation: String? = null,
    val sourceUrl: String? = null,
    val sourceTitle: String? = null,
    val savedAt: Long = 0L,
) {
    val isPhrase: Boolean get() = word.trim().contains(Regex("\\s+"))

    /** All meanings, grouped by part of speech, or the translation fallback. */
    val meaningSummary: String
        get() {
            val groups =
                meanings.mapNotNull { group ->
                    val text = group.meanings.joinToString("；").trim()
                    when {
                        text.isEmpty() -> null
                        group.partOfSpeech.isBlank() -> text
                        else -> "${group.partOfSpeech} $text"
                    }
                }
            return groups.joinToString("\n").ifBlank { translation.orEmpty() }.trim()
        }

    val sourceHost: String? get() = hostOf(sourceUrl)

    fun matches(query: String): Boolean {
        val needle = query.trim().lowercase(Locale.ROOT)
        if (needle.isEmpty()) return true
        val fields =
            listOf(
                word,
                ipa,
                meaningSummary,
                translation,
                sentence,
                sentenceTranslation,
                sourceTitle,
                sourceUrl,
            )
        if (fields.any { it?.lowercase(Locale.ROOT)?.contains(needle) == true }) return true
        return examples.any {
            it.english.lowercase(Locale.ROOT).contains(needle) ||
                it.chinese.lowercase(Locale.ROOT).contains(needle)
        }
    }
}

internal fun SavedEntry.toJson(): JSONObject =
    JSONObject().apply {
        put("word", word)
        put("ipa", ipa ?: JSONObject.NULL)
        put("translation", translation ?: JSONObject.NULL)
        put("sentence", sentence ?: JSONObject.NULL)
        put("sentenceTranslation", sentenceTranslation ?: JSONObject.NULL)
        put("sourceUrl", sourceUrl ?: JSONObject.NULL)
        put("sourceTitle", sourceTitle ?: JSONObject.NULL)
        put("savedAt", savedAt)
        put(
            "meanings",
            JSONArray().apply {
                meanings.forEach { group ->
                    put(
                        JSONObject().apply {
                            put("partOfSpeech", group.partOfSpeech)
                            put("meanings", JSONArray(group.meanings))
                        },
                    )
                }
            },
        )
        put(
            "examples",
            JSONArray().apply {
                examples.forEach { example ->
                    put(
                        JSONObject().apply {
                            put("english", example.english)
                            put("highlight", example.highlight ?: JSONObject.NULL)
                            put("chinese", example.chinese)
                        },
                    )
                }
            },
        )
    }

private fun JSONObject.nullableString(name: String): String? {
    val value = opt(name)
    if (value == null || value === JSONObject.NULL) return null
    return value.toString().trim().takeIf { it.isNotEmpty() }
}

internal fun savedEntryFromJson(raw: String): SavedEntry? =
    try {
        val json = JSONObject(raw)
        val word = json.optString("word").trim()
        if (word.isEmpty()) {
            null
        } else {
            val meanings =
                json.optJSONArray("meanings")?.let { array ->
                    (0 until array.length()).mapNotNull { index ->
                        val group = array.optJSONObject(index) ?: return@mapNotNull null
                        val list = group.optJSONArray("meanings") ?: return@mapNotNull null
                        val values =
                            (0 until list.length()).mapNotNull { itemIndex ->
                                list.optString(itemIndex).trim().takeIf { it.isNotEmpty() }
                            }
                        if (values.isEmpty()) null else DictionaryMeaning(group.optString("partOfSpeech"), values)
                    }
                }.orEmpty()
            val examples =
                json.optJSONArray("examples")?.let { array ->
                    (0 until array.length()).mapNotNull { index ->
                        val item = array.optJSONObject(index) ?: return@mapNotNull null
                        val english = item.optString("english").trim()
                        val chinese = item.optString("chinese").trim()
                        if (english.isEmpty() || chinese.isEmpty()) {
                            null
                        } else {
                            DictionaryExample(english, item.nullableString("highlight"), chinese)
                        }
                    }
                }.orEmpty()
            SavedEntry(
                id = vocabularyId(word),
                word = word,
                ipa = json.nullableString("ipa"),
                meanings = meanings,
                examples = examples,
                translation = json.nullableString("translation"),
                sentence = json.nullableString("sentence"),
                sentenceTranslation = json.nullableString("sentenceTranslation"),
                sourceUrl = json.nullableString("sourceUrl"),
                sourceTitle = json.nullableString("sourceTitle"),
                savedAt = json.optLong("savedAt", 0L),
            )
        }
    } catch (_: Exception) {
        null
    }
