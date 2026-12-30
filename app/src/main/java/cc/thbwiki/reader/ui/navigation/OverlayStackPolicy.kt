package cc.thbwiki.reader.ui.navigation

import cc.thbwiki.reader.data.model.WikiTargetRef

internal enum class PeerNavAction {
    NO_OP,
    POP_TO_PREVIOUS,
    PUSH_NEW
}

/**
 * Pure stack decision for switching between namespace peers (e.g. 词条 ↔ 讨论, 文件 ↔ 文件讨论).
 *
 * - Never overwrites the current article slot in-place (which would lose the original page on Back).
 * - If the target peer is already immediately beneath the current top entry, pops back to it so
 *   repeatedly toggling 词条 ↔ 讨论 never creates back-stack ping-pong.
 * - Otherwise pushes the peer onto the overlay stack so pressing Back returns to the source page.
 */
internal fun resolvePeerNavigationAction(
    topArticleCleanTitle: String?,
    previousArticleCleanTitle: String?,
    targetCleanTitle: String
): PeerNavAction {
    val cleanTarget = targetCleanTitle.trim()
    if (cleanTarget.isBlank()) return PeerNavAction.NO_OP
    if (topArticleCleanTitle != null && WikiTargetRef.isSamePageTitle(topArticleCleanTitle, cleanTarget)) {
        return PeerNavAction.NO_OP
    }
    if (previousArticleCleanTitle != null && WikiTargetRef.isSamePageTitle(previousArticleCleanTitle, cleanTarget)) {
        return PeerNavAction.POP_TO_PREVIOUS
    }
    return PeerNavAction.PUSH_NEW
}

/**
 * Returns true when this [SpecialPageDestination] can be pushed directly onto `articleStack`
 * so opening it from an article (or from another overlay screen) preserves the full reader
 * back stack and returns cleanly to the originating page on Back.
 */
internal fun SpecialPageDestination.supportsOverlayStack(): Boolean = when (this) {
    SpecialPageDestination.RecentChanges,
    SpecialPageDestination.Watchlist,
    SpecialPageDestination.Notifications,
    SpecialPageDestination.MemberDirectory,
    is SpecialPageDestination.Diff,
    is SpecialPageDestination.PermanentLink,
    is SpecialPageDestination.WhatLinksHere,
    is SpecialPageDestination.PrefixIndex,
    is SpecialPageDestination.AllPages,
    is SpecialPageDestination.Log,
    is SpecialPageDestination.Categories,
    SpecialPageDestination.Statistics,
    SpecialPageDestination.Version,
    SpecialPageDestination.SpecialPages,
    is SpecialPageDestination.ListFiles,
    is SpecialPageDestination.NewPages,
    is SpecialPageDestination.CategoryTree,
    is SpecialPageDestination.QueryPage,
    is SpecialPageDestination.RecentChangesLinked,
    is SpecialPageDestination.PageInfo,
    is SpecialPageDestination.CiteThisPage,
    is SpecialPageDestination.TopUsers,
    is SpecialPageDestination.ContributionScores -> true

    SpecialPageDestination.NativeArticlePassThrough,
    SpecialPageDestination.Settings,
    is SpecialPageDestination.Search,
    is SpecialPageDestination.UserContributions,
    is SpecialPageDestination.MyPage,
    is SpecialPageDestination.MyTalk,
    SpecialPageDestination.MyContributions,
    is SpecialPageDestination.PageHistory,
    is SpecialPageDestination.Redirect,
    is SpecialPageDestination.FilePath,
    is SpecialPageDestination.WebFallback -> false
}

internal fun SpecialPageDestination.overlayBreadcrumbLabel(): String = when (this) {
    SpecialPageDestination.RecentChanges -> "最近更改"
    SpecialPageDestination.Watchlist -> "监视列表"
    SpecialPageDestination.Notifications -> "通知"
    SpecialPageDestination.MemberDirectory -> "维基成员"
    is SpecialPageDestination.Diff -> "版本差异"
    is SpecialPageDestination.PermanentLink -> "固定链接"
    is SpecialPageDestination.WhatLinksHere -> "链入页面"
    is SpecialPageDestination.PrefixIndex -> "前缀索引"
    is SpecialPageDestination.AllPages -> "所有页面"
    is SpecialPageDestination.Log -> "日志"
    is SpecialPageDestination.Categories -> "所有分类"
    SpecialPageDestination.Statistics -> "统计"
    SpecialPageDestination.Version -> "版本"
    SpecialPageDestination.SpecialPages -> "特殊页面"
    is SpecialPageDestination.ListFiles -> "文件列表"
    is SpecialPageDestination.NewPages -> "最新页面"
    is SpecialPageDestination.CategoryTree -> "分类树"
    is SpecialPageDestination.QueryPage -> "榜单"
    is SpecialPageDestination.RecentChangesLinked -> "链出更改"
    is SpecialPageDestination.PageInfo -> "页面信息"
    is SpecialPageDestination.CiteThisPage -> "引用此页面"
    is SpecialPageDestination.TopUsers -> "贡献榜"
    is SpecialPageDestination.ContributionScores -> "活跃榜"
    else -> "特殊页面"
}

internal fun SpecialPageDestination.analyticsScreenName(): String = when (this) {
    SpecialPageDestination.RecentChanges -> "RecentChanges"
    SpecialPageDestination.Watchlist -> "Watchlist"
    SpecialPageDestination.Notifications -> "Notifications"
    SpecialPageDestination.MemberDirectory -> "MemberDirectory"
    is SpecialPageDestination.Diff -> "SpecialDiff"
    is SpecialPageDestination.PermanentLink -> "SpecialPermalink"
    is SpecialPageDestination.WhatLinksHere -> "SpecialWhatLinksHere"
    is SpecialPageDestination.PrefixIndex -> "SpecialPrefixIndex"
    is SpecialPageDestination.AllPages -> "SpecialAllPages"
    is SpecialPageDestination.Log -> "SpecialLog"
    is SpecialPageDestination.Categories -> "SpecialCategories"
    SpecialPageDestination.Statistics -> "SpecialStatistics"
    SpecialPageDestination.Version -> "SpecialVersion"
    SpecialPageDestination.SpecialPages -> "SpecialPages"
    is SpecialPageDestination.ListFiles -> "SpecialListFiles"
    is SpecialPageDestination.NewPages -> "SpecialNewPages"
    is SpecialPageDestination.CategoryTree -> "SpecialCategoryTree"
    is SpecialPageDestination.QueryPage -> "SpecialQueryPage"
    is SpecialPageDestination.RecentChangesLinked -> "SpecialRecentChangesLinked"
    is SpecialPageDestination.PageInfo -> "SpecialPageInfo"
    is SpecialPageDestination.CiteThisPage -> "SpecialCiteThisPage"
    is SpecialPageDestination.TopUsers -> "SpecialTopUsers"
    is SpecialPageDestination.ContributionScores -> "SpecialContributionScores"
    else -> "SpecialPage"
}
