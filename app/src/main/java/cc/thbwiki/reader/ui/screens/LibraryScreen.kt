package cc.thbwiki.reader.ui.screens

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import cc.thbwiki.reader.ui.theme.rememberThbAdaptiveMetrics
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DownloadForOffline
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.OfflinePin
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cc.thbwiki.reader.data.local.OfflineArticleMetadata
import cc.thbwiki.reader.data.local.OfflinePinMode
import cc.thbwiki.reader.data.model.WikiNamespace
import cc.thbwiki.reader.data.model.WikiPageSummary
import cc.thbwiki.reader.data.repository.LibraryGateway
import cc.thbwiki.reader.data.repository.OfflineArticleRepository
import cc.thbwiki.reader.ui.components.AuthLoginSheet
import cc.thbwiki.reader.ui.components.TouhouSparkleIcon
import cc.thbwiki.reader.ui.components.WikiPageCard
import cc.thbwiki.reader.ui.viewmodel.LibraryUiEffect
import cc.thbwiki.reader.ui.viewmodel.LibraryViewModel
import cc.thbwiki.reader.ui.viewmodel.gatewayViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun LibraryScreen(
    gateway: LibraryGateway,
    onOpenArticle: (String) -> Unit,
    onOpenWatchlist: () -> Unit = {},
    onOpenNotifications: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val adaptive = rememberThbAdaptiveMetrics()
    val viewModel: LibraryViewModel = gatewayViewModel(gateway) { g, handle ->
        LibraryViewModel(g, handle)
    }
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    LaunchedEffect(viewModel, context) {
        viewModel.effects.collect { effect ->
            when (effect) {
                is LibraryUiEffect.ShowToast -> {
                    Toast.makeText(context, effect.message, Toast.LENGTH_SHORT).show()
                }
                LibraryUiEffect.NavigateToWatchlist -> onOpenWatchlist()
            }
        }
    }

    val isLoggedIn = uiState.isLoggedIn
    val unreadNotificationsCount = uiState.unreadNotificationsCount
    val favorites = uiState.favorites
    val history = uiState.history
    val offlineArticles = uiState.offlineArticles
    val offlineTotalBytes = uiState.offlineTotalBytes
    val tab = uiState.selectedTab
    val showWatchlistLoginSheet = uiState.showWatchlistLoginSheet
    val isBatchCaching = uiState.isBatchCaching
    val batchProgressText = uiState.batchProgressText
    val showClearOfflineDialog = uiState.showClearOfflineDialog

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = adaptive.browseMaxWidth)
                .fillMaxSize()
        ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = adaptive.browseHorizontalPadding, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TouhouSparkleIcon(size = 17.dp)
            Spacer(Modifier.width(8.dp))
            Text(
                text = "书架与足迹",
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.weight(1f)
            )
            if (tab == 1 && history.isNotEmpty()) {
                TextButton(onClick = viewModel::clearHistory) {
                    Icon(Icons.Rounded.DeleteOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("清空")
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = adaptive.browseHorizontalPadding, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            FilterChip(
                selected = tab == 0,
                onClick = { viewModel.selectTab(0) },
                label = { Text("收藏夹 (${favorites.size})") },
                leadingIcon = { Icon(Icons.Rounded.BookmarkBorder, contentDescription = null, modifier = Modifier.size(16.dp)) }
            )
            FilterChip(
                selected = tab == 1,
                onClick = { viewModel.selectTab(1) },
                label = { Text("阅读历史 (${history.size})") },
                leadingIcon = { Icon(Icons.Rounded.History, contentDescription = null, modifier = Modifier.size(16.dp)) }
            )
            FilterChip(
                selected = tab == 2,
                onClick = { viewModel.selectTab(2) },
                label = { Text("离线 (${offlineArticles.size})") },
                leadingIcon = { Icon(Icons.Rounded.OfflinePin, contentDescription = null, modifier = Modifier.size(16.dp)) }
            )
        }

        // Native account Notifications entry banner
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = adaptive.browseHorizontalPadding, vertical = 4.dp)
                .clip(RoundedCornerShape(20.dp))
                .clickable(onClick = onOpenNotifications)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.tertiaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Notifications,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onTertiaryContainer,
                        modifier = Modifier.size(19.dp)
                    )
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = "通知",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = when {
                            !isLoggedIn -> "登录 THBWiki 账号后查看站点提醒与消息"
                            unreadNotificationsCount > 0 -> "$unreadNotificationsCount 条未读提醒与消息"
                            else -> "查看成就、提及、讨论回复与编辑感谢"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (isLoggedIn && unreadNotificationsCount > 0) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primary
                    ) {
                        Text(
                            text = if (unreadNotificationsCount > 99) "99+" else unreadNotificationsCount.toString(),
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                        )
                    }
                }
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        // Native account Watchlist entry banner (prompts login when signed out)
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = adaptive.browseHorizontalPadding, vertical = 6.dp)
                .clip(RoundedCornerShape(20.dp))
                .clickable(onClick = viewModel::onWatchlistBannerClick)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Visibility,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(19.dp)
                    )
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = "监视列表",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = if (isLoggedIn) {
                            "查看监视词条的近期变动与管理列表"
                        } else {
                            "登录 THBWiki 账号后同步监视列表"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        if (tab == 2) {
            OfflineLibrarySection(
                offlineArticles = offlineArticles,
                offlineTotalBytes = offlineTotalBytes,
                favoritesCount = favorites.size,
                isBatchCaching = isBatchCaching,
                batchProgressText = batchProgressText,
                horizontalPadding = adaptive.browseHorizontalPadding,
                bottomClearance = adaptive.bottomChromeClearance,
                isMediumOrWider = adaptive.isMediumOrWider,
                onOpenArticle = onOpenArticle,
                onDeleteOffline = viewModel::deleteOfflineArticle,
                onCacheFavorites = viewModel::syncFavoritesIncremental,
                onSyncOutdated = viewModel::syncOutdatedOfflineArticles,
                onRequestClearAll = viewModel::requestClearAllOffline
            )
        } else {
            val itemsList = if (tab == 0) {
                favorites.map {
                    WikiPageSummary(
                        title = it.title,
                        displayTitle = it.displayTitle,
                        namespace = it.namespace,
                        description = it.description,
                        thumbnailUrl = it.thumbnailUrl
                    )
                }
            } else {
                history.map {
                    WikiPageSummary(
                        title = it.title,
                        displayTitle = it.displayTitle,
                        namespace = it.namespace,
                        description = it.description,
                        thumbnailUrl = it.thumbnailUrl
                    )
                }
            }

            if (itemsList.isEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 80.dp, start = 32.dp, end = 32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    TouhouSparkleIcon(size = 28.dp)
                    Spacer(Modifier.height(14.dp))
                    Text(
                        text = if (tab == 0) "暂无收藏" else "暂无阅读记录",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = if (tab == 0) "收藏的词条将显示在这里" else "浏览过的词条将显示在这里",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else if (adaptive.isMediumOrWider) {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 320.dp),
                    contentPadding = PaddingValues(
                        start = adaptive.browseHorizontalPadding,
                        end = adaptive.browseHorizontalPadding,
                        top = 12.dp,
                        bottom = adaptive.bottomChromeClearance
                    ),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    gridItems(itemsList, key = { it.title }) { page ->
                        WikiPageCard(
                            page = page,
                            onClick = { onOpenArticle(page.title) }
                        )
                    }
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 12.dp, bottom = adaptive.bottomChromeClearance),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(itemsList, key = { it.title }) { page ->
                        WikiPageCard(
                            page = page,
                            onClick = { onOpenArticle(page.title) }
                        )
                    }
                }
            }
        }
        }
    }

    if (showClearOfflineDialog) {
        AlertDialog(
            onDismissRequest = viewModel::dismissClearAllOffline,
            title = { Text("清理离线缓存") },
            text = {
                Text(
                    "确定移除全部 ${offlineArticles.size} 篇离线词条快照（共 ${OfflineArticleRepository.formatByteSize(offlineTotalBytes)}）吗？收藏夹与阅读历史不受影响。"
                )
            },
            confirmButton = {
                TextButton(onClick = viewModel::confirmClearAllOffline) {
                    Text("清理", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = viewModel::dismissClearAllOffline) {
                    Text("取消")
                }
            }
        )
    }

    if (showWatchlistLoginSheet) {
        AuthLoginSheet(
            authRepository = viewModel.authRepository,
            contextHint = "登录后即可查看与管理你的 THBWiki 监视列表",
            onDismiss = viewModel::dismissWatchlistLoginSheet,
            onLoginSuccess = { user -> viewModel.onLoginSuccess(user.username) }
        )
    }
}

