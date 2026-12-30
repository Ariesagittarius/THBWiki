package cc.thbwiki.reader.ui.screens.article

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.material.icons.automirrored.rounded.CompareArrows
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.AddComment
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Badge
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.Brush
import androidx.compose.material.icons.rounded.CalendarToday
import androidx.compose.material.icons.rounded.Casino
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.ConfirmationNumber
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.Event
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Face
import androidx.compose.material.icons.rounded.Festival
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.LocalOffer
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Numbers
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.ShoppingBag
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.Storefront
import androidx.compose.material.icons.rounded.Straighten
import androidx.compose.material.icons.rounded.Tag
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import cc.thbwiki.reader.data.model.ArticleRevisionSnapshot
import cc.thbwiki.reader.data.model.SmwProperty
import cc.thbwiki.reader.data.model.UserProfileFormatters
import cc.thbwiki.reader.data.model.WikiRevisionFormatters
import cc.thbwiki.reader.data.model.WikiTalkPair
import cc.thbwiki.reader.ui.components.ExpressiveExternalLinkChipGroup
import cc.thbwiki.reader.ui.components.ExternalLinkExtractor
import cc.thbwiki.reader.ui.theme.LocalThbDarkTheme
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
internal fun ArticleLoadErrorCard(
    errorMsg: String?,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier
) {
    val parts = (errorMsg ?: "加载失败").split("\n")
    val errTitle = parts.getOrNull(0).orEmpty().ifBlank { "词条加载失败" }
    val errReason = parts.getOrNull(1).orEmpty()
    val errHint = parts.getOrNull(2).orEmpty()
    Surface(
        modifier = modifier
            .padding(horizontal = 24.dp)
            .fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.42f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.28f))
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 22.dp, vertical = 22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = errTitle,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.error
            )
            if (errReason.isNotBlank()) {
                Text(
                    text = errReason,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center
                )
            }
            if (errHint.isNotBlank()) {
                Text(
                    text = errHint,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            }
            Spacer(Modifier.height(6.dp))
            FilledTonalButton(onClick = onRetry) {
                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("重新加载词条")
            }
        }
    }
}

@Composable
internal fun ArticleSandboxEditGuideBanner(
    hasEditableSections: Boolean,
    onEditFullPage: () -> Unit,
    onChooseSection: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f),
        border = BorderStroke(
            0.8.dp,
            MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)
        ),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(MaterialShapes.SoftBurst.toShape())
                        .background(MaterialTheme.colorScheme.primary),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.EditNote,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(21.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "沙盒",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.ExtraBold),
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    Text(
                        text = "可自由编辑、预览与直接提交",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                    )
                }
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(
                    onClick = onEditFullPage,
                    shape = CircleShape,
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.EditNote,
                        contentDescription = null,
                        modifier = Modifier.size(17.dp)
                    )
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = "编辑整页",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
                    )
                }
                if (hasEditableSections) {
                    FilledTonalButton(
                        onClick = onChooseSection,
                        shape = CircleShape,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                    ) {
                        Text(
                            text = "按小节编辑",
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun ArticleOfflineSnapshotBanner(
    savedAtMs: Long?,
    onRefreshOnline: () -> Unit,
    modifier: Modifier = Modifier,
    isStale: Boolean = false
) {
    val savedTimeLabel = remember(savedAtMs) {
        if (savedAtMs != null && savedAtMs > 0L) {
            SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date(savedAtMs))
        } else {
            null
        }
    }
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = if (isStale) {
            MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.72f)
        } else {
            MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.72f)
        },
        border = BorderStroke(
            0.75.dp,
            if (isStale) {
                MaterialTheme.colorScheme.tertiary.copy(alpha = 0.28f)
            } else {
                MaterialTheme.colorScheme.secondary.copy(alpha = 0.24f)
            }
        ),
        modifier = modifier.fillMaxWidth()
    ) {
        val contentColor = if (isStale) {
            MaterialTheme.colorScheme.onTertiaryContainer
        } else {
            MaterialTheme.colorScheme.onSecondaryContainer
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.CloudOff,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(20.dp)
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = if (isStale) "离线快照 · 远端有更新" else "离线快照",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                    color = contentColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = when {
                        isStale && savedTimeLabel != null -> "保存于 $savedTimeLabel · 远端已有新修订，可联网同步"
                        isStale -> "远端已有新修订 · 点击右侧按钮联网更新"
                        savedTimeLabel != null -> "保存于 $savedTimeLabel · 当前浏览本地缓存"
                        else -> "当前浏览本地离线缓存"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = contentColor.copy(alpha = 0.85f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Surface(
                onClick = onRefreshOnline,
                shape = CircleShape,
                color = if (isStale) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.secondary
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    val actionTint = if (isStale) MaterialTheme.colorScheme.onTertiary else MaterialTheme.colorScheme.onSecondary
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = null,
                        tint = actionTint,
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        text = if (isStale) "联网更新" else "联机刷新",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = actionTint
                    )
                }
            }
        }
    }
}

