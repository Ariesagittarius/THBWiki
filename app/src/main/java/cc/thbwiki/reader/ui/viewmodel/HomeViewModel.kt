package cc.thbwiki.reader.ui.viewmodel

import androidx.compose.runtime.Immutable
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import cc.thbwiki.reader.data.classifier.ArticleClassificationAdapters
import cc.thbwiki.reader.data.model.HomeBannerScheduleEngine
import cc.thbwiki.reader.data.model.HomeDoujinItem
import cc.thbwiki.reader.data.model.HomeNewsItem
import cc.thbwiki.reader.data.model.HomeOfficialUpdate
import cc.thbwiki.reader.data.model.HomeOfficialWork
import cc.thbwiki.reader.data.model.HomePortalData
import cc.thbwiki.reader.data.model.HomeScheduledBanner
import cc.thbwiki.reader.data.model.RecentChangeItem
import cc.thbwiki.reader.data.model.WikiPageSummary
import cc.thbwiki.reader.data.repository.HomeFeedGateway
import cc.thbwiki.reader.domain.classifier.WikiEntityCategory
import cc.thbwiki.reader.ui.components.ParallaxWanderItem
import cc.thbwiki.reader.ui.screens.home.ExhibitionWorkCardItem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@Immutable
data class HomeStreamCard(
    val id: String,
    val badge: String,
    val title: String,
    val subtitle: String,
    val targetPage: String,
    val imageUrl: String?
)

@Immutable
data class HomeUiState(
    val portal: HomePortalData? = null,
    val scheduledBanners: List<HomeScheduledBanner> = emptyList(),
    val bannerClockMillis: Long = System.currentTimeMillis(),
    val exhibitionWorks: List<ExhibitionWorkCardItem> = emptyList(),
    val enrichedHotNews: List<HomeNewsItem> = emptyList(),
    val latestRecentChange: RecentChangeItem? = null,
    val wanderItems: List<ParallaxWanderItem> = emptyList(),
    val petalPick: HomeOfficialWork? = null,
    val streamCards: List<HomeStreamCard> = emptyList(),
    val heroArtworkUrl: String? = null,
    val heroArtworkPool: List<String> = emptyList(),
    val heroTipText: String = "探索幻想乡词条、原曲与官方设定",
    val heroTipTargetPage: String? = null,
    val isLoading: Boolean = true,
    val isLoadingMoreCards: Boolean = false,
    val diceSpinCount: Int = 0,
    val errorMsg: String? = null,
    val animateFeedEntrance: Boolean = true,
    val feedGeneration: Int = 0,
    val allNewsSheetTab: Int? = null,
    val scrollIndex: Int = 0,
    val scrollOffset: Int = 0
)

sealed interface HomeUiEffect {
    data class ShareArticle(val title: String) : HomeUiEffect
    data class ScrollToTop(val smooth: Boolean) : HomeUiEffect
}

