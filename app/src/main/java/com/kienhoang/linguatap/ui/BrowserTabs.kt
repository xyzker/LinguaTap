package com.kienhoang.linguatap.ui

import android.view.ViewGroup
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kienhoang.linguatap.R
import com.kienhoang.linguatap.data.DEFAULT_ZOOM_PERCENT
import com.kienhoang.linguatap.util.displayAddress
import com.kienhoang.linguatap.util.hostOf
import com.kienhoang.linguatap.util.isHomeUrl
import kotlin.math.roundToInt

/** The most tabs the app keeps at once; each one is a live WebView. */
internal const val MAX_BROWSER_TABS = 20

/**
 * One browser tab: the WebView and the page state the chrome (address bar, progress, error page)
 * reads. Every field is Compose state, so a change behind the scenes recomposes the bars.
 */
internal class BrowserTab(
    val id: Long,
    val webView: WebView,
    private val initialUrl: String,
    initialZoomPercent: Int = DEFAULT_ZOOM_PERCENT,
) {
    var url by mutableStateOf(initialUrl)
    var title by mutableStateOf("")
    var canGoBack by mutableStateOf(false)
    var canGoForward by mutableStateOf(false)
    var loading by mutableStateOf(false)
    var progress by mutableFloatStateOf(0f)
    var failedUrl by mutableStateOf<String?>(null)
    var errorDetail by mutableStateOf<String?>(null)
    var zoomPercent by mutableIntStateOf(initialZoomPercent)

    /** Extra page zoom from the More menu's +/- buttons; native pinch uses the WebView scale. */
    var cssZoom by mutableFloatStateOf(initialZoomPercent / 100f)

    /** The WebView scale that means 100% on this device (it starts at the display density). */
    var baseScale = 1f

    /** True once the tab has been given a page, so a late layout never reloads the start URL. */
    private var started = false

    val isHome: Boolean get() = isHomeUrl(url)
    val host: String? get() = hostOf(url)

    /** A title for the tab switcher, with a readable fallback for a page still loading. */
    val displayTitle: String
        get() = title.trim().ifBlank { host ?: displayAddress(url) }.ifBlank { "LinguaTap" }

    fun loadUrl(target: String) {
        started = true
        webView.loadUrl(target)
    }

    /**
     * Loads the tab's first page once, after the WebView has been laid out. A CSS viewport of 0
     * (the default with Compose's WRAP_CONTENT layout params) makes every `vh` unit zero; pages
     * such as X's login screen then collapse into a blank white pane.
     */
    fun ensureLoaded() {
        if (started) return
        loadUrl(initialUrl)
    }

    /** Keeps the menu's percentage in step with pinch zoom and the zoom buttons. */
    fun updateZoomPercent() {
        val ratio = webView.scale / baseScale.coerceAtLeast(0.01f) * cssZoom
        zoomPercent = (ratio * 100f).roundToInt().coerceIn(10, 1000)
    }

    /** Applies [cssZoom] to the document; a new page needs it again after navigation. */
    fun applyCssZoom() {
        val value = String.format(java.util.Locale.US, "%.3f", cssZoom)
        webView.evaluateJavascript(
            "(function(){try{document.documentElement.style.zoom='$value';}catch(e){}})();",
            null,
        )
    }

    /** Stops the page and releases the WebView after the tab is removed from the list. */
    fun dispose() {
        webView.stopLoading()
        (webView.parent as? ViewGroup)?.removeView(webView)
        webView.webChromeClient = null
        webView.webViewClient = WebViewClient()
        webView.destroy()
    }
}

/** The open tabs and which one the browser chrome follows. */
internal class BrowserTabsState(
    initialTabs: List<BrowserTab>,
    activeIndex: Int,
) {
    val tabs = mutableStateListOf<BrowserTab>().apply { addAll(initialTabs) }

    var activeId by mutableStateOf(
        initialTabs.getOrNull(activeIndex)?.id ?: initialTabs.firstOrNull()?.id ?: 0L,
    )

    val active: BrowserTab? get() = tabs.firstOrNull { it.id == activeId } ?: tabs.firstOrNull()

    fun add(tab: BrowserTab) {
        tabs.add(tab)
        activeId = tab.id
    }

    fun activate(id: Long) {
        if (tabs.any { it.id == id }) activeId = id
    }

    /** Removes [id] and returns the closed tab, or null when it was already gone. */
    fun close(id: Long): BrowserTab? {
        val index = tabs.indexOfFirst { it.id == id }
        if (index < 0) return null
        val removed = tabs.removeAt(index)
        if (removed.id == activeId) {
            activeId = tabs.getOrNull(index)?.id ?: tabs.lastOrNull()?.id ?: 0L
        }
        return removed
    }
}

