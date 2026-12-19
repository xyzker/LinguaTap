package com.kienhoang.linguatap.ui

import android.annotation.SuppressLint
import android.app.Activity
import android.app.DownloadManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.DownloadListener
import android.webkit.SslErrorHandler
import android.webkit.URLUtil
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.Fullscreen
import androidx.compose.material.icons.outlined.FullscreenExit
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material.icons.outlined.TabUnselected
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.view.doOnLayout
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.kienhoang.linguatap.R
import com.kienhoang.linguatap.data.DEFAULT_ZOOM_PERCENT
import com.kienhoang.linguatap.util.HOME_URL
import com.kienhoang.linguatap.util.cleanPageTitle
import com.kienhoang.linguatap.util.displayAddress
import com.kienhoang.linguatap.util.isHomeUrl
import com.kienhoang.linguatap.util.isHttpUrl
import com.kienhoang.linguatap.util.normalizeAddress
import com.kienhoang.linguatap.web.LookupBridge
import org.json.JSONArray
import java.util.concurrent.atomic.AtomicLong

/** A page video that asked for the whole screen (WebView's custom view). */
private data class WebCustomView(
    val view: View,
    val callback: WebChromeClient.CustomViewCallback,
)

/**
 * The tabbed browser. Learn mode turns a tap on ordinary text into a lookup; links, buttons,
 * fields and editable regions keep their normal behavior. Selecting multiple words expands the
 * selection to whole words and opens the lookup card automatically.
 */
