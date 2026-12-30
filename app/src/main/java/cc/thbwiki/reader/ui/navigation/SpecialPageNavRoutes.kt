package cc.thbwiki.reader.ui.navigation

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.SystemUpdateAlt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.navigation.NavDestination
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import cc.thbwiki.reader.BuildConfig
import cc.thbwiki.reader.analytics.AnalyticsBridge
import cc.thbwiki.reader.data.auth.AuthSessionState
import cc.thbwiki.reader.data.model.ArticleRevisionSnapshot
import cc.thbwiki.reader.data.network.AppUpdateNotice
import cc.thbwiki.reader.data.repository.WikiRepository
import cc.thbwiki.reader.data.special.ContributionScoresPeriod
import cc.thbwiki.reader.data.special.DiffRelativeMode
import cc.thbwiki.reader.data.special.TopUsersPeriod
import cc.thbwiki.reader.ui.screens.AdvancedSearchSessionCache
import cc.thbwiki.reader.ui.screens.MemberDirectoryScreen
import cc.thbwiki.reader.ui.screens.NotificationsScreen
import cc.thbwiki.reader.ui.screens.RecentChangesScreen
import cc.thbwiki.reader.ui.screens.SearchSessionCache
import cc.thbwiki.reader.ui.screens.TemplateBrowserScreen
import cc.thbwiki.reader.ui.screens.TemplateInspectorScreen
import cc.thbwiki.reader.ui.screens.WatchlistScreen
import cc.thbwiki.reader.ui.screens.special.SpecialAllPagesScreen
import cc.thbwiki.reader.ui.screens.special.SpecialCategoriesScreen
import cc.thbwiki.reader.ui.screens.special.SpecialCategoryTreeScreen
import cc.thbwiki.reader.ui.screens.special.SpecialCiteThisPageScreen
import cc.thbwiki.reader.ui.screens.special.SpecialContributionScoresScreen
import cc.thbwiki.reader.ui.screens.special.SpecialDiffScreen
import cc.thbwiki.reader.ui.screens.special.SpecialListFilesScreen
import cc.thbwiki.reader.ui.screens.special.SpecialLogScreen
import cc.thbwiki.reader.ui.screens.special.SpecialNewPagesScreen
import cc.thbwiki.reader.ui.screens.special.SpecialPageInfoScreen
import cc.thbwiki.reader.ui.screens.special.SpecialPagesHubScreen
import cc.thbwiki.reader.ui.screens.special.SpecialPermalinkScreen
import cc.thbwiki.reader.ui.screens.special.SpecialPrefixIndexScreen
import cc.thbwiki.reader.ui.screens.special.SpecialQueryPageScreen
import cc.thbwiki.reader.ui.screens.special.SpecialRecentChangesLinkedScreen
import cc.thbwiki.reader.ui.screens.special.SpecialStatisticsScreen
import cc.thbwiki.reader.ui.screens.special.SpecialTopUsersScreen
import cc.thbwiki.reader.ui.screens.special.SpecialVersionScreen
import cc.thbwiki.reader.ui.screens.special.SpecialWhatLinksHereScreen

/**
 * Registers all 9 native MediaWiki Special:* page routes inside the root [NavHost].
 */
