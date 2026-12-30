package cc.thbwiki.reader.ui.screens.special

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.snap
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.FormatQuote
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cc.thbwiki.reader.data.model.WikiRevisionFormatters
import cc.thbwiki.reader.data.network.NetworkErrorFormatter
import cc.thbwiki.reader.data.repository.WikiRepository
import cc.thbwiki.reader.data.special.CitationStyleId
import cc.thbwiki.reader.data.special.CitePageData
import cc.thbwiki.reader.ui.components.ExpressiveLoadingView
import cc.thbwiki.reader.ui.components.WikiSegmentedItemContainer
import cc.thbwiki.reader.ui.theme.LocalThbReduceMotion
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import cc.thbwiki.reader.ui.theme.ThbCodeFontFamily

private sealed interface CitePageUiState {
    data object Idle : CitePageUiState
    data object Loading : CitePageUiState
    data class Loaded(val data: CitePageData) : CitePageUiState
    data class Error(val message: String) : CitePageUiState
}

/**
 * Pure-native MD3E screen for `特殊:引用此页面` (`Special:CiteThisPage`).
 *
 * Fetches live `revid`, last-modified timestamp, and canonical URL via MediaWiki API and renders
 * THBWiki's authentic `citethispage-content` styles (GB/T 7714, APA, MLA, Wikitext, BibTeX,
 * BibTeX-LaTeX, Chicago, MHRA, CBE/CSE, Bluebook, and Reference Summary) with instant one-tap copy.
 */
