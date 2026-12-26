package cc.thbwiki.reader.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.Reply
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Badge
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CalendarToday
import androidx.compose.material.icons.rounded.CardGiftcard
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.HistoryEdu
import androidx.compose.material.icons.rounded.Interests
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.PersonOutline
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.SmartToy
import androidx.compose.material.icons.rounded.ThumbUp
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material.icons.rounded.WorkspacePremium
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonGroup
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SplitButtonDefaults
import androidx.compose.material3.SplitButtonLayout
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.material3.TonalToggleButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.ripple
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cc.thbwiki.reader.ThbWikiApp
import cc.thbwiki.reader.data.auth.AuthSessionState
import cc.thbwiki.reader.data.model.ArticleRevisionSnapshot
import cc.thbwiki.reader.data.model.CommentThreadNode
import cc.thbwiki.reader.data.model.FlowThreadComment
import cc.thbwiki.reader.data.model.GalleryImage
import cc.thbwiki.reader.data.model.LoadedUserProfile
import cc.thbwiki.reader.data.model.UserAchievementInfo
import cc.thbwiki.reader.data.model.UserContributionItem
import cc.thbwiki.reader.data.model.UserGroupTier
import cc.thbwiki.reader.data.model.UserPageContentState
import cc.thbwiki.reader.data.model.UserProfileExtras
import cc.thbwiki.reader.data.model.UserProfileFormatters
import cc.thbwiki.reader.data.model.UserProfileInfoField
import cc.thbwiki.reader.data.model.UserSocialActivityItem
import cc.thbwiki.reader.data.model.UserSocialActivityKind
import cc.thbwiki.reader.data.model.UserSocialProfileData
import cc.thbwiki.reader.data.model.UserSocialRelationItem
import cc.thbwiki.reader.data.model.WikiFootnote
import cc.thbwiki.reader.data.model.WikiTargetRef
import cc.thbwiki.reader.data.model.WikiUserAccountKind
import cc.thbwiki.reader.data.model.WikiUserGroupBadge
import cc.thbwiki.reader.data.model.WikiUserIdentity
import cc.thbwiki.reader.data.model.WikiUserInfo
import cc.thbwiki.reader.data.model.buildCommentThreads
import cc.thbwiki.reader.data.network.NetworkErrorFormatter
import cc.thbwiki.reader.data.network.ThbWikiSiteConfig
import cc.thbwiki.reader.data.network.UserProfileExtraApi
import cc.thbwiki.reader.data.repository.WikiRepository
import cc.thbwiki.reader.ui.components.AuthLoginSheet
import cc.thbwiki.reader.ui.components.ExpressiveCategoryChip
import cc.thbwiki.reader.ui.components.ExpressiveExternalLinkChipGroup
import cc.thbwiki.reader.ui.components.ExpressiveLoadingView
import cc.thbwiki.reader.ui.components.ExternalLinkExtractor
import cc.thbwiki.reader.ui.components.safeNormalizedFraction
import cc.thbwiki.reader.ui.components.FLOW_THREAD_MAX_COMMENT_LENGTH
import cc.thbwiki.reader.ui.components.FlowThreadCommentComposerBar
import cc.thbwiki.reader.ui.components.FullscreenImageViewerDialog
import cc.thbwiki.reader.ui.components.NamespacePill
import cc.thbwiki.reader.ui.components.RevisionDiffBottomSheet
import cc.thbwiki.reader.ui.components.TouhouSparkleIcon
import cc.thbwiki.reader.ui.components.TouhouStarSectionHeader
import cc.thbwiki.reader.ui.components.WikiBlockView
import cc.thbwiki.reader.ui.components.WikiRichText
import cc.thbwiki.reader.ui.components.expressivePressMotion
import cc.thbwiki.reader.ui.components.wikiCollapseTransition
import cc.thbwiki.reader.ui.components.wikiDirectionalContentTransform
import cc.thbwiki.reader.ui.components.wikiExpandTransition
import cc.thbwiki.reader.ui.navigation.ExternalBrowserLauncher
import cc.thbwiki.reader.ui.navigation.ThbWikiLinkRouter
import cc.thbwiki.reader.ui.theme.LocalThbDarkTheme
import cc.thbwiki.reader.ui.theme.LocalThbReduceMotion
import cc.thbwiki.reader.ui.theme.ThbAdaptiveMetrics
import cc.thbwiki.reader.ui.theme.rememberThbAdaptiveMetrics
import coil.compose.AsyncImage
import coil.request.ImageRequest
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Pure-native Material 3 Expressive (MD3E) editorial user profile screen (Zero-WebView).
 *
 * Visual system:
 * - Breathable tonal surface hierarchy (`surfaceContainerLowest` canvas -> `surfaceContainerLow`
 *   monograph stage, metric blocks & segmented rows -> `surfaceContainerHigh` controls -> semantic
 *   `primary/secondary/tertiaryContainer` accents) with zero nested boxy frames.
 * - Organic `MaterialShapes` portrait framing, editorial display numerals (`displaySmall` /
 *   `headlineSmall`), collapsing `LargeFlexibleTopAppBar`, connected `ButtonGroup` +
 *   `TonalToggleButton` morphing switcher, `SplitButtonLayout` quick actions, `SegmentedListItem`
 *   contribution feed, and native [WikiBlockView] user-page rendering.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun UserProfileScreen(
    username: String,
    initialUserId: Int = 0,
    repository: WikiRepository,
    onBack: () -> Unit,
    onOpenArticle: (String) -> Unit,
    onOpenUserProfile: (username: String, userId: Int) -> Unit,
    onPreviewRevision: ((ArticleRevisionSnapshot) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val adaptive = rememberThbAdaptiveMetrics()
    val reduceMotion = LocalThbReduceMotion.current
    val snackbarHostState = remember { SnackbarHostState() }
    val fontScale by repository.preferences.fontScale.collectAsState(initial = 1.0f)

    val normalizedName = remember(username) {
        WikiUserIdentity.normalizeUsername(username).ifBlank { "匿名访客" }
    }
    val initialKind = remember(normalizedName, initialUserId) {
        WikiUserIdentity.classifyInitial(normalizedName, initialUserId)
    }
    val extraApi = repository.extraApi

    var profile by remember(normalizedName) { mutableStateOf<LoadedUserProfile?>(null) }
    var extras by remember(normalizedName) { mutableStateOf<UserProfileExtras?>(null) }
    var isInitialLoading by remember(normalizedName) { mutableStateOf(true) }
    var isLoadingExtras by remember(normalizedName) {
        mutableStateOf(
            initialKind != WikiUserAccountKind.ANONYMOUS_GUEST &&
                initialKind != WikiUserAccountKind.IP_ADDRESS
        )
    }
    var isRefreshing by remember(normalizedName) { mutableStateOf(false) }
    var isLoadingMoreContribs by remember(normalizedName) { mutableStateOf(false) }
    var fatalError by remember(normalizedName) { mutableStateOf<String?>(null) }

    // 0 = 个人主页, 1 = 最近编辑
    var selectedTab by rememberSaveable(normalizedName) {
        mutableIntStateOf(if (initialKind == WikiUserAccountKind.IP_ADDRESS) 1 else 0)
    }
    var hasAutoPickedTab by rememberSaveable(normalizedName) { mutableStateOf(false) }

    // User page interactive states
    var revealedHeimuIds by remember(normalizedName) { mutableStateOf<Set<String>>(emptySet()) }
    var viewerImage by remember { mutableStateOf<GalleryImage?>(null) }
    var activeFootnote by remember { mutableStateOf<WikiFootnote?>(null) }
    var activeDiffContribution by remember(normalizedName) { mutableStateOf<UserContributionItem?>(null) }

    // On-demand `用户Wiki:` state (never fetched or composed until explicitly clicked)
    var isUserWikiExpanded by remember(normalizedName) { mutableStateOf(false) }
    var onDemandUserWikiState by remember(normalizedName) { mutableStateOf<UserPageContentState?>(null) }
    var isLoadingUserWiki by remember(normalizedName) { mutableStateOf(false) }

    fun loadOnDemandUserWiki(forceRefresh: Boolean = false) {
        if (isLoadingUserWiki) return
        isUserWikiExpanded = true
        if (!forceRefresh && onDemandUserWikiState is UserPageContentState.Loaded) return
        scope.launch {
            isLoadingUserWiki = true
            onDemandUserWikiState = UserPageContentState.Loading
            val fetched = extraApi.loadUserWikiPage(
                rawUsername = normalizedName,
                forceRefresh = forceRefresh
            )
            onDemandUserWikiState = fetched
            isLoadingUserWiki = false
        }
    }

    // Visitor comments (FlowThread attached to `用户:<name>` pageId)
    val authState by repository.auth.sessionState.collectAsState()
    val liveTitleDisplay by repository.userSettings.resolvedAchievementTitleDisplay.collectAsState()
    val isViewingOwnProfile = (authState as? AuthSessionState.LoggedIn)?.user?.let { logged ->
        logged.username.equals(normalizedName, ignoreCase = true) ||
            (initialUserId > 0 && logged.userId == initialUserId)
    } == true
    var visitorPopularComments by remember(normalizedName) { mutableStateOf<List<FlowThreadComment>>(emptyList()) }
    var visitorLatestComments by remember(normalizedName) { mutableStateOf<List<FlowThreadComment>>(emptyList()) }
    var visitorCommentsLoaded by remember(normalizedName) { mutableStateOf(false) }
    var isLoadingVisitorComments by remember(normalizedName) { mutableStateOf(false) }
    var showVisitorCommentsSheet by remember(normalizedName) { mutableStateOf(false) }
    var showLoginSheet by remember(normalizedName) { mutableStateOf(false) }
    var visitorCommentDraft by remember(normalizedName) { mutableStateOf("") }
    var visitorReplyTarget by remember(normalizedName) { mutableStateOf<FlowThreadComment?>(null) }
    var isSubmittingVisitorComment by remember(normalizedName) { mutableStateOf(false) }
    var visitorCommentError by remember(normalizedName) { mutableStateOf<String?>(null) }
    val visitorCommentFocusRequester = remember(normalizedName) { FocusRequester() }

    fun loadVisitorComments(pageId: Int, forceRefresh: Boolean = false) {
        if (pageId <= 0) return
        scope.launch {
            isLoadingVisitorComments = true
            runCatching {
                repository.loadComments(pageId = pageId, forceRefresh = forceRefresh)
            }.onSuccess { (popular, latest) ->
                visitorPopularComments = popular
                visitorLatestComments = latest
                visitorCommentsLoaded = true
            }
            isLoadingVisitorComments = false
        }
    }

    fun loadProfile(forceRefresh: Boolean = false) {
        if (profile == null) {
            isInitialLoading = true
        } else {
            isRefreshing = true
        }
        fatalError = null
        if (forceRefresh) {
            isUserWikiExpanded = false
            onDemandUserWikiState = null
            isLoadingUserWiki = false
        }

        scope.launch {
            runCatching {
                repository.loadUserProfile(
                    rawUsername = normalizedName,
                    initialUserId = initialUserId,
                    forceRefresh = forceRefresh
                )
            }.onSuccess { loaded ->
                profile = loaded
                isInitialLoading = false
                isRefreshing = false
                // Smart initial tab: IP editors without a user page land directly on their contributions
                if (!hasAutoPickedTab) {
                    hasAutoPickedTab = true
                    if (loaded.userInfo.accountKind == WikiUserAccountKind.IP_ADDRESS &&
                        loaded.userPageState is UserPageContentState.NotCreated &&
                        loaded.contributions.isNotEmpty()
                    ) {
                        selectedTab = 1
                    }
                }
            }.onFailure { e ->
                val formatted = NetworkErrorFormatter.format(e, "用户「$normalizedName」主页")
                if (profile == null) {
                    fatalError = "${formatted.title}\n${formatted.reason}\n${formatted.hint}"
                } else {
                    snackbarHostState.showSnackbar(formatted.toCompactMessage())
                }
                isInitialLoading = false
                isRefreshing = false
            }
        }

        if (initialKind != WikiUserAccountKind.ANONYMOUS_GUEST &&
            initialKind != WikiUserAccountKind.IP_ADDRESS
        ) {
            scope.launch {
                isLoadingExtras = true
                runCatching {
                    extraApi.loadUserExtras(rawUsername = normalizedName, forceRefresh = forceRefresh)
                }.onSuccess { loadedExtras ->
                    extras = loadedExtras
                    if (loadedExtras.userPageId > 0) {
                        loadVisitorComments(loadedExtras.userPageId, forceRefresh = forceRefresh)
                    }
                }
                isLoadingExtras = false
            }
        } else {
            isLoadingExtras = false
        }
    }

    fun loadMoreContributions() {
        val current = profile ?: return
        val token = current.contributionsContinue ?: return
        if (isLoadingMoreContribs) return
        scope.launch {
            isLoadingMoreContribs = true
            runCatching {
                repository.loadMoreUserContributions(
                    rawUsername = current.userInfo.username,
                    continueToken = token,
                    limit = 30
                )
            }.onSuccess { more ->
                val seen = current.contributions.mapTo(HashSet()) { "${it.revId}_${it.timestampIso}_${it.title}" }
                val merged = current.contributions + more.items.filter {
                    "${it.revId}_${it.timestampIso}_${it.title}" !in seen
                }
                profile = current.copy(
                    contributions = merged,
                    contributionsContinue = more.nextContinue
                )
            }.onFailure { e ->
                snackbarHostState.showSnackbar(
                    NetworkErrorFormatter.format(e, "更多编辑记录").toCompactMessage()
                )
            }
            isLoadingMoreContribs = false
        }
    }

    LaunchedEffect(normalizedName) {
        loadProfile(forceRefresh = false)
    }

    fun openExternalUrl(url: String) {
        val opened = ExternalBrowserLauncher.openInExternalBrowser(context, url)
        if (!opened) {
            scope.launch { snackbarHostState.showSnackbar("未找到可用的外部浏览器") }
        }
    }

    fun copyUserProfileUrl(userInfo: WikiUserInfo) {
        val targetPage = if (userInfo.accountKind == WikiUserAccountKind.IP_ADDRESS) {
            "特殊:用户贡献/${userInfo.username}"
        } else {
            "用户:${userInfo.username}"
        }
        val url = ThbWikiSiteConfig.articleUrl(targetPage)
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        cm?.setPrimaryClip(ClipData.newPlainText("THBWiki 用户主页", url))
        scope.launch { snackbarHostState.showSnackbar("已复制链接：$url") }
    }

    fun shareUserProfile(userInfo: WikiUserInfo) {
        val targetPage = if (userInfo.accountKind == WikiUserAccountKind.IP_ADDRESS) {
            "特殊:用户贡献/${userInfo.username}"
        } else {
            "用户:${userInfo.username}"
        }
        val url = ThbWikiSiteConfig.articleUrl(targetPage)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "${userInfo.username} - THBWiki")
            putExtra(Intent.EXTRA_TEXT, "${userInfo.username} 的 THBWiki 主页\n$url")
        }
        runCatching {
            context.startActivity(Intent.createChooser(intent, "分享 THBWiki 用户主页"))
        }
    }

    fun handleUserPageWikiLink(rawTarget: String) {
        val contribUser = ThbWikiLinkRouter.extractContributionsUsernameFromTitle(rawTarget)
        if (contribUser != null) {
            if (contribUser.equals(normalizedName, ignoreCase = true)) {
                selectedTab = 1
            } else {
                onOpenUserProfile(contribUser, 0)
            }
            return
        }
        val directUser = WikiUserIdentity.extractDirectUserPageName(rawTarget)
        if (directUser != null && !directUser.equals(normalizedName, ignoreCase = true)) {
            onOpenUserProfile(directUser, 0)
            return
        }
        if (ThbWikiLinkRouter.isSpecialPageTitle(rawTarget)) {
            openExternalUrl(ThbWikiSiteConfig.articleUrl(rawTarget))
            return
        }
        onOpenArticle(rawTarget)
    }

    val effectiveUserInfo = profile?.userInfo ?: WikiUserInfo(
        userId = initialUserId.coerceAtLeast(0),
        username = normalizedName,
        accountKind = initialKind
    )
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val isTopBarCollapsed by remember(scrollBehavior) {
        derivedStateOf { safeNormalizedFraction(scrollBehavior.state.collapsedFraction) > 0.58f }
    }
    val collapsedAvatarProgress by animateFloatAsState(
        targetValue = if (isTopBarCollapsed) 1f else 0f,
        animationSpec = if (reduceMotion) snap() else MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "collapsedTopBarAvatarReveal"
    )
    val topBarSubtitle = remember(effectiveUserInfo, profile) {
        buildTopBarSubtitle(effectiveUserInfo, profile)
    }

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            Column(modifier = Modifier.fillMaxWidth()) {
                LargeFlexibleTopAppBar(
                    title = {
                        val safeCollapsedProgress = safeNormalizedFraction(collapsedAvatarProgress)
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(if (safeCollapsedProgress > 0.05f) 10.dp else 0.dp)
                        ) {
                            if (safeCollapsedProgress > 0.02f) {
                                MiniOrganicAvatar(
                                    userInfo = effectiveUserInfo,
                                    modifier = Modifier
                                        .size((28f * safeCollapsedProgress).dp)
                                        .graphicsLayer {
                                            alpha = safeCollapsedProgress
                                            scaleX = 0.72f + 0.28f * safeCollapsedProgress
                                            scaleY = 0.72f + 0.28f * safeCollapsedProgress
                                        }
                                )
                            }
                            Text(
                                text = effectiveUserInfo.username,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    },
                    subtitle = {
                        Text(
                            text = topBarSubtitle,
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
                        if (effectiveUserInfo.accountKind != WikiUserAccountKind.ANONYMOUS_GUEST) {
                            IconButton(
                                onClick = { loadProfile(forceRefresh = true) },
                                enabled = !isRefreshing && !isInitialLoading
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = "刷新用户主页"
                                )
                            }
                            IconButton(onClick = { shareUserProfile(effectiveUserInfo) }) {
                                Icon(
                                    imageVector = Icons.Rounded.Share,
                                    contentDescription = "分享用户主页"
                                )
                            }
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                        scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                        navigationIconContentColor = MaterialTheme.colorScheme.onSurface,
                        titleContentColor = MaterialTheme.colorScheme.onSurface,
                        subtitleContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        actionIconContentColor = MaterialTheme.colorScheme.onSurfaceVariant
                    ),
                    scrollBehavior = scrollBehavior
                )

                AnimatedVisibility(
                    visible = isRefreshing,
                    enter = wikiExpandTransition(),
                    exit = wikiCollapseTransition()
                ) {
                    LinearWavyProgressIndicator(
                        modifier = Modifier.fillMaxWidth(),
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                        amplitude = if (reduceMotion) 0f else 1f,
                        wavelength = 24.dp
                    )
                }
            }
        }
    ) { innerPadding ->
        val contentMaxWidth = if (adaptive.isExpandedOrWider) 860.dp else adaptive.articleMaxReadingWidth
        val hPad = adaptive.browseHorizontalPadding
        val screenPhase = when {
            isInitialLoading -> 0
            fatalError != null && profile == null -> 1
            else -> 2
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            val spatialSpec = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
            val effectsSpec = MaterialTheme.motionScheme.fastEffectsSpec<Float>()

            AnimatedContent(
                targetState = screenPhase,
                transitionSpec = {
                    if (reduceMotion) {
                        fadeIn(snap()) togetherWith fadeOut(snap())
                    } else {
                        (fadeIn(effectsSpec) + scaleIn(spatialSpec, initialScale = 0.975f))
                            .togetherWith(fadeOut(effectsSpec))
                    }
                },
                label = "userProfileScreenPhase",
                modifier = Modifier.fillMaxSize()
            ) { phase ->
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.TopCenter
                ) {
                    when (phase) {
                        0 -> {
                            Column(
                                modifier = Modifier
                                    .widthIn(max = contentMaxWidth)
                                    .fillMaxSize()
                                    .padding(horizontal = hPad),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                ExpressiveLoadingView(
                                    message = "正在整理 ${effectiveUserInfo.username} 的幻想乡档案…",
                                    contained = true
                                )
                                Spacer(Modifier.height(10.dp))
                                LinearWavyProgressIndicator(
                                    modifier = Modifier.width(176.dp),
                                    color = MaterialTheme.colorScheme.primary,
                                    trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                                    amplitude = if (reduceMotion) 0f else 1f,
                                    wavelength = 22.dp
                                )
                            }
                        }

                        1 -> {
                            UserProfileErrorState(
                                errorText = fatalError.orEmpty(),
                                onRetry = { loadProfile(forceRefresh = true) },
                                modifier = Modifier
                                    .widthIn(max = contentMaxWidth)
                                    .fillMaxWidth()
                                    .padding(horizontal = hPad, vertical = 28.dp)
                            )
                        }

                        else -> {
                            val loaded = profile ?: return@Box
                            val isAnonymousOnly = loaded.userInfo.accountKind == WikiUserAccountKind.ANONYMOUS_GUEST
                            val forwardTransform = wikiDirectionalContentTransform(forward = true, slideDistance = 20.dp)
                            val backwardTransform = wikiDirectionalContentTransform(forward = false, slideDistance = 20.dp)

                            LazyColumn(
                                modifier = Modifier
                                    .widthIn(max = contentMaxWidth)
                                    .fillMaxSize(),
                                contentPadding = PaddingValues(
                                    start = hPad,
                                    end = hPad,
                                    top = 6.dp,
                                    bottom = 48.dp
                                ),
                                verticalArrangement = Arrangement.spacedBy(20.dp)
                            ) {
                                // 1. Borderless Editorial Hero Portrait & Identity Stage
                                item(key = "profile_hero") {
                                    val userWikiTitle = extras?.userWikiPageTitle
                                    val baseAchievement = extras?.socialProfile?.achievement
                                    val effectiveAchievement = remember(baseAchievement, isViewingOwnProfile, liveTitleDisplay) {
                                        if (!isViewingOwnProfile || liveTitleDisplay == null) {
                                            baseAchievement
                                        } else {
                                            val cleanTitle = liveTitleDisplay?.trim()?.takeIf { it.isNotBlank() }
                                            (baseAchievement ?: UserAchievementInfo()).copy(
                                                currentTitle = cleanTitle,
                                                currentTitleDescription = if (cleanTitle == null) null else baseAchievement?.currentTitleDescription
                                            )
                                        }
                                    }
                                    UserProfileHeroAtelier(
                                        profile = loaded,
                                        achievement = effectiveAchievement,
                                        userWikiPageTitle = userWikiTitle,
                                        adaptive = adaptive,
                                        collapsedFractionProvider = {
                                            safeNormalizedFraction(scrollBehavior.state.collapsedFraction)
                                        },
                                        onAvatarClick = {
                                            if (loaded.userInfo.accountKind == WikiUserAccountKind.REGISTERED &&
                                                loaded.userInfo.userId > 0
                                            ) {
                                                viewerImage = GalleryImage(
                                                    thumbnailUrl = loaded.userInfo.avatarUrl,
                                                    fullUrl = loaded.userInfo.avatarUrl,
                                                    caption = "${loaded.userInfo.username} 的头像"
                                                )
                                            }
                                        },
                                        onAchievementTitleClick = { info ->
                                            val desc = info.currentTitleDescription
                                            if (!desc.isNullOrBlank()) {
                                                scope.launch {
                                                    snackbarHostState.showSnackbar("头衔「${info.currentTitle.orEmpty()}」：$desc")
                                                }
                                            }
                                        },
                                        onOpenTalkPage = {
                                            onOpenArticle("用户讨论:${loaded.userInfo.username}")
                                        },
                                        onOpenUserPageAsArticle = {
                                            onOpenArticle(userWikiTitle ?: "用户:${loaded.userInfo.username}")
                                        },
                                        onOpenInBrowser = {
                                            val target = if (loaded.userInfo.accountKind == WikiUserAccountKind.IP_ADDRESS) {
                                                "特殊:用户贡献/${loaded.userInfo.username}"
                                            } else {
                                                "用户:${loaded.userInfo.username}"
                                            }
                                            openExternalUrl(ThbWikiSiteConfig.articleUrl(target))
                                        },
                                        onOpenContribsInBrowser = {
                                            openExternalUrl(
                                                ThbWikiSiteConfig.articleUrl("特殊:用户贡献/${loaded.userInfo.username}")
                                            )
                                        },
                                        onCopyLink = { copyUserProfileUrl(loaded.userInfo) },
                                        onBack = onBack
                                    )
                                }

                                // 2. Sculpted Editorial Metric Band (independent tonal tier, zero box-in-box)
                                if (loaded.userInfo.accountKind == WikiUserAccountKind.REGISTERED ||
                                    loaded.userInfo.accountKind == WikiUserAccountKind.IP_ADDRESS
                                ) {
                                    item(key = "profile_metrics") {
                                        UserMetricsLedger(
                                            profile = loaded,
                                            achievement = extras?.socialProfile?.achievement,
                                            adaptive = adaptive,
                                            onJumpToContributions = { selectedTab = 1 }
                                        )
                                    }
                                }

                                if (isAnonymousOnly) {
                                    item(key = "anonymous_guest_notice") {
                                        AnonymousGuestNoticeCard(
                                            username = loaded.userInfo.username,
                                            onBack = onBack
                                        )
                                    }
                                } else {
                                    // 3. Official MD3E Connected ButtonGroup + TonalToggleButton Switcher
                                    item(key = "profile_tab_switcher") {
                                        UserProfileModeButtonGroup(
                                            selectedTab = selectedTab,
                                            contributionCount = loaded.contributions.size,
                                            hasMoreContributions = loaded.contributionsContinue != null,
                                            onSelectTab = { selectedTab = it }
                                        )
                                    }

                                    // 4. Smooth AnimatedContent between Personal Intro Page & Recent Contributions
                                    item(key = "profile_tab_content") {
                                        val effectiveUserPageId = extras?.userPageId ?: 0
                                        val userWikiPageTitle = extras?.userWikiPageTitle
                                        val activeLoadedWikiPage =
                                            (onDemandUserWikiState as? UserPageContentState.Loaded)
                                                ?.takeIf { isUserWikiExpanded && it.hasRenderableContent }
                                                ?: (loaded.userPageState as? UserPageContentState.Loaded)
                                                    ?.takeIf { it.hasRenderableContent }

                                        AnimatedContent(
                                            targetState = selectedTab,
                                            transitionSpec = {
                                                if (targetState > initialState) forwardTransform else backwardTransform
                                            },
                                            label = "userProfileTabSwitch"
                                        ) { tab ->
                                            if (tab == 0) {
                                                UserIntroPageSection(
                                                    userInfo = loaded.userInfo,
                                                    pageState = loaded.userPageState,
                                                    userWikiPageTitle = userWikiPageTitle,
                                                    onDemandUserWikiState = onDemandUserWikiState,
                                                    isUserWikiExpanded = isUserWikiExpanded,
                                                    isLoadingUserWiki = isLoadingUserWiki,
                                                    socialProfile = extras?.socialProfile,
                                                    isLoadingExtras = isLoadingExtras,
                                                    userPageId = effectiveUserPageId,
                                                    visitorPopularComments = visitorPopularComments,
                                                    visitorLatestComments = visitorLatestComments,
                                                    visitorCommentsLoaded = visitorCommentsLoaded,
                                                    isLoadingVisitorComments = isLoadingVisitorComments,
                                                    contributionCount = loaded.contributions.size,
                                                    fontScale = fontScale,
                                                    revealedHeimuIds = revealedHeimuIds,
                                                    onToggleHeimu = { id ->
                                                        revealedHeimuIds = if (id in revealedHeimuIds) {
                                                            revealedHeimuIds - id
                                                        } else {
                                                            revealedHeimuIds + id
                                                        }
                                                    },
                                                    onWikiLinkClick = ::handleUserPageWikiLink,
                                                    onRedLinkClick = { target ->
                                                        scope.launch {
                                                            snackbarHostState.showSnackbar("词条「$target」尚未创建")
                                                        }
                                                    },
                                                    onExternalLinkClick = ::openExternalUrl,
                                                    onFootnoteClick = { fnId ->
                                                        val footnotes = activeLoadedWikiPage?.footnotes.orEmpty()
                                                        val decoded = WikiTargetRef.decodeFragment(fnId)
                                                        val found = footnotes[decoded]
                                                            ?: footnotes[fnId]
                                                            ?: footnotes.entries.firstOrNull {
                                                                it.key.equals(decoded, ignoreCase = true) ||
                                                                    it.key.endsWith("_$decoded")
                                                            }?.value
                                                        if (found != null) {
                                                            activeFootnote = found
                                                        } else {
                                                            scope.launch { snackbarHostState.showSnackbar("未找到对应参考注释") }
                                                        }
                                                    },
                                                    onImageClick = { viewerImage = it },
                                                    onOpenUserProfile = onOpenUserProfile,
                                                    onOpenAsArticle = onOpenArticle,
                                                    onLoadUserWiki = { loadOnDemandUserWiki(forceRefresh = false) },
                                                    onRetryUserWiki = { loadOnDemandUserWiki(forceRefresh = true) },
                                                    onCollapseUserWiki = { isUserWikiExpanded = false },
                                                    onOpenVisitorComments = {
                                                        showVisitorCommentsSheet = true
                                                        if (!visitorCommentsLoaded && effectiveUserPageId > 0) {
                                                            loadVisitorComments(effectiveUserPageId, forceRefresh = false)
                                                        }
                                                    },
                                                    onSwitchToContributions = { selectedTab = 1 },
                                                    onOpenTalkPage = {
                                                        onOpenArticle("用户讨论:${loaded.userInfo.username}")
                                                    },
                                                    onRetry = { loadProfile(forceRefresh = true) }
                                                )
                                            } else {
                                                UserContributionsSection(
                                                    userInfo = loaded.userInfo,
                                                    contributions = loaded.contributions,
                                                    hasMore = loaded.contributionsContinue != null,
                                                    isLoadingMore = isLoadingMoreContribs,
                                                    onInspectDiff = { contrib ->
                                                        activeDiffContribution = contrib
                                                    },
                                                    onLoadMore = ::loadMoreContributions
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

    viewerImage?.let { img ->
        FullscreenImageViewerDialog(
            image = img,
            onDismiss = { viewerImage = null }
        )
    }

    activeFootnote?.let { fn ->
        ModalBottomSheet(onDismissRequest = { activeFootnote = null }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 22.dp, vertical = 12.dp)
                    .navigationBarsPadding()
            ) {
                Text(
                    text = "参考注释 [${fn.label}]",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(Modifier.height(10.dp))
                if (fn.spans.isNotEmpty()) {
                    WikiRichText(
                        spans = fn.spans,
                        style = MaterialTheme.typography.bodyMedium,
                        fontScale = fontScale,
                        revealedHeimuIds = revealedHeimuIds,
                        onToggleHeimu = { id ->
                            revealedHeimuIds = if (id in revealedHeimuIds) {
                                revealedHeimuIds - id
                            } else {
                                revealedHeimuIds + id
                            }
                        },
                        onWikiLinkClick = { target ->
                            activeFootnote = null
                            handleUserPageWikiLink(target)
                        },
                        onRedLinkClick = { target ->
                            scope.launch { snackbarHostState.showSnackbar("词条「$target」尚未创建") }
                        },
                        onExternalLinkClick = ::openExternalUrl
                    )
                } else {
                    Text(
                        text = fn.text,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                Spacer(Modifier.height(18.dp))
            }
        }
    }

    activeDiffContribution?.let { contrib ->
        RevisionDiffBottomSheet(
            contribution = contrib,
            extraApi = extraApi,
            username = effectiveUserInfo.username,
            userId = effectiveUserInfo.userId,
            onDismiss = { activeDiffContribution = null },
            onOpenArticle = { targetTitle ->
                activeDiffContribution = null
                onOpenArticle(targetTitle)
            },
            onPreviewRevision = onPreviewRevision?.let { preview ->
                { snapshot ->
                    activeDiffContribution = null
                    preview(snapshot)
                }
            },
            onOpenUserProfile = { targetUser, targetUid ->
                activeDiffContribution = null
                if (!targetUser.equals(normalizedName, ignoreCase = true)) {
                    onOpenUserProfile(targetUser, targetUid)
                }
            },
            onBrowserLaunchFailed = {
                scope.launch { snackbarHostState.showSnackbar("未找到可用的外部浏览器") }
            }
        )
    }

    val visitorPageId = extras?.userPageId ?: 0
    if (showVisitorCommentsSheet && visitorPageId > 0) {
        UserVisitorCommentsBottomSheet(
            ownerUsername = effectiveUserInfo.username,
            pageId = visitorPageId,
            authState = authState,
            popularComments = visitorPopularComments,
            latestComments = visitorLatestComments,
            isLoading = isLoadingVisitorComments,
            draftText = visitorCommentDraft,
            onDraftChange = { visitorCommentDraft = it },
            replyTarget = visitorReplyTarget,
            onSelectReplyTarget = { target ->
                visitorReplyTarget = target
                runCatching { visitorCommentFocusRequester.requestFocus() }
            },
            onCancelReply = { visitorReplyTarget = null },
            isSubmitting = isSubmittingVisitorComment,
            submitError = visitorCommentError,
            onDismissError = { visitorCommentError = null },
            onSubmit = {
                val content = visitorCommentDraft.trim()
                if (content.isNotEmpty() && content.length <= FLOW_THREAD_MAX_COMMENT_LENGTH && !isSubmittingVisitorComment) {
                    scope.launch {
                        isSubmittingVisitorComment = true
                        visitorCommentError = null
                        val res = repository.postComment(
                            pageId = visitorPageId,
                            content = content,
                            parentPostId = visitorReplyTarget?.id
                        )
                        res.onSuccess {
                            visitorCommentDraft = ""
                            visitorReplyTarget = null
                            loadVisitorComments(visitorPageId, forceRefresh = true)
                        }.onFailure { e ->
                            visitorCommentError = NetworkErrorFormatter.format(e, "提交留言").toCompactMessage()
                        }
                        isSubmittingVisitorComment = false
                    }
                }
            },
            onRequestLogin = { showLoginSheet = true },
            onRefresh = { loadVisitorComments(visitorPageId, forceRefresh = true) },
            onOpenUserProfile = { targetName, targetUid ->
                if (!targetName.equals(normalizedName, ignoreCase = true)) {
                    showVisitorCommentsSheet = false
                    onOpenUserProfile(targetName, targetUid)
                }
            },
            inputFocusRequester = visitorCommentFocusRequester,
            onDismiss = {
                if (!isSubmittingVisitorComment) {
                    showVisitorCommentsSheet = false
                }
            }
        )
    }

    if (showLoginSheet) {
        AuthLoginSheet(
            authRepository = repository.auth,
            onDismiss = { showLoginSheet = false },
            onLoginSuccess = {
                showLoginSheet = false
                scope.launch { snackbarHostState.showSnackbar("登录成功，现在可以发表访客留言") }
            },
            contextHint = "登录后即可在 ${effectiveUserInfo.username} 的主页留言板发表留言"
        )
    }
}

private fun buildTopBarSubtitle(
    userInfo: WikiUserInfo,
    profile: LoadedUserProfile?
): String = when (userInfo.accountKind) {
    WikiUserAccountKind.ANONYMOUS_GUEST -> "评论区匿名访客 · 未绑定注册账号"
    WikiUserAccountKind.IP_ADDRESS -> {
        val count = profile?.contributions?.size ?: 0
        if (count > 0) "IP 访客 · 近期公开编辑 $count 条" else "IP 访客 · 公开编辑档案"
    }
    WikiUserAccountKind.MISSING -> "未在 THBWiki 注册的用户名"
    WikiUserAccountKind.REGISTERED -> {
        val parts = buildList {
            if (userInfo.userId > 0) add("UID #${userInfo.userId}")
            val primaryBadge = userInfo.badges.firstOrNull()?.label
            if (!primaryBadge.isNullOrBlank()) add(primaryBadge)
            if (!userInfo.registrationIso.isNullOrBlank()) {
                add("加入 ${UserProfileFormatters.formatTenureDuration(userInfo.registrationIso)}")
            }
        }
        parts.joinToString(" · ").ifBlank { "THBWiki 编者" }
    }
}

@Composable
private fun organicAvatarShapeFor(userInfo: WikiUserInfo): Shape = when {
    userInfo.accountKind == WikiUserAccountKind.IP_ADDRESS -> MaterialShapes.Clover4Leaf.toShape()
    userInfo.accountKind == WikiUserAccountKind.ANONYMOUS_GUEST ||
        userInfo.accountKind == WikiUserAccountKind.MISSING -> MaterialShapes.Ghostish.toShape()
    userInfo.isPrivilegedStaff -> MaterialShapes.Flower.toShape()
    userInfo.isBot -> MaterialShapes.Gem.toShape()
    else -> MaterialShapes.Cookie9Sided.toShape()
}

@Composable
private fun MiniOrganicAvatar(
    userInfo: WikiUserInfo,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val shape = organicAvatarShapeFor(userInfo)
    val isRegistered = userInfo.accountKind == WikiUserAccountKind.REGISTERED
    val avatarRequest = remember(context, userInfo.avatarUrl) {
        ImageRequest.Builder(context)
            .data(userInfo.avatarUrl)
            .size(96, 96)
            .build()
    }
    Box(
        modifier = modifier
            .clip(shape)
            .background(
                if (isRegistered) MaterialTheme.colorScheme.primaryContainer
                else MaterialTheme.colorScheme.surfaceContainerHighest
            ),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = userInfo.username.take(1).uppercase(),
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
            color = if (isRegistered) MaterialTheme.colorScheme.onPrimaryContainer
            else MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (isRegistered && userInfo.userId > 0) {
            AsyncImage(
                model = avatarRequest,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

/**
 * Borderless editorial monograph hero stage:
 * - Soft ambient avatar tint + subtle Gensokyo concentric orbital geometry
 * - Large organic `MaterialShapes` portrait with restrained slow-drift halo (disabled under reduceMotion)
 * - Authentic THBWiki user-group organic seals & integrated quick actions (`SplitButtonLayout`)
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun UserProfileHeroAtelier(
    profile: LoadedUserProfile,
    achievement: UserAchievementInfo?,
    userWikiPageTitle: String?,
    adaptive: ThbAdaptiveMetrics,
    collapsedFractionProvider: () -> Float,
    onAvatarClick: () -> Unit,
    onAchievementTitleClick: (UserAchievementInfo) -> Unit,
    onOpenTalkPage: () -> Unit,
    onOpenUserPageAsArticle: () -> Unit,
    onOpenInBrowser: () -> Unit,
    onOpenContribsInBrowser: () -> Unit,
    onCopyLink: () -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val userInfo = profile.userInfo
    val reduceMotion = LocalThbReduceMotion.current
    val isDark = LocalThbDarkTheme.current
    val avatarShape = organicAvatarShapeFor(userInfo)
    val haloShape = MaterialShapes.SoftBurst.toShape()
    val sealShape = MaterialShapes.Burst.toShape()
    val isRegistered = userInfo.accountKind == WikiUserAccountKind.REGISTERED
    val avatarInteraction = remember { MutableInteractionSource() }
    val browserBtnInteraction = remember { MutableInteractionSource() }
    val ambientWashRequest = remember(context, userInfo.avatarUrl) {
        ImageRequest.Builder(context)
            .data(userInfo.avatarUrl)
            .size(96, 96)
            .crossfade(false)
            .build()
    }
    val portraitRequest = remember(context, userInfo.avatarUrl) {
        ImageRequest.Builder(context)
            .data(userInfo.avatarUrl)
            .size(256, 256)
            .build()
    }

    val primary = MaterialTheme.colorScheme.primary
    val tertiary = MaterialTheme.colorScheme.tertiary
    val heroBaseColor = when (userInfo.accountKind) {
        WikiUserAccountKind.REGISTERED -> MaterialTheme.colorScheme.surfaceContainerLow
        WikiUserAccountKind.IP_ADDRESS -> MaterialTheme.colorScheme.surfaceContainerLow
        WikiUserAccountKind.ANONYMOUS_GUEST,
        WikiUserAccountKind.MISSING -> MaterialTheme.colorScheme.surfaceContainerLow
    }

    // Tranquil editorial halo rotation (state read deferred to graphicsLayer to avoid 120Hz full-hero recomposition)
    val haloAngleState: State<Float> = if (reduceMotion || !isRegistered) {
        remember { mutableFloatStateOf(0f) }
    } else {
        val infinite = rememberInfiniteTransition(label = "profileHaloDrift")
        infinite.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 48_000, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "profileHaloRotation"
        )
    }

    val portraitOuterSize = if (adaptive.isMediumOrWider) 108.dp else 96.dp
    val portraitInnerSize = if (adaptive.isMediumOrWider) 90.dp else 80.dp

    Surface(
        shape = RoundedCornerShape(32.dp),
        color = heroBaseColor,
        modifier = Modifier.fillMaxWidth()
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            // Subtle blurred ambient wash sourced from a downsampled avatar bitmap (prevents RenderEffect/FBO OOM)
            if (isRegistered && userInfo.userId > 0) {
                AsyncImage(
                    model = ambientWashRequest,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .matchParentSize()
                        .blur(56.dp)
                        .alpha(if (isDark) 0.16f else 0.11f)
                )
            }

            // Soft tonal scrim ensuring high contrast across light, dark, and Dynamic Color palettes
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(
                        Brush.verticalGradient(
                            0.0f to heroBaseColor.copy(alpha = if (isDark) 0.72f else 0.78f),
                            0.65f to heroBaseColor.copy(alpha = if (isDark) 0.88f else 0.90f),
                            1.0f to heroBaseColor.copy(alpha = 0.96f)
                        )
                    )
            )

            // Quiet Touhou-inspired concentric orbital arcs drawn in semantic theme tokens
            Canvas(modifier = Modifier.matchParentSize()) {
                val center = Offset(size.width * 0.92f, size.height * 0.14f)
                val arcColorPrimary = primary.copy(alpha = if (isDark) 0.11f else 0.08f)
                val arcColorTertiary = tertiary.copy(alpha = if (isDark) 0.09f else 0.07f)
                listOf(54.dp.toPx(), 92.dp.toPx(), 132.dp.toPx()).forEachIndexed { idx, r ->
                    drawCircle(
                        color = if (idx == 1) arcColorTertiary else arcColorPrimary,
                        radius = r,
                        center = center,
                        style = Stroke(width = 1.15.dp.toPx())
                    )
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 22.dp, vertical = 22.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(18.dp)
                ) {
                    // Organic Portrait Medallion (scroll scale read in draw phase to avoid scroll-frame recomposition)
                    Box(
                        modifier = Modifier
                            .size(portraitOuterSize)
                            .graphicsLayer {
                                val s = if (reduceMotion) 1f else safeNormalizedFraction(
                                    1f - 0.045f * safeNormalizedFraction(collapsedFractionProvider()),
                                    min = 0.95f,
                                    max = 1f
                                )
                                scaleX = s
                                scaleY = s
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer { rotationZ = haloAngleState.value }
                                .clip(haloShape)
                                .background(
                                    when {
                                        userInfo.isPrivilegedStaff -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.78f)
                                        isRegistered -> MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.62f)
                                        userInfo.accountKind == WikiUserAccountKind.IP_ADDRESS ->
                                            MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f)
                                        else -> MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.85f)
                                    }
                                )
                        )

                        Box(
                            modifier = Modifier
                                .size(portraitInnerSize)
                                .then(
                                    if (isRegistered && userInfo.userId > 0) {
                                        Modifier
                                            .expressivePressMotion(avatarInteraction, pressedScale = 0.92f)
                                            .clip(avatarShape)
                                            .clickable(
                                                interactionSource = avatarInteraction,
                                                indication = ripple(bounded = true),
                                                role = Role.Button,
                                                onClickLabel = "查看大图头像",
                                                onClick = onAvatarClick
                                            )
                                            .semantics {
                                                contentDescription = "${userInfo.username} 的头像，点击查看大图"
                                            }
                                    } else {
                                        Modifier.clip(avatarShape)
                                    }
                                )
                                .background(
                                    if (isRegistered) MaterialTheme.colorScheme.primaryContainer
                                    else MaterialTheme.colorScheme.surfaceContainerHigh
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            if (isRegistered) {
                                Text(
                                    text = userInfo.username.take(1).uppercase(),
                                    style = MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.Black),
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                                if (userInfo.userId > 0) {
                                    AsyncImage(
                                        model = portraitRequest,
                                        contentDescription = null,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                }
                            } else {
                                Icon(
                                    imageVector = if (userInfo.accountKind == WikiUserAccountKind.IP_ADDRESS) {
                                        Icons.Rounded.Public
                                    } else {
                                        Icons.Rounded.PersonOutline
                                    },
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(36.dp)
                                )
                            }
                        }

                        // Floating organic role seal
                        val cornerSeal = when {
                            userInfo.isPrivilegedStaff -> Triple(
                                Icons.Rounded.Verified,
                                MaterialTheme.colorScheme.primary,
                                MaterialTheme.colorScheme.onPrimary
                            )
                            userInfo.isBot -> Triple(
                                Icons.Rounded.SmartToy,
                                MaterialTheme.colorScheme.tertiary,
                                MaterialTheme.colorScheme.onTertiary
                            )
                            userInfo.accountKind == WikiUserAccountKind.IP_ADDRESS -> Triple(
                                Icons.Rounded.Public,
                                MaterialTheme.colorScheme.secondary,
                                MaterialTheme.colorScheme.onSecondary
                            )
                            else -> null
                        }
                        if (cornerSeal != null) {
                            Surface(
                                shape = sealShape,
                                color = cornerSeal.second,
                                border = BorderStroke(2.5.dp, heroBaseColor),
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .size(28.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = cornerSeal.first,
                                        contentDescription = null,
                                        tint = cornerSeal.third,
                                        modifier = Modifier.size(15.dp)
                                    )
                                }
                            }
                        }
                    }

                    // Editorial Identity Column
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val eyebrow = when (userInfo.accountKind) {
                            WikiUserAccountKind.REGISTERED -> buildList {
                                add("THBWIKI 编者档案")
                                if (userInfo.userId > 0) add("#${userInfo.userId}")
                            }.joinToString(" · ")
                            WikiUserAccountKind.IP_ADDRESS -> "未登录旅人 · IP 地址编者"
                            WikiUserAccountKind.ANONYMOUS_GUEST -> "雾中访客 · 匿名评论"
                            WikiUserAccountKind.MISSING -> "未检索到注册账号"
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            TouhouSparkleIcon(
                                size = 12.dp,
                                color = if (isRegistered) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = eyebrow,
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 0.35.sp
                                ),
                                color = if (isRegistered) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        // Nickname + Soft Tonal Current Achievement Title Pill (shown only when present)
                        val titleText = achievement?.currentTitle?.takeIf { it.isNotBlank() }
                        AnimatedVisibility(
                            visible = titleText != null,
                            enter = wikiExpandTransition(),
                            exit = wikiCollapseTransition()
                        ) {
                            val titleInfo = achievement ?: return@AnimatedVisibility
                            val pillText = titleInfo.currentTitle.orEmpty()
                            val titleInteraction = remember(pillText) { MutableInteractionSource() }
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                                itemVerticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = userInfo.username,
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.88f),
                                    modifier = Modifier
                                        .then(
                                            if (!titleInfo.currentTitleDescription.isNullOrBlank()) {
                                                Modifier
                                                    .expressivePressMotion(titleInteraction, pressedScale = 0.95f)
                                                    .clip(CircleShape)
                                                    .clickable(
                                                        interactionSource = titleInteraction,
                                                        indication = ripple(bounded = true),
                                                        role = Role.Button,
                                                        onClickLabel = "查看头衔成就说明",
                                                        onClick = { onAchievementTitleClick(titleInfo) }
                                                    )
                                            } else {
                                                Modifier
                                            }
                                        )
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.WorkspacePremium,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onTertiaryContainer,
                                            modifier = Modifier.size(13.dp)
                                        )
                                        Text(
                                            text = pillText,
                                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }

                        // User group organic seals
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(7.dp),
                            verticalArrangement = Arrangement.spacedBy(7.dp)
                        ) {
                            userInfo.badges.forEach { badge ->
                                UserGroupOrganicSeal(badge = badge)
                            }
                        }

                        // Secondary editorial metadata
                        val metaCaption = when (userInfo.accountKind) {
                            WikiUserAccountKind.REGISTERED -> buildList {
                                if (!userInfo.registrationIso.isNullOrBlank()) {
                                    add("${UserProfileFormatters.formatRegistrationDate(userInfo.registrationIso)} 入驻幻想乡")
                                }
                                UserProfileFormatters.formatGenderLabel(userInfo.gender)?.let { add(it) }
                            }.joinToString(" · ")
                            WikiUserAccountKind.IP_ADDRESS -> "仅展示该 IP 在站内留下的公开编辑记录"
                            WikiUserAccountKind.MISSING -> "该用户名可能尚未注册或已完成更名"
                            WikiUserAccountKind.ANONYMOUS_GUEST -> "评论未绑定注册身份，无法追踪个人编辑档案"
                        }
                        if (metaCaption.isNotBlank()) {
                            Text(
                                text = metaCaption,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                // Quick Actions Row: Official MD3E SplitButtonLayout + FilledTonalButton
                if (userInfo.accountKind != WikiUserAccountKind.ANONYMOUS_GUEST) {
                    var splitMenuExpanded by remember { mutableStateOf(false) }
                    val arrowRotation by animateFloatAsState(
                        targetValue = if (splitMenuExpanded) 180f else 0f,
                        animationSpec = if (reduceMotion) snap() else MaterialTheme.motionScheme.fastEffectsSpec(),
                        label = "profileSplitMenuArrow"
                    )
                    val splitColors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                    )

                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box {
                            SplitButtonLayout(
                                leadingButton = {
                                    SplitButtonDefaults.TonalLeadingButton(
                                        onClick = onOpenTalkPage,
                                        colors = splitColors,
                                        contentPadding = PaddingValues(start = 16.dp, end = 12.dp, top = 10.dp, bottom = 10.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Forum,
                                            contentDescription = null,
                                            modifier = Modifier.size(SplitButtonDefaults.LeadingIconSize)
                                        )
                                        Spacer(Modifier.width(7.dp))
                                        Text(
                                            text = "查看讨论页",
                                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    }
                                },
                                trailingButton = {
                                    SplitButtonDefaults.TonalTrailingButton(
                                        checked = splitMenuExpanded,
                                        onCheckedChange = { splitMenuExpanded = it },
                                        colors = splitColors
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.KeyboardArrowDown,
                                            contentDescription = "更多用户操作",
                                            modifier = Modifier
                                                .size(SplitButtonDefaults.TrailingIconSize)
                                                .rotate(arrowRotation)
                                        )
                                    }
                                }
                            )

                            DropdownMenu(
                                expanded = splitMenuExpanded,
                                onDismissRequest = { splitMenuExpanded = false }
                            ) {
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            if (!userWikiPageTitle.isNullOrBlank()) "以独立词条阅读用户Wiki"
                                            else "以词条页阅读用户页"
                                        )
                                    },
                                    leadingIcon = { Icon(Icons.Rounded.Description, contentDescription = null) },
                                    onClick = {
                                        splitMenuExpanded = false
                                        onOpenUserPageAsArticle()
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("在浏览器查看全部贡献") },
                                    leadingIcon = { Icon(Icons.Rounded.HistoryEdu, contentDescription = null) },
                                    onClick = {
                                        splitMenuExpanded = false
                                        onOpenContribsInBrowser()
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("复制主页链接") },
                                    leadingIcon = { Icon(Icons.Rounded.ContentCopy, contentDescription = null) },
                                    onClick = {
                                        splitMenuExpanded = false
                                        onCopyLink()
                                    }
                                )
                            }
                        }

                        FilledTonalButton(
                            onClick = onOpenInBrowser,
                            interactionSource = browserBtnInteraction,
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                contentColor = MaterialTheme.colorScheme.onSurface
                            ),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                            modifier = Modifier
                                .heightIn(min = 42.dp)
                                .expressivePressMotion(browserBtnInteraction, pressedScale = 0.965f)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "在浏览器打开",
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                } else {
                    FilledTonalButton(
                        onClick = onBack,
                        modifier = Modifier.heightIn(min = 44.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("返回原词条")
                    }
                }
            }
        }
    }
}

/**
 * Editorial metrics band laid directly on the `surfaceContainerLowest` canvas using crisp
 * `displaySmall` / `headlineSmall` numerals and organic `MaterialShapes` medallions.
 */
@Composable
private fun UserMetricsLedger(
    profile: LoadedUserProfile,
    achievement: UserAchievementInfo?,
    adaptive: ThbAdaptiveMetrics,
    onJumpToContributions: () -> Unit
) {
    val userInfo = profile.userInfo
    val latestTime = profile.contributions.firstOrNull()?.timestampIso
        ?.let { UserProfileFormatters.formatContributionTime(it) }
        ?.takeIf { it.isNotBlank() }
        ?: "暂无近期记录"
    val recentCountLabel = if (profile.contributions.isNotEmpty()) {
        "最近 ${profile.contributions.size}${if (profile.contributionsContinue != null) "+" else ""} 条公开修订"
    } else {
        "暂无公开词条修订"
    }

    if (userInfo.accountKind == WikiUserAccountKind.IP_ADDRESS) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            EditorialMetricBlock(
                label = "公开编辑",
                value = "${profile.contributions.size}${if (profile.contributionsContinue != null) "+" else ""}",
                unit = "条",
                caption = "近期可查记录",
                emphasizeDisplay = true,
                icon = Icons.Rounded.EditNote,
                iconShape = MaterialShapes.Cookie6Sided.toShape(),
                iconContainer = MaterialTheme.colorScheme.secondaryContainer,
                iconTint = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.weight(1f)
            )
            EditorialMetricBlock(
                label = "最近活跃",
                value = latestTime,
                unit = null,
                caption = "IP 地址贡献时间",
                emphasizeDisplay = false,
                icon = Icons.Rounded.Schedule,
                iconShape = MaterialShapes.Clover4Leaf.toShape(),
                iconContainer = MaterialTheme.colorScheme.tertiaryContainer,
                iconTint = MaterialTheme.colorScheme.onTertiaryContainer,
                modifier = Modifier.weight(1f)
            )
        }
        return
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            EditorialMetricBlock(
                label = "累计编辑",
                value = UserProfileFormatters.formatEditCount(userInfo.editCount),
                unit = if (userInfo.editCount != null) "次" else null,
                caption = "总修订贡献",
                emphasizeDisplay = true,
                icon = Icons.Rounded.EditNote,
                iconShape = MaterialShapes.Cookie6Sided.toShape(),
                iconContainer = MaterialTheme.colorScheme.primaryContainer,
                iconTint = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.weight(1f)
            )
            EditorialMetricBlock(
                label = "加入时长",
                value = UserProfileFormatters.formatTenureDuration(userInfo.registrationIso),
                unit = null,
                caption = if (!userInfo.registrationIso.isNullOrBlank()) {
                    "${UserProfileFormatters.formatRegistrationDate(userInfo.registrationIso)} 注册"
                } else {
                    "注册时间未公开"
                },
                emphasizeDisplay = false,
                icon = Icons.Rounded.CalendarToday,
                iconShape = MaterialShapes.Clover4Leaf.toShape(),
                iconContainer = MaterialTheme.colorScheme.tertiaryContainer,
                iconTint = MaterialTheme.colorScheme.onTertiaryContainer,
                modifier = Modifier.weight(1f)
            )
            if (adaptive.isMediumOrWider) {
                EditorialMetricBlock(
                    label = "最近活跃",
                    value = latestTime,
                    unit = null,
                    caption = recentCountLabel,
                    emphasizeDisplay = false,
                    icon = Icons.Rounded.Schedule,
                    iconShape = MaterialShapes.Pill.toShape(),
                    iconContainer = MaterialTheme.colorScheme.secondaryContainer,
                    iconTint = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // Lightweight MD3E Achievement Level & Score Progress Strip (only when available)
        AnimatedVisibility(
            visible = achievement?.hasProgressBarData == true,
            enter = wikiExpandTransition(),
            exit = wikiCollapseTransition()
        ) {
            achievement?.let { info ->
                UserAchievementProgressStrip(achievement = info)
            }
        }

        // Compact-window sleek tonal activity strip (avoids 3 cramped narrow columns on phones)
        if (!adaptive.isMediumOrWider) {
            val stripInteraction = remember { MutableInteractionSource() }
            val stripShape = RoundedCornerShape(22.dp)
            Surface(
                shape = stripShape,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier
                    .fillMaxWidth()
                    .expressivePressMotion(stripInteraction, pressedScale = 0.985f)
                    .clip(stripShape)
                    .clickable(
                        interactionSource = stripInteraction,
                        indication = ripple(bounded = true),
                        role = Role.Button,
                        onClickLabel = "查看最近编辑记录",
                        onClick = onJumpToContributions
                    )
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 13.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Surface(
                        shape = MaterialShapes.Pill.toShape(),
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        modifier = Modifier.size(width = 32.dp, height = 24.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.Schedule,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "最近活跃 · $latestTime",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = recentCountLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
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
    }
}

@Composable
private fun EditorialMetricBlock(
    label: String,
    value: String,
    unit: String?,
    caption: String,
    emphasizeDisplay: Boolean,
    icon: ImageVector,
    iconShape: Shape,
    iconContainer: Color,
    iconTint: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(26.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = modifier
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    shape = iconShape,
                    color = iconContainer,
                    modifier = Modifier.size(28.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = iconTint,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                }
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row(
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = value,
                    style = if (emphasizeDisplay) {
                        MaterialTheme.typography.displaySmall.copy(
                            fontSize = 30.sp,
                            lineHeight = 34.sp,
                            fontWeight = FontWeight.Black,
                            letterSpacing = (-0.6).sp
                        )
                    } else {
                        MaterialTheme.typography.headlineSmall.copy(
                            fontSize = 21.sp,
                            lineHeight = 28.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    },
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (!unit.isNullOrBlank()) {
                    Text(
                        text = unit,
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(bottom = 4.dp)
                    )
                }
            }

            Text(
                text = caption,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun UserGroupOrganicSeal(
    badge: WikiUserGroupBadge,
    modifier: Modifier = Modifier
) {
    val (container, content, icon, emblemShape) = when (badge.tier) {
        UserGroupTier.ADMIN -> Quadruple(
            MaterialTheme.colorScheme.primaryContainer,
            MaterialTheme.colorScheme.onPrimaryContainer,
            Icons.Rounded.Shield,
            MaterialShapes.Burst.toShape()
        )
        UserGroupTier.EDITOR -> Quadruple(
            MaterialTheme.colorScheme.tertiaryContainer,
            MaterialTheme.colorScheme.onTertiaryContainer,
            Icons.Rounded.Verified,
            MaterialShapes.Cookie6Sided.toShape()
        )
        UserGroupTier.SPECIAL -> Quadruple(
            MaterialTheme.colorScheme.secondaryContainer,
            MaterialTheme.colorScheme.onSecondaryContainer,
            Icons.Rounded.AutoAwesome,
            MaterialShapes.Clover4Leaf.toShape()
        )
        UserGroupTier.BOT -> Quadruple(
            MaterialTheme.colorScheme.surfaceContainerHighest,
            MaterialTheme.colorScheme.onSurface,
            Icons.Rounded.SmartToy,
            MaterialShapes.Gem.toShape()
        )
        UserGroupTier.MEMBER -> Quadruple(
            MaterialTheme.colorScheme.surfaceContainerHigh,
            MaterialTheme.colorScheme.onSurfaceVariant,
            Icons.Rounded.Badge,
            CircleShape
        )
    }

    Surface(
        shape = CircleShape,
        color = container,
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(start = 5.dp, end = 11.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(18.dp)
                    .clip(emblemShape)
                    .background(content.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = content,
                    modifier = Modifier.size(11.dp)
                )
            }
            Text(
                text = badge.label,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                color = content,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

/**
 * Official Material 3 Expressive connected [ButtonGroup] + [TonalToggleButton] switcher for
 * 「个人主页 / 最近编辑」 with spring width expansion and inner-corner shape morphing.
 */
@Composable
private fun UserProfileModeButtonGroup(
    selectedTab: Int,
    contributionCount: Int,
    hasMoreContributions: Boolean,
    onSelectTab: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val reduceMotion = LocalThbReduceMotion.current
    val countSuffix = when {
        contributionCount <= 0 -> ""
        hasMoreContributions -> " ($contributionCount+)"
        else -> " ($contributionCount)"
    }
    val items = listOf(
        Triple(0, "个人主页", Icons.Rounded.Badge),
        Triple(1, "最近编辑$countSuffix", Icons.Rounded.HistoryEdu)
    )
    val interactions = remember { List(items.size) { MutableInteractionSource() } }

    // Hoist @Composable MD3E connected button shapes outside the ButtonGroupScope DSL builder
    val leadingShapes = ButtonGroupDefaults.connectedLeadingButtonShapes()
    val middleShapes = ButtonGroupDefaults.connectedMiddleButtonShapes()
    val trailingShapes = ButtonGroupDefaults.connectedTrailingButtonShapes()
    val toggleColors = ToggleButtonDefaults.tonalToggleButtonColors(
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        checkedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
        checkedContentColor = MaterialTheme.colorScheme.onSecondaryContainer
    )

    ButtonGroup(
        overflowIndicator = { menuState ->
            ButtonGroupDefaults.OverflowIndicator(menuState = menuState)
        },
        modifier = modifier.fillMaxWidth(),
        expandedRatio = if (reduceMotion) 0f else ButtonGroupDefaults.ExpandedRatio,
        horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
        verticalAlignment = Alignment.CenterVertically
    ) {
        items.forEachIndexed { idx, (tabId, label, icon) ->
            val checked = selectedTab == tabId
            val shapes = when (idx) {
                0 -> leadingShapes
                items.lastIndex -> trailingShapes
                else -> middleShapes
            }
            val interactionSource = interactions[idx]
            customItem(
                buttonGroupContent = {
                    TonalToggleButton(
                        checked = checked,
                        onCheckedChange = { if (!checked) onSelectTab(tabId) },
                        shapes = shapes,
                        interactionSource = interactionSource,
                        colors = toggleColors,
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 11.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .then(if (reduceMotion) Modifier else Modifier.animateWidth(interactionSource))
                            .semantics { role = Role.Tab }
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(7.dp))
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontWeight = if (checked) FontWeight.Bold else FontWeight.Medium
                            ),
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                },
                menuContent = { state ->
                    DropdownMenuItem(
                        text = { Text(label) },
                        leadingIcon = { Icon(icon, contentDescription = null) },
                        onClick = {
                            onSelectTab(tabId)
                            state.dismiss()
                        }
                    )
                }
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun UserIntroPageSection(
    userInfo: WikiUserInfo,
    pageState: UserPageContentState,
    userWikiPageTitle: String?,
    onDemandUserWikiState: UserPageContentState?,
    isUserWikiExpanded: Boolean,
    isLoadingUserWiki: Boolean,
    socialProfile: UserSocialProfileData?,
    isLoadingExtras: Boolean,
    userPageId: Int,
    visitorPopularComments: List<FlowThreadComment>,
    visitorLatestComments: List<FlowThreadComment>,
    visitorCommentsLoaded: Boolean,
    isLoadingVisitorComments: Boolean,
    contributionCount: Int,
    fontScale: Float,
    revealedHeimuIds: Set<String>,
    onToggleHeimu: (String) -> Unit,
    onWikiLinkClick: (String) -> Unit,
    onRedLinkClick: (String) -> Unit,
    onExternalLinkClick: (String) -> Unit,
    onFootnoteClick: (String) -> Unit,
    onImageClick: (GalleryImage) -> Unit,
    onOpenUserProfile: (username: String, userId: Int) -> Unit,
    onOpenAsArticle: (String) -> Unit,
    onLoadUserWiki: () -> Unit,
    onRetryUserWiki: () -> Unit,
    onCollapseUserWiki: () -> Unit,
    onOpenVisitorComments: () -> Unit,
    onSwitchToContributions: () -> Unit,
    onOpenTalkPage: () -> Unit,
    onRetry: () -> Unit
) {
    val loadedFallbackPage = (pageState as? UserPageContentState.Loaded)?.takeIf { it.hasRenderableContent }
    val hasUserWikiEntry = !userWikiPageTitle.isNullOrBlank()
    val hasSocialContent = socialProfile?.hasSocialContent == true
    val showVisitorEntry = userPageId > 0 && userInfo.accountKind == WikiUserAccountKind.REGISTERED

    if (pageState is UserPageContentState.Loading && !hasSocialContent && !hasUserWikiEntry) {
        ExpressiveLoadingView(message = "正在排版用户介绍页…", contained = false)
        return
    }

    if (isLoadingExtras && loadedFallbackPage == null && !hasSocialContent && !hasUserWikiEntry) {
        ExpressiveLoadingView(message = "正在加载社交档案…", contained = false)
        return
    }

    if (!hasSocialContent && loadedFallbackPage == null && !hasUserWikiEntry && !showVisitorEntry) {
        when (pageState) {
            is UserPageContentState.Error -> {
                UserProfileErrorState(
                    errorText = pageState.message,
                    onRetry = onRetry
                )
            }
            else -> {
                UserPageEmptyCard(
                    userInfo = userInfo,
                    contributionCount = contributionCount,
                    onSwitchToContributions = onSwitchToContributions,
                    onOpenTalkPage = onOpenTalkPage
                )
            }
        }
        return
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        // ① Horizontal scrolling friends avatar capsule wall (only when friends exist)
        if (socialProfile != null && socialProfile.friends.isNotEmpty()) {
            UserFriendsCarouselSection(
                friends = socialProfile.friends,
                totalCount = socialProfile.totalFriendsCount,
                viewAllUrl = socialProfile.friendsAllUrl,
                onOpenUserProfile = onOpenUserProfile,
                onOpenExternalUrl = onExternalLinkClick
            )
        }

        // ② About Me & Basic Info Card + Collapsible MD3E Interest Drawer
        if (socialProfile != null &&
            (!socialProfile.aboutMe.isNullOrBlank() ||
                socialProfile.personalInfo.isNotEmpty() ||
                socialProfile.interestFields.isNotEmpty())
        ) {
            UserBioAndInterestsSection(
                aboutMe = socialProfile.aboutMe,
                personalInfo = socialProfile.personalInfo,
                interestFields = socialProfile.interestFields,
                onWikiLinkClick = onWikiLinkClick,
                onExternalLinkClick = onExternalLinkClick
            )
        }

        // ③ On-demand `用户Wiki:` section (deferred until explicit click) or fallback `用户:` page
        if (hasUserWikiEntry) {
            val rawWikiTitle = userWikiPageTitle.orEmpty()
            val shortWikiTitle = rawWikiTitle
                .removePrefix("用户Wiki:")
                .removePrefix("UserWiki:")
                .ifBlank { userInfo.username }

            if (!isUserWikiExpanded) {
                UserWikiOnDemandCard(
                    displayName = shortWikiTitle,
                    isAlreadyCached = onDemandUserWikiState is UserPageContentState.Loaded,
                    onLoadInline = onLoadUserWiki,
                    onOpenAsArticle = { onOpenAsArticle(rawWikiTitle) }
                )
            } else {
                when (val wikiState = onDemandUserWikiState) {
                    null, is UserPageContentState.Loading -> {
                        UserWikiOnDemandStatusCard(
                            displayName = shortWikiTitle,
                            isLoading = true,
                            statusText = "正在加载用户Wiki…",
                            onRetry = null,
                            onCollapse = onCollapseUserWiki,
                            onOpenAsArticle = { onOpenAsArticle(rawWikiTitle) }
                        )
                    }
                    is UserPageContentState.Error -> {
                        UserWikiOnDemandStatusCard(
                            displayName = shortWikiTitle,
                            isLoading = false,
                            statusText = wikiState.message.ifBlank { "加载用户Wiki失败" },
                            onRetry = onRetryUserWiki,
                            onCollapse = onCollapseUserWiki,
                            onOpenAsArticle = { onOpenAsArticle(rawWikiTitle) }
                        )
                    }
                    is UserPageContentState.NotCreated -> {
                        UserWikiOnDemandStatusCard(
                            displayName = shortWikiTitle,
                            isLoading = false,
                            statusText = "该用户Wiki暂无可展示的正文内容",
                            onRetry = null,
                            onCollapse = onCollapseUserWiki,
                            onOpenAsArticle = { onOpenAsArticle(rawWikiTitle) }
                        )
                    }
                    is UserPageContentState.Loaded -> {
                        if (wikiState.hasRenderableContent) {
                            UserWikiInlineContentBlock(
                                loadedPage = wikiState,
                                isUserWikiNs = true,
                                fontScale = fontScale,
                                revealedHeimuIds = revealedHeimuIds,
                                onToggleHeimu = onToggleHeimu,
                                onWikiLinkClick = onWikiLinkClick,
                                onRedLinkClick = onRedLinkClick,
                                onExternalLinkClick = onExternalLinkClick,
                                onFootnoteClick = onFootnoteClick,
                                onImageClick = onImageClick,
                                onCollapse = onCollapseUserWiki,
                                onOpenAsArticle = onOpenAsArticle
                            )
                        } else {
                            UserWikiOnDemandStatusCard(
                                displayName = shortWikiTitle,
                                isLoading = false,
                                statusText = "该用户Wiki暂无可展示的正文内容",
                                onRetry = null,
                                onCollapse = onCollapseUserWiki,
                                onOpenAsArticle = { onOpenAsArticle(rawWikiTitle) }
                            )
                        }
                    }
                }
            }
        } else if (loadedFallbackPage != null) {
            UserWikiInlineContentBlock(
                loadedPage = loadedFallbackPage,
                isUserWikiNs = false,
                fontScale = fontScale,
                revealedHeimuIds = revealedHeimuIds,
                onToggleHeimu = onToggleHeimu,
                onWikiLinkClick = onWikiLinkClick,
                onRedLinkClick = onRedLinkClick,
                onExternalLinkClick = onExternalLinkClick,
                onFootnoteClick = onFootnoteClick,
                onImageClick = onImageClick,
                onCollapse = null,
                onOpenAsArticle = onOpenAsArticle
            )
        } else if (!hasSocialContent) {
            // Only show blank-folio card when both SocialProfile and Wiki pages are empty
            UserPageEmptyCard(
                userInfo = userInfo,
                contributionCount = contributionCount,
                onSwitchToContributions = onSwitchToContributions,
                onOpenTalkPage = onOpenTalkPage
            )
        }

        // ④ Compact recent social activities + FlowThread visitor comments entry
        if (socialProfile != null && socialProfile.recentActivities.isNotEmpty()) {
            UserRecentSocialActivitiesSection(
                activities = socialProfile.recentActivities,
                onOpenUserProfile = { targetName -> onOpenUserProfile(targetName, 0) }
            )
        }

        if (showVisitorEntry) {
            UserVisitorCommentsEntryCard(
                ownerUsername = userInfo.username,
                popularComments = visitorPopularComments,
                latestComments = visitorLatestComments,
                commentsLoaded = visitorCommentsLoaded,
                isLoading = isLoadingVisitorComments,
                onClick = onOpenVisitorComments
            )
        }
    }
}

/**
 * Lightweight on-demand entry card for `用户Wiki:<name>`.
 * Avoids fetching, parsing, and composing large custom wiki markup until the user explicitly taps.
 */
@Composable
private fun UserWikiOnDemandCard(
    displayName: String,
    isAlreadyCached: Boolean,
    onLoadInline: () -> Unit,
    onOpenAsArticle: () -> Unit
) {
    val openArticleInteraction = remember(displayName) { MutableInteractionSource() }

    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    shape = MaterialShapes.Cookie6Sided.toShape(),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f),
                    modifier = Modifier.size(36.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Description,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = "用户Wiki · $displayName",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (isAlreadyCached) {
                            "已缓存，点击可重新展开"
                        } else {
                            "默认不自动加载，点击后按需载入"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilledTonalButton(
                    onClick = onLoadInline,
                    shape = CircleShape,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ExpandMore,
                        contentDescription = null,
                        modifier = Modifier.size(17.dp)
                    )
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = if (isAlreadyCached) "展开用户Wiki" else "加载用户Wiki",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        maxLines = 1,
                        softWrap = false
                    )
                }

                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier
                        .expressivePressMotion(openArticleInteraction, pressedScale = 0.96f)
                        .clip(CircleShape)
                        .clickable(
                            interactionSource = openArticleInteraction,
                            indication = ripple(bounded = true),
                            role = Role.Button,
                            onClickLabel = "以独立词条打开",
                            onClick = onOpenAsArticle
                        )
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Description,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = "独立词条打开",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun UserWikiOnDemandStatusCard(
    displayName: String,
    isLoading: Boolean,
    statusText: String,
    onRetry: (() -> Unit)?,
    onCollapse: () -> Unit,
    onOpenAsArticle: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth()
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
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    TouhouSparkleIcon(size = 13.dp, color = MaterialTheme.colorScheme.primary)
                    Text(
                        text = "用户Wiki · $displayName",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                TextButton(
                    onClick = onCollapse,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = "收起",
                        style = MaterialTheme.typography.labelMedium
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (isLoading) {
                    LoadingIndicator(modifier = Modifier.size(22.dp))
                } else {
                    Icon(
                        imageVector = Icons.Rounded.ErrorOutline,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Text(
                    text = statusText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
            }

            if (!isLoading) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (onRetry != null) {
                        FilledTonalButton(
                            onClick = onRetry,
                            shape = CircleShape,
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = null,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = "重试",
                                style = MaterialTheme.typography.labelMedium
                            )
                        }
                    }
                    TextButton(
                        onClick = onOpenAsArticle,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = "以独立词条打开",
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun UserWikiInlineContentBlock(
    loadedPage: UserPageContentState.Loaded,
    isUserWikiNs: Boolean,
    fontScale: Float,
    revealedHeimuIds: Set<String>,
    onToggleHeimu: (String) -> Unit,
    onWikiLinkClick: (String) -> Unit,
    onRedLinkClick: (String) -> Unit,
    onExternalLinkClick: (String) -> Unit,
    onFootnoteClick: (String) -> Unit,
    onImageClick: (GalleryImage) -> Unit,
    onCollapse: (() -> Unit)?,
    onOpenAsArticle: (String) -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 2.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                TouhouSparkleIcon(size = 13.dp, color = MaterialTheme.colorScheme.primary)
                Text(
                    text = if (isUserWikiNs) {
                        "用户Wiki · ${loadedPage.displayTitle.removePrefix("用户Wiki:").removePrefix("UserWiki:")}"
                    } else {
                        "个人介绍页 · ${loadedPage.displayTitle}"
                    },
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (onCollapse != null) {
                val collapseInteraction = remember(loadedPage.pageTitle) { MutableInteractionSource() }
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier
                        .expressivePressMotion(collapseInteraction, pressedScale = 0.95f)
                        .clip(CircleShape)
                        .clickable(
                            interactionSource = collapseInteraction,
                            indication = ripple(bounded = true),
                            role = Role.Button,
                            onClickLabel = "收起用户Wiki",
                            onClick = onCollapse
                        )
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ExpandLess,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = "收起",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }

            val openArticleInteraction = remember(loadedPage.pageTitle) { MutableInteractionSource() }
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier
                    .expressivePressMotion(openArticleInteraction, pressedScale = 0.95f)
                    .clip(CircleShape)
                    .clickable(
                        interactionSource = openArticleInteraction,
                        indication = ripple(bounded = true),
                        role = Role.Button,
                        onClickLabel = "以独立词条打开",
                        onClick = { onOpenAsArticle(loadedPage.pageTitle) }
                    )
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Description,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(13.dp)
                    )
                    Text(
                        text = if (onCollapse != null) "独立打开" else "以独立词条打开",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }

        loadedPage.leadBlocks.forEach { block ->
            WikiBlockView(
                block = block,
                fontScale = fontScale,
                revealedHeimuIds = revealedHeimuIds,
                onToggleHeimu = onToggleHeimu,
                onWikiLinkClick = onWikiLinkClick,
                onRedLinkClick = onRedLinkClick,
                onExternalLinkClick = onExternalLinkClick,
                onFootnoteClick = onFootnoteClick,
                onImageClick = onImageClick
            )
        }

        loadedPage.sections.forEach { parsedSec ->
            if (parsedSec.section.title.isNotBlank()) {
                TouhouStarSectionHeader(
                    title = parsedSec.section.title,
                    titleSpans = parsedSec.section.titleSpans
                )
            }
            parsedSec.blocks.forEach { block ->
                WikiBlockView(
                    block = block,
                    fontScale = fontScale,
                    revealedHeimuIds = revealedHeimuIds,
                    onToggleHeimu = onToggleHeimu,
                    onWikiLinkClick = onWikiLinkClick,
                    onRedLinkClick = onRedLinkClick,
                    onExternalLinkClick = onExternalLinkClick,
                    onFootnoteClick = onFootnoteClick,
                    onImageClick = onImageClick
                )
            }
        }

        if (loadedPage.categories.isNotEmpty()) {
            HorizontalDivider(
                thickness = 0.75.dp,
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
                modifier = Modifier.padding(top = 10.dp)
            )
            Text(
                text = "用户页分类",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                loadedPage.categories.forEachIndexed { idx, cat ->
                    ExpressiveCategoryChip(
                        label = cat,
                        useSecondary = idx % 2 == 0,
                        onClick = { onWikiLinkClick("分类:$cat") }
                    )
                }
            }
        }
    }
}

/**
 * Warm, editorial empty-folio state when `用户:<name>` has not been created yet.
 */
@Composable
private fun UserPageEmptyCard(
    userInfo: WikiUserInfo,
    contributionCount: Int,
    onSwitchToContributions: () -> Unit,
    onOpenTalkPage: () -> Unit
) {
    val isDark = LocalThbDarkTheme.current
    val primary = MaterialTheme.colorScheme.primary
    val tertiary = MaterialTheme.colorScheme.tertiary

    val (eyebrow, title, description, icon) = when (userInfo.accountKind) {
        WikiUserAccountKind.IP_ADDRESS -> Quadruple(
            "IP 访客档案",
            "未登录旅人 · 暂无用户页",
            "该评论或编辑来自 IP 地址「${userInfo.username}」，未绑定注册用户页。你可以切换到「最近编辑」浏览公开修订记录。",
            Icons.Rounded.Public
        )
        WikiUserAccountKind.MISSING -> Quadruple(
            "档案未检索到",
            "尚未找到该用户的介绍页",
            "THBWiki 服务器未返回「${userInfo.username}」的个人介绍页，该账号可能尚未创建用户页或已完成更名。",
            Icons.Rounded.PersonOutline
        )
        else -> {
            val editFootprint = userInfo.editCount?.takeIf { it > 0 }?.let {
                "不过 Ta 已在幻想乡留下 ${UserProfileFormatters.formatEditCount(it)} 次修订足迹，"
            }.orEmpty()
            Quadruple(
                "用户页留白",
                "这一页仍留白待墨",
                "${userInfo.username} 尚未撰写「用户:${userInfo.username}」介绍页。${editFootprint}不妨翻阅 Ta 的最近编辑或前往讨论页看看。",
                Icons.Rounded.AutoAwesome
            )
        }
    }

    val outerShape = when (userInfo.accountKind) {
        WikiUserAccountKind.IP_ADDRESS -> MaterialShapes.Clover4Leaf.toShape()
        WikiUserAccountKind.MISSING -> MaterialShapes.Ghostish.toShape()
        else -> MaterialShapes.Flower.toShape()
    }

    Surface(
        shape = RoundedCornerShape(30.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth()
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            Canvas(modifier = Modifier.matchParentSize()) {
                val c = Offset(size.width * 0.5f, 76.dp.toPx())
                drawCircle(
                    color = primary.copy(alpha = if (isDark) 0.08f else 0.06f),
                    radius = 74.dp.toPx(),
                    center = c,
                    style = Stroke(width = 1.dp.toPx())
                )
                drawCircle(
                    color = tertiary.copy(alpha = if (isDark) 0.08f else 0.06f),
                    radius = 104.dp.toPx(),
                    center = c,
                    style = Stroke(width = 1.dp.toPx())
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 26.dp, vertical = 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier.size(84.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(MaterialShapes.SoftBurst.toShape())
                            .background(MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.45f))
                    )
                    Surface(
                        shape = outerShape,
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.size(62.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = icon,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(28.dp)
                            )
                        }
                    }
                    TouhouSparkleIcon(
                        size = 13.dp,
                        color = MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(4.dp)
                    )
                }

                Text(
                    text = eyebrow,
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.4.sp
                    ),
                    color = MaterialTheme.colorScheme.primary
                )

                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.ExtraBold),
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center
                )

                Text(
                    text = description,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )

                Spacer(Modifier.height(6.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (contributionCount > 0) {
                        FilledTonalButton(
                            onClick = onSwitchToContributions,
                            modifier = Modifier.heightIn(min = 44.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.HistoryEdu,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(7.dp))
                            Text("查看最近编辑 ($contributionCount)")
                        }
                    } else {
                        FilledTonalButton(
                            onClick = onOpenTalkPage,
                            modifier = Modifier.heightIn(min = 44.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Forum,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(7.dp))
                            Text("前往用户讨论页")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AnonymousGuestNoticeCard(
    username: String,
    onBack: () -> Unit
) {
    val isDark = LocalThbDarkTheme.current
    val secondary = MaterialTheme.colorScheme.secondary

    Surface(
        shape = RoundedCornerShape(30.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth()
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            Canvas(modifier = Modifier.matchParentSize()) {
                val c = Offset(size.width * 0.5f, 76.dp.toPx())
                drawCircle(
                    color = secondary.copy(alpha = if (isDark) 0.10f else 0.08f),
                    radius = 72.dp.toPx(),
                    center = c,
                    style = Stroke(width = 1.dp.toPx())
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 26.dp, vertical = 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier.size(84.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(MaterialShapes.SoftBurst.toShape())
                            .background(MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f))
                    )
                    Surface(
                        shape = MaterialShapes.Ghostish.toShape(),
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        modifier = Modifier.size(62.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.PersonOutline,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.size(28.dp)
                            )
                        }
                    }
                }
                Text(
                    text = "匿名评论访客",
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.4.sp
                    ),
                    color = MaterialTheme.colorScheme.secondary
                )
                Text(
                    text = "隐于雾中的访客（$username）",
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.ExtraBold),
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = "这条评论来自未登录或隐藏身份的匿名访客，没有关联 THBWiki 注册账号，因此暂不提供个人介绍页、用户组徽章与公开修订记录。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(6.dp))
                FilledTonalButton(
                    onClick = onBack,
                    modifier = Modifier.heightIn(min = 44.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("返回评论区")
                }
            }
        }
    }
}

/**
 * Official Material 3 Expressive [SegmentedListItem] stack displaying recent user edits with
 * tactile [expressivePressMotion], clear byte-diff badges (`+N` / `-N`), edit summaries, and timestamps.
 */
@Composable
private fun UserContributionsSection(
    userInfo: WikiUserInfo,
    contributions: List<UserContributionItem>,
    hasMore: Boolean,
    isLoadingMore: Boolean,
    onInspectDiff: (UserContributionItem) -> Unit,
    onLoadMore: () -> Unit
) {
    if (contributions.isEmpty()) {
        Surface(
            shape = RoundedCornerShape(30.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 26.dp, vertical = 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    shape = MaterialShapes.SoftBurst.toShape(),
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.78f),
                    modifier = Modifier.size(64.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.HistoryEdu,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.size(28.dp)
                        )
                    }
                }
                Text(
                    text = "暂无公开编辑记录",
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.ExtraBold),
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = if (userInfo.accountKind == WikiUserAccountKind.IP_ADDRESS) {
                        "该 IP 地址在 THBWiki 暂无公开的词条修订记录，可能仅参与过评论区交流。"
                    } else {
                        "${userInfo.username} 尚未留下公开的词条编辑贡献。"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            }
        }
        return
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                TouhouSparkleIcon(size = 12.dp, color = MaterialTheme.colorScheme.primary)
                Text(
                    text = "近期修订轨迹",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text(
                text = "点击查看本次改动",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f)
            )
        }

        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)
        ) {
            contributions.forEachIndexed { index, item ->
                ContributionSegmentedRow(
                    item = item,
                    index = index,
                    count = contributions.size,
                    onClick = { onInspectDiff(item) }
                )
            }
        }

        if (hasMore) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp),
                contentAlignment = Alignment.Center
            ) {
                if (isLoadingMore) {
                    LoadingIndicator(color = MaterialTheme.colorScheme.primary)
                } else {
                    FilledTonalButton(
                        onClick = onLoadMore,
                        modifier = Modifier.heightIn(min = 46.dp)
                    ) {
                        Text("加载更多编辑记录")
                    }
                }
            }
        }
    }
}

@Composable
private fun ContributionSegmentedRow(
    item: UserContributionItem,
    index: Int,
    count: Int,
    onClick: () -> Unit
) {
    val isDark = LocalThbDarkTheme.current
    val rowInteraction = remember(item.revId, item.timestampIso, index) { MutableInteractionSource() }
    val (sectionTag, summaryBody) = remember(item.comment) {
        UserProfileFormatters.parseEditComment(item.comment)
    }
    val formattedTime = remember(item.timestampIso) {
        UserProfileFormatters.formatContributionTime(item.timestampIso)
    }
    val diffText = remember(item.sizeDiff) {
        UserProfileFormatters.formatSizeDiff(item.sizeDiff)
    }

    // Accessible semantic colors + explicit `+`/`-` sign (never color-only)
    val (diffBg, diffFg) = when {
        item.sizeDiff == null || item.sizeDiff == 0 ->
            MaterialTheme.colorScheme.surfaceContainerHigh to MaterialTheme.colorScheme.onSurfaceVariant
        item.sizeDiff > 0 ->
            if (isDark) Color(0xFF163D2B) to Color(0xFF90E6B6)
            else Color(0xFFDDF6E8) to Color(0xFF0C5633)
        else ->
            MaterialTheme.colorScheme.errorContainer to MaterialTheme.colorScheme.onErrorContainer
    }

    val diffA11y = when {
        item.sizeDiff == null -> "字节变化未知"
        item.sizeDiff > 0 -> "增加 ${item.sizeDiff} 字节"
        item.sizeDiff < 0 -> "减少 ${-item.sizeDiff} 字节"
        else -> "字节数无变化"
    }

    SegmentedListItem(
        onClick = onClick,
        shapes = ListItemDefaults.segmentedShapes(index = index, count = count),
        colors = ListItemDefaults.segmentedColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ),
        interactionSource = rowInteraction,
        modifier = Modifier.expressivePressMotion(rowInteraction, pressedScale = 0.985f),
        supportingContent = {
            Column(
                modifier = Modifier.padding(top = 5.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                val summaryLine = buildString {
                    if (!sectionTag.isNullOrBlank()) append("「$sectionTag」")
                    if (summaryBody.isNotBlank()) {
                        if (isNotEmpty()) append(" ")
                        append(summaryBody)
                    }
                }
                Text(
                    text = summaryLine.ifBlank { "无编辑摘要" },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (summaryLine.isNotBlank()) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.62f)
                    },
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (formattedTime.isNotBlank()) {
                    Text(
                        text = formattedTime,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.84f)
                    )
                }
            }
        },
        trailingContent = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(9.dp),
                    color = diffBg,
                    modifier = Modifier.semantics { contentDescription = diffA11y }
                ) {
                    Text(
                        text = diffText,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.5.sp
                        ),
                        color = diffFg,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }
        },
        content = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (item.namespace != 0) {
                    NamespacePill(namespaceId = item.namespace)
                }
                if (item.isNewPage) {
                    ContributionFlagPill(
                        label = "新",
                        container = MaterialTheme.colorScheme.primaryContainer,
                        content = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                } else if (item.isMinor) {
                    ContributionFlagPill(
                        label = "小",
                        container = MaterialTheme.colorScheme.surfaceContainerHigh,
                        content = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    )
}

@Composable
private fun ContributionFlagPill(
    label: String,
    container: Color,
    content: Color
) {
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = container
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold
            ),
            color = content,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
        )
    }
}

@Composable
private fun UserProfileErrorState(
    errorText: String,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(30.dp),
        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.48f),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 26.dp, vertical = 30.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                shape = MaterialShapes.SoftBurst.toShape(),
                color = MaterialTheme.colorScheme.errorContainer,
                modifier = Modifier.size(60.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.ErrorOutline,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.size(28.dp)
                    )
                }
            }
            Text(
                text = errorText,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center
            )
            FilledTonalButton(
                onClick = onRetry,
                modifier = Modifier.heightIn(min = 44.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text("重新加载")
            }
        }
    }
}

private data class Quadruple<A, B, C, D>(
    val first: A,
    val second: B,
    val third: C,
    val fourth: D
)

/**
 * Airy MD3E achievement level & score progress strip placed unobtrusively beneath the dual metric cards.
 */
@Composable
private fun UserAchievementProgressStrip(
    achievement: UserAchievementInfo
) {
    val reduceMotion = LocalThbReduceMotion.current
    val targetFraction = achievement.normalizedProgressFraction
    val animatedProgress by animateFloatAsState(
        targetValue = targetFraction,
        animationSpec = if (reduceMotion) snap() else MaterialTheme.motionScheme.defaultSpatialSpec(),
        label = "userAchievementProgress"
    )

    val scoreLabel = when {
        achievement.currentScore != null && achievement.nextLevelScore != null -> {
            val pct = achievement.progressPercent?.let { " · $it%" }.orEmpty()
            "${achievement.currentScore} / ${achievement.nextLevelScore}$pct"
        }
        !achievement.rawScoreText.isNullOrBlank() -> achievement.rawScoreText
        else -> ""
    }

    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                shape = MaterialShapes.Gem.toShape(),
                color = MaterialTheme.colorScheme.tertiaryContainer,
                modifier = Modifier.size(34.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.EmojiEvents,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onTertiaryContainer,
                        modifier = Modifier.size(17.dp)
                    )
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (achievement.level != null) {
                            Text(
                                text = "成就等级 Lv.${achievement.level}",
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        } else {
                            Text(
                                text = "成就进度",
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        if (achievement.achievementCount != null) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.65f)
                            ) {
                                Text(
                                    text = "${achievement.achievementCount} 项成就",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 10.5.sp
                                    ),
                                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }

                    if (scoreLabel.isNotBlank()) {
                        Text(
                            text = scoreLabel,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.SemiBold
                            ),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }

                if (achievement.currentScore != null || achievement.progressPercent != null) {
                    LinearWavyProgressIndicator(
                        progress = { safeNormalizedFraction(animatedProgress) },
                        modifier = Modifier.fillMaxWidth(),
                        color = MaterialTheme.colorScheme.tertiary,
                        trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                        amplitude = { p -> if (!reduceMotion && p > 0.02f && p < 0.99f) 0.7f else 0f },
                        wavelength = 20.dp
                    )
                }
            }
        }
    }
}

/**
 * ① Horizontal scrolling MD3E friends avatar capsule wall.
 * Clicking any friend capsule navigates straight to that user's [UserProfileScreen].
 */
@Composable
private fun UserFriendsCarouselSection(
    friends: List<UserSocialRelationItem>,
    totalCount: Int?,
    viewAllUrl: String?,
    onOpenUserProfile: (username: String, userId: Int) -> Unit,
    onOpenExternalUrl: (String) -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                TouhouSparkleIcon(size = 12.dp, color = MaterialTheme.colorScheme.primary)
                Text(
                    text = "好友",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                val badgeCount = totalCount ?: friends.size
                if (badgeCount > 0) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.78f)
                    ) {
                        Text(
                            text = "$badgeCount",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 1.dp)
                        )
                    }
                }
            }

            if (!viewAllUrl.isNullOrBlank()) {
                val allInteraction = remember(viewAllUrl) { MutableInteractionSource() }
                Row(
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable(
                            interactionSource = allInteraction,
                            indication = ripple(bounded = true),
                            role = Role.Button,
                            onClick = { onOpenExternalUrl(viewAllUrl) }
                        )
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Text(
                        text = "查看全部",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.primary
                    )
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(12.dp)
                    )
                }
            }
        }

        val friendContext = LocalContext.current
        val friendAvatarShape = MaterialShapes.Cookie9Sided.toShape()
        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            itemsIndexed(
                items = friends,
                key = { idx, friend -> "friend_${idx}_${friend.username}" }
            ) { _, friend ->
                val capsuleInteraction = remember(friend.username) { MutableInteractionSource() }
                val friendAvatarRequest = remember(friendContext, friend.avatarUrl) {
                    ImageRequest.Builder(friendContext)
                        .data(friend.avatarUrl)
                        .size(112, 112)
                        .build()
                }
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier
                        .expressivePressMotion(capsuleInteraction, pressedScale = 0.95f)
                        .clip(RoundedCornerShape(22.dp))
                        .clickable(
                            interactionSource = capsuleInteraction,
                            indication = ripple(bounded = true),
                            role = Role.Button,
                            onClickLabel = "查看好友 ${friend.username} 的主页",
                            onClick = { onOpenUserProfile(friend.username, friend.userId) }
                        )
                ) {
                    Row(
                        modifier = Modifier.padding(start = 7.dp, end = 13.dp, top = 7.dp, bottom = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(9.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(friendAvatarShape)
                                .background(MaterialTheme.colorScheme.primaryContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = friend.username.take(1).uppercase(),
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            AsyncImage(
                                model = friendAvatarRequest,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                        Text(
                            text = friend.username,
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.widthIn(max = 132.dp)
                        )
                    }
                }
            }
        }
    }
}

/**
 * ② About Me & Basic Info Monograph Card + Collapsible MD3E Interest Drawer
 * (defaults collapsed with a 2-item preview and expands with spring motion to avoid form walls).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun UserBioAndInterestsSection(
    aboutMe: String?,
    personalInfo: List<UserProfileInfoField>,
    interestFields: List<UserProfileInfoField>,
    onWikiLinkClick: (String) -> Unit,
    onExternalLinkClick: (String) -> Unit
) {
    val reduceMotion = LocalThbReduceMotion.current

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (!aboutMe.isNullOrBlank() || personalInfo.isNotEmpty()) {
            Surface(
                shape = RoundedCornerShape(26.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        TouhouSparkleIcon(size = 12.dp, color = MaterialTheme.colorScheme.primary)
                        Text(
                            text = "个人简介",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    if (!aboutMe.isNullOrBlank()) {
                        val accentColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
                        Text(
                            text = aboutMe,
                            style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 22.sp),
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier
                                .fillMaxWidth()
                                .drawBehind {
                                    drawLine(
                                        color = accentColor,
                                        start = Offset(0f, 4.dp.toPx()),
                                        end = Offset(0f, size.height - 4.dp.toPx()),
                                        strokeWidth = 2.5.dp.toPx()
                                    )
                                }
                                .padding(start = 12.dp)
                        )
                    }

                    if (personalInfo.isNotEmpty()) {
                        val hasExternalLink: (UserProfileInfoField) -> Boolean = { f ->
                            !f.linkUrl.isNullOrBlank() ||
                                f.value.contains("http://", ignoreCase = true) ||
                                f.value.contains("https://", ignoreCase = true)
                        }
                        val shortPills = personalInfo.filter {
                            !hasExternalLink(it) && !it.value.contains('\n') && it.value.length <= 24
                        }
                        val detailedRows = personalInfo.filter {
                            hasExternalLink(it) || it.value.contains('\n') || it.value.length > 24
                        }

                        if (shortPills.isNotEmpty()) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                shortPills.forEach { field ->
                                    val clickable = !field.wikiTarget.isNullOrBlank() || !field.linkUrl.isNullOrBlank()
                                    val pillInteraction = remember(field.label, field.value) { MutableInteractionSource() }
                                    Surface(
                                        shape = RoundedCornerShape(14.dp),
                                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                        modifier = Modifier.then(
                                            if (clickable) {
                                                Modifier
                                                    .expressivePressMotion(pillInteraction, pressedScale = 0.96f)
                                                    .clip(RoundedCornerShape(14.dp))
                                                    .clickable(
                                                        interactionSource = pillInteraction,
                                                        indication = ripple(bounded = true),
                                                        role = Role.Button,
                                                        onClick = {
                                                            when {
                                                                !field.wikiTarget.isNullOrBlank() -> onWikiLinkClick(field.wikiTarget)
                                                                !field.linkUrl.isNullOrBlank() -> onExternalLinkClick(field.linkUrl)
                                                            }
                                                        }
                                                    )
                                            } else {
                                                Modifier
                                            }
                                        )
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                                        ) {
                                            Text(
                                                text = field.label,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                            Text(
                                                text = field.value,
                                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                                color = if (clickable) MaterialTheme.colorScheme.primary
                                                else MaterialTheme.colorScheme.onSurface
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        if (detailedRows.isNotEmpty()) {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                detailedRows.forEach { field ->
                                    ProfileKeyValueLine(
                                        field = field,
                                        onWikiLinkClick = onWikiLinkClick,
                                        onExternalLinkClick = onExternalLinkClick
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Collapsible MD3E Interest Drawer (defaults collapsed with 2-item preview)
        if (interestFields.isNotEmpty()) {
            var expanded by rememberSaveable(interestFields.size) { mutableStateOf(false) }
            val chevronAngle by animateFloatAsState(
                targetValue = if (expanded) 180f else 0f,
                animationSpec = if (reduceMotion) snap() else MaterialTheme.motionScheme.fastSpatialSpec(),
                label = "interestDrawerChevron"
            )
            val headerInteraction = remember { MutableInteractionSource() }

            Surface(
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(24.dp))
                            .clickable(
                                interactionSource = headerInteraction,
                                indication = ripple(bounded = true),
                                role = Role.Button,
                                onClickLabel = if (expanded) "收起兴趣档案" else "展开兴趣档案",
                                onClick = { expanded = !expanded }
                            )
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(11.dp)
                    ) {
                        Surface(
                            shape = MaterialShapes.Clover4Leaf.toShape(),
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            modifier = Modifier.size(30.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.Interests,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }

                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(7.dp)
                            ) {
                                Text(
                                    text = "兴趣档案",
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.surfaceContainerHigh
                                ) {
                                    Text(
                                        text = "${interestFields.size} 项",
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 1.dp)
                                    )
                                }
                            }
                            if (!expanded) {
                                val previewLine = interestFields.take(2).joinToString(" · ") { f ->
                                    "${f.label}：${f.value.replace('\n', ' ')}"
                                }
                                Text(
                                    text = previewLine,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        Icon(
                            imageVector = Icons.Rounded.ExpandMore,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .size(20.dp)
                                .rotate(chevronAngle)
                        )
                    }

                    AnimatedVisibility(
                        visible = expanded,
                        enter = wikiExpandTransition(),
                        exit = wikiCollapseTransition()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 18.dp, end = 18.dp, bottom = 16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            HorizontalDivider(
                                thickness = 0.6.dp,
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
                            )
                            interestFields.forEachIndexed { idx, field ->
                                if (idx > 0) {
                                    HorizontalDivider(
                                        thickness = 0.5.dp,
                                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
                                    )
                                }
                                ProfileKeyValueLine(
                                    field = field,
                                    onWikiLinkClick = onWikiLinkClick,
                                    onExternalLinkClick = onExternalLinkClick
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ProfileKeyValueLine(
    field: UserProfileInfoField,
    onWikiLinkClick: (String) -> Unit,
    onExternalLinkClick: (String) -> Unit
) {
    val linkExtract = remember(field.value, field.linkUrl) {
        ExternalLinkExtractor.extractFromValues(
            values = listOf(field.value),
            fallbackUrl = field.linkUrl
        )
    }

    if (linkExtract.hasLinks && field.wikiTarget.isNullOrBlank()) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = field.label,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.primary
            )
            if (linkExtract.remainingText.isNotBlank()) {
                Text(
                    text = linkExtract.remainingText,
                    style = MaterialTheme.typography.bodySmall.copy(lineHeight = 19.sp),
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            ExpressiveExternalLinkChipGroup(
                links = linkExtract.links,
                onExternalLinkClick = onExternalLinkClick,
                onWikiLinkClick = onWikiLinkClick
            )
        }
        return
    }

    val clickable = !field.wikiTarget.isNullOrBlank() || !field.linkUrl.isNullOrBlank()
    val interaction = remember(field.label, field.value) { MutableInteractionSource() }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (clickable) {
                    Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(
                            interactionSource = interaction,
                            indication = ripple(bounded = true),
                            role = Role.Button,
                            onClick = {
                                when {
                                    !field.wikiTarget.isNullOrBlank() -> onWikiLinkClick(field.wikiTarget)
                                    !field.linkUrl.isNullOrBlank() -> onExternalLinkClick(field.linkUrl)
                                }
                            }
                        )
                        .padding(vertical = 2.dp)
                } else {
                    Modifier
                }
            ),
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Text(
                text = field.label,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.primary
            )
            if (!field.linkUrl.isNullOrBlank()) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.78f),
                    modifier = Modifier.size(12.dp)
                )
            }
        }
        Text(
            text = field.value,
            style = MaterialTheme.typography.bodySmall.copy(lineHeight = 19.sp),
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

/**
 * ④-A Compact recent social activities feed rendered with official MD3E [SegmentedListItem].
 */
@Composable
private fun UserRecentSocialActivitiesSection(
    activities: List<UserSocialActivityItem>,
    onOpenUserProfile: (String) -> Unit
) {
    var showAll by rememberSaveable(activities.size) { mutableStateOf(false) }
    val previewLimit = 4
    val visibleItems = if (showAll || activities.size <= previewLimit) activities else activities.take(previewLimit)

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                TouhouSparkleIcon(size = 12.dp, color = MaterialTheme.colorScheme.primary)
                Text(
                    text = "近期社交动态",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (activities.size > previewLimit) {
                Text(
                    text = if (showAll) "收起" else "展开全部 (${activities.size})",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable { showAll = !showAll }
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                )
            }
        }

        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)
        ) {
            visibleItems.forEachIndexed { index, item ->
                val (icon, container, tint) = when (item.kind) {
                    UserSocialActivityKind.FRIEND -> Triple(
                        Icons.Rounded.PersonAdd,
                        MaterialTheme.colorScheme.primaryContainer,
                        MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    UserSocialActivityKind.FOE -> Triple(
                        Icons.Rounded.Bolt,
                        MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.85f),
                        MaterialTheme.colorScheme.onErrorContainer
                    )
                    UserSocialActivityKind.GIFT -> Triple(
                        Icons.Rounded.CardGiftcard,
                        MaterialTheme.colorScheme.tertiaryContainer,
                        MaterialTheme.colorScheme.onTertiaryContainer
                    )
                    UserSocialActivityKind.EDIT -> Triple(
                        Icons.Rounded.EditNote,
                        MaterialTheme.colorScheme.secondaryContainer,
                        MaterialTheme.colorScheme.onSecondaryContainer
                    )
                    UserSocialActivityKind.COMMENT -> Triple(
                        Icons.Rounded.Forum,
                        MaterialTheme.colorScheme.secondaryContainer,
                        MaterialTheme.colorScheme.onSecondaryContainer
                    )
                    else -> Triple(
                        Icons.Rounded.Group,
                        MaterialTheme.colorScheme.surfaceContainerHigh,
                        MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                val canOpenUser = !item.targetUsername.isNullOrBlank()
                val rowInteraction = remember(item.summary, item.relativeTime, index) { MutableInteractionSource() }
                SegmentedListItem(
                    onClick = {
                        item.targetUsername?.let(onOpenUserProfile)
                    },
                    enabled = canOpenUser,
                    shapes = ListItemDefaults.segmentedShapes(index = index, count = visibleItems.size),
                    colors = ListItemDefaults.segmentedColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                    ),
                    interactionSource = rowInteraction,
                    modifier = if (canOpenUser) {
                        Modifier.expressivePressMotion(rowInteraction, pressedScale = 0.985f)
                    } else {
                        Modifier
                    },
                    leadingContent = {
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(MaterialShapes.Cookie6Sided.toShape())
                                .background(container),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = icon,
                                contentDescription = null,
                                tint = tint,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    },
                    supportingContent = if (!item.detailText.isNullOrBlank() || item.relativeTime.isNotBlank()) {
                        {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                if (!item.detailText.isNullOrBlank()) {
                                    val detailDisplay = if (item.kind == UserSocialActivityKind.GIFT) {
                                        "礼物：${item.detailText}"
                                    } else {
                                        item.detailText
                                    }
                                    Text(
                                        text = detailDisplay,
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontWeight = if (item.kind == UserSocialActivityKind.GIFT) {
                                                FontWeight.SemiBold
                                            } else {
                                                FontWeight.Normal
                                            }
                                        ),
                                        color = if (item.kind == UserSocialActivityKind.GIFT) {
                                            MaterialTheme.colorScheme.tertiary
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                if (item.relativeTime.isNotBlank()) {
                                    Text(
                                        text = item.relativeTime,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    } else null,
                    trailingContent = if (canOpenUser) {
                        {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    } else null,
                    content = {
                        Text(
                            text = item.summary,
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                )
            }
        }
    }
}

/**
 * ④-B Entry card for FlowThread visitor comments attached to `用户:<name>` (`pageid`).
 */
@Composable
private fun UserVisitorCommentsEntryCard(
    ownerUsername: String,
    popularComments: List<FlowThreadComment>,
    latestComments: List<FlowThreadComment>,
    commentsLoaded: Boolean,
    isLoading: Boolean,
    onClick: () -> Unit
) {
    val totalCount = remember(popularComments, latestComments) {
        (popularComments + latestComments).distinctBy { it.id }.size
    }
    val previewComment = popularComments.firstOrNull() ?: latestComments.firstOrNull()
    val cardInteraction = remember { MutableInteractionSource() }
    val cardShape = RoundedCornerShape(24.dp)

    Surface(
        shape = cardShape,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier
            .fillMaxWidth()
            .expressivePressMotion(cardInteraction, pressedScale = 0.985f)
            .clip(cardShape)
            .clickable(
                interactionSource = cardInteraction,
                indication = ripple(bounded = true),
                role = Role.Button,
                onClickLabel = "打开访客留言板",
                onClick = onClick
            )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                shape = MaterialShapes.SoftBurst.toShape(),
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.size(40.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.Forum,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(19.dp)
                    )
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    Text(
                        text = "访客留言板",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (commentsLoaded && totalCount > 0) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f)
                        ) {
                            Text(
                                text = "$totalCount 条",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 1.dp)
                            )
                        }
                    }
                }

                val subtitle = when {
                    isLoading && !commentsLoaded -> "正在读取访客留言…"
                    previewComment != null -> "${previewComment.username}：${previewComment.text.replace('\n', ' ')}"
                    commentsLoaded -> "暂无访客留言 · 点击给 $ownerUsername 留下一句话"
                    else -> "查看或发表 $ownerUsername 主页访客留言"
                }
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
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

/**
 * In-place native MD3E FlowThread visitor comments sheet reusing [buildCommentThreads] and
 * [FlowThreadCommentComposerBar] for `用户:<name>` (`pageid`).
 */
@Composable
private fun UserVisitorCommentsBottomSheet(
    ownerUsername: String,
    pageId: Int,
    authState: AuthSessionState,
    popularComments: List<FlowThreadComment>,
    latestComments: List<FlowThreadComment>,
    isLoading: Boolean,
    draftText: String,
    onDraftChange: (String) -> Unit,
    replyTarget: FlowThreadComment?,
    onSelectReplyTarget: (FlowThreadComment) -> Unit,
    onCancelReply: () -> Unit,
    isSubmitting: Boolean,
    submitError: String?,
    onDismissError: () -> Unit,
    onSubmit: () -> Unit,
    onRequestLogin: () -> Unit,
    onRefresh: () -> Unit,
    onOpenUserProfile: (username: String, userId: Int) -> Unit,
    inputFocusRequester: FocusRequester,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val screenHeightDp = LocalConfiguration.current.screenHeightDp
    val maxListHeight = (screenHeightDp * 0.48f).coerceIn(200f, 460f).dp

    val threads = remember(popularComments, latestComments) {
        val merged = (latestComments + popularComments).distinctBy { it.id }
        buildCommentThreads(merged)
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Surface(
                        shape = MaterialShapes.SoftBurst.toShape(),
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.size(36.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.Forum,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    Column {
                        Text(
                            text = "$ownerUsername 的访客留言",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "FlowThread 主页留言 · 页面 #$pageId",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onRefresh, enabled = !isLoading) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "刷新留言"
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "关闭访客留言"
                        )
                    }
                }
            }

            if (isLoading && threads.isEmpty()) {
                ExpressiveLoadingView(message = "正在加载访客留言…", contained = false)
            } else if (threads.isEmpty()) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "这里还没有访客留言，来做第一位留言的幻想乡访客吧。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 28.dp)
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = maxListHeight),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    itemsIndexed(
                        items = threads,
                        key = { idx, thread -> "${thread.comment.id}_$idx" }
                    ) { _, thread ->
                        VisitorCommentThreadCard(
                            thread = thread,
                            onUserClick = onOpenUserProfile,
                            onReplyClick = onSelectReplyTarget
                        )
                    }
                }
            }

            FlowThreadCommentComposerBar(
                pageId = pageId,
                authState = authState,
                draftText = draftText,
                onDraftChange = onDraftChange,
                replyTarget = replyTarget,
                onCancelReply = onCancelReply,
                isSubmitting = isSubmitting,
                submitError = submitError,
                onDismissError = onDismissError,
                onSubmit = onSubmit,
                onRequestLogin = onRequestLogin,
                inputFocusRequester = inputFocusRequester,
                modifier = Modifier.padding(bottom = 12.dp)
            )
        }
    }
}

@Composable
private fun VisitorCommentThreadCard(
    thread: CommentThreadNode,
    onUserClick: (username: String, userId: Int) -> Unit,
    onReplyClick: (FlowThreadComment) -> Unit
) {
    val replies = remember(thread) { thread.flattenReplies() }
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            VisitorCommentRow(
                node = thread,
                isReply = false,
                onUserClick = onUserClick,
                onReplyClick = onReplyClick
            )
            if (replies.isNotEmpty()) {
                HorizontalDivider(
                    thickness = 0.5.dp,
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                )
                replies.forEach { reply ->
                    VisitorCommentRow(
                        node = reply,
                        isReply = true,
                        onUserClick = onUserClick,
                        onReplyClick = onReplyClick
                    )
                }
            }
        }
    }
}

@Composable
private fun VisitorCommentRow(
    node: CommentThreadNode,
    isReply: Boolean,
    onUserClick: (username: String, userId: Int) -> Unit,
    onReplyClick: (FlowThreadComment) -> Unit
) {
    val comment = node.comment
    val dateStr = remember(comment.timestamp) {
        if (comment.timestamp <= 0L) "" else {
            val ms = if (comment.timestamp < 10_000_000_000L) comment.timestamp * 1000L else comment.timestamp
            SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date(ms))
        }
    }
    val avatarShape = if (isReply) CircleShape else MaterialShapes.Cookie9Sided.toShape()

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = if (isReply) 20.dp else 0.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.Top
    ) {
        Box(
            modifier = Modifier
                .size(if (isReply) 26.dp else 34.dp)
                .clip(avatarShape)
                .background(MaterialTheme.colorScheme.primaryContainer)
                .border(0.6.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.22f), avatarShape)
                .clickable { onUserClick(comment.username, comment.userId) },
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = comment.username.take(1).uppercase(),
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onPrimaryContainer
            )
            if (comment.userId > 0) {
                AsyncImage(
                    model = comment.avatarUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = if (isReply && !node.replyToUsername.isNullOrBlank()) {
                        "${comment.username} ▸ ${node.replyToUsername}"
                    } else {
                        comment.username
                    },
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .clickable { onUserClick(comment.username, comment.userId) }
                )
                if (dateStr.isNotBlank()) {
                    Text(
                        text = dateStr,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f),
                        modifier = Modifier.padding(start = 8.dp)
                    )
                }
            }

            Text(
                text = comment.text,
                style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 20.sp),
                color = MaterialTheme.colorScheme.onSurface
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (comment.likeCount > 0) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ThumbUp,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(12.dp)
                        )
                        Text(
                            text = "${comment.likeCount}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                TextButton(
                    onClick = { onReplyClick(comment) },
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                    modifier = Modifier.height(26.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.Reply,
                        contentDescription = null,
                        modifier = Modifier.size(13.dp)
                    )
                    Spacer(Modifier.width(3.dp))
                    Text(
                        text = "回复",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold)
                    )
                }
            }
        }
    }
}