internal fun NavGraphBuilder.registerSpecialPageRoutes(
    repository: WikiRepository,
    navController: NavHostController,
    openArticle: (String) -> Unit,
    openArticleRevision: (ArticleRevisionSnapshot) -> Unit,
    openUserProfile: (username: String, userId: Int) -> Unit,
    openUserProfileWithTab: (username: String, userId: Int, initialTab: Int) -> Unit = { u, id, _ ->
        openUserProfile(u, id)
    },
    openSitewideComments: () -> Unit = {},
    openTemplateBrowser: () -> Unit = {},
    openTemplateInspector: (String) -> Unit = {},
    onOpenCreatePage: (() -> Unit)? = null
) {
    composable<SpecialDiffRoute> { entry ->
        val route = entry.toRoute<SpecialDiffRoute>()
        SpecialDiffScreen(
            repository = repository,
            initialFromRevId = route.fromRevId.takeIf { it > 0L },
            initialToRevId = route.toRevId.takeIf { it > 0L },
            initialRelative = DiffRelativeMode.fromToken(route.relative),
            onBack = { navController.popBackStack() },
            onOpenArticle = openArticle,
            onPreviewRevision = openArticleRevision,
            onOpenUserProfile = openUserProfile
        )
    }

    composable<SpecialPermalinkRoute> { entry ->
        val route = entry.toRoute<SpecialPermalinkRoute>()
        SpecialPermalinkScreen(
            repository = repository,
            initialRevId = route.revId.takeIf { it > 0L },
            onBack = { navController.popBackStack() },
            onOpenArticle = openArticle,
            onPreviewRevision = openArticleRevision,
            onAutoOpenSnapshot = { snapshot ->
                navController.popBackStack()
                openArticleRevision(snapshot)
            },
            onOpenDiffForRev = { revId ->
                navController.navigate(
                    SpecialDiffRoute(
                        fromRevId = revId,
                        relative = DiffRelativeMode.PREV.apiValue
                    )
                )
            },
            onOpenUserProfile = openUserProfile
        )
    }

    composable<SpecialWhatLinksHereRoute> { entry ->
        val route = entry.toRoute<SpecialWhatLinksHereRoute>()
        SpecialWhatLinksHereScreen(
            repository = repository,
            initialTargetTitle = route.targetTitle,
            initialNamespaceId = route.namespaceId.takeIf { it >= 0 },
            initialHideLinks = route.hideLinks,
            initialHideTransclusions = route.hideTransclusions,
            initialHideRedirects = route.hideRedirects,
            initialHideImages = route.hideImages,
            onBack = { navController.popBackStack() },
            onOpenArticle = openArticle
        )
    }

    composable<SpecialPrefixIndexRoute> { entry ->
        val route = entry.toRoute<SpecialPrefixIndexRoute>()
        SpecialPrefixIndexScreen(
            repository = repository,
            initialPrefix = route.prefix,
            initialNamespaceId = route.namespaceId,
            initialHideRedirects = route.hideRedirects,
            onBack = { navController.popBackStack() },
            onOpenArticle = openArticle
        )
    }

    composable<SpecialAllPagesRoute> { entry ->
        val route = entry.toRoute<SpecialAllPagesRoute>()
        SpecialAllPagesScreen(
            repository = repository,
            initialFrom = route.from,
            initialNamespaceId = route.namespaceId,
            initialHideRedirects = route.hideRedirects,
            onBack = { navController.popBackStack() },
            onOpenArticle = openArticle
        )
    }

    composable<SpecialLogRoute> { entry ->
        val route = entry.toRoute<SpecialLogRoute>()
        SpecialLogScreen(
            repository = repository,
            initialLogType = route.logType,
            initialUser = route.user,
            initialTargetPage = route.targetPage,
            onBack = { navController.popBackStack() },
            onOpenArticle = openArticle,
            onOpenUserProfile = openUserProfile
        )
    }

    composable<SpecialCategoriesRoute> { entry ->
        val route = entry.toRoute<SpecialCategoriesRoute>()
        SpecialCategoriesScreen(
            repository = repository,
            initialFrom = route.from,
            onBack = { navController.popBackStack() },
            onOpenArticle = openArticle
        )
    }

    composable<SpecialStatisticsRoute> {
        SpecialStatisticsScreen(
            repository = repository,
            onBack = { navController.popBackStack() },
            onOpenMemberDirectory = {
                navController.navigate(MemberDirectoryRoute) {
                    launchSingleTop = true
                }
            }
        )
    }

    composable<SpecialVersionRoute> {
        SpecialVersionScreen(
            repository = repository,
            onBack = { navController.popBackStack() }
        )
    }

    // --- Batch 2: 5 Dedicated MD3E Native Special Pages ---
    composable<SpecialPagesRoute> {
        SpecialPagesHubScreen(
            onBack = { navController.popBackStack() },
            onOpenSpecialTarget = openArticle,
            onOpenSitewideComments = openSitewideComments,
            onOpenTemplateBrowser = openTemplateBrowser,
            onOpenCreatePage = onOpenCreatePage
        )
    }

    composable<TemplateBrowserRoute> {
        TemplateBrowserScreen(
            repository = repository,
            onBack = { navController.popBackStack() },
            onOpenTemplateInspector = openTemplateInspector,
            onOpenArticle = openArticle
        )
    }

    composable<TemplateInspectorRoute> { entry ->
        val route = entry.toRoute<TemplateInspectorRoute>()
        TemplateInspectorScreen(
            templateName = route.templateName,
            repository = repository,
            onBack = { navController.popBackStack() },
            onOpenArticle = openArticle,
            onOpenTemplateInspector = openTemplateInspector
        )
    }

    composable<SpecialListFilesRoute> { entry ->
        val route = entry.toRoute<SpecialListFilesRoute>()
        SpecialListFilesScreen(
            repository = repository,
            initialUser = route.initialUser,
            initialPrefix = route.initialPrefix,
            preferNewest = route.preferNewest,
            onBack = { navController.popBackStack() },
            onOpenArticle = openArticle,
            onOpenUserProfile = openUserProfile
        )
    }

    composable<SpecialNewPagesRoute> { entry ->
        val route = entry.toRoute<SpecialNewPagesRoute>()
        SpecialNewPagesScreen(
            repository = repository,
            initialNamespaceId = route.namespaceId.takeIf { it >= 0 },
            initialExcludeRedirects = route.excludeRedirects,
            initialCreator = route.creator,
            onBack = { navController.popBackStack() },
            onOpenArticle = openArticle,
            onOpenUserProfile = openUserProfile
        )
    }

    composable<SpecialCategoryTreeRoute> { entry ->
        val route = entry.toRoute<SpecialCategoryTreeRoute>()
        SpecialCategoryTreeScreen(
            repository = repository,
            initialRootCategory = route.rootCategory,
            onBack = { navController.popBackStack() },
            onOpenArticle = openArticle
        )
    }

    composable<SpecialQueryPageRoute> { entry ->
        val route = entry.toRoute<SpecialQueryPageRoute>()
        SpecialQueryPageScreen(
            repository = repository,
            initialBoardId = route.boardId,
            onBack = { navController.popBackStack() },
            onOpenArticle = openArticle
        )
    }

    // --- Batch 3: 5 Advanced & Community MD3E Native Special Pages ---
    composable<SpecialRecentChangesLinkedRoute> { entry ->
        val route = entry.toRoute<SpecialRecentChangesLinkedRoute>()
        SpecialRecentChangesLinkedScreen(
            repository = repository,
            initialTargetTitle = route.targetTitle,
            initialShowLinkedTo = route.showLinkedTo,
            initialNamespaceId = route.namespaceId.takeIf { it >= 0 },
            initialDays = route.days,
            initialHideMinor = route.hideMinor,
            initialHideBots = route.hideBots,
            onBack = { navController.popBackStack() },
            onOpenArticle = openArticle,
            onPreviewRevision = openArticleRevision,
            onOpenUserProfile = openUserProfile
        )
    }

    composable<SpecialPageInfoRoute> { entry ->
        val route = entry.toRoute<SpecialPageInfoRoute>()
        SpecialPageInfoScreen(
            repository = repository,
            initialTargetTitle = route.targetTitle,
            onBack = { navController.popBackStack() },
            onOpenArticle = openArticle,
            onOpenUserProfile = openUserProfile
        )
    }

    composable<SpecialCiteThisPageRoute> { entry ->
        val route = entry.toRoute<SpecialCiteThisPageRoute>()
        SpecialCiteThisPageScreen(
            repository = repository,
            initialTargetTitle = route.targetTitle,
            initialRevId = route.revId.takeIf { it > 0L },
            onBack = { navController.popBackStack() },
            onOpenArticle = openArticle
        )
    }

    composable<SpecialTopUsersRoute> { entry ->
        val route = entry.toRoute<SpecialTopUsersRoute>()
        SpecialTopUsersScreen(
            repository = repository,
            initialPeriod = TopUsersPeriod.fromToken(route.period),
            onBack = { navController.popBackStack() },
            onOpenUserProfile = openUserProfile,
            onOpenContributionScores = {
                navController.navigate(SpecialContributionScoresRoute()) {
                    launchSingleTop = true
                }
            }
        )
    }

    composable<SpecialContributionScoresRoute> { entry ->
        val route = entry.toRoute<SpecialContributionScoresRoute>()
        SpecialContributionScoresScreen(
            repository = repository,
            initialPeriod = ContributionScoresPeriod.fromDaysToken(route.period),
            onBack = { navController.popBackStack() },
            onOpenUserProfile = openUserProfile,
            onOpenUserContributions = { username, userId ->
                openUserProfileWithTab(username, userId, 1)
            }
        )
    }
}