class HomeViewModel(
    private val gateway: HomeFeedGateway,
    private val savedStateHandle: SavedStateHandle
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        HomeUiState(
            allNewsSheetTab = savedStateHandle.get<Int>(KEY_ALL_NEWS_TAB)?.takeIf { it >= 0 },
            scrollIndex = savedStateHandle.get<Int>(KEY_SCROLL_INDEX) ?: 0,
            scrollOffset = savedStateHandle.get<Int>(KEY_SCROLL_OFFSET) ?: 0
        )
    )
    val uiState: StateFlow<HomeUiState> = _uiState.asStateFlow()

    private val _effects = ThbEventChannel<HomeUiEffect>()
    val effects = _effects.events

    private var refreshJob: Job? = null
    private var loadMoreJob: Job? = null

    private var pendingUpdates: MutableList<HomeOfficialUpdate> = mutableListOf()
    private var pendingDoujin: MutableList<HomeDoujinItem> = mutableListOf()
    private var seenTargets: MutableSet<String> = mutableSetOf()
    private val recentHeroUrls = ArrayDeque<String>()
    private val recentExhibitionTargets = ArrayDeque<String>()
    private val recentWanderTargets = ArrayDeque<String>()
    private val recentPetalTargets = ArrayDeque<String>()
    private val recentStreamTargets = ArrayDeque<String>()
    private var refreshCount = 0

    private val fallbackCharacterRegions = mapOf(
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

    init {
        refresh()
    }

    fun onResumeClockTick() {
        _uiState.update { it.copy(bannerClockMillis = System.currentTimeMillis()) }
    }

    fun saveScrollPosition(index: Int, offset: Int) {
        savedStateHandle[KEY_SCROLL_INDEX] = index
        savedStateHandle[KEY_SCROLL_OFFSET] = offset
        _uiState.update { it.copy(scrollIndex = index, scrollOffset = offset) }
    }

    fun setAllNewsSheetTab(tab: Int?) {
        if (tab == null) {
            savedStateHandle.remove<Int>(KEY_ALL_NEWS_TAB)
        } else {
            savedStateHandle[KEY_ALL_NEWS_TAB] = tab
        }
        _uiState.update { it.copy(allNewsSheetTab = tab) }
    }

    fun sharePage(title: String) {
        _effects.trySend(HomeUiEffect.ShareArticle(title))
    }

    fun rollRandom(scrollToTop: Boolean = false, reduceMotion: Boolean = false) {
        _uiState.update { it.copy(diceSpinCount = it.diceSpinCount + 1) }
        if (scrollToTop) {
            _effects.trySend(HomeUiEffect.ScrollToTop(smooth = !reduceMotion))
        }
        refresh()
    }

    fun markEntranceConsumed() {
        if (_uiState.value.animateFeedEntrance) {
            _uiState.update { it.copy(animateFeedEntrance = false) }
        }
    }

    fun refresh() {
        refreshJob?.cancel()
        loadMoreJob?.cancel()
        refreshJob = viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, isLoadingMoreCards = false, errorMsg = null) }
            try {
                coroutineScope {
                    refreshCount += 1
                    val portalDef = async { gateway.fetchHomePortalSnapshot() }
                    val exhibitionDef = async {
                        gateway.fetchOfficialExhibitionWorks(
                            count = 7,
                            excludeTitles = recentExhibitionTargets.toSet()
                        )
                    }
                    val recentChangesDef = async {
                        runCatching { gateway.fetchRecentChanges(limit = 28) }.getOrDefault(emptyList())
                    }
                    val wanderDef = async {
                        gateway.fetchRandomWanderCharacters(
                            count = 8,
                            excludeTitles = recentWanderTargets.toSet(),
                            fallbackTitles = fallbackCharacterRegions.keys.toList()
                        )
                    }
                    val heroArtDef = async {
                        gateway.fetchCuratedHeroArtworks(
                            excludeUrls = recentHeroUrls.toSet()
                        )
                    }
                    val spotlightDef = async {
                        gateway.fetchRandomSpotlightPage(
                            excludeTitles = recentPetalTargets.toSet()
                        )
                    }

                    val snapshot = portalDef.await()
                    val p = snapshot.portal
                    val dynamicExhibition = exhibitionDef.await()
                    val recentChanges = recentChangesDef.await()
                    val wanderList = wanderDef.await()
                    val freshlyFetchedArts = heroArtDef.await()
                    val spotlightPage = spotlightDef.await()

                    val prevPool = _uiState.value.heroArtworkPool
                    val prevHero = _uiState.value.heroArtworkUrl
                    val prevTip = _uiState.value.heroTipText

                    val mergedArtPool = (freshlyFetchedArts + prevPool + p.officialWorks.mapNotNull { it.coverUrl })
                        .distinct()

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
                    val nextExhibitionWorks = (portalWorkItems.take(2) + extraWorkItems + portalWorkItems.drop(2))
                        .distinctBy { it.work.targetPage }
                        .take(10)
                    recordRecent(recentExhibitionTargets, extraWorkItems.map { it.work.targetPage }, 36)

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
                        .filter { rc -> rc.namespace == 0 && gateway.isSafeDiscoveryTitle(rc.title) }
                        .distinctBy { it.title }
                        .shuffled()
                        .take(8)
                        .forEach { rc ->
                            hotCandidates += HomeNewsItem(
                                text = "近期活跃 · ${rc.title}",
                                targetPage = rc.title
                            )
                        }
                    val nextHotNews = hotCandidates.distinctBy { it.targetPage ?: it.text }.take(18)
                    val nextLatestRc = recentChanges.firstOrNull { gateway.isSafeDiscoveryTitle(it.title) }
                        ?: recentChanges.firstOrNull()

                    val freshArtCandidates = freshlyFetchedArts.filter {
                        it != prevHero && it !in recentHeroUrls
                    }.ifEmpty {
                        mergedArtPool.filter { it != prevHero && it !in recentHeroUrls }
                    }.ifEmpty {
                        mergedArtPool.filter { it != prevHero }
                    }.ifEmpty {
                        mergedArtPool
                    }
                    val freshArt = freshArtCandidates.randomOrNull()
                    freshArt?.let { recordRecent(recentHeroUrls, listOf(it), 24) }

                    val pickedTip = nextHotNews.filter { it.text.take(34) != prevTip }.randomOrNull()
                        ?: p.hotNews.randomOrNull()
                    val nextTipText = pickedTip?.text?.take(34) ?: "探索幻想乡词条、原曲与官方设定"

                    val nextWander = wanderList.map { s ->
                        ParallaxWanderItem(
                            kicker = resolveWanderKicker(s),
                            title = s.displayTitle,
                            targetPage = s.title,
                            summary = s.description,
                            imageUrl = s.thumbnailUrl
                        )
                    }
                    recordRecent(recentWanderTargets, nextWander.map { it.targetPage }, 60)

                    val spotlightCandidate = spotlightPage?.let { s ->
                        HomeOfficialWork(
                            title = s.displayTitle,
                            targetPage = s.title,
                            coverUrl = s.thumbnailUrl,
                            summary = s.description
                        )
                    }
                    val fallbackWorks = p.officialWorks.filterNot { it.targetPage in recentPetalTargets }
                    val nextPetal = spotlightCandidate ?: fallbackWorks.randomOrNull() ?: p.officialWorks.randomOrNull()
                    nextPetal?.let { recordRecent(recentPetalTargets, listOf(it.targetPage), 30) }

                    val recentStream = recentStreamTargets.toSet()
                    pendingUpdates = p.officialUpdates
                        .filterNot { it.targetPage in recentStream }
                        .ifEmpty { p.officialUpdates }
                        .shuffled()
                        .toMutableList()
                    pendingDoujin = p.doujinReleases
                        .filterNot { it.targetPage in recentStream }
                        .ifEmpty { p.doujinReleases }
                        .shuffled()
                        .toMutableList()
                    seenTargets = mutableSetOf<String>().apply {
                        addAll(nextExhibitionWorks.map { it.work.targetPage })
                        addAll(nextWander.map { it.targetPage })
                        nextPetal?.let { add(it.targetPage) }
                    }

                    _uiState.update { cur ->
                        cur.copy(
                            portal = p,
                            scheduledBanners = snapshot.scheduledBanners,
                            bannerClockMillis = System.currentTimeMillis(),
                            exhibitionWorks = nextExhibitionWorks,
                            enrichedHotNews = nextHotNews,
                            latestRecentChange = nextLatestRc,
                            wanderItems = nextWander,
                            petalPick = nextPetal,
                            streamCards = emptyList(),
                            heroArtworkUrl = freshArt,
                            heroArtworkPool = mergedArtPool.ifEmpty { cur.heroArtworkPool },
                            heroTipText = nextTipText,
                            heroTipTargetPage = pickedTip?.targetPage,
                            isLoading = false,
                            errorMsg = null,
                            animateFeedEntrance = true,
                            feedGeneration = cur.feedGeneration + 1
                        )
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        errorMsg = t.message ?: "网络连接失败，请稍后重试"
                    )
                }
            }
        }
    }

    fun loadNextStreamBatch() {
        val state = _uiState.value
        if (state.isLoadingMoreCards || state.isLoading || state.portal == null) return
        if (state.streamCards.size >= MAX_HOME_STREAM_CARDS) return

        loadMoreJob?.cancel()
        loadMoreJob = viewModelScope.launch {
            _uiState.update { it.copy(isLoadingMoreCards = true) }
            try {
                val batch = mutableListOf<HomeStreamCard>()
                val batchStartIdx = _uiState.value.streamCards.size

                val takeUpdateCount = if (refreshCount <= 1 || kotlin.random.Random.nextBoolean()) 1 else 0
                val updSlice = pendingUpdates.take(takeUpdateCount)
                if (updSlice.isNotEmpty()) {
                    pendingUpdates.removeAll(updSlice.toSet())
                    val titles = updSlice.map { it.targetPage }.distinct()
                    val summaries = runCatching {
                        gateway.fetchFeaturedPages(titles)
                    }.getOrDefault(emptyList()).associateBy { it.title }
                    updSlice.forEachIndexed { idx, upd ->
                        if (seenTargets.add(upd.targetPage)) {
                            val s = summaries[upd.targetPage]
                            batch += HomeStreamCard(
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

                val djSlice = pendingDoujin.take(1)
                if (djSlice.isNotEmpty()) {
                    pendingDoujin.removeAll(djSlice.toSet())
                    djSlice.forEachIndexed { idx, d ->
                        if (seenTargets.add(d.targetPage)) {
                            batch += HomeStreamCard(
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
                    val exclude = seenTargets + recentStreamTargets
                    val discovered = gateway.fetchHomeDiscoveryBatch(
                        count = needed,
                        excludeTitles = exclude
                    )
                    discovered.forEachIndexed { idx, s ->
                        if (seenTargets.add(s.title)) {
                            batch += HomeStreamCard(
                                id = "exp_${batchStartIdx}_${idx}_${s.title}",
                                badge = inferHomeDiscoveryBadge(s),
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
                    recordRecent(recentStreamTargets, shuffledBatch.map { it.targetPage }, 120)
                    _uiState.update { cur ->
                        val remaining = (MAX_HOME_STREAM_CARDS - cur.streamCards.size).coerceAtLeast(0)
                        cur.copy(
                            streamCards = cur.streamCards + shuffledBatch.take(remaining),
                            isLoadingMoreCards = false
                        )
                    }
                } else {
                    _uiState.update { it.copy(isLoadingMoreCards = false) }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                _uiState.update { it.copy(isLoadingMoreCards = false) }
            }
        }
    }

    private fun resolveWanderKicker(summary: WikiPageSummary): String {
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

    private fun recordRecent(queue: ArrayDeque<String>, items: Collection<String>, maxSize: Int) {
        items.forEach { item ->
            if (item.isNotBlank()) {
                queue.remove(item)
                queue.addLast(item)
                while (queue.size > maxSize) queue.removeFirst()
            }
        }
    }

    companion object {
        const val MAX_HOME_STREAM_CARDS = 48
        private const val KEY_ALL_NEWS_TAB = "home_all_news_tab"
        private const val KEY_SCROLL_INDEX = "home_scroll_index"
        private const val KEY_SCROLL_OFFSET = "home_scroll_offset"

        fun inferHomeDiscoveryBadge(summary: WikiPageSummary): String {
            return when (ArticleClassificationAdapters.classifySummary(summary).category) {
                WikiEntityCategory.OFFICIAL_GAME -> "官方游戏"
                WikiEntityCategory.DOUJIN_GAME -> "同人游戏"
                WikiEntityCategory.CHARACTER -> "登场角色"
                WikiEntityCategory.REAL_PERSON -> "相关人物"
                WikiEntityCategory.CIRCLE -> "同人社团"
                WikiEntityCategory.OFFICIAL_ALBUM -> "官方专辑"
                WikiEntityCategory.DOUJIN_ALBUM -> "同人专辑"
                WikiEntityCategory.MUSIC_TRACK,
                WikiEntityCategory.LYRICS,
                WikiEntityCategory.AUDIO_FILE -> "音乐词条"
                WikiEntityCategory.OFFICIAL_PUBLICATION -> "官方出版"
                WikiEntityCategory.DOUJIN_PUBLICATION -> "同人志"
                WikiEntityCategory.EVENT -> "展会活动"
                WikiEntityCategory.SPELL_CARD -> "符卡图鉴"
                WikiEntityCategory.LOCATION -> "幻想乡地理"
                WikiEntityCategory.LORE_SETTING -> "设定资料"
                WikiEntityCategory.GAME_DIALOGUE -> "游戏对话"
                WikiEntityCategory.OMAKE_DOC -> "附带文档"
                WikiEntityCategory.CATEGORY_INDEX,
                WikiEntityCategory.DISAMBIGUATION,
                WikiEntityCategory.USER_PAGE,
                WikiEntityCategory.SITE_DOC_HELP,
                WikiEntityCategory.SITE_COMMUNITY,
                WikiEntityCategory.FLOW_DISCUSSION,
                WikiEntityCategory.TALK_PAGE,
                WikiEntityCategory.MEDIA_FILE,
                WikiEntityCategory.GENERAL_ARTICLE -> "幻想乡词条"
            }
        }
    }
}
