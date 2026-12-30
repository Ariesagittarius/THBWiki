package cc.thbwiki.reader.data.special

import androidx.compose.runtime.Immutable
import cc.thbwiki.reader.data.model.UserGroupTier

/**
 * Single THBWiki user group row for `特殊:统计` (`siprop=usergroups&sinumberingroup=1`).
 */
@Immutable
data class SiteUserGroupStat(
    val key: String,
    val localizedName: String,
    val memberCount: Int? = null,
    val rightsCount: Int = 0,
    val tier: UserGroupTier = UserGroupTier.MEMBER,
    val sampleRights: List<String> = emptyList(),
    val isImplicit: Boolean = false
)

/**
 * Full site statistics snapshot for `特殊:统计` (`siprop=statistics|usergroups`).
 */
@Immutable
data class SiteStatisticsData(
    val pages: Int = 0,
    val articles: Int = 0,
    val edits: Int = 0,
    val images: Int = 0,
    val users: Int = 0,
    val activeUsers: Int = 0,
    val admins: Int = 0,
    val jobs: Int = 0,
    val articleWords: Long? = null,
    val userGroups: List<SiteUserGroupStat> = emptyList(),
    val fetchedAtMs: Long = 0L
) {
    val editsPerPage: Double
        get() = if (pages > 0) edits.toDouble() / pages.toDouble() else 0.0

    val articleShareRatio: Float
        get() = if (pages > 0) (articles.toFloat() / pages.toFloat()).coerceIn(0f, 1f) else 0f
}

/**
 * Installed MediaWiki skin metadata (`siprop=skins`).
 */
@Immutable
data class SiteSkinInfo(
    val code: String,
    val name: String,
    val isDefault: Boolean = false,
    val isUnusable: Boolean = false
)

/**
 * Installed MediaWiki extension entry (`siprop=extensions`), enriched with localized Chinese
 * description from `meta=allmessages` when available.
 */
@Immutable
data class SiteExtensionInfo(
    val name: String,
    val typeKey: String,
    val typeLabel: String,
    val version: String = "",
    val author: String = "",
    val description: String = "",
    val descriptionMsg: String = "",
    val url: String = "",
    val licenseName: String = "",
    val vcsVersion: String = "",
    val vcsDateIso: String = ""
)

/**
 * Installed Composer PHP library entry (`siprop=libraries`).
 */
@Immutable
data class SiteLibraryInfo(
    val name: String,
    val version: String
)

/**
 * Full technical archive for `特殊:版本` (`siprop=general|extensions|skins|libraries`).
 */
@Immutable
data class SiteVersionData(
    val siteName: String = "THBWiki",
    val mainPage: String = "首页",
    val serverUrl: String = "",
    val wikiId: String = "",
    val generator: String = "",
    val gitBranch: String = "",
    val gitHash: String = "",
    val phpVersion: String = "",
    val phpSapi: String = "",
    val dbType: String = "",
    val dbVersion: String = "",
    val language: String = "zh",
    val timezone: String = "Asia/Shanghai",
    val maxUploadBytes: Long = 0L,
    val maxArticleBytes: Long = 0L,
    val categoryCollation: String = "",
    val skins: List<SiteSkinInfo> = emptyList(),
    val extensions: List<SiteExtensionInfo> = emptyList(),
    val libraries: List<SiteLibraryInfo> = emptyList(),
    val fetchedAtMs: Long = 0L
) {
    val shortGitHash: String
        get() = gitHash.trim().take(7)

    val hasLuaScribunto: Boolean
        get() = extensions.any { it.name.equals("Scribunto", ignoreCase = true) }

    val semanticMediaWikiVersion: String?
        get() = extensions.firstOrNull { it.name.equals("SemanticMediaWiki", ignoreCase = true) }
            ?.version?.takeIf { it.isNotBlank() }
}