/**
 * Renders any overlay-supported [SpecialPageDestination] directly inside `ReaderOverlayStackLayer`
 * so navigating to Special:* pages (链入页面, 页面信息, 链出更改, 引用此页面, 差异, 最近更改, etc.)
 * from an Article preserves the full `articleStack` and returns cleanly to the originating page on Back.
 */
@Composable
internal fun SpecialPageOverlayContent(
    destination: SpecialPageDestination,
    repository: WikiRepository,
    onBack: () -> Unit,
    onOpenArticle: (String) -> Unit,
    onOpenArticleRevision: (ArticleRevisionSnapshot) -> Unit,
    onOpenUserProfile: (username: String, userId: Int) -> Unit,
    onOpenUserProfileWithTab: (username: String, userId: Int, initialTab: Int) -> Unit,
    onNavigateSpecial: (SpecialPageDestination) -> Boolean,
    onOpenSitewideComments: () -> Unit,
    onOpenTemplateBrowser: () -> Unit = {},
    onOpenCreatePage: (() -> Unit)? = null
) {
    when (destination) {
        SpecialPageDestination.RecentChanges -> {
            RecentChangesScreen(
                repository = repository,
                onBack = onBack,
                onOpenArticle = onOpenArticle,
                onPreviewRevision = onOpenArticleRevision,
                onOpenUserProfile = onOpenUserProfile
            )
        }
        SpecialPageDestination.Watchlist -> {
            WatchlistScreen(
                repository = repository,
                onBack = onBack,
                onOpenArticle = onOpenArticle,
                onPreviewRevision = onOpenArticleRevision,
                onOpenUserProfile = onOpenUserProfile
            )
        }
        SpecialPageDestination.Notifications -> {
            NotificationsScreen(
                repository = repository,
                onBack = onBack,
                onOpenArticle = onOpenArticle,
                onOpenUserProfile = onOpenUserProfile
            )
        }
        SpecialPageDestination.MemberDirectory -> {
            MemberDirectoryScreen(
                repository = repository,
                onBack = onBack,
                onOpenUserProfile = onOpenUserProfile,
                onOpenTopUsers = { onNavigateSpecial(SpecialPageDestination.TopUsers()) },
                onOpenContributionScores = { onNavigateSpecial(SpecialPageDestination.ContributionScores()) }
            )
        }
        is SpecialPageDestination.Diff -> {
            SpecialDiffScreen(
                repository = repository,
                initialFromRevId = destination.fromRevId,
                initialToRevId = destination.toRevId,
                initialRelative = destination.relative,
                onBack = onBack,
                onOpenArticle = onOpenArticle,
                onPreviewRevision = onOpenArticleRevision,
                onOpenUserProfile = onOpenUserProfile
            )
        }
        is SpecialPageDestination.PermanentLink -> {
            SpecialPermalinkScreen(
                repository = repository,
                initialRevId = destination.revId,
                onBack = onBack,
                onOpenArticle = onOpenArticle,
                onPreviewRevision = onOpenArticleRevision,
                onAutoOpenSnapshot = { snapshot ->
                    onBack()
                    onOpenArticleRevision(snapshot)
                },
                onOpenDiffForRev = { revId ->
                    onNavigateSpecial(
                        SpecialPageDestination.Diff(
                            fromRevId = revId,
                            relative = DiffRelativeMode.PREV
                        )
                    )
                },
                onOpenUserProfile = onOpenUserProfile
            )
        }
        is SpecialPageDestination.WhatLinksHere -> {
            SpecialWhatLinksHereScreen(
                repository = repository,
                initialTargetTitle = destination.targetTitle,
                initialNamespaceId = destination.namespaceId,
                initialHideLinks = destination.hideLinks,
                initialHideTransclusions = destination.hideTransclusions,
                initialHideRedirects = destination.hideRedirects,
                initialHideImages = destination.hideImages,
                onBack = onBack,
                onOpenArticle = onOpenArticle
            )
        }
        is SpecialPageDestination.PrefixIndex -> {
            SpecialPrefixIndexScreen(
                repository = repository,
                initialPrefix = destination.prefix,
                initialNamespaceId = destination.namespaceId,
                initialHideRedirects = destination.hideRedirects,
                onBack = onBack,
                onOpenArticle = onOpenArticle
            )
        }
        is SpecialPageDestination.AllPages -> {
            SpecialAllPagesScreen(
                repository = repository,
                initialFrom = destination.from,
                initialNamespaceId = destination.namespaceId,
                initialHideRedirects = destination.hideRedirects,
                onBack = onBack,
                onOpenArticle = onOpenArticle
            )
        }
        is SpecialPageDestination.Log -> {
            SpecialLogScreen(
                repository = repository,
                initialLogType = destination.logType,
                initialUser = destination.user,
                initialTargetPage = destination.targetPage,
                onBack = onBack,
                onOpenArticle = onOpenArticle,
                onOpenUserProfile = onOpenUserProfile
            )
        }
        is SpecialPageDestination.Categories -> {
            SpecialCategoriesScreen(
                repository = repository,
                initialFrom = destination.from,
                onBack = onBack,
                onOpenArticle = onOpenArticle
            )
        }
        SpecialPageDestination.Statistics -> {
            SpecialStatisticsScreen(
                repository = repository,
                onBack = onBack,
                onOpenMemberDirectory = { onNavigateSpecial(SpecialPageDestination.MemberDirectory) }
            )
        }
        SpecialPageDestination.Version -> {
            SpecialVersionScreen(
                repository = repository,
                onBack = onBack
            )
        }
        SpecialPageDestination.SpecialPages -> {
            SpecialPagesHubScreen(
                onBack = onBack,
                onOpenSpecialTarget = onOpenArticle,
                onOpenSitewideComments = onOpenSitewideComments,
                onOpenTemplateBrowser = onOpenTemplateBrowser,
                onOpenCreatePage = onOpenCreatePage
            )
        }
        is SpecialPageDestination.ListFiles -> {
            SpecialListFilesScreen(
                repository = repository,
                initialUser = destination.initialUser,
                initialPrefix = destination.initialPrefix,
                preferNewest = destination.preferNewest,
                onBack = onBack,
                onOpenArticle = onOpenArticle,
                onOpenUserProfile = onOpenUserProfile
            )
        }
        is SpecialPageDestination.NewPages -> {
            SpecialNewPagesScreen(
                repository = repository,
                initialNamespaceId = destination.namespaceId,
                initialExcludeRedirects = destination.excludeRedirects,
                initialCreator = destination.creator,
                onBack = onBack,
                onOpenArticle = onOpenArticle,
                onOpenUserProfile = onOpenUserProfile
            )
        }
        is SpecialPageDestination.CategoryTree -> {
            SpecialCategoryTreeScreen(
                repository = repository,
                initialRootCategory = destination.rootCategory,
                onBack = onBack,
                onOpenArticle = onOpenArticle
            )
        }
        is SpecialPageDestination.QueryPage -> {
            SpecialQueryPageScreen(
                repository = repository,
                initialBoardId = destination.boardId,
                onBack = onBack,
                onOpenArticle = onOpenArticle
            )
        }
        is SpecialPageDestination.RecentChangesLinked -> {
            SpecialRecentChangesLinkedScreen(
                repository = repository,
                initialTargetTitle = destination.targetTitle,
                initialShowLinkedTo = destination.showLinkedTo,
                initialNamespaceId = destination.namespaceId,
                initialDays = destination.days,
                initialHideMinor = destination.hideMinor,
                initialHideBots = destination.hideBots,
                onBack = onBack,
                onOpenArticle = onOpenArticle,
                onPreviewRevision = onOpenArticleRevision,
                onOpenUserProfile = onOpenUserProfile
            )
        }
        is SpecialPageDestination.PageInfo -> {
            SpecialPageInfoScreen(
                repository = repository,
                initialTargetTitle = destination.targetTitle,
                onBack = onBack,
                onOpenArticle = onOpenArticle,
                onOpenUserProfile = onOpenUserProfile
            )
        }
        is SpecialPageDestination.CiteThisPage -> {
            SpecialCiteThisPageScreen(
                repository = repository,
                initialTargetTitle = destination.targetTitle,
                initialRevId = destination.revId,
                onBack = onBack,
                onOpenArticle = onOpenArticle
            )
        }
        is SpecialPageDestination.TopUsers -> {
            SpecialTopUsersScreen(
                repository = repository,
                initialPeriod = destination.period,
                onBack = onBack,
                onOpenUserProfile = onOpenUserProfile,
                onOpenContributionScores = {
                    onNavigateSpecial(SpecialPageDestination.ContributionScores())
                }
            )
        }
        is SpecialPageDestination.ContributionScores -> {
            SpecialContributionScoresScreen(
                repository = repository,
                initialPeriod = destination.period,
                onBack = onBack,
                onOpenUserProfile = onOpenUserProfile,
                onOpenUserContributions = { username, userId ->
                    onOpenUserProfileWithTab(username, userId, 1)
                }
            )
        }
        else -> Unit
    }
}

