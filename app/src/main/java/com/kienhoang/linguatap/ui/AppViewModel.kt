package com.kienhoang.linguatap.ui

import android.app.Application
import androidx.annotation.StringRes
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.kienhoang.linguatap.R
import com.kienhoang.linguatap.data.BookmarksRepository
import com.kienhoang.linguatap.data.BrowserSession
import com.kienhoang.linguatap.data.SavedEntry
import com.kienhoang.linguatap.data.SettingsStore
import com.kienhoang.linguatap.data.VocabularyRepository
import com.kienhoang.linguatap.lookup.DictionaryEntry
import com.kienhoang.linguatap.lookup.LookupOutcome
import com.kienhoang.linguatap.lookup.LookupProblem
import com.kienhoang.linguatap.lookup.LookupRepository
import com.kienhoang.linguatap.speech.Pronouncer
import com.kienhoang.linguatap.util.MAX_LOOKUP_CHARS
import com.kienhoang.linguatap.util.MAX_LOOKUP_WORDS
import com.kienhoang.linguatap.util.cleanLookupText
import com.kienhoang.linguatap.util.cleanPageSentence
import com.kienhoang.linguatap.util.cleanPageTitle
import com.kienhoang.linguatap.util.isHttpUrl
import com.kienhoang.linguatap.util.isOnline
import com.kienhoang.linguatap.util.vocabularyId
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.json.JSONObject

internal enum class AppScreen {
    BROWSER,
    VOCABULARY,
}

/** A URL from an external intent; [nonce] makes two visits to the same URL distinct events. */
internal data class UrlRequest(
    val url: String,
    val nonce: Long = System.nanoTime(),
)

/** The tapped word's viewport box in CSS pixels, used to float the card beside it. */
internal data class LookupAnchor(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
    val viewportWidth: Float,
    val viewportHeight: Float,
)

internal data class LookupUiState(
    val visible: Boolean = false,
    val query: String = "",
    val displayWord: String = "",
    val loading: Boolean = false,
    val entry: DictionaryEntry? = null,
    val problem: LookupProblem? = null,
    val contextSentence: String? = null,
    val sourceUrl: String? = null,
    val sourceTitle: String? = null,
    val savedId: String = "",
    val anchor: LookupAnchor? = null,
)

internal sealed interface UiEvent {
    data class Message(@StringRes val text: Int) : UiEvent
}

/** Parsed page-side payload; every field is bounded before it reaches the UI or storage. */
private data class LookupPayload(
    val word: String,
    val sentence: String?,
    val url: String?,
    val title: String?,
    val anchor: LookupAnchor?,
)

internal class AppViewModel(application: Application) : AndroidViewModel(application) {
    private val settings = SettingsStore(application)
    private val vocabulary = VocabularyRepository(application)
    private val bookmarks = BookmarksRepository(application)
    private val pronouncer = Pronouncer(application)
    private val lookups = LookupRepository()

    private val _screen = MutableStateFlow(AppScreen.BROWSER)
    val screen = _screen.asStateFlow()

    private val _learnMode = MutableStateFlow(settings.learnMode)
    val learnMode = _learnMode.asStateFlow()

    private val _fullscreen = MutableStateFlow(settings.fullscreen)
    val fullscreen = _fullscreen.asStateFlow()

    private val _lookup = MutableStateFlow(LookupUiState())
    val lookup = _lookup.asStateFlow()

    val vocabularyEntries = vocabulary.entries

    /** Saved page bookmarks in the user's chosen order. */
    val bookmarkPages = bookmarks.bookmarks

    private val _openUrl = MutableStateFlow<UrlRequest?>(null)
    val openUrlRequest = _openUrl.asStateFlow()

    private val _events = MutableSharedFlow<UiEvent>(extraBufferCapacity = 8)
    val events = _events.asSharedFlow()

    private var lookupJob: Job? = null

    init {
        viewModelScope.launch { vocabulary.refresh() }
    }

    fun toggleLearnMode() {
        val enabled = !_learnMode.value
        _learnMode.value = enabled
        settings.learnMode = enabled
        message(if (enabled) R.string.learn_mode_hint else R.string.learn_mode_off_hint)
    }

