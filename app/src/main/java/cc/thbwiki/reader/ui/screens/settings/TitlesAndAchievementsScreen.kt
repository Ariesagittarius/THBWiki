package cc.thbwiki.reader.ui.screens.settings

import android.widget.Toast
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Login
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.MilitaryTech
import androidx.compose.material.icons.rounded.People
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import cc.thbwiki.reader.data.auth.AuthSessionState
import cc.thbwiki.reader.data.network.ThbWikiSiteConfig
import cc.thbwiki.reader.data.repository.WikiRepository
import cc.thbwiki.reader.data.settings.AchievementAccountSummary
import cc.thbwiki.reader.data.settings.AchievementProgressItem
import cc.thbwiki.reader.data.settings.AchievementStageBadge
import cc.thbwiki.reader.data.settings.AchievementStageStatus
import cc.thbwiki.reader.data.settings.AchievementTitleOption
import cc.thbwiki.reader.data.settings.TitlesAndAchievementsPayload
import cc.thbwiki.reader.ui.components.AuthLoginSheet
import cc.thbwiki.reader.ui.navigation.ExternalBrowserLauncher
import cc.thbwiki.reader.ui.theme.rememberThbAdaptiveMetrics
import coil.compose.AsyncImage
import kotlinx.coroutines.launch