/**
 * Dispatches a resolved [SpecialPageDestination] to either the active overlay stack (preserving
 * the reader back stack), its native NavHost route, the overlay user-profile stack, directed
 * action host, or the web-fallback confirmation dialog.
 */
internal fun dispatchSpecialPageDestination(
    dest: SpecialPageDestination,
    navController: NavHostController,
    authState: AuthSessionState,
    clearOverlayStack: () -> Unit,
    openSpecialInOverlay: ((SpecialPageDestination) -> Boolean)? = null,
    openArticleDirect: (String) -> Unit,
    openUserProfileWithTab: (username: String, userId: Int, initialTab: Int) -> Unit,
    onRequestDirectedAction: (SpecialDirectedRequest) -> Unit,
    onRequestWebFallback: (SpecialPageDestination.WebFallback) -> Unit
): Boolean {
    if (dest.supportsOverlayStack() && openSpecialInOverlay != null && openSpecialInOverlay(dest)) {
        return true
    }
    return when (dest) {
    SpecialPageDestination.NativeArticlePassThrough -> false
    SpecialPageDestination.RecentChanges -> {
        clearOverlayStack()
        navController.navigate(RecentChangesRoute) { launchSingleTop = true }
        true
    }
    SpecialPageDestination.Watchlist -> {
        clearOverlayStack()
        navController.navigate(WatchlistRoute) { launchSingleTop = true }
        true
    }
    SpecialPageDestination.Notifications -> {
        clearOverlayStack()
        navController.navigate(NotificationsRoute) { launchSingleTop = true }
        true
    }
    SpecialPageDestination.MemberDirectory -> {
        clearOverlayStack()
        navController.navigate(MemberDirectoryRoute) { launchSingleTop = true }
        true
    }
    SpecialPageDestination.Settings -> {
        clearOverlayStack()
        navController.navigate(SettingsRoute) { launchSingleTop = true }
        true
    }
    is SpecialPageDestination.Search -> {
        SearchSessionCache.mode = if (dest.preferSmw) 1 else 0
        if (dest.preferSmw) {
            AdvancedSearchSessionCache.pivotVersion++
        }
        if (dest.initialQuery.isNotBlank()) {
            SearchSessionCache.query = dest.initialQuery
        }
        clearOverlayStack()
        navController.navigate(SearchRoute) { launchSingleTop = true }
        true
    }
    is SpecialPageDestination.UserContributions -> {
        openUserProfileWithTab(dest.username, 0, 1)
        true
    }
    is SpecialPageDestination.Diff -> {
        clearOverlayStack()
        navController.navigate(
            SpecialDiffRoute(
                fromRevId = dest.fromRevId ?: 0L,
                toRevId = dest.toRevId ?: 0L,
                relative = dest.relative?.apiValue.orEmpty()
            )
        )
        true
    }
    is SpecialPageDestination.PermanentLink -> {
        clearOverlayStack()
        navController.navigate(
            SpecialPermalinkRoute(revId = dest.revId ?: 0L)
        )
        true
    }
    is SpecialPageDestination.WhatLinksHere -> {
        clearOverlayStack()
        navController.navigate(
            SpecialWhatLinksHereRoute(
                targetTitle = dest.targetTitle,
                namespaceId = dest.namespaceId ?: -1,
                hideLinks = dest.hideLinks,
                hideTransclusions = dest.hideTransclusions,
                hideRedirects = dest.hideRedirects,
                hideImages = dest.hideImages
            )
        )
        true
    }
    is SpecialPageDestination.PrefixIndex -> {
        clearOverlayStack()
        navController.navigate(
            SpecialPrefixIndexRoute(
                prefix = dest.prefix,
                namespaceId = dest.namespaceId,
                hideRedirects = dest.hideRedirects
            )
        )
        true
    }
    is SpecialPageDestination.AllPages -> {
        clearOverlayStack()
        navController.navigate(
            SpecialAllPagesRoute(
                from = dest.from,
                namespaceId = dest.namespaceId,
                hideRedirects = dest.hideRedirects
            )
        )
        true
    }
    is SpecialPageDestination.Log -> {
        clearOverlayStack()
        navController.navigate(
            SpecialLogRoute(
                logType = dest.logType,
                user = dest.user,
                targetPage = dest.targetPage
            )
        )
        true
    }
    is SpecialPageDestination.Categories -> {
        clearOverlayStack()
        navController.navigate(
            SpecialCategoriesRoute(from = dest.from)
        )
        true
    }
    SpecialPageDestination.Statistics -> {
        clearOverlayStack()
        navController.navigate(SpecialStatisticsRoute) { launchSingleTop = true }
        true
    }
    SpecialPageDestination.Version -> {
        clearOverlayStack()
        navController.navigate(SpecialVersionRoute) { launchSingleTop = true }
        true
    }

    // --- Batch 2: 6 Directed-Route Adaptations ---
    is SpecialPageDestination.MyPage,
    is SpecialPageDestination.MyTalk,
    SpecialPageDestination.MyContributions -> {
        val loginPrompt = evaluatePersonalSpecialDispatch(
            destination = dest,
            authState = authState,
            openArticle = openArticleDirect,
            openUserProfile = openUserProfileWithTab
        )
        if (loginPrompt != null) {
            onRequestDirectedAction(loginPrompt)
        }
        true
    }

    is SpecialPageDestination.PageHistory -> {
        onRequestDirectedAction(SpecialDirectedRequest.PageHistory(dest.targetTitle))
        true
    }

    is SpecialPageDestination.Redirect -> {
        onRequestDirectedAction(
            SpecialDirectedRequest.RedirectResolve(
                initialType = dest.targetType,
                initialValue = dest.targetValue
            )
        )
        true
    }

    is SpecialPageDestination.FilePath -> {
        onRequestDirectedAction(
            SpecialDirectedRequest.FilePathResolve(
                fileName = dest.fileName,
                widthPx = dest.widthPx
            )
        )
        true
    }

    // --- Batch 2: 5 Dedicated MD3E Native Special Pages ---
    SpecialPageDestination.SpecialPages -> {
        clearOverlayStack()
        navController.navigate(SpecialPagesRoute) { launchSingleTop = true }
        true
    }

    is SpecialPageDestination.ListFiles -> {
        clearOverlayStack()
        navController.navigate(
            SpecialListFilesRoute(
                initialUser = dest.initialUser,
                initialPrefix = dest.initialPrefix,
                preferNewest = dest.preferNewest
            )
        )
        true
    }

    is SpecialPageDestination.NewPages -> {
        clearOverlayStack()
        navController.navigate(
            SpecialNewPagesRoute(
                namespaceId = dest.namespaceId ?: -1,
                excludeRedirects = dest.excludeRedirects,
                creator = dest.creator
            )
        )
        true
    }

    is SpecialPageDestination.CategoryTree -> {
        clearOverlayStack()
        navController.navigate(
            SpecialCategoryTreeRoute(rootCategory = dest.rootCategory)
        )
        true
    }

    is SpecialPageDestination.QueryPage -> {
        clearOverlayStack()
        navController.navigate(
            SpecialQueryPageRoute(boardId = dest.boardId)
        )
        true
    }

    // --- Batch 3: 5 Advanced & Community MD3E Native Special Pages ---
    is SpecialPageDestination.RecentChangesLinked -> {
        clearOverlayStack()
        navController.navigate(
            SpecialRecentChangesLinkedRoute(
                targetTitle = dest.targetTitle,
                showLinkedTo = dest.showLinkedTo,
                namespaceId = dest.namespaceId ?: -1,
                days = dest.days,
                hideMinor = dest.hideMinor,
                hideBots = dest.hideBots
            )
        )
        true
    }

    is SpecialPageDestination.PageInfo -> {
        clearOverlayStack()
        navController.navigate(
            SpecialPageInfoRoute(targetTitle = dest.targetTitle)
        )
        true
    }

    is SpecialPageDestination.CiteThisPage -> {
        clearOverlayStack()
        navController.navigate(
            SpecialCiteThisPageRoute(
                targetTitle = dest.targetTitle,
                revId = dest.revId ?: 0L
            )
        )
        true
    }

    is SpecialPageDestination.TopUsers -> {
        clearOverlayStack()
        navController.navigate(
            SpecialTopUsersRoute(period = dest.period.id)
        ) { launchSingleTop = true }
        true
    }

    is SpecialPageDestination.ContributionScores -> {
        clearOverlayStack()
        navController.navigate(
            SpecialContributionScoresRoute(period = dest.period.id)
        ) { launchSingleTop = true }
        true
    }

    is SpecialPageDestination.WebFallback -> {
        onRequestWebFallback(dest)
        true
    }
}
}