@Composable
fun SpecialCiteThisPageScreen(
    repository: WikiRepository,
    initialTargetTitle: String = "",
    initialRevId: Long? = null,
    onBack: () -> Unit,
    onOpenArticle: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val reduceMotion = LocalThbReduceMotion.current
    val snackbarHostState = remember { SnackbarHostState() }

    var queryInput by rememberSaveable(initialTargetTitle) { mutableStateOf(initialTargetTitle.trim()) }
    var activeTarget by rememberSaveable(initialTargetTitle) { mutableStateOf(initialTargetTitle.trim()) }
    var activeRevId by rememberSaveable(initialRevId) { mutableStateOf(initialRevId?.takeIf { it > 0L }) }
    var selectedStyleName by rememberSaveable { mutableStateOf(CitationStyleId.GB7714.name) }
    var refreshNonce by remember { mutableIntStateOf(0) }
    var justCopiedKey by remember { mutableStateOf<String?>(null) }
    var uiState by remember {
        mutableStateOf<CitePageUiState>(
            if (initialTargetTitle.isNotBlank() || (initialRevId ?: 0L) > 0L) {
                CitePageUiState.Loading
            } else {
                CitePageUiState.Idle
            }
        )
    }

    val selectedStyle = remember(selectedStyleName) {
        CitationStyleId.entries.firstOrNull { it.name == selectedStyleName } ?: CitationStyleId.GB7714
    }

    LaunchedEffect(activeTarget, activeRevId, refreshNonce) {
        if (activeTarget.isBlank() && (activeRevId ?: 0L) <= 0L) {
            uiState = CitePageUiState.Idle
            return@LaunchedEffect
        }
        uiState = CitePageUiState.Loading
        runCatching {
            repository.specialCiteThisPage.fetchCitation(
                targetTitle = activeTarget,
                revId = activeRevId
            )
        }.onSuccess { cited ->
            if (queryInput.isBlank()) {
                queryInput = cited.meta.title
            }
            uiState = CitePageUiState.Loaded(cited)
        }.onFailure { err ->
            uiState = CitePageUiState.Error(
                NetworkErrorFormatter.format(err, "引用信息").toCompactMessage()
            )
        }
    }

    LaunchedEffect(justCopiedKey) {
        if (justCopiedKey != null) {
            delay(1800L)
            justCopiedKey = null
        }
    }

    fun copyToClipboard(label: String, text: String, feedbackKey: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        cm.setPrimaryClip(ClipData.newPlainText(label, text))
        justCopiedKey = feedbackKey
        scope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar("已复制 $label")
        }
    }

    val loaded = (uiState as? CitePageUiState.Loaded)?.data
    val subtitleText = when {
        loaded != null -> "${loaded.meta.title} · #${loaded.meta.revId}"
        activeTarget.isNotBlank() -> "生成中…"
        else -> "多格式引用"
    }

    SpecialPageScaffold(
        title = "引用此页面",
        subtitle = subtitleText,
        onBack = onBack,
        snackbarHostState = snackbarHostState,
        modifier = modifier,
        actions = {
            if (activeTarget.isNotBlank() || (activeRevId ?: 0L) > 0L) {
                IconButton(
                    onClick = { refreshNonce++ },
                    enabled = uiState !is CitePageUiState.Loading
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = "刷新引用"
                    )
                }
            }
        }
    ) { _, adaptive ->
        val hPad = adaptive.browseHorizontalPadding

        Column(modifier = Modifier.fillMaxSize()) {
            SpecialSearchInputBar(
                value = queryInput,
                onValueChange = { queryInput = it },
                placeholder = "输入词条名",
                leadingIcon = Icons.Rounded.FormatQuote,
                submitLabel = "生成",
                onSubmit = {
                    val clean = queryInput.trim()
                    activeRevId = null
                    if (clean != activeTarget) {
                        activeTarget = clean
                    } else if (clean.isNotBlank()) {
                        refreshNonce++
                    }
                },
                modifier = Modifier.padding(horizontal = hPad, vertical = 6.dp)
            )

            AnimatedContent(
                targetState = uiState::class.simpleName.orEmpty(),
                transitionSpec = {
                    if (reduceMotion) fadeIn(snap()) togetherWith fadeOut(snap())
                    else fadeIn() togetherWith fadeOut()
                },
                label = "citePagePhase",
                modifier = Modifier.weight(1f)
            ) { _ ->
                when (val current = uiState) {
                    CitePageUiState.Idle -> SpecialEmptyStateCard(
                        icon = Icons.Rounded.FormatQuote,
                        title = "生成词条引用",
                        description = "按当前修订号生成各格式引文",
                        modifier = Modifier.padding(horizontal = hPad)
                    )

                    CitePageUiState.Loading -> ExpressiveLoadingView(
                        message = "生成中…",
                        modifier = Modifier.fillMaxSize()
                    )

                    is CitePageUiState.Error -> SpecialErrorStateCard(
                        message = current.message,
                        onRetry = { refreshNonce++ },
                        modifier = Modifier.padding(horizontal = hPad)
                    )

                    is CitePageUiState.Loaded -> {
                        val cited = current.data
                        val activeEntry = remember(cited, selectedStyle) {
                            cited.citations.firstOrNull { it.style == selectedStyle }
                                ?: cited.citations.first()
                        }

                        LazyColumn(
                            modifier = Modifier
                                .fillMaxSize()
                                .navigationBarsPadding(),
                            contentPadding = PaddingValues(
                                start = hPad,
                                end = hPad,
                                top = 8.dp,
                                bottom = 36.dp
                            ),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            // 1. Compact fixed-revision header banner
                            item(key = "cite_target_card") {
                                CiteTargetMetaCard(
                                    cited = cited,
                                    onOpenArticle = { onOpenArticle(cited.meta.title) },
                                    onOpenPermalink = {
                                        if (cited.specialPermalinkTarget.isNotBlank()) {
                                            onOpenArticle(cited.specialPermalinkTarget)
                                        }
                                    }
                                )
                            }

                            // 2. Horizontal MD3E citation format capsules
                            item(key = "cite_style_strip") {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    CitationStyleId.entries.forEach { style ->
                                        val isSelected = style == activeEntry.style
                                        FilterChip(
                                            selected = isSelected,
                                            onClick = { selectedStyleName = style.name },
                                            shape = CircleShape,
                                            label = {
                                                Text(
                                                    text = style.shortLabel,
                                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                                                )
                                            },
                                            leadingIcon = if (isSelected) {
                                                {
                                                    Icon(
                                                        imageVector = Icons.Rounded.Check,
                                                        contentDescription = null,
                                                        modifier = Modifier.size(FilterChipDefaults.IconSize)
                                                    )
                                                }
                                            } else null
                                        )
                                    }
                                }
                            }

                            // 3. Active formatted citation card with one-tap copy
                            item(key = "cite_active_card") {
                                val copied = justCopiedKey == "main_${activeEntry.style.name}"
                                Surface(
                                    shape = RoundedCornerShape(26.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                                    border = BorderStroke(
                                        width = 0.75.dp,
                                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
                                    ),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(18.dp),
                                        verticalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text(
                                                text = activeEntry.style.shortLabel,
                                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                                color = MaterialTheme.colorScheme.onSurface,
                                                modifier = Modifier.weight(1f)
                                            )
                                            Surface(
                                                onClick = {
                                                    copyToClipboard(
                                                        label = activeEntry.style.shortLabel,
                                                        text = activeEntry.content,
                                                        feedbackKey = "main_${activeEntry.style.name}"
                                                    )
                                                },
                                                shape = CircleShape,
                                                color = if (copied) {
                                                    MaterialTheme.colorScheme.primaryContainer
                                                } else {
                                                    MaterialTheme.colorScheme.secondaryContainer
                                                },
                                                contentColor = if (copied) {
                                                    MaterialTheme.colorScheme.onPrimaryContainer
                                                } else {
                                                    MaterialTheme.colorScheme.onSecondaryContainer
                                                },
                                                modifier = Modifier.size(36.dp)
                                            ) {
                                                Box(contentAlignment = Alignment.Center) {
                                                    Icon(
                                                        imageVector = if (copied) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                                                        contentDescription = if (copied) "已复制" else "复制",
                                                        modifier = Modifier.size(17.dp)
                                                    )
                                                }
                                            }
                                        }

                                        AnimatedContent(
                                            targetState = activeEntry,
                                            transitionSpec = {
                                                if (reduceMotion) fadeIn(snap()) togetherWith fadeOut(snap())
                                                else fadeIn() togetherWith fadeOut()
                                            },
                                            label = "citationBodySwitch"
                                        ) { entry ->
                                            Surface(
                                                shape = RoundedCornerShape(18.dp),
                                                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                SelectionContainer {
                                                    Text(
                                                        text = entry.content,
                                                        style = if (entry.style.isMonospace) {
                                                            MaterialTheme.typography.bodySmall.copy(
                                                                fontFamily = ThbCodeFontFamily,
                                                                lineHeight = 20.sp
                                                            )
                                                        } else {
                                                            MaterialTheme.typography.bodyMedium.copy(
                                                                lineHeight = 22.sp
                                                            )
                                                        },
                                                        color = MaterialTheme.colorScheme.onSurface,
                                                        modifier = Modifier.padding(14.dp)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            // 4. Quick permanent link copy strip
                            item(key = "cite_permalinks") {
                                Column(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)
                                ) {
                                    CiteQuickCopyRow(
                                        label = "永久链接",
                                        value = cited.permalinkUrl,
                                        copied = justCopiedKey == "permalink_url",
                                        index = 0,
                                        count = if (cited.specialPermalinkUrl.isNotBlank()) 2 else 1,
                                        onCopy = {
                                            copyToClipboard("永久链接", cited.permalinkUrl, "permalink_url")
                                        }
                                    )
                                    if (cited.specialPermalinkUrl.isNotBlank()) {
                                        CiteQuickCopyRow(
                                            label = "固定链接",
                                            value = cited.specialPermalinkTarget,
                                            copied = justCopiedKey == "special_permalink",
                                            index = 1,
                                            count = 2,
                                            onCopy = {
                                                copyToClipboard("固定链接", cited.specialPermalinkUrl, "special_permalink")
                                            }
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

@Composable
private fun CiteTargetMetaCard(
    cited: CitePageData,
    onOpenArticle: () -> Unit,
    onOpenPermalink: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.56f),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                shape = MaterialShapes.Cookie6Sided.toShape(),
                color = MaterialTheme.colorScheme.secondaryContainer,
                modifier = Modifier.size(40.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.FormatQuote,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onOpenArticle),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = cited.meta.displayTitle,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.ExtraBold),
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val modCst = remember(cited.meta.lastModifiedIso) {
                    WikiRevisionFormatters.formatCstFullDateTime(cited.meta.lastModifiedIso)
                }
                if (modCst.isNotBlank()) {
                    Text(
                        text = modCst,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.82f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            if (cited.meta.revId > 0L) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable(onClick = onOpenPermalink)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Link,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = "#${cited.meta.revId}",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = ThbCodeFontFamily,
                                fontWeight = FontWeight.Bold
                            ),
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CiteQuickCopyRow(
    label: String,
    value: String,
    copied: Boolean,
    index: Int,
    count: Int,
    onCopy: () -> Unit
) {
    WikiSegmentedItemContainer(
        index = index,
        count = count,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onCopy)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = value,
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = ThbCodeFontFamily),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Icon(
                imageVector = if (copied) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                contentDescription = "复制",
                tint = if (copied) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}
