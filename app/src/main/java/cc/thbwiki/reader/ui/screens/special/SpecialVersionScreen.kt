package cc.thbwiki.reader.ui.screens.special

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
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Brush
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cc.thbwiki.reader.data.network.NetworkErrorFormatter
import cc.thbwiki.reader.data.repository.WikiRepository
import cc.thbwiki.reader.data.special.SiteExtensionInfo
import cc.thbwiki.reader.data.special.SiteLibraryInfo
import cc.thbwiki.reader.data.special.SiteSkinInfo
import cc.thbwiki.reader.data.special.SiteVersionData
import cc.thbwiki.reader.data.special.SpecialSiteInfoRepository
import cc.thbwiki.reader.ui.components.ExpressiveLoadingView
import cc.thbwiki.reader.ui.components.WikiSegmentedItemContainer
import cc.thbwiki.reader.ui.navigation.ExternalBrowserLauncher
import cc.thbwiki.reader.ui.theme.LocalThbReduceMotion
import cc.thbwiki.reader.ui.theme.ThbCodeFontFamily

private sealed interface VersionUiState {
    data object Loading : VersionUiState
    data class Loaded(val data: SiteVersionData) : VersionUiState
    data class Error(val message: String) : VersionUiState
}

private const val FILTER_ALL = "__all__"
private const val FILTER_LIBRARIES = "__libraries__"

/**
 * Pure-native MD3E technical archive screen for `特殊:版本` (`Special:Version`).
 *
 * Displays THBWiki's real MediaWiki core version, runtime environment grid (PHP, MariaDB/MySQL,
 * Lua/Scribunto, Semantic MediaWiki, Collation, Upload limits), installed skins (`Unicorn`,
 * `Vampire`), categorized extensions enriched with localized Chinese descriptions, and Composer
 * libraries with instant search filtering and safe external link handoff.
 */
