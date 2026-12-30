package cc.thbwiki.reader.ui.components.templates.eventworks

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.CalendarToday
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Festival
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.Storefront
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cc.thbwiki.reader.ThbWikiApp
import cc.thbwiki.reader.data.directory.eventworks.EventSummary
import cc.thbwiki.reader.data.directory.eventworks.EventWorkCategory
import cc.thbwiki.reader.data.directory.eventworks.EventWorkItem
import cc.thbwiki.reader.data.directory.eventworks.EventWorksDirectoryPayload
import cc.thbwiki.reader.data.directory.eventworks.EventWorksPageMode
import cc.thbwiki.reader.data.directory.eventworks.EventWorksRepository
import cc.thbwiki.reader.data.network.ThbWikiSiteConfig
import cc.thbwiki.reader.ui.components.ExpressiveExternalLinkChipGroup
import cc.thbwiki.reader.ui.components.ExternalLinkExtractor
import cc.thbwiki.reader.ui.components.rememberSmoothBottomSheetNestedScroll
import cc.thbwiki.reader.ui.theme.LocalThbReduceMotion
import cc.thbwiki.reader.data.settings.ContentRatingLevel
import cc.thbwiki.reader.ui.components.RatedImageGate
import coil.compose.AsyncImage
import kotlinx.coroutines.async
import kotlinx.coroutines.launch

