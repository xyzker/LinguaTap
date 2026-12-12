package com.kienhoang.linguatap.data

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val SAVED_AT_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")

/** A CSV cell: quoted only when it contains a comma, quote or line break. */
internal fun csvCell(value: String?): String {
    val text = value.orEmpty().replace("\r\n", "\n").replace('\r', '\n')
    if (text.none { it == ',' || it == '"' || it == '\n' }) return text
    return "\"${text.replace("\"", "\"\"")}\""
}

/**
 * The whole vocabulary book as CSV, with a UTF-8 BOM so Excel opens Chinese text correctly.
 * Examples and meanings keep their line breaks inside quoted cells.
 */
internal fun vocabularyCsv(
    entries: List<SavedEntry>,
    zoneId: ZoneId = ZoneId.systemDefault(),
): String {
    val header =
        listOf(
            "Word",
            "IPA",
            "Part of speech",
            "Meaning",
            "Examples",
            "Source sentence",
            "Source translation",
            "Source title",
            "Source URL",
            "Saved at",
        )
    val rows = mutableListOf(header.map(::csvCell).joinToString(","))
    for (entry in entries) {
        val partsOfSpeech = entry.meanings.mapNotNull { it.partOfSpeech.takeIf { it.isNotBlank() } }.distinct().joinToString("; ")
        val meanings =
            entry.meanings
                .flatMap { it.meanings }
                .distinct()
                .joinToString("; ")
                .ifBlank { entry.translation.orEmpty() }
        val examples =
            entry.examples.joinToString("\n") { example ->
                "${example.english}\n${example.chinese}"
            }
        val savedAt =
            runCatching {
                Instant.ofEpochMilli(entry.savedAt).atZone(zoneId).format(SAVED_AT_FORMAT)
            }.getOrDefault("")
        val row =
            listOf(
                entry.word,
                entry.ipa,
                partsOfSpeech,
                meanings,
                examples,
                entry.sentence,
                entry.sentenceTranslation,
                entry.sourceTitle,
                entry.sourceUrl,
                savedAt,
            )
        rows += row.map(::csvCell).joinToString(",")
    }
    return "\uFEFF" + rows.joinToString("\r\n") + "\r\n"
}
