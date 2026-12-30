package cc.thbwiki.reader.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.computedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cc.thbwiki.reader.data.auth.AuthSessionState
import cc.thbwiki.reader.data.model.ArticleRevisionSnapshot
import cc.thbwiki.reader.data.model.GalleryImage
import cc.thbwiki.reader.data.model.UserAchievementInfo
import cc.thbwiki.reader.data.model.UserContributionItem
import cc.thbwiki.reader.data.model.UserPageContentState
import cc.thbwiki.reader.data.model.WikiFootnote
import cc.thbwiki.reader.data.model.WikiTargetRef
import cc.thbwiki.reader.data.model.WikiUserAccountKind
import cc.thbwiki.reader.data.model.WikiUserIdentity
import cc.thbwiki.reader.data.model.WikiUserInfo
import cc.thbwiki.reader.data.network.ThbWikiSiteConfig
import cc.thbwiki.reader.data.repository.UserProfileGateway
import cc.thbwiki.reader.ui.components.AuthLoginSheet
import cc.thbwiki.reader.ui.components.ExpressiveLoadingView
import cc.thbwiki.reader.ui.components.FullscreenImageViewerDialog
import cc.thbwiki.reader.ui.components.RevisionDiffBottomSheet
import cc.thbwiki.reader.ui.components.safeNormalizedFraction
import cc.thbwiki.reader.ui.components.wikiCollapseTransition
import cc.thbwiki.reader.ui.components.wikiDirectionalContentTransform
import cc.thbwiki.reader.ui.components.wikiExpandTransition
import cc.thbwiki.reader.ui.navigation.ExternalBrowserLauncher
import cc.thbwiki.reader.ui.navigation.ThbWikiLinkRouter
import cc.thbwiki.reader.ui.screens.profile.AnonymousGuestNoticeCard
import cc.thbwiki.reader.ui.screens.profile.MiniOrganicAvatar
import cc.thbwiki.reader.ui.screens.profile.UserContributionsSection
import cc.thbwiki.reader.ui.screens.profile.UserIntroPageSection
import cc.thbwiki.reader.ui.screens.profile.UserMetricsLedger
import cc.thbwiki.reader.ui.screens.profile.UserProfileErrorState
import cc.thbwiki.reader.ui.screens.profile.UserProfileFootnoteBottomSheet
import cc.thbwiki.reader.ui.screens.profile.UserProfileHeroAtelier
import cc.thbwiki.reader.ui.screens.profile.UserProfileModeButtonGroup
import cc.thbwiki.reader.ui.screens.profile.UserVisitorCommentsBottomSheet
import cc.thbwiki.reader.ui.screens.profile.buildTopBarSubtitle
import cc.thbwiki.reader.ui.theme.LocalThbReduceMotion
import cc.thbwiki.reader.ui.theme.rememberThbAdaptiveMetrics
import cc.thbwiki.reader.ui.viewmodel.UserProfileUiEffect
import cc.thbwiki.reader.ui.viewmodel.UserProfileViewModel
import cc.thbwiki.reader.ui.viewmodel.gatewayViewModel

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
 *   contribution feed, and native `WikiBlockView` user-page rendering.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun UserProfileScreen(
    username: String,
    initialUserId: Int = 0,
    initialTab: Int = 0,
    gateway: UserProfileGateway,
    onBack: () -> Unit,
    onOpenArticle: (String) -> Unit,
    onOpenUserProfile: (username: String, userId: Int) -> Unit,
    onPreviewRevision: ((ArticleRevisionSnapshot) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val adaptive = rememberThbAdaptiveMetrics()
    val reduceMotion = LocalThbReduceMotion.current
    val snackbarHostState = remember { SnackbarHostState() }
    val viewModel: UserProfileViewModel = gatewayViewModel(gateway) { g, handle ->
        UserProfileViewModel(g, handle)
    }
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val fontScale by viewModel.fontScale.collectAsStateWithLifecycle()
    val authState by viewModel.authSessionState.collectAsStateWithLifecycle()
    val liveTitleDisplay by viewModel.liveTitleDisplay.collectAsStateWithLifecycle()

    LaunchedEffect(username, initialUserId, initialTab, viewModel) {
        viewModel.bindUser(username, initialUserId, initialTab)
    }

    val normalizedName = uiState.normalizedName
    val initialKind = uiState.initialKind
    val profile = uiState.profile
    val extras = uiState.extras
    val isInitialLoading = uiState.isInitialLoading
    val isLoadingExtras = uiState.isLoadingExtras
    val isRefreshing = uiState.isRefreshing
    val isLoadingMoreContribs = uiState.isLoadingMoreContribs
    val fatalError = uiState.fatalError
    val selectedTab = uiState.selectedTab
    val revealedHeimuIds = uiState.revealedHeimuIds
    val isUserWikiExpanded = uiState.isUserWikiExpanded
    val onDemandUserWikiState = uiState.onDemandUserWikiState
    val isLoadingUserWiki = uiState.isLoadingUserWiki
    val visitorPopularComments = uiState.visitorPopularComments
    val visitorLatestComments = uiState.visitorLatestComments
    val visitorCommentsLoaded = uiState.visitorCommentsLoaded
    val isLoadingVisitorComments = uiState.isLoadingVisitorComments
    val showVisitorCommentsSheet = uiState.showVisitorCommentsSheet
    val showLoginSheet = uiState.showLoginSheet
    val visitorCommentDraft = uiState.visitorCommentDraft
    val visitorReplyTarget = uiState.visitorReplyTarget
    val isSubmittingVisitorComment = uiState.isSubmittingVisitorComment
    val visitorCommentError = uiState.visitorCommentError

    var viewerImage by remember(normalizedName) { mutableStateOf<GalleryImage?>(null) }
    var activeFootnote by remember(normalizedName) { mutableStateOf<WikiFootnote?>(null) }
    var activeDiffContribution by remember(normalizedName) { mutableStateOf<UserContributionItem?>(null) }
    val visitorCommentFocusRequester = remember(normalizedName) { FocusRequester() }

    LaunchedEffect(viewModel, context, visitorCommentFocusRequester) {
        viewModel.effects.collect { effect ->
            when (effect) {
                is UserProfileUiEffect.ShowSnackbar -> {
                    snackbarHostState.showSnackbar(effect.message)
                }
                is UserProfileUiEffect.OpenExternalUrl -> {
                    if (!ExternalBrowserLauncher.openInExternalBrowser(context, effect.url)) {
                        snackbarHostState.showSnackbar("未找到可用的外部浏览器")
                    }
                }
                is UserProfileUiEffect.CopyUrl -> {
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                    cm?.setPrimaryClip(ClipData.newPlainText("THBWiki 用户主页", effect.url))
                }
                is UserProfileUiEffect.ShareProfile -> {
                    val intent = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_SUBJECT, "${effect.username} - THBWiki")
                        putExtra(Intent.EXTRA_TEXT, "${effect.username} 的 THBWiki 主页\n${effect.url}")
                    }
                    runCatching {
                        context.startActivity(Intent.createChooser(intent, "分享 THBWiki 用户主页"))
                    }
                }
                UserProfileUiEffect.RequestVisitorCommentFocus -> {
                    runCatching { visitorCommentFocusRequester.requestFocus() }
                }
            }
        }
    }

    val isViewingOwnProfile = (authState as? AuthSessionState.LoggedIn)?.user?.let { logged ->
        logged.username.equals(normalizedName, ignoreCase = true) ||
            (initialUserId > 0 && logged.userId == initialUserId)
    } == true

    fun openExternalUrl(url: String) {
        if (!ExternalBrowserLauncher.openInExternalBrowser(context, url)) {
            viewModel.showMessage("未找到可用的外部浏览器")
        }
    }

    fun handleUserPageWikiLink(rawTarget: String) {
        val contribUser = ThbWikiLinkRouter.extractContributionsUsernameFromTitle(rawTarget)
        if (contribUser != null) {
            if (contribUser.equals(normalizedName, ignoreCase = true)) {
                viewModel.selectTab(1)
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
            onOpenArticle(rawTarget)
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
        computedStateOf { safeNormalizedFraction(scrollBehavior.state.collapsedFraction) > 0.58f }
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
                                onClick = { viewModel.loadProfile(forceRefresh = true) },
                                enabled = !isRefreshing && !isInitialLoading
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = "刷新用户主页"
                                )
                            }
                            IconButton(onClick = viewModel::shareProfile) {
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
                                onRetry = { viewModel.loadProfile(forceRefresh = true) },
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
                                                viewModel.showMessage("头衔「${info.currentTitle.orEmpty()}」：$desc")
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
                                        onCopyLink = viewModel::copyProfileUrl,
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
                                            onJumpToContributions = { viewModel.selectTab(1) }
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
                                            onSelectTab = viewModel::selectTab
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
                                                    onToggleHeimu = viewModel::toggleHeimu,
                                                    onWikiLinkClick = ::handleUserPageWikiLink,
                                                    onRedLinkClick = { target ->
                                                        viewModel.showMessage("词条「$target」尚未创建")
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
                                                            viewModel.showMessage("未找到对应参考注释")
                                                        }
                                                    },
                                                    onImageClick = { viewerImage = it },
                                                    onOpenUserProfile = onOpenUserProfile,
                                                    onOpenAsArticle = onOpenArticle,
                                                    onLoadUserWiki = { viewModel.loadOnDemandUserWiki(forceRefresh = false) },
                                                    onRetryUserWiki = { viewModel.loadOnDemandUserWiki(forceRefresh = true) },
                                                    onCollapseUserWiki = viewModel::collapseUserWiki,
                                                    onOpenVisitorComments = viewModel::openVisitorCommentsSheet,
                                                    onSwitchToContributions = { viewModel.selectTab(1) },
                                                    onOpenTalkPage = {
                                                        onOpenArticle("用户讨论:${loaded.userInfo.username}")
                                                    },
                                                    onRetry = { viewModel.loadProfile(forceRefresh = true) }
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
                                                    onLoadMore = viewModel::loadMoreContributions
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
        UserProfileFootnoteBottomSheet(
            footnote = fn,
            fontScale = fontScale,
            revealedHeimuIds = revealedHeimuIds,
            onToggleHeimu = viewModel::toggleHeimu,
            onWikiLinkClick = ::handleUserPageWikiLink,
            onRedLinkClick = { target ->
                viewModel.showMessage("词条「$target」尚未创建")
            },
            onExternalLinkClick = ::openExternalUrl,
            onDismiss = { activeFootnote = null }
        )
    }

    activeDiffContribution?.let { contrib ->
        RevisionDiffBottomSheet(
            contribution = contrib,
            extraApi = viewModel.extraApi,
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
                viewModel.showMessage("未找到可用的外部浏览器")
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
            onDraftChange = viewModel::updateVisitorCommentDraft,
            replyTarget = visitorReplyTarget,
            onSelectReplyTarget = viewModel::selectVisitorReplyTarget,
            onCancelReply = { viewModel.selectVisitorReplyTarget(null) },
            isSubmitting = isSubmittingVisitorComment,
            submitError = visitorCommentError,
            onDismissError = viewModel::dismissVisitorCommentError,
            onSubmit = viewModel::submitVisitorComment,
            onRequestLogin = { viewModel.setShowLoginSheet(true) },
            onRefresh = { viewModel.loadVisitorComments(visitorPageId, forceRefresh = true) },
            onOpenUserProfile = { targetName, targetUid ->
                if (!targetName.equals(normalizedName, ignoreCase = true)) {
                    viewModel.dismissVisitorCommentsSheet()
                    onOpenUserProfile(targetName, targetUid)
                }
            },
            inputFocusRequester = visitorCommentFocusRequester,
            onDismiss = viewModel::dismissVisitorCommentsSheet
        )
    }

    if (showLoginSheet) {
        AuthLoginSheet(
            authRepository = viewModel.authRepository,
            onDismiss = { viewModel.setShowLoginSheet(false) },
            onLoginSuccess = { viewModel.onLoginSuccess() },
            contextHint = "登录后即可在 ${effectiveUserInfo.username} 的主页留言板发表留言"
        )
    }
}