    /** Persists full screen immediately so it is still on after a cold start. */
    fun setFullscreen(enabled: Boolean) {
        if (_fullscreen.value == enabled) return
        _fullscreen.value = enabled
        settings.fullscreen = enabled
    }

    fun openVocabulary() {
        closeLookup()
        _screen.value = AppScreen.VOCABULARY
    }

    fun closeVocabulary() {
        _screen.value = AppScreen.BROWSER
    }

    fun requestOpenUrl(url: String) {
        if (!isHttpUrl(url)) return
        closeLookup()
        _openUrl.value = UrlRequest(url)
        _screen.value = AppScreen.BROWSER
    }

    fun consumeOpenUrl(request: UrlRequest) {
        if (_openUrl.value == request) _openUrl.value = null
    }

    /** Called from the WebView bridge, on the JavaScript thread. */
    fun openLookup(payload: String) {
        val parsed = parsePayload(payload) ?: return
        val word = cleanLookupText(parsed.word)
        if (word.isEmpty() || word.none { it.isLetter() }) {
            message(R.string.english_only)
            return
        }
        if (word.length > MAX_LOOKUP_CHARS || word.split(Regex("\\s+")).size > MAX_LOOKUP_WORDS) {
            message(R.string.selection_too_long)
            return
        }
        startLookup(
            word = word,
            sentence = parsed.sentence,
            sourceUrl = parsed.url?.takeIf { isHttpUrl(it) },
            sourceTitle = parsed.title,
            anchor = parsed.anchor,
        )
    }

    fun retryLookup() {
        val state = _lookup.value
        if (!state.visible || state.query.isBlank()) return
        startLookup(state.query, state.contextSentence, state.sourceUrl, state.sourceTitle, state.anchor)
    }

    fun closeLookup() {
        lookupJob?.cancel()
        lookupJob = null
        pronouncer.stop()
        _lookup.value = LookupUiState()
    }

    fun speak(text: String) {
        if (!pronouncer.speak(text)) message(R.string.pronunciation_unavailable)
    }

    fun saveCurrentLookup() {
        val state = _lookup.value
        if (!state.visible || state.loading) return
        val word = state.displayWord.ifBlank { state.query }.trim()
        if (word.isEmpty()) return
        val entry =
            SavedEntry(
                id = vocabularyId(word),
                word = word,
                ipa = state.entry?.ipa,
                meanings = state.entry?.meanings.orEmpty(),
                examples = state.entry?.examples.orEmpty(),
                sentence = state.contextSentence,
                sourceUrl = state.sourceUrl,
                sourceTitle = state.sourceTitle,
                savedAt = 0L,
            )
        viewModelScope.launch {
            vocabulary.save(entry)
            _lookup.update { if (it.visible) it.copy(displayWord = word, savedId = entry.id) else it }
            message(R.string.added_to_vocabulary)
        }
    }

    fun deleteSaved(entry: SavedEntry) {
        viewModelScope.launch {
            vocabulary.delete(entry.id)
            message(R.string.removed_from_vocabulary)
        }
    }

    fun openSourcePage(url: String?) {
        if (url == null || !isHttpUrl(url)) return
        requestOpenUrl(url)
    }

    /** Adds the current page to the bookmarks, or removes it when the star is already filled. */
    fun toggleBookmark(
        url: String,
        title: String,
    ) {
        if (!isHttpUrl(url)) return
        val added = bookmarks.toggle(url, title)
        message(if (added) R.string.bookmark_added else R.string.bookmark_removed)
    }

    fun deleteBookmark(url: String) {
        bookmarks.delete(url)
        message(R.string.bookmark_removed)
    }

    /** Saves a dragged bookmark's new position in the list. */
    fun moveBookmark(fromIndex: Int, toIndex: Int) {
        bookmarks.move(fromIndex, toIndex)
    }

    fun restoredSession(): BrowserSession? = settings.restoredSession()

    fun saveSession(
        urls: List<String>,
        zooms: List<Int>,
        activeIndex: Int,
    ) {
        settings.saveSession(urls, zooms, activeIndex)
    }

    fun notify(@StringRes text: Int) {
        message(text)
    }