/** The full-screen tab switcher, laid out as cards like a mobile browser's. */
@Composable
internal fun TabSwitcher(
    tabs: List<BrowserTab>,
    activeId: Long,
    onSelect: (Long) -> Unit,
    onClose: (Long) -> Unit,
    onNewTab: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    Surface(modifier.fillMaxSize(), color = colors.background) {
        Column(Modifier.fillMaxSize()) {
            Row(
                Modifier.fillMaxWidth().height(58.dp).padding(start = 20.dp, end = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    stringResource(R.string.tabs_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = colors.onSurface,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    stringResource(R.string.tab_count, tabs.size),
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.onSurfaceVariant,
                )
                Spacer(Modifier.width(4.dp))
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Outlined.Close, contentDescription = stringResource(R.string.close))
                }
            }
            HorizontalDivider(color = colors.outlineVariant)
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(14.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item(key = "new-tab") { NewTabCard(onNewTab) }
                items(tabs, key = { it.id }) { tab ->
                    TabCard(
                        tab = tab,
                        active = tab.id == activeId,
                        onSelect = { onSelect(tab.id) },
                        onClose = { onClose(tab.id) },
                    )
                }
            }
        }
    }
}

@Composable
private fun NewTabCard(onNewTab: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(
        onClick = onNewTab,
        shape = RoundedCornerShape(16.dp),
        color = colors.surfaceVariant.copy(alpha = 0.45f),
        border = BorderStroke(1.dp, colors.outlineVariant),
        modifier = Modifier.fillMaxWidth().height(146.dp),
    ) {
        Column(
            Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Icon(
                Icons.Outlined.Add,
                contentDescription = null,
                tint = colors.primary,
                modifier = Modifier.size(28.dp),
            )
            Spacer(Modifier.height(6.dp))
            Text(
                stringResource(R.string.new_tab),
                style = MaterialTheme.typography.labelLarge,
                color = colors.primary,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

@Composable
private fun TabCard(
    tab: BrowserTab,
    active: Boolean,
    onSelect: () -> Unit,
    onClose: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        onClick = onSelect,
        shape = RoundedCornerShape(16.dp),
        color = if (active) colors.primaryContainer else colors.surfaceVariant,
        contentColor = if (active) colors.onPrimaryContainer else colors.onSurface,
        border =
            BorderStroke(
                1.dp,
                if (active) colors.primary.copy(alpha = 0.7f) else colors.outlineVariant,
            ),
        modifier = Modifier.fillMaxWidth().height(146.dp),
    ) {
        Box(Modifier.fillMaxSize().padding(start = 12.dp, top = 10.dp, end = 4.dp, bottom = 10.dp)) {
            Column(
                Modifier.fillMaxSize().padding(end = 18.dp),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    if (tab.isHome) stringResource(R.string.home) else tab.displayTitle,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        if (tab.isHome) Icons.Outlined.Home else Icons.Outlined.Public,
                        contentDescription = null,
                        tint = (if (active) colors.onPrimaryContainer else colors.onSurfaceVariant)
                            .copy(alpha = 0.8f),
                        modifier = Modifier.size(13.dp),
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        if (tab.isHome) stringResource(R.string.home) else (tab.host ?: tab.url),
                        style = MaterialTheme.typography.labelSmall,
                        color = (if (active) colors.onPrimaryContainer else colors.onSurfaceVariant)
                            .copy(alpha = 0.8f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            IconButton(
                onClick = onClose,
                modifier = Modifier.align(Alignment.TopEnd).size(28.dp),
            ) {
                Icon(
                    Icons.Outlined.Close,
                    contentDescription = stringResource(R.string.close_tab),
                    tint = colors.onSurfaceVariant,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}
