package cc.thbwiki.reader.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import cc.thbwiki.reader.data.model.DialogueDocument
import cc.thbwiki.reader.data.model.DialogueEntry
import cc.thbwiki.reader.data.model.LyricsDocument
import cc.thbwiki.reader.data.model.OmakeDocument

/**
 * Bilingual mode selector chip row shared by NS 508, NS 512, NS 506 native readers.
 * 0 = 双语对照, 1 = 仅中文, 2 = 仅日文
 */
@Composable
private fun BilingualModeSelector(
    mode: Int,
    onModeChange: (Int) -> Unit
) {
    val labels = listOf("双语", "中文", "日文")
    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
        labels.forEachIndexed { idx, label ->
            SegmentedButton(
                selected = mode == idx,
                onClick = { onModeChange(idx) },
                shape = SegmentedButtonDefaults.itemShape(index = idx, count = labels.size),
                label = { Text(label, style = MaterialTheme.typography.labelMedium) }
            )
        }
    }
}

@Composable
fun DialogueReaderContent(
    doc: DialogueDocument,
    fontScale: Float,
    modifier: Modifier = Modifier
) {
    var langMode by rememberSaveable { mutableIntStateOf(0) }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        BilingualModeSelector(mode = langMode, onModeChange = { langMode = it })

        doc.entries.forEach { entry ->
            when (entry) {
                is DialogueEntry.Banner -> {
                    val isBgm = entry.type == "bgm"
                    Surface(
                        shape = CircleShape,
                        color = if (isBgm) {
                            MaterialTheme.colorScheme.tertiaryContainer
                        } else {
                            MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f)
                        },
                        modifier = Modifier.align(Alignment.CenterHorizontally)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (isBgm) {
                                Icon(
                                    imageVector = Icons.Rounded.MusicNote,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onTertiaryContainer,
                                    modifier = Modifier.size(15.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                            }
                            Text(
                                text = entry.text,
                                style = MaterialTheme.typography.labelMedium,
                                color = if (isBgm) {
                                    MaterialTheme.colorScheme.onTertiaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onSecondaryContainer
                                }
                            )
                        }
                    }
                }

                is DialogueEntry.Speech -> {
                    if (entry.isNarrator) {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                if (langMode != 2 && entry.zhText.isNotBlank()) {
                                    Text(
                                        text = entry.zhText,
                                        style = MaterialTheme.typography.bodyMedium.copy(
                                            fontSize = MaterialTheme.typography.bodyMedium.fontSize * fontScale
                                        ),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                if (langMode != 1 && entry.jaText.isNotBlank()) {
                                    if (langMode == 0 && entry.zhText.isNotBlank()) Spacer(Modifier.height(4.dp))
                                    Text(
                                        text = entry.jaText,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f)
                                    )
                                }
                            }
                        }
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.Top
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primaryContainer),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = entry.speaker.take(1),
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = entry.speaker,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(start = 4.dp, bottom = 4.dp)
                                )
                                Surface(
                                    shape = RoundedCornerShape(
                                        topStart = 4.dp,
                                        topEnd = 18.dp,
                                        bottomStart = 18.dp,
                                        bottomEnd = 18.dp
                                    ),
                                    color = MaterialTheme.colorScheme.surfaceContainerLow
                                ) {
                                    Column(modifier = Modifier.padding(14.dp)) {
                                        if (langMode != 2 && entry.zhText.isNotBlank()) {
                                            Text(
                                                text = entry.zhText,
                                                style = MaterialTheme.typography.bodyLarge.copy(
                                                    fontSize = MaterialTheme.typography.bodyLarge.fontSize * fontScale
                                                ),
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                        }
                                        if (langMode != 1 && entry.jaText.isNotBlank()) {
                                            if (langMode == 0 && entry.zhText.isNotBlank()) {
                                                Spacer(Modifier.height(6.dp))
                                            }
                                            Text(
                                                text = entry.jaText,
                                                style = MaterialTheme.typography.bodySmall.copy(
                                                    fontSize = MaterialTheme.typography.bodySmall.fontSize * fontScale
                                                ),
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        if (entry.remark.isNotBlank()) {
                                            Spacer(Modifier.height(6.dp))
                                            Text(
                                                text = "注：${entry.remark}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.secondary
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun LyricsReaderContent(
    doc: LyricsDocument,
    fontScale: Float,
    modifier: Modifier = Modifier
) {
    var langMode by rememberSaveable { mutableIntStateOf(0) }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (doc.metadata.isNotEmpty()) {
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.45f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    doc.metadata.entries.take(8).forEach { (k, v) ->
                        Row {
                            Text(
                                text = "$k：",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onTertiaryContainer
                            )
                            Text(
                                text = v,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }
        }

        BilingualModeSelector(mode = langMode, onModeChange = { langMode = it })

        Surface(
            shape = RoundedCornerShape(26.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLowest,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                doc.lines.forEach { line ->
                    if (line.isSeparator) {
                        HorizontalDivider(
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                            modifier = Modifier.padding(vertical = 4.dp)
                        )
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            if (line.timestamp.isNotBlank()) {
                                Text(
                                    text = line.timestamp,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            if (langMode != 1 && line.ja.isNotBlank()) {
                                Text(
                                    text = line.ja,
                                    style = MaterialTheme.typography.bodyLarge.copy(
                                        fontSize = MaterialTheme.typography.bodyLarge.fontSize * fontScale,
                                        fontWeight = if (langMode == 2) FontWeight.Medium else FontWeight.Normal
                                    ),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            if (langMode != 2 && line.zh.isNotBlank()) {
                                Text(
                                    text = line.zh,
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        fontSize = MaterialTheme.typography.bodyMedium.fontSize * fontScale
                                    ),
                                    color = if (langMode == 0 && line.ja.isNotBlank()) {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    }
                                )
                            }
                            if (line.en.isNotBlank()) {
                                Text(
                                    text = line.en,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.secondary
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
fun OmakeReaderContent(
    doc: OmakeDocument,
    fontScale: Float,
    modifier: Modifier = Modifier
) {
    var langMode by rememberSaveable { mutableIntStateOf(0) }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        BilingualModeSelector(mode = langMode, onModeChange = { langMode = it })

        doc.sections.forEach { sec ->
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = sec.heading,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    if (langMode != 2) {
                        sec.zhParagraphs.forEach { p ->
                            Text(
                                text = p,
                                style = MaterialTheme.typography.bodyLarge.copy(
                                    fontSize = MaterialTheme.typography.bodyLarge.fontSize * fontScale
                                ),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                    if (langMode == 0 && sec.zhParagraphs.isNotEmpty() && sec.jaParagraphs.isNotEmpty()) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    }
                    if (langMode != 1) {
                        sec.jaParagraphs.forEach { p ->
                            Text(
                                text = p,
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontSize = MaterialTheme.typography.bodyMedium.fontSize * fontScale
                                ),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}
