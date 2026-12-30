package cc.thbwiki.reader.ui.components.editor

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.UnfoldLess
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import cc.thbwiki.reader.data.editor.WikitextFormatOptions
import cc.thbwiki.reader.data.editor.WikitextFormatResult
import cc.thbwiki.reader.data.editor.WikitextTemplateFormatter

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditorTemplateFormatSheet(
    sourceWikitext: String,
    onApplyFormatted: (formattedText: String, feedbackMessage: String) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var useCommentNewlines by remember { mutableStateOf(false) }

    val previewResult: WikitextFormatResult = remember(sourceWikitext, useCommentNewlines) {
        WikitextTemplateFormatter.format(
            source = sourceWikitext,
            options = WikitextFormatOptions(useCommentNewlines = useCommentNewlines)
        )
    }
    val compactResult: WikitextFormatResult = remember(sourceWikitext) {
        WikitextTemplateFormatter.compactCommentNewlines(sourceWikitext)
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "格式化模板",
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "仅规范空白字符，应用前校验语义等价，可撤销。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // Tier 2 option card: reversible comment newlines for compressed single-line templates
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = "注释换行（单行压缩模板）",
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "在表格行与条件分支之间插入 <!-- 换行 -->，保持渲染结果完全一致，可随时还原。",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = useCommentNewlines,
                        onCheckedChange = { useCommentNewlines = it }
                    )
                }
            }

            // Dry-run status summary
            val statusColor = when {
                !previewResult.verifiedSemanticallyEquivalent -> MaterialTheme.colorScheme.errorContainer
                previewResult.changed -> MaterialTheme.colorScheme.secondaryContainer
                else -> MaterialTheme.colorScheme.surfaceContainerHigh
            }
            val statusContentColor = when {
                !previewResult.verifiedSemanticallyEquivalent -> MaterialTheme.colorScheme.onErrorContainer
                previewResult.changed -> MaterialTheme.colorScheme.onSecondaryContainer
                else -> MaterialTheme.colorScheme.onSurfaceVariant
            }
            val statusText = when {
                !previewResult.verifiedSemanticallyEquivalent ->
                    previewResult.fallbackReason ?: "语义等价校验未通过，已自动中止以保护源码"
                previewResult.changed -> {
                    val skippedSuffix = if (previewResult.skippedUnsafeCount > 0) {
                        "，保留 ${previewResult.skippedUnsafeCount} 处位置敏感区原样"
                    } else {
                        ""
                    }
                    "已就绪：可优化 ${previewResult.formattedNodeCount} 处结构$skippedSuffix（语义校验通过）"
                }
                else ->
                    if (!useCommentNewlines) {
                        "当前无需纯空白调整；若为单行压缩模板，可开启上方“注释换行”"
                    } else {
                        "当前代码无需进一步调整"
                    }
            }

            Surface(
                shape = RoundedCornerShape(14.dp),
                color = statusColor,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = if (previewResult.changed && previewResult.verifiedSemanticallyEquivalent) {
                            Icons.Rounded.CheckCircle
                        } else {
                            Icons.Rounded.Info
                        },
                        contentDescription = null,
                        tint = statusContentColor,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = statusText,
                        style = MaterialTheme.typography.labelMedium,
                        color = statusContentColor
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (compactResult.changed && compactResult.verifiedSemanticallyEquivalent) {
                    OutlinedButton(
                        onClick = {
                            onApplyFormatted(
                                compactResult.formatted,
                                "已还原 ${compactResult.formattedNodeCount} 处注释换行（可撤销）"
                            )
                            onDismiss()
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.UnfoldLess,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.size(6.dp))
                        Text("还原注释换行")
                    }
                }

                Button(
                    onClick = {
                        val msg = if (useCommentNewlines) {
                            "已格式化 ${previewResult.formattedNodeCount} 处结构（含注释换行，可撤销）"
                        } else {
                            "已格式化 ${previewResult.formattedNodeCount} 处结构（纯空白，可撤销）"
                        }
                        onApplyFormatted(previewResult.formatted, msg)
                        onDismiss()
                    },
                    enabled = previewResult.changed && previewResult.verifiedSemanticallyEquivalent,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoFixHigh,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.size(6.dp))
                    Text("应用格式化")
                }
            }

            Spacer(Modifier.height(2.dp))
        }
    }
}
