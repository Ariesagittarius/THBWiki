package cc.thbwiki.reader.data.model

import androidx.compose.runtime.Immutable
import cc.thbwiki.reader.data.network.ThbWikiSiteConfig

/**
 * Live site-wide member & content statistics fetched from `action=query&meta=siteinfo&siprop=statistics`.
 */
@Immutable
data class WikiSiteUserStats(
    val totalUsers: Int = 0,
    val activeUsers: Int = 0,
    val adminCount: Int = 0,
    val totalArticles: Int = 0,
    val totalEdits: Int = 0
)

/**
 * Single THBWiki community member entry returned by `action=query&list=allusers`.
 */
@Immutable
data class WikiMemberItem(
    val userId: Int,
    val username: String,
    val editCount: Int = 0,
    val registrationIso: String? = null,
    val groups: List<String> = emptyList(),
    val recentActions: Int? = null
) {
    val avatarUrl: String
        get() = ThbWikiSiteConfig.avatarUrl(userId)

    val badges: List<WikiUserGroupBadge>
        get() = WikiUserGroupCatalog.resolveBadges(groups, WikiUserAccountKind.REGISTERED)

    val primaryBadge: WikiUserGroupBadge?
        get() = badges.firstOrNull()

    val isPrivilegedStaff: Boolean
        get() = badges.any { it.tier == UserGroupTier.ADMIN || it.tier == UserGroupTier.EDITOR }

    val isAdmin: Boolean
        get() = badges.any { it.tier == UserGroupTier.ADMIN }

    val isBot: Boolean
        get() = badges.any { it.tier == UserGroupTier.BOT }
}

/**
 * Cursor-paginated response from `action=query&list=allusers` (`aufrom` continuation token).
 */
@Immutable
data class WikiMemberDirectoryPage(
    val items: List<WikiMemberItem> = emptyList(),
    val nextContinueFrom: String? = null
)

/**
 * Group & activity filters backed by THBWiki's real MediaWiki user groups
 * (management group is `sysop|bureaucrat`, with no `patroller` group on THBWiki).
 */
@Immutable
enum class MemberDirectoryFilter(
    val label: String,
    val augroup: String? = null,
    val activeOnly: Boolean = false,
    val withEditsOnly: Boolean = false
) {
    ACTIVE(label = "活跃", activeOnly = true),
    ADMIN(label = "管理员", augroup = "sysop|bureaucrat"),
    WITH_EDITS(label = "有编辑", withEditsOnly = true),
    BOT(label = "机器人", augroup = "bot"),
    ALL(label = "全部")
}