@SuppressLint("SetJavaScriptEnabled", "JavascriptInterface")
@Composable
internal fun BrowserScreen(
    viewModel: AppViewModel,
    active: Boolean,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val lookup by viewModel.lookup.collectAsStateWithLifecycle()
    val learnMode by viewModel.learnMode.collectAsStateWithLifecycle()
    val fullscreen by viewModel.fullscreen.collectAsStateWithLifecycle()
    val entries by viewModel.vocabularyEntries.collectAsStateWithLifecycle()
    val bookmarkPages by viewModel.bookmarkPages.collectAsStateWithLifecycle()
    val openUrlRequest by viewModel.openUrlRequest.collectAsStateWithLifecycle()

    var addressField by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue("")) }
    var editing by remember { mutableStateOf(false) }
    var tabsOpen by rememberSaveable { mutableStateOf(false) }
    var bookmarksOpen by rememberSaveable { mutableStateOf(false) }
    val customView = remember { mutableStateOf<WebCustomView?>(null) }

    val editingState = rememberUpdatedState(editing)
    val addressFocus = remember { FocusRequester() }
    val script = remember(context) {
        context.assets.open("lookup.js").bufferedReader(Charsets.UTF_8).use { it.readText() }
    }
    val backgroundColor = MaterialTheme.colorScheme.background
    val tabIds = remember { AtomicLong(0L) }

    var fileCallback by remember { mutableStateOf<ValueCallback<Array<Uri>>?>(null) }
    val filePicker =
        rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            val callback = fileCallback
            fileCallback = null
            if (callback == null) return@rememberLauncherForActivityResult
            if (result.resultCode != Activity.RESULT_OK) {
                callback.onReceiveValue(null)
                return@rememberLauncherForActivityResult
            }
            val data = result.data
            val uris = buildList {
                data?.clipData?.let { clip ->
                    for (index in 0 until clip.itemCount) add(clip.getItemAt(index).uri)
                }
                data?.data?.let(::add)
            }.distinct()
            callback.onReceiveValue(uris.takeIf { it.isNotEmpty() }?.toTypedArray())
        }

    fun showMessage(text: Int) = viewModel.notify(text)

    fun openExternal(uri: Uri) {
        val intent = Intent(Intent.ACTION_VIEW, uri)
        try {
            if (activity != null) {
                activity.startActivity(intent)
            } else {
                context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        } catch (_: ActivityNotFoundException) {
            showMessage(R.string.external_link_failed)
        } catch (_: Exception) {
            showMessage(R.string.external_link_failed)
        }
    }

    fun handleIntentUrl(raw: String, webView: WebView) {
        val parsed =
            try {
                Intent.parseUri(raw, Intent.URI_INTENT_SCHEME)
            } catch (_: Exception) {
                null
            }
        if (parsed != null) {
            parsed.addCategory(Intent.CATEGORY_BROWSABLE)
            try {
                if (activity != null) {
                    activity.startActivity(parsed)
                } else {
                    context.startActivity(parsed.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
                return
            } catch (_: ActivityNotFoundException) {
                // Try the web fallback below.
            } catch (_: Exception) {
                // Try the web fallback below.
            }
            val fallback = parsed.getStringExtra("browser_fallback_url")
            if (!fallback.isNullOrBlank()) {
                webView.loadUrl(fallback)
                return
            }
        }
        showMessage(R.string.external_link_failed)
    }

    fun shouldStayInside(url: String): Boolean {
        val scheme = Uri.parse(url).scheme?.lowercase() ?: return false
        return when (scheme) {
            "http", "https", "about", "data", "blob", "javascript" -> true
            "file" -> url == HOME_URL
            else -> false
        }
    }

    fun download(
        url: String,
        userAgent: String?,
        contentDisposition: String?,
        mimeType: String?,
    ) {
        val uri = runCatching { Uri.parse(url) }.getOrNull()
        val scheme = uri?.scheme?.lowercase()
        if (uri == null || (scheme != "http" && scheme != "https")) {
            showMessage(R.string.download_failed)
            return
        }
        val manager = context.getSystemService(DownloadManager::class.java)
        if (manager == null) {
            showMessage(R.string.download_failed)
            return
        }
        val fileName = runCatching { URLUtil.guessFileName(url, contentDisposition, mimeType) }.getOrDefault("download")
        try {
            val request =
                DownloadManager.Request(uri).apply {
                    setTitle(fileName)
                    mimeType?.takeIf { it.isNotBlank() }?.let(::setMimeType)
                    userAgent?.takeIf { it.isNotBlank() }?.let { addRequestHeader("User-Agent", it) }
                    CookieManager.getInstance().getCookie(url)?.takeIf { it.isNotBlank() }?.let {
                        addRequestHeader("Cookie", it)
                    }
                    setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, fileName)
                    } else {
                        setDestinationInExternalFilesDir(context, Environment.DIRECTORY_DOWNLOADS, fileName)
                    }
                }
            manager.enqueue(request)
            showMessage(R.string.download_started)
        } catch (_: Exception) {
            showMessage(R.string.download_failed)
        }
    }

    fun applySavedWords(webView: WebView) {
        val words = viewModel.vocabularyEntries.value.map { it.word }.distinct().take(500)
        val payload = JSONArray(words).toString()
        runCatching {
            webView.evaluateJavascript(
                "window.__linguatapSetSavedWords && window.__linguatapSetSavedWords($payload);",
                null,
            )
        }
    }

    fun applyLearnMode(webView: WebView) {
        webView.evaluateJavascript(
            "window.__linguatapSetLearnMode && window.__linguatapSetLearnMode(${viewModel.learnMode.value});",
            null,
        )
    }

    fun hideCustomView() {
        val current = customView.value
        customView.value = null
        (current?.view?.parent as? ViewGroup)?.removeView(current.view)
        current?.callback?.onCustomViewHidden()
    }

    fun createTab(rawUrl: String, zoomPercent: Int = DEFAULT_ZOOM_PERCENT): BrowserTab {
        val start = if (isHomeUrl(rawUrl) || shouldStayInside(rawUrl)) rawUrl else HOME_URL
        val webView =
            WebView(context).apply {
                // Compose attaches a WebView without layout params as WRAP_CONTENT, which makes
                // Chromium's layout viewport 0 px tall and collapses every CSS vh/dvh (X login).
                layoutParams =
                    ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT,
                    )
            }
        val tab =
            BrowserTab(
                id = tabIds.incrementAndGet(),
                webView = webView,
                initialUrl = start,
                initialZoomPercent = zoomPercent,
            )
        tab.baseScale = context.resources.displayMetrics.density
        webView.apply {
            setBackgroundColor(backgroundColor.toArgb())
            visibility = View.GONE
            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                loadsImagesAutomatically = true
                mediaPlaybackRequiresUserGesture = true
                setSupportMultipleWindows(false)
                javaScriptCanOpenWindowsAutomatically = false
                setSupportZoom(true)
                builtInZoomControls = true
                displayZoomControls = false
                useWideViewPort = true
                loadWithOverviewMode = true
                textZoom = 100
                // file:///android_asset stays readable; page links to other file:// URLs are
                // blocked in shouldStayInside.
                allowFileAccess = true
                allowContentAccess = false
                mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                setGeolocationEnabled(false)
            }
            CookieManager.getInstance().setAcceptCookie(true)
            CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
            addJavascriptInterface(
                LookupBridge { payload -> viewModel.openLookup(payload) },
                "LinguaTap",
            )
            if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
                WebViewCompat.addDocumentStartJavaScript(this, script, setOf("*"))
            }
            setDownloadListener(
                DownloadListener { url, userAgent, contentDisposition, mimeType, _ ->
                    download(url, userAgent, contentDisposition, mimeType)
                },
            )
            importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
        }

        webView.webViewClient =
            object : WebViewClient() {
                override fun onPageStarted(
                    view: WebView?,
                    url: String?,
                    favicon: Bitmap?,
                ) {
                    val target = url ?: return
                    tab.url = target
                    tab.failedUrl = null
                    tab.errorDetail = null
                    tab.loading = true
                    tab.progress = 0f
                    tab.canGoBack = webView.canGoBack()
                    tab.canGoForward = webView.canGoForward()
                }

                override fun onPageFinished(
                    view: WebView?,
                    url: String?,
                ) {
                    tab.loading = false
                    tab.progress = 1f
                    val target = url ?: view?.url
                    if (!target.isNullOrBlank()) tab.url = target
                    tab.canGoBack = webView.canGoBack()
                    tab.canGoForward = webView.canGoForward()
                    // Re-injecting is harmless (the page script guards itself) and keeps older
                    // WebViews working when document-start injection is unavailable.
                    webView.evaluateJavascript(script, null)
                    applyLearnMode(webView)
                    applySavedWords(webView)
                    tab.applyCssZoom()
                    tab.updateZoomPercent()
                }

                override fun doUpdateVisitedHistory(
                    view: WebView?,
                    url: String?,
                    isReload: Boolean,
                ) {
                    tab.canGoBack = webView.canGoBack()
                    tab.canGoForward = webView.canGoForward()
                    if (!url.isNullOrBlank()) tab.url = url
                }

                override fun onScaleChanged(
                    view: WebView?,
                    oldScale: Float,
                    newScale: Float,
                ) {
                    // Pinch zoom and the menu buttons share one percentage in the More menu.
                    tab.updateZoomPercent()
                }

                override fun shouldOverrideUrlLoading(
                    view: WebView?,
                    request: WebResourceRequest?,
                ): Boolean {
                    val url = request?.url?.toString() ?: return false
                    if (shouldStayInside(url)) return false
                    if (url.startsWith("intent:", ignoreCase = true)) {
                        handleIntentUrl(url, webView)
                        return true
                    }
                    val scheme = Uri.parse(url).scheme?.lowercase()
                    if (scheme == "file") {
                        // A web page may not open the phone's files.
                        return true
                    }
                    openExternal(Uri.parse(url))
                    return true
                }

                override fun onReceivedError(
                    view: WebView?,
                    request: WebResourceRequest?,
                    error: WebResourceError?,
                ) {
                    if (request?.isForMainFrame != true) return
                    tab.failedUrl = request.url.toString()
                    tab.errorDetail = error?.description?.toString()
                    tab.loading = false
                    tab.progress = 0f
                }

                override fun onReceivedSslError(
                    view: WebView?,
                    handler: SslErrorHandler?,
                    error: android.net.http.SslError?,
                ) {
                    handler?.cancel()
                    tab.failedUrl = error?.url ?: view?.url
                    tab.errorDetail = null
                    tab.loading = false
                }
            }

        webView.webChromeClient =
            object : WebChromeClient() {
                override fun onProgressChanged(
                    view: WebView?,
                    newProgress: Int,
                ) {
                    tab.progress = newProgress / 100f
                    if (newProgress >= 100) tab.loading = false
                }

                override fun onReceivedTitle(
                    view: WebView?,
                    title: String?,
                ) {
                    tab.title = cleanPageTitle(title).orEmpty()
                }

                override fun onShowCustomView(
                    view: View?,
                    callback: CustomViewCallback?,
                ) {
                    if (view == null || callback == null) return
                    customView.value?.callback?.onCustomViewHidden()
                    customView.value = WebCustomView(view, callback)
                }

                override fun onHideCustomView() {
                    hideCustomView()
                }

                override fun onShowFileChooser(
                    view: WebView?,
                    filePathCallback: ValueCallback<Array<Uri>>?,
                    fileChooserParams: FileChooserParams?,
                ): Boolean {
                    if (filePathCallback == null) return false
                    fileCallback?.onReceiveValue(null)
                    fileCallback = filePathCallback
                    val params = fileChooserParams
                    val accepted =
                        params?.acceptTypes
                            .orEmpty()
                            .filter { it.contains('/') && it.isNotBlank() }
                    val intent =
                        Intent(Intent.ACTION_GET_CONTENT).apply {
                            addCategory(Intent.CATEGORY_OPENABLE)
                            type = if (accepted.size == 1) accepted.first() else "*/*"
                            if (accepted.size > 1) putExtra(Intent.EXTRA_MIME_TYPES, accepted.toTypedArray())
                            if (params?.mode == FileChooserParams.MODE_OPEN_MULTIPLE) {
                                putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
                            }
                        }
                    return try {
                        filePicker.launch(intent)
                        true
                    } catch (_: Exception) {
                        fileCallback = null
                        filePathCallback.onReceiveValue(null)
                        false
                    }
                }
            }

        return tab
    }
    val tabsState =
        remember {
            val restored = viewModel.restoredSession()
            // Keep each page's zoom beside its URL, so a cold start looks like the last visit.
            val restoredTabs =
                restored?.urls
                    .orEmpty()
                    .mapIndexedNotNull { index, url ->
                        if (isHomeUrl(url) || shouldStayInside(url)) {
                            url to (restored?.zoomAt(index) ?: DEFAULT_ZOOM_PERCENT)
                        } else {
                            null
                        }
                    }
                    .take(MAX_BROWSER_TABS)
            val initialTabs =
                if (restoredTabs.isEmpty()) {
                    listOf(createTab(HOME_URL, DEFAULT_ZOOM_PERCENT))
                } else {
                    restoredTabs.map { (url, zoom) -> createTab(url, zoom) }
                }
            BrowserTabsState(initialTabs, restored?.activeIndex ?: 0)
        }

    val activeTab = tabsState.active
    val currentUrl = activeTab?.url ?: HOME_URL
    val loading = activeTab?.loading == true
    val progress = activeTab?.progress ?: 0f
    val bookmarked = bookmarkPages.any { it.url == currentUrl }

    fun load(
        tab: BrowserTab,
        raw: String,
        normalize: Boolean = true,
    ) {
        val target = if (normalize) normalizeAddress(raw) else raw
        tab.failedUrl = null
        tab.errorDetail = null
        tab.url = target
        tab.loading = true
        tab.progress = 0f
        tab.loadUrl(target)
    }

    fun loadInActive(
        raw: String,
        normalize: Boolean = true,
    ) {
        val tab = tabsState.active ?: return
        load(tab, raw, normalize)
    }

    fun newTab() {
        if (tabsState.tabs.size >= MAX_BROWSER_TABS) {
            showMessage(R.string.tab_limit)
            return
        }
        focusManager.clearFocus()
        keyboard?.hide()
        viewModel.closeLookup()
        editing = false
        tabsState.add(createTab(HOME_URL, tabsState.active?.zoomPercent ?: DEFAULT_ZOOM_PERCENT))
        addressField = TextFieldValue("")
    }

    fun selectTab(id: Long) {
        if (id == tabsState.activeId) {
            tabsOpen = false
            return
        }
        focusManager.clearFocus()
        keyboard?.hide()
        viewModel.closeLookup()
        editing = false
        viewModel.setFullscreen(false)
        tabsState.activate(id)
        addressField = TextFieldValue(displayAddress(tabsState.active?.url))
        tabsOpen = false
    }

    fun closeTab(id: Long) {
        val wasActive = id == tabsState.activeId
        val closed = tabsState.close(id) ?: return
        if (wasActive) {
            viewModel.closeLookup()
            hideCustomView()
            addressField = TextFieldValue(displayAddress(tabsState.active?.url))
        }
        if (tabsState.tabs.isEmpty()) {
            tabsState.add(createTab(HOME_URL, closed.zoomPercent))
            addressField = TextFieldValue("")
        }
    }

    fun submitAddress() {
        val target = addressField.text
        loadInActive(target)
        focusManager.clearFocus()
        keyboard?.hide()
    }

    fun zoomActive(zoomIn: Boolean) {
        val tab = tabsState.active ?: return
        // Buttons step the *total* zoom by 5 percentage points, even after a pinch.
        val nativeRatio = (tab.webView.scale / tab.baseScale.coerceAtLeast(0.01f)).coerceAtLeast(0.01f)
        val total = nativeRatio * tab.cssZoom
        val target = (total + if (zoomIn) 0.05f else -0.05f).coerceIn(0.5f, 3f)
        tab.cssZoom = (target / nativeRatio).coerceIn(0.1f, 5f)
        tab.applyCssZoom()
        tab.updateZoomPercent()
    }

    fun resetZoom() {
        val tab = tabsState.active ?: return
        val target = tab.baseScale
        var guard = 0
        while (tab.webView.scale > target * 1.02f && guard++ < 40) {
            if (!tab.webView.zoomOut()) break
        }
        while (tab.webView.scale < target * 0.98f && guard++ < 40) {
            if (!tab.webView.zoomIn()) break
        }
        tab.cssZoom = 1f
        tab.applyCssZoom()
        tab.updateZoomPercent()
    }

    // The tab list and the page URL live in Compose state; the clients update that state, so the
    // bars follow the active tab without reinstalling any WebView callback.
    LaunchedEffect(tabsState.activeId, activeTab?.url, editing) {
        if (!editing) {
            addressField = TextFieldValue(displayAddress(tabsState.active?.url))
        }
    }

    LaunchedEffect(tabsState.activeId) {
        tabsState.tabs.forEach { tab ->
            if (tab.id == tabsState.activeId) tab.webView.onResume() else tab.webView.onPause()
        }
    }

    LaunchedEffect(backgroundColor) {
        tabsState.tabs.forEach { it.webView.setBackgroundColor(backgroundColor.toArgb()) }
    }

    LaunchedEffect(learnMode) {
        tabsState.tabs.forEach { applyLearnMode(it.webView) }
    }

    val savedWords = remember(entries) { entries.map { it.word }.distinct().take(500) }
    LaunchedEffect(savedWords) {
        tabsState.tabs.forEach { applySavedWords(it.webView) }
    }

    LaunchedEffect(lookup.visible) {
        if (lookup.visible) {
            focusManager.clearFocus()
            keyboard?.hide()
        } else {
            tabsState.tabs.forEach { tab ->
                tab.webView.evaluateJavascript(
                    "window.__linguatapClearHighlight && window.__linguatapClearHighlight();",
                    null,
                )
            }
        }
    }

    val sessionUrls = tabsState.tabs.map { it.url }
    val sessionZooms = tabsState.tabs.map { it.zoomPercent }
    LaunchedEffect(sessionUrls, sessionZooms, tabsState.activeId) {
        val index = tabsState.tabs.indexOfFirst { it.id == tabsState.activeId }.coerceAtLeast(0)
        viewModel.saveSession(sessionUrls, sessionZooms, index)
    }

    LaunchedEffect(openUrlRequest) {
        val request = openUrlRequest ?: return@LaunchedEffect
        focusManager.clearFocus()
        keyboard?.hide()
        editing = false
        tabsOpen = false
        bookmarksOpen = false
        loadInActive(request.url, normalize = false)
        viewModel.consumeOpenUrl(request)
    }

    val immersive = fullscreen || customView.value != null
    LaunchedEffect(immersive, activity) {
        val window = activity?.window ?: return@LaunchedEffect
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        if (immersive) {
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            controller.show(WindowInsetsCompat.Type.systemBars())
        }
    }
    DisposableEffect(activity) {
        onDispose {
            activity?.window?.let { window ->
                WindowCompat.getInsetsController(window, window.decorView)
                    .show(WindowInsetsCompat.Type.systemBars())
            }
        }
    }

    BackHandler(enabled = active) {
        when {
            customView.value != null -> hideCustomView()
            lookup.visible -> viewModel.closeLookup()
            tabsOpen -> tabsOpen = false
            editing -> {
                focusManager.clearFocus()
                addressField = TextFieldValue(displayAddress(currentUrl))
            }
            // Full screen is chrome, not a history entry: a back gesture (or the button)
            // walks the page history first, and only leaves full screen once the page has
            // nowhere left to go. The exit button stays available at all times.
            activeTab?.webView?.canGoBack() == true -> activeTab.webView.goBack()
            fullscreen -> viewModel.setFullscreen(false)
            else -> activity?.finish()
        }
    }

    val saved = remember(entries, lookup.savedId) {
        lookup.savedId.isNotBlank() && entries.any { it.id == lookup.savedId }
    }

    Box(modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Column(Modifier.fillMaxSize()) {
            if (!fullscreen) {
                BrowserTopBar(
                    addressField = addressField,
                    onAddressChange = { addressField = it },
                    editing = editing,
                    focusRequester = addressFocus,
                    onFocusChanged = { focused ->
                        if (focused) {
                            editing = true
                            addressField =
                                addressField.copy(
                                    selection = TextRange(0, addressField.text.length),
                                )
                        } else if (editingState.value) {
                            editing = false
                            addressField = TextFieldValue(displayAddress(currentUrl))
                        }
                    },
                    onSubmit = ::submitAddress,
                    onClear = {
                        addressField = TextFieldValue("")
                        addressFocus.requestFocus()
                    },
                    learnMode = learnMode,
                    onToggleLearnMode = viewModel::toggleLearnMode,
                    secure = currentUrl.startsWith("https://"),
                    home = isHomeUrl(currentUrl),
                    bookmarkable = !editing && isHttpUrl(currentUrl),
                    bookmarked = bookmarked,
                    onToggleBookmark = {
                        viewModel.toggleBookmark(currentUrl, tabsState.active?.title.orEmpty())
                    },
                    onToggleFullscreen = {
                        focusManager.clearFocus()
                        keyboard?.hide()
                        viewModel.setFullscreen(true)
                    },
                )

                if (loading) {
                    LinearProgressIndicator(
                        progress = { progress.coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth().height(2.dp),
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.surfaceVariant,
                    )
                } else {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, thickness = 1.dp)
                }
            }

            Box(Modifier.weight(1f).fillMaxWidth()) {
                tabsState.tabs.forEach { tab ->
                    key(tab.id) {
                        TabWebView(
                            tab = tab,
                            active = tab.id == tabsState.activeId,
                        )
                    }
                }
                val errorTab = activeTab
                if (errorTab?.failedUrl != null) {
                    PageErrorOverlay(
                        detail = errorTab.errorDetail,
                        onRetry = { load(errorTab, errorTab.failedUrl ?: HOME_URL, normalize = false) },
                        onHome = { load(errorTab, HOME_URL, normalize = false) },
                    )
                }
                LookupPopup(
                    state = lookup,
                    saved = saved,
                    onDismiss = viewModel::closeLookup,
                    onRetry = viewModel::retryLookup,
                    onSpeak = viewModel::speak,
                    onSave = viewModel::saveCurrentLookup,
                    onOpenVocabulary = viewModel::openVocabulary,
                )
                if (fullscreen) {
                    ExitFullscreenButton(
                        onClick = { viewModel.setFullscreen(false) },
                        modifier = Modifier.align(Alignment.TopEnd).padding(10.dp),
                    )
                }
            }

            if (!editing && !fullscreen) {
                BrowserBottomBar(
                    canGoBack = activeTab?.canGoBack == true,
                    canGoForward = activeTab?.canGoForward == true,
                    loading = loading,
                    tabCount = tabsState.tabs.size,
                    learnMode = learnMode,
                    zoomPercent = activeTab?.zoomPercent ?: 100,
                    onBack = { activeTab?.webView?.let { if (it.canGoBack()) it.goBack() } },
                    onForward = { activeTab?.webView?.let { if (it.canGoForward()) it.goForward() } },
                    onHome = {
                        focusManager.clearFocus()
                        keyboard?.hide()
                        loadInActive(HOME_URL, normalize = false)
                    },
                    onReload = {
                        activeTab?.let { tab ->
                            if (tab.loading) tab.webView.stopLoading() else tab.webView.reload()
                        }
                    },
                    onNewTab = { newTab() },
                    onTabs = {
                        focusManager.clearFocus()
                        keyboard?.hide()
                        viewModel.closeLookup()
                        editing = false
                        tabsOpen = true
                    },
                    onBookmarks = {
                        focusManager.clearFocus()
                        keyboard?.hide()
                        bookmarksOpen = true
                    },
                    onVocabulary = {
                        focusManager.clearFocus()
                        keyboard?.hide()
                        viewModel.openVocabulary()
                    },
                    onFullscreen = {
                        focusManager.clearFocus()
                        keyboard?.hide()
                        viewModel.setFullscreen(true)
                    },
                    onCloseTab = { activeTab?.let { closeTab(it.id) } },
                    onToggleLearnMode = viewModel::toggleLearnMode,
                    onZoomIn = { zoomActive(zoomIn = true) },
                    onZoomOut = { zoomActive(zoomIn = false) },
                    onResetZoom = ::resetZoom,
                )
            }
        }

        if (tabsOpen) {
            TabSwitcher(
                tabs = tabsState.tabs,
                activeId = tabsState.activeId,
                onSelect = ::selectTab,
                onClose = ::closeTab,
                onNewTab = {
                    newTab()
                    tabsOpen = false
                },
                onDismiss = { tabsOpen = false },
            )
        }

        if (bookmarksOpen) {
            BookmarksSheet(
                bookmarks = bookmarkPages,
                onDismiss = { bookmarksOpen = false },
                onOpen = { bookmark ->
                    bookmarksOpen = false
                    editing = false
                    focusManager.clearFocus()
                    keyboard?.hide()
                    loadInActive(bookmark.url, normalize = false)
                },
                onDelete = { viewModel.deleteBookmark(it.url) },
                onMove = viewModel::moveBookmark,
            )
        }

        customView.value?.let { full ->
            WebFullscreenOverlay(full)
        }
    }
}

