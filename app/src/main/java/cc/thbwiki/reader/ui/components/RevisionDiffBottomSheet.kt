package cc.thbwiki.reader.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.snap
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.CompareArrows
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.SmartToy
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.material3.ripple
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cc.thbwiki.reader.data.model.ArticleRevisionSnapshot
import cc.thbwiki.reader.data.model.RevisionDiffData
import cc.thbwiki.reader.data.model.RevisionDiffHunk
import cc.thbwiki.reader.data.model.RevisionDiffLine
import cc.thbwiki.reader.data.model.RevisionDiffLineKind
import cc.thbwiki.reader.data.model.RevisionDiffTarget
import cc.thbwiki.reader.data.model.UserContributionItem
import cc.thbwiki.reader.data.model.UserProfileFormatters
import cc.thbwiki.reader.data.model.WikiRevisionFormatters
import cc.thbwiki.reader.data.network.NetworkErrorFormatter
import cc.thbwiki.reader.data.network.ThbWikiSiteConfig
import cc.thbwiki.reader.data.network.UserProfileExtraApi
import cc.thbwiki.reader.ui.navigation.ExternalBrowserLauncher
import cc.thbwiki.reader.ui.theme.LocalThbDarkTheme
import cc.thbwiki.reader.ui.theme.LocalThbReduceMotion
import cc.thbwiki.reader.ui.theme.ThbCodeFontFamily

private sealed interface RevisionDiffSheetState {
    data object Loading : RevisionDiffSheetState
    data class Loaded(val diff: RevisionDiffData) : RevisionDiffSheetState
    data class Error(val message: String) : RevisionDiffSheetState
}

/**
 * Backward-compatible overload for [UserContributionItem] callers (e.g. `UserProfileScreen`).
 */
@Composable
fun RevisionDiffBottomSheet(
    contribution: UserContributionItem,
    extraApi: UserProfileExtraApi,
    onDismiss: () -> Unit,
    onOpenArticle: (String) -> Unit,
    username: String = "",
    userId: Int = 0,
    onPreviewRevision: ((ArticleRevisionSnapshot) -> Unit)? = null,
    onOpenUserProfile: ((username: String, userId: Int) -> Unit)? = null,
    onBrowserLaunchFailed: () -> Unit = {}
) {
    val target = remember(contribution, username, userId) {
        RevisionDiffTarget.fromContribution(
            item = contribution,
            username = username,
            userId = userId
        )
    }
    RevisionDiffBottomSheet(
        target = target,
        extraApi = extraApi,
        onDismiss = onDismiss,
        onOpenArticle = onOpenArticle,
        onPreviewRevision = onPreviewRevision,
        onOpenUserProfile = onOpenUserProfile,
        onBrowserLaunchFailed = onBrowserLaunchFailed
    )
}