/**
 * Pure-native Material 3 Expressive screen for THBWiki Titles & Achievements:
 * - Account achievement overview card (`meta=achievementinfo`)
 * - Radio selector for equipped title (`achievtitle`, synced via `action=options`)
 * - Achievement progress wall (1–5 stage tier pills, progress bars, achiever counts, cycle badges)
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TitlesAndAchievementsScreen(
    repository: WikiRepository,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val adaptive = rememberThbAdaptiveMetrics()
    val snackbarHostState = remember { SnackbarHostState() }
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()

    val authState by repository.auth.sessionState.collectAsState()
    val selectedTitleKey by repository.userSettings.selectedAchievementTitleKey.collectAsState()
    val loggedInUser = (authState as? AuthSessionState.LoggedIn)?.user

    var payload by remember(loggedInUser?.userId) { mutableStateOf<TitlesAndAchievementsPayload?>(null) }
    var isLoading by remember(loggedInUser?.userId) { mutableStateOf(false) }
    var loadError by remember(loggedInUser?.userId) { mutableStateOf<String?>(null) }
    var filterTab by rememberSaveable { mutableIntStateOf(0) } // 0=全部, 1=已达成, 2=进行中
    var showLoginSheet by remember { mutableStateOf(false) }

    fun loadData(forceRefresh: Boolean) {
        if (loggedInUser == null) return
        scope.launch {
            isLoading = true
            loadError = null
            runCatching {
                repository.thbAchievements.loadTitlesAndAchievements(
                    currentSelectedTitleKey = repository.userSettings.selectedAchievementTitleKey.value,
                    forceRefresh = forceRefresh
                )
            }.onSuccess { result ->
                payload = result
                result.summary?.currentTitleName?.let { name ->
                    repository.userSettings.updateResolvedAchievementTitleDisplay(name)
                }
            }.onFailure { err ->
                loadError = err.message?.takeIf { it.isNotBlank() } ?: "加载头衔及成就信息失败"
            }
            isLoading = false
        }
    }

    LaunchedEffect(loggedInUser?.userId) {
        if (loggedInUser != null) {
            loadData(forceRefresh = false)
        } else {
            payload = null
            loadError = null
            isLoading = false
        }
    }

    LaunchedEffect(repository.userSettings) {
        repository.userSettings.syncErrors.collect { event ->
            val res = snackbarHostState.showSnackbar(
                message = event.message,
                actionLabel = if (event.canRetry) "重试" else null,
                withDismissAction = true,
                duration = SnackbarDuration.Short
            )
            if (res == SnackbarResult.ActionPerformed && event.canRetry) {
                repository.userSettings.retryLastFailedUpdate()
            }
        }
    }

    val effectiveSelectedKey = selectedTitleKey.ifBlank { payload?.selectedTitleKey.orEmpty() }
    val filteredAchievements = remember(payload?.achievements, filterTab) {
        val all = payload?.achievements.orEmpty()
        when (filterTab) {
            1 -> all.filter { it.hasAchievedAnyStage }
            2 -> all.filterNot { it.isCompleted }
            else -> all
        }
    }

    val topSubtitle = when {
        loggedInUser == null -> "登录后查看头衔与成就进度"
        isLoading && payload == null -> "正在同步头衔与成就…"
        payload?.summary?.level != null -> {
            val s = payload!!.summary!!
            val countPart = s.achievementCount?.let { " · $it 项成就" }.orEmpty()
            "等级 Lv.${s.level}$countPart"
        }
        else -> loggedInUser.username
    }

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
        snackbarHost = {
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier.navigationBarsPadding()
            )
        },
        topBar = {
            LargeFlexibleTopAppBar(
                title = {
                    Text(
                        text = "头衔及成就",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                subtitle = {
                    Text(
                        text = topSubtitle,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "返回"
                        )
                    }
                },
                actions = {
                    if (loggedInUser != null) {
                        IconButton(
                            onClick = { loadData(forceRefresh = true) },
                            enabled = !isLoading
                        ) {
                            if (isLoading) {
                                LoadingIndicator(
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = "刷新成就"
                                )
                            }
                        }
                    }
                },
                scrollBehavior = scrollBehavior,
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                    scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainerLow
                )
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            if (loggedInUser == null) {
                LoggedOutAchievementsPlaceholder(
                    onRequestLogin = { showLoginSheet = true },
                    modifier = Modifier
                        .widthIn(max = adaptive.browseMaxWidth)
                        .padding(horizontal = adaptive.browseHorizontalPadding, vertical = 24.dp)
                )
            } else if (isLoading && payload == null) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        LoadingIndicator(
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(40.dp)
                        )
                        Text(
                            text = "正在加载头衔及成就…",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else if (loadError != null && payload == null) {
                Column(
                    modifier = Modifier
                        .widthIn(max = adaptive.browseMaxWidth)
                        .padding(horizontal = adaptive.browseHorizontalPadding, vertical = 32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = loadError.orEmpty(),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FilledTonalButton(onClick = { loadData(forceRefresh = true) }) {
                        Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("重试")
                    }
                }
            } else {
                val data = payload ?: TitlesAndAchievementsPayload()
                LazyColumn(
                    modifier = Modifier
                        .widthIn(max = adaptive.browseMaxWidth)
                        .fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = adaptive.browseHorizontalPadding,
                        end = adaptive.browseHorizontalPadding,
                        top = 8.dp,
                        bottom = 36.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(18.dp)
                ) {
                    // 1. Account achievement level & score summary card
                    data.summary?.let { summary ->
                        item(key = "achievement_summary_card") {
                            AchievementOverviewCard(
                                summary = summary,
                                activeTitleLabel = resolveDisplayTitle(
                                    selectedKey = effectiveSelectedKey,
                                    options = data.titleOptions,
                                    summary = summary
                                )
                            )
                        }
                    }

                    // 2. Title radio selection section
                    item(key = "title_selector_section") {
                        TitleSelectionSection(
                            options = data.titleOptions.ifEmpty {
                                listOf(AchievementTitleOption(key = "", displayName = "不显示", isNone = true))
                            },
                            selectedKey = effectiveSelectedKey,
                            onSelectOption = { opt ->
                                val display = if (opt.isNone || opt.key.isBlank()) "" else opt.displayName
                                val ok = repository.userSettings.setSelectedAchievementTitle(
                                    titleKey = opt.key,
                                    displayName = display
                                )
                                if (ok) {
                                    // Clear profile cache so UserProfileScreen reflects the new title immediately
                                    repository.extraApi.evictUserCache(loggedInUser.username)
                                }
                            }
                        )
                    }

                    // 3. Fallback notice when full preferences HTML wall isn't available
                    if (!data.fallbackNotice.isNullOrBlank()) {
                        item(key = "achievements_fallback_notice") {
                            AchievementsFallbackCard(
                                message = data.fallbackNotice,
                                onRetry = { loadData(forceRefresh = true) },
                                onOpenInBrowser = {
                                    val url = ThbWikiSiteConfig.articleUrl("特殊:参数设置") + "#mw-prefsection-achievements"
                                    val opened = ExternalBrowserLauncher.openInExternalBrowser(context, url)
                                    if (!opened) {
                                        scope.launch {
                                            snackbarHostState.showSnackbar("未找到可用的外部浏览器")
                                        }
                                    }
                                }
                            )
                        }
                    }

                    // 4. Achievement progress wall
                    if (data.achievements.isNotEmpty()) {
                        item(key = "achievements_wall_header") {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                SettingsSectionHeader(
                                    title = "成就进度墙",
                                    badge = "${data.achievements.size} 项"
                                )
                                val achievedCount = remember(data.achievements) {
                                    data.achievements.count { it.hasAchievedAnyStage }
                                }
                                val inProgressCount = remember(data.achievements) {
                                    data.achievements.count { !it.isCompleted }
                                }
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    listOf(
                                        0 to "全部 (${data.achievements.size})",
                                        1 to "已达成 ($achievedCount)",
                                        2 to "进行中 ($inProgressCount)"
                                    ).forEach { (idx, label) ->
                                        val selected = filterTab == idx
                                        FilterChip(
                                            selected = selected,
                                            onClick = { filterTab = idx },
                                            shape = CircleShape,
                                            leadingIcon = if (selected) {
                                                {
                                                    Icon(
                                                        imageVector = Icons.Rounded.Check,
                                                        contentDescription = null,
                                                        modifier = Modifier.size(16.dp)
                                                    )
                                                }
                                            } else null,
                                            label = {
                                                Text(
                                                    text = label,
                                                    style = MaterialTheme.typography.labelMedium.copy(
                                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                                    )
                                                )
                                            },
                                            colors = FilterChipDefaults.filterChipColors(
                                                containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                                selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                                selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimaryContainer
                                            )
                                        )
                                    }
                                }
                            }
                        }

                        items(
                            items = filteredAchievements,
                            key = { it.id }
                        ) { item ->
                            AchievementProgressCard(item = item)
                        }
                    }
                }
            }
        }
    }

    if (showLoginSheet) {
        AuthLoginSheet(
            authRepository = repository.auth,
            contextHint = "登录后可查看与切换 THBWiki 个人头衔及成就进度",
            onDismiss = { showLoginSheet = false },
            onLoginSuccess = { user ->
                Toast.makeText(context, "已登录为 ${user.username}", Toast.LENGTH_SHORT).show()
            }
        )
    }
}

private fun resolveDisplayTitle(
    selectedKey: String,
    options: List<AchievementTitleOption>,
    summary: AchievementAccountSummary?
): String? {
    if (selectedKey.isBlank()) return null
    val matched = options.firstOrNull { it.key == selectedKey && !it.isNone }
    if (matched != null) return matched.displayName
    return summary?.currentTitleName?.takeIf { it.isNotBlank() }
}

@Composable
private fun LoggedOutAchievementsPlaceholder(
    onRequestLogin: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(MaterialShapes.SoftBurst.toShape())
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.EmojiEvents,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(28.dp)
                )
            }
            Text(
                text = "登录后查看头衔与成就",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = "头衔设置与成就进度关联至你的 THBWiki 账号。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            FilledTonalButton(
                onClick = onRequestLogin,
                shape = CircleShape,
                modifier = Modifier.heightIn(min = 44.dp)
            ) {
                Icon(Icons.AutoMirrored.Rounded.Login, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("登录账号", fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun AchievementOverviewCard(
    summary: AchievementAccountSummary,
    activeTitleLabel: String?,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.20f)),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .clip(MaterialShapes.SoftBurst.toShape())
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MilitaryTech,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(24.dp)
                    )
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Text(
                        text = activeTitleLabel?.let { "当前头衔：〈$it〉" } ?: "当前未佩戴头衔",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val metaParts = buildList {
                        summary.level?.let { add("等级 Lv.$it") }
                        summary.achievementCount?.let { add("已达成 $it 项") }
                    }
                    if (metaParts.isNotEmpty()) {
                        Text(
                            text = metaParts.joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            if (summary.score != null && summary.nextLevelScore != null) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "成就分数",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        val pctText = summary.progressPercent?.let { " ($it%)" }.orEmpty()
                        Text(
                            text = "${summary.score} / ${summary.nextLevelScore}$pctText",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    LinearProgressIndicator(
                        progress = { summary.progressFraction },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                            .clip(CircleShape),
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                        strokeCap = StrokeCap.Round
                    )
                }
            }
        }
    }
}

@Composable
private fun TitleSelectionSection(
    options: List<AchievementTitleOption>,
    selectedKey: String,
    onSelectOption: (AchievementTitleOption) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        SettingsSectionHeader(
            title = "佩戴头衔",
            badge = "账号同步"
        )
        Text(
            text = "头衔会显示在站内用户名称后方，点选后自动保存至账号。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 4.dp)
        )

        SettingsGroupedContainer {
            options.forEachIndexed { idx, opt ->
                val isSelected = opt.key == selectedKey
                SegmentedListItem(
                    onClick = { if (!isSelected) onSelectOption(opt) },
                    shapes = ListItemDefaults.segmentedShapes(index = idx, count = options.size),
                    colors = ListItemDefaults.segmentedColors(
                        containerColor = if (isSelected) {
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.36f)
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerLow
                        }
                    ),
                    leadingContent = {
                        RadioButton(
                            selected = isSelected,
                            onClick = { if (!isSelected) onSelectOption(opt) }
                        )
                    },
                    supportingContent = opt.description.takeIf { it.isNotBlank() }?.let { desc ->
                        {
                            Text(
                                text = desc,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    },
                    trailingContent = opt.iconUrl?.let { iconUrl ->
                        {
                            AsyncImage(
                                model = iconUrl,
                                contentDescription = null,
                                contentScale = ContentScale.Fit,
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(RoundedCornerShape(8.dp))
                            )
                        }
                    },
                    content = {
                        Text(
                            text = if (opt.isNone) opt.displayName else "〈${opt.displayName}〉",
                            style = MaterialTheme.typography.titleSmall.copy(
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                            ),
                            color = if (isSelected) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            }
                        )
                    },
                    modifier = Modifier.semantics { role = Role.RadioButton }
                )
            }
        }
    }
}

@Composable
private fun AchievementsFallbackCard(
    message: String,
    onRetry: () -> Unit,
    onOpenInBrowser: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Info,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .padding(top = 2.dp)
                        .size(18.dp)
                )
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                FilledTonalButton(
                    onClick = onRetry,
                    shape = CircleShape,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("重新拉取")
                }
                OutlinedButton(
                    onClick = onOpenInBrowser,
                    shape = CircleShape,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                ) {
                    Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("浏览器查看")
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AchievementProgressCard(
    item: AchievementProgressItem,
    modifier: Modifier = Modifier
) {
    var selectedStage by remember(item.id) { mutableStateOf<AchievementStageBadge?>(null) }

    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(
            width = 0.8.dp,
            color = if (item.isCompleted) {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)
            } else {
                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
            }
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
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(
                            if (item.hasAchievedAnyStage) {
                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerHigh
                            }
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    if (!item.iconUrl.isNullOrBlank()) {
                        AsyncImage(
                            model = item.iconUrl,
                            contentDescription = item.name,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .size(34.dp)
                                .clip(RoundedCornerShape(10.dp))
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            tint = if (item.hasAchievedAnyStage) {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Text(
                        text = item.name,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (item.description.isNotBlank()) {
                        Text(
                            text = item.description,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // Progress bar + current/target + percent
            if (item.progressText.isNotBlank() || item.targetCount != null || item.progressPercent != null) {
                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val numericLabel = when {
                            item.currentCount != null && item.targetCount != null ->
                                "${item.currentCount} / ${item.targetCount}"
                            else -> item.progressText
                        }
                        Text(
                            text = numericLabel,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        val pct = item.progressPercent ?: (item.progressFraction * 100f).toInt()
                        Text(
                            text = "$pct%",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            color = if (item.isCompleted) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
                    }
                    LinearProgressIndicator(
                        progress = { item.progressFraction },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(7.dp)
                            .clip(CircleShape),
                        color = if (item.isCompleted) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.tertiary
                        },
                        trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                        strokeCap = StrokeCap.Round
                    )
                }
            }

            // 1–5 tier stage badge pills
            if (item.stages.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    item.stages.forEach { stage ->
                        val isInspected = selectedStage?.stageNumber == stage.stageNumber
                        val (bg, fg) = when (stage.status) {
                            AchievementStageStatus.ACHIEVED ->
                                MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer
                            AchievementStageStatus.ACTIVE ->
                                MaterialTheme.colorScheme.tertiaryContainer to MaterialTheme.colorScheme.onTertiaryContainer
                            AchievementStageStatus.LOCKED ->
                                MaterialTheme.colorScheme.surfaceContainerHighest to MaterialTheme.colorScheme.onSurfaceVariant
                        }
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = bg,
                            border = if (isInspected) {
                                BorderStroke(1.2.dp, MaterialTheme.colorScheme.primary)
                            } else null,
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    selectedStage = if (isInspected) null else stage
                                }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = "阶段 ${stage.stageNumber}",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = fg,
                                    maxLines = 1,
                                    softWrap = false
                                )
                                if (stage.status == AchievementStageStatus.ACHIEVED) {
                                    Icon(
                                        imageVector = Icons.Rounded.Check,
                                        contentDescription = "已达成",
                                        tint = fg,
                                        modifier = Modifier.size(13.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                selectedStage?.let { stage ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            val titleLine = stage.title.ifBlank { "阶段 ${stage.stageNumber}" }
                            Text(
                                text = titleLine,
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            if (stage.description.isNotBlank()) {
                                Text(
                                    text = stage.description,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            val detailMeta = listOfNotNull(
                                stage.scoreText.takeIf { it.isNotBlank() }?.let { "分数：$it" },
                                stage.awardDateText.takeIf { it.isNotBlank() }
                            ).joinToString(" · ")
                            if (detailMeta.isNotBlank()) {
                                Text(
                                    text = detailMeta,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            // Achievers count + status / reset-cycle tags
            if (item.achieversText.isNotBlank() || item.tags.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    itemVerticalAlignment = Alignment.CenterVertically
                ) {
                    if (item.achieversText.isNotBlank()) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surfaceContainerHigh
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.People,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(13.dp)
                                )
                                Text(
                                    text = item.achieversText,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                    item.tags.forEach { tag ->
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)
                        ) {
                            Text(
                                text = tag,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
