package com.kienhoang.linguatap.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.DragHandle
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.kienhoang.linguatap.R
import com.kienhoang.linguatap.data.Bookmark
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

/** The saved pages in the user's order: tap one to open it in the current tab, drag to reorder. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BookmarksSheet(
    bookmarks: List<Bookmark>,
    onDismiss: () -> Unit,
    onOpen: (Bookmark) -> Unit,
    onDelete: (Bookmark) -> Unit,
    onMove: (Int, Int) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = colors.surface,
        dragHandle = { BottomSheetDefaults.DragHandle() },
    ) {
        Column(Modifier.fillMaxWidth().padding(bottom = 20.dp)) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    stringResource(R.string.bookmarks),
                    style = MaterialTheme.typography.titleLarge,
                    color = colors.onSurface,
                    modifier = Modifier.weight(1f),
                )
                if (bookmarks.isNotEmpty()) {
                    Text(
                        bookmarks.size.toString(),
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.onSurfaceVariant,
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            if (bookmarks.isEmpty()) {
                EmptyBookmarks()
            } else {
                HorizontalDivider(color = colors.outlineVariant)
                BookmarkList(
                    bookmarks = bookmarks,
                    onOpen = onOpen,
                    onDelete = onDelete,
                    onMove = onMove,
                )
            }
        }
    }
}

/**
 * The reorderable bookmark rows. While a row is dragged it follows the finger, swaps with the
 * neighbours it crosses, and the list scrolls when the row is held near an edge. Only the final
 * order is sent to [onMove], so a cancelled drag leaves the saved order untouched.
 */
@Composable
private fun BookmarkList(
    bookmarks: List<Bookmark>,
    onOpen: (Bookmark) -> Unit,
    onDelete: (Bookmark) -> Unit,
    onMove: (Int, Int) -> Unit,
) {
    val items = remember(bookmarks) {
        mutableStateListOf<Bookmark>().apply { addAll(bookmarks) }
    }
    val listState = rememberLazyListState()
    val density = LocalDensity.current
    var draggedUrl by remember { mutableStateOf<String?>(null) }
    var dragStartIndex by remember { mutableIntStateOf(-1) }
    var dragOffset by remember { mutableFloatStateOf(0f) }

    fun swapWithNeighbour() {
        val url = draggedUrl ?: return
        val currentIndex = items.indexOfFirst { it.url == url }
        if (currentIndex < 0) return
        val visible = listState.layoutInfo.visibleItemsInfo
        val current = visible.firstOrNull { it.key == url } ?: return
        val center = current.offset + current.size / 2f + dragOffset

        val next = visible.firstOrNull { it.index == currentIndex + 1 }
        if (next != null && center > next.offset + next.size / 2f) {
            val dragged = items[currentIndex]
            items[currentIndex] = items[currentIndex + 1]
            items[currentIndex + 1] = dragged
            // Keep the dragged row under the finger after the swap shifts its layout slot.
            val newOffset = next.offset + next.size - current.size
            dragOffset += current.offset - newOffset
            return
        }
        val previous = visible.firstOrNull { it.index == currentIndex - 1 }
        if (previous != null && center < previous.offset + previous.size / 2f) {
            val dragged = items[currentIndex]
            items[currentIndex] = items[currentIndex - 1]
            items[currentIndex - 1] = dragged
            dragOffset += current.offset - previous.offset
        }
    }

    fun settleDrag(commit: Boolean) {
        val url = draggedUrl ?: return
        val from = dragStartIndex
        val to = items.indexOfFirst { it.url == url }
        draggedUrl = null
        dragStartIndex = -1
        dragOffset = 0f
        if (!commit) {
            items.clear()
            items.addAll(bookmarks)
        } else if (from >= 0 && to >= 0 && from != to) {
            onMove(from, to)
        }
    }

    LaunchedEffect(draggedUrl) {
        val url = draggedUrl ?: return@LaunchedEffect
        val edge = with(density) { 56.dp.toPx() }
        val step = with(density) { 6.dp.toPx() }
        while (isActive) {
            if (draggedUrl != url) return@LaunchedEffect
            val layout = listState.layoutInfo
            val current = layout.visibleItemsInfo.firstOrNull { it.key == url }
            if (current != null) {
                val center = current.offset + current.size / 2f + dragOffset
                val delta =
                    when {
                        center < layout.viewportStartOffset + edge -> -step
                        center > layout.viewportEndOffset - edge -> step
                        else -> 0f
                    }
                if (delta != 0f) {
                    val consumed = listState.scrollBy(delta)
                    if (consumed != 0f) {
                        // The layout moved up/down by the scroll; compensate so the row stays put.
                        dragOffset += consumed
                        swapWithNeighbour()
                    }
                }
            }
            delay(16L)
        }
    }

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxWidth().heightIn(max = 420.dp),
        contentPadding = PaddingValues(vertical = 4.dp),
    ) {
        itemsIndexed(items, key = { _, bookmark -> bookmark.url }) { _, bookmark ->
            val dragging = bookmark.url == draggedUrl
            BookmarkRow(
                bookmark = bookmark,
                dragging = dragging,
                dragOffset = { if (bookmark.url == draggedUrl) dragOffset else 0f },
                onOpen = { onOpen(bookmark) },
                onDelete = { onDelete(bookmark) },
                onDragStart = {
                    draggedUrl = bookmark.url
                    dragStartIndex = items.indexOfFirst { it.url == bookmark.url }
                    dragOffset = 0f
                },
                onDrag = { delta ->
                    if (draggedUrl == bookmark.url) {
                        dragOffset += delta
                        swapWithNeighbour()
                    }
                },
                onDragEnd = { if (draggedUrl == bookmark.url) settleDrag(commit = true) },
                onDragCancel = { if (draggedUrl == bookmark.url) settleDrag(commit = false) },
            )
        }
    }
}