/**
 * Pure-native Material 3 Expressive (MD3E) in-place revision diff viewer bottom sheet (Zero-WebView).
 *
 * Displays unified mobile-friendly diff hunk cards with character-level `<del>`/`<ins>` highlighting
 * (with automatic local Wikitext diff fallback), clickable editor pill, East-8 CST timestamp,
 * byte delta & line counts, and direct actions to preview the exact historical revision rendered
 * natively, read the live latest article, or open the diff in an external browser.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RevisionDiffBottomSheet(
    target: RevisionDiffTarget,
    extraApi: UserProfileExtraApi,
    onDismiss: () -> Unit,
    onOpenArticle: ((String) -> Unit)? = null,
    onPreviewRevision: ((ArticleRevisionSnapshot) -> Unit)? = null,
    onOpenUserProfile: ((username: String, userId: Int) -> Unit)? = null,
    isAlreadyPreviewingThisRevision: Boolean = false,
    onReturnToLatest: (() -> Unit)? = null,
    onBrowserLaunchFailed: () -> Unit = {}
) {
    val context = LocalContext.current
    val reduceMotion = LocalThbReduceMotion.current
    val isDark = LocalThbDarkTheme.current
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)
    )
    val screenHeightDp = LocalConfiguration.current.screenHeightDp

    var retrySeq by remember(target.revId, target.parentId) { mutableIntStateOf(0) }
    var state by remember(target.revId, target.parentId) {
        mutableStateOf<RevisionDiffSheetState>(RevisionDiffSheetState.Loading)
    }

    LaunchedEffect(target.revId, target.parentId, target.isNewPage, retrySeq) {
        state = RevisionDiffSheetState.Loading
        runCatching {
            extraApi.fetchRevisionDiff(
                revId = target.revId,
                parentId = target.parentId,
                title = target.title,
                isNewPage = target.isNewPage
            )
        }.onSuccess { diff ->
            state = RevisionDiffSheetState.Loaded(diff)
        }.onFailure { e ->
            val formatted = NetworkErrorFormatter.format(e, "修订 #${target.revId} 差异")
            state = RevisionDiffSheetState.Error(formatted.toCompactMessage())
        }
    }

    val loadedDiff = (state as? RevisionDiffSheetState.Loaded)?.diff
    val effectiveTitle = loadedDiff?.title?.takeIf { it.isNotBlank() } ?: target.title
    val effectiveRevId = loadedDiff?.revId?.takeIf { it > 0L } ?: target.revId
    val effectiveParentId = loadedDiff?.parentId ?: target.parentId
    val effectiveUser = loadedDiff?.user?.takeIf { it.isNotBlank() } ?: target.user
    val effectiveTimestamp = loadedDiff?.timestampIso?.takeIf { it.isNotBlank() } ?: target.timestampIso
    val effectiveComment = loadedDiff?.comment?.takeIf { it.isNotBlank() } ?: target.comment
    val effectiveSizeDiff = loadedDiff?.sizeDiff ?: target.sizeDiff
    val effectiveIsNew = loadedDiff?.isNewPage ?: target.isNewPage

    val snapshotForPreview = remember(
        effectiveTitle,
        effectiveRevId,
        effectiveParentId,
        target.namespace,
        effectiveUser,
        target.userId,
        effectiveTimestamp,
        effectiveComment,
        loadedDiff?.toSize,
        effectiveSizeDiff,
        target.isMinor,
        effectiveIsNew,
        target.tags
    ) {
        ArticleRevisionSnapshot(
            title = effectiveTitle,
            revId = effectiveRevId,
            parentId = effectiveParentId,
            namespace = target.namespace,
            user = effectiveUser,
            userId = target.userId,
            timestampIso = effectiveTimestamp,
            comment = effectiveComment,
            sizeBytes = loadedDiff?.toSize,
            sizeDiff = effectiveSizeDiff,
            isMinor = target.isMinor,
            isNewPage = effectiveIsNew,
            tags = target.tags
        )
    }

    val browserUrl = remember(loadedDiff, effectiveRevId, effectiveParentId, effectiveIsNew, effectiveTitle) {
        loadedDiff?.browserDiffUrl ?: when {
            effectiveParentId > 0L && effectiveRevId > 0L ->
                "${ThbWikiSiteConfig.INDEX_URL}?diff=$effectiveRevId&oldid=$effectiveParentId"
            effectiveRevId > 0L && effectiveIsNew ->
                "${ThbWikiSiteConfig.INDEX_URL}?oldid=$effectiveRevId"
            effectiveRevId > 0L ->
                "${ThbWikiSiteConfig.INDEX_URL}?diff=prev&oldid=$effectiveRevId"
            else -> ThbWikiSiteConfig.articleUrl(effectiveTitle)
        }
    }

    val formattedTime = remember(effectiveTimestamp) {
        WikiRevisionFormatters.formatCstTime(effectiveTimestamp)
    }
    val (sectionTag, summaryBody) = remember(effectiveComment) {
        UserProfileFormatters.parseEditComment(effectiveComment)
    }
    val summaryText = remember(sectionTag, summaryBody) {
        buildString {
            if (!sectionTag.isNullOrBlank()) append("「$sectionTag」")
            if (summaryBody.isNotBlank()) {
                if (isNotEmpty()) append(" ")
                append(summaryBody)
            }
        }
    }

    val primaryBtnInteraction = remember { MutableInteractionSource() }
    val secondaryBtnInteraction = remember { MutableInteractionSource() }
    val maxBodyHeight = (screenHeightDp * 0.52f).coerceIn(220f, 520f).dp

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 1. Editorial Header: Organic medallion + Article title + Close button
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    shape = if (effectiveIsNew) MaterialShapes.SoftBurst.toShape()
                    else MaterialShapes.Cookie6Sided.toShape(),
                    color = if (effectiveIsNew) MaterialTheme.colorScheme.primaryContainer
                    else MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier.size(40.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (effectiveIsNew) Icons.Rounded.AutoAwesome else Icons.AutoMirrored.Rounded.CompareArrows,
                            contentDescription = null,
                            tint = if (effectiveIsNew) MaterialTheme.colorScheme.onPrimaryContainer
                            else MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = effectiveTitle,
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (target.namespace != 0) {
                            NamespacePill(namespaceId = target.namespace)
                        }
                    }
                }

                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "关闭修订差异"
                    )
                }
            }

            // 2. Metadata Capsules: #revId, Editor, CST Timestamp, Byte Delta, Flags, Line counts, Tags
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(7.dp),
                verticalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                if (effectiveRevId > 0L) {
                    DiffMetaPill(
                        text = if (effectiveParentId > 0L) "#$effectiveParentId → #$effectiveRevId"
                        else "#$effectiveRevId",
                        container = MaterialTheme.colorScheme.surfaceContainerHigh,
                        content = MaterialTheme.colorScheme.onSurface,
                        monospace = true
                    )
                }

                if (effectiveUser.isNotBlank()) {
                    val userClickable = onOpenUserProfile != null
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.72f),
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .then(
                                if (userClickable) {
                                    Modifier.clickable(
                                        role = Role.Button,
                                        onClickLabel = "查看用户 $effectiveUser 主页",
                                        onClick = {
                                            onDismiss()
                                            onOpenUserProfile?.invoke(effectiveUser, target.userId)
                                        }
                                    )
                                } else {
                                    Modifier
                                }
                            )
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = if (target.isBot) Icons.Rounded.SmartToy else Icons.Rounded.Person,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.size(12.dp)
                            )
                            Text(
                                text = effectiveUser,
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                if (effectiveIsNew) {
                    DiffMetaPill(
                        text = "新建",
                        container = MaterialTheme.colorScheme.primaryContainer,
                        content = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                } else if (target.isMinor) {
                    DiffMetaPill(
                        text = "小修改",
                        container = MaterialTheme.colorScheme.surfaceContainerHigh,
                        content = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                if (target.isBot) {
                    DiffMetaPill(
                        text = "机器人",
                        container = MaterialTheme.colorScheme.surfaceContainerHigh,
                        content = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                if (formattedTime.isNotBlank()) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Schedule,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(12.dp)
                            )
                            Text(
                                text = formattedTime,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                // Byte change capsule (accessible semantic container + explicit +/- sign)
                val (diffBg, diffFg) = when {
                    effectiveSizeDiff == null || effectiveSizeDiff == 0 ->
                        MaterialTheme.colorScheme.surfaceContainerHigh to MaterialTheme.colorScheme.onSurfaceVariant
                    effectiveSizeDiff > 0 ->
                        if (isDark) Color(0xFF163D2B) to Color(0xFF90E6B6)
                        else Color(0xFFDDF6E8) to Color(0xFF0C5633)
                    else ->
                        MaterialTheme.colorScheme.errorContainer to MaterialTheme.colorScheme.onErrorContainer
                }
                val diffA11y = when {
                    effectiveSizeDiff == null -> "字节变化未知"
                    effectiveSizeDiff > 0 -> "增加 $effectiveSizeDiff 字节"
                    effectiveSizeDiff < 0 -> "减少 ${-effectiveSizeDiff} 字节"
                    else -> "字节数无变化"
                }
                DiffMetaPill(
                    text = "${UserProfileFormatters.formatSizeDiff(effectiveSizeDiff)} 字节",
                    container = diffBg,
                    content = diffFg,
                    modifier = Modifier.semantics { contentDescription = diffA11y }
                )

                if (loadedDiff != null && (loadedDiff.addedLineCount > 0 || loadedDiff.deletedLineCount > 0)) {
                    val lineLabel = buildList {
                        if (loadedDiff.addedLineCount > 0) add("+${loadedDiff.addedLineCount}")
                        if (loadedDiff.deletedLineCount > 0) add("−${loadedDiff.deletedLineCount}")
                    }.joinToString(" / ") + " 行"
                    DiffMetaPill(
                        text = lineLabel,
                        container = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.72f),
                        content = MaterialTheme.colorScheme.onTertiaryContainer,
                        monospace = true
                    )
                }

                target.tags.take(3).forEach { rawTag ->
                    val tagLabel = WikiRevisionFormatters.localizeTag(rawTag)
                    if (tagLabel.isNotBlank()) {
                        DiffMetaPill(
                            text = tagLabel,
                            container = MaterialTheme.colorScheme.surfaceContainerHigh,
                            content = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // 3. Edit Summary Strip (expandable when truncated)
            if (summaryText.isNotBlank()) {
                var summaryExpanded by remember(summaryText) { mutableStateOf(false) }
                var summaryOverflow by remember(summaryText) { mutableStateOf(false) }
                val summaryExpandable = summaryOverflow || summaryExpanded
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .then(
                            if (summaryExpandable) {
                                Modifier.clickable { summaryExpanded = !summaryExpanded }
                            } else {
                                Modifier
                            }
                        )
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = summaryText,
                            style = MaterialTheme.typography.bodySmall.copy(lineHeight = 18.sp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = if (summaryExpanded) Int.MAX_VALUE else 3,
                            overflow = TextOverflow.Ellipsis,
                            onTextLayout = { layout ->
                                if (!summaryExpanded) {
                                    summaryOverflow = layout.hasVisualOverflow
                                }
                            },
                            modifier = Modifier.weight(1f)
                        )
                        if (summaryExpandable) {
                            Icon(
                                imageVector = if (summaryExpanded) {
                                    Icons.Rounded.ExpandLess
                                } else {
                                    Icons.Rounded.ExpandMore
                                },
                                contentDescription = if (summaryExpanded) "收起" else "展开",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier
                                    .padding(top = 1.dp)
                                    .size(16.dp)
                            )
                        }
                    }
                }
            }

            // 4. Direct Native Actions: Preview Snapshot + Latest Article + External Browser Fallback
            val canPreviewRevision = !isAlreadyPreviewingThisRevision &&
                onPreviewRevision != null &&
                effectiveRevId > 0L

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                when {
                    isAlreadyPreviewingThisRevision -> {
                        if (onReturnToLatest != null) {
                            Button(
                                onClick = {
                                    onDismiss()
                                    onReturnToLatest()
                                },
                                shape = CircleShape,
                                interactionSource = primaryBtnInteraction,
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 42.dp)
                                    .expressivePressMotion(primaryBtnInteraction, pressedScale = 0.965f)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Restore,
                                    contentDescription = null,
                                    modifier = Modifier.size(17.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = "返回最新版本",
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                        FilledTonalButton(
                            onClick = {
                                val opened = ExternalBrowserLauncher.openInExternalBrowser(context, browserUrl)
                                if (!opened) onBrowserLaunchFailed()
                            },
                            shape = CircleShape,
                            interactionSource = secondaryBtnInteraction,
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                contentColor = MaterialTheme.colorScheme.onSurface
                            ),
                            contentPadding = PaddingValues(horizontal = 15.dp, vertical = 10.dp),
                            modifier = Modifier
                                .then(if (onReturnToLatest == null) Modifier.weight(1f) else Modifier)
                                .heightIn(min = 42.dp)
                                .expressivePressMotion(secondaryBtnInteraction, pressedScale = 0.965f)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "浏览器对比",
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }

                    canPreviewRevision -> {
                        Button(
                            onClick = {
                                onDismiss()
                                onPreviewRevision?.invoke(snapshotForPreview)
                            },
                            shape = CircleShape,
                            interactionSource = primaryBtnInteraction,
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                            modifier = Modifier
                                .weight(1.15f)
                                .heightIn(min = 42.dp)
                                .expressivePressMotion(primaryBtnInteraction, pressedScale = 0.965f)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Visibility,
                                contentDescription = null,
                                modifier = Modifier.size(17.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "查看此版效果",
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        if (onOpenArticle != null) {
                            FilledTonalButton(
                                onClick = {
                                    onDismiss()
                                    onOpenArticle(effectiveTitle)
                                },
                                shape = CircleShape,
                                interactionSource = secondaryBtnInteraction,
                                colors = ButtonDefaults.filledTonalButtonColors(
                                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                                ),
                                contentPadding = PaddingValues(horizontal = 13.dp, vertical = 10.dp),
                                modifier = Modifier
                                    .weight(0.95f)
                                    .heightIn(min = 42.dp)
                                    .expressivePressMotion(secondaryBtnInteraction, pressedScale = 0.965f)
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.MenuBook,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(5.dp))
                                Text(
                                    text = "最新词条",
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        FilledTonalIconButton(
                            onClick = {
                                val opened = ExternalBrowserLauncher.openInExternalBrowser(context, browserUrl)
                                if (!opened) onBrowserLaunchFailed()
                            },
                            colors = IconButtonDefaults.filledTonalIconButtonColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                contentColor = MaterialTheme.colorScheme.onSurface
                            ),
                            modifier = Modifier.size(42.dp)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                                contentDescription = "在浏览器查看差异",
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }

                    else -> {
                        if (onOpenArticle != null) {
                            Button(
                                onClick = {
                                    onDismiss()
                                    onOpenArticle(effectiveTitle)
                                },
                                shape = CircleShape,
                                interactionSource = primaryBtnInteraction,
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 42.dp)
                                    .expressivePressMotion(primaryBtnInteraction, pressedScale = 0.965f)
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.MenuBook,
                                    contentDescription = null,
                                    modifier = Modifier.size(17.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = "阅读该词条",
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                        FilledTonalButton(
                            onClick = {
                                val opened = ExternalBrowserLauncher.openInExternalBrowser(context, browserUrl)
                                if (!opened) onBrowserLaunchFailed()
                            },
                            shape = CircleShape,
                            interactionSource = secondaryBtnInteraction,
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                contentColor = MaterialTheme.colorScheme.onSurface
                            ),
                            contentPadding = PaddingValues(horizontal = 15.dp, vertical = 10.dp),
                            modifier = Modifier
                                .then(if (onOpenArticle == null) Modifier.weight(1f) else Modifier)
                                .heightIn(min = 42.dp)
                                .expressivePressMotion(secondaryBtnInteraction, pressedScale = 0.965f)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "浏览器对比",
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
            }

            HorizontalDivider(
                thickness = 0.6.dp,
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
            )

            // 5. Diff Hunks Area
            val effectsSpec = MaterialTheme.motionScheme.fastEffectsSpec<Float>()
            val spatialSpec = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
            AnimatedContent(
                targetState = state,
                contentKey = { s ->
                    when (s) {
                        RevisionDiffSheetState.Loading -> "loading"
                        is RevisionDiffSheetState.Error -> "error"
                        is RevisionDiffSheetState.Loaded -> "loaded_${s.diff.revId}"
                    }
                },
                transitionSpec = {
                    if (reduceMotion) {
                        fadeIn(snap()) togetherWith fadeOut(snap())
                    } else {
                        (fadeIn(effectsSpec) + scaleIn(spatialSpec, initialScale = 0.985f))
                            .togetherWith(fadeOut(effectsSpec))
                    }
                },
                label = "revisionDiffContentPhase",
                modifier = Modifier.fillMaxWidth()
            ) { currentState ->
                when (currentState) {
                    RevisionDiffSheetState.Loading -> {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 26.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            ExpressiveLoadingView(
                                message = "正在获取修订源码差异…",
                                contained = false
                            )
                            LinearWavyProgressIndicator(
                                modifier = Modifier.width(168.dp),
                                color = MaterialTheme.colorScheme.primary,
                                trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                                amplitude = if (reduceMotion) 0f else 1f,
                                wavelength = 22.dp
                            )
                        }
                    }

                    is RevisionDiffSheetState.Error -> {
                        Surface(
                            shape = RoundedCornerShape(22.dp),
                            color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 16.dp)
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 20.dp, vertical = 22.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Surface(
                                    shape = MaterialShapes.SoftBurst.toShape(),
                                    color = MaterialTheme.colorScheme.errorContainer,
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Rounded.ErrorOutline,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onErrorContainer,
                                            modifier = Modifier.size(24.dp)
                                        )
                                    }
                                }
                                Text(
                                    text = currentState.message,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    textAlign = TextAlign.Center
                                )
                                FilledTonalButton(
                                    onClick = { retrySeq++ },
                                    modifier = Modifier.heightIn(min = 40.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Refresh,
                                        contentDescription = null,
                                        modifier = Modifier.size(17.dp)
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text("重新加载差异")
                                }
                            }
                        }
                    }

                    is RevisionDiffSheetState.Loaded -> {
                        val diff = currentState.diff
                        if (diff.isEmptyDiff || diff.hunks.isEmpty()) {
                            Surface(
                                shape = RoundedCornerShape(22.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 16.dp)
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 20.dp, vertical = 26.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Code,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(28.dp)
                                    )
                                    Text(
                                        text = if (diff.isNewPage) "空白页面" else "无源码差异",
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = if (diff.isNewPage) {
                                            "无正文内容"
                                        } else {
                                            "空编辑或仅元信息变更"
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        textAlign = TextAlign.Center
                                    )
                                }
                            }
                        } else {
                            LazyColumn(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = maxBodyHeight)
                                    .nestedScroll(rememberSmoothBottomSheetNestedScroll()),
                                contentPadding = PaddingValues(bottom = 20.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                itemsIndexed(
                                    items = diff.hunks,
                                    key = { idx, hunk -> "${diff.revId}_hunk_${idx}_${hunk.header}" }
                                ) { _, hunk ->
                                    UnifiedDiffHunkCard(
                                        hunk = hunk,
                                        isDark = isDark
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

@Composable
internal fun DiffMetaPill(
    text: String,
    container: Color,
    content: Color,
    monospace: Boolean = false,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = container,
        modifier = modifier
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall.copy(
                fontWeight = FontWeight.Bold,
                fontFamily = if (monospace) ThbCodeFontFamily else FontFamily.Default
            ),
            color = content,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
        )
    }
}

@Composable
internal fun UnifiedDiffHunkCard(
    hunk: RevisionDiffHunk,
    isDark: Boolean
) {
    val initialVisibleLimit = 100
    var showAllLines by remember(hunk) { mutableStateOf(hunk.lines.size <= initialVisibleLimit) }
    val visibleLines = if (showAllLines) hunk.lines else hunk.lines.take(initialVisibleLimit)
    val hiddenCount = (hunk.lines.size - visibleLines.size).coerceAtLeast(0)

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    .padding(horizontal = 13.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Code,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = hunk.header,
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontWeight = FontWeight.Bold,
                        fontFamily = ThbCodeFontFamily
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            SelectionContainer {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp)
                ) {
                    visibleLines.forEach { line ->
                        UnifiedDiffLineRow(line = line, isDark = isDark)
                    }
                }
            }

            if (hiddenCount > 0) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    FilledTonalButton(
                        onClick = { showAllLines = true },
                        shape = CircleShape,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                        modifier = Modifier.heightIn(min = 36.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ExpandMore,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = "展开其余 $hiddenCount 行",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun UnifiedDiffLineRow(
    line: RevisionDiffLine,
    isDark: Boolean
) {
    val rowBg: Color
    val barColor: Color
    val markerChar: String
    val markerColor: Color
    val textColor: Color
    val inlineHighlightBg: Color
    val inlineHighlightText: Color

    when (line.kind) {
        RevisionDiffLineKind.ADDED -> {
            rowBg = if (isDark) Color(0xFF133322) else Color(0xFFE7F7EE)
            barColor = if (isDark) Color(0xFF5CD693) else Color(0xFF128047)
            markerChar = "+"
            markerColor = if (isDark) Color(0xFF83E8AE) else Color(0xFF0C6839)
            textColor = if (isDark) Color(0xFFD5F7E4) else Color(0xFF0A3A21)
            inlineHighlightBg = if (isDark) Color(0xFF236E47) else Color(0xFFAEE6C7)
            inlineHighlightText = if (isDark) Color(0xFFF0FFF6) else Color(0xFF042614)
        }
        RevisionDiffLineKind.DELETED -> {
            rowBg = if (isDark) Color(0xFF3B1A1F) else Color(0xFFFDECEE)
            barColor = if (isDark) Color(0xFFFF7A82) else Color(0xFFC62828)
            markerChar = "−"
            markerColor = if (isDark) Color(0xFFFF9AA0) else Color(0xFFB3261E)
            textColor = if (isDark) Color(0xFFFFD9DC) else Color(0xFF410E0B)
            inlineHighlightBg = if (isDark) Color(0xFF7D2730) else Color(0xFFF6B7BD)
            inlineHighlightText = if (isDark) Color(0xFFFFF1F2) else Color(0xFF2B0604)
        }
        RevisionDiffLineKind.CONTEXT -> {
            rowBg = Color.Transparent
            barColor = Color.Transparent
            markerChar = " "
            markerColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
            textColor = MaterialTheme.colorScheme.onSurfaceVariant
            inlineHighlightBg = Color.Transparent
            inlineHighlightText = textColor
        }
    }

    val annotated = remember(line, inlineHighlightBg, inlineHighlightText, textColor) {
        buildAnnotatedString {
            if (line.spans.isEmpty()) {
                append(" ")
            } else {
                for (span in line.spans) {
                    if (span.isEmphasized && span.text.isNotEmpty()) {
                        withStyle(
                            SpanStyle(
                                background = inlineHighlightBg,
                                color = inlineHighlightText,
                                fontWeight = FontWeight.Bold
                            )
                        ) {
                            append(span.text)
                        }
                    } else {
                        append(span.text)
                    }
                }
            }
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(rowBg)
            .drawBehind {
                drawRect(
                    color = barColor,
                    topLeft = Offset.Zero,
                    size = Size(3.dp.toPx(), size.height)
                )
            }
            .padding(start = 3.dp),
        verticalAlignment = Alignment.Top
    ) {
        Text(
            text = markerChar,
            style = MaterialTheme.typography.bodySmall.copy(
                fontFamily = ThbCodeFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 12.sp,
                lineHeight = 18.sp
            ),
            color = markerColor,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .width(20.dp)
                .padding(vertical = 3.dp)
        )
        Text(
            text = annotated,
            style = MaterialTheme.typography.bodySmall.copy(
                fontFamily = ThbCodeFontFamily,
                fontSize = 12.sp,
                lineHeight = 18.sp
            ),
            color = textColor,
            modifier = Modifier
                .weight(1f)
                .padding(top = 3.dp, bottom = 3.dp, end = 12.dp)
        )
    }
}
