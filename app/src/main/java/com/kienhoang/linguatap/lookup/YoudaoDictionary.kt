package com.kienhoang.linguatap.lookup

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.util.Locale
import java.util.concurrent.TimeUnit

/*
 * The English → Chinese word card's data: Youdao's public dictionary endpoint, the one the
 * dual-sub-replay app uses. It is not an official API and needs no key; its meanings are
 * Simplified Chinese. Only the word or phrase the learner tapped is sent.
 */
private const val MAX_YOUDAO_ENTRIES = 200

internal const val MAX_YOUDAO_RESPONSE_BYTES = 512 * 1024

private const val YOUDAO_WORD_API = "https://dict.youdao.com/jsonapi"

internal const val YOUDAO_DICTS =
    """{"count":99,"dicts":[["ec","expand_ec","blng_sents_part","simple","web_trans"]]}"""

private val PART_OF_SPEECH_PREFIX = Regex("""^\s*([A-Za-z][A-Za-z.&/-]{0,20})\.\s+(.+)$""")

private val KNOWN_PARTS_OF_SPEECH =
    setOf(
        "n", "v", "vt", "vi", "adj", "adv", "prep", "conj", "pron", "art", "num",
        "int", "interj", "aux", "modal", "abbr", "contr", "det", "part", "pl",
        "prefix", "suffix", "link-v", "comb",
    )

internal fun youdaoWordUrl(word: String): HttpUrl =
    YOUDAO_WORD_API
        .toHttpUrl()
        .newBuilder()
        .addQueryParameter("q", word.trim())
        .addQueryParameter("jsonversion", "2")
        .addQueryParameter("client", "mobile")
        .addQueryParameter("dicts", YOUDAO_DICTS)
        .build()

/** One field's strings: a lone string or an array of strings. */
private fun stringList(value: Any?): List<String> =
    when (value) {
        is String -> listOf(value)
        is JSONArray ->
            (0 until value.length()).mapNotNull { index ->
                when (val item = value.opt(index)) {
                    is String -> item
                    is JSONObject -> item.optString("i")
                    else -> null
                }
            }
        else -> emptyList()
    }.map { it.trim() }.filter { it.isNotEmpty() }

/** "adj. 最终的，最后的；极限的" → ("adj.", ["最终的，最后的", "极限的"]). */
internal fun parseDictionaryMeaningLine(rawLine: String): Pair<String, List<String>>? {
    val line = rawLine.trim()
    if (line.isEmpty()) return null
    val match = PART_OF_SPEECH_PREFIX.find(line)
    val prefix = match?.groupValues?.get(1)?.trim()
    val isPartOfSpeech =
        prefix != null &&
            prefix.lowercase(Locale.ROOT).split('&', '/', ',').map { it.trim().removeSuffix(".") }.all {
                it in KNOWN_PARTS_OF_SPEECH
            }
    val body = if (isPartOfSpeech) match.groupValues[2].trim() else line
    val meanings = splitDictionaryMeanings(body)
    if (meanings.isEmpty()) return null
    val partOfSpeech = if (isPartOfSpeech) prefix.orEmpty() + "." else ""
    return partOfSpeech to meanings
}

/** Splits meaning text at semicolons that are not inside brackets; commas stay inside a meaning. */
internal fun splitDictionaryMeanings(text: String): List<String> {
    val result = mutableListOf<String>()
    val current = StringBuilder()
    var depth = 0
    for (character in text) {
        when (character) {
            '(', '（', '[', '【' -> {
                depth++
                current.append(character)
            }
            ')', '）', ']', '】' -> {
                if (depth > 0) depth--
                current.append(character)
            }
            '；', ';' ->
                if (depth == 0) {
                    current.toString().trim().takeIf { it.isNotEmpty() }?.let { if (it !in result) result.add(it) }
                    current.clear()
                } else {
                    current.append(character)
                }
            else -> current.append(character)
        }
    }
    current.toString().trim().takeIf { it.isNotEmpty() }?.let { if (it !in result) result.add(it) }
    return result
}

private fun JSONObject.returnPhrase(): String? =
    when (val raw = opt("return-phrase")) {
        is JSONObject -> raw.optJSONObject("l")?.optString("i")?.takeIf { it.isNotBlank() }
        is String -> raw.takeIf { it.isNotBlank() }
        else -> null
    }

