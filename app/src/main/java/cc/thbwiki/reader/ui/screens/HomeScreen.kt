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
import cc.thbwiki.reader.data.model.HomeBannerScheduleEngine
import cc.thbwiki.reader.data.model.HomeDoujinItem
import cc.thbwiki.reader.data.model.HomeNewsItem
import cc.thbwiki.reader.data.model.HomeOfficialUpdate
import cc.thbwiki.reader.data.model.HomeOfficialWork
import cc.thbwiki.reader.data.model.HomePortalData
import cc.thbwiki.reader.data.model.HomeScheduledBanner
import cc.thbwiki.reader.data.model.RecentChangeItem
import cc.thbwiki.reader.data.model.WikiNamespaceMapper
import cc.thbwiki.reader.data.model.WikiPageSummary
import java.time.Instant
import cc.thbwiki.reader.data.network.ThbWikiSiteConfig
import cc.thbwiki.reader.data.repository.WikiRepository
import cc.thbwiki.reader.ui.components.ExpressiveLoadingView
import cc.thbwiki.reader.ui.components.GensokyoParallaxDeckCard
import cc.thbwiki.reader.ui.components.LargeEditorialStreamCard
import cc.thbwiki.reader.ui.components.ParallaxWanderItem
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
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

private data class StreamCardData(
    val id: String,
    val badge: String,
    val title: String,
    val subtitle: String,
    val targetPage: String,
    val imageUrl: String?
)

private const val MAX_HOME_STREAM_CARDS = 48

/**
 * In-memory session cache & lazy discovery queue so returning to Home is 0ms instant,
 * while scrolling down lazily loads up to 48 curated & random Gensokyo discovery cards.
 */
private object HomeSessionCache {
    var portal: HomePortalData? = null
    var scheduledBanners: List<HomeScheduledBanner> = emptyList()
    var exhibitionWorks: List<ExhibitionWorkCardItem> = emptyList()
    var enrichedHotNews: List<HomeNewsItem> = emptyList()
    var latestRecentChange: RecentChangeItem? = null
    var wanderItems: List<ParallaxWanderItem> = emptyList()
    var petalPick: HomeOfficialWork? = null
    var streamCards: List<StreamCardData> = emptyList()
    var pendingUpdates: MutableList<HomeOfficialUpdate> = mutableListOf()
    var pendingDoujin: MutableList<HomeDoujinItem> = mutableListOf()
    var seenTargets: MutableSet<String> = mutableSetOf()
    var heroArtworkUrl: String? = null
    var heroArtworkPool: List<String> = emptyList()
    var heroTipText: String = "探索幻想乡词条、原曲与官方设定"
    var heroTipTargetPage: String? = null
    var recentHeroUrls: ArrayDeque<String> = ArrayDeque()
    var recentExhibitionTargets: ArrayDeque<String> = ArrayDeque()
    var recentWanderTargets: ArrayDeque<String> = ArrayDeque()
    var recentPetalTargets: ArrayDeque<String> = ArrayDeque()
    var recentStreamTargets: ArrayDeque<String> = ArrayDeque()
    var refreshCount: Int = 0
    var scrollIndex: Int = 0
    var scrollOffset: Int = 0