internal fun resolveOriginTabLabel(dest: NavDestination): String = when {
    dest.hasRoute<ExploreRoute>() -> "图鉴"
    dest.hasRoute<LibraryRoute>() -> "历史"
    dest.hasRoute<SearchRoute>() -> "搜索"
    dest.hasRoute<MemberDirectoryRoute>() -> "维基成员"
    dest.hasRoute<RecentChangesRoute>() -> "最近更改"
    dest.hasRoute<SettingsRoute>() -> "设置"
    dest.hasRoute<TitlesAndAchievementsRoute>() -> "头衔及成就"
    dest.hasRoute<WatchlistRoute>() -> "监视列表"
    dest.hasRoute<NotificationsRoute>() -> "通知"
    dest.hasRoute<SpecialDiffRoute>() -> "修订差异"
    dest.hasRoute<SpecialPermalinkRoute>() -> "固定链接"
    dest.hasRoute<SpecialWhatLinksHereRoute>() -> "链入页面"
    dest.hasRoute<SpecialPrefixIndexRoute>() -> "前缀索引"
    dest.hasRoute<SpecialAllPagesRoute>() -> "所有页面"
    dest.hasRoute<SpecialLogRoute>() -> "全站日志"
    dest.hasRoute<SpecialCategoriesRoute>() -> "全站分类"
    dest.hasRoute<SpecialStatisticsRoute>() -> "站点统计"
    dest.hasRoute<SpecialVersionRoute>() -> "站点版本"
    dest.hasRoute<SpecialPagesRoute>() -> "特殊页面"
    dest.hasRoute<SpecialListFilesRoute>() -> "文件列表"
    dest.hasRoute<SpecialNewPagesRoute>() -> "最新页面"
    dest.hasRoute<SpecialCategoryTreeRoute>() -> "分类树"
    dest.hasRoute<SpecialQueryPageRoute>() -> "榜单维护"
    dest.hasRoute<SpecialRecentChangesLinkedRoute>() -> "链出更改"
    dest.hasRoute<SpecialPageInfoRoute>() -> "页面信息"
    dest.hasRoute<SpecialCiteThisPageRoute>() -> "引用此页面"
    dest.hasRoute<SpecialTopUsersRoute>() -> "用户排行榜"
    dest.hasRoute<SpecialContributionScoresRoute>() -> "贡献得分"
    dest.hasRoute<TemplateBrowserRoute>() -> "模板浏览器"
    dest.hasRoute<TemplateInspectorRoute>() -> "模板检查器"
    dest.hasRoute<UserProfileRoute>() -> "用户主页"
    else -> "首页"
}