private fun JSONObject.firstWord(): JSONObject? = optJSONArray("word")?.optJSONObject(0)

private fun parseEcMeanings(ec: JSONObject?): List<DictionaryMeaning> {
    val trs = ec?.optJSONArray("trs") ?: return emptyList()
    val groups = LinkedHashMap<String, MutableList<String>>()
    for (index in 0 until trs.length()) {
        val tr = trs.optJSONObject(index)?.optJSONArray("tr") ?: continue
        for (trIndex in 0 until tr.length()) {
            val lines = tr.optJSONObject(trIndex)?.optJSONObject("l")?.opt("i")
            for (line in stringList(lines)) {
                val (partOfSpeech, meanings) = parseDictionaryMeaningLine(line) ?: continue
                val kept = groups.getOrPut(partOfSpeech) { mutableListOf() }
                for (meaning in meanings) if (meaning !in kept) kept.add(meaning)
            }
        }
    }
    return groups.map { (partOfSpeech, meanings) -> DictionaryMeaning(partOfSpeech, meanings) }
}

private fun parseWebMeanings(
    root: JSONObject,
    word: String,
): List<DictionaryMeaning> {
    val translations = root.optJSONObject("web_trans")?.optJSONArray("web-translation") ?: return emptyList()
    val lower = word.lowercase(Locale.ROOT)
    val all = (0 until translations.length()).mapNotNull { translations.optJSONObject(it) }
    val exact = all.filter { it.optString("key").lowercase(Locale.ROOT) == lower }
    val targets = exact.ifEmpty { all.take(1) }
    val meanings =
        targets
            .flatMap { item ->
                val trans = item.optJSONArray("trans") ?: return@flatMap emptyList()
                (0 until trans.length()).mapNotNull { index ->
                    trans
                        .optJSONObject(index)
                        ?.optString("value")
                        ?.let(::dictionaryPlainText)
                        ?.takeIf { it.isNotEmpty() }
                }
            }.distinct()
            .take(6)
    return if (meanings.isEmpty()) emptyList() else listOf(DictionaryMeaning("", meanings))
}

private val BOLD_TAG = Regex("<b>(.*?)</b>", RegexOption.IGNORE_CASE)
private val HTML_TAG = Regex("<[^>]*>")
private val ENTITY = Regex("&(#x?[0-9A-Fa-f]+|[A-Za-z]+);")

/** Text with Youdao's HTML tags removed and the common entities decoded. */
internal fun dictionaryPlainText(raw: String): String {
    val withoutTags = HTML_TAG.replace(raw, "")
    return ENTITY
        .replace(withoutTags) { match ->
            when (val name = match.groupValues[1]) {
                "amp" -> "&"
                "lt" -> "<"
                "gt" -> ">"
                "quot" -> "\""
                "apos" -> "'"
                "nbsp" -> " "
                else ->
                    if (name.startsWith("#")) {
                        val codePoint =
                            if (name.startsWith("#x", ignoreCase = true)) {
                                name.drop(2).toIntOrNull(16)
                            } else {
                                name.drop(1).toIntOrNull()
                            }
                        codePoint?.takeIf { Character.isValidCodePoint(it) }?.let { String(Character.toChars(it)) } ?: match.value
                    } else {
                        match.value
                    }
            }
        }.trim()
}

private fun dictionaryHighlight(raw: String): String? =
    BOLD_TAG
        .find(raw)
        ?.groupValues
        ?.get(1)
        ?.let(::dictionaryPlainText)
        ?.takeIf { it.isNotEmpty() }

private fun parseExamples(
    root: JSONObject,
    word: String,
): List<DictionaryExample> {
    val pairs = root.optJSONObject("blng_sents_part")?.optJSONArray("sentence-pair") ?: return emptyList()
    val examples = mutableListOf<DictionaryExample>()
    for (index in 0 until pairs.length()) {
        if (examples.size >= 2) break
        val pair = pairs.optJSONObject(index) ?: continue
        val rich = pair.optString("sentence-eng")
        val english = pair.optString("sentence").trim().ifEmpty { dictionaryPlainText(rich) }
        val chinese = pair.optString("sentence-translation").trim()
        if (english.isEmpty() || chinese.isEmpty()) continue
        examples.add(DictionaryExample(english, dictionaryHighlight(rich) ?: word, chinese))
    }
    return examples
}

