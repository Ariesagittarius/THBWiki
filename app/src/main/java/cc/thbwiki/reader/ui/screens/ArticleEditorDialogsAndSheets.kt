package cc.thbwiki.reader.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Drafts
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AlertDialogDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cc.thbwiki.reader.data.editor.ArticleEditRequest
import cc.thbwiki.reader.data.editor.EditorCaptchaAnswer
import cc.thbwiki.reader.data.editor.EditorCaptchaChallenge
import cc.thbwiki.reader.data.model.WikiFootnote
import cc.thbwiki.reader.ui.components.WikiRichText
import cc.thbwiki.reader.ui.components.rememberThbDialogProperties
import coil.compose.AsyncImage

private val QuickSummaryPresets = listOf(
    "修正错别字与标点",
    "补充参考来源",
    "完善内链与模板格式",
    "更新词条内容",
    "沙盒编辑测试"
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun EditorSummaryDialog(
    initialSummary: String,
    initialMinor: Boolean,
    initialWatch: Boolean,
    isBlankSummaryGuard: Boolean,
    recentUserSummaries: List<String> = emptyList(),
    onDismiss: () -> Unit,
    onConfirm: (summary: String, minor: Boolean, watch: Boolean) -> Unit
) {
    var draftSummary by remember(initialSummary) { mutableStateOf(initialSummary) }
    var draftMinor by remember(initialMinor) { mutableStateOf(initialMinor) }
    var draftWatch by remember(initialWatch) { mutableStateOf(initialWatch) }
    val combinedSummaryChips = remember(recentUserSummaries) {
        (recentUserSummaries + QuickSummaryPresets).distinct().take(8)
    }
    val dialogProperties = rememberThbDialogProperties(
        blurBehindRadius = 16.dp,
        windowShape = AlertDialogDefaults.shape
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        properties = dialogProperties,
        icon = {
            Icon(
                imageVector = if (isBlankSummaryGuard) Icons.Rounded.WarningAmber else Icons.Rounded.EditNote,
                contentDescription = null,
                tint = if (isBlankSummaryGuard) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary
            )
        },
        title = {
            Text(
                text = if (isBlankSummaryGuard) "未填编辑摘要" else "编辑摘要",
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (isBlankSummaryGuard) {
                    Text(
                        text = "建议填写修改说明后再发布。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                OutlinedTextField(
                    value = draftSummary,
                    onValueChange = { if (it.length <= 200) draftSummary = it },
                    label = { Text("编辑摘要") },
                    placeholder = { Text("简述本次修改") },
                    singleLine = false,
                    maxLines = 3,
                    shape = RoundedCornerShape(16.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    combinedSummaryChips.forEach { preset ->
                        FilterChip(
                            selected = draftSummary == preset,
                            onClick = { draftSummary = preset },
                            label = {
                                Text(
                                    text = preset,
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        )
                    }
                }
                Surface(
                    onClick = { draftMinor = !draftMinor },
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Checkbox(
                            checked = draftMinor,
                            onCheckedChange = { draftMinor = it }
                        )
                        Text(
                            text = "标记为小编辑",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                Surface(
                    onClick = { draftWatch = !draftWatch },
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Checkbox(
                            checked = draftWatch,
                            onCheckedChange = { draftWatch = it }
                        )
                        Text(
                            text = "监视此页面",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onConfirm(draftSummary.trim(), draftMinor, draftWatch)
                },
                shape = CircleShape
            ) {
                Text(
                    when {
                        !isBlankSummaryGuard -> "确定"
                        draftSummary.isNotBlank() -> "填写并发布"
                        else -> "仍要发布"
                    }
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("取消")
            }
        }
    )
}

@Composable
internal fun EditorCaptchaDialog(
    captcha: EditorCaptchaChallenge,
    captchaInput: String,
    onCaptchaInputChange: (String) -> Unit,
    isSubmitting: Boolean,
    onDismiss: () -> Unit,
    onSubmitAnswer: (EditorCaptchaAnswer) -> Unit
) {
    val dialogProperties = rememberThbDialogProperties(
        blurBehindRadius = 16.dp,
        windowShape = AlertDialogDefaults.shape
    )
    AlertDialog(
        onDismissRequest = { if (!isSubmitting) onDismiss() },
        properties = dialogProperties,
        icon = {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(MaterialShapes.SoftBurst.toShape())
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Security,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(22.dp)
                )
            }
        },
        title = {
            Text(
                text = "THBWiki 安全验证",
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = captcha.question,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontWeight = FontWeight.SemiBold,
                        lineHeight = 22.sp
                    ),
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (!captcha.imageUrl.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        AsyncImage(
                            model = captcha.imageUrl,
                            contentDescription = "验证图片",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(72.dp)
                                .padding(8.dp)
                        )
                    }
                }
                OutlinedTextField(
                    value = captchaInput,
                    onValueChange = onCaptchaInputChange,
                    enabled = !isSubmitting,
                    singleLine = true,
                    label = { Text("请输入验证答案") },
                    shape = RoundedCornerShape(16.dp),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(
                        onDone = {
                            if (captchaInput.isNotBlank() && !isSubmitting) {
                                onSubmitAnswer(EditorCaptchaAnswer(captcha.id, captchaInput))
                            }
                        }
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSubmitAnswer(EditorCaptchaAnswer(captcha.id, captchaInput))
                },
                enabled = captchaInput.isNotBlank() && !isSubmitting,
                shape = CircleShape
            ) {
                Text(if (isSubmitting) "验证中…" else "提交验证")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !isSubmitting
            ) {
                Text("取消")
            }
        }
    )
}

@Composable
internal fun EditorDiscardChangesDialog(
    onSaveDraftAndExit: () -> Unit,
    onDiscardAndExit: () -> Unit,
    onContinueEditing: () -> Unit
) {
    val dialogProperties = rememberThbDialogProperties(
        blurBehindRadius = 16.dp,
        windowShape = AlertDialogDefaults.shape
    )
    AlertDialog(
        onDismissRequest = onContinueEditing,
        properties = dialogProperties,
        icon = {
            Icon(
                imageVector = Icons.Rounded.Drafts,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
        },
        title = {
            Text(
                text = "放弃未发布修改？",
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
            )
        },
        text = {
            Text(
                text = "可存为本地草稿后退出，或直接放弃修改。",
                style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 21.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        },
        confirmButton = {
            Button(
                onClick = onSaveDraftAndExit,
                shape = CircleShape
            ) {
                Text("保存草稿")
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(
                    onClick = onDiscardAndExit,
                    colors = ButtonDefaults.textButtonColors(
                        contentColor = MaterialTheme.colorScheme.error
                    )
                ) {
                    Text("放弃改动")
                }
                TextButton(onClick = onContinueEditing) {
                    Text("继续编辑")
                }
            }
        }
    )
}

@Composable
internal fun EditorScopeSwitcherSheet(
    activeRequest: ArticleEditRequest,
    onDismiss: () -> Unit,
    onSelectScope: (section: String?, sectionTitle: String?) -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
        ) {
            Text(
                text = "切换编辑范围",
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(bottom = 14.dp)
            )
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
                contentPadding = PaddingValues(bottom = 24.dp)
            ) {
                val scopeOptions = buildList {
                    add(Triple<String?, String?, String>(null, null, "整页编辑"))
                    add(Triple<String?, String?, String>("0", "导语", "导语（第 0 节）"))
                    activeRequest.availableSections.forEach { sec ->
                        val secNum = sec.index.toIntOrNull()
                        if (secNum != null && secNum > 0) {
                            add(Triple<String?, String?, String>(sec.index, sec.title, "${sec.number.ifBlank { sec.index }} ${sec.title}"))
                        }
                    }
                }
                itemsIndexed(scopeOptions) { idx, (secIdx, secTitle, label) ->
                    val selected = activeRequest.section == secIdx
                    SegmentedListItem(
                        selected = selected,
                        onClick = {
                            onDismiss()
                            if (!selected) {
                                onSelectScope(secIdx, secTitle)
                            }
                        },
                        shapes = ListItemDefaults.segmentedShapes(idx, scopeOptions.size),
                        leadingContent = {
                            Icon(
                                imageVector = if (secIdx == null) Icons.Rounded.AutoAwesome else Icons.Rounded.EditNote,
                                contentDescription = null,
                                tint = if (selected) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                modifier = Modifier.size(19.dp)
                            )
                        },
                        trailingContent = if (selected) {
                            {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = "当前选中",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        } else null,
                        content = {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    )
                }
            }
        }
    }
}

@Composable
internal fun EditorPreviewFootnoteSheet(
    footnote: WikiFootnote,
    fontScale: Float,
    revealedHeimuIds: Set<String>,
    onToggleHeimu: (String) -> Unit,
    onShowNotice: (String) -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 22.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "参考注释 [${footnote.label.ifBlank { footnote.id }}]",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.primary
            )
            if (footnote.spans.isNotEmpty()) {
                WikiRichText(
                    spans = footnote.spans,
                    style = MaterialTheme.typography.bodyMedium,
                    fontScale = fontScale,
                    revealedHeimuIds = revealedHeimuIds,
                    onToggleHeimu = onToggleHeimu,
                    onWikiLinkClick = { target -> onShowNotice("预览链接：$target") },
                    onRedLinkClick = {},
                    onExternalLinkClick = { url -> onShowNotice("外部链接：$url") },
                    onFootnoteClick = {}
                )
            } else {
                Text(
                    text = footnote.text,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            Spacer(Modifier.height(14.dp))
        }
    }
}

@Composable
internal fun EditorWebEditGuideDialog(
    context: Context,
    hasUnsavedChanges: Boolean,
    currentWikitext: String,
    webEditUrl: String,
    onDismiss: () -> Unit
) {
    val dialogProperties = rememberThbDialogProperties(
        blurBehindRadius = 16.dp,
        windowShape = AlertDialogDefaults.shape
    )
    AlertDialog(
        onDismissRequest = onDismiss,
        properties = dialogProperties,
        icon = {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.78f),
                modifier = Modifier.size(44.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
        },
        title = {
            Text(
                text = "需前往网页端提交",
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "客户端仅支持直接提交沙盒页面；非沙盒词条可在此编辑预览并复制源码后，前往网页版发布。",
                    style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 21.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (hasUnsavedChanges) {
                    Text(
                        text = "当前修改已保留在本地草稿。",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilledTonalButton(
                        onClick = {
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            cm?.setPrimaryClip(ClipData.newPlainText("THBWiki Wikitext", currentWikitext))
                            Toast.makeText(context, "已复制源码", Toast.LENGTH_SHORT).show()
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ContentCopy,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("复制源码", maxLines = 1, softWrap = false)
                    }
                    Button(
                        onClick = {
                            onDismiss()
                            runCatching {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(webEditUrl)))
                            }.onFailure {
                                Toast.makeText(context, "无法打开浏览器", Toast.LENGTH_SHORT).show()
                            }
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("网页版", maxLines = 1, softWrap = false)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("关闭")
            }
        }
    )
}
