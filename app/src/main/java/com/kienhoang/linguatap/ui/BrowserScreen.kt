package com.kienhoang.linguatap.ui

import android.annotation.SuppressLint
import android.app.Activity
import android.app.DownloadManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.view.View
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
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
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
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.kienhoang.linguatap.R
import com.kienhoang.linguatap.util.HOME_URL
import com.kienhoang.linguatap.util.displayAddress
import com.kienhoang.linguatap.util.isHomeUrl
import com.kienhoang.linguatap.util.normalizeAddress
import com.kienhoang.linguatap.web.LookupBridge
import org.json.JSONArray

/**
 * The single-tab browser. Learn mode turns a tap on ordinary text into a lookup; links, buttons,
 * fields and editable regions keep their normal behavior. A selection offers a phrase lookup pill.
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
    val entries by viewModel.vocabularyEntries.collectAsStateWithLifecycle()
    val openUrlRequest by viewModel.openUrlRequest.collectAsStateWithLifecycle()

    var addressField by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue("")) }
    var currentUrl by rememberSaveable { mutableStateOf(HOME_URL) }
    var editing by remember { mutableStateOf(false) }
    var canGoBack by remember { mutableStateOf(false) }
    var canGoForward by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    var progress by remember { mutableFloatStateOf(0f) }
    var failedUrl by remember { mutableStateOf<String?>(null) }
    var errorDetail by remember { mutableStateOf<String?>(null) }

    val editingState = rememberUpdatedState(editing)
    val addressFocus = remember { FocusRequester() }
    val script = remember(context) {
        context.assets.open("lookup.js").bufferedReader(Charsets.UTF_8).use { it.readText() }
    }
    val backgroundColor = MaterialTheme.colorScheme.background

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

    val webView =
        remember(context, viewModel) {
            WebView(context).apply {
                setBackgroundColor(backgroundColor.toArgb())
                settings.apply {
                    javaScriptEnabled = true
                    domStorageEnabled = true
                    loadsImagesAutomatically = true
                    mediaPlaybackRequiresUserGesture = true
                    setSupportMultipleWindows(false)
                    javaScriptCanOpenWindowsAutomatically = false
                    setSupportZoom(true)
                    builtInZoomControls = false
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
        }

    fun applySavedWords() {
        val words = viewModel.vocabularyEntries.value.map { it.word }.distinct().take(500)
        val payload = JSONArray(words).toString()
        runCatching {
            webView.evaluateJavascript(
                "window.__linguatapSetSavedWords && window.__linguatapSetSavedWords($payload);",
                null,
            )
        }
    }

    fun load(raw: String, normalize: Boolean = true) {
        val url = if (normalize) normalizeAddress(raw) else raw
        failedUrl = null
        errorDetail = null
        if (isHomeUrl(url)) {
            currentUrl = HOME_URL
            addressField = TextFieldValue("")
        } else {
            currentUrl = url
            addressField = TextFieldValue(url)
        }
        loading = true
        progress = 0f
        webView.loadUrl(url)
    }

    fun submitAddress() {
        val target = addressField.text
        focusManager.clearFocus()
        keyboard?.hide()
        load(target)
    }

    // WebView is a platform view: its clients are installed once, then read current Compose state
    // through the rememberUpdatedState holder above.
    DisposableEffect(webView) {
        webView.webViewClient =
            object : WebViewClient() {
                override fun onPageStarted(
                    view: WebView?,
                    url: String?,
                    favicon: Bitmap?,
                ) {
                    val target = url ?: return
                    currentUrl = target
                    failedUrl = null
                    errorDetail = null
                    loading = true
                    progress = 0f
                    if (!editingState.value) addressField = TextFieldValue(displayAddress(target))
                    canGoBack = webView.canGoBack()
                    canGoForward = webView.canGoForward()
                }

                override fun onPageFinished(
                    view: WebView?,
                    url: String?,
                ) {
                    loading = false
                    progress = 1f
                    val target = url ?: view?.url ?: return
                    currentUrl = target
                    if (!editingState.value) addressField = TextFieldValue(displayAddress(target))
                    canGoBack = webView.canGoBack()
                    canGoForward = webView.canGoForward()
                    // Re-injecting is harmless (the page script guards itself) and keeps older
                    // WebViews working when document-start injection is unavailable.
                    webView.evaluateJavascript(script, null)
                    webView.evaluateJavascript(
                        "window.__linguatapSetLearnMode(${viewModel.learnMode.value});",
                        null,
                    )
                    applySavedWords()
                }

                override fun doUpdateVisitedHistory(
                    view: WebView?,
                    url: String?,
                    isReload: Boolean,
                ) {
                    canGoBack = webView.canGoBack()
                    canGoForward = webView.canGoForward()
                    if (!url.isNullOrBlank() && !editingState.value) {
                        currentUrl = url
                        addressField = TextFieldValue(displayAddress(url))
                    }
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
                    failedUrl = request.url.toString()
                    errorDetail = error?.description?.toString()
                    loading = false
                    progress = 0f
                }

                override fun onReceivedSslError(
                    view: WebView?,
                    handler: SslErrorHandler?,
                    error: android.net.http.SslError?,
                ) {
                    handler?.cancel()
                    failedUrl = error?.url ?: view?.url
                    errorDetail = null
                    loading = false
                }
            }

        webView.webChromeClient =
            object : WebChromeClient() {
                override fun onProgressChanged(
                    view: WebView?,
                    newProgress: Int,
                ) {
                    progress = newProgress / 100f
                    if (newProgress >= 100) loading = false
                }

                override fun onReceivedTitle(
                    view: WebView?,
                    title: String?,
                ) = Unit

                override fun onShowFileChooser(
                    view: WebView?,
                    filePathCallback: ValueCallback<Array<Uri>>?,
                    fileChooserParams: WebChromeClient.FileChooserParams?,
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
                            if (params?.mode == WebChromeClient.FileChooserParams.MODE_OPEN_MULTIPLE) {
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

        onDispose {
            webView.stopLoading()
            webView.webChromeClient = null
            webView.webViewClient = WebViewClient()
            webView.destroy()
        }
    }

    LaunchedEffect(backgroundColor) {
        webView.setBackgroundColor(backgroundColor.toArgb())
    }

    LaunchedEffect(Unit) {
        if (viewModel.openUrlRequest.value != null) return@LaunchedEffect
        val restored = currentUrl.takeIf { it.isNotBlank() } ?: HOME_URL
        if (webView.url == null) load(restored, normalize = false)
    }

    LaunchedEffect(openUrlRequest) {
        val request = openUrlRequest ?: return@LaunchedEffect
        load(request.url, normalize = false)
        viewModel.consumeOpenUrl(request)
    }

    LaunchedEffect(learnMode) {
        webView.evaluateJavascript(
            "window.__linguatapSetLearnMode && window.__linguatapSetLearnMode($learnMode);",
            null,
        )
    }

    val savedWords = remember(entries) { entries.map { it.word }.distinct().take(500) }
    LaunchedEffect(savedWords) {
        applySavedWords()
    }

    LaunchedEffect(lookup.visible) {
        if (lookup.visible) {
            focusManager.clearFocus()
            keyboard?.hide()
        } else {
            webView.evaluateJavascript(
                "window.__linguatapClearHighlight && window.__linguatapClearHighlight();",
                null,
            )
        }
    }

    BackHandler(enabled = active) {
        when {
            lookup.visible -> viewModel.closeLookup()
            editing -> {
                focusManager.clearFocus()
                addressField = TextFieldValue(displayAddress(currentUrl))
            }
            webView.canGoBack() -> webView.goBack()
            else -> activity?.finish()
        }
    }

    val saved = remember(entries, lookup.savedId) {
        lookup.savedId.isNotBlank() && entries.any { it.id == lookup.savedId }
    }

    Column(modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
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
                } else if (editing) {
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

        Box(Modifier.weight(1f).fillMaxWidth()) {
            AndroidView(
                factory = { webView },
                modifier = Modifier.fillMaxSize().testTag("browser_webview"),
                update = { it.setBackgroundColor(backgroundColor.toArgb()) },
            )
            val errorUrl = failedUrl
            if (errorUrl != null) {
                PageErrorOverlay(
                    detail = errorDetail,
                    onRetry = { load(errorUrl, normalize = false) },
                    onHome = { load(HOME_URL, normalize = false) },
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
        }

        if (!editing) {
            BrowserBottomBar(
                canGoBack = canGoBack,
                canGoForward = canGoForward,
                loading = loading,
                vocabularyCount = entries.size,
                onBack = { if (webView.canGoBack()) webView.goBack() },
                onForward = { if (webView.canGoForward()) webView.goForward() },
                onHome = {
                    focusManager.clearFocus()
                    load(HOME_URL, normalize = false)
                },
                onReload = {
                    if (loading) webView.stopLoading() else webView.reload()
                },
                onVocabulary = {
                    focusManager.clearFocus()
                    keyboard?.hide()
                    viewModel.openVocabulary()
                },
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
                    if (addressField.text.isNotEmpty()) {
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
                        Spacer(Modifier.width(8.dp))
                    }
                }
            }

            Surface(
                onClick = onToggleLearnMode,
                shape = RoundedCornerShape(50),
                color = if (learnMode) colors.primaryContainer else colors.surfaceVariant,
                contentColor = if (learnMode) colors.onPrimaryContainer else colors.onSurfaceVariant,
                border = if (learnMode) BorderStroke(1.dp, colors.primary.copy(alpha = 0.45f)) else null,
                modifier =
                    Modifier
                        .height(42.dp)
                        .semantics {
                            contentDescription = learnLabel
                        },
            ) {
                Row(
                    Modifier.padding(horizontal = 11.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(Icons.Outlined.Translate, contentDescription = null, modifier = Modifier.size(17.dp))
                    Text(
                        stringResource(R.string.learn_mode),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                        maxLines = 1,
                    )
                    Box(
                        Modifier
                            .size(6.dp)
                            .background(if (learnMode) colors.primary else colors.outline, CircleShape),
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
    vocabularyCount: Int,
    onBack: () -> Unit,
    onForward: () -> Unit,
    onHome: () -> Unit,
    onReload: () -> Unit,
    onVocabulary: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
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
                BrowserAction(
                    icon = Icons.Outlined.Home,
                    label = stringResource(R.string.home),
                    enabled = true,
                    onClick = onHome,
                    modifier = Modifier.weight(1f),
                )
                BrowserAction(
                    icon = if (loading) Icons.Outlined.Close else Icons.Outlined.Refresh,
                    label = stringResource(if (loading) R.string.stop_loading else R.string.reload),
                    enabled = true,
                    onClick = onReload,
                    modifier = Modifier.weight(1f),
                )
                IconButton(
                    onClick = onVocabulary,
                    modifier = Modifier.weight(1f).height(56.dp),
                ) {
                    BadgedBox(
                        badge = {
                            if (vocabularyCount > 0) {
                                Badge {
                                    Text(if (vocabularyCount > 99) "99+" else vocabularyCount.toString())
                                }
                            }
                        },
                    ) {
                        Icon(
                            Icons.AutoMirrored.Outlined.MenuBook,
                            contentDescription = stringResource(R.string.open_vocabulary),
                            tint = colors.onSurfaceVariant,
                        )
                    }
                }
            }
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
