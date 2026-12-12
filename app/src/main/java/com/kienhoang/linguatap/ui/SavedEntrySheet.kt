package com.kienhoang.linguatap.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.kienhoang.linguatap.R
import com.kienhoang.linguatap.data.SavedEntry

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SavedEntrySheet(
    entry: SavedEntry,
    onDismiss: () -> Unit,
    onSpeak: (String) -> Unit,
    onOpenSource: () -> Unit,
    onDelete: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        dragHandle = { BottomSheetDefaults.DragHandle() },
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            WordHeader(
                word = entry.word,
                ipa = entry.ipa,
                onSpeak = { onSpeak(entry.word) },
                onClose = onDismiss,
            )

            val savedAt = formatSavedDate(entry.savedAt)
            val savedLabel = if (savedAt.isNotBlank()) stringResource(R.string.saved_on, savedAt) else null
            val meta = listOfNotNull(entry.sourceHost, savedLabel).joinToString(" · ")
            if (meta.isNotBlank()) {
                Text(
                    meta,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (entry.sourceUrl != null) {
                    OutlinedButton(onClick = onOpenSource, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Outlined.OpenInNew, contentDescription = null, modifier = Modifier.size(17.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.open_source))
                    }
                }
                OutlinedButton(
                    onClick = onDelete,
                    modifier = if (entry.sourceUrl != null) Modifier.weight(1f) else Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f)),
                ) {
                    Icon(Icons.Outlined.DeleteOutline, contentDescription = null, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.delete_word))
                }
            }

            MeaningSections(
                meanings = entry.meanings,
                translation = entry.translation,
            )

            entry.sentence?.let { sentence ->
                ContextSection(
                    sentence = sentence,
                    translation = entry.sentenceTranslation,
                    onSpeak = { onSpeak(sentence) },
                )
            }

            ExamplesSection(entry.examples, onSpeak)


            entry.sourceTitle?.takeIf { it.isNotBlank() }?.let { title ->
                Text(
                    title,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                )
            }
        }
    }
}
