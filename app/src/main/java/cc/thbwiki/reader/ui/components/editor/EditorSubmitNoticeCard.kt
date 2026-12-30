package cc.thbwiki.reader.ui.components.editor

import androidx.compose.animation.CapturedAnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cc.thbwiki.reader.data.editor.EditSubmitOutcome
import cc.thbwiki.reader.ui.components.wikiCollapseTransition
import cc.thbwiki.reader.ui.components.wikiExpandTransition
import cc.thbwiki.reader.ui.theme.LocalThbReduceMotion
import cc.thbwiki.reader.ui.theme.ThbCodeFontFamily

/**
 * Persistent, non-blocking submission guidance state pinned between the editor top status bar
 * and the code editor canvas so users can inspect localized THBWiki AbuseFilter / SpamBlacklist /
 * EditConflict rules side-by-side while editing without losing instructions on dismissal.
 */
@Immutable
sealed interface EditorSubmitNotice {
    val id: String

    @Immutable
    data class AbuseFilter(
        override val id: String,
        val outcome: EditSubmitOutcome.BlockedByAbuseFilter
    ) : EditorSubmitNotice

    @Immutable
    data class SpamBlacklist(
        override val id: String,
        val outcome: EditSubmitOutcome.BlockedBySpamBlacklist
    ) : EditorSubmitNotice

    @Immutable
    data class EditConflict(
        override val id: String,
        val message: String
    ) : EditorSubmitNotice

    @Immutable
    data class ArticleExists(
        override val id: String,
        val title: String,
        val message: String
    ) : EditorSubmitNotice

    @Immutable
    data class TitleBlacklist(
        override val id: String,
        val reason: String,
        val matchedRule: String? = null
    ) : EditorSubmitNotice
}

