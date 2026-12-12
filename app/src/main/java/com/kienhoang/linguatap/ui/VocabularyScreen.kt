package com.kienhoang.linguatap.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kienhoang.linguatap.R
import com.kienhoang.linguatap.data.SavedEntry
import com.kienhoang.linguatap.data.VocabularyKind
import com.kienhoang.linguatap.data.filterVocabulary
import com.kienhoang.linguatap.data.vocabularyCsv
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun VocabularyScreen(viewModel: AppViewModel) {
    val entries by viewModel.vocabularyEntries.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current

    var query by rememberSaveable { mutableStateOf("") }
    var kindIndex by rememberSaveable { mutableIntStateOf(0) }
    val kind = VocabularyKind.entries[kindIndex.coerceIn(0, VocabularyKind.entries.lastIndex)]
    var selected by remember { mutableStateOf<SavedEntry?>(null) }
    var pendingDelete by remember { mutableStateOf<SavedEntry?>(null) }

    val filtered = remember(entries, query, kind) { filterVocabulary(entries, query, kind) }
    val latestEntries = rememberUpdatedState(entries)
    val exportName = stringResource(R.string.export_file_name)

    val exportLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
            if (uri == null) return@rememberLauncherForActivityResult
            val snapshot = latestEntries.value
            scope.launch {
                val written =
                    withContext(Dispatchers.IO) {
                        runCatching {
                            val csv = vocabularyCsv(snapshot)
                            val stream = context.contentResolver.openOutputStream(uri)
                                ?: error("Could not open the export file")
                            stream.use { it.write(csv.toByteArray(Charsets.UTF_8)) }
                        }.isSuccess
                    }
                viewModel.notify(if (written) R.string.export_success else R.string.export_failed)
            }
        }

    BackHandler {
        when {
            pendingDelete != null -> pendingDelete = null
            selected != null -> selected = null
            else -> viewModel.closeVocabulary()
        }
    }

    LaunchedEffect(Unit) {
        focusManager.clearFocus()
    }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxSize()) {
            VocabularyTopBar(
                count = entries.size,
                canExport = entries.isNotEmpty(),
                onBack = viewModel::closeVocabulary,
                onExport = {
                    if (entries.isEmpty()) {
                        viewModel.notify(R.string.export_empty)
                    } else {
                        exportLauncher.launch(exportName)
                    }
                },
            )

            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                placeholder = {
                    Text(
                        stringResource(R.string.vocabulary_search_hint),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                leadingIcon = {
                    Icon(Icons.Outlined.Search, contentDescription = null, modifier = Modifier.size(19.dp))
                },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { query = "" }) {
                            Icon(
                                Icons.Outlined.Close,
                                contentDescription = stringResource(R.string.clear_search),
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
            )

            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilterChip(
                    selected = kind == VocabularyKind.ALL,
                    onClick = { kindIndex = VocabularyKind.ALL.ordinal },
                    label = { Text(stringResource(R.string.filter_all)) },
                )
                FilterChip(
                    selected = kind == VocabularyKind.WORDS,
                    onClick = { kindIndex = VocabularyKind.WORDS.ordinal },
                    label = { Text(stringResource(R.string.filter_words)) },
                )
                FilterChip(
                    selected = kind == VocabularyKind.PHRASES,
                    onClick = { kindIndex = VocabularyKind.PHRASES.ordinal },
                    label = { Text(stringResource(R.string.filter_phrases)) },
                )
            }

            if (filtered.isEmpty()) {
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    EmptyVocabulary(
                        hasEntries = entries.isNotEmpty(),
                        modifier = Modifier.align(Alignment.Center),
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(filtered, key = { it.id }) { entry ->
                        VocabularyRow(
                            entry = entry,
                            onClick = { selected = entry },
                            onSpeak = { viewModel.speak(entry.word) },
                        )
                    }
                }
            }
        }
    }

    val detail = selected
    if (detail != null) {
        SavedEntrySheet(
            entry = detail,
            onDismiss = { selected = null },
            onSpeak = viewModel::speak,
            onOpenSource = {
                val url = detail.sourceUrl
                if (url != null) {
                    selected = null
                    viewModel.openSourcePage(url)
                }
            },
            onDelete = { pendingDelete = detail },
        )
    }

    val deleting = pendingDelete
    if (deleting != null) {
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text(stringResource(R.string.delete_word_title, deleting.word)) },
            text = { Text(stringResource(R.string.delete_word_body)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.deleteSaved(deleting)
                        pendingDelete = null
                        if (selected?.id == deleting.id) selected = null
                    },
                ) {
                    Text(
                        stringResource(R.string.delete_word),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) {
                    Text(stringResource(R.string.cancel))
                }
            },
        )
    }
}

@Composable
private fun VocabularyTopBar(
    count: Int,
    canExport: Boolean,
    onBack: () -> Unit,
    onExport: () -> Unit,
) {
    Surface(color = MaterialTheme.colorScheme.surface) {
        Column {
            Row(
                Modifier.fillMaxWidth().height(64.dp).padding(start = 4.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onBack) {
                    Icon(
                        Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.back),
                    )
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        stringResource(R.string.vocabulary_title),
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        stringResource(R.string.vocabulary_count, count),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(onClick = onExport, enabled = canExport) {
                    Icon(
                        Icons.Outlined.FileDownload,
                        contentDescription = stringResource(R.string.export_csv),
                        tint =
                            if (canExport) {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
                            },
                    )
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        }
    }
}

@Composable
private fun VocabularyRow(
    entry: SavedEntry,
    onClick: () -> Unit,
    onSpeak: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        color = colors.surface,
        border = BorderStroke(1.dp, colors.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            Modifier.padding(start = 15.dp, end = 4.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        entry.word,
                        style = MaterialTheme.typography.titleLarge,
                        color = colors.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (entry.isPhrase) {
                        Spacer(Modifier.width(7.dp))
                        Surface(
                            shape = RoundedCornerShape(4.dp),
                            color = colors.secondaryContainer,
                            contentColor = colors.onSecondaryContainer,
                        ) {
                            Text(
                                stringResource(R.string.phrase_badge),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                            )
                        }
                    }
                }
                if (entry.ipa != null) {
                    Text(
                        entry.ipa,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.primary,
                    )
                }
                val meaning = entry.meaningSummary.replace("\n", " · ")
                if (meaning.isNotBlank()) {
                    Text(
                        meaning,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                val meta =
                    listOfNotNull(
                        entry.sourceHost,
                        formatSavedDate(entry.savedAt).takeIf { it.isNotBlank() },
                    ).joinToString(" · ")
                if (meta.isNotBlank()) {
                    Text(
                        meta,
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.onSurfaceVariant.copy(alpha = 0.85f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            IconButton(onClick = onSpeak, modifier = Modifier.size(44.dp)) {
                Icon(
                    Icons.AutoMirrored.Filled.VolumeUp,
                    contentDescription = stringResource(R.string.pronounce),
                    tint = colors.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

@Composable
private fun EmptyVocabulary(
    hasEntries: Boolean,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier.padding(horizontal = 36.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            Icons.AutoMirrored.Outlined.MenuBook,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
            modifier = Modifier.size(52.dp),
        )
        Spacer(Modifier.height(14.dp))
        Text(
            stringResource(if (hasEntries) R.string.empty_search_title else R.string.empty_vocabulary_title),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            stringResource(if (hasEntries) R.string.empty_search_body else R.string.empty_vocabulary_body),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