/**
 * Native Material 3 Expressive directory renderer for Family A:
 * `展会作品列表`, `展会同人志列表`, and `展会专辑列表`.
 *
 * Replaces 5,000-row `#urlget` HTML tables with direct SMW `action=ask` JSON queries,
 * paginated lazy loading (`limit=60`), cached event switcher sheet, and instant local filtering.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EventWorksDirectoryView(
    payload: EventWorksDirectoryPayload,
    onWikiLinkClick: (String) -> Unit,
    onExternalLinkClick: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val appHttpClient = remember(context) {
        (context.applicationContext as? ThbWikiApp)?.okHttpClient
    }
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val reduceMotion = LocalThbReduceMotion.current

    var selectedEventId by rememberSaveable(payload.mode.name, payload.initialEventId) {
        mutableStateOf(payload.initialEventId)
    }
    var activeCategoryName by rememberSaveable(payload.mode.name, payload.initialEventId) {
        mutableStateOf(payload.mode.defaultCategory.name)
    }
    val activeCategory = remember(activeCategoryName) {
        EventWorkCategory.entries.firstOrNull { it.name == activeCategoryName } ?: payload.mode.defaultCategory
    }
    var userPinnedCategory by rememberSaveable(payload.mode.name, selectedEventId) {
        mutableStateOf(payload.mode != EventWorksPageMode.ALL_WORKS)
    }
    var showEventPickerSheet by remember { mutableStateOf(false) }

    // Event catalog state (shared between inline picker and ModalBottomSheet switcher)
    val initialCachedEvents = remember { EventWorksRepository.getCachedEventsSnapshot() }
    var events by remember {
        mutableStateOf(
            initialCachedEvents.events.ifEmpty { payload.fallbackEvents }
        )
    }
    var eventsHasMore by remember { mutableStateOf(initialCachedEvents.hasMore) }
    var isLoadingEvents by remember { mutableStateOf(false) }
    var isLoadingMoreEvents by remember { mutableStateOf(false) }
    var eventsError by remember { mutableStateOf<String?>(null) }

    // Selected event detail & per-category works state
    var selectedEventInfo by remember(selectedEventId) {
        mutableStateOf(selectedEventId?.let { EventWorksRepository.getCachedEventInfo(it) })
    }
    var isLoadingEventInfo by remember(selectedEventId) { mutableStateOf(false) }

    val categoryWorks = remember(selectedEventId) {
        mutableStateMapOf<EventWorkCategory, List<EventWorkItem>>().apply {
            val evId = selectedEventId
            if (evId != null) {
                EventWorkCategory.entries.forEach { cat ->
                    EventWorksRepository.getCachedWorks(evId, cat)?.let { put(cat, it.items) }
                }
            }
        }
    }
    val categoryHasMore = remember(selectedEventId) {
        mutableStateMapOf<EventWorkCategory, Boolean>().apply {
            val evId = selectedEventId
            if (evId != null) {
                EventWorkCategory.entries.forEach { cat ->
                    EventWorksRepository.getCachedWorks(evId, cat)?.let { put(cat, it.hasMore) }
                }
            }
        }
    }
    val categoryLoading = remember(selectedEventId) { mutableStateMapOf<EventWorkCategory, Boolean>() }
    val categoryLoadingMore = remember(selectedEventId) { mutableStateMapOf<EventWorkCategory, Boolean>() }
    val categoryError = remember(selectedEventId) { mutableStateMapOf<EventWorkCategory, String?>() }

    // Local instant filter state for active works list
    var workSearchQuery by rememberSaveable(selectedEventId, activeCategory.name) { mutableStateOf("") }
    var selectedTypeFilter by rememberSaveable(selectedEventId, activeCategory.name) { mutableStateOf<String?>(null) }
    var selectedCircleFilter by rememberSaveable(selectedEventId, activeCategory.name) { mutableStateOf<String?>(null) }
    var visibleWorkLimit by rememberSaveable(selectedEventId, activeCategory.name) { mutableIntStateOf(30) }

    fun loadInitialEvents(forceRefresh: Boolean = false) {
        if (isLoadingEvents) return
        scope.launch {
            isLoadingEvents = true
            eventsError = null
            EventWorksRepository.fetchEventsPage(
                loadMore = false,
                forceRefresh = forceRefresh,
                client = appHttpClient
            ).onSuccess { page ->
                events = page.events
                eventsHasMore = page.hasMore
                isLoadingEvents = false
            }.onFailure { err ->
                eventsError = err.message ?: "展会目录加载失败"
                isLoadingEvents = false
            }
        }
    }

    fun loadMoreEvents() {
        if (isLoadingMoreEvents || !eventsHasMore) return
        scope.launch {
            isLoadingMoreEvents = true
            EventWorksRepository.fetchEventsPage(
                loadMore = true,
                forceRefresh = false,
                client = appHttpClient
            ).onSuccess { page ->
                events = page.events
                eventsHasMore = page.hasMore
                isLoadingMoreEvents = false
            }.onFailure {
                isLoadingMoreEvents = false
            }
        }
    }

    fun loadCategoryWorks(
        evId: String,
        cat: EventWorkCategory,
        loadMore: Boolean = false,
        forceRefresh: Boolean = false
    ) {
        if (loadMore && categoryLoadingMore[cat] == true) return
        if (!loadMore && categoryLoading[cat] == true) return
        scope.launch {
            if (loadMore) {
                categoryLoadingMore[cat] = true
            } else {
                categoryLoading[cat] = true
                categoryError[cat] = null
            }
            EventWorksRepository.fetchWorksPage(
                rawEventId = evId,
                category = cat,
                loadMore = loadMore,
                forceRefresh = forceRefresh,
                client = appHttpClient
            ).onSuccess { bucket ->
                categoryWorks[cat] = bucket.items
                categoryHasMore[cat] = bucket.hasMore
                categoryLoading[cat] = false
                categoryLoadingMore[cat] = false
                categoryError[cat] = null
            }.onFailure { err ->
                categoryLoading[cat] = false
                categoryLoadingMore[cat] = false
                if (!loadMore) {
                    categoryError[cat] = err.message ?: "作品数据拉取失败"
                }
            }
        }
    }

    // Load events catalog when entering picker view or opening switcher sheet
    LaunchedEffect(selectedEventId, showEventPickerSheet) {
        val needEvents = selectedEventId == null || showEventPickerSheet
        if (needEvents && EventWorksRepository.getCachedEventsSnapshot().events.isEmpty() && !isLoadingEvents) {
            loadInitialEvents(forceRefresh = false)
        }
    }

    // Load selected event info + initial category works
    LaunchedEffect(selectedEventId) {
        val evId = selectedEventId ?: return@LaunchedEffect
        isLoadingEventInfo = true
        if (categoryWorks[activeCategory] == null) {
            categoryLoading[activeCategory] = true
            categoryError[activeCategory] = null
        }
        val infoDeferred = async {
            EventWorksRepository.fetchEventInfo(evId, client = appHttpClient)
        }
        val activeDeferred = async {
            EventWorksRepository.fetchWorksPage(evId, activeCategory, client = appHttpClient)
        }
        // On ALL_WORKS mode, prefetch sibling categories in parallel so tab counts & smart tab switching feel instant
        val siblingDeferreds = if (payload.mode == EventWorksPageMode.ALL_WORKS) {
            EventWorkCategory.entries
                .filter { it != activeCategory }
                .associateWith { cat ->
                    async { EventWorksRepository.fetchWorksPage(evId, cat, client = appHttpClient) }
                }
        } else {
            emptyMap()
        }

        infoDeferred.await().onSuccess { selectedEventInfo = it }
        isLoadingEventInfo = false

        activeDeferred.await()
            .onSuccess { bucket ->
                categoryWorks[activeCategory] = bucket.items
                categoryHasMore[activeCategory] = bucket.hasMore
                categoryLoading[activeCategory] = false
                categoryError[activeCategory] = null
            }
            .onFailure { err ->
                categoryLoading[activeCategory] = false
                categoryError[activeCategory] = err.message ?: "作品加载失败"
            }

        if (siblingDeferreds.isNotEmpty()) {
            siblingDeferreds.forEach { (cat, def) ->
                def.await().onSuccess { bucket ->
                    categoryWorks[cat] = bucket.items
                    categoryHasMore[cat] = bucket.hasMore
                }
            }
            // If ALL_WORKS mode landed on an empty tab while another category has items, auto-focus first non-empty
            if (!userPinnedCategory && categoryWorks[activeCategory].orEmpty().isEmpty()) {
                val firstNonEmpty = EventWorkCategory.entries.firstOrNull {
                    categoryWorks[it].orEmpty().isNotEmpty()
                }
                if (firstNonEmpty != null) {
                    activeCategoryName = firstNonEmpty.name
                }
            }
        }
    }

    // Lazy-load newly tapped category tab on demand
    LaunchedEffect(selectedEventId, activeCategory) {
        val evId = selectedEventId ?: return@LaunchedEffect
        if (evId.isBlank()) return@LaunchedEffect
        if (categoryWorks[activeCategory] == null && categoryLoading[activeCategory] != true) {
            loadCategoryWorks(evId, activeCategory, loadMore = false, forceRefresh = false)
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .animateContentSize(
                animationSpec = if (reduceMotion) snap() else MaterialTheme.motionScheme.defaultSpatialSpec()
            ),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        AnimatedContent(
            targetState = selectedEventId,
            transitionSpec = {
                if (reduceMotion) {
                    fadeIn(snap()) togetherWith fadeOut(snap())
                } else {
                    fadeIn(tween(200)) togetherWith fadeOut(tween(150))
                }
            },
            label = "event_works_mode_transition"
        ) { currentEventId ->
            if (currentEventId == null) {
                EventPickerPanel(
                    mode = payload.mode,
                    events = events,
                    hasMore = eventsHasMore,
                    isLoading = isLoadingEvents,
                    isLoadingMore = isLoadingMoreEvents,
                    errorMessage = eventsError,
                    httpClient = appHttpClient,
                    onRetry = { loadInitialEvents(forceRefresh = true) },
                    onLoadMore = { loadMoreEvents() },
                    onSelectEvent = { ev ->
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        selectedEventInfo = ev
                        selectedEventId = ev.eventId
                    },
                    onOpenInBrowser = {
                        onExternalLinkClick(ThbWikiSiteConfig.articleUrl(payload.mode.canonicalTitle))
                    }
                )
            } else {
                val itemsForTab = categoryWorks[activeCategory].orEmpty()
                val isTabLoading = categoryLoading[activeCategory] == true && itemsForTab.isEmpty()
                val tabHasMore = categoryHasMore[activeCategory] == true
                val isTabLoadingMore = categoryLoadingMore[activeCategory] == true
                val tabError = categoryError[activeCategory]

                val availableTypes = remember(itemsForTab) {
                    val tags = LinkedHashSet<String>()
                    itemsForTab.forEach { w ->
                        w.types.forEach { if (it.isNotBlank()) tags += it }
                        if (w.ageRating.isNotBlank()) tags += w.ageRating
                    }
                    tags.toList()
                }

                val filteredItems = remember(
                    itemsForTab,
                    workSearchQuery,
                    selectedTypeFilter,
                    selectedCircleFilter
                ) {
                    val q = workSearchQuery.trim().lowercase()
                    itemsForTab.filter { item ->
                        val typeOk = selectedTypeFilter == null ||
                            selectedTypeFilter in item.types ||
                            item.ageRating == selectedTypeFilter
                        val circleOk = selectedCircleFilter == null ||
                            item.circles.any { it.equals(selectedCircleFilter, ignoreCase = true) }
                        val queryOk = q.isEmpty() ||
                            item.displayTitle.lowercase().contains(q) ||
                            item.secondaryTitle.lowercase().contains(q) ||
                            item.pageTitle.lowercase().contains(q) ||
                            item.circles.any { it.lowercase().contains(q) } ||
                            item.catalogNumber.lowercase().contains(q) ||
                            item.types.any { it.lowercase().contains(q) }
                        typeOk && circleOk && queryOk
                    }
                }

                val effectiveLimit = if (
                    workSearchQuery.isNotBlank() ||
                    selectedTypeFilter != null ||
                    selectedCircleFilter != null
                ) {
                    filteredItems.size
                } else {
                    visibleWorkLimit
                }
                val visibleItems = remember(filteredItems, effectiveLimit) {
                    filteredItems.take(effectiveLimit)
                }

                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    // 1. MD3E Event Info Hero Card
                    EventInfoHeroCard(
                        eventId = currentEventId,
                        eventInfo = selectedEventInfo,
                        isLoadingInfo = isLoadingEventInfo,
                        loadedCategoryCount = itemsForTab.size,
                        hasMoreInCategory = tabHasMore,
                        activeCategory = activeCategory,
                        onSwitchEventClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            showEventPickerSheet = true
                        },
                        onOpenEventPage = {
                            val target = selectedEventInfo?.eventId ?: currentEventId
                            onWikiLinkClick(target)
                        }
                    )

                    // 2. MD3E PrimaryTabRow across all work categories
                    val selectedTabIndex = EventWorkCategory.entries.indexOf(activeCategory).coerceAtLeast(0)
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                    ) {
                        PrimaryTabRow(
                            selectedTabIndex = selectedTabIndex,
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                            divider = {}
                        ) {
                            EventWorkCategory.entries.forEach { cat ->
                                val cachedList = categoryWorks[cat]
                                val cachedMore = categoryHasMore[cat] == true
                                val countSuffix = when {
                                    cachedList == null -> ""
                                    cachedMore -> " ${cachedList.size}+"
                                    else -> " ${cachedList.size}"
                                }
                                Tab(
                                    selected = cat == activeCategory,
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        userPinnedCategory = true
                                        activeCategoryName = cat.name
                                    },
                                    text = {
                                        Text(
                                            text = "${cat.shortLabel}$countSuffix",
                                            style = MaterialTheme.typography.labelLarge.copy(
                                                fontWeight = if (cat == activeCategory) FontWeight.Bold else FontWeight.Medium
                                            ),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                )
                            }
                        }
                    }

                    // 3. Instant Local Search + Type & Circle Filters
                    if (itemsForTab.isNotEmpty() || workSearchQuery.isNotEmpty()) {
                        OutlinedTextField(
                            value = workSearchQuery,
                            onValueChange = { workSearchQuery = it },
                            singleLine = true,
                            shape = CircleShape,
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.Search,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(19.dp)
                                )
                            },
                            trailingIcon = {
                                AnimatedVisibility(
                                    visible = workSearchQuery.isNotEmpty(),
                                    enter = fadeIn(if (reduceMotion) snap() else MaterialTheme.motionScheme.fastEffectsSpec()),
                                    exit = fadeOut(if (reduceMotion) snap() else MaterialTheme.motionScheme.fastEffectsSpec())
                                ) {
                                    IconButton(onClick = { workSearchQuery = "" }) {
                                        Icon(
                                            imageVector = Icons.Rounded.Close,
                                            contentDescription = "清空搜索",
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            },
                            placeholder = {
                                Text(
                                    text = "筛选作品名、社团、编号或类型…",
                                    style = MaterialTheme.typography.bodySmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    if (selectedCircleFilter != null) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            InputChip(
                                selected = true,
                                onClick = { selectedCircleFilter = null },
                                label = { Text("社团：$selectedCircleFilter") },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Rounded.Groups,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                },
                                trailingIcon = {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = "取消社团筛选",
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            )
                            TextButton(onClick = { onWikiLinkClick(selectedCircleFilter!!) }) {
                                Text("查看社团词条")
                            }
                        }
                    }

                    if (availableTypes.size >= 2) {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            item(key = "type_all") {
                                FilterChip(
                                    selected = selectedTypeFilter == null,
                                    onClick = { selectedTypeFilter = null },
                                    label = {
                                        Text(
                                            text = "全部 (${itemsForTab.size})",
                                            style = MaterialTheme.typography.labelMedium
                                        )
                                    }
                                )
                            }
                            items(availableTypes, key = { "type_$it" }) { tag ->
                                val selected = selectedTypeFilter == tag
                                FilterChip(
                                    selected = selected,
                                    onClick = {
                                        selectedTypeFilter = if (selected) null else tag
                                    },
                                    label = {
                                        Text(
                                            text = tag,
                                            style = MaterialTheme.typography.labelMedium.copy(
                                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                            )
                                        )
                                    }
                                )
                            }
                        }
                    }

                    // 4. Works Feed (Loading / Error / Empty / Cards + Pagination)
                    when {
                        isTabLoading -> {
                            Surface(
                                shape = RoundedCornerShape(22.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 28.dp, horizontal = 20.dp),
                                    horizontalArrangement = Arrangement.Center,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(20.dp),
                                        strokeWidth = 2.5.dp
                                    )
                                    Spacer(Modifier.width(12.dp))
                                    Text(
                                        text = "正在从 SMW 同步${activeCategory.label}目录…",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }

                        tabError != null && itemsForTab.isEmpty() -> {
                            Surface(
                                shape = RoundedCornerShape(22.dp),
                                color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.42f),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.25f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Text(
                                        text = "${activeCategory.label}加载失败（$tabError）",
                                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                        color = MaterialTheme.colorScheme.onErrorContainer
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        FilledTonalButton(
                                            onClick = {
                                                loadCategoryWorks(currentEventId, activeCategory, forceRefresh = true)
                                            }
                                        ) {
                                            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text("重试")
                                        }
                                        OutlinedButton(
                                            onClick = {
                                                onExternalLinkClick(
                                                    ThbWikiSiteConfig.articleUrl(
                                                        payload.mode.canonicalTitle,
                                                        mapOf("e" to currentEventId)
                                                    )
                                                )
                                            }
                                        ) {
                                            Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text("浏览器查看")
                                        }
                                    }
                                }
                            }
                        }

                        visibleItems.isEmpty() -> {
                            Surface(
                                shape = RoundedCornerShape(22.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 28.dp, horizontal = 20.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = if (itemsForTab.isEmpty()) {
                                            "本展会暂未收录${activeCategory.label}"
                                        } else {
                                            "当前筛选条件下无匹配作品"
                                        },
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = if (itemsForTab.isEmpty()) {
                                            "可切换上方分类标签或更换其他展会查看"
                                        } else {
                                            "已加载 ${itemsForTab.size} 项，清空关键词或筛选项可恢复全部"
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    if (itemsForTab.isNotEmpty() && (workSearchQuery.isNotBlank() || selectedTypeFilter != null || selectedCircleFilter != null)) {
                                        TextButton(
                                            onClick = {
                                                workSearchQuery = ""
                                                selectedTypeFilter = null
                                                selectedCircleFilter = null
                                            }
                                        ) {
                                            Text("重置筛选")
                                        }
                                    }
                                }
                            }
                        }

                        else -> {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                visibleItems.forEach { work ->
                                    EventWorkCard(
                                        work = work,
                                        onOpenWork = { onWikiLinkClick(work.pageTitle) },
                                        onSelectCircleFilter = { circle ->
                                            selectedCircleFilter = if (selectedCircleFilter == circle) null else circle
                                        },
                                        onOpenCirclePage = { circle -> onWikiLinkClick(circle) },
                                        onExternalLinkClick = onExternalLinkClick,
                                        onWikiLinkClick = onWikiLinkClick
                                    )
                                }
                            }

                            // Windowed expansion or SMW server next-page loading
                            val hasLocalRemaining = visibleItems.size < filteredItems.size
                            if (hasLocalRemaining || tabHasMore) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 4.dp),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    if (hasLocalRemaining) {
                                        val remain = filteredItems.size - visibleItems.size
                                        FilledTonalButton(
                                            onClick = { visibleWorkLimit += 30 }
                                        ) {
                                            Text(
                                                text = "展开更多 (本页剩余 $remain 项)",
                                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
                                            )
                                        }
                                    } else if (tabHasMore) {
                                        FilledTonalButton(
                                            onClick = {
                                                visibleWorkLimit += EventWorksRepository.DEFAULT_WORKS_PAGE_SIZE
                                                loadCategoryWorks(currentEventId, activeCategory, loadMore = true)
                                            },
                                            enabled = !isTabLoadingMore
                                        ) {
                                            if (isTabLoadingMore) {
                                                CircularProgressIndicator(
                                                    modifier = Modifier.size(16.dp),
                                                    strokeWidth = 2.dp
                                                )
                                                Spacer(Modifier.width(8.dp))
                                                Text("正在加载下一页…")
                                            } else {
                                                Text(
                                                    text = "加载更多${activeCategory.shortLabel} (已载入 ${itemsForTab.size} 项)",
                                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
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
    }

    // ModalBottomSheet Event Switcher (zero full-page reload)
    if (showEventPickerSheet) {
        val sheetState = rememberBottomSheetState(
            initialValue = SheetValue.Hidden,
            enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)
        )
        val smoothNestedScroll = rememberSmoothBottomSheetNestedScroll()
        ModalBottomSheet(
            onDismissRequest = { showEventPickerSheet = false },
            sheetState = sheetState,
            dragHandle = { BottomSheetDefaults.DragHandle() },
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ) {
            EventPickerSheetContent(
                events = events,
                selectedEventId = selectedEventId,
                hasMore = eventsHasMore,
                isLoading = isLoadingEvents,
                isLoadingMore = isLoadingMoreEvents,
                httpClient = appHttpClient,
                nestedScrollModifier = Modifier.nestedScroll(smoothNestedScroll),
                onLoadMore = { loadMoreEvents() },
                onSelectEvent = { ev ->
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    selectedEventInfo = ev
                    selectedEventId = ev.eventId
                    userPinnedCategory = payload.mode != EventWorksPageMode.ALL_WORKS
                    showEventPickerSheet = false
                }
            )
        }
    }
}

@Composable
private fun EventInfoHeroCard(
    eventId: String,
    eventInfo: EventSummary?,
    isLoadingInfo: Boolean,
    loadedCategoryCount: Int,
    hasMoreInCategory: Boolean,
    activeCategory: EventWorkCategory,
    onSwitchEventClick: () -> Unit,
    onOpenEventPage: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.primaryContainer
                ) {
                    Box(
                        modifier = Modifier.padding(10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Festival,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = eventInfo?.displayName ?: eventId.replace('#', ' '),
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    val secondary = eventInfo?.secondaryName.orEmpty()
                    if (secondary.isNotBlank()) {
                        Text(
                            text = secondary,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            // Event metadata pills (Date, Location, Booth count, Loaded count)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val dateIso = eventInfo?.dateIso.orEmpty()
                if (dateIso.isNotBlank()) {
                    MetaIconPill(
                        icon = Icons.Rounded.CalendarToday,
                        text = dateIso,
                        containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.72f),
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                }
                val location = eventInfo?.location.orEmpty()
                if (location.isNotBlank()) {
                    MetaIconPill(
                        icon = Icons.Rounded.Place,
                        text = location,
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                eventInfo?.boothCount?.takeIf { it > 0 }?.let { booths ->
                    MetaIconPill(
                        icon = Icons.Rounded.Storefront,
                        text = "$booths 摊位",
                        containerColor = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.72f),
                        contentColor = MaterialTheme.colorScheme.onTertiaryContainer
                    )
                }
                if (loadedCategoryCount > 0 || !isLoadingInfo) {
                    val countText = if (hasMoreInCategory) {
                        "已载 $loadedCategoryCount+ ${activeCategory.unitLabel}"
                    } else {
                        "共 $loadedCategoryCount ${activeCategory.unitLabel}"
                    }
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f)
                    ) {
                        Text(
                            text = countText,
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilledTonalButton(
                    onClick = onSwitchEventClick,
                    shape = RoundedCornerShape(14.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.SwapHoriz, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "切换展会",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
                    )
                }
                OutlinedButton(
                    onClick = onOpenEventPage,
                    shape = RoundedCornerShape(14.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                ) {
                    Text(
                        text = "展会词条",
                        style = MaterialTheme.typography.labelLarge
                    )
                    Spacer(Modifier.width(4.dp))
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun MetaIconPill(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    text: String,
    containerColor: androidx.compose.ui.graphics.Color,
    contentColor: androidx.compose.ui.graphics.Color
) {
    Surface(shape = RoundedCornerShape(10.dp), color = containerColor) {
        Row(
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(imageVector = icon, contentDescription = null, tint = contentColor, modifier = Modifier.size(13.dp))
            Text(
                text = text,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                color = contentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EventWorkCard(
    work: EventWorkItem,
    onOpenWork: () -> Unit,
    onSelectCircleFilter: (String) -> Unit,
    onOpenCirclePage: (String) -> Unit,
    onExternalLinkClick: (String) -> Unit,
    onWikiLinkClick: (String) -> Unit
) {
    val parsedLinks = remember(work.officialLinks) {
        work.officialLinks.map { link ->
            ExternalLinkExtractor.classifyUrl(
                url = link.url,
                preferredLabel = link.label.takeIf { it.isNotBlank() }
            )
        }
    }

    Surface(
        onClick = onOpenWork,
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.Top
            ) {
                // Cover thumbnail or crisp category placeholder
                Box(
                    modifier = Modifier
                        .size(76.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                    contentAlignment = Alignment.Center
                ) {
                    if (!work.coverThumbUrl.isNullOrBlank()) {
                        RatedImageGate(
                            imageKey = work.coverThumbUrl,
                            rating = ContentRatingLevel.fromToken(work.ageRating),
                            shape = RoundedCornerShape(14.dp),
                            minHeight = 0.dp,
                            compact = true,
                            modifier = Modifier.fillMaxSize()
                        ) {
                            AsyncImage(
                                model = work.coverThumbUrl,
                                contentDescription = work.displayTitle,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    } else {
                        Icon(
                            imageVector = categoryIcon(work.category),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.45f),
                            modifier = Modifier.size(28.dp)
                        )
                    }
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Text(
                        text = work.displayTitle,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (work.secondaryTitle.isNotBlank()) {
                        Text(
                            text = work.secondaryTitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    // Circles row (tappable to filter or open)
                    if (work.circles.isNotEmpty()) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            work.circles.forEach { circle ->
                                Surface(
                                    onClick = { onOpenCirclePage(circle) },
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Groups,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                            modifier = Modifier.size(12.dp)
                                        )
                                        Text(
                                            text = circle,
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.SemiBold
                                            ),
                                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                            if (work.circles.size == 1) {
                                Surface(
                                    onClick = { onSelectCircleFilter(work.circles.first()) },
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.surfaceContainerHigh
                                ) {
                                    Text(
                                        text = "只看该社团",
                                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                                    )
                                }
                            }
                        }
                    }

                    // Structured tonal metadata badges
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        if (work.catalogNumber.isNotBlank()) {
                            TonalMetaBadge(
                                text = work.catalogNumber,
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                                contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        work.types.forEach { t ->
                            TonalMetaBadge(
                                text = t,
                                containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.72f),
                                contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        }
                        if (work.ageRating.isNotBlank()) {
                            val isAdult = work.ageRating.contains("18", ignoreCase = true)
                            TonalMetaBadge(
                                text = work.ageRating,
                                containerColor = if (isAdult) {
                                    MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.85f)
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainerHigh
                                },
                                contentColor = if (isAdult) {
                                    MaterialTheme.colorScheme.onErrorContainer
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                }
                            )
                        }
                        val specText = buildString {
                            if (work.size.isNotBlank()) append(work.size)
                            work.pages?.let { p ->
                                if (isNotEmpty()) append(" · ")
                                append("${p}P")
                            }
                            work.trackCount?.let { tr ->
                                if (isNotEmpty()) append(" · ")
                                append("${tr}曲")
                            }
                            work.discCount?.takeIf { it > 1 }?.let { d ->
                                if (isNotEmpty()) append(" / ")
                                append("${d}碟")
                            }
                        }
                        if (specText.isNotBlank()) {
                            TonalMetaBadge(
                                text = specText,
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                contentColor = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        work.prices.take(2).forEach { price ->
                            TonalMetaBadge(
                                text = price,
                                containerColor = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.78f),
                                contentColor = MaterialTheme.colorScheme.onTertiaryContainer
                            )
                        }
                    }
                }
            }

            if (parsedLinks.isNotEmpty()) {
                ExpressiveExternalLinkChipGroup(
                    links = parsedLinks,
                    onExternalLinkClick = onExternalLinkClick,
                    onWikiLinkClick = onWikiLinkClick,
                    maxCollapsedCount = 3
                )
            }
        }
    }
}

@Composable
private fun TonalMetaBadge(
    text: String,
    containerColor: androidx.compose.ui.graphics.Color,
    contentColor: androidx.compose.ui.graphics.Color
) {
    Surface(shape = RoundedCornerShape(8.dp), color = containerColor) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 10.5.sp,
                fontWeight = FontWeight.Medium
            ),
            color = contentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.5.dp)
        )
    }
}

@Composable
private fun EventPickerPanel(
    mode: EventWorksPageMode,
    events: List<EventSummary>,
    hasMore: Boolean,
    isLoading: Boolean,
    isLoadingMore: Boolean,
    errorMessage: String?,
    httpClient: okhttp3.OkHttpClient?,
    onRetry: () -> Unit,
    onLoadMore: () -> Unit,
    onSelectEvent: (EventSummary) -> Unit,
    onOpenInBrowser: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val reduceMotion = LocalThbReduceMotion.current

    var query by rememberSaveable(mode.name) { mutableStateOf("") }
    var selectedYear by rememberSaveable(mode.name) { mutableStateOf("全部") }
    var visibleLimit by rememberSaveable(mode.name, selectedYear) { mutableIntStateOf(24) }
    var remoteSearchResults by remember { mutableStateOf<List<EventSummary>?>(null) }
    var isSearchingRemote by remember { mutableStateOf(false) }

    val availableYears = remember(events) {
        val years = events.mapNotNull { it.year.takeIf { y -> y.isNotBlank() } }.distinct().sortedDescending()
        listOf("全部") + years
    }

    val filteredEvents = remember(events, query, selectedYear) {
        val q = query.trim().lowercase()
        events.filter { ev ->
            val yearOk = selectedYear == "全部" || ev.year == selectedYear
            val queryOk = q.isEmpty() ||
                ev.displayName.lowercase().contains(q) ||
                ev.secondaryName.lowercase().contains(q) ||
                ev.eventId.lowercase().contains(q) ||
                ev.location.lowercase().contains(q) ||
                ev.dateIso.contains(q)
            yearOk && queryOk
        }
    }

    val displayedList = remember(filteredEvents, remoteSearchResults, query, visibleLimit) {
        val source = if (query.isNotBlank() && filteredEvents.isEmpty() && !remoteSearchResults.isNullOrEmpty()) {
            remoteSearchResults!!
        } else {
            filteredEvents
        }
        val cap = if (query.isNotBlank()) source.size else visibleLimit
        source.take(cap)
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // Header pill & status
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.primaryContainer
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Festival,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier
                            .padding(9.dp)
                            .size(20.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "请选择展会 · ${mode.displayTitle}",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = if (isLoading && events.isEmpty()) {
                            "正在同步 SMW 展会索引…"
                        } else {
                            "共 ${events.size}${if (hasMore) "+" else ""} 场展会"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // Instant Search Box
        OutlinedTextField(
            value = query,
            onValueChange = {
                query = it
                remoteSearchResults = null
            },
            singleLine = true,
            shape = CircleShape,
            leadingIcon = {
                Icon(Icons.Rounded.Search, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            },
            trailingIcon = {
                AnimatedVisibility(
                    visible = query.isNotEmpty(),
                    enter = fadeIn(if (reduceMotion) snap() else MaterialTheme.motionScheme.fastEffectsSpec()),
                    exit = fadeOut(if (reduceMotion) snap() else MaterialTheme.motionScheme.fastEffectsSpec())
                ) {
                    IconButton(onClick = {
                        query = ""
                        remoteSearchResults = null
                    }) {
                        Icon(Icons.Rounded.Close, contentDescription = "清空搜索")
                    }
                }
            },
            placeholder = {
                Text(
                    text = "搜索展会名、届数、地点或年份（如 C105、例大祭、红楼梦）…",
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            },
            modifier = Modifier.fillMaxWidth()
        )

        // Year capsules
        if (availableYears.size > 1) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(availableYears, key = { "yr_$it" }) { yr ->
                    val selected = selectedYear == yr
                    FilterChip(
                        selected = selected,
                        onClick = { selectedYear = yr },
                        label = {
                            Text(
                                text = if (yr == "全部") "全部年份" else "${yr}年",
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                )
                            )
                        }
                    )
                }
            }
        }

        when {
            isLoading && events.isEmpty() -> {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 28.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.5.dp)
                    Spacer(Modifier.width(10.dp))
                    Text("正在拉取展会目录…", style = MaterialTheme.typography.bodyMedium)
                }
            }

            errorMessage != null && events.isEmpty() -> {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "展会列表加载失败（$errorMessage）",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilledTonalButton(onClick = onRetry) { Text("重试") }
                            OutlinedButton(onClick = onOpenInBrowser) { Text("浏览器打开") }
                        }
                    }
                }
            }

            displayedList.isEmpty() -> {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 24.dp, horizontal = 18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "当前已载入展会在本地无匹配项",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                        )
                        if (query.isNotBlank()) {
                            FilledTonalButton(
                                onClick = {
                                    if (isSearchingRemote) return@FilledTonalButton
                                    scope.launch {
                                        isSearchingRemote = true
                                        EventWorksRepository.searchEventsOnline(query, client = httpClient)
                                            .onSuccess { remoteSearchResults = it }
                                        isSearchingRemote = false
                                    }
                                },
                                enabled = !isSearchingRemote
                            ) {
                                if (isSearchingRemote) {
                                    CircularProgressIndicator(modifier = Modifier.size(15.dp), strokeWidth = 2.dp)
                                    Spacer(Modifier.width(8.dp))
                                    Text("正在检索全站历史展会…")
                                } else {
                                    Text("搜索「${query.trim()}」")
                                }
                            }
                        }
                    }
                }
            }

            else -> {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    displayedList.forEach { ev ->
                        EventPickerRow(
                            event = ev,
                            isSelected = false,
                            onClick = { onSelectEvent(ev) }
                        )
                    }
                }

                val hasLocalMore = displayedList.size < filteredEvents.size
                if (hasLocalMore || hasMore) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally)
                    ) {
                        if (hasLocalMore) {
                            FilledTonalButton(onClick = { visibleLimit += 30 }) {
                                Text("展开更多 (剩余 ${filteredEvents.size - displayedList.size} 场)")
                            }
                        }
                        if (hasMore) {
                            OutlinedButton(
                                onClick = onLoadMore,
                                enabled = !isLoadingMore
                            ) {
                                if (isLoadingMore) {
                                    CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                                    Spacer(Modifier.width(6.dp))
                                }
                                Text("加载更早展会")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EventPickerSheetContent(
    events: List<EventSummary>,
    selectedEventId: String?,
    hasMore: Boolean,
    isLoading: Boolean,
    isLoadingMore: Boolean,
    httpClient: okhttp3.OkHttpClient?,
    nestedScrollModifier: Modifier,
    onLoadMore: () -> Unit,
    onSelectEvent: (EventSummary) -> Unit
) {
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    var selectedYear by remember { mutableStateOf("全部") }
    var remoteResults by remember { mutableStateOf<List<EventSummary>?>(null) }
    var isSearchingRemote by remember { mutableStateOf(false) }

    val availableYears = remember(events) {
        listOf("全部") + events.mapNotNull { it.year.takeIf { y -> y.isNotBlank() } }.distinct().sortedDescending()
    }
    val filtered = remember(events, query, selectedYear) {
        val q = query.trim().lowercase()
        events.filter { ev ->
            val yrOk = selectedYear == "全部" || ev.year == selectedYear
            val qOk = q.isEmpty() ||
                ev.displayName.lowercase().contains(q) ||
                ev.secondaryName.lowercase().contains(q) ||
                ev.eventId.lowercase().contains(q) ||
                ev.location.lowercase().contains(q) ||
                ev.dateIso.contains(q)
            yrOk && qOk
        }
    }
    val activeList = if (query.isNotBlank() && filtered.isEmpty() && !remoteResults.isNullOrEmpty()) {
        remoteResults!!
    } else {
        filtered
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 340.dp, max = 620.dp)
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = "切换展会",
            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.onSurface
        )

        OutlinedTextField(
            value = query,
            onValueChange = {
                query = it
                remoteResults = null
            },
            singleLine = true,
            shape = CircleShape,
            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
            trailingIcon = {
                if (query.isNotEmpty()) {
                    IconButton(onClick = {
                        query = ""
                        remoteResults = null
                    }) {
                        Icon(Icons.Rounded.Close, contentDescription = "清空")
                    }
                }
            },
            placeholder = { Text("搜索展会名或届数…", style = MaterialTheme.typography.bodySmall) },
            modifier = Modifier.fillMaxWidth()
        )

        if (availableYears.size > 1) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(availableYears, key = { "sheet_yr_$it" }) { yr ->
                    FilterChip(
                        selected = selectedYear == yr,
                        onClick = { selectedYear = yr },
                        label = { Text(if (yr == "全部") "全部" else "${yr}年") }
                    )
                }
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

        if (isLoading && events.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(160.dp),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator()
            }
        } else {
            LazyColumn(
                modifier = nestedScrollModifier
                    .fillMaxWidth()
                    .weight(1f),
                contentPadding = PaddingValues(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (activeList.isEmpty() && query.isNotBlank()) {
                    item(key = "sheet_remote_search") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "本地已加载展会在未找到「${query.trim()}」",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            FilledTonalButton(
                                onClick = {
                                    if (isSearchingRemote) return@FilledTonalButton
                                    scope.launch {
                                        isSearchingRemote = true
                                        EventWorksRepository.searchEventsOnline(query, client = httpClient)
                                            .onSuccess { remoteResults = it }
                                        isSearchingRemote = false
                                    }
                                },
                                enabled = !isSearchingRemote
                            ) {
                                Text(if (isSearchingRemote) "搜索中…" else "搜索更多历史展会")
                            }
                        }
                    }
                } else {
                    items(activeList, key = { it.eventId }) { ev ->
                        EventPickerRow(
                            event = ev,
                            isSelected = ev.eventId.equals(selectedEventId, ignoreCase = true),
                            onClick = { onSelectEvent(ev) }
                        )
                    }
                    if (hasMore && query.isBlank()) {
                        item(key = "sheet_load_more") {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 6.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                OutlinedButton(
                                    onClick = onLoadMore,
                                    enabled = !isLoadingMore
                                ) {
                                    Text(if (isLoadingMore) "正在加载更早展会…" else "加载更早展会")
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
private fun EventPickerRow(
    event: EventSummary,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        color = if (isSelected) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
        } else {
            MaterialTheme.colorScheme.surface
        },
        border = BorderStroke(
            width = if (isSelected) 1.2.dp else 0.75.dp,
            color = if (isSelected) {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)
            } else {
                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
            }
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (event.dateIso.isNotBlank()) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.75f)
                ) {
                    Text(
                        text = event.dateIso,
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                    )
                }
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = event.displayName,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val sub = listOfNotNull(
                    event.secondaryName.takeIf { it.isNotBlank() },
                    event.location.takeIf { it.isNotBlank() },
                    event.boothCount?.takeIf { it > 0 }?.let { "${it}摊位" }
                ).joinToString(" · ")
                if (sub.isNotBlank()) {
                    Text(
                        text = sub,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

private fun categoryIcon(category: EventWorkCategory) = when (category) {
    EventWorkCategory.SOFTWARE -> Icons.Rounded.SportsEsports
    EventWorkCategory.DOUJINSHI -> Icons.AutoMirrored.Rounded.MenuBook
    EventWorkCategory.ALBUM -> Icons.Rounded.Album
    EventWorkCategory.VIDEO -> Icons.Rounded.Videocam
}