internal fun trackNavDestinationAnalytics(dest: NavDestination) {
    when {
        dest.hasRoute<HomeRoute>() -> AnalyticsBridge.screen("Home")
        dest.hasRoute<ExploreRoute>() -> AnalyticsBridge.screen("Explore")
        dest.hasRoute<LibraryRoute>() -> AnalyticsBridge.screen("Library")
        dest.hasRoute<SearchRoute>() -> AnalyticsBridge.screen("Search")
        dest.hasRoute<MemberDirectoryRoute>() -> AnalyticsBridge.screen("MemberDirectory")
        dest.hasRoute<RecentChangesRoute>() -> AnalyticsBridge.screen("RecentChanges")
        dest.hasRoute<SettingsRoute>() -> AnalyticsBridge.screen("Settings")
        dest.hasRoute<TitlesAndAchievementsRoute>() -> AnalyticsBridge.screen("TitlesAndAchievements")
        dest.hasRoute<WatchlistRoute>() -> AnalyticsBridge.screen("Watchlist")
        dest.hasRoute<NotificationsRoute>() -> AnalyticsBridge.screen("Notifications")
        dest.hasRoute<SpecialDiffRoute>() -> AnalyticsBridge.screen("SpecialDiff")
        dest.hasRoute<SpecialPermalinkRoute>() -> AnalyticsBridge.screen("SpecialPermalink")
        dest.hasRoute<SpecialWhatLinksHereRoute>() -> AnalyticsBridge.screen("SpecialWhatLinksHere")
        dest.hasRoute<SpecialPrefixIndexRoute>() -> AnalyticsBridge.screen("SpecialPrefixIndex")
        dest.hasRoute<SpecialAllPagesRoute>() -> AnalyticsBridge.screen("SpecialAllPages")
        dest.hasRoute<SpecialLogRoute>() -> AnalyticsBridge.screen("SpecialLog")
        dest.hasRoute<SpecialCategoriesRoute>() -> AnalyticsBridge.screen("SpecialCategories")
        dest.hasRoute<SpecialStatisticsRoute>() -> AnalyticsBridge.screen("SpecialStatistics")
        dest.hasRoute<SpecialVersionRoute>() -> AnalyticsBridge.screen("SpecialVersion")
        dest.hasRoute<SpecialPagesRoute>() -> AnalyticsBridge.screen("SpecialPages")
        dest.hasRoute<SpecialListFilesRoute>() -> AnalyticsBridge.screen("SpecialListFiles")
        dest.hasRoute<SpecialNewPagesRoute>() -> AnalyticsBridge.screen("SpecialNewPages")
        dest.hasRoute<SpecialCategoryTreeRoute>() -> AnalyticsBridge.screen("SpecialCategoryTree")
        dest.hasRoute<SpecialQueryPageRoute>() -> AnalyticsBridge.screen("SpecialQueryPage")
        dest.hasRoute<SpecialRecentChangesLinkedRoute>() -> AnalyticsBridge.screen("SpecialRecentChangesLinked")
        dest.hasRoute<SpecialPageInfoRoute>() -> AnalyticsBridge.screen("SpecialPageInfo")
        dest.hasRoute<SpecialCiteThisPageRoute>() -> AnalyticsBridge.screen("SpecialCiteThisPage")
        dest.hasRoute<SpecialTopUsersRoute>() -> AnalyticsBridge.screen("SpecialTopUsers")
        dest.hasRoute<SpecialContributionScoresRoute>() -> AnalyticsBridge.screen("SpecialContributionScores")
        dest.hasRoute<TemplateBrowserRoute>() -> AnalyticsBridge.screen("TemplateBrowser")
        dest.hasRoute<TemplateInspectorRoute>() -> AnalyticsBridge.screen("TemplateInspector")
        dest.hasRoute<UserProfileRoute>() -> AnalyticsBridge.screen("UserProfile")
    }
}

