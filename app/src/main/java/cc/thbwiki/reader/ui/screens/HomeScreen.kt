package cc.thbwiki.reader.ui.screens

import android.content.Intent
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.Crossfade
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.TrendingUp
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Casino
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.Face
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cc.thbwiki.reader.data.model.HomeBannerSlide
import cc.thbwiki.reader.data.model.HomeDoujinItem
import cc.thbwiki.reader.data.model.HomeNewsItem
import cc.thbwiki.reader.data.model.HomeOfficialUpdate
import cc.thbwiki.reader.data.model.HomeOfficialWork
import cc.thbwiki.reader.data.model.HomePortalData
import cc.thbwiki.reader.data.model.WikiPageSummary
import cc.thbwiki.reader.data.repository.WikiRepository
import cc.thbwiki.reader.ui.components.DualOppositeMarquee
import cc.thbwiki.reader.ui.components.ExpressiveLoadingView
import cc.thbwiki.reader.ui.components.ExpressiveSpringCard
import cc.thbwiki.reader.ui.components.GensokyoParallaxDeckCard
import cc.thbwiki.reader.ui.components.LargeEditorialStreamCard
import cc.thbwiki.reader.ui.components.ParallaxWanderItem
import cc.thbwiki.reader.ui.components.PetalShowcaseCard
import cc.thbwiki.reader.ui.components.TouhouSparkleIcon
import cc.thbwiki.reader.ui.components.rememberSmoothBottomSheetNestedScroll
import cc.thbwiki.reader.ui.theme.AnalyticsToggleRow
import cc.thbwiki.reader.ui.theme.DeveloperAboutCard
import cc.thbwiki.reader.ui.theme.DeveloperFeedbackCard
import cc.thbwiki.reader.ui.theme.ImmersiveThemeToggleRow
import cc.thbwiki.reader.ui.theme.ThemeColorSwatchRow
import coil.compose.AsyncImage
import coil.request.ImageRequest
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import cc.thbwiki.reader.ui.components.claritySafeHazeBackdrop
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

private data class PortalQuickNav(
    val label: String,
    val icon: ImageVector,
    val action: () -> Unit
)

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
private data class ExhibitionWorkCardItem(
    val badge: String,
    val work: HomeOfficialWork
)

