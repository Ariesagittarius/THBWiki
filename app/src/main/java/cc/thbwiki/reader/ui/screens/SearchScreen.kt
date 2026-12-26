package cc.thbwiki.reader.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.NorthWest
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import cc.thbwiki.reader.data.model.CirrusSearchScope
import cc.thbwiki.reader.data.model.SearchResultItem
import cc.thbwiki.reader.data.repository.WikiRepository
import cc.thbwiki.reader.ui.components.ExpressiveCategoryChip
import cc.thbwiki.reader.ui.components.ExpressiveLoadingView
import cc.thbwiki.reader.ui.components.ExpressiveSpringCard
import cc.thbwiki.reader.ui.components.RatedImageGate
import cc.thbwiki.reader.ui.components.NamespacePill
import cc.thbwiki.reader.ui.theme.rememberThbAdaptiveMetrics
import coil.compose.AsyncImage
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.jsoup.parser.Parser

private enum class SearchMode {
    FULL_TEXT,
    SEMANTIC
}

private enum class SearchContentMode {
    IDLE,
    SUGGESTIONS,
    LOADING,
    RESULTS,
    EMPTY_RESULTS
}

internal object SearchSessionCache {
    var mode: Int = 0 // 0 = FULL_TEXT, 1 = SEMANTIC
    var scope: CirrusSearchScope = CirrusSearchScope.ALL
    var titleOnly: Boolean = false
    var query: String = ""
    var suggestions: List<String> = emptyList()
    var results: List<SearchResultItem> = emptyList()
    var hasSearched: Boolean = false
    var randomKeywords: List<String> = emptyList()
    var scrollIndex: Int = 0
    var scrollOffset: Int = 0