@Composable
internal fun AppUpdateNoticeSheet(
    notice: AppUpdateNotice,
    context: Context,
    onDismissNotice: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = {
            if (!notice.force) {
                onDismissNotice()
            }
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 8.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primaryContainer
                ) {
                    Icon(
                        imageVector = Icons.Rounded.SystemUpdateAlt,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier
                            .padding(10.dp)
                            .size(20.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = notice.title.ifBlank { "发现新版本" },
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Black),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (notice.versionName.isNotBlank()) {
                        val localVer = BuildConfig.VERSION_NAME.substringBefore("-")
                        Text(
                            text = "v$localVer → v${notice.versionName.removePrefix("v").removePrefix("V")}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }

            if (notice.message.isNotBlank()) {
                Text(
                    text = notice.message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp, bottom = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (!notice.force) {
                    OutlinedButton(
                        onClick = onDismissNotice,
                        shape = CircleShape,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("稍后再说")
                    }
                }
                if (notice.downloadUrl.isNotBlank()) {
                    Button(
                        onClick = {
                            runCatching {
                                context.startActivity(
                                    Intent(Intent.ACTION_VIEW, Uri.parse(notice.downloadUrl))
                                )
                            }
                            if (!notice.force) {
                                onDismissNotice()
                            }
                        },
                        shape = CircleShape,
                        modifier = Modifier.weight(1.3f)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Download,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("前往下载")
                    }
                }
            }
        }
    }
}

@Composable
internal fun SpecialWebFallbackDialog(
    fallback: SpecialPageDestination.WebFallback,
    context: Context,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "前往网页版查看特殊页面",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold
            )
        },
        text = {
            Text(
                text = "「${fallback.title}」属于 MediaWiki 交互式系统页面，暂未内置原生视图，可在网页版中完整使用。",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        },
        confirmButton = {
            FilledTonalButton(
                onClick = {
                    onDismiss()
                    ExternalBrowserLauncher.openInExternalBrowser(context, fallback.webUrl)
                }
            ) {
                Text("前往网页版")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("取消")
            }
        }
    )
}
