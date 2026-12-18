package cc.thbwiki.reader.ui.screens

import androidx.compose.foundation.background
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
import cc.thbwiki.reader.ui.theme.rememberThbAdaptiveMetrics
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.History
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import cc.thbwiki.reader.data.model.WikiPageSummary
import cc.thbwiki.reader.data.repository.WikiRepository
import cc.thbwiki.reader.ui.components.TouhouSparkleIcon
import cc.thbwiki.reader.ui.components.WikiPageCard
import kotlinx.coroutines.launch

@Composable
fun LibraryScreen(
    repository: WikiRepository,
    onOpenArticle: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()
    val adaptive = rememberThbAdaptiveMetrics()
    val favorites by repository.observeFavorites().collectAsState(initial = emptyList())
    val history by repository.observeHistory().collectAsState(initial = emptyList())
    var tab by rememberSaveable { mutableIntStateOf(0) }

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
                TextButton(onClick = { scope.launch { repository.clearHistory() } }) {
                    Icon(Icons.Rounded.DeleteOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("清空")
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = adaptive.browseHorizontalPadding, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            FilterChip(
                selected = tab == 0,
                onClick = { tab = 0 },
                label = { Text("收藏夹 (${favorites.size})") },
                leadingIcon = { Icon(Icons.Rounded.BookmarkBorder, contentDescription = null, modifier = Modifier.size(16.dp)) }
            )
            FilterChip(
                selected = tab == 1,
                onClick = { tab = 1 },
                label = { Text("阅读历史 (${history.size})") },
                leadingIcon = { Icon(Icons.Rounded.History, contentDescription = null, modifier = Modifier.size(16.dp)) }
            )
        }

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
                    text = if (tab == 0) "还没有收藏任何词条" else "还没有阅读记录",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = if (tab == 0) "在词条页点击底部的收藏按钮即可加入书架" else "去首页或图鉴翻阅你的第一篇幻想乡词条吧",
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