@Composable
fun SpecialVersionScreen(
    repository: WikiRepository,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val reduceMotion = LocalThbReduceMotion.current

    var refreshNonce by remember { mutableIntStateOf(0) }
    var state by remember { mutableStateOf<VersionUiState>(VersionUiState.Loading) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var selectedCategory by rememberSaveable { mutableStateOf(FILTER_ALL) }

    LaunchedEffect(refreshNonce) {
        state = VersionUiState.Loading
        runCatching {
            repository.specialSiteInfo.fetchVersion(forceRefresh = refreshNonce > 0)
        }.onSuccess { version ->
            state = VersionUiState.Loaded(version)
        }.onFailure { err ->
            state = VersionUiState.Error(
                NetworkErrorFormatter.format(err, "站点版本信息").toCompactMessage()
            )
        }
    }

    val loaded = (state as? VersionUiState.Loaded)?.data
    val subtitleText = if (loaded != null) {
        "${loaded.generator.ifBlank { "MediaWiki" }} · ${loaded.extensions.size} 个扩展 · ${loaded.libraries.size} 个依赖库"
    } else {
        "THBWiki 核心软件、运行环境、皮肤与扩展清单"
    }

    SpecialPageScaffold(
        title = "站点版本",
        subtitle = subtitleText,
        onBack = onBack,
        modifier = modifier,
        actions = {
            IconButton(
                onClick = { refreshNonce++ },
                enabled = state !is VersionUiState.Loading
            ) {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = "刷新版本信息"
                )
            }
        }
    ) { _, adaptive ->
        val hPad = adaptive.browseHorizontalPadding

        AnimatedContent(
            targetState = state::class.simpleName.orEmpty(),
            transitionSpec = {
                if (reduceMotion) fadeIn(snap()) togetherWith fadeOut(snap())
                else fadeIn() togetherWith fadeOut()
            },
            label = "versionPhase",
            modifier = Modifier.fillMaxSize()
        ) { _ ->
            when (val current = state) {
                VersionUiState.Loading -> {
                    ExpressiveLoadingView(
                        message = "正在读取 MediaWiki 核心与扩展清单…",
                        modifier = Modifier.fillMaxSize()
                    )
                }

                is VersionUiState.Error -> {
                    SpecialErrorStateCard(
                        message = current.message,
                        onRetry = { refreshNonce++ },
                        modifier = Modifier.padding(horizontal = hPad)
                    )
                }

                is VersionUiState.Loaded -> {
                    val data = current.data
                    val q = searchQuery.trim().lowercase()

                    val extensionCategoryChips = remember(data.extensions) {
                        data.extensions
                            .groupBy { it.typeKey }
                            .entries
                            .sortedBy { entry ->
                                val idx = SpecialSiteInfoRepository.EXTENSION_TYPE_ORDER.indexOf(entry.key)
                                if (idx >= 0) idx else SpecialSiteInfoRepository.EXTENSION_TYPE_ORDER.size
                            }
                            .map { (typeKey, list) ->
                                Triple(typeKey, SpecialSiteInfoRepository.localizeExtensionType(typeKey), list.size)
                            }
                    }

                    val filteredExtensions = remember(data.extensions, selectedCategory, q) {
                        if (selectedCategory == FILTER_LIBRARIES) {
                            emptyList()
                        } else {
                            data.extensions.filter { ext ->
                                val catOk = selectedCategory == FILTER_ALL || ext.typeKey == selectedCategory
                                val queryOk = q.isEmpty() ||
                                    ext.name.lowercase().contains(q) ||
                                    ext.author.lowercase().contains(q) ||
                                    ext.description.lowercase().contains(q) ||
                                    ext.typeLabel.lowercase().contains(q) ||
                                    ext.licenseName.lowercase().contains(q)
                                catOk && queryOk
                            }
                        }
                    }

                    val groupedExtensions = remember(filteredExtensions) {
                        filteredExtensions.groupBy { it.typeLabel }
                    }

                    val filteredLibraries = remember(data.libraries, selectedCategory, q) {
                        if (selectedCategory == FILTER_LIBRARIES || (q.isNotEmpty() && selectedCategory == FILTER_ALL)) {
                            data.libraries.filter { lib ->
                                q.isEmpty() ||
                                    lib.name.lowercase().contains(q) ||
                                    lib.version.lowercase().contains(q)
                            }
                        } else {
                            emptyList()
                        }
                    }

                    val envItems = remember(data) {
                        buildList {
                            add(
                                EnvInfoTile(
                                    label = "PHP 运行时",
                                    value = data.phpVersion.ifBlank { "未知" },
                                    caption = data.phpSapi.ifBlank { "SAPI" },
                                    icon = Icons.Rounded.Code
                                )
                            )
                            add(
                                EnvInfoTile(
                                    label = "数据库引擎",
                                    value = data.dbType.uppercase().ifBlank { "SQL" },
                                    caption = data.dbVersion.ifBlank { "未知版本" },
                                    icon = Icons.Rounded.Storage
                                )
                            )
                            add(
                                EnvInfoTile(
                                    label = "脚本与语义引擎",
                                    value = buildString {
                                        if (data.hasLuaScribunto) append("Lua (Scribunto)")
                                        data.semanticMediaWikiVersion?.let { smw ->
                                            if (isNotEmpty()) append(" · ")
                                            append("SMW $smw")
                                        }
                                        if (isEmpty()) append("标准解析器")
                                    },
                                    caption = data.categoryCollation.ifBlank { "默认排序规则" },
                                    icon = Icons.Rounded.Memory
                                )
                            )
                            add(
                                EnvInfoTile(
                                    label = "站点配额与时区",
                                    value = data.timezone.ifBlank { "Asia/Shanghai" },
                                    caption = buildString {
                                        if (data.maxUploadBytes > 0L) append("上传上限 ${formatByteSize(data.maxUploadBytes)}")
                                        if (data.maxArticleBytes > 0L) {
                                            if (isNotEmpty()) append(" · ")
                                            append("词条上限 ${formatByteSize(data.maxArticleBytes)}")
                                        }
                                    }.ifBlank { "语言 ${data.language}" },
                                    icon = Icons.Rounded.Language
                                )
                            )
                        }
                    }
                    val envCols = if (adaptive.isMediumOrWider) 2 else 1
                    val envRows = remember(envItems, envCols) { envItems.chunked(envCols) }

                    LazyColumn(
                        modifier = Modifier
                            .fillMaxSize()
                            .navigationBarsPadding(),
                        contentPadding = PaddingValues(
                            start = hPad,
                            end = hPad,
                            top = 8.dp,
                            bottom = 32.dp
                        ),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        // 1. Hero MediaWiki core card
                        item(key = "ver_hero") {
                            VersionHeroCard(data = data)
                        }

                        // 2. Runtime Environment Grid
                        item(key = "ver_env_hdr") {
                            VersionSectionLabel("运行环境")
                        }
                        itemsIndexed(
                            items = envRows,
                            key = { idx, _ -> "ver_env_row_$idx" }
                        ) { _, rowTiles ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                rowTiles.forEach { tile ->
                                    EnvInfoCard(tile = tile, modifier = Modifier.weight(1f))
                                }
                                repeat(envCols - rowTiles.size) {
                                    Spacer(Modifier.weight(1f))
                                }
                            }
                        }

                        // 3. Installed Skins
                        val visibleSkins = data.skins.filterNot { it.isUnusable }
                        if (visibleSkins.isNotEmpty()) {
                            item(key = "ver_skins_hdr") {
                                VersionSectionLabel("已安装皮肤（${visibleSkins.size}）")
                            }
                            item(key = "ver_skins_card") {
                                InstalledSkinsCard(skins = visibleSkins)
                            }
                        }

                        // 4. Extensions & Libraries search + category filter chips
                        item(key = "ver_ext_hdr") {
                            VersionSectionLabel("扩展插件与依赖库")
                        }
                        item(key = "ver_ext_search") {
                            SpecialSearchInputBar(
                                value = searchQuery,
                                onValueChange = { searchQuery = it },
                                placeholder = "搜索扩展名、作者、协议、描述或依赖库…",
                                leadingIcon = Icons.Rounded.Search,
                                onSubmit = {}
                            )
                        }
                        item(key = "ver_ext_chips") {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                VersionCategoryChip(
                                    label = "全部扩展 (${data.extensions.size})",
                                    selected = selectedCategory == FILTER_ALL
                                ) { selectedCategory = FILTER_ALL }

                                extensionCategoryChips.forEach { (key, label, count) ->
                                    VersionCategoryChip(
                                        label = "$label ($count)",
                                        selected = selectedCategory == key
                                    ) { selectedCategory = key }
                                }

                                if (data.libraries.isNotEmpty()) {
                                    VersionCategoryChip(
                                        label = "Composer 依赖库 (${data.libraries.size})",
                                        selected = selectedCategory == FILTER_LIBRARIES
                                    ) { selectedCategory = FILTER_LIBRARIES }
                                }
                            }
                        }

                        // 5. Grouped extensions list
                        if (selectedCategory != FILTER_LIBRARIES) {
                            if (groupedExtensions.isEmpty() && filteredLibraries.isEmpty()) {
                                item(key = "ver_ext_empty") {
                                    SpecialEmptyStateCard(
                                        icon = Icons.Rounded.Extension,
                                        title = "未找到匹配的扩展",
                                        description = "尝试更换关键词，或切换回「全部扩展」浏览。",
                                        actionLabel = "清空搜索",
                                        onAction = {
                                            searchQuery = ""
                                            selectedCategory = FILTER_ALL
                                        }
                                    )
                                }
                            } else {
                                groupedExtensions.forEach { (groupLabel, extList) ->
                                    item(key = "ver_grp_$groupLabel") {
                                        Text(
                                            text = "$groupLabel（${extList.size}）",
                                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.padding(start = 4.dp, top = 6.dp)
                                        )
                                    }
                                    itemsIndexed(
                                        items = extList,
                                        key = { idx, ext -> "ext_${ext.typeKey}_${ext.name}_$idx" }
                                    ) { idx, ext ->
                                        ExtensionRowCard(
                                            ext = ext,
                                            index = idx,
                                            count = extList.size,
                                            onOpenUrl = { url ->
                                                ExternalBrowserLauncher.openInExternalBrowser(context, url)
                                            }
                                        )
                                    }
                                }
                            }
                        }

                        // 6. Composer Libraries
                        if (filteredLibraries.isNotEmpty()) {
                            item(key = "ver_lib_hdr") {
                                Text(
                                    text = "已安装 Composer 依赖库（${filteredLibraries.size}）",
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(start = 4.dp, top = 6.dp)
                                )
                            }
                            itemsIndexed(
                                items = filteredLibraries,
                                key = { idx, lib -> "lib_${lib.name}_$idx" }
                            ) { idx, lib ->
                                LibraryRowCard(
                                    lib = lib,
                                    index = idx,
                                    count = filteredLibraries.size
                                )
                            }
                        } else if (selectedCategory == FILTER_LIBRARIES) {
                            item(key = "ver_lib_empty") {
                                SpecialEmptyStateCard(
                                    icon = Icons.Rounded.Code,
                                    title = "未找到匹配的依赖库",
                                    description = "没有名称或版本包含「$searchQuery」的 Composer 依赖库。",
                                    actionLabel = "清空搜索",
                                    onAction = { searchQuery = "" }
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
private fun VersionSectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 4.dp, top = 4.dp)
    )
}

@Composable
private fun VersionCategoryChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        shape = CircleShape,
        label = { Text(label) },
        leadingIcon = if (selected) {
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun VersionHeroCard(data: SiteVersionData) {
    Surface(
        shape = RoundedCornerShape(30.dp),
        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.72f),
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
                    shape = MaterialShapes.Cookie9Sided.toShape(),
                    color = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.size(46.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Dns,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSecondary,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = data.siteName,
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.85f)
                    )
                    Text(
                        text = data.generator.ifBlank { "MediaWiki" },
                        style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Black),
                        color = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(7.dp),
                verticalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                if (data.gitBranch.isNotBlank()) {
                    SpecialTonalBadge(
                        text = "分支 ${data.gitBranch}",
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.82f),
                        contentColor = MaterialTheme.colorScheme.onSurface
                    )
                }
                if (data.shortGitHash.isNotBlank()) {
                    SpecialTonalBadge(
                        text = "git ${data.shortGitHash}",
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.82f),
                        contentColor = MaterialTheme.colorScheme.onSurface
                    )
                }
                if (data.wikiId.isNotBlank()) {
                    SpecialTonalBadge(
                        text = data.wikiId,
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.82f),
                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (data.serverUrl.isNotBlank()) {
                    SpecialTonalBadge(
                        text = data.serverUrl.removePrefix("https://").removePrefix("http://"),
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
            }
        }
    }
}

private data class EnvInfoTile(
    val label: String,
    val value: String,
    val caption: String,
    val icon: ImageVector
)

@Composable
private fun EnvInfoCard(
    tile: EnvInfoTile,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.size(38.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = tile.icon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(19.dp)
                    )
                }
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = tile.label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = tile.value,
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontWeight = FontWeight.Bold,
                        fontFamily = ThbCodeFontFamily
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (tile.caption.isNotBlank()) {
                    Text(
                        text = tile.caption,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun InstalledSkinsCard(skins: List<SiteSkinInfo>) {
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        FlowRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            skins.forEach { skin ->
                Surface(
                    shape = CircleShape,
                    color = if (skin.isDefault) MaterialTheme.colorScheme.primaryContainer
                    else MaterialTheme.colorScheme.surfaceContainerHigh
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Brush,
                            contentDescription = null,
                            tint = if (skin.isDefault) MaterialTheme.colorScheme.onPrimaryContainer
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = if (skin.isDefault) "${skin.name} · 默认皮肤" else skin.name,
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            color = if (skin.isDefault) MaterialTheme.colorScheme.onPrimaryContainer
                            else MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ExtensionRowCard(
    ext: SiteExtensionInfo,
    index: Int,
    count: Int,
    onOpenUrl: (String) -> Unit
) {
    val hasValidUrl = ext.url.startsWith("http://", ignoreCase = true) ||
        ext.url.startsWith("https://", ignoreCase = true)

    WikiSegmentedItemContainer(
        index = index,
        count = count,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(enabled = hasValidUrl) { onOpenUrl(ext.url) }
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = ext.name,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (ext.version.isNotBlank()) {
                    SpecialTonalBadge(
                        text = ext.version,
                        containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.78f),
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
                if (hasValidUrl) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                        contentDescription = "打开扩展主页",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            if (ext.description.isNotBlank()) {
                Text(
                    text = ext.description,
                    style = MaterialTheme.typography.bodySmall.copy(lineHeight = 18.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                if (ext.licenseName.isNotBlank()) {
                    SpecialTonalBadge(
                        text = ext.licenseName,
                        containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.72f),
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                }
                if (ext.author.isNotBlank()) {
                    Text(
                        text = "作者：${ext.author}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun LibraryRowCard(
    lib: SiteLibraryInfo,
    index: Int,
    count: Int
) {
    WikiSegmentedItemContainer(
        index = index,
        count = count,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.Info,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = lib.name,
                style = MaterialTheme.typography.bodySmall.copy(
                    fontWeight = FontWeight.SemiBold,
                    fontFamily = ThbCodeFontFamily
                ),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (lib.version.isNotBlank()) {
                SpecialTonalBadge(
                    text = lib.version,
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