@Composable
internal fun ArticleRandomDrawBanner(
    categoryName: String,
    onRedraw: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.72f),
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.Casino,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onTertiaryContainer,
                modifier = Modifier.size(20.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (categoryName.isNotBlank()) "随机抽取 · $categoryName" else "随机词条",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Surface(
                onClick = onRedraw,
                shape = CircleShape,
                color = MaterialTheme.colorScheme.tertiary
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onTertiary,
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        text = "再抽一次",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onTertiary
                    )
                }
            }
        }
    }
}

@Composable
internal fun ArticleFactInfoList(
    properties: List<SmwProperty>,
    onExternalLinkClick: (String) -> Unit,
    onWikiLinkClick: ((String) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    // Filter out internal/raw SMW noise (e.g., #6## file refs, 0 duration, search keys)
    val cleanedProps = remember(properties) {
        properties.mapNotNull { prop ->
            val k = prop.key.trim()
            if (k.isBlank() ||
                k.startsWith("测试") ||
                k == "搜索键" ||
                k == "有无子对象" ||
                k == "属性分隔符" ||
                k == "属性定义" ||
                k == "重定向标题" ||
                k == "封面图片" ||
                k == "展会LOGO" ||
                k == "事件图标" ||
                k == "事件颜色"
            ) {
                return@mapNotNull null
            }
            val cleanVals = prop.values.map { raw ->
                raw.replace(Regex("#\\d+##.*$"), "").trim()
            }.filter { v ->
                v.isNotBlank() &&
                    !(k.contains("时长") && (v == "0" || v == "00:00" || v == "0:00"))
            }
            if (cleanVals.isEmpty()) null else prop.copy(values = cleanVals)
        }
    }
    if (cleanedProps.isEmpty()) return

    var expanded by rememberSaveable { mutableStateOf(false) }
    val initialProps = remember(cleanedProps) { cleanedProps.take(4) }
    val extraProps = remember(cleanedProps) { if (cleanedProps.size > 4) cleanedProps.drop(4) else emptyList() }
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = spring(
            dampingRatio = 0.78f,
            stiffness = Spring.StiffnessMedium
        ),
        label = "factInfoChevron"
    )

    @Composable
    fun FactInfoRow(prop: SmwProperty) {
        val icon = semanticSmwIconForKey(prop.key)
        val linkExtract = remember(prop.values) {
            ExternalLinkExtractor.extractFromValues(prop.values)
        }
        val joined = remember(prop.values) { prop.values.joinToString(" · ") }
        val useTertiaryIcon = prop.key.contains("日期") ||
            prop.key.contains("时间") ||
            prop.key.contains("时长") ||
            prop.key.contains("数") ||
            prop.key.contains("曲") ||
            prop.key.contains("链接") ||
            prop.key.contains("官网") ||
            linkExtract.hasLinks

        if (linkExtract.hasLinks) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (useTertiaryIcon) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .padding(top = 2.dp)
                        .size(20.dp)
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = prop.key,
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontWeight = FontWeight.Bold
                        ),
                        color = MaterialTheme.colorScheme.secondary
                    )
                    if (linkExtract.remainingText.isNotBlank()) {
                        Text(
                            text = linkExtract.remainingText,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    ExpressiveExternalLinkChipGroup(
                        links = linkExtract.links,
                        onExternalLinkClick = onExternalLinkClick,
                        onWikiLinkClick = onWikiLinkClick
                    )
                }
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (useTertiaryIcon) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = prop.key,
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontWeight = FontWeight.Bold
                        ),
                        color = MaterialTheme.colorScheme.secondary
                    )
                    Text(
                        text = joined,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        initialProps.forEach { prop ->
            FactInfoRow(prop)
        }
        if (extraProps.isNotEmpty()) {
            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically(
                    animationSpec = spring(
                        dampingRatio = 0.84f,
                        stiffness = Spring.StiffnessMediumLow
                    )
                ) + fadeIn(tween(240)),
                exit = shrinkVertically(
                    animationSpec = spring(
                        dampingRatio = 0.88f,
                        stiffness = Spring.StiffnessMedium
                    )
                ) + fadeOut(tween(180))
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    extraProps.forEach { prop ->
                        FactInfoRow(prop)
                    }
                }
            }
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { expanded = !expanded }
                    .padding(vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = if (expanded) "收起信息" else "展开全部 ${cleanedProps.size} 项信息",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
                Icon(
                    imageVector = Icons.Rounded.ExpandMore,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .size(18.dp)
                        .rotate(chevronRotation)
                )
            }
        }
    }
}