private object HomeSessionCache {
    var portal: HomePortalData? = null
    var exhibitionWorks: List<ExhibitionWorkCardItem> = emptyList()
    var enrichedHotNews: List<HomeNewsItem> = emptyList()
    var wanderItems: List<ParallaxWanderItem> = emptyList()
    var petalPick: HomeOfficialWork? = null
    var streamCards: List<StreamCardData> = emptyList()
    var pendingUpdates: MutableList<HomeOfficialUpdate> = mutableListOf()
    var pendingDoujin: MutableList<HomeDoujinItem> = mutableListOf()
    var seenTargets: MutableSet<String> = mutableSetOf()
    var heroArtworkUrl: String? = null
    var heroArtworkPool: List<String> = emptyList()
    var heroTipText: String = "探索幻想乡词条、原曲与官方设定"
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

@Composable
private fun HomeEntranceReveal(
    key: Any,
    animate: Boolean,
    delayMs: Int = 0,
    content: @Composable () -> Unit
) {
    val progress = remember(key) { Animatable(if (animate) 0f else 1f) }
    LaunchedEffect(key, animate) {
        if (animate && progress.value < 1f) {
            if (delayMs > 0) delay(delayMs.toLong())
            progress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 420, easing = FastOutSlowInEasing)
            )
        }
    }
    Box(
        modifier = Modifier.graphicsLayer {
            alpha = progress.value
            translationY = (1f - progress.value) * 36f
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
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val themeSeedIndex by repository.preferences.themeSeedIndex.collectAsState(initial = 0)
    val themeMode by repository.preferences.themeMode.collectAsState(initial = 0)
    val pageTransitionMode by repository.preferences.pageTransitionMode.collectAsState(initial = 1)
    val linkOpenMode by repository.preferences.linkOpenMode.collectAsState(initial = 0)
    val linkModeFabEnabled by repository.preferences.linkModeFabEnabled.collectAsState(initial = false)
    val headingWeightOffset by repository.preferences.headingWeightOffset.collectAsState(initial = 0)
    val bodyWeightOffset by repository.preferences.bodyWeightOffset.collectAsState(initial = 0)
    val immersiveThemeEnabled by repository.preferences.immersiveThemeEnabled.collectAsState(initial = false)
    val analyticsEnabled by repository.preferences.analyticsEnabled.collectAsState(initial = true)
    var showThemeSheet by remember { mutableStateOf(false) }

    val hadCacheOnEnter = remember { HomeSessionCache.portal != null }
    var animateFeedEntrance by remember { mutableStateOf(!hadCacheOnEnter) }
    var feedGeneration by remember { mutableIntStateOf(0) }

    var portal by remember { mutableStateOf(HomeSessionCache.portal) }
    var exhibitionWorks by remember { mutableStateOf(HomeSessionCache.exhibitionWorks) }
    var enrichedHotNews by remember { mutableStateOf(HomeSessionCache.enrichedHotNews) }
    var wanderItems by remember { mutableStateOf(HomeSessionCache.wanderItems) }
    var petalPick by remember { mutableStateOf(HomeSessionCache.petalPick) }
    var streamCards by remember { mutableStateOf(HomeSessionCache.streamCards) }
    var heroArtworkUrl by remember { mutableStateOf(HomeSessionCache.heroArtworkUrl) }
    var heroArtworkPool by remember { mutableStateOf(HomeSessionCache.heroArtworkPool) }
    var heroTipText by remember { mutableStateOf(HomeSessionCache.heroTipText) }
    var isLoading by remember { mutableStateOf(HomeSessionCache.portal == null) }
    var isLoadingMoreCards by remember { mutableStateOf(false) }
    var diceSpinCount by remember { mutableIntStateOf(0) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    val listState = rememberLazyListState(
        initialFirstVisibleItemIndex = HomeSessionCache.scrollIndex,
        initialFirstVisibleItemScrollOffset = HomeSessionCache.scrollOffset
    )
    DisposableEffect(Unit) {
        onDispose {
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
                val portalDef = async { repository.fetchHomePortal() }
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

                val p = portalDef.await()
                val dynamicExhibition = exhibitionDef.await()
                val recentChanges = recentChangesDef.await()
                val wanderList = wanderDef.await()
                val freshlyFetchedArts = heroArtDef.await()
                val spotlightPage = spotlightDef.await()

                // Merge newly fetched wide-spectrum hero arts into the growing session pool
                val mergedArtPool = (freshlyFetchedArts + heroArtworkPool + p.officialWorks.mapNotNull { it.coverUrl })
                    .distinct()
                if (mergedArtPool.isNotEmpty()) heroArtworkPool = mergedArtPool

                portal = p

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

                // 2. Hot News & Live Community Activity Marquee: portal headlines + official updates + live recent edits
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

                // Pick a fresh suitable hero artwork that hasn't been shown recently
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

                heroTipText = enrichedHotNews.filter { it.text.take(34) != heroTipText }.randomOrNull()?.text?.take(34)
                    ?: p.hotNews.randomOrNull()?.text?.take(34)
                    ?: "探索幻想乡词条、原曲与官方设定"

                // Wide-spectrum randomized 漫游 parallax stack from live 分类:官方角色 (8 cards)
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

                // Reset lazy discovery queue — shuffle portal items and deprioritize recently seen cards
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
                HomeSessionCache.exhibitionWorks = exhibitionWorks
                HomeSessionCache.enrichedHotNews = enrichedHotNews
                HomeSessionCache.wanderItems = wanderItems
                HomeSessionCache.petalPick = petalPick
                HomeSessionCache.streamCards = streamCards
                HomeSessionCache.heroArtworkUrl = heroArtworkUrl
                HomeSessionCache.heroArtworkPool = heroArtworkPool
                HomeSessionCache.heroTipText = heroTipText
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
        // 1. Ground-truth MediaWiki categories first (prevents false matches like "登场角色" inside doujinshi descriptions)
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
        // 2. Strict description fallback (check concrete work/release types before character mentions)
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

                // 1. Mix in at most 1 queued official update (avoid repeating static homepage updates every batch)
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

                // 2. Mix in at most 1 queued doujin release so live random discovery dominates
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

                // 3. Fill remaining 4-6 slots with wide-spectrum live random THBWiki discovery!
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

    var showAllHotNewsSheet by remember { mutableStateOf(false) }

    val quickNavs = remember(onOpenExploreTab) {
        listOf(
            PortalQuickNav("官方角色", Icons.Rounded.Face) { onOpenExploreTab(0) },
            PortalQuickNav("官方游戏", Icons.Rounded.SportsEsports) { onOpenExploreTab(1) },
            PortalQuickNav("官方原曲", Icons.Rounded.MusicNote) { onOpenExploreTab(2) },
            PortalQuickNav("官方书籍", Icons.AutoMirrored.Rounded.MenuBook) { onOpenExploreTab(3) },
            PortalQuickNav("游戏对话", Icons.Rounded.ChatBubbleOutline) { onOpenExploreTab(4) },
            PortalQuickNav("歌词库", Icons.Rounded.Lyrics) { onOpenExploreTab(5) },
            PortalQuickNav("同人社团", Icons.Rounded.Groups) { onOpenExploreTab(6) },
            PortalQuickNav("同人专辑", Icons.Rounded.Album) { onOpenExploreTab(7) }
        )
    }

    fun sharePage(title: String) {
        val shareUrl = cc.thbwiki.reader.data.network.ThbWikiSiteConfig.articleUrl(title)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, title)
            putExtra(Intent.EXTRA_TEXT, "$title\n$shareUrl")
        }
        context.startActivity(Intent.createChooser(intent, "分享词条"))
    }

    val adaptive = cc.thbwiki.reader.ui.theme.rememberThbAdaptiveMetrics()

    LazyColumn(
        state = listState,
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(bottom = adaptive.bottomChromeClearance),
        verticalArrangement = Arrangement.spacedBy(22.dp)
    ) {
        // 1. Dynamic Taller Edge-to-Edge Hero (Ken Burns random artwork + drifting halos + integrated tip)
        item(key = "home_hero") {
            ImmersiveHomeHero(
                backdropUrl = heroArtworkUrl,
                tipText = heroTipText,
                quickNavs = quickNavs,
                diceSpinCount = diceSpinCount,
                onOpenSearch = onOpenSearch,
                onOpenThemePicker = { showThemeSheet = true },
                onRollRandom = {
                    diceSpinCount += 1
                    refresh()
                },
                sharedTransitionScope = sharedTransitionScope,
                animatedVisibilityScope = animatedVisibilityScope
            )
        }

        if (isLoading && portal == null) {
            item(key = "loading") {
                ExpressiveLoadingView(message = "少女祈祷中…")
            }
        } else if (errorMsg != null && portal == null) {
            item(key = "error") {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.4f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = errorMsg ?: "加载失败",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                        Spacer(Modifier.height(8.dp))
                        TextButton(onClick = { refresh() }) {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("重新加载")
                        }
                    }
                }
            }
        } else {
            val data = portal ?: HomePortalData()

            // 1.5 Event & Campaign Banner Carousel (模板:轮播 / .swiper-slide)
            if (data.banners.isNotEmpty()) {
                item(key = "home_event_banners") {
                    HomeEntranceReveal(key = "banners_$feedGeneration", animate = animateFeedEntrance, delayMs = 0) {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 20.dp),
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            items(data.banners, key = { it.imageUrl }) { banner ->
                                HomeEventBannerCard(
                                    banner = banner,
                                    isWide = adaptive.isMediumOrWider,
                                    onClick = {
                                        when {
                                            !banner.targetPage.isNullOrBlank() -> onOpenArticle(banner.targetPage)
                                            !banner.externalUrl.isNullOrBlank() -> runCatching {
                                                context.startActivity(
                                                    Intent(Intent.ACTION_VIEW, android.net.Uri.parse(banner.externalUrl))
                                                )
                                            }
                                        }
                                    }
                                )
                            }
                        }
                    }
                }
            }

            // 2. Pure Flowing Official Works Exhibition Carousel (newest releases + diverse official games/books/CDs)
            val carouselItems = exhibitionWorks.ifEmpty {
                data.officialWorks.map { ExhibitionWorkCardItem(badge = "官方新作", work = it) }
            }
            if (carouselItems.isNotEmpty()) {
                item(key = "official_works_carousel") {
                    HomeEntranceReveal(key = "works_$feedGeneration", animate = animateFeedEntrance, delayMs = 0) {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 20.dp),
                            horizontalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            items(carouselItems, key = { it.work.targetPage + it.work.title }) { item ->
                                ExhibitionWorkCard(
                                    work = item.work,
                                    badgeLabel = item.badge,
                                    onClick = { onOpenArticle(item.work.targetPage) }
                                )
                            }
                        }
                    }
                }
            }

            // 3. Hot News & Live Activity: Borderless Secondary/Tertiary Counter-Scrolling Marquee
            val activeHotNews = enrichedHotNews.ifEmpty { data.hotNews }
            if (activeHotNews.isNotEmpty()) {
                item(key = "hot_news_marquee") {
                    HomeEntranceReveal(key = "news_$feedGeneration", animate = animateFeedEntrance, delayMs = 70) {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 20.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.surface,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 13.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Rounded.TrendingUp,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSurface,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Text(
                                            text = "热点",
                                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }
                                Spacer(Modifier.weight(1f))
                                TextButton(onClick = { showAllHotNewsSheet = true }) {
                                    Text("全部")
                                }
                            }

                            DualOppositeMarquee(
                                items = activeHotNews,
                                onItemClick = { item -> item.targetPage?.let { onOpenArticle(it) } }
                            )
                        }
                    }
                }
            }

            // 4. Japanese-inspired Layered Parallax Stack ("漫游", randomized, borderless)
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

            // 5. MD3E Scallop Petal Showcase Card ("巡礼", randomized, borderless)
            petalPick?.let { pick ->
                item(key = "petal_showcase") {
                    HomeEntranceReveal(key = "petal_$feedGeneration", animate = animateFeedEntrance, delayMs = 180) {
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

            // 6. Lazy-Loaded Infinite Exploration Editorial Stream (up to 48 cards)
            // On Medium+ tablets, group editorial cards into balanced 2-column magazine rows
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

            // 7. Lazy Exploration Footer (loading indicator or end-of-session pill)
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
                            Surface(
                                onClick = {
                                    diceSpinCount += 1
                                    scope.launch { listState.animateScrollToItem(0) }
                                    refresh()
                                },
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Casino,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = "已探索 ${streamCards.size} 篇词条 · 开启新一轮漫游",
                                        style = MaterialTheme.typography.labelLarge,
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

    if (showAllHotNewsSheet) {
        val newsList = enrichedHotNews.ifEmpty { portal?.hotNews.orEmpty() }
        ModalBottomSheet(onDismissRequest = { showAllHotNewsSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .navigationBarsPadding(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "全部热点（${newsList.size}）",
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface
                )
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(380.dp)
                        .nestedScroll(rememberSmoothBottomSheetNestedScroll()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(bottom = 20.dp)
                ) {
                    itemsIndexed(newsList, key = { idx, item -> "${idx}_${item.text}" }) { _, item ->
                        Surface(
                            onClick = {
                                showAllHotNewsSheet = false
                                item.targetPage?.let { onOpenArticle(it) }
                            },
                            shape = RoundedCornerShape(18.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.TrendingUp,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = item.text,
                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showThemeSheet) {
        val themeSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showThemeSheet = false },
            sheetState = themeSheetState
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .nestedScroll(rememberSmoothBottomSheetNestedScroll())
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 22.dp, vertical = 14.dp)
                    .navigationBarsPadding(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                cc.thbwiki.reader.ui.theme.ThemeModeSelectorCard(
                    selectedMode = themeMode,
                    onSelect = { mode ->
                        scope.launch { repository.preferences.setThemeMode(mode) }
                    }
                )
                cc.thbwiki.reader.ui.theme.PageTransitionSelectorCard(
                    selectedMode = pageTransitionMode,
                    onSelect = { mode ->
                        scope.launch { repository.preferences.setPageTransitionMode(mode) }
                    }
                )
                cc.thbwiki.reader.ui.theme.LinkOpenModeSelectorCard(
                    selectedMode = linkOpenMode,
                    onSelect = { mode ->
                        scope.launch { repository.preferences.setLinkOpenMode(mode) }
                    },
                    fabEnabled = linkModeFabEnabled,
                    onFabEnabledChange = { enabled ->
                        scope.launch { repository.preferences.setLinkModeFabEnabled(enabled) }
                    }
                )
                cc.thbwiki.reader.ui.theme.DefaultLinkHandlingRow()
                ThemeColorSwatchRow(
                    selectedIndex = themeSeedIndex,
                    onSelect = { idx ->
                        scope.launch { repository.preferences.setThemeSeedIndex(idx) }
                    }
                )
                ImmersiveThemeToggleRow(
                    enabled = immersiveThemeEnabled,
                    onToggle = { enabled ->
                        scope.launch { repository.preferences.setImmersiveThemeEnabled(enabled) }
                    }
                )
                cc.thbwiki.reader.ui.theme.FontWeightMappingCard(
                    headingOffset = headingWeightOffset,
                    bodyOffset = bodyWeightOffset,
                    onHeadingOffsetChange = { offset ->
                        scope.launch { repository.preferences.setHeadingWeightOffset(offset) }
                    },
                    onBodyOffsetChange = { offset ->
                        scope.launch { repository.preferences.setBodyWeightOffset(offset) }
                    }
                )
                if (cc.thbwiki.reader.BuildConfig.ANALYTICS_ENABLED) {
                    AnalyticsToggleRow(
                        enabled = analyticsEnabled,
                        onToggle = { enabled ->
                            scope.launch { repository.preferences.setAnalyticsEnabled(enabled) }
                        }
                    )
                    DeveloperFeedbackCard()
                }
                DeveloperAboutCard()
                Text(
                    text = "本应用为第三方独立开发，非 THBWiki 官方客户端",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp, bottom = 8.dp)
                )
            }
        }
    }
}

@Composable
private fun ImmersiveHomeHero(
    backdropUrl: String?,
    tipText: String,
    quickNavs: List<PortalQuickNav>,
    diceSpinCount: Int,
    onOpenSearch: () -> Unit,
    onOpenThemePicker: () -> Unit,
    onRollRandom: () -> Unit,
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null
) {
    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary
    val tertiary = MaterialTheme.colorScheme.tertiary
    val primaryContainer = MaterialTheme.colorScheme.primaryContainer
    val diceRotation by animateFloatAsState(
        targetValue = diceSpinCount * 360f,
        animationSpec = tween(durationMillis = 520),
        label = "diceSpin"
    )

    val infinite = rememberInfiniteTransition(label = "heroMotion")
    val kenBurnsScale by infinite.animateFloat(
        initialValue = 1.06f,
        targetValue = 1.18f,
        animationSpec = infiniteRepeatable(
            animation = tween(18000, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "kenBurnsScale"
    )
    val orbDrift by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(12000, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "orbDrift"
    )

    val heroHazeState = rememberHazeState()

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(bottomStart = 36.dp, bottomEnd = 36.dp))
            .background(
                Brush.linearGradient(
                    colors = listOf(
                        primary.copy(alpha = 0.94f),
                        secondary.copy(alpha = 0.88f),
                        tertiary.copy(alpha = 0.84f)
                    )
                )
            )
    ) {
        // Random curated Touhou artwork backdrop with smooth crossfade + slow Ken Burns motion
        Crossfade(
            targetState = backdropUrl,
            animationSpec = tween(durationMillis = 620, easing = FastOutSlowInEasing),
            label = "heroBackdropCrossfade",
            modifier = Modifier
                .matchParentSize()
                .hazeSource(state = heroHazeState)
        ) { activeUrl ->
            if (!activeUrl.isNullOrBlank()) {
                val ctx = LocalContext.current
                Box(modifier = Modifier.fillMaxSize()) {
                    AsyncImage(
                        model = ImageRequest.Builder(ctx)
                            .data(activeUrl)
                            .crossfade(460)
                            .build(),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                scaleX = kenBurnsScale
                                scaleY = kenBurnsScale
                                translationX = (orbDrift - 0.5f) * 26f
                            }
                            .alpha(0.92f)
                    )
                    // Balanced velvet legibility scrim (Google Arts & Culture style) so white frosted glass pops on any artwork
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    0.0f to Color.Black.copy(alpha = 0.38f),
                                    0.42f to Color.Black.copy(alpha = 0.28f),
                                    0.76f to Color.Black.copy(alpha = 0.34f),
                                    1.0f to Color.Black.copy(alpha = 0.54f)
                                )
                            )
                    )
                }
            }
        }

        // Animated atmospheric light halos
        Canvas(modifier = Modifier.matchParentSize()) {
            val c1 = Offset(size.width * (0.12f + orbDrift * 0.16f), size.height * 0.2f)
            val c2 = Offset(size.width * (0.88f - orbDrift * 0.14f), size.height * 0.82f)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color.White.copy(alpha = 0.28f), Color.Transparent),
                    center = c1,
                    radius = size.width * 0.68f
                ),
                radius = size.width * 0.68f,
                center = c1
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(primaryContainer.copy(alpha = 0.36f), Color.Transparent),
                    center = c2,
                    radius = size.width * 0.6f
                ),
                radius = size.width * 0.6f,
                center = c2
            )
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(top = 14.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            // Top Brand Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onOpenThemePicker) {
                    Icon(
                        imageVector = Icons.Rounded.Palette,
                        contentDescription = "主题色",
                        tint = Color.White
                    )
                }

                Column(
                    modifier = Modifier.weight(1f),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TouhouSparkleIcon(size = 15.dp, color = Color.White.copy(alpha = 0.94f))
                        Spacer(Modifier.width(7.dp))
                        Text(
                            text = "THBWiki",
                            style = MaterialTheme.typography.headlineSmall.copy(
                                fontWeight = FontWeight.ExtraBold,
                                letterSpacing = (-0.2).sp
                            ),
                            color = Color.White
                        )
                    }
                    Text(
                        text = "东方Project 维基百科",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.86f)
                    )
                }

                IconButton(onClick = onRollRandom) {
                    Icon(
                        imageVector = Icons.Rounded.Casino,
                        contentDescription = "刷新主页随机内容",
                        tint = Color.White,
                        modifier = Modifier.graphicsLayer { rotationZ = diceRotation }
                    )
                }
            }

            // Google Arts & Culture style translucent frosted glass search pill & borderless chips
            val searchGlassStyle = remember {
                HazeStyle(
                    backgroundColor = Color(0xFF1A1A1E),
                    tint = HazeTint(Color.White.copy(alpha = 0.20f)),
                    blurRadius = 18.dp,
                    noiseFactor = 0.015f
                )
            }
            val pillGlassStyle = remember {
                HazeStyle(
                    backgroundColor = Color(0xFF1A1A1E),
                    tint = HazeTint(Color.White.copy(alpha = 0.24f)),
                    blurRadius = 16.dp,
                    noiseFactor = 0.015f
                )
            }
            val sharedSearchMod = if (sharedTransitionScope != null && animatedVisibilityScope != null) {
                with(sharedTransitionScope) {
                    Modifier.sharedBounds(
                        sharedContentState = rememberSharedContentState(key = "home_search_bar"),
                        animatedVisibilityScope = animatedVisibilityScope,
                        boundsTransform = { _, _ ->
                            androidx.compose.animation.core.spring(
                                dampingRatio = 0.86f,
                                stiffness = 360f
                            )
                        },
                        clipInOverlayDuringTransition = OverlayClip(CircleShape)
                    )
                }
            } else {
                Modifier
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                contentAlignment = Alignment.Center
            ) {
            Surface(
                onClick = onOpenSearch,
                shape = CircleShape,
                color = Color.Transparent,
                border = BorderStroke(
                    width = 1.1.dp,
                    brush = Brush.linearGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.68f),
                            primaryContainer.copy(alpha = 0.72f),
                            Color.White.copy(alpha = 0.52f)
                        )
                    )
                ),
                modifier = Modifier
                    .widthIn(max = 680.dp)
                    .fillMaxWidth()
                    .then(sharedSearchMod)
                    .clip(CircleShape)
            ) {
                Box {
                    Box(
                        modifier = Modifier
                            .matchParentSize()
                            .clip(CircleShape)
                            .claritySafeHazeBackdrop(
                                state = heroHazeState,
                                style = searchGlassStyle,
                                fallbackScrim = Color(0xFF1A1A1E).copy(alpha = 0.42f)
                            )
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = null,
                            tint = Color.White.copy(alpha = 0.94f),
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.width(12.dp))
                        Text(
                            text = "搜索角色、作品、原曲、对话…",
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                            color = Color.White.copy(alpha = 0.92f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
            }

            // Borderless translucent frosted glass quick navigation pills (Google Arts & Culture style)
            LazyRow(
                contentPadding = PaddingValues(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(quickNavs) { nav ->
                    Surface(
                        onClick = nav.action,
                        shape = CircleShape,
                        color = Color.Transparent,
                        modifier = Modifier.clip(CircleShape)
                    ) {
                        Box {
                            Box(
                                modifier = Modifier
                                    .matchParentSize()
                                    .clip(CircleShape)
                                    .claritySafeHazeBackdrop(
                                        state = heroHazeState,
                                        style = pillGlassStyle,
                                        fallbackScrim = Color(0xFF1A1A1E).copy(alpha = 0.44f)
                                    )
                            )
                            Row(
                                modifier = Modifier.padding(horizontal = 15.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = nav.icon,
                                    contentDescription = null,
                                    tint = Color.White.copy(alpha = 0.96f),
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = nav.label,
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                    color = Color.White.copy(alpha = 0.96f)
                                )
                            }
                        }
                    }
                }
            }

            // Integrated Ambient Tip Line inside the taller hero
            Text(
                text = tipText,
                style = MaterialTheme.typography.labelMedium,
                color = Color.White.copy(alpha = 0.88f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 24.dp)
            )
        }
    }
}

@Composable
private fun ExhibitionWorkCard(
    work: HomeOfficialWork,
    badgeLabel: String = "官方新作",
    onClick: () -> Unit
) {
    val primary = MaterialTheme.colorScheme.primary
    val tertiary = MaterialTheme.colorScheme.tertiary

    ExpressiveSpringCard(
        onClick = onClick,
        shape = RoundedCornerShape(30.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        borderColor = Color.Transparent,
        modifier = Modifier
            .width(296.dp)
            .height(340.dp)
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            if (!work.coverUrl.isNullOrBlank()) {
                AsyncImage(
                    model = work.coverUrl,
                    contentDescription = work.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.linearGradient(
                                listOf(primary.copy(alpha = 0.78f), tertiary.copy(alpha = 0.72f))
                            )
                        )
                )
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0.0f to Color.Black.copy(alpha = 0.08f),
                            0.42f to Color.Transparent,
                            0.70f to Color.Black.copy(alpha = 0.58f),
                            1.0f to Color.Black.copy(alpha = 0.88f)
                        )
                    )
            )

            Surface(
                shape = CircleShape,
                color = Color.Black.copy(alpha = 0.36f),
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(16.dp)
            ) {
                Text(
                    text = badgeLabel,
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = Color.White,
                    modifier = Modifier.padding(horizontal = 11.dp, vertical = 5.dp)
                )
            }

            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Text(
                    text = work.title,
                    style = MaterialTheme.typography.headlineSmall.copy(
                        fontWeight = FontWeight.Bold
                    ),
                    color = Color.White,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (work.summary.isNotBlank()) {
                    Text(
                        text = work.summary,
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.88f),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        lineHeight = 18.sp
                    )
                }
            }
        }
    }
}