@Composable
private fun BookmarkRow(
    bookmark: Bookmark,
    dragging: Boolean,
    dragOffset: () -> Float,
    onOpen: () -> Unit,
    onDelete: () -> Unit,
    onDragStart: () -> Unit,
    onDrag: (Float) -> Unit,
    onDragEnd: () -> Unit,
    onDragCancel: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val rowShape = RoundedCornerShape(12.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .zIndex(if (dragging) 1f else 0f)
            .graphicsLayer {
                translationY = dragOffset()
                shadowElevation = if (dragging) 6.dp.toPx() else 0f
                this.shape = rowShape
                clip = dragging
            }
            .then(if (dragging) Modifier.background(colors.surface) else Modifier)
            .clickable(onClick = onOpen)
            .padding(start = 12.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Surface(
            shape = CircleShape,
            color = colors.surfaceVariant,
            modifier = Modifier.size(34.dp),
        ) {
            Icon(
                Icons.Outlined.Public,
                contentDescription = null,
                tint = colors.primary,
                modifier = Modifier.padding(8.dp),
            )
        }
        Column(
            Modifier.weight(1f).padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            Text(
                bookmark.label,
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val host = bookmark.host
            if (!host.isNullOrBlank()) {
                Text(
                    host,
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        ReorderHandle(
            onDragStart = onDragStart,
            onDrag = onDrag,
            onDragEnd = onDragEnd,
            onDragCancel = onDragCancel,
        )
        IconButton(onClick = onDelete) {
            Icon(
                Icons.Outlined.DeleteOutline,
                contentDescription = stringResource(R.string.delete_bookmark),
                tint = colors.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
private fun ReorderHandle(
    onDragStart: () -> Unit,
    onDrag: (Float) -> Unit,
    onDragEnd: () -> Unit,
    onDragCancel: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val description = stringResource(R.string.reorder_bookmark)
    val currentOnDragStart by rememberUpdatedState(onDragStart)
    val currentOnDrag by rememberUpdatedState(onDrag)
    val currentOnDragEnd by rememberUpdatedState(onDragEnd)
    val currentOnDragCancel by rememberUpdatedState(onDragCancel)
    Box(
        Modifier
            .size(44.dp)
            .semantics { contentDescription = description }
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragStart = { currentOnDragStart() },
                    onDrag = { change, dragAmount ->
                        change.consume()
                        currentOnDrag(dragAmount.y)
                    },
                    onDragEnd = { currentOnDragEnd() },
                    onDragCancel = { currentOnDragCancel() },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            Icons.Outlined.DragHandle,
            contentDescription = null,
            tint = colors.onSurfaceVariant,
            modifier = Modifier.size(22.dp),
        )
    }
}

@Composable
private fun EmptyBookmarks() {
    val colors = MaterialTheme.colorScheme
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(
            Icons.Outlined.BookmarkBorder,
            contentDescription = null,
            tint = colors.onSurfaceVariant,
            modifier = Modifier.size(36.dp),
        )
        Text(
            stringResource(R.string.bookmarks_empty_title),
            style = MaterialTheme.typography.titleMedium,
            color = colors.onSurface,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            stringResource(R.string.bookmarks_empty_body),
            style = MaterialTheme.typography.bodyMedium,
            color = colors.onSurfaceVariant,
        )
        Spacer(Modifier.width(1.dp))
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = colors.surfaceVariant.copy(alpha = 0.6f),
        ) {
            Text(
                stringResource(R.string.bookmarks_empty_hint),
                style = MaterialTheme.typography.labelMedium,
                color = colors.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            )
        }
    }
}