/** One tab's WebView in the page area; inactive tabs stay alive but are not drawn. */
@Composable
private fun TabWebView(
    tab: BrowserTab,
    active: Boolean,
) {
    AndroidView(
        factory = { tab.webView },
        modifier = Modifier.fillMaxSize().testTag("browser_webview"),
        update = { view ->
            view.visibility = if (active) View.VISIBLE else View.GONE
            if (active) {
                view.doOnLayout { tab.ensureLoaded() }
            }
        },
    )
    DisposableEffect(tab) {
        onDispose { tab.dispose() }
    }
}

/** A page video that asked for full screen, drawn over the browser chrome. */
@Composable
private fun WebFullscreenOverlay(
    state: WebCustomView,
    modifier: Modifier = Modifier,
) {
    DisposableEffect(state) {
        onDispose { (state.view.parent as? ViewGroup)?.removeView(state.view) }
    }
    AndroidView(
        factory = { context ->
            FrameLayout(context).apply {
                setBackgroundColor(AndroidColor.BLACK)
                addView(
                    state.view,
                    FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT,
                    ),
                )
            }
        },
        modifier = modifier.fillMaxSize().testTag("web_fullscreen"),
    )
}

@Composable
private fun ExitFullscreenButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        shadowElevation = 4.dp,
        modifier = modifier.size(38.dp),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                Icons.Outlined.FullscreenExit,
                contentDescription = stringResource(R.string.exit_fullscreen),
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
private fun BrowserTopBar(
    addressField: TextFieldValue,
    onAddressChange: (TextFieldValue) -> Unit,
    editing: Boolean,
    focusRequester: FocusRequester,
    onFocusChanged: (Boolean) -> Unit,
    onSubmit: () -> Unit,
    onClear: () -> Unit,
    learnMode: Boolean,
    onToggleLearnMode: () -> Unit,
    secure: Boolean,
    home: Boolean,
    bookmarkable: Boolean,
    bookmarked: Boolean,
    onToggleBookmark: () -> Unit,
    onToggleFullscreen: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val addressBarLabel = stringResource(R.string.address_bar)
    val learnLabel = stringResource(R.string.learn_mode)
    Surface(color = colors.surface) {
        Row(
            Modifier.fillMaxWidth().height(58.dp).padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = colors.surfaceVariant,
                modifier = Modifier.weight(1f).height(44.dp),
            ) {
                Row(
                    Modifier
                        .fillMaxSize()
                        .clickable { focusRequester.requestFocus() }
                        .padding(start = 12.dp, end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        when {
                            home -> Icons.Outlined.Home
                            secure -> Icons.Outlined.Lock
                            else -> Icons.Outlined.Public
                        },
                        contentDescription = null,
                        tint = colors.onSurfaceVariant,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    BasicTextField(
                        value = addressField,
                        onValueChange = onAddressChange,
                        modifier =
                            Modifier
                                .weight(1f)
                                .focusRequester(focusRequester)
                                .onFocusChanged { onFocusChanged(it.isFocused) }
                                .semantics { contentDescription = addressBarLabel },
                        textStyle = MaterialTheme.typography.bodyMedium.copy(color = colors.onSurface),
                        singleLine = true,
                        cursorBrush = SolidColor(colors.primary),
                        keyboardOptions =
                            KeyboardOptions(
                                keyboardType = KeyboardType.Uri,
                                imeAction = ImeAction.Go,
                            ),
                        keyboardActions = KeyboardActions(onGo = { onSubmit() }),
                        decorationBox = { innerTextField ->
                            Box(contentAlignment = Alignment.CenterStart) {
                                if (addressField.text.isEmpty()) {
                                    Text(
                                        stringResource(R.string.address_hint),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = colors.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                innerTextField()
                            }
                        },
                    )
                    if (bookmarkable) {
                        IconButton(
                            onClick = onToggleBookmark,
                            modifier = Modifier.size(32.dp),
                        ) {
                            Icon(
                                if (bookmarked) Icons.Filled.Star else Icons.Outlined.StarBorder,
                                contentDescription =
                                    stringResource(
                                        if (bookmarked) R.string.remove_bookmark else R.string.add_bookmark,
                                    ),
                                tint = if (bookmarked) colors.primary else colors.onSurfaceVariant,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                    if (editing && addressField.text.isNotEmpty()) {
                        IconButton(
                            onClick = onClear,
                            modifier = Modifier.size(32.dp),
                        ) {
                            Icon(
                                Icons.Outlined.Close,
                                contentDescription = stringResource(R.string.clear_search),
                                tint = colors.onSurfaceVariant,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    } else {
                        Spacer(Modifier.width(4.dp))
                    }
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier =
                        Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(if (learnMode) colors.primaryContainer else Color.Transparent)
                            .clickable(onClick = onToggleLearnMode)
                            .semantics { contentDescription = learnLabel },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Outlined.Translate,
                        contentDescription = null,
                        tint = if (learnMode) colors.primary else colors.onSurfaceVariant,
                        modifier = Modifier.size(22.dp),
                    )
                }

                IconButton(
                    onClick = onToggleFullscreen,
                    modifier = Modifier.size(40.dp),
                ) {
                    Icon(
                        Icons.Outlined.Fullscreen,
                        contentDescription = stringResource(R.string.fullscreen),
                        tint = colors.onSurfaceVariant,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun BrowserBottomBar(
    canGoBack: Boolean,
    canGoForward: Boolean,
    loading: Boolean,
    tabCount: Int,
    learnMode: Boolean,
    zoomPercent: Int,
    onBack: () -> Unit,
    onForward: () -> Unit,
    onHome: () -> Unit,
    onReload: () -> Unit,
    onNewTab: () -> Unit,
    onTabs: () -> Unit,
    onBookmarks: () -> Unit,
    onVocabulary: () -> Unit,
    onFullscreen: () -> Unit,
    onCloseTab: () -> Unit,
    onToggleLearnMode: () -> Unit,
    onZoomIn: () -> Unit,
    onZoomOut: () -> Unit,
    onResetZoom: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    var menuOpen by remember { mutableStateOf(false) }
    Surface(color = colors.surface, tonalElevation = 3.dp) {
        Column {
            HorizontalDivider(color = colors.outlineVariant)
            Row(
                Modifier.fillMaxWidth().height(56.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BrowserAction(
                    icon = Icons.AutoMirrored.Filled.ArrowBack,
                    label = stringResource(R.string.back),
                    enabled = canGoBack,
                    onClick = onBack,
                    modifier = Modifier.weight(1f),
                )
                BrowserAction(
                    icon = Icons.AutoMirrored.Filled.ArrowForward,
                    label = stringResource(R.string.forward),
                    enabled = canGoForward,
                    onClick = onForward,
                    modifier = Modifier.weight(1f),
                )
                BadgedBrowserAction(
                    icon = Icons.Outlined.TabUnselected,
                    label = stringResource(R.string.tabs_title),
                    badgeCount = if (tabCount > 1) tabCount else 0,
                    onClick = onTabs,
                    modifier = Modifier.weight(1f),
                )
                BrowserAction(
                    icon = Icons.Outlined.BookmarkBorder,
                    label = stringResource(R.string.open_bookmarks),
                    enabled = true,
                    onClick = onBookmarks,
                    modifier = Modifier.weight(1f),
                )
                BrowserAction(
                    icon = Icons.AutoMirrored.Outlined.MenuBook,
                    label = stringResource(R.string.open_vocabulary),
                    enabled = true,
                    onClick = onVocabulary,
                    modifier = Modifier.weight(1f),
                )
                Box(Modifier.weight(1f).height(56.dp)) {
                    IconButton(
                        onClick = { menuOpen = true },
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        Icon(
                            Icons.Outlined.MoreVert,
                            contentDescription = stringResource(R.string.more),
                            tint = colors.onSurfaceVariant,
                        )
                    }
                    DropdownMenu(
                        expanded = menuOpen,
                        onDismissRequest = { menuOpen = false },
                    ) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.new_tab)) },
                            leadingIcon = { Icon(Icons.Outlined.Add, contentDescription = null) },
                            onClick = {
                                menuOpen = false
                                onNewTab()
                            },
                        )
                        DropdownMenuItem(
                            text = {
                                Text(
                                    stringResource(
                                        if (loading) R.string.stop_loading else R.string.reload,
                                    ),
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    if (loading) Icons.Outlined.Close else Icons.Outlined.Refresh,
                                    contentDescription = null,
                                )
                            },
                            onClick = {
                                menuOpen = false
                                onReload()
                            },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.home)) },
                            leadingIcon = { Icon(Icons.Outlined.Home, contentDescription = null) },
                            onClick = {
                                menuOpen = false
                                onHome()
                            },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.fullscreen)) },
                            leadingIcon = { Icon(Icons.Outlined.Fullscreen, contentDescription = null) },
                            onClick = {
                                menuOpen = false
                                onFullscreen()
                            },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.bookmarks)) },
                            leadingIcon = { Icon(Icons.Outlined.BookmarkBorder, contentDescription = null) },
                            onClick = {
                                menuOpen = false
                                onBookmarks()
                            },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.close_tab)) },
                            leadingIcon = { Icon(Icons.Outlined.Close, contentDescription = null) },
                            onClick = {
                                menuOpen = false
                                onCloseTab()
                            },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.learn_mode)) },
                            leadingIcon = { Icon(Icons.Outlined.Translate, contentDescription = null) },
                            trailingIcon =
                                if (learnMode) {
                                    {
                                        Icon(
                                            Icons.Outlined.Check,
                                            contentDescription = null,
                                            tint = colors.primary,
                                            modifier = Modifier.size(16.dp),
                                        )
                                    }
                                } else {
                                    null
                                },
                            onClick = {
                                menuOpen = false
                                onToggleLearnMode()
                            },
                        )
                        HorizontalDivider(Modifier.padding(vertical = 4.dp))
                        Row(
                            Modifier.fillMaxWidth().padding(start = 16.dp, end = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                stringResource(R.string.zoom),
                                style = MaterialTheme.typography.labelLarge,
                                color = colors.onSurfaceVariant,
                                modifier = Modifier.weight(1f),
                            )
                            IconButton(onClick = onZoomOut, modifier = Modifier.size(36.dp)) {
                                Icon(
                                    Icons.Outlined.Remove,
                                    contentDescription = stringResource(R.string.zoom_out),
                                    tint = colors.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                            val resetLabel = stringResource(R.string.reset_zoom)
                            Box(
                                Modifier
                                    .width(54.dp)
                                    .height(36.dp)
                                    .clickable(onClick = onResetZoom)
                                    .semantics { contentDescription = resetLabel },
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    "$zoomPercent%",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = colors.primary,
                                    textAlign = TextAlign.Center,
                                )
                            }
                            IconButton(onClick = onZoomIn, modifier = Modifier.size(36.dp)) {
                                Icon(
                                    Icons.Outlined.Add,
                                    contentDescription = stringResource(R.string.zoom_in),
                                    tint = colors.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BadgedBrowserAction(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    badgeCount: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    IconButton(
        onClick = onClick,
        modifier = modifier.height(56.dp),
    ) {
        BadgedBox(
            badge = {
                if (badgeCount > 0) {
                    Badge(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                    ) {
                        Text(if (badgeCount > 99) "99+" else badgeCount.toString())
                    }
                }
            },
        ) {
            Icon(
                icon,
                contentDescription = label,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun BrowserAction(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    IconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.height(56.dp),
    ) {
        Icon(
            icon,
            contentDescription = label,
            tint =
                if (enabled) {
                    colors.onSurfaceVariant
                } else {
                    colors.onSurfaceVariant.copy(alpha = 0.35f)
                },
        )
    }
}

@Composable
private fun PageErrorOverlay(
    detail: String?,
    onRetry: () -> Unit,
    onHome: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Surface(Modifier.fillMaxSize(), color = colors.background) {
        Column(
            Modifier.fillMaxSize().padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Icon(
                Icons.Outlined.CloudOff,
                contentDescription = null,
                tint = colors.onSurfaceVariant,
                modifier = Modifier.size(44.dp),
            )
            Spacer(Modifier.height(14.dp))
            Text(
                stringResource(R.string.page_load_failed),
                style = MaterialTheme.typography.titleMedium,
                color = colors.onSurface,
            )
            if (!detail.isNullOrBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(
                    detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.height(20.dp))
            Button(onClick = onRetry) {
                Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.retry))
            }
            Spacer(Modifier.height(4.dp))
            TextButton(onClick = onHome) {
                Text(stringResource(R.string.go_home))
            }
        }
    }
}

private fun Context.findActivity(): Activity? {
    var current: Context = this
    while (current is ContextWrapper) {
        if (current is Activity) return current
        current = current.baseContext
    }
    return null
}