/**
 * Reusable Material 3 Expressive persistent collapsible submission notice card.
 *
 * - Default expanded when a new [notice] arrives; one-tap collapses into a compact single-line strip
 *   and re-expands at any time.
 * - Never blocks interaction with the Sora code editor below so authors can edit directly against
 *   filter rules or conflict messages.
 * - Constrains long localized guidance inside an internal scrollable viewport so the editor remains
 *   accessible even with the soft keyboard open.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EditorSubmitNoticeCard(
    notice: EditorSubmitNotice?,
    isSubmitting: Boolean,
    onDismiss: () -> Unit,
    onConfirmAbuseFilterWarning: () -> Unit,
    onCopyCurrentWikitext: () -> Unit,
    onCopyAndReloadLatest: () -> Unit,
    onOpenExistingPage: ((String) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val reduceMotion = LocalThbReduceMotion.current

    CapturedAnimatedVisibility(
        visible = notice != null,
        enter = wikiExpandTransition(),
        exit = wikiCollapseTransition(),
        modifier = modifier.fillMaxWidth()
    ) {
        val current = notice ?: return@CapturedAnimatedVisibility
        var expanded by remember(current.id) { mutableStateOf(true) }

        val isSoftWarning = current is EditorSubmitNotice.AbuseFilter && current.outcome.isWarningOnly
        val colorScheme = MaterialTheme.colorScheme
        val containerColor = if (isSoftWarning) {
            colorScheme.tertiaryContainer
        } else {
            colorScheme.errorContainer
        }
        val contentColor = if (isSoftWarning) {
            colorScheme.onTertiaryContainer
        } else {
            colorScheme.onErrorContainer
        }
        val borderColor = if (isSoftWarning) {
            colorScheme.tertiary.copy(alpha = 0.34f)
        } else {
            colorScheme.error.copy(alpha = 0.34f)
        }
        val chipBgColor = if (isSoftWarning) {
            colorScheme.tertiary.copy(alpha = 0.14f)
        } else {
            colorScheme.error.copy(alpha = 0.14f)
        }
        val bodySurfaceBg = colorScheme.surface.copy(alpha = 0.56f)

        val chevronRotation by animateFloatAsState(
            targetValue = if (expanded) 180f else 0f,
            animationSpec = if (reduceMotion) snap() else MaterialTheme.motionScheme.fastSpatialSpec(),
            label = "editorSubmitNoticeChevron"
        )

        val headerTitle = when (current) {
            is EditorSubmitNotice.AbuseFilter ->
                if (current.outcome.isWarningOnly) "过滤器提醒" else "过滤器拦截"
            is EditorSubmitNotice.SpamBlacklist -> "外链黑名单"
            is EditorSubmitNotice.EditConflict -> "编辑冲突"
            is EditorSubmitNotice.ArticleExists -> "页面已存在"
            is EditorSubmitNotice.TitleBlacklist -> "标题黑名单"
        }

        val filterBadgeLabel = when (current) {
            is EditorSubmitNotice.AbuseFilter -> buildString {
                if (!current.outcome.filterId.isNullOrBlank()) {
                    append("过滤器 #${current.outcome.filterId}")
                }
                if (current.outcome.description.isNotBlank()) {
                    if (isNotEmpty()) append(" · ")
                    append(current.outcome.description)
                }
            }
            else -> ""
        }

        val collapsedSummary = when (current) {
            is EditorSubmitNotice.AbuseFilter -> filterBadgeLabel.ifBlank {
                "$headerTitle · ${current.outcome.warningMessage.lineSequence().firstOrNull().orEmpty()}"
            }
            is EditorSubmitNotice.SpamBlacklist -> {
                if (current.outcome.matchedEntries.isNotEmpty()) {
                    "外链黑名单：${current.outcome.matchedEntries.joinToString("、")}"
                } else {
                    headerTitle
                }
            }
            is EditorSubmitNotice.EditConflict -> "编辑冲突 · 点击展开"
            is EditorSubmitNotice.ArticleExists -> "页面已存在 · 点击展开"
            is EditorSubmitNotice.TitleBlacklist -> "标题命中黑名单"
        }

        val bodyText = when (current) {
            is EditorSubmitNotice.AbuseFilter -> current.outcome.warningMessage
            is EditorSubmitNotice.SpamBlacklist -> current.outcome.message
            is EditorSubmitNotice.EditConflict -> current.message
            is EditorSubmitNotice.ArticleExists -> current.message
            is EditorSubmitNotice.TitleBlacklist -> buildString {
                append(current.reason)
                if (!current.matchedRule.isNullOrBlank()) {
                    append("\n命中规则：${current.matchedRule}")
                }
            }
        }

        val leadingIcon = when (current) {
            is EditorSubmitNotice.AbuseFilter -> Icons.Rounded.WarningAmber
            is EditorSubmitNotice.EditConflict -> Icons.Rounded.WarningAmber
            is EditorSubmitNotice.ArticleExists -> Icons.Rounded.WarningAmber
            is EditorSubmitNotice.SpamBlacklist -> Icons.Rounded.ErrorOutline
            is EditorSubmitNotice.TitleBlacklist -> Icons.Rounded.ErrorOutline
        }

        Surface(
            shape = RoundedCornerShape(18.dp),
            color = containerColor,
            border = BorderStroke(0.75.dp, borderColor),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp)
                .animateContentSize(
                    animationSpec = if (reduceMotion) snap() else MaterialTheme.motionScheme.defaultSpatialSpec()
                )
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                // Header strip (tap anywhere on header to collapse/expand without dismissing)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(
                            role = Role.Button,
                            onClickLabel = if (expanded) "折叠提示卡" else "展开提示卡"
                        ) { expanded = !expanded }
                        .padding(start = 12.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = leadingIcon,
                        contentDescription = null,
                        tint = contentColor,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = if (expanded) headerTitle else collapsedSummary,
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontWeight = FontWeight.Bold,
                            lineHeight = 19.sp
                        ),
                        color = contentColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Icon(
                        imageVector = Icons.Rounded.ExpandMore,
                        contentDescription = if (expanded) "收起" else "展开",
                        tint = contentColor,
                        modifier = Modifier
                            .size(18.dp)
                            .rotate(chevronRotation)
                    )
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.size(30.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "关闭提示",
                            tint = contentColor,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }

                if (expanded) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 12.dp, end = 12.dp, bottom = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (filterBadgeLabel.isNotBlank()) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = chipBgColor,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = filterBadgeLabel,
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontWeight = FontWeight.Bold,
                                        lineHeight = 17.sp
                                    ),
                                    color = contentColor,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                )
                            }
                        }

                        if (current is EditorSubmitNotice.SpamBlacklist && current.outcome.matchedEntries.isNotEmpty()) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                current.outcome.matchedEntries.forEach { domain ->
                                    Surface(
                                        shape = CircleShape,
                                        color = chipBgColor
                                    ) {
                                        Text(
                                            text = domain,
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                fontFamily = ThbCodeFontFamily,
                                                fontWeight = FontWeight.SemiBold
                                            ),
                                            color = contentColor,
                                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                                        )
                                    }
                                }
                            }
                        }

                        // Scroll-bounded localized guidance viewport (never pushes editor off-screen)
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = bodySurfaceBg,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            val textScroll = rememberScrollState()
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 176.dp)
                                    .verticalScroll(textScroll)
                                    .padding(horizontal = 10.dp, vertical = 8.dp)
                            ) {
                                SelectionContainer {
                                    Text(
                                        text = bodyText,
                                        style = MaterialTheme.typography.bodySmall.copy(
                                            fontSize = 13.sp,
                                            lineHeight = 19.sp
                                        ),
                                        color = colorScheme.onSurface
                                    )
                                }
                            }
                        }

                        // Contextual actions
                        when (current) {
                            is EditorSubmitNotice.AbuseFilter -> {
                                if (current.outcome.isWarningOnly) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.End
                                    ) {
                                        Button(
                                            onClick = onConfirmAbuseFilterWarning,
                                            enabled = !isSubmitting,
                                            shape = CircleShape,
                                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 7.dp),
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = colorScheme.tertiary,
                                                contentColor = colorScheme.onTertiary
                                            )
                                        ) {
                                            Text(
                                                text = if (isSubmitting) "提交中…" else "确认提交",
                                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold)
                                            )
                                        }
                                    }
                                }
                            }

                            is EditorSubmitNotice.EditConflict -> {
                                FlowRow(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    OutlinedButton(
                                        onClick = onCopyCurrentWikitext,
                                        enabled = !isSubmitting,
                                        shape = CircleShape,
                                        border = BorderStroke(1.dp, borderColor),
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                        colors = ButtonDefaults.outlinedButtonColors(contentColor = contentColor)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.ContentCopy,
                                            contentDescription = null,
                                            modifier = Modifier.size(15.dp)
                                        )
                                        Spacer(Modifier.width(5.dp))
                                        Text(
                                            text = "复制源码",
                                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold)
                                        )
                                    }
                                    Button(
                                        onClick = onCopyAndReloadLatest,
                                        enabled = !isSubmitting,
                                        shape = CircleShape,
                                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = colorScheme.error,
                                            contentColor = colorScheme.onError
                                        )
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Refresh,
                                            contentDescription = null,
                                            modifier = Modifier.size(15.dp)
                                        )
                                        Spacer(Modifier.width(5.dp))
                                        Text(
                                            text = "复制并重载",
                                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold)
                                        )
                                    }
                                }
                            }

                            is EditorSubmitNotice.ArticleExists -> {
                                FlowRow(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    if (onOpenExistingPage != null) {
                                        OutlinedButton(
                                            onClick = { onOpenExistingPage(current.title) },
                                            enabled = !isSubmitting,
                                            shape = CircleShape,
                                            border = BorderStroke(1.dp, borderColor),
                                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                            colors = ButtonDefaults.outlinedButtonColors(contentColor = contentColor)
                                        ) {
                                            Icon(
                                                imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                                                contentDescription = null,
                                                modifier = Modifier.size(15.dp)
                                            )
                                            Spacer(Modifier.width(5.dp))
                                            Text(
                                                text = "查看页面",
                                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold)
                                            )
                                        }
                                    }
                                    OutlinedButton(
                                        onClick = onCopyCurrentWikitext,
                                        enabled = !isSubmitting,
                                        shape = CircleShape,
                                        border = BorderStroke(1.dp, borderColor),
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                        colors = ButtonDefaults.outlinedButtonColors(contentColor = contentColor)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.ContentCopy,
                                            contentDescription = null,
                                            modifier = Modifier.size(15.dp)
                                        )
                                        Spacer(Modifier.width(5.dp))
                                        Text(
                                            text = "复制草稿",
                                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold)
                                        )
                                    }
                                    Button(
                                        onClick = onCopyAndReloadLatest,
                                        enabled = !isSubmitting,
                                        shape = CircleShape,
                                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = colorScheme.error,
                                            contentColor = colorScheme.onError
                                        )
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Refresh,
                                            contentDescription = null,
                                            modifier = Modifier.size(15.dp)
                                        )
                                        Spacer(Modifier.width(5.dp))
                                        Text(
                                            text = "复制并合并",
                                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold)
                                        )
                                    }
                                }
                            }

                            is EditorSubmitNotice.SpamBlacklist -> Unit
                            is EditorSubmitNotice.TitleBlacklist -> Unit
                        }
                    }
                }
            }
        }
    }
}
