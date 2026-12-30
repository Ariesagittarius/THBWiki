package cc.thbwiki.reader.ui.screens.special

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.snap
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FormatQuote
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.AssistChip
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cc.thbwiki.reader.data.model.WikiRevisionFormatters
import cc.thbwiki.reader.data.network.NetworkErrorFormatter
import cc.thbwiki.reader.data.repository.WikiRepository
import cc.thbwiki.reader.data.special.PageInfoData
import cc.thbwiki.reader.data.special.ThbSpecialNamespaces
import cc.thbwiki.reader.ui.components.ExpressiveLoadingView
import cc.thbwiki.reader.ui.components.NamespacePill
import cc.thbwiki.reader.ui.components.WikiSegmentedItemContainer
import cc.thbwiki.reader.ui.theme.LocalThbReduceMotion
import java.text.NumberFormat
import java.util.Locale
import cc.thbwiki.reader.ui.theme.ThbCodeFontFamily

private sealed interface PageInfoUiState {
    data object Idle : PageInfoUiState
    data object Loading : PageInfoUiState
    data class Loaded(val data: PageInfoData) : PageInfoUiState
    data class Error(val message: String) : PageInfoUiState
}

/**
 * Pure-native MD3E screen for `特殊:页面信息` (`Special:PageInfo`).
 *
 * Organized into four restrained segmented sections:
 * 1. 基础档案（标题、页面 ID、命名空间、体积、内容模型、语言）
 * 2. 修订与创建（创建者、创建时间、最近编者、修订号与贡献者采样）
 * 3. 保护与关联状态（编辑/移动保护级别、监视状态、分类与链入/链出快捷入口）
 * 4. 索引与技术属性（NOINDEX 策略、SMW 语义、TableMapping 与可扩展 pageprops）
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SpecialPageInfoScreen(
    repository: WikiRepository,
    initialTargetTitle: String = "",
    onBack: () -> Unit,
    onOpenArticle: (String) -> Unit,
    onOpenUserProfile: (username: String, userId: Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val reduceMotion = LocalThbReduceMotion.current
    val numFmt = remember { NumberFormat.getIntegerInstance(Locale.US) }

    var queryInput by rememberSaveable(initialTargetTitle) { mutableStateOf(initialTargetTitle.trim()) }
    var activeTarget by rememberSaveable(initialTargetTitle) { mutableStateOf(initialTargetTitle.trim()) }
    var refreshNonce by remember { mutableIntStateOf(0) }
    var uiState by remember {
        mutableStateOf<PageInfoUiState>(
            if (initialTargetTitle.isNotBlank()) PageInfoUiState.Loading else PageInfoUiState.Idle
        )
    }
    var showRawProps by remember { mutableStateOf(false) }

    LaunchedEffect(activeTarget, refreshNonce) {
        if (activeTarget.isBlank()) {
            uiState = PageInfoUiState.Idle
            return@LaunchedEffect
        }
        uiState = PageInfoUiState.Loading
        showRawProps = false
        runCatching {
            repository.specialPageInfo.fetchPageInfo(activeTarget)
        }.onSuccess { info ->
            uiState = PageInfoUiState.Loaded(info)
        }.onFailure { err ->
            uiState = PageInfoUiState.Error(
                NetworkErrorFormatter.format(err, "页面信息").toCompactMessage()
            )
        }
    }

    val loaded = (uiState as? PageInfoUiState.Loaded)?.data
    val subtitleText = when {
        loaded != null -> "ID #${loaded.pageId} · ${loaded.formattedLength}"
        activeTarget.isNotBlank() -> "加载中…"
        else -> "页面档案"
    }

    SpecialPageScaffold(
        title = "页面信息",
        subtitle = subtitleText,
        onBack = onBack,
        modifier = modifier,
        actions = {
            if (activeTarget.isNotBlank()) {
                IconButton(
                    onClick = { refreshNonce++ },
                    enabled = uiState !is PageInfoUiState.Loading
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = "刷新页面信息"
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
                leadingIcon = Icons.Rounded.Info,
                submitLabel = "查询",
                onSubmit = {
                    val clean = queryInput.trim()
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
                label = "pageInfoPhase",
                modifier = Modifier.weight(1f)
            ) { _ ->
                when (val current = uiState) {
                    PageInfoUiState.Idle -> SpecialEmptyStateCard(
                        icon = Icons.Rounded.Info,
                        title = "查询页面信息",
                        description = "档案、修订、保护与索引属性",
                        modifier = Modifier.padding(horizontal = hPad)
                    )

                    PageInfoUiState.Loading -> ExpressiveLoadingView(
                        message = "加载中…",
                        modifier = Modifier.fillMaxSize()
                    )

                    is PageInfoUiState.Error -> SpecialErrorStateCard(
                        message = current.message,
                        onRetry = { refreshNonce++ },
                        modifier = Modifier.padding(horizontal = hPad)
                    )

                    is PageInfoUiState.Loaded -> {
                        val info = current.data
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
                            // Hero overview card
                            item(key = "info_hero") {
                                PageInfoHeroCard(
                                    info = info,
                                    onOpenArticle = { onOpenArticle(info.title) },
                                    onOpenRedirectTarget = info.redirectTarget?.let { target ->
                                        { onOpenArticle(target) }
                                    }
                                )
                            }

                            // Section 1: 基础档案
                            item(key = "info_sec_basic") {
                                PageInfoSectionHeader(
                                    icon = Icons.Rounded.Description,
                                    title = "基础档案"
                                )
                            }
                            item(key = "info_basic_card") {
                                val rows = buildList {
                                    add("标题" to info.title)
                                    if (info.displayTitle != info.title) {
                                        add("显示名" to info.displayTitle)
                                    }
                                    add("页面 ID" to "#${info.pageId}")
                                    add("命名空间" to "${ThbSpecialNamespaces.labelForId(info.namespace)}（${info.namespace}）")
                                    add("体积" to "${info.formattedLength}（${numFmt.format(info.lengthBytes)} B）")
                                    add("模型" to info.localizedContentModel)
                                    add("语言" to "${info.pageLanguage} · ${info.pageLanguageDir.uppercase(Locale.US)}")
                                    info.talkPageId?.let { add("讨论页" to "#$it") }
                                }
                                PageInfoKeyValueStack(rows = rows)
                            }

                            // Section 2: 修订记录
                            item(key = "info_sec_rev") {
                                PageInfoSectionHeader(
                                    icon = Icons.Rounded.History,
                                    title = "修订记录"
                                )
                            }
                            item(key = "info_rev_card") {
                                PageInfoRevisionsCard(
                                    info = info,
                                    onOpenUser = onOpenUserProfile,
                                    onOpenPermalink = { revId ->
                                        if (revId > 0L) onOpenArticle("特殊:固定链接/$revId")
                                    },
                                    onOpenHistory = {
                                        onOpenArticle("特殊:页面历史/${info.title}")
                                    }
                                )
                            }

                            // Section 3: 保护与关联
                            item(key = "info_sec_protection") {
                                PageInfoSectionHeader(
                                    icon = Icons.Rounded.Shield,
                                    title = "保护与关联"
                                )
                            }
                            item(key = "info_protection_card") {
                                PageInfoProtectionAndLinksCard(
                                    info = info,
                                    numFmt = numFmt,
                                    onOpenArticle = onOpenArticle
                                )
                            }

                            // Section 4: 技术属性
                            item(key = "info_sec_tech") {
                                PageInfoSectionHeader(
                                    icon = Icons.Rounded.Code,
                                    title = "技术属性"
                                )
                            }
                            item(key = "info_tech_card") {
                                PageInfoTechnicalCard(
                                    info = info,
                                    showRawProps = showRawProps,
                                    onToggleRawProps = { showRawProps = !showRawProps }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PageInfoHeroCard(
    info: PageInfoData,
    onOpenArticle: () -> Unit,
    onOpenRedirectTarget: (() -> Unit)?
) {
    Surface(
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    shape = MaterialShapes.Cookie6Sided.toShape(),
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(44.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Info,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = info.displayTitle,
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.ExtraBold),
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (info.namespace != 0) {
                            NamespacePill(info.namespace)
                        }
                        SpecialTonalBadge(
                            text = "ID #${info.pageId}",
                            containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.72f),
                            contentColor = MaterialTheme.colorScheme.onSurface
                        )
                        if (info.isRedirect) {
                            SpecialTonalBadge(
                                text = "重定向页",
                                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        }
                        if (info.isDisambiguation) {
                            SpecialTonalBadge(
                                text = "消歧义页",
                                containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                                contentColor = MaterialTheme.colorScheme.onTertiaryContainer
                            )
                        }
                    }
                }
            }

            if (info.description.isNotBlank()) {
                Text(
                    text = info.description,
                    style = MaterialTheme.typography.bodySmall.copy(lineHeight = 18.sp),
                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.86f)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilledTonalButton(
                    onClick = onOpenArticle,
                    shape = CircleShape,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("打开词条")
                    Spacer(Modifier.width(5.dp))
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                }
                if (onOpenRedirectTarget != null && !info.redirectTarget.isNullOrBlank()) {
                    FilledTonalButton(
                        onClick = onOpenRedirectTarget,
                        shape = CircleShape,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            text = "→ ${info.redirectTarget}",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PageInfoSectionHeader(
    icon: ImageVector,
    title: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 4.dp, top = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(18.dp)
        )
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.ExtraBold),
            color = MaterialTheme.colorScheme.primary
        )
    }
}

@Composable
private fun PageInfoKeyValueStack(
    rows: List<Pair<String, String>>
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)
    ) {
        rows.forEachIndexed { idx, (label, value) ->
            WikiSegmentedItemContainer(
                index = idx,
                count = rows.size,
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(0.38f)
                    )
                    Text(
                        text = value,
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontWeight = FontWeight.SemiBold,
                            fontFamily = if (value.startsWith("#")) ThbCodeFontFamily else FontFamily.Default
                        ),
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(0.62f)
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PageInfoRevisionsCard(
    info: PageInfoData,
    onOpenUser: (String, Int) -> Unit,
    onOpenPermalink: (Long) -> Unit,
    onOpenHistory: () -> Unit
) {
    val rowsCount = 3 + if (info.contributorSample.isNotEmpty()) 1 else 0
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)
    ) {
        // Creator row
        WikiSegmentedItemContainer(
            index = 0,
            count = rowsCount,
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 13.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "创建",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    if (info.creatorName.isNotBlank()) {
                        UserChipPill(
                            username = info.creatorName,
                            onClick = { onOpenUser(info.creatorName, info.creatorUserId) }
                        )
                    } else {
                        Text(
                            text = "未知",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (info.createdAtIso.isNotBlank()) {
                        Text(
                            text = WikiRevisionFormatters.formatCstFullDateTime(info.createdAtIso),
                            style = MaterialTheme.typography.labelMedium.copy(fontFamily = ThbCodeFontFamily),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        // Latest revision row
        WikiSegmentedItemContainer(
            index = 1,
            count = rowsCount,
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 13.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "最新",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (info.lastRevId > 0L) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            modifier = Modifier
                                .clip(CircleShape)
                                .clickable { onOpenPermalink(info.lastRevId) }
                        ) {
                            Text(
                                text = "#${info.lastRevId}",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontFamily = ThbCodeFontFamily,
                                    fontWeight = FontWeight.Bold
                                ),
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                            )
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    if (info.lastEditorName.isNotBlank()) {
                        UserChipPill(
                            username = info.lastEditorName,
                            onClick = { onOpenUser(info.lastEditorName, info.lastEditorUserId) }
                        )
                    } else {
                        Text(
                            text = "未知",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (info.lastEditedAtIso.isNotBlank()) {
                        Text(
                            text = WikiRevisionFormatters.formatCstFullDateTime(info.lastEditedAtIso),
                            style = MaterialTheme.typography.labelMedium.copy(fontFamily = ThbCodeFontFamily),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                if (info.lastEditComment.isNotBlank()) {
                    Text(
                        text = info.lastEditComment,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        // View full history link row
        WikiSegmentedItemContainer(
            index = 2,
            count = rowsCount,
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onOpenHistory)
                    .padding(horizontal = 16.dp, vertical = 13.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "修订历史",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.primary
                )
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        // Contributor sample row
        if (info.contributorSample.isNotEmpty()) {
            WikiSegmentedItemContainer(
                index = 3,
                count = rowsCount,
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 13.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "贡献者（${info.contributorSample.size}${if (info.hasMoreContributors) "+" else ""}）",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        info.contributorSample.forEach { user ->
                            UserChipPill(
                                username = user,
                                onClick = { onOpenUser(user, 0) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PageInfoProtectionAndLinksCard(
    info: PageInfoData,
    numFmt: NumberFormat,
    onOpenArticle: (String) -> Unit
) {
    val hasCategories = info.categories.isNotEmpty() || info.hiddenCategories.isNotEmpty()
    val totalSegments = 3 + if (hasCategories) 1 else 0
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)
    ) {
        // Protection status
        WikiSegmentedItemContainer(
            index = 0,
            count = totalSegments,
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 13.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = if (info.protections.isEmpty()) Icons.Rounded.LockOpen else Icons.Rounded.Lock,
                        contentDescription = null,
                        tint = if (info.protections.isEmpty()) {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        } else {
                            MaterialTheme.colorScheme.tertiary
                        },
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = if (info.protections.isEmpty()) "未保护" else "已保护",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                if (info.protections.isNotEmpty()) {
                    info.protections.forEach { p ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "${p.localizedType} · ${p.localizedLevel}${if (p.isCascading) " · 连锁" else ""}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            SpecialTonalBadge(
                                text = p.localizedExpiry,
                                containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                                contentColor = MaterialTheme.colorScheme.onTertiaryContainer
                            )
                        }
                    }
                }
            }
        }

        // Watchers & link counts overview
        WikiSegmentedItemContainer(
            index = 1,
            count = totalSegments,
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ) {
            FlowRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 13.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                info.watchersCount?.let { count ->
                    SpecialTonalBadge(
                        text = "监视 ${numFmt.format(count)}",
                        containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f),
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
                info.visitingWatchersCount?.let { count ->
                    SpecialTonalBadge(text = "近期访问 ${numFmt.format(count)}")
                }
                SpecialTonalBadge(
                    text = "链入 ${info.linksHereCount}${if (info.hasMoreLinksHere) "+" else ""}"
                )
                SpecialTonalBadge(
                    text = "链出 ${info.outgoingLinksCount}${if (info.hasMoreOutgoingLinks) "+" else ""}"
                )
                SpecialTonalBadge(
                    text = "模板 ${info.templatesCount}${if (info.hasMoreTemplates) "+" else ""}"
                )
                if (info.redirectCount > 0) {
                    SpecialTonalBadge(
                        text = "重定向 ${info.redirectCount}${if (info.hasMoreRedirects) "+" else ""}"
                    )
                }
                if (info.transcludedInCount > 0) {
                    SpecialTonalBadge(
                        text = "嵌入 ${info.transcludedInCount}${if (info.hasMoreTranscludedIn) "+" else ""}"
                    )
                }
            }
        }

        // Restrained quick tool pivot row
        WikiSegmentedItemContainer(
            index = 2,
            count = totalSegments,
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ) {
            FlowRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                AssistChip(
                    onClick = { onOpenArticle("特殊:链入页面/${info.title}") },
                    shape = CircleShape,
                    leadingIcon = { Icon(Icons.Rounded.Link, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    label = { Text("链入页面") }
                )
                AssistChip(
                    onClick = { onOpenArticle("特殊:链出更改/${info.title}") },
                    shape = CircleShape,
                    leadingIcon = { Icon(Icons.Rounded.SwapHoriz, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    label = { Text("链出更改") }
                )
                AssistChip(
                    onClick = { onOpenArticle("特殊:引用此页面/${info.title}") },
                    shape = CircleShape,
                    leadingIcon = { Icon(Icons.Rounded.FormatQuote, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    label = { Text("引用此页面") }
                )
            }
        }

        // Categories
        if (hasCategories) {
            WikiSegmentedItemContainer(
                index = 3,
                count = totalSegments,
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 13.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "分类（${info.categories.size}）",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        info.categories.forEach { catTitle ->
                            val shortName = catTitle.removePrefix("分类:").removePrefix("Category:").trim()
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .clickable { onOpenArticle(catTitle) }
                            ) {
                                Text(
                                    text = shortName,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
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
private fun PageInfoTechnicalCard(
    info: PageInfoData,
    showRawProps: Boolean,
    onToggleRawProps: () -> Unit
) {
    val techRows = buildList {
        add("索引" to info.indexingPolicyLabel)
        add("目录" to if (info.isNoToc) "已隐藏" else "默认")
        info.defaultSort?.let { add("排序键" to it) }
        add("语义数据" to if (info.smwSemanticActive) "已启用" else "未启用")
        if (info.tableMappingSchemes.isNotEmpty()) {
            add("映射表" to "${info.tableMappingSchemes.size} 套")
        }
        if (info.touchedAtIso.isNotBlank()) {
            add("缓存更新" to WikiRevisionFormatters.formatCstFullDateTime(info.touchedAtIso))
        }
    }

    val totalSegments = techRows.size + if (info.extraPageProps.isNotEmpty()) 1 else 0
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)
    ) {
        techRows.forEachIndexed { idx, (label, value) ->
            WikiSegmentedItemContainer(
                index = idx,
                count = totalSegments,
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(0.4f)
                    )
                    Text(
                        text = value,
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(0.6f)
                    )
                }
            }
        }

        if (info.extraPageProps.isNotEmpty()) {
            WikiSegmentedItemContainer(
                index = techRows.size,
                count = totalSegments,
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(onClick = onToggleRawProps)
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "其他属性（${info.extraPageProps.size}）",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Icon(
                            imageVector = if (showRawProps) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    AnimatedVisibility(visible = showRawProps) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 16.dp, end = 16.dp, bottom = 14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                            info.extraPageProps.forEach { (k, v) ->
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = k,
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontFamily = ThbCodeFontFamily,
                                            fontWeight = FontWeight.Bold
                                        ),
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Text(
                                        text = v.ifBlank { "（空标记）" },
                                        style = MaterialTheme.typography.bodySmall.copy(
                                            fontFamily = ThbCodeFontFamily,
                                            lineHeight = 16.sp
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
    }
}

@Composable
private fun UserChipPill(
    username: String,
    onClick: () -> Unit
) {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier
            .clip(CircleShape)
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.Person,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(14.dp)
            )
            Text(
                text = username,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