    fun clearActiveSearch() {
        query = ""
        suggestions = emptyList()
        results = emptyList()
        hasSearched = false
        scrollIndex = 0
        scrollOffset = 0
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun SearchScreen(
    repository: WikiRepository,
    onBack: () -> Unit,
    onOpenArticle: (String) -> Unit,
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null,
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()
    val adaptive = rememberThbAdaptiveMetrics()
    val focusRequester = remember { FocusRequester() }
    val searchHistory by repository.observeSearchHistory().collectAsState(initial = emptyList())

    var searchMode by remember {
        mutableStateOf(if (SearchSessionCache.mode == 1) SearchMode.SEMANTIC else SearchMode.FULL_TEXT)
    }
    LaunchedEffect(AdvancedSearchSessionCache.pivotVersion) {
        if (AdvancedSearchSessionCache.pivotVersion > 0 && SearchSessionCache.mode == 1) {
            searchMode = SearchMode.SEMANTIC
        }
    }
    var activeScope by remember { mutableStateOf(SearchSessionCache.scope) }
    var titleOnly by remember { mutableStateOf(SearchSessionCache.titleOnly) }
    var query by remember { mutableStateOf(SearchSessionCache.query) }
    var suggestions by remember { mutableStateOf(SearchSessionCache.suggestions) }
    var results by remember { mutableStateOf(SearchSessionCache.results) }
    var isSearching by remember { mutableStateOf(false) }
    var hasSearched by remember { mutableStateOf(SearchSessionCache.hasSearched) }
    val resultsListState = androidx.compose.foundation.lazy.rememberLazyListState(
        initialFirstVisibleItemIndex = SearchSessionCache.scrollIndex,
        initialFirstVisibleItemScrollOffset = SearchSessionCache.scrollOffset
    )

    var randomKeywords by remember { mutableStateOf(SearchSessionCache.randomKeywords) }
    var isRefreshingKeywords by remember { mutableStateOf(false) }
    var refreshSpinCount by remember { mutableIntStateOf(0) }
    val refreshIconRotation by animateFloatAsState(
        targetValue = refreshSpinCount * 360f,
        animationSpec = tween(durationMillis = 520, easing = FastOutSlowInEasing),
        label = "searchRefreshSpin"
    )

    androidx.compose.runtime.DisposableEffect(resultsListState) {
        onDispose {
            SearchSessionCache.scrollIndex = resultsListState.firstVisibleItemIndex
            SearchSessionCache.scrollOffset = resultsListState.firstVisibleItemScrollOffset
        }
    }

    fun refreshRandomKeywords() {
        refreshSpinCount += 1
        scope.launch {
            isRefreshingKeywords = true
            val fresh = repository.fetchRandomKeywords(10)
            if (fresh.isNotEmpty()) {
                randomKeywords = fresh
                SearchSessionCache.randomKeywords = fresh
            }
            isRefreshingKeywords = false
        }
    }

    LaunchedEffect(Unit) {
        if (searchMode == SearchMode.FULL_TEXT && !hasSearched && query.isBlank()) {
            runCatching { focusRequester.requestFocus() }
        }
        if (randomKeywords.isEmpty()) {
            refreshRandomKeywords()
        }
    }

    // Debounced prefix autocomplete
    LaunchedEffect(query) {
        SearchSessionCache.query = query
        if (query.isBlank()) {
            suggestions = emptyList()
            hasSearched = false
            results = emptyList()
            SearchSessionCache.suggestions = emptyList()
            SearchSessionCache.hasSearched = false
            SearchSessionCache.results = emptyList()
            SearchSessionCache.scrollIndex = 0
            SearchSessionCache.scrollOffset = 0
            return@LaunchedEffect
        }
        if (hasSearched && SearchSessionCache.results.isNotEmpty()) {
            return@LaunchedEffect
        }
        delay(220)
        val fetched = runCatching { repository.searchPrefix(query) }.getOrDefault(emptyList())
        suggestions = fetched
        SearchSessionCache.suggestions = fetched
    }

    fun executeSearch(
        q: String,
        targetScope: CirrusSearchScope = activeScope,
        targetTitleOnly: Boolean = titleOnly
    ) {
        val trimmed = q.trim()
        if (trimmed.isBlank()) return
        query = trimmed
        SearchSessionCache.query = trimmed
        SearchSessionCache.scrollIndex = 0
        SearchSessionCache.scrollOffset = 0
        scope.launch {
            isSearching = true
            hasSearched = true
            SearchSessionCache.hasSearched = true
            val fetched = runCatching {
                repository.searchFullText(
                    query = trimmed,
                    namespaces = targetScope.namespaces,
                    titleOnly = targetTitleOnly
                )
            }.getOrDefault(emptyList())
            results = fetched
            SearchSessionCache.results = fetched
            isSearching = false
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.TopCenter
    ) {
    Column(
        modifier = Modifier
            .widthIn(max = 960.dp)
            .fillMaxSize()
            .padding(top = 8.dp)
    ) {
        // Top search bar row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "返回",
                    tint = MaterialTheme.colorScheme.onSurface
                )
            }
            val sharedSearchMod = if (sharedTransitionScope != null && animatedVisibilityScope != null) {
                with(sharedTransitionScope) {
                    Modifier.sharedBounds(
                        sharedContentState = rememberSharedContentState(key = "home_search_bar"),
                        animatedVisibilityScope = animatedVisibilityScope,
                        boundsTransform = { _, _ ->
                            spring(
                                dampingRatio = 0.86f,
                                stiffness = 360f
                            )
                        },
                        clipInOverlayDuringTransition = OverlayClip(RoundedCornerShape(28.dp))
                    )
                }
            } else {
                Modifier
            }
            if (searchMode == SearchMode.FULL_TEXT) {
                OutlinedTextField(
                    value = query,
                    onValueChange = {
                        query = it
                        if (hasSearched) hasSearched = false
                    },
                    placeholder = { Text("搜索 THBWiki 词条、符卡、歌词…") },
                    singleLine = true,
                    shape = RoundedCornerShape(28.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                        unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant
                    ),
                    trailingIcon = {
                        AnimatedContent(
                            targetState = query.isNotEmpty(),
                            transitionSpec = {
                                (fadeIn(tween(150)) + scaleIn(initialScale = 0.78f, animationSpec = tween(170, easing = FastOutSlowInEasing))) togetherWith
                                    (fadeOut(tween(100)) + scaleOut(targetScale = 0.78f, animationSpec = tween(100)))
                            },
                            label = "searchTrailingIcon"
                        ) { hasText ->
                            if (hasText) {
                                IconButton(onClick = { query = "" }) {
                                    Icon(
                                        Icons.Rounded.Close,
                                        contentDescription = "清空",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            } else {
                                Icon(
                                    Icons.Rounded.Search,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { executeSearch(query) }),
                    modifier = Modifier
                        .weight(1f)
                        .then(sharedSearchMod)
                        .focusRequester(focusRequester)
                )
            } else {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 4.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "高级语义搜索",
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.primaryContainer
                    ) {
                        Text(
                            text = "SMW",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                        )
                    }
                }
            }
        }

        // Google Material 3 Segmented Mode Switcher: Full-Text vs Semantic (SMW)
        SingleChoiceSegmentedButtonRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp)
        ) {
            SegmentedButton(
                selected = searchMode == SearchMode.FULL_TEXT,
                onClick = {
                    searchMode = SearchMode.FULL_TEXT
                    SearchSessionCache.mode = 0
                },
                shape = SegmentedButtonDefaults.itemShape(0, 2),
                icon = {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                }
            ) {
                Text("全文搜索", style = MaterialTheme.typography.labelLarge)
            }
            SegmentedButton(
                selected = searchMode == SearchMode.SEMANTIC,
                onClick = {
                    searchMode = SearchMode.SEMANTIC
                    SearchSessionCache.mode = 1
                },
                shape = SegmentedButtonDefaults.itemShape(1, 2),
                icon = {
                    Icon(
                        imageVector = Icons.Rounded.Tune,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                }
            ) {
                Text("SMW筛选", style = MaterialTheme.typography.labelLarge)
            }
        }

        AnimatedContent(
            targetState = searchMode,
            transitionSpec = {
                (fadeIn(tween(220, delayMillis = 40, easing = FastOutSlowInEasing)) +
                    scaleIn(initialScale = 0.985f, animationSpec = tween(240, delayMillis = 40))) togetherWith
                    (fadeOut(tween(110, easing = FastOutSlowInEasing)) +
                        scaleOut(targetScale = 0.985f, animationSpec = tween(110)))
            },
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            label = "searchRootModeTransition"
        ) { currentRootMode ->
            if (currentRootMode == SearchMode.SEMANTIC) {
                AdvancedSearchPane(
                    repository = repository,
                    onOpenArticle = onOpenArticle,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Column(modifier = Modifier.fillMaxSize()) {
                    // CirrusSearch scope & intitle quick filter bar
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(CirrusSearchScope.entries, key = { it.id }) { sc ->
                            FilterChip(
                                selected = activeScope == sc,
                                onClick = {
                                    if (activeScope != sc) {
                                        activeScope = sc
                                        SearchSessionCache.scope = sc
                                        if (hasSearched && query.isNotBlank()) {
                                            executeSearch(query, targetScope = sc, targetTitleOnly = titleOnly)
                                        }
                                    }
                                },
                                label = { Text(sc.label, style = MaterialTheme.typography.labelMedium) },
                                shape = RoundedCornerShape(12.dp)
                            )
                        }
                        item(key = "cirrus_title_only") {
                            FilterChip(
                                selected = titleOnly,
                                onClick = {
                                    val next = !titleOnly
                                    titleOnly = next
                                    SearchSessionCache.titleOnly = next
                                    if (hasSearched && query.isNotBlank()) {
                                        executeSearch(query, targetScope = activeScope, targetTitleOnly = next)
                                    }
                                },
                                label = { Text("仅搜标题", style = MaterialTheme.typography.labelMedium) },
                                shape = RoundedCornerShape(12.dp)
                            )
                        }
                    }

        val contentMode = when {
            isSearching -> SearchContentMode.LOADING
            hasSearched && results.isEmpty() -> SearchContentMode.EMPTY_RESULTS
            hasSearched -> SearchContentMode.RESULTS
            query.isNotBlank() && suggestions.isNotEmpty() -> SearchContentMode.SUGGESTIONS
            else -> SearchContentMode.IDLE
        }

        AnimatedContent(
            targetState = contentMode,
            transitionSpec = {
                when {
                    targetState == SearchContentMode.LOADING -> {
                        (fadeIn(tween(180, delayMillis = 40, easing = FastOutSlowInEasing)) +
                            scaleIn(initialScale = 0.96f, animationSpec = tween(200, delayMillis = 40, easing = FastOutSlowInEasing))) togetherWith
                            fadeOut(tween(110, easing = FastOutSlowInEasing))
                    }
                    targetState == SearchContentMode.RESULTS || targetState == SearchContentMode.EMPTY_RESULTS -> {
                        (fadeIn(tween(240, delayMillis = 50, easing = FastOutSlowInEasing)) +
                            slideInVertically(tween(260, delayMillis = 50, easing = FastOutSlowInEasing)) {
                                (it * 0.045f).toInt().coerceIn(0, 56)
                            } +
                            scaleIn(initialScale = 0.985f, animationSpec = tween(260, delayMillis = 50, easing = FastOutSlowInEasing))) togetherWith
                            (fadeOut(tween(120, easing = FastOutSlowInEasing)) +
                                scaleOut(targetScale = 0.975f, animationSpec = tween(120)))
                    }
                    targetState == SearchContentMode.SUGGESTIONS -> {
                        (fadeIn(tween(210, delayMillis = 35, easing = FastOutSlowInEasing)) +
                            slideInVertically(tween(230, delayMillis = 35, easing = FastOutSlowInEasing)) {
                                (it * 0.035f).toInt().coerceIn(0, 42)
                            }) togetherWith
                            fadeOut(tween(110, easing = FastOutSlowInEasing))
                    }
                    else -> {
                        // Returning to IDLE (history & random discovery)
                        (fadeIn(tween(200, delayMillis = 35, easing = FastOutSlowInEasing)) +
                            slideInVertically(tween(220, delayMillis = 35, easing = FastOutSlowInEasing)) {
                                -(it * 0.025f).toInt().coerceIn(-32, 0)
                            }) togetherWith
                            fadeOut(tween(110, easing = FastOutSlowInEasing))
                    }
                }
            },
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            label = "searchContentTransition"
        ) { mode ->
            when (mode) {
                SearchContentMode.LOADING -> {
                    ExpressiveLoadingView(message = "少女祈祷中…")
                }

                SearchContentMode.EMPTY_RESULTS -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(36.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = "没有找到与「$query」相关的词条",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "试试更短的关键词，或直接用日文原名/别名检索",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                SearchContentMode.RESULTS -> {
                    if (adaptive.isExpandedOrWider) {
                        LazyVerticalGrid(
                            columns = GridCells.Adaptive(minSize = 360.dp),
                            contentPadding = PaddingValues(
                                horizontal = adaptive.browseHorizontalPadding,
                                vertical = 12.dp
                            ),
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            gridItems(results, key = { "${it.pageId}_${it.title}" }) { item ->
                                SearchResultCard(
                                    item = item,
                                    onClick = { onOpenArticle(item.title) },
                                    modifier = Modifier.animateItem(
                                        fadeInSpec = tween(220, easing = FastOutSlowInEasing),
                                        fadeOutSpec = tween(120, easing = FastOutSlowInEasing),
                                        placementSpec = spring(
                                            dampingRatio = 0.88f,
                                            stiffness = 420f
                                        )
                                    )
                                )
                            }
                        }
                    } else {
                        LazyColumn(
                            state = resultsListState,
                            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            items(results, key = { "${it.pageId}_${it.title}" }) { item ->
                                SearchResultCard(
                                    item = item,
                                    onClick = { onOpenArticle(item.title) },
                                    modifier = Modifier.animateItem(
                                        fadeInSpec = tween(220, easing = FastOutSlowInEasing),
                                        fadeOutSpec = tween(120, easing = FastOutSlowInEasing),
                                        placementSpec = spring(
                                            dampingRatio = 0.88f,
                                            stiffness = 420f
                                        )
                                    )
                                )
                            }
                        }
                    }
                }

                SearchContentMode.SUGGESTIONS -> {
                    val distinctSuggestions = remember(suggestions) { suggestions.distinct() }
                    LazyColumn(
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        item(key = "full_text_banner") {
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .animateItem(
                                        fadeInSpec = tween(180, easing = FastOutSlowInEasing),
                                        fadeOutSpec = tween(110),
                                        placementSpec = spring(
                                            dampingRatio = 0.88f,
                                            stiffness = 460f
                                        )
                                    )
                                    .clip(RoundedCornerShape(16.dp))
                                    .clickable { executeSearch(query) }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        Icons.Rounded.Search,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(Modifier.width(10.dp))
                                    Text(
                                        text = "全文搜索「$query」",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                }
                            }
                        }
                        items(distinctSuggestions, key = { "sug_$it" }) { title ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .animateItem(
                                        fadeInSpec = tween(200, easing = FastOutSlowInEasing),
                                        fadeOutSpec = tween(110, easing = FastOutSlowInEasing),
                                        placementSpec = spring(
                                            dampingRatio = 0.88f,
                                            stiffness = 460f
                                        )
                                    )
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable { onOpenArticle(title) }
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = title,
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.weight(1f)
                                )
                                Icon(
                                    imageVector = Icons.Rounded.NorthWest,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }

                SearchContentMode.IDLE -> {
                    LazyColumn(
                        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        item(key = "recent_search_section") {
                            AnimatedVisibility(
                                visible = searchHistory.isNotEmpty(),
                                enter = fadeIn(tween(240)) + expandVertically(
                                    animationSpec = spring(
                                        dampingRatio = Spring.DampingRatioNoBouncy,
                                        stiffness = Spring.StiffnessMediumLow
                                    )
                                ),
                                exit = fadeOut(tween(220)) +
                                    shrinkVertically(
                                        animationSpec = spring(
                                            dampingRatio = Spring.DampingRatioNoBouncy,
                                            stiffness = Spring.StiffnessMediumLow
                                        )
                                    ) +
                                    scaleOut(targetScale = 0.94f, animationSpec = tween(200))
                            ) {
                                Column(modifier = Modifier.padding(bottom = 20.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "最近搜索",
                                            style = MaterialTheme.typography.titleSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.weight(1f)
                                        )
                                        TextButton(onClick = { scope.launch { repository.clearSearchHistory() } }) {
                                            Icon(Icons.Rounded.DeleteOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text("清空")
                                        }
                                    }
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                                        verticalArrangement = Arrangement.spacedBy(7.dp)
                                    ) {
                                        searchHistory.forEachIndexed { idx, item ->
                                            ExpressiveCategoryChip(
                                                label = item.query,
                                                useSecondary = idx % 2 == 0,
                                                onClick = { executeSearch(item.query) }
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        item(key = "random_discovery_section") {
                            Column {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "随机发现",
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.weight(1f)
                                    )
                                    TextButton(
                                        onClick = { refreshRandomKeywords() },
                                        enabled = !isRefreshingKeywords
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Refresh,
                                            contentDescription = null,
                                            modifier = Modifier
                                                .size(16.dp)
                                                .graphicsLayer { rotationZ = refreshIconRotation }
                                        )
                                        Spacer(Modifier.width(4.dp))
                                        Text(if (isRefreshingKeywords) "刷新中" else "换一批")
                                    }
                                }
                                Spacer(Modifier.height(6.dp))
                                if (randomKeywords.isEmpty() && isRefreshingKeywords) {
                                    Text(
                                        text = "少女祈祷中…",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                } else {
                                    AnimatedContent(
                                        targetState = randomKeywords,
                                        transitionSpec = {
                                            (fadeIn(tween(300, delayMillis = 50)) +
                                                slideInVertically(tween(300, delayMillis = 50)) { it / 7 } +
                                                scaleIn(initialScale = 0.95f, animationSpec = tween(300, delayMillis = 50))) togetherWith
                                                (fadeOut(tween(180)) +
                                                    slideOutVertically(tween(180)) { -it / 9 } +
                                                    scaleOut(targetScale = 0.96f, animationSpec = tween(180)))
                                        },
                                        modifier = Modifier.animateContentSize(
                                            animationSpec = spring(
                                                dampingRatio = Spring.DampingRatioNoBouncy,
                                                stiffness = Spring.StiffnessMediumLow
                                            )
                                        ),
                                        label = "randomKeywordsSwap"
                                    ) { kwList ->
                                        FlowRow(
                                            horizontalArrangement = Arrangement.spacedBy(7.dp),
                                            verticalArrangement = Arrangement.spacedBy(7.dp)
                                        ) {
                                            kwList.forEachIndexed { idx, kw ->
                                                ExpressiveCategoryChip(
                                                    label = kw,
                                                    useSecondary = idx % 2 == 1,
                                                    onClick = { onOpenArticle(kw) }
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
            }
        }
    }
    }
}

@Composable
private fun SearchResultCard(
    item: SearchResultItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val primaryColor = MaterialTheme.colorScheme.primary
    val snippetAnnotated = remember(item.snippetHtml, primaryColor) {
        buildAnnotatedString {
            val regex = Regex("""<span class="searchmatch">(.*?)</span>""")
            val cleanBase = Parser.unescapeEntities(item.snippetHtml, false)
            var lastIdx = 0
            for (match in regex.findAll(cleanBase)) {
                val before = cleanBase.substring(lastIdx, match.range.first).replace(Regex("<[^>]+>"), "")
                append(before)
                withStyle(SpanStyle(color = primaryColor, fontWeight = FontWeight.Bold)) {
                    append(match.groupValues[1].replace(Regex("<[^>]+>"), ""))
                }
                lastIdx = match.range.last + 1
            }
            if (lastIdx < cleanBase.length) {
                append(cleanBase.substring(lastIdx).replace(Regex("<[^>]+>"), ""))
            }
        }
    }

    ExpressiveSpringCard(
        onClick = onClick,
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.Top
        ) {
            if (!item.thumbnailUrl.isNullOrBlank()) {
                RatedImageGate(
                    imageKey = item.thumbnailUrl,
                    rating = item.thumbnailContentRating,
                    shape = RoundedCornerShape(14.dp),
                    minHeight = 0.dp,
                    compact = true,
                    modifier = Modifier.size(58.dp)
                ) {
                    AsyncImage(
                        model = item.thumbnailUrl,
                        contentDescription = item.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(RoundedCornerShape(14.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerLow)
                    )
                }
                Spacer(Modifier.width(12.dp))
            }
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (item.namespace != 0) {
                        NamespacePill(item.namespace)
                    }
                }
                if (item.description.isNotBlank()) {
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = item.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.secondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (snippetAnnotated.isNotBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = snippetAnnotated,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}
