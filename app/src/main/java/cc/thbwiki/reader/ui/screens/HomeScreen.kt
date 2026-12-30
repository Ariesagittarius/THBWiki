package cc.thbwiki.reader.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.layout.LazyLayoutCacheWindow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Casino
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cc.thbwiki.reader.data.model.HomeBannerScheduleEngine
import cc.thbwiki.reader.data.model.HomeOfficialWork
import cc.thbwiki.reader.data.model.HomePortalData
import cc.thbwiki.reader.data.model.WikiNamespaceMapper
import cc.thbwiki.reader.data.model.WikiPageSummary
import java.time.Instant
import cc.thbwiki.reader.data.network.ThbWikiSiteConfig
import cc.thbwiki.reader.data.repository.HomeFeedGateway
import cc.thbwiki.reader.ui.components.ExpressiveLoadingView
import cc.thbwiki.reader.ui.components.GensokyoParallaxDeckCard
import cc.thbwiki.reader.ui.components.LargeEditorialStreamCard
import cc.thbwiki.reader.ui.components.PetalShowcaseCard
import cc.thbwiki.reader.ui.screens.home.ExhibitionWorkCardItem
import cc.thbwiki.reader.ui.screens.home.HomeActivitySection
import cc.thbwiki.reader.ui.screens.home.HomeAllNewsBottomSheet
import cc.thbwiki.reader.ui.screens.home.HomeDiscoverySectionHeader
import cc.thbwiki.reader.ui.screens.home.HomeEventBannerSection
import cc.thbwiki.reader.ui.screens.home.HomeHeroHeader
import cc.thbwiki.reader.ui.screens.home.HomePortalNavGrid
import cc.thbwiki.reader.ui.screens.home.HomeWorksShowcaseSection
import cc.thbwiki.reader.ui.theme.LocalThbReduceMotion
import cc.thbwiki.reader.ui.theme.rememberThbAdaptiveMetrics
import cc.thbwiki.reader.ui.viewmodel.HomeUiEffect
import cc.thbwiki.reader.ui.viewmodel.HomeViewModel
import cc.thbwiki.reader.ui.viewmodel.thbScreenViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/**
 * Restrained MD3E spring entrance reveal backed by [MaterialTheme.motionScheme].
 * Respects [LocalThbReduceMotion] by rendering immediately with zero stagger or translation.
 */
@Composable
private fun HomeEntranceReveal(
    key: Any,
    animate: Boolean,
    delayMs: Int = 0,
    content: @Composable () -> Unit
) {
    val reduceMotion = LocalThbReduceMotion.current
    val shouldAnimate = animate && !reduceMotion
    val alphaAnim = remember(key, reduceMotion) { Animatable(if (shouldAnimate) 0f else 1f) }
    val offsetAnim = remember(key, reduceMotion) { Animatable(if (shouldAnimate) 26f else 0f) }
    val effectsSpec = MaterialTheme.motionScheme.fastEffectsSpec<Float>()
    val spatialSpec = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()

    LaunchedEffect(key, shouldAnimate) {
        if (shouldAnimate) {
            if (delayMs > 0) delay(delayMs.toLong())
            launch {
                alphaAnim.animateTo(targetValue = 1f, animationSpec = effectsSpec)
            }
            launch {
                offsetAnim.animateTo(targetValue = 0f, animationSpec = spatialSpec)
            }
        } else {
            alphaAnim.snapTo(1f)
            offsetAnim.snapTo(0f)
        }
    }

    Box(
        modifier = Modifier.graphicsLayer {
            alpha = alphaAnim.value.coerceIn(0f, 1f)
            translationY = offsetAnim.value
        }
    ) {
        content()
    }
}