/**
 * Comprehensive semantic icon mapper covering all 218 official THBWiki SMW properties.
 */
private fun semanticSmwIconForKey(key: String): ImageVector = when {
    // Web / Shop / Links
    key.contains("通贩") || key.contains("代购") -> Icons.Rounded.ShoppingBag
    key.contains("官网") || key.contains("主页") || key.contains("homepage") -> Icons.Rounded.Language
    key.contains("页面") || key.contains("链接") || key.contains("网址") -> Icons.Rounded.Link
    // Prices
    key.contains("售价") || key.contains("价格") || key.contains("价") -> Icons.Rounded.LocalOffer
    // Duration / Time / Dates / Years
    key.contains("时长") -> Icons.Rounded.Timer
    key.contains("年份") || key.contains("日期") || key.contains("开始") || key.contains("结束") -> Icons.Rounded.CalendarToday
    key.contains("时间") -> Icons.Rounded.Schedule
    // Events / Conventions / Booths / Venues
    key.contains("展会") || key.contains("LIVE") || key.contains("音乐会") -> Icons.Rounded.Festival
    key.contains("摊位") -> Icons.Rounded.Storefront
    key.contains("活动") || key.contains("事件") -> Icons.Rounded.Event
    key.contains("地点") || key.contains("地区") || key.contains("城市") || key.contains("所在地") -> Icons.Rounded.Place
    // Music / Albums / Tracks
    key.contains("专辑名称") || key.contains("专辑碟数") || key.contains("碟号") || key.contains("曲目专辑") || key.contains("光盘") || key.contains("软盘") -> Icons.Rounded.Album
    key.contains("音轨") || key.contains("曲目") -> Icons.AutoMirrored.Rounded.QueueMusic
    key.contains("风格") || key.contains("流派") -> Icons.Rounded.GraphicEq
    key.contains("原曲") || key.contains("作曲") || key.contains("编曲") || key.contains("演奏") || key.contains("MIDI") || key.contains("音乐") -> Icons.Rounded.MusicNote
    key.contains("演唱") || key.contains("翻唱") || key.contains("配音") -> Icons.Rounded.Mic
    key.contains("选材") || key.contains("来源") || key.contains("首发") || key.contains("初发布") || key.contains("初登场") || key.contains("出现作品") -> Icons.Rounded.LibraryMusic
    // Creators / Circles / People / Roles
    key.contains("画师") || key.contains("原画") || key.contains("原型师") -> Icons.Rounded.Brush
    key.contains("作词") || key.contains("剧本") || key.contains("歌词") -> Icons.Rounded.EditNote
    key.contains("社团") || key.contains("制作方") || key.contains("出品方") || key.contains("发售方") || key.contains("主办方") -> Icons.Rounded.Groups
    key.contains("角色") || key.contains("登场人物") -> Icons.Rounded.Face
    key.contains("人物") || key.contains("人员") || key.contains("性别") || key.contains("职位") -> Icons.Rounded.Person
    // Translations / Languages / Names
    key.contains("译名") || key.contains("语言") || key.contains("日文") || key.contains("英文") || key.contains("中文") -> Icons.Rounded.Translate
    key.contains("名称") || key.contains("别名") || key.contains("真名") || key.contains("曾用名") || key.contains("name") -> Icons.Rounded.Badge
    // Games / Software / Platforms
    key.contains("游戏") || key.contains("体验版") || key.contains("PlayDoujin") -> Icons.Rounded.SportsEsports
    key.contains("平台") || key.contains("软件") -> Icons.Rounded.Devices
    // Books / Print / Pages / Dimensions
    key.contains("同人志") || key.contains("单行本") || key.contains("出版社") || key.contains("页数") -> Icons.AutoMirrored.Rounded.MenuBook
    key.contains("尺寸") -> Icons.Rounded.Straighten
    // Video
    key.contains("视频") -> Icons.Rounded.Videocam
    // Numbers / Serials / Catalog IDs / Counts
    key.contains("编号") || key.contains("序号") || key.contains("届数") -> Icons.Rounded.Tag
    key.contains("数") -> Icons.Rounded.Numbers
    // Rating / Age / Status / Fortune / Special
    key.contains("年龄") || key.contains("分级") -> Icons.Rounded.Shield
    key.contains("神签") || key.contains("运势") || key.contains("限定") || key.contains("ZUN") -> Icons.Rounded.AutoAwesome
    key.contains("类型") || key.contains("类别") || key.contains("属性") || key.contains("系列") || key.contains("模型") || key.contains("周边") -> Icons.Rounded.Category
    key.contains("状态") || key.contains("发行") || key.contains("有无") -> Icons.Rounded.ConfirmationNumber
    key.contains("备注") || key.contains("概要") || key.contains("描述") -> Icons.Rounded.EditNote
    // Clean neutral fallback (never a wall of heavy red (i) circles)
    else -> Icons.Rounded.BookmarkBorder
}