@Composable
private fun HomeEventBannerCard(
    banner: HomeBannerSlide,
    isWide: Boolean,
    onClick: () -> Unit
) {
    val isExternal = banner.targetPage.isNullOrBlank() && !banner.externalUrl.isNullOrBlank()
    ExpressiveSpringCard(
        onClick = onClick,
        shape = RoundedCornerShape(24.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        borderColor = Color.Transparent,
        modifier = Modifier
            .width(if (isWide) 356.dp else 308.dp)
            .height(if (isWide) 148.dp else 132.dp)
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            AsyncImage(
                model = banner.imageUrl,
                contentDescription = banner.title.ifBlank { "站内活动横幅" },
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            if (banner.title.isNotBlank() || isExternal) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                0.0f to Color.Transparent,
                                0.55f to Color.Transparent,
                                1.0f to Color.Black.copy(alpha = 0.72f)
                            )
                        )
                )
            }
            if (isExternal) {
                Surface(
                    shape = CircleShape,
                    color = Color.Black.copy(alpha = 0.44f),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(10.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(12.dp)
                        )
                        Text(
                            text = "专题",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White
                        )
                    }
                }
            }
            if (banner.title.isNotBlank()) {
                Text(
                    text = banner.title,
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(horizontal = 14.dp, vertical = 10.dp)
                )
            }
        }
    }
}