internal fun formatIpa(raw: String?): String? {
    val text = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    if ((text.startsWith("/") && text.endsWith("/")) || (text.startsWith("[") && text.endsWith("]"))) return text
    return "/$text/"
}

/** The Youdao word entry in [raw], or null when it has no Chinese meanings. */
internal fun parseYoudaoEntry(raw: String): DictionaryEntry? {
    val root =
        try {
            JSONObject(raw)
        } catch (_: Exception) {
            return null
        }
    val ec = root.optJSONObject("ec")?.firstWord()
    val simple = root.optJSONObject("simple")?.firstWord()
    val word =
        ec?.returnPhrase()
            ?: simple?.returnPhrase()
            ?: root.optString("input").trim().takeIf { it.isNotEmpty() }
            ?: return null
    val meanings = parseEcMeanings(ec).ifEmpty { parseWebMeanings(root, word) }
    if (meanings.isEmpty()) return null
    val ipa = formatIpa(ec?.optString("usphone") ?: simple?.optString("usphone"))
    return DictionaryEntry(word, ipa, meanings, parseExamples(root, word))
}

/** Reads at most [maxBytes]; null when the answer is larger. */
private fun readLimited(
    input: InputStream,
    maxBytes: Int,
): ByteArray? {
    val output = ByteArrayOutputStream(minOf(maxBytes, 16 * 1024))
    val buffer = ByteArray(8 * 1024)
    var total = 0
    while (true) {
        val read = input.read(buffer)
        if (read < 0) break
        if (read == 0) continue
        if (total + read > maxBytes) return null
        output.write(buffer, 0, read)
        total += read
    }
    return output.toByteArray()
}

/** Looks up English words and phrases in Youdao, with an in-memory cache for the app run. */
internal class YoudaoDictionary(
    private val client: OkHttpClient = defaultDictionaryClient(),
    private val maxEntries: Int = MAX_YOUDAO_ENTRIES,
) : DictionaryClient {
    private val cache =
        object : LinkedHashMap<String, DictionaryEntry>(maxEntries, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, DictionaryEntry>?): Boolean = size > maxEntries
        }
    private val lock = Any()

    override suspend fun lookup(word: String): DictionaryResult {
        val query = word.trim()
        if (query.isEmpty()) return DictionaryResult.NotFound
        val key = query.lowercase(Locale.ROOT)
        synchronized(lock) { cache[key] }?.let { return DictionaryResult.Found(it) }
        return when (val result = withContext(Dispatchers.IO) { fetch(query) }) {
            is DictionaryResult.Found -> {
                synchronized(lock) { cache[key] = result.entry }
                result
            }
            else -> result
        }
    }

    private fun fetch(query: String): DictionaryResult {
        val request =
            Request
                .Builder()
                .url(youdaoWordUrl(query))
                .header("Accept", "application/json")
                .get()
                .build()
        return try {
            client.newCall(request).execute().use { response ->
                if (response.code == 404) return DictionaryResult.NotFound
                if (!response.isSuccessful) return DictionaryResult.Unavailable
                val body = response.body ?: return DictionaryResult.Unavailable
                if (body.contentLength() > MAX_YOUDAO_RESPONSE_BYTES) return DictionaryResult.Unavailable
                val bytes = body.byteStream().use { readLimited(it, MAX_YOUDAO_RESPONSE_BYTES) } ?: return DictionaryResult.Unavailable
                val entry = parseYoudaoEntry(bytes.toString(Charsets.UTF_8))
                if (entry == null) DictionaryResult.NotFound else DictionaryResult.Found(entry)
            }
        } catch (_: IOException) {
            DictionaryResult.Unavailable
        } catch (_: Exception) {
            // A malformed reply is a missing dictionary entry, never a crashed word card.
            DictionaryResult.NotFound
        }
    }
}

private fun defaultDictionaryClient(): OkHttpClient =
    OkHttpClient
        .Builder()
        .connectTimeout(4, TimeUnit.SECONDS)
        .readTimeout(6, TimeUnit.SECONDS)
        .callTimeout(8, TimeUnit.SECONDS)
        // The dictionary host is the only one written to; a redirect must not take the word elsewhere.
        .followRedirects(false)
        .followSslRedirects(false)
        .build()