    fun recordRecent(queue: ArrayDeque<String>, items: Collection<String>, maxSize: Int) {
        items.forEach { item ->
            if (item.isNotBlank()) {
                queue.remove(item)
                queue.addLast(item)
                while (queue.size > maxSize) queue.removeFirst()
            }
        }
    }
}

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
    repository: WikiRepository,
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
    val scope = rememberCoroutineScope()
    val reduceMotion = LocalThbReduceMotion.current

    val hadCacheOnEnter = remember { HomeSessionCache.portal != null }
    var animateFeedEntrance by remember { mutableStateOf(!hadCacheOnEnter) }
    var feedGeneration by remember { mutableIntStateOf(0) }

    var portal by remember { mutableStateOf(HomeSessionCache.portal) }
    var scheduledBanners by remember { mutableStateOf(HomeSessionCache.scheduledBanners) }
    var bannerClockMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var exhibitionWorks by remember { mutableStateOf(HomeSessionCache.exhibitionWorks) }
    var enrichedHotNews by remember { mutableStateOf(HomeSessionCache.enrichedHotNews) }
    var latestRecentChange by remember { mutableStateOf(HomeSessionCache.latestRecentChange) }
    var wanderItems by remember { mutableStateOf(HomeSessionCache.wanderItems) }
    var petalPick by remember { mutableStateOf(HomeSessionCache.petalPick) }
    var streamCards by remember { mutableStateOf(HomeSessionCache.streamCards) }
    var heroArtworkUrl by remember { mutableStateOf(HomeSessionCache.heroArtworkUrl) }
    var heroArtworkPool by remember { mutableStateOf(HomeSessionCache.heroArtworkPool) }
    var heroTipText by remember { mutableStateOf(HomeSessionCache.heroTipText) }
    var heroTipTargetPage by remember { mutableStateOf(HomeSessionCache.heroTipTargetPage) }
    var isLoading by remember { mutableStateOf(HomeSessionCache.portal == null) }
    var isLoadingMoreCards by remember { mutableStateOf(false) }
    var diceSpinCount by remember { mutableIntStateOf(0) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    val listState = rememberLazyListState(
        initialFirstVisibleItemIndex = HomeSessionCache.scrollIndex,
        initialFirstVisibleItemScrollOffset = HomeSessionCache.scrollOffset
    )
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                bannerClockMillis = System.currentTimeMillis()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            HomeSessionCache.scrollIndex = listState.firstVisibleItemIndex
            HomeSessionCache.scrollOffset = listState.firstVisibleItemScrollOffset
        }
    }

    // Fallback character & locale pool used only if the live 分类:官方角色 roster is unavailable
    val fallbackCharacterRegions = remember {
        mapOf(
            "博丽灵梦" to "博丽神社",
            "雾雨魔理沙" to "魔法森林",
            "蕾米莉亚·斯卡蕾特" to "红魔馆",
            "十六夜咲夜" to "红魔馆",
            "芙兰朵露·斯卡蕾特" to "红魔馆",
            "帕秋莉·诺蕾姬" to "红魔馆",
            "魂魄妖梦" to "白玉楼",
            "西行寺幽幽子" to "白玉楼",
            "八云紫" to "间隙",
            "蓬莱山辉夜" to "永远亭",
            "铃仙·优昙华院·因幡" to "永远亭",
            "东风谷早苗" to "守矢神社",
            "射命丸文" to "妖怪之山",
            "古明地觉" to "地灵殿",
            "古明地恋" to "地灵殿",
            "圣白莲" to "命莲寺",
            "稗田阿求" to "人里",
            "比那名居天子" to "天界"
        )
    }

    fun resolveWanderKicker(summary: WikiPageSummary): String {
        fallbackCharacterRegions[summary.title]?.let { return it }
        val cleanCat = summary.categories.firstOrNull { cat ->
            cat.isNotBlank() &&
                cat.length in 2..8 &&
                !cat.contains("角色") &&
                !cat.contains("条目") &&
                !cat.contains("页面") &&
                !cat.contains("人物")
        }
        return cleanCat ?: "幻想乡人物"
    }

    fun refresh() {
        scope.launch {
            isLoading = true
            errorMsg = null
            runCatching {
                HomeSessionCache.refreshCount += 1
                val portalDef = async { repository.fetchHomePortalSnapshot() }
                val exhibitionDef = async {
                    repository.fetchOfficialExhibitionWorks(
                        count = 7,
                        excludeTitles = HomeSessionCache.recentExhibitionTargets.toSet()
                    )
                }
                val recentChangesDef = async {
                    runCatching { repository.fetchRecentChanges(limit = 28) }.getOrDefault(emptyList())
                }
                val wanderDef = async {
                    repository.fetchRandomWanderCharacters(
                        count = 8,
                        excludeTitles = HomeSessionCache.recentWanderTargets.toSet(),
                        fallbackTitles = fallbackCharacterRegions.keys.toList()
                    )
                }
                val heroArtDef = async {
                    repository.fetchCuratedHeroArtworks(
                        excludeUrls = HomeSessionCache.recentHeroUrls.toSet()
                    )
                }
                val spotlightDef = async {
                    repository.fetchRandomSpotlightPage(
                        excludeTitles = HomeSessionCache.recentPetalTargets.toSet()
                    )
                }

                val snapshot = portalDef.await()
                val p = snapshot.portal
                val dynamicExhibition = exhibitionDef.await()
                val recentChanges = recentChangesDef.await()
                val wanderList = wanderDef.await()
                val freshlyFetchedArts = heroArtDef.await()
                val spotlightPage = spotlightDef.await()

                val mergedArtPool = (freshlyFetchedArts + heroArtworkPool + p.officialWorks.mapNotNull { it.coverUrl })
                    .distinct()
                if (mergedArtPool.isNotEmpty()) heroArtworkPool = mergedArtPool

                portal = p
                scheduledBanners = snapshot.scheduledBanners
                bannerClockMillis = System.currentTimeMillis()

                // 1. Official Works Exhibition Carousel: newest portal releases + diverse official games/books/CDs
                val portalWorkItems = p.officialWorks.map { ExhibitionWorkCardItem(badge = "官方新作", work = it) }
                val portalWorkTargets = portalWorkItems.map { it.work.targetPage }.toSet()
                val extraWorkItems = dynamicExhibition
                    .filterNot { it.second.title in portalWorkTargets }
                    .map { (badge, s) ->
                        ExhibitionWorkCardItem(
                            badge = badge,
                            work = HomeOfficialWork(
                                title = s.displayTitle,
                                targetPage = s.title,
                                coverUrl = s.thumbnailUrl,
                                summary = s.description
                            )
                        )
                    }
                exhibitionWorks = (portalWorkItems.take(2) + extraWorkItems + portalWorkItems.drop(2))
                    .distinctBy { it.work.targetPage }
                    .take(10)
                HomeSessionCache.recordRecent(
                    HomeSessionCache.recentExhibitionTargets,
                    extraWorkItems.map { it.work.targetPage },
                    maxSize = 36
                )

                // 2. Hot News & Live Community Activity Marquee
                val hotCandidates = mutableListOf<HomeNewsItem>()
                hotCandidates += p.hotNews.shuffled()
                p.officialUpdates.shuffled().take(4).forEach { upd ->
                    val prefix = upd.tag.ifBlank { "动态" }
                    hotCandidates += HomeNewsItem(
                        text = "$prefix · ${upd.title}",
                        targetPage = upd.targetPage
                    )
                }
                recentChanges
                    .filter { rc ->
                        rc.namespace == 0 && repository.isSafeDiscoveryTitle(rc.title)
                    }
                    .distinctBy { it.title }
                    .shuffled()
                    .take(8)
                    .forEach { rc ->
                        hotCandidates += HomeNewsItem(
                            text = "近期活跃 · ${rc.title}",
                            targetPage = rc.title
                        )
                    }
                enrichedHotNews = hotCandidates
                    .distinctBy { it.targetPage ?: it.text }
                    .take(18)
                latestRecentChange = recentChanges.firstOrNull { rc ->
                    repository.isSafeDiscoveryTitle(rc.title)
                } ?: recentChanges.firstOrNull()

                // Pick a fresh hero artwork that hasn't been shown recently
                val freshArtCandidates = freshlyFetchedArts.filter {
                    it != heroArtworkUrl && it !in HomeSessionCache.recentHeroUrls
                }.ifEmpty {
                    mergedArtPool.filter { it != heroArtworkUrl && it !in HomeSessionCache.recentHeroUrls }
                }.ifEmpty {
                    mergedArtPool.filter { it != heroArtworkUrl }
                }.ifEmpty {
                    mergedArtPool
                }
                val freshArt = freshArtCandidates.randomOrNull()
                heroArtworkUrl = freshArt
                freshArt?.let { HomeSessionCache.recordRecent(HomeSessionCache.recentHeroUrls, listOf(it), maxSize = 24) }

                val pickedTip = enrichedHotNews.filter { it.text.take(34) != heroTipText }.randomOrNull()
                    ?: p.hotNews.randomOrNull()
                heroTipText = pickedTip?.text?.take(34) ?: "探索幻想乡词条、原曲与官方设定"
                heroTipTargetPage = pickedTip?.targetPage

                // Wide-spectrum randomized 漫游 parallax stack from live 分类:官方角色
                wanderItems = wanderList.map { s ->
                    ParallaxWanderItem(
                        kicker = resolveWanderKicker(s),
                        title = s.displayTitle,
                        targetPage = s.title,
                        summary = s.description,
                        imageUrl = s.thumbnailUrl
                    )
                }
                HomeSessionCache.recordRecent(
                    HomeSessionCache.recentWanderTargets,
                    wanderItems.map { it.targetPage },
                    maxSize = 60
                )

                // Wide-spectrum randomized 巡礼 spotlight card
                val spotlightCandidate = spotlightPage?.let { s ->
                    HomeOfficialWork(
                        title = s.displayTitle,
                        targetPage = s.title,
                        coverUrl = s.thumbnailUrl,
                        summary = s.description
                    )
                }
                val fallbackWorks = p.officialWorks.filterNot { it.targetPage in HomeSessionCache.recentPetalTargets }
                petalPick = spotlightCandidate ?: fallbackWorks.randomOrNull() ?: p.officialWorks.randomOrNull()
                petalPick?.let {
                    HomeSessionCache.recordRecent(HomeSessionCache.recentPetalTargets, listOf(it.targetPage), maxSize = 30)
                }

                // Reset lazy discovery queue
                val recentStream = HomeSessionCache.recentStreamTargets.toSet()
                HomeSessionCache.pendingUpdates = p.officialUpdates
                    .filterNot { it.targetPage in recentStream }
                    .ifEmpty { p.officialUpdates }
                    .shuffled()
                    .toMutableList()
                HomeSessionCache.pendingDoujin = p.doujinReleases
                    .filterNot { it.targetPage in recentStream }
                    .ifEmpty { p.doujinReleases }
                    .shuffled()
                    .toMutableList()
                HomeSessionCache.seenTargets = mutableSetOf<String>().apply {
                    addAll(exhibitionWorks.map { it.work.targetPage })
                    addAll(wanderItems.map { it.targetPage })
                    petalPick?.let { add(it.targetPage) }
                }
                streamCards = emptyList()

                // Persist to session cache so returning to Home is instant
                HomeSessionCache.portal = portal
                HomeSessionCache.scheduledBanners = scheduledBanners
                HomeSessionCache.exhibitionWorks = exhibitionWorks
                HomeSessionCache.enrichedHotNews = enrichedHotNews
                HomeSessionCache.latestRecentChange = latestRecentChange
                HomeSessionCache.wanderItems = wanderItems
                HomeSessionCache.petalPick = petalPick
                HomeSessionCache.streamCards = streamCards
                HomeSessionCache.heroArtworkUrl = heroArtworkUrl
                HomeSessionCache.heroArtworkPool = heroArtworkPool
                HomeSessionCache.heroTipText = heroTipText
                HomeSessionCache.heroTipTargetPage = heroTipTargetPage
                animateFeedEntrance = true
                feedGeneration += 1
            }.onFailure { e ->
                errorMsg = e.message ?: "网络连接失败，请稍后重试"
            }
            isLoading = false
        }
    }

    fun inferDiscoveryBadge(summary: WikiPageSummary): String {
        val cats = summary.categories
        val desc = summary.description
        when {
            cats.any { it.contains("同人志") || it.contains("同人漫画") || it.contains("同人小说") || it.contains("同人本") } -> return "同人志"
            cats.any { it.contains("同人专辑") || it.contains("同人音乐") } -> return "同人专辑"
            cats.any { it.contains("同人游戏") } -> return "同人游戏"
            cats.any { it.contains("同人社团") } -> return "同人社团"
            cats.any { it.contains("官方角色") } -> return "官方角色"
            cats.any { it.contains("官方游戏") } -> return "官方游戏"
            cats.any { it.contains("官方出版物") || it.contains("官方书籍") || it.contains("官方漫画") } -> return "官方出版物"
            cats.any { it.contains("官方音乐CD") } -> return "官方音乐CD"
            cats.any { it.contains("原曲") } -> return "官方原曲"
            cats.any { it.contains("符卡") } -> return "符卡图鉴"
            cats.any { it.contains("同人") } -> return "二次同人"
        }
        return when {
            desc.contains("同人志") || desc.contains("画集") || desc.contains("同人漫画") -> "同人志"
            desc.contains("同人专辑") || desc.contains("同人音乐") || desc.contains("专辑") -> "同人专辑"
            desc.contains("同人社团") || desc.contains("社团") -> "同人社团"
            desc.contains("同人游戏") || desc.contains("同人") -> "二次同人"
            desc.contains("官方游戏") || desc.contains("弹幕射击") -> "官方游戏"
            desc.contains("官方漫画") || desc.contains("官方书籍") || desc.contains("设定集") -> "官方出版物"
            desc.contains("原曲") || desc.contains("主题曲") || desc.contains("BGM") -> "官方原曲"
            desc.contains("符卡") -> "符卡图鉴"
            desc.startsWith("新作角色") || desc.startsWith("旧作角色") || desc.startsWith("官方角色") -> "官方角色"
            else -> "维基词条"
        }
    }

    fun loadNextStreamBatch() {
        if (isLoadingMoreCards || isLoading || portal == null) return
        if (streamCards.size >= MAX_HOME_STREAM_CARDS) return
        scope.launch {
            isLoadingMoreCards = true
            runCatching {
                val batch = mutableListOf<StreamCardData>()
                val batchStartIdx = streamCards.size

                val takeUpdateCount = if (HomeSessionCache.refreshCount <= 1 || kotlin.random.Random.nextBoolean()) 1 else 0
                val updSlice = HomeSessionCache.pendingUpdates.take(takeUpdateCount)
                if (updSlice.isNotEmpty()) {
                    HomeSessionCache.pendingUpdates.removeAll(updSlice.toSet())
                    val titles = updSlice.map { it.targetPage }.distinct()
                    val summaries = runCatching {
                        repository.fetchFeaturedPages(titles)
                    }.getOrDefault(emptyList()).associateBy { it.title }
                    updSlice.forEachIndexed { idx, upd ->
                        if (HomeSessionCache.seenTargets.add(upd.targetPage)) {
                            val s = summaries[upd.targetPage]
                            batch += StreamCardData(
                                id = "upd_${batchStartIdx}_${idx}_${upd.targetPage}",
                                badge = upd.tag.ifBlank { "官方词条" },
                                title = upd.title,
                                subtitle = upd.note.ifBlank { s?.description.orEmpty() },
                                targetPage = upd.targetPage,
                                imageUrl = s?.thumbnailUrl
                            )
                        }
                    }
                }

                val djSlice = HomeSessionCache.pendingDoujin.take(1)
                if (djSlice.isNotEmpty()) {
                    HomeSessionCache.pendingDoujin.removeAll(djSlice.toSet())
                    djSlice.forEachIndexed { idx, d ->
                        if (HomeSessionCache.seenTargets.add(d.targetPage)) {
                            batch += StreamCardData(
                                id = "dj_${batchStartIdx}_${idx}_${d.targetPage}",
                                badge = "二次同人",
                                title = d.title,
                                subtitle = d.circle,
                                targetPage = d.targetPage,
                                imageUrl = d.coverUrl
                            )
                        }
                    }
                }

                val needed = (6 - batch.size).coerceAtLeast(0)
                if (needed > 0) {
                    val exclude = HomeSessionCache.seenTargets + HomeSessionCache.recentStreamTargets
                    val discovered = repository.fetchHomeDiscoveryBatch(
                        count = needed,
                        excludeTitles = exclude
                    )
                    discovered.forEachIndexed { idx, s ->
                        if (HomeSessionCache.seenTargets.add(s.title)) {
                            batch += StreamCardData(
                                id = "exp_${batchStartIdx}_${idx}_${s.title}",
                                badge = inferDiscoveryBadge(s),
                                title = s.displayTitle,
                                subtitle = s.description.ifBlank { "探索幻想乡词条与设定资料" },
                                targetPage = s.title,
                                imageUrl = s.thumbnailUrl
                            )
                        }
                    }
                }

                if (batch.isNotEmpty()) {
                    val shuffledBatch = batch.shuffled()
                    HomeSessionCache.recordRecent(
                        HomeSessionCache.recentStreamTargets,
                        shuffledBatch.map { it.targetPage },
                        maxSize = 120
                    )
                    val remaining = (MAX_HOME_STREAM_CARDS - streamCards.size).coerceAtLeast(0)
                    val updated = streamCards + shuffledBatch.take(remaining)
                    streamCards = updated
                    HomeSessionCache.streamCards = updated
                }
            }
            isLoadingMoreCards = false
        }
    }

    LaunchedEffect(Unit) {
        if (portal == null) {
            refresh()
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
                if (total > 0 && lastVisible >= total - 3 && streamCards.size < MAX_HOME_STREAM_CARDS) {
                    loadNextStreamBatch()
                }
            }
    }

    var allNewsSheetTab by remember { mutableStateOf<Int?>(null) }

    fun sharePage(title: String) {
        val shareUrl = ThbWikiSiteConfig.articleUrl(title)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, title)
            putExtra(Intent.EXTRA_TEXT, "$title\n$shareUrl")
        }
        context.startActivity(Intent.createChooser(intent, "分享词条"))
    }

    val adaptive = rememberThbAdaptiveMetrics()

    LazyColumn(
        state = listState,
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
                    diceSpinCount += 1
                    refresh()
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
                    diceSpinCount += 1
                    refresh()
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
                            FilledTonalButton(onClick = { refresh() }) {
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
                        onShowAllSheet = { tab -> allNewsSheetTab = tab },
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
                                onShare = { sharePage(pick.targetPage) },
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
                            diceSpinCount += 1
                            scope.launch {
                                if (reduceMotion) listState.scrollToItem(0)
                                else listState.animateScrollToItem(0)
                            }
                            refresh()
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
                                            onShare = { sharePage(card.targetPage) },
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
                            onShare = { sharePage(card.targetPage) }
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
                        streamCards.size >= MAX_HOME_STREAM_CARDS -> {
                            FilledTonalButton(
                                onClick = {
                                    diceSpinCount += 1
                                    scope.launch {
                                        if (reduceMotion) listState.scrollToItem(0)
                                        else listState.animateScrollToItem(0)
                                    }
                                    refresh()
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
            onDismiss = { allNewsSheetTab = null },
            onOpenArticle = onOpenArticle
        )
    }
}