@Composable
fun HomeScreen(
    gateway: HomeFeedGateway,
    onOpenArticle: (String) -> Unit,
    onOpenSearch: () -> Unit,
    onOpenExploreTab: (Int) -> Unit,
    onOpenUserProfile: (username: String, userId: Int) -> Unit = { _, _ -> },
    onOpenRecentChanges: () -> Unit = {},
    onOpenSettings: () -> Unit = {},
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val reduceMotion = LocalThbReduceMotion.current
    val viewModel: HomeViewModel = thbScreenViewModel { handle -> HomeViewModel(gateway, handle) }
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    val portal = uiState.portal
    val scheduledBanners = uiState.scheduledBanners
    val bannerClockMillis = uiState.bannerClockMillis
    val exhibitionWorks = uiState.exhibitionWorks
    val enrichedHotNews = uiState.enrichedHotNews
    val latestRecentChange = uiState.latestRecentChange
    val wanderItems = uiState.wanderItems
    val petalPick = uiState.petalPick
    val streamCards = uiState.streamCards
    val heroArtworkUrl = uiState.heroArtworkUrl
    val heroTipText = uiState.heroTipText
    val heroTipTargetPage = uiState.heroTipTargetPage
    val isLoading = uiState.isLoading
    val isLoadingMoreCards = uiState.isLoadingMoreCards
    val diceSpinCount = uiState.diceSpinCount
    val errorMsg = uiState.errorMsg
    val animateFeedEntrance = uiState.animateFeedEntrance
    val feedGeneration = uiState.feedGeneration
    val allNewsSheetTab = uiState.allNewsSheetTab

    val listState = rememberLazyListState(
        initialFirstVisibleItemIndex = uiState.scrollIndex,
        initialFirstVisibleItemScrollOffset = uiState.scrollOffset
    )
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.onResumeClockTick()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            viewModel.saveScrollPosition(
                listState.firstVisibleItemIndex,
                listState.firstVisibleItemScrollOffset
            )
            if (viewModel.uiState.value.portal != null) {
                viewModel.markEntranceConsumed()
            }
        }
    }

    LaunchedEffect(viewModel, listState) {
        viewModel.effects.collect { effect ->
            when (effect) {
                is HomeUiEffect.ShareArticle -> {
                    val shareUrl = ThbWikiSiteConfig.articleUrl(effect.title)
                    val intent = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_SUBJECT, effect.title)
                        putExtra(Intent.EXTRA_TEXT, "${effect.title}\n$shareUrl")
                    }
                    context.startActivity(Intent.createChooser(intent, "分享词条"))
                }
                is HomeUiEffect.ScrollToTop -> {
                    if (effect.smooth) listState.animateScrollToItem(0)
                    else listState.scrollToItem(0)
                }
            }
        }
    }

    // Trigger lazy stream loading only when the user scrolls near the bottom of the Home feed
    LaunchedEffect(listState, portal, streamCards.size, isLoading) {
        if (portal == null || isLoading) return@LaunchedEffect
        snapshotFlow {
            val info = listState.layoutInfo
            val lastVisible = info.visibleItemsInfo.lastOrNull()?.index ?: 0
            val total = info.totalItemsCount
            lastVisible to total
        }
            .distinctUntilChanged()
            .collect { (lastVisible, total) ->
                if (total > 0 && lastVisible >= total - 3 && streamCards.size < HomeViewModel.MAX_HOME_STREAM_CARDS) {
                    viewModel.loadNextStreamBatch()
                }
            }
    }

    val adaptive = rememberThbAdaptiveMetrics()
    val homeCacheWindow = remember {
        LazyLayoutCacheWindow(aheadFraction = 0.6f, behindFraction = 0.35f)
    }

    LazyColumn(
        state = listState,
        cacheWindow = homeCacheWindow,
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(bottom = adaptive.bottomChromeClearance),
        verticalArrangement = Arrangement.spacedBy(22.dp)
    ) {
        // 1. Compact Atmospheric Brand + Search Hero (trimmed so guided nav grid sits above the fold)
        item(key = "home_hero") {
            HomeHeroHeader(
                backdropUrl = heroArtworkUrl,
                tipText = heroTipText,
                tipTargetPage = heroTipTargetPage,
                diceSpinCount = diceSpinCount,
                onOpenSearch = onOpenSearch,
                onOpenSettings = onOpenSettings,
                onRollRandom = {
                    viewModel.rollRandom()
                },
                onOpenArticle = onOpenArticle,
                sharedTransitionScope = sharedTransitionScope,
                animatedVisibilityScope = animatedVisibilityScope
            )
        }

        // 2. First-Screen MD3E Guided Portal Navigation Grid (instantly interactive, zero network wait)
        item(key = "home_portal_nav_grid") {
            HomePortalNavGrid(
                adaptive = adaptive,
                onOpenArticle = onOpenArticle,
                onRollRandomFeed = {
                    viewModel.rollRandom()
                }
            )
        }

        if (isLoading && portal == null) {
            item(key = "loading") {
                ExpressiveLoadingView(message = "少女祈祷中…")
            }
        } else if (errorMsg != null && portal == null) {
            item(key = "error") {
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    Surface(
                        shape = RoundedCornerShape(24.dp),
                        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f),
                        modifier = Modifier
                            .widthIn(max = adaptive.browseMaxWidth)
                            .fillMaxWidth()
                            .padding(horizontal = adaptive.browseHorizontalPadding)
                    ) {
                        Column(
                            modifier = Modifier.padding(20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = errorMsg ?: "加载失败",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                            FilledTonalButton(onClick = { viewModel.refresh() }) {
                                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("重新加载")
                            }
                        }
                    }
                }
            }
        } else {
            val data = portal ?: HomePortalData()

            // 3. Event & Campaign Banner Carousel (首页/轮播 — real-time Beijing-time window filter)
            val activeBanners = if (scheduledBanners.isNotEmpty()) {
                HomeBannerScheduleEngine.filterActiveBanners(
                    scheduledBanners = scheduledBanners,
                    nowInstant = Instant.ofEpochMilli(bannerClockMillis)
                )
            } else {
                data.banners
            }
            if (activeBanners.isNotEmpty()) {
                item(key = "home_event_banners") {
                    HomeEntranceReveal(key = "banners_$feedGeneration", animate = animateFeedEntrance, delayMs = 0) {
                        HomeEventBannerSection(
                            banners = activeBanners,
                            adaptive = adaptive,
                            onBannerClick = { banner ->
                                val targetPage = banner.targetPage?.trim()
                                val externalUrl = banner.externalUrl?.trim()
                                when {
                                    !targetPage.isNullOrBlank() -> onOpenArticle(targetPage)
                                    !externalUrl.isNullOrBlank() -> runCatching {
                                        context.startActivity(
                                            Intent(Intent.ACTION_VIEW, Uri.parse(externalUrl))
                                        )
                                    }
                                }
                            }
                        )
                    }
                }
            }

            // 4. Unified Works Spotlight (首页/官方作品 + 首页/二次同人 via HorizontalMultiBrowseCarousel)
            val carouselWorks = exhibitionWorks.ifEmpty {
                data.officialWorks.map { ExhibitionWorkCardItem(badge = "官方新作", work = it) }
            }
            if (carouselWorks.isNotEmpty() || data.doujinReleases.isNotEmpty()) {
                item(key = "home_works_showcase") {
                    HomeEntranceReveal(key = "works_$feedGeneration", animate = animateFeedEntrance, delayMs = 45) {
                        HomeWorksShowcaseSection(
                            officialWorks = carouselWorks,
                            doujinReleases = data.doujinReleases,
                            adaptive = adaptive,
                            onOpenArticle = onOpenArticle,
                            onOpenExploreTab = onOpenExploreTab
                        )
                    }
                }
            }

            // 5. Recent Activity Section (首页/近期热点 marquee + 官方词条更新 + 社区动态入口：最近更改 & 全站讨论板)
            val activeHotNews = enrichedHotNews.ifEmpty { data.hotNews }
            item(key = "home_activity_section") {
                HomeEntranceReveal(key = "news_$feedGeneration", animate = animateFeedEntrance, delayMs = 90) {
                    HomeActivitySection(
                        hotNews = activeHotNews,
                        officialUpdates = data.officialUpdates,
                        adaptive = adaptive,
                        onOpenArticle = onOpenArticle,
                        onShowAllSheet = { tab -> viewModel.setAllNewsSheetTab(tab) },
                        latestRecentChange = latestRecentChange,
                        onOpenRecentChanges = onOpenRecentChanges,
                        onOpenDiscussionBoard = {
                            onOpenArticle(WikiNamespaceMapper.SITE_DISCUSSION_BOARD_TITLE)
                        }
                    )
                }
            }

            // 6. Layered Parallax Character Deck ("漫游")
            if (wanderItems.isNotEmpty()) {
                item(key = "gensokyo_parallax_wander") {
                    HomeEntranceReveal(key = "wander_$feedGeneration", animate = animateFeedEntrance, delayMs = 130) {
                        Box(
                            modifier = Modifier.fillMaxWidth(),
                            contentAlignment = Alignment.Center
                        ) {
                            GensokyoParallaxDeckCard(
                                items = wanderItems,
                                onItemClick = { onOpenArticle(it.targetPage) },
                                modifier = if (adaptive.isMediumOrWider) {
                                    Modifier.widthIn(max = 820.dp)
                                } else {
                                    Modifier
                                }
                            )
                        }
                    }
                }
            }

            // 7. MD3E Flower-Framed Spotlight Card ("巡礼")
            petalPick?.let { pick ->
                item(key = "petal_showcase") {
                    HomeEntranceReveal(key = "petal_$feedGeneration", animate = animateFeedEntrance, delayMs = 165) {
                        Box(
                            modifier = Modifier.fillMaxWidth(),
                            contentAlignment = Alignment.Center
                        ) {
                            PetalShowcaseCard(
                                badgeLabel = "巡礼",
                                title = pick.title,
                                subtitle = pick.summary.ifBlank { "探索东方Project官方词条与设定资料。" },
                                imageUrl = pick.coverUrl,
                                onClick = { onOpenArticle(pick.targetPage) },
                                onShare = { viewModel.sharePage(pick.targetPage) },
                                modifier = if (adaptive.isMediumOrWider) {
                                    Modifier.widthIn(max = 720.dp)
                                } else {
                                    Modifier
                                }
                            )
                        }
                    }
                }
            }

            // 8. Lazy-Loaded Infinite Exploration Editorial Stream (up to 48 cards)
            if (streamCards.isNotEmpty()) {
                item(key = "home_discovery_header") {
                    HomeDiscoverySectionHeader(
                        loadedCount = streamCards.size,
                        adaptive = adaptive,
                        onRollRandom = {
                            viewModel.rollRandom(scrollToTop = true, reduceMotion = reduceMotion)
                        }
                    )
                }
            }

            if (adaptive.isMediumOrWider) {
                val cardRows = streamCards.chunked(2)
                itemsIndexed(
                    items = cardRows,
                    key = { _, row -> row.joinToString("_") { it.id } }
                ) { rowIdx, rowCards ->
                    Box(
                        modifier = Modifier.fillMaxWidth(),
                        contentAlignment = Alignment.Center
                    ) {
                        Row(
                            modifier = Modifier
                                .widthIn(max = adaptive.browseMaxWidth)
                                .fillMaxWidth()
                                .padding(horizontal = adaptive.browseHorizontalPadding),
                            horizontalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            rowCards.forEachIndexed { colIdx, card ->
                                val idx = rowIdx * 2 + colIdx
                                Box(modifier = Modifier.weight(1f)) {
                                    HomeEntranceReveal(key = card.id, animate = true, delayMs = 0) {
                                        LargeEditorialStreamCard(
                                            badge = card.badge,
                                            title = card.title,
                                            subtitle = card.subtitle,
                                            imageUrl = card.imageUrl,
                                            toneIndex = idx,
                                            onClick = { onOpenArticle(card.targetPage) },
                                            onShare = { viewModel.sharePage(card.targetPage) },
                                            horizontalPadding = 0.dp
                                        )
                                    }
                                }
                            }
                            if (rowCards.size == 1) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
            } else {
                itemsIndexed(streamCards, key = { _, c -> c.id }) { idx, card ->
                    HomeEntranceReveal(key = card.id, animate = true, delayMs = 0) {
                        LargeEditorialStreamCard(
                            badge = card.badge,
                            title = card.title,
                            subtitle = card.subtitle,
                            imageUrl = card.imageUrl,
                            toneIndex = idx,
                            onClick = { onOpenArticle(card.targetPage) },
                            onShare = { viewModel.sharePage(card.targetPage) }
                        )
                    }
                }
            }

            // 9. Lazy Exploration Footer
            item(key = "home_discovery_footer") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    when {
                        isLoadingMoreCards -> {
                            ExpressiveLoadingView(message = "少女祈祷中…")
                        }
                        streamCards.size >= HomeViewModel.MAX_HOME_STREAM_CARDS -> {
                            FilledTonalButton(
                                onClick = {
                                    viewModel.rollRandom(scrollToTop = true, reduceMotion = reduceMotion)
                                },
                                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Casino,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = "已探索 ${streamCards.size} 篇词条 · 开启新一轮漫游",
                                    style = MaterialTheme.typography.labelLarge
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    allNewsSheetTab?.let { initialTab ->
        HomeAllNewsBottomSheet(
            hotNews = enrichedHotNews.ifEmpty { portal?.hotNews.orEmpty() },
            officialUpdates = portal?.officialUpdates.orEmpty(),
            initialTab = initialTab,
            onDismiss = { viewModel.setAllNewsSheetTab(null) },
            onOpenArticle = onOpenArticle
        )
    }
}

internal fun inferHomeDiscoveryBadge(summary: WikiPageSummary): String =
    HomeViewModel.inferHomeDiscoveryBadge(summary)
