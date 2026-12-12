package com.kienhoang.linguatap.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.kienhoang.linguatap.R
import com.kienhoang.linguatap.lookup.DictionaryExample
import com.kienhoang.linguatap.lookup.DictionaryMeaning

/** Word, IPA/listen pill and close affordance shared by the lookup and vocabulary cards. */
@Composable
internal fun WordHeader(
    word: String,
    ipa: String?,
    onSpeak: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        Column(Modifier.weight(1f)) {
            Text(
                word,
                style =
                    if (word.length > 30) {
                        MaterialTheme.typography.headlineSmall
                    } else {
                        MaterialTheme.typography.headlineMedium
                    },
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.size(8.dp))
            PronouncePill(ipa, onSpeak)
        }
        IconButton(onClick = onClose) {
            Icon(Icons.Outlined.Close, contentDescription = stringResource(R.string.close))
        }
    }
}

@Composable
internal fun PronouncePill(
    ipa: String?,
    onSpeak: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(50),
        color = colors.surfaceVariant,
        border = BorderStroke(1.dp, colors.primary.copy(alpha = 0.4f)),
        modifier = Modifier.clickable(onClick = onSpeak),
    ) {
        Row(
            Modifier.padding(start = 10.dp, end = 12.dp, top = 5.dp, bottom = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                Icons.AutoMirrored.Filled.VolumeUp,
                contentDescription = stringResource(R.string.pronounce),
                tint = colors.primary,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(6.dp))
            if (ipa != null) {
                Text(
                    stringResource(R.string.accent_us),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = colors.primary,
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    ipa,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = colors.primary,
                )
            } else {
                Text(
                    stringResource(R.string.listen),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.primary,
                )
            }
        }
    }
}

@Composable
internal fun MeaningSections(
    meanings: List<DictionaryMeaning>,
    translation: String?,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
) {
    Column(
        modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(if (compact) 7.dp else 10.dp),
    ) {
        if (meanings.isEmpty()) {
            if (translation != null) {
                Text(
                    stringResource(R.string.translation),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                )
                Text(
                    translation,
                    style = if (compact) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            } else {
                Text(
                    stringResource(R.string.no_definition),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            return@Column
        }
        meanings.forEachIndexed { index, group ->
            if (index > 0) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 10.dp),
                verticalAlignment = Alignment.Top,
            ) {
                if (group.partOfSpeech.isNotBlank()) {
                    PartOfSpeechChip(group.partOfSpeech, compact)
                }
                Text(
                    group.meanings.joinToString("；"),
                    style = if (compact) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun PartOfSpeechChip(
    text: String,
    compact: Boolean = false,
) {
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
    ) {
        Text(
            text,
            style = if (compact) MaterialTheme.typography.labelSmall else MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = if (compact) 6.dp else 8.dp, vertical = if (compact) 2.dp else 3.dp),
        )
    }
}

@Composable
internal fun ContextSection(
    sentence: String,
    translation: String? = null,
    onSpeak: () -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(if (compact) 12.dp else 14.dp),
        color = colors.surfaceVariant.copy(alpha = 0.6f),
        border = BorderStroke(1.dp, colors.outlineVariant),
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            Modifier.padding(
                start = 2.dp,
                end = if (compact) 10.dp else 12.dp,
                top = if (compact) 2.dp else 4.dp,
                bottom = if (compact) 8.dp else 12.dp,
            ),
        ) {
            IconButton(onClick = onSpeak, modifier = Modifier.size(if (compact) 30.dp else 36.dp)) {
                Icon(
                    Icons.AutoMirrored.Filled.VolumeUp,
                    contentDescription = stringResource(R.string.pronounce_sentence),
                    tint = colors.onSurfaceVariant,
                    modifier = Modifier.size(if (compact) 17.dp else 19.dp),
                )
            }
            Column(
                Modifier.weight(1f).padding(top = if (compact) 4.dp else 5.dp),
                verticalArrangement = Arrangement.spacedBy(if (compact) 2.dp else 4.dp),
            ) {
                Text(
                    stringResource(R.string.on_this_page),
                    style = if (compact) MaterialTheme.typography.labelSmall else MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = colors.primary,
                )
                Text(
                    sentence,
                    style = if (compact) MaterialTheme.typography.bodySmall else MaterialTheme.typography.bodyMedium,
                    color = colors.onSurface,
                )
                if (translation != null) {
                    Text(
                        translation,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
internal fun ExamplesSection(
    examples: List<DictionaryExample>,
    onSpeak: (String) -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
) {
    if (examples.isEmpty()) return
    Column(
        modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(if (compact) 6.dp else 8.dp),
    ) {
        Text(
            stringResource(R.string.examples),
            style =
                if (compact) {
                    MaterialTheme.typography.labelLarge
                } else {
                    MaterialTheme.typography.titleSmall
                },
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary,
        )
        examples.forEach { example -> ExampleCard(example, onSpeak, compact) }
    }
}

@Composable
private fun ExampleCard(
    example: DictionaryExample,
    onSpeak: (String) -> Unit,
    compact: Boolean = false,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(if (compact) 10.dp else 12.dp),
        color = colors.surfaceVariant.copy(alpha = 0.5f),
        border = BorderStroke(1.dp, colors.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            Modifier.padding(
                start = 2.dp,
                end = if (compact) 8.dp else 12.dp,
                top = if (compact) 2.dp else 4.dp,
                bottom = if (compact) 6.dp else 8.dp,
            ),
        ) {
            IconButton(
                onClick = { onSpeak(example.english) },
                modifier = Modifier.size(if (compact) 30.dp else 36.dp),
            ) {
                Icon(
                    Icons.AutoMirrored.Filled.VolumeUp,
                    contentDescription = stringResource(R.string.pronounce_example),
                    tint = colors.onSurfaceVariant,
                    modifier = Modifier.size(if (compact) 17.dp else 19.dp),
                )
            }
            Column(
                Modifier.weight(1f).padding(top = if (compact) 4.dp else 5.dp),
                verticalArrangement = Arrangement.spacedBy(if (compact) 2.dp else 4.dp),
            ) {
                Text(
                    highlightedSentence(example.english, example.highlight, colors.primary),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurface,
                )
                Text(
                    example.chinese,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                )
            }
        }
    }
}

/** [text] with [highlight] in the accent color, matching case; the whole text when it is not found. */
internal fun highlightedSentence(
    text: String,
    highlight: String?,
    color: Color,
): AnnotatedString {
    val target = highlight?.trim()?.takeIf { it.isNotEmpty() } ?: return AnnotatedString(text)
    val start = text.indexOf(target, ignoreCase = true)
    if (start < 0) return AnnotatedString(text)
    val end = start + target.length
    return buildAnnotatedString {
        append(text.substring(0, start))
        withStyle(SpanStyle(color = color, fontWeight = FontWeight.Bold)) {
            append(text.substring(start, end))
        }
        append(text.substring(end))
    }
}
