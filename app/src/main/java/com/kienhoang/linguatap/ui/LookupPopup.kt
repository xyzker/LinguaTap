package com.kienhoang.linguatap.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.outlined.BookmarkAdd
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import com.kienhoang.linguatap.R
import com.kienhoang.linguatap.lookup.LookupProblem

/**
 * The word card as a compact floating popup. Pronunciation sits inline after the word, meanings,
 * the page sentence and examples use tighter type and spacing so the whole card fits without
 * scrolling most of the time.
 */
@Composable
internal fun LookupPopup(
    state: LookupUiState,
    saved: Boolean,
    onDismiss: () -> Unit,
    onRetry: () -> Unit,
    onSpeak: (String) -> Unit,
    onSave: () -> Unit,
    onOpenVocabulary: () -> Unit,
) {
    if (!state.visible) return
    val configuration = LocalConfiguration.current
    val density = LocalDensity.current
    val marginPx = with(density) { 10.dp.roundToPx() }
    val gapPx = with(density) { 8.dp.roundToPx() }
    val cardWidth = minOf(360.dp, (configuration.screenWidthDp.dp - 20.dp).coerceAtLeast(240.dp))
    val maxHeight = minOf(400.dp, configuration.screenHeightDp.dp * 0.7f)
    val bodyMaxHeight = (maxHeight - 54.dp).coerceAtLeast(150.dp)
    // Position the card as if it were already full height: the loading card and the
    // finished card then share one top edge, so the bookmark never moves under the finger.
    val placementHeightPx = with(density) { maxHeight.roundToPx() }
    val positionProvider =
        remember(state.anchor, marginPx, gapPx, placementHeightPx) {
            WordPopupPositionProvider(state.anchor, marginPx, gapPx, placementHeightPx)
        }
    val word = state.displayWord.ifBlank { state.query }

    Popup(
        popupPositionProvider = positionProvider,
        onDismissRequest = onDismiss,
        properties =
            PopupProperties(
                focusable = true,
                dismissOnBackPress = true,
                dismissOnClickOutside = true,
                clippingEnabled = false,
            ),
    ) {
        Surface(
            modifier = Modifier.width(cardWidth),
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 3.dp,
            shadowElevation = 12.dp,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            Column {
                PopupHeader(
                    word = word,
                    ipa = state.entry?.ipa,
                    saved = saved,
                    loading = state.loading,
                    onSpeak = { onSpeak(word) },
                    onSave = onSave,
                    onOpenVocabulary = onOpenVocabulary,
                    onClose = onDismiss,
                )
                Column(
                    Modifier
                        .heightIn(max = bodyMaxHeight)
                        .verticalScroll(rememberScrollState())
                        .padding(start = 14.dp, end = 14.dp, bottom = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (state.loading) {
                        Row(
                            Modifier.padding(top = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(8.dp))
                            Text(
                                stringResource(R.string.lookup_loading, state.query),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    } else {
                        val entry = state.entry
                        if (entry == null) {
                            ProblemBlock(state.problem, onRetry)
                        } else {
                            MeaningSections(
                                meanings = entry.meanings,
                                translation = null,
                                compact = true,
                            )
                        }
                        state.contextSentence?.let { sentence ->
                            ContextSection(
                                sentence = sentence,
                                onSpeak = { onSpeak(sentence) },
                                compact = true,
                            )
                        }
                        ExamplesSection(
                            state.entry?.examples.orEmpty(),
                            onSpeak,
                            compact = true,
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PopupHeader(
    word: String,
    ipa: String?,
    saved: Boolean,
    loading: Boolean,
    onSpeak: () -> Unit,
    onSave: () -> Unit,
    onOpenVocabulary: () -> Unit,
    onClose: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Box(
        Modifier
            .fillMaxWidth()
            .padding(start = 14.dp, end = 2.dp, top = 6.dp, bottom = 2.dp),
    ) {
        Row(Modifier.align(Alignment.TopEnd)) {
            IconButton(
                onClick = if (saved) onOpenVocabulary else onSave,
                enabled = saved || !loading,
                modifier = Modifier.size(34.dp),
            ) {
                Icon(
                    if (saved) Icons.Filled.Bookmark else Icons.Outlined.BookmarkAdd,
                    contentDescription =
                        stringResource(
                            if (saved) R.string.saved_in_vocabulary else R.string.add_to_vocabulary,
                        ),
                    tint =
                        when {
                            saved -> colors.primary
                            loading -> colors.onSurfaceVariant.copy(alpha = 0.35f)
                            else -> colors.onSurfaceVariant
                        },
                    modifier = Modifier.size(20.dp),
                )
            }
            IconButton(onClick = onClose, modifier = Modifier.size(34.dp)) {
                Icon(
                    Icons.Outlined.Close,
                    contentDescription = stringResource(R.string.close),
                    tint = colors.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
        FlowRow(
            modifier = Modifier.fillMaxWidth().padding(end = 68.dp, top = 3.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                word,
                style = MaterialTheme.typography.titleLarge,
                color = colors.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            PronounceInline(ipa = ipa, onSpeak = onSpeak)
        }
    }
}

/** The speaker and IPA directly after the word, instead of a pill on its own line. */
@Composable
private fun PronounceInline(
    ipa: String?,
    onSpeak: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        onClick = onSpeak,
        shape = RoundedCornerShape(50),
        color = colors.surfaceVariant,
        contentColor = colors.primary,
        border = BorderStroke(1.dp, colors.primary.copy(alpha = 0.35f)),
    ) {
        Row(
            Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                Icons.AutoMirrored.Filled.VolumeUp,
                contentDescription = stringResource(R.string.pronounce),
                modifier = Modifier.size(14.dp),
            )
            Spacer(Modifier.width(3.dp))
            Text(
                ipa ?: stringResource(R.string.listen),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Medium,
                color = colors.primary,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun ProblemBlock(
    problem: LookupProblem?,
    onRetry: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val message =
        when (problem) {
            LookupProblem.OFFLINE -> stringResource(R.string.lookup_error_offline)
            LookupProblem.NETWORK -> stringResource(R.string.lookup_error_network)
            else -> stringResource(R.string.no_definition)
        }
    Surface(
        shape = RoundedCornerShape(12.dp),
        color =
            if (problem == LookupProblem.OFFLINE || problem == LookupProblem.NETWORK) {
                colors.errorContainer.copy(alpha = 0.45f)
            } else {
                colors.surfaceVariant.copy(alpha = 0.6f)
            },
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (problem == LookupProblem.OFFLINE || problem == LookupProblem.NETWORK) {
                    Icon(
                        Icons.Outlined.CloudOff,
                        contentDescription = null,
                        tint = colors.onSurfaceVariant,
                        modifier = Modifier.size(17.dp),
                    )
                    Spacer(Modifier.width(7.dp))
                }
                Text(
                    message,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurface,
                    fontWeight = FontWeight.Medium,
                )
            }
            if (problem == LookupProblem.OFFLINE || problem == LookupProblem.NETWORK) {
                TextButton(onClick = onRetry, modifier = Modifier.align(Alignment.End)) {
                    Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(5.dp))
                    Text(stringResource(R.string.retry))
                }
            }
        }
    }
}

private class WordPopupPositionProvider(
    private val anchor: LookupAnchor?,
    private val marginPx: Int,
    private val gapPx: Int,
    private val placementHeightPx: Int,
) : PopupPositionProvider {
    private var frozen: IntOffset? = null

    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize,
    ): IntOffset {
        frozen?.let { return it }
        val placementHeight = maxOf(popupContentSize.height, placementHeightPx)
        val maxX = (windowSize.width - popupContentSize.width - marginPx).coerceAtLeast(marginPx)
        val maxY = (windowSize.height - placementHeight - marginPx).coerceAtLeast(marginPx)
        // Keep the browser's address bar visible: the card may cover the page, never the chrome.
        val minY = maxOf(marginPx, anchorBounds.top + marginPx)
        val noAnchor = anchor == null || anchor.viewportWidth <= 1f || anchor.viewportHeight <= 1f
        val centerX =
            if (noAnchor || anchorBounds.width <= 0) {
                windowSize.width / 2f
            } else {
                anchorBounds.left + ((anchor.left + anchor.right) / 2f) * (anchorBounds.width.toFloat() / anchor.viewportWidth)
            }
        val wordTop =
            if (noAnchor || anchorBounds.height <= 0) {
                windowSize.height * 0.3f
            } else {
                anchorBounds.top + anchor.top * (anchorBounds.height.toFloat() / anchor.viewportHeight)
            }
        val wordBottom =
            if (noAnchor || anchorBounds.height <= 0) {
                wordTop
            } else {
                anchorBounds.top + anchor.bottom * (anchorBounds.height.toFloat() / anchor.viewportHeight)
            }

        var x = (centerX - popupContentSize.width / 2f).toInt()
        x = x.coerceIn(marginPx, maxX)
        var y = (wordTop - gapPx - placementHeight).toInt()
        if (y < minY) y = (wordBottom + gapPx).toInt()
        y = y.coerceIn(minY.coerceAtMost(maxY), maxY)
        val position = IntOffset(x, y)
        if (popupContentSize.width > 0 && popupContentSize.height > 0) frozen = position
        return position
    }
}