    private fun message(@StringRes text: Int) {
        _events.tryEmit(UiEvent.Message(text))
    }

    private fun startLookup(
        word: String,
        sentence: String?,
        sourceUrl: String?,
        sourceTitle: String?,
        anchor: LookupAnchor?,
    ) {
        lookupJob?.cancel()
        pronouncer.stop()
        val cleanSentence = cleanPageSentence(sentence)
        val cleanUrl = sourceUrl?.takeIf { isHttpUrl(it) }
        val cleanTitle = cleanPageTitle(sourceTitle)
        _lookup.value =
            LookupUiState(
                visible = true,
                query = word,
                displayWord = word,
                loading = true,
                contextSentence = cleanSentence,
                sourceUrl = cleanUrl,
                sourceTitle = cleanTitle,
                savedId = vocabularyId(word),
                anchor = anchor,
            )
        // The point of a tap is to hear the word: speak it as soon as the card appears.
        // A failed auto-speak is silent; tapping the speaker reports the missing voice.
        pronouncer.speak(word)
        lookupJob =
            viewModelScope.launch {
                val outcome = lookups.lookup(word)
                updateLookupResult(word, outcome)
            }
    }

    private fun updateLookupResult(
        query: String,
        outcome: LookupOutcome,
    ) {
        val application = getApplication<Application>()
        val problem =
            when {
                outcome.problem == null -> null
                !isOnline(application) -> LookupProblem.OFFLINE
                else -> outcome.problem
            }
        val display = outcome.entry?.word?.takeIf { it.isNotBlank() } ?: query
        _lookup.update { state ->
            if (!state.visible || state.query != query) {
                state
            } else {
                state.copy(
                    loading = false,
                    entry = outcome.entry,
                    problem = problem,
                    displayWord = display,
                    savedId = vocabularyId(display),
                )
            }
        }
    }

    private fun parsePayload(raw: String): LookupPayload? =
        try {
            val json = JSONObject(raw)
            val word = json.optString("word").take(200)
            if (word.isBlank()) {
                null
            } else {
                LookupPayload(
                    word = word,
                    sentence = json.optString("sentence").take(1_000).takeIf { it.isNotBlank() },
                    url = json.optString("url").take(2_048).takeIf { it.isNotBlank() },
                    title = json.optString("title").take(300).takeIf { it.isNotBlank() },
                    anchor = parseAnchor(json),
                )
            }
        } catch (_: Exception) {
            null
        }

    private fun parseAnchor(json: JSONObject): LookupAnchor? {
        val rect = json.optJSONObject("rect") ?: return null
        val viewport = json.optJSONObject("viewport") ?: return null
        val left = rect.optDouble("left", Double.NaN).toFloat()
        val top = rect.optDouble("top", Double.NaN).toFloat()
        val right = rect.optDouble("right", Double.NaN).toFloat()
        val bottom = rect.optDouble("bottom", Double.NaN).toFloat()
        val viewportWidth = viewport.optDouble("width", 0.0).toFloat()
        val viewportHeight = viewport.optDouble("height", 0.0).toFloat()
        if (!left.isFinite() || !top.isFinite() || !right.isFinite() || !bottom.isFinite()) return null
        if (!viewportWidth.isFinite() || !viewportHeight.isFinite() || viewportWidth <= 1f || viewportHeight <= 1f) return null
        val clippedLeft = left.coerceIn(0f, viewportWidth)
        val clippedRight = right.coerceIn(clippedLeft, viewportWidth)
        val clippedTop = top.coerceIn(0f, viewportHeight)
        val clippedBottom = bottom.coerceIn(clippedTop, viewportHeight)
        return LookupAnchor(
            left = clippedLeft,
            top = clippedTop,
            right = clippedRight.coerceAtLeast(clippedLeft + 1f).coerceAtMost(viewportWidth),
            bottom = clippedBottom.coerceAtLeast(clippedTop + 1f).coerceAtMost(viewportHeight),
            viewportWidth = viewportWidth,
            viewportHeight = viewportHeight,
        )
    }

    override fun onCleared() {
        lookupJob?.cancel()
        pronouncer.shutdown()
        super.onCleared()
    }
}