@Composable
private fun OfflineLibrarySection(
    offlineArticles: List<OfflineArticleMetadata>,
    offlineTotalBytes: Long,
    favoritesCount: Int,
    isBatchCaching: Boolean,
    batchProgressText: String?,
    horizontalPadding: androidx.compose.ui.unit.Dp,
    bottomClearance: androidx.compose.ui.unit.Dp,
    isMediumOrWider: Boolean,
    onOpenArticle: (String) -> Unit,
    onDeleteOffline: (String) -> Unit,
    onCacheFavorites: () -> Unit,
    onSyncOutdated: () -> Unit,
    onRequestClearAll: () -> Unit
) {
    Column(modifier = Modifier.fillMaxSize()) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = horizontalPadding, vertical = 6.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "本地离线空间",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = if (offlineArticles.isEmpty()) {
                                "暂无离线词条"
                            } else {
                                "${offlineArticles.size} 篇快照 · 占用 ${OfflineArticleRepository.formatByteSize(offlineTotalBytes)}"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (favoritesCount > 0) {
                            FilledTonalButton(
                                onClick = onCacheFavorites,
                                enabled = !isBatchCaching,
                                shape = CircleShape,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.DownloadForOffline,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    text = if (isBatchCaching) "同步中" else "增量离线收藏",
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold)
                                )
                            }
                        }
                        if (offlineArticles.isNotEmpty()) {
                            IconButton(
                                onClick = onSyncOutdated,
                                enabled = !isBatchCaching
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = "检查并增量更新离线词条",
                                    modifier = Modifier.size(19.dp)
                                )
                            }
                            TextButton(
                                onClick = onRequestClearAll,
                                enabled = !isBatchCaching
                            ) {
                                Text("清理")
                            }
                        }
                    }
                }
                if (isBatchCaching) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    if (!batchProgressText.isNullOrBlank()) {
                        Text(
                            text = batchProgressText,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        if (offlineArticles.isEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 64.dp, start = 32.dp, end = 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                TouhouSparkleIcon(size = 28.dp)
                Spacer(Modifier.height(14.dp))
                Text(
                    text = "暂无离线词条",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "离线保存的词条将显示在这里",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else if (isMediumOrWider) {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 320.dp),
                contentPadding = PaddingValues(
                    start = horizontalPadding,
                    end = horizontalPadding,
                    top = 8.dp,
                    bottom = bottomClearance
                ),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                gridItems(offlineArticles, key = { it.title }) { item ->
                    OfflineArticleItemCard(
                        item = item,
                        onOpen = { onOpenArticle(item.title) },
                        onDelete = { onDeleteOffline(item.title) }
                    )
                }
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(
                    start = horizontalPadding,
                    end = horizontalPadding,
                    top = 8.dp,
                    bottom = bottomClearance
                ),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(offlineArticles, key = { it.title }) { item ->
                    OfflineArticleItemCard(
                        item = item,
                        onOpen = { onOpenArticle(item.title) },
                        onDelete = { onDeleteOffline(item.title) }
                    )
                }
            }
        }
    }
}

@Composable
private fun OfflineArticleItemCard(
    item: OfflineArticleMetadata,
    onOpen: () -> Unit,
    onDelete: () -> Unit
) {
    val savedDateLabel = remember(item.savedAt) {
        SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).format(Date(item.savedAt))
    }
    val nsLabel = remember(item.namespace) {
        WikiNamespace.fromId(item.namespace).label
    }
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(0.7.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onOpen)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.secondaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.OfflinePin,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.size(18.dp)
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = item.displayTitle.ifBlank { item.title },
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val pinLabel = if (item.pinMode == OfflinePinMode.FAVORITE_AUTO) "收藏同步" else "手动离线"
                Text(
                    text = "$nsLabel · $pinLabel · $savedDateLabel · ${OfflineArticleRepository.formatByteSize(item.compressedBytes)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(onClick = onDelete) {
                Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = "移除离线快照",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(19.dp)
                )
            }
        }
    }
}