/**
 * Restrained MD3E historical snapshot notice banner rendered above the body when `ArticleScreen`
 * previews a specific `oldid` revision via `action=parse&oldid=<revid>`.
 */
@Composable
internal fun ArticleRevisionSnapshotBanner(
    snapshot: ArticleRevisionSnapshot,
    onReturnToLatest: () -> Unit,
    onInspectDiff: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenUserProfile: (username: String, userId: Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val isDark = LocalThbDarkTheme.current
    val cs = MaterialTheme.colorScheme
    val fullTime = remember(snapshot.timestampIso) {
        WikiRevisionFormatters.formatCstFullDateTime(snapshot.timestampIso)
    }
    val parsedComment = remember(snapshot.comment) {
        UserProfileFormatters.parseEditComment(snapshot.comment)
    }
    val signedSizeDiff = remember(snapshot.sizeDiff) {
        snapshot.sizeDiff?.let { d -> if (d > 0) "+$d 字节" else "$d 字节" }
    }

    Surface(
        shape = RoundedCornerShape(24.dp),
        color = cs.tertiaryContainer.copy(alpha = if (isDark) 0.36f else 0.56f),
        border = BorderStroke(0.8.dp, cs.tertiary.copy(alpha = 0.30f)),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(MaterialShapes.Cookie6Sided.toShape())
                        .background(cs.tertiary),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.History,
                        contentDescription = null,
                        tint = cs.onTertiary,
                        modifier = Modifier.size(20.dp)
                    )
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
                            text = "历史快照 · 修订 #${snapshot.revId}",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.ExtraBold),
                            color = cs.onTertiaryContainer,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (signedSizeDiff != null) {
                            Surface(
                                shape = CircleShape,
                                color = cs.surface.copy(alpha = if (isDark) 0.34f else 0.72f)
                            ) {
                                Text(
                                    text = signedSizeDiff,
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = cs.onTertiaryContainer,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        if (snapshot.user.isNotBlank()) {
                            Surface(
                                onClick = { onOpenUserProfile(snapshot.user, snapshot.userId) },
                                shape = CircleShape,
                                color = cs.surface.copy(alpha = if (isDark) 0.34f else 0.78f)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Person,
                                        contentDescription = null,
                                        tint = cs.tertiary,
                                        modifier = Modifier.size(12.dp)
                                    )
                                    Text(
                                        text = snapshot.user,
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = cs.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                        if (fullTime.isNotBlank()) {
                            Text(
                                text = fullTime,
                                style = MaterialTheme.typography.labelSmall,
                                color = cs.onTertiaryContainer.copy(alpha = 0.82f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            val (commentSection, commentBody) = parsedComment
            val summaryLine = buildString {
                if (!commentSection.isNullOrBlank()) {
                    append("/* $commentSection */")
                    if (commentBody.isNotBlank()) append(" ")
                }
                append(commentBody)
            }.trim()
            if (summaryLine.isNotBlank()) {
                Text(
                    text = summaryLine,
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.onTertiaryContainer.copy(alpha = 0.88f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(
                    onClick = onReturnToLatest,
                    shape = CircleShape,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Restore,
                        contentDescription = null,
                        modifier = Modifier.size(17.dp)
                    )
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = "返回最新版本",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                FilledTonalButton(
                    onClick = onInspectDiff,
                    shape = CircleShape,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.CompareArrows,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = "查看此版 Diff",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        maxLines = 1
                    )
                }
                FilledTonalIconButton(
                    onClick = onOpenHistory,
                    modifier = Modifier.size(38.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.History,
                        contentDescription = "切换其他历史版本",
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

/**
 * Calm MD3E empty state for non-existent (`missingtitle`) talk pages, offering a direct native
 * path to initiate the first Flow topic or create a Wikitext talk page without jarring errors.
 */
@Composable
internal fun EmptyTalkPageCard(
    talkTitle: String,
    talkPair: WikiTalkPair?,
    isFlowDefault: Boolean,
    isLoggedIn: Boolean,
    canCreateWikitext: Boolean,
    onStartFlowTopic: () -> Unit,
    onCreateWikitextTalk: () -> Unit,
    onReturnToSubject: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    val subjectLabel = talkPair?.subjectTitle?.ifBlank { talkTitle } ?: talkTitle

    Surface(
        shape = RoundedCornerShape(28.dp),
        color = cs.surfaceContainerLow,
        border = BorderStroke(0.7.dp, cs.outlineVariant.copy(alpha = 0.55f)),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(58.dp)
                    .clip(MaterialShapes.SoftBurst.toShape())
                    .background(cs.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Forum,
                    contentDescription = null,
                    tint = cs.onPrimaryContainer,
                    modifier = Modifier.size(26.dp)
                )
            }

            Text(
                text = "还没有讨论话题",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold),
                color = cs.onSurface,
                textAlign = TextAlign.Center
            )

            Text(
                text = if (isFlowDefault) {
                    "「$subjectLabel」的讨论页尚未开启任何话题。你可以围绕词条内容、资料来源或排版细节发起第一条讨论。"
                } else {
                    "「$talkTitle」尚未创建。你可以创建传统维基语法讨论页，或返回正文继续阅读。"
                },
                style = MaterialTheme.typography.bodyMedium,
                color = cs.onSurfaceVariant,
                textAlign = TextAlign.Center
            )

            Spacer(Modifier.height(2.dp))

            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (isFlowDefault) {
                    Button(
                        onClick = onStartFlowTopic,
                        shape = CircleShape,
                        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 11.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AddComment,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(7.dp))
                        Text(
                            text = if (isLoggedIn) "发起第一个话题" else "登录并参与讨论",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
                        )
                    }
                } else if (canCreateWikitext) {
                    Button(
                        onClick = onCreateWikitextTalk,
                        shape = CircleShape,
                        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 11.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.EditNote,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(7.dp))
                        Text(
                            text = if (isLoggedIn) "创建讨论页" else "登录并创建讨论页",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
                        )
                    }
                }

                if (talkPair != null) {
                    FilledTonalButton(
                        onClick = onReturnToSubject,
                        shape = CircleShape,
                        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 9.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "返回${talkPair.subjectLabel}",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold)
                        )
                    }
                }
            }
        }
    }
}
