package cc.thbwiki.reader.ui.navigation

import cc.thbwiki.reader.data.model.WikiQueryParams
import cc.thbwiki.reader.data.model.WikiTargetRef
import cc.thbwiki.reader.data.model.WikiUserIdentity
import cc.thbwiki.reader.data.network.ThbWikiSiteConfig
import cc.thbwiki.reader.data.special.ContributionScoresPeriod
import cc.thbwiki.reader.data.special.DiffRelativeMode
import cc.thbwiki.reader.data.special.QueryPageRegistry
import cc.thbwiki.reader.data.special.SpecialRedirectResolver
import cc.thbwiki.reader.data.special.SpecialRedirectType
import cc.thbwiki.reader.data.special.ThbSpecialNamespaces
import cc.thbwiki.reader.data.special.TopUsersPeriod
import cc.thbwiki.reader.data.special.WikiLogTypeFilter
import cc.thbwiki.reader.data.special.normalizeCategoryName
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.Locale

/**
 * Unified, single-source-of-truth destination model for MediaWiki `特殊:` / `Special:` pages.
 *
 * MediaWiki's virtual `ns=-1` namespace cannot be fetched via `action=parse` (it always fails
 * with `pagecannotexist: Namespace doesn't allow actual pages`). Every internal wiki link and
 * navigation entry point should consult [SpecialPageRouter.resolve] before pushing an article.
 */
sealed interface SpecialPageDestination {
    data object RecentChanges : SpecialPageDestination
    data object Watchlist : SpecialPageDestination
    data object Notifications : SpecialPageDestination
    data object MemberDirectory : SpecialPageDestination
    data object Settings : SpecialPageDestination
    data class Search(
        val initialQuery: String = "",
        val preferSmw: Boolean = false
    ) : SpecialPageDestination
    data class UserContributions(val username: String) : SpecialPageDestination

    // --- 9 Native Special Pages ---
    data class Diff(
        val fromRevId: Long? = null,
        val toRevId: Long? = null,
        val relative: DiffRelativeMode? = null
    ) : SpecialPageDestination

    data class PermanentLink(
        val revId: Long? = null
    ) : SpecialPageDestination

    data class WhatLinksHere(
        val targetTitle: String = "",
        val namespaceId: Int? = null,
        val hideLinks: Boolean = false,
        val hideTransclusions: Boolean = false,
        val hideRedirects: Boolean = false,
        val hideImages: Boolean = false
    ) : SpecialPageDestination

    data class PrefixIndex(
        val prefix: String = "",
        val namespaceId: Int = 0,
        val hideRedirects: Boolean = false
    ) : SpecialPageDestination

    data class AllPages(
        val from: String = "",
        val namespaceId: Int = 0,
        val hideRedirects: Boolean = false
    ) : SpecialPageDestination

    data class Log(
        val logType: String = "",
        val user: String = "",
        val targetPage: String = ""
    ) : SpecialPageDestination

    data class Categories(
        val from: String = ""
    ) : SpecialPageDestination

    data object Statistics : SpecialPageDestination

    data object Version : SpecialPageDestination

    // --- Batch 2: 6 Directed-Route Adaptations (reuse existing native screens/sheets) ---
    data class MyPage(val subpage: String = "") : SpecialPageDestination

    data class MyTalk(val subpage: String = "") : SpecialPageDestination

    data object MyContributions : SpecialPageDestination

    data class PageHistory(val targetTitle: String = "") : SpecialPageDestination

    data class Redirect(
        val targetType: SpecialRedirectType? = null,
        val targetValue: String = ""
    ) : SpecialPageDestination

    data class FilePath(
        val fileName: String = "",
        val widthPx: Int? = null
    ) : SpecialPageDestination

    // --- Batch 2: 5 Dedicated MD3E Native Special Pages ---
    data object SpecialPages : SpecialPageDestination

    data class ListFiles(
        val initialUser: String = "",
        val initialPrefix: String = "",
        val preferNewest: Boolean = true
    ) : SpecialPageDestination

    data class NewPages(
        val namespaceId: Int? = null,
        val excludeRedirects: Boolean = true,
        val creator: String = ""
    ) : SpecialPageDestination

    data class CategoryTree(
        val rootCategory: String = ""
    ) : SpecialPageDestination

    data class QueryPage(
        val boardId: String
    ) : SpecialPageDestination

    // --- Batch 3: 5 Advanced & Community MD3E Native Special Pages ---
    data class RecentChangesLinked(
        val targetTitle: String = "",
        val showLinkedTo: Boolean = false,
        val namespaceId: Int? = null,
        val days: Int = 7,
        val hideMinor: Boolean = false,
        val hideBots: Boolean = true
    ) : SpecialPageDestination

    data class PageInfo(
        val targetTitle: String = ""
    ) : SpecialPageDestination

    data class CiteThisPage(
        val targetTitle: String = "",
        val revId: Long? = null
    ) : SpecialPageDestination

    data class TopUsers(
        val period: TopUsersPeriod = TopUsersPeriod.ALL_TIME
    ) : SpecialPageDestination

    data class ContributionScores(
        val period: ContributionScoresPeriod = ContributionScoresPeriod.DAYS_7
    ) : SpecialPageDestination

    /**
     * Special pages already handled natively inside `WikiRepository.loadArticle`
     * (e.g. `特殊:随机页面`, `特殊:分类内随机/<分类>`).
     */
    data object NativeArticlePassThrough : SpecialPageDestination

    /**
     * Interactive or long-tail MediaWiki system pages (e.g. `特殊:上传文件`) that should
     * gracefully hand off to the web browser.
     */
    data class WebFallback(
        val title: String,
        val webUrl: String
    ) : SpecialPageDestination
}

object SpecialPageRouter {

    private val RANDOM_BASE_NAMES = setOf(
        "随机",
        "随机页面",
        "分类内随机",
        "分类内随机页面",
        "random",
        "randompage",
        "randomincategory"
    )

    private val RECENT_CHANGES_NAMES = setOf(
        "最近更改",
        "最近更新",
        "recentchanges"
    )

    private val WATCHLIST_NAMES = setOf(
        "监视列表",
        "编辑监视列表",
        "watchlist",
        "editwatchlist"
    )

    private val NOTIFICATIONS_NAMES = setOf(
        "通知",
        "notifications"
    )

    private val MEMBER_DIRECTORY_NAMES = setOf(
        "用户列表",
        "活跃用户",
        "listusers",
        "activeusers"
    )

    private val SETTINGS_NAMES = setOf(
        "参数设置",
        "系统设置",
        "preferences"
    )

    private val SMW_ASK_NAMES = setOf(
        "询问",
        "语义搜索",
        "浏览",
        "ask",
        "browse",
        "searchbyproperty"
    )

    private val FULLTEXT_SEARCH_NAMES = setOf(
        "搜索",
        "search"
    )

    private val CONTRIBUTIONS_NAMES = setOf(
        "用户贡献",
        "贡献",
        "contributions",
        "contribs"
    )

    // Verified against live THBWiki `meta=siteinfo&siprop=specialpagealiases`
    private val DIFF_NAMES = setOf(
        "差异",
        "差異",
        "编辑差异",
        "diff"
    )

    private val PERMALINK_NAMES = setOf(
        "固定链接",
        "永久链接",
        "固定連結",
        "永久連結",
        "permanentlink",
        "permalink"
    )

    private val WHAT_LINKS_HERE_NAMES = setOf(
        "链入页面",
        "鏈入頁面",
        "連入頁面",
        "whatlinkshere"
    )

    private val PREFIX_INDEX_NAMES = setOf(
        "前缀索引",
        "前綴索引",
        "字首索引",
        "prefixindex"
    )

    private val ALL_PAGES_NAMES = setOf(
        "所有页面",
        "所有頁面",
        "allpages"
    )

    private val LOG_NAMES = setOf(
        "日志",
        "日誌",
        "log",
        "logs"
    )

    private val CATEGORIES_NAMES = setOf(
        "分类",
        "分類",
        "页面分类",
        "頁面分類",
        "categories"
    )

    private val STATISTICS_NAMES = setOf(
        "统计",
        "统计信息",
        "統計",
        "統計資訊",
        "statistics",
        "stats"
    )

    private val VERSION_NAMES = setOf(
        "版本",
        "版本信息",
        "version"
    )

    // --- Batch 2 Directed-Route Aliases (verified against live thwiki.cc specialpagealiases) ---
    private val MY_PAGE_NAMES = setOf(
        "我的用户页",
        "我的用戶頁",
        "我的使用者頁面",
        "mypage"
    )

    private val MY_TALK_NAMES = setOf(
        "我的讨论页",
        "我的討論頁",
        "我的对话页",
        "我的對話頁",
        "mytalk"
    )

    private val MY_CONTRIBUTIONS_NAMES = setOf(
        "我的贡献",
        "我的貢獻",
        "mycontributions",
        "mycontribs"
    )

    private val PAGE_HISTORY_NAMES = setOf(
        "页面历史",
        "頁面歷史",
        "历史",
        "歷史",
        "pagehistory",
        "history"
    )

    private val REDIRECT_NAMES = setOf(
        "重定向",
        "重新導向",
        "redirect"
    )

    private val FILE_PATH_NAMES = setOf(
        "文件路径",
        "文件路徑",
        "檔案路徑",
        "档案路径",
        "filepath"
    )

    // --- Batch 2 Dedicated Native Special Page Aliases ---
    private val SPECIAL_PAGES_NAMES = setOf(
        "特殊页面",
        "特殊頁面",
        "specialpages"
    )

    private val LIST_FILES_NAMES = setOf(
        "文件列表",
        "檔案列表",
        "档案列表",
        "图像列表",
        "圖像列表",
        "listfiles",
        "filelist",
        "imagelist"
    )

    private val NEW_FILES_NAMES = setOf(
        "新建文件",
        "新建檔案",
        "新建图像",
        "新建圖像",
        "最新文件",
        "最新檔案",
        "newfiles",
        "newimages"
    )

    private val NEW_PAGES_NAMES = setOf(
        "最新页面",
        "最新頁面",
        "新建页面",
        "新建頁面",
        "newpages"
    )

    private val CATEGORY_TREE_NAMES = setOf(
        "分类树",
        "分類樹",
        "categorytree"
    )

    // --- Batch 3 Advanced & Community Special Page Aliases (verified against live thwiki.cc) ---
    private val RECENT_CHANGES_LINKED_NAMES = setOf(
        "链出更改",
        "鏈出更改",
        "連出更改",
        "最近链出更改",
        "相关更改",
        "相關更改",
        "recentchangeslinked",
        "relatedchanges"
    )

    private val PAGE_INFO_NAMES = setOf(
        "页面信息",
        "頁面資訊",
        "頁面信息",
        "pageinfo",
        "info"
    )

    private val CITE_THIS_PAGE_NAMES = setOf(
        "引用此页面",
        "引用此頁面",
        "引用",
        "citethispage",
        "cite"
    )

    private val TOP_USERS_NAMES = setOf(
        "用户排行榜",
        "使用者排行榜",
        "用戶排行榜",
        "topusers"
    )

    private val TOP_USERS_RECENT_NAMES = setOf(
        "新近用户排行榜",
        "新近使用者排行榜",
        "新近用戶排行榜",
        "topusersrecent"
    )

    private val CONTRIBUTION_SCORES_NAMES = setOf(
        "贡献得分",
        "貢獻得分",
        "贡献分数",
        "貢獻分數",
        "contributionscores"
    )

    private data class ParsedSpecialInput(
        val cleanTitle: String,
        val baseName: String,
        val subpage: String,
        val rawQueryParams: Map<String, String>,
        val fragment: String?
    ) {
        fun queryParam(vararg keys: String): String {
            for (k in keys) {
                rawQueryParams[k.lowercase(Locale.ROOT)]?.trim()?.takeIf { it.isNotEmpty() }?.let { return it }
            }
            return ""
        }

        fun queryFlag(key: String): Boolean {
            val v = rawQueryParams[key.lowercase(Locale.ROOT)]?.trim()?.lowercase(Locale.ROOT) ?: return false
            return v == "1" || v == "true" || v == "yes"
        }
    }

    /**
     * Resolves a wiki link or page title into a [SpecialPageDestination] if it belongs to
     * MediaWiki's `特殊:` / `Special:` namespace, or returns `null` for ordinary wiki pages.
     *
     * Preserves all raw query parameters (including `diff`, `oldid`, `target`, `page`, `prefix`,
     * `from`, `type`, `user`, `namespace`) without stripping MediaWiki control keys.
     */
    fun resolve(rawTitle: String): SpecialPageDestination? {
        val parsed = parseSpecialInput(rawTitle) ?: return null
        val normalizedBase = parsed.baseName.lowercase(Locale.ROOT)

        return when {
            normalizedBase in RANDOM_BASE_NAMES -> SpecialPageDestination.NativeArticlePassThrough

            normalizedBase in RECENT_CHANGES_NAMES -> SpecialPageDestination.RecentChanges

            normalizedBase in WATCHLIST_NAMES -> SpecialPageDestination.Watchlist

            normalizedBase in NOTIFICATIONS_NAMES -> SpecialPageDestination.Notifications

            normalizedBase in MEMBER_DIRECTORY_NAMES -> SpecialPageDestination.MemberDirectory

            normalizedBase in SETTINGS_NAMES -> SpecialPageDestination.Settings

            normalizedBase in SMW_ASK_NAMES -> SpecialPageDestination.Search(
                initialQuery = parsed.subpage,
                preferSmw = true
            )

            normalizedBase in FULLTEXT_SEARCH_NAMES -> SpecialPageDestination.Search(
                initialQuery = parsed.subpage.ifBlank { parsed.queryParam("search") },
                preferSmw = false
            )

            normalizedBase in CONTRIBUTIONS_NAMES -> {
                val candidateUser = parsed.subpage
                    .ifBlank { parsed.queryParam("target") }
                    .trim('/')
                if (candidateUser.isNotBlank()) {
                    SpecialPageDestination.UserContributions(
                        username = WikiUserIdentity.normalizeUsername(candidateUser)
                    )
                } else {
                    SpecialPageDestination.WebFallback(
                        title = parsed.cleanTitle,
                        webUrl = buildSpecialWebUrl(parsed.cleanTitle, parsed.toTargetRef())
                    )
                }
            }

            normalizedBase in DIFF_NAMES -> resolveDiffDestination(parsed)

            normalizedBase in PERMALINK_NAMES -> resolvePermalinkDestination(parsed)

            normalizedBase in WHAT_LINKS_HERE_NAMES -> resolveWhatLinksHereDestination(parsed)

            normalizedBase in PREFIX_INDEX_NAMES -> resolvePrefixIndexDestination(parsed)

            normalizedBase in ALL_PAGES_NAMES -> resolveAllPagesDestination(parsed)

            normalizedBase in LOG_NAMES -> resolveLogDestination(parsed)

            normalizedBase in CATEGORIES_NAMES -> SpecialPageDestination.Categories(
                from = parsed.subpage
                    .ifBlank { parsed.queryParam("from", "offset") }
                    .replace('_', ' ')
                    .trim()
            )

            normalizedBase in STATISTICS_NAMES -> SpecialPageDestination.Statistics

            normalizedBase in VERSION_NAMES -> SpecialPageDestination.Version

            // Batch 2: 6 Directed-Route Adaptations
            normalizedBase in MY_PAGE_NAMES -> SpecialPageDestination.MyPage(
                subpage = parsed.subpage.trim('/').replace('_', ' ').trim()
            )

            normalizedBase in MY_TALK_NAMES -> SpecialPageDestination.MyTalk(
                subpage = parsed.subpage.trim('/').replace('_', ' ').trim()
            )

            normalizedBase in MY_CONTRIBUTIONS_NAMES -> SpecialPageDestination.MyContributions

            normalizedBase in PAGE_HISTORY_NAMES -> SpecialPageDestination.PageHistory(
                targetTitle = parsed.subpage
                    .ifBlank { parsed.queryParam("page", "target") }
                    .replace('_', ' ')
                    .trim()
            )

            normalizedBase in REDIRECT_NAMES -> resolveRedirectDestination(parsed)

            normalizedBase in FILE_PATH_NAMES -> resolveFilePathDestination(parsed)

            // Batch 2: 5 Dedicated MD3E Native Special Pages
            normalizedBase in SPECIAL_PAGES_NAMES -> SpecialPageDestination.SpecialPages

            normalizedBase in LIST_FILES_NAMES -> resolveListFilesDestination(parsed, forceNewest = false)

            normalizedBase in NEW_FILES_NAMES -> resolveListFilesDestination(parsed, forceNewest = true)

            normalizedBase in NEW_PAGES_NAMES -> resolveNewPagesDestination(parsed)

            normalizedBase in CATEGORY_TREE_NAMES -> SpecialPageDestination.CategoryTree(
                rootCategory = normalizeCategoryName(
                    parsed.subpage.ifBlank { parsed.queryParam("target", "category", "root") }
                )
            )

            QueryPageRegistry.findBySpecialAlias(normalizedBase) != null -> {
                val descriptor = QueryPageRegistry.findBySpecialAlias(normalizedBase)!!
                SpecialPageDestination.QueryPage(boardId = descriptor.id)
            }

            // Batch 3: 5 Advanced & Community MD3E Native Special Pages
            normalizedBase in RECENT_CHANGES_LINKED_NAMES -> resolveRecentChangesLinkedDestination(parsed)

            normalizedBase in PAGE_INFO_NAMES -> SpecialPageDestination.PageInfo(
                targetTitle = parsed.subpage
                    .ifBlank { parsed.queryParam("target", "page") }
                    .replace('_', ' ')
                    .trim()
            )

            normalizedBase in CITE_THIS_PAGE_NAMES -> resolveCiteThisPageDestination(parsed)

            normalizedBase in TOP_USERS_NAMES -> SpecialPageDestination.TopUsers(
                period = TopUsersPeriod.fromToken(parsed.queryParam("period"))
            )

            normalizedBase in TOP_USERS_RECENT_NAMES -> {
                val rawPeriod = parsed.queryParam("period")
                val resolvedPeriod = if (rawPeriod.isBlank()) {
                    TopUsersPeriod.WEEKLY
                } else {
                    TopUsersPeriod.fromToken(rawPeriod)
                }
                SpecialPageDestination.TopUsers(period = resolvedPeriod)
            }

            normalizedBase in CONTRIBUTION_SCORES_NAMES -> resolveContributionScoresDestination(parsed)

            else -> SpecialPageDestination.WebFallback(
                title = parsed.cleanTitle,
                webUrl = buildSpecialWebUrl(parsed.cleanTitle, parsed.toTargetRef())
            )
        }
    }

    private fun resolveDiffDestination(parsed: ParsedSpecialInput): SpecialPageDestination.Diff {
        val segments = parsed.subpage
            .split('/')
            .map { it.trim() }
            .filter { it.isNotEmpty() }

        if (segments.size >= 2) {
            val s0 = segments[0]
            val s1 = segments[1]
            val n0 = s0.toLongOrNull()?.takeIf { it > 0L }
            val n1 = s1.toLongOrNull()?.takeIf { it > 0L }
            val r0 = DiffRelativeMode.fromToken(s0)
            val r1 = DiffRelativeMode.fromToken(s1)
            return when {
                n0 != null && n1 != null -> SpecialPageDestination.Diff(fromRevId = n0, toRevId = n1)
                n0 != null && r1 != null -> SpecialPageDestination.Diff(fromRevId = n0, relative = r1)
                r0 != null && n1 != null -> SpecialPageDestination.Diff(fromRevId = n1, relative = r0)
                n0 != null -> SpecialPageDestination.Diff(fromRevId = n0, relative = DiffRelativeMode.PREV)
                n1 != null -> SpecialPageDestination.Diff(fromRevId = n1, relative = DiffRelativeMode.PREV)
                else -> SpecialPageDestination.Diff()
            }
        }
        if (segments.size == 1) {
            val single = segments[0].toLongOrNull()?.takeIf { it > 0L }
            if (single != null) {
                return SpecialPageDestination.Diff(fromRevId = single, relative = DiffRelativeMode.PREV)
            }
        }

        val oldIdParam = parsed.queryParam("oldid", "fromrev", "from").toLongOrNull()?.takeIf { it > 0L }
        val diffRaw = parsed.queryParam("diff", "torev", "to")
        val diffNum = diffRaw.toLongOrNull()?.takeIf { it > 0L }
        val diffRel = DiffRelativeMode.fromToken(diffRaw)
            ?: DiffRelativeMode.fromToken(parsed.queryParam("torelative", "relative"))

        return when {
            oldIdParam != null && diffNum != null ->
                SpecialPageDestination.Diff(fromRevId = oldIdParam, toRevId = diffNum)
            oldIdParam != null && diffRel != null ->
                SpecialPageDestination.Diff(fromRevId = oldIdParam, relative = diffRel)
            diffNum != null ->
                SpecialPageDestination.Diff(fromRevId = diffNum, relative = DiffRelativeMode.PREV)
            oldIdParam != null ->
                SpecialPageDestination.Diff(fromRevId = oldIdParam, relative = DiffRelativeMode.PREV)
            else -> SpecialPageDestination.Diff()
        }
    }

    private fun resolvePermalinkDestination(parsed: ParsedSpecialInput): SpecialPageDestination.PermanentLink {
        val fromSubpage = parsed.subpage.substringBefore('/').trim().toLongOrNull()?.takeIf { it > 0L }
        val fromQuery = parsed.queryParam("oldid", "revid", "target", "id").toLongOrNull()?.takeIf { it > 0L }
        return SpecialPageDestination.PermanentLink(revId = fromSubpage ?: fromQuery)
    }

    private fun resolveWhatLinksHereDestination(parsed: ParsedSpecialInput): SpecialPageDestination.WhatLinksHere {
        val target = parsed.subpage
            .ifBlank { parsed.queryParam("target", "page") }
            .replace('_', ' ')
            .trim()
        val ns = ThbSpecialNamespaces.parseNamespaceParam(parsed.queryParam("namespace", "ns"))
        return SpecialPageDestination.WhatLinksHere(
            targetTitle = target,
            namespaceId = ns,
            hideLinks = parsed.queryFlag("hidelinks"),
            hideTransclusions = parsed.queryFlag("hidetrans"),
            hideRedirects = parsed.queryFlag("hideredirs"),
            hideImages = parsed.queryFlag("hideimages")
        )
    }

    private fun resolvePrefixIndexDestination(parsed: ParsedSpecialInput): SpecialPageDestination.PrefixIndex {
        val rawPrefix = parsed.subpage
            .ifBlank { parsed.queryParam("prefix", "from") }
            .replace('_', ' ')
            .trim()
        val explicitNs = ThbSpecialNamespaces.parseNamespaceParam(parsed.queryParam("namespace", "ns"))
        val (nsId, effectivePrefix) = if (explicitNs != null) {
            explicitNs to rawPrefix
        } else {
            val split = ThbSpecialNamespaces.splitPrefixedTitle(rawPrefix)
            if (split != null) split else 0 to rawPrefix
        }
        return SpecialPageDestination.PrefixIndex(
            prefix = effectivePrefix,
            namespaceId = nsId,
            hideRedirects = parsed.queryFlag("hideredirects")
        )
    }

    private fun resolveAllPagesDestination(parsed: ParsedSpecialInput): SpecialPageDestination.AllPages {
        val rawFrom = parsed.subpage
            .ifBlank { parsed.queryParam("from", "apfrom") }
            .replace('_', ' ')
            .trim()
        val explicitNs = ThbSpecialNamespaces.parseNamespaceParam(parsed.queryParam("namespace", "ns"))
        val (nsId, effectiveFrom) = if (explicitNs != null) {
            explicitNs to rawFrom
        } else {
            val split = ThbSpecialNamespaces.splitPrefixedTitle(rawFrom)
            if (split != null) split else 0 to rawFrom
        }
        return SpecialPageDestination.AllPages(
            from = effectiveFrom,
            namespaceId = nsId,
            hideRedirects = parsed.queryFlag("hideredirects")
        )
    }

    private fun resolveLogDestination(parsed: ParsedSpecialInput): SpecialPageDestination.Log {
        val sub = parsed.subpage.substringBefore('/').trim()
        val queryType = parsed.queryParam("type", "subtype")
        val normalizedSub = WikiLogTypeFilter.normalizeType(sub)
        val effectiveType = when {
            queryType.isNotBlank() -> WikiLogTypeFilter.normalizeType(queryType)
            normalizedSub in WikiLogTypeFilter.ALL_KNOWN_API_TYPES -> normalizedSub
            sub.isNotBlank() && sub.all { it.isLetterOrDigit() || it == '_' || it == '-' } -> normalizedSub
            else -> ""
        }
        val queryUser = parsed.queryParam("user")
        val effectiveUser = when {
            queryUser.isNotBlank() -> WikiUserIdentity.normalizeUsername(queryUser)
            effectiveType.isBlank() && sub.isNotBlank() -> WikiUserIdentity.normalizeUsername(sub)
            else -> ""
        }
        val targetPage = parsed.queryParam("page", "target").replace('_', ' ').trim()
        return SpecialPageDestination.Log(
            logType = effectiveType,
            user = effectiveUser,
            targetPage = targetPage
        )
    }

    private fun resolveRedirectDestination(parsed: ParsedSpecialInput): SpecialPageDestination.Redirect {
        val rawSub = parsed.subpage.trim().trimStart('/')
        val subSlashIdx = rawSub.indexOf('/')
        val subTypeToken = if (subSlashIdx >= 0) rawSub.substring(0, subSlashIdx).trim() else rawSub
        val subValueRaw = if (subSlashIdx >= 0) rawSub.substring(subSlashIdx + 1).trim() else ""

        val queryType = SpecialRedirectType.fromToken(parsed.queryParam("type", "wpdropdown"))
        val subType = SpecialRedirectType.fromToken(subTypeToken)
        val resolvedType = subType ?: queryType

        val rawValue = when {
            subType != null && subValueRaw.isNotBlank() -> subValueRaw
            else -> parsed.queryParam("value", "wpvalue", "target", "id")
        }
        val cleanValue = when (resolvedType) {
            SpecialRedirectType.FILE -> SpecialRedirectResolver.normalizeFileName(rawValue)
            else -> rawValue.replace('_', ' ').trim()
        }
        return SpecialPageDestination.Redirect(
            targetType = resolvedType,
            targetValue = cleanValue
        )
    }

    private fun resolveFilePathDestination(parsed: ParsedSpecialInput): SpecialPageDestination.FilePath {
        val rawFile = parsed.subpage
            .ifBlank { parsed.queryParam("file", "target", "name", "wpfile") }
        val normalizedFile = SpecialRedirectResolver.normalizeFileName(rawFile)
        val widthPx = parsed.queryParam("width", "w").toIntOrNull()?.takeIf { it > 0 }
        return SpecialPageDestination.FilePath(
            fileName = normalizedFile,
            widthPx = widthPx
        )
    }

    private fun resolveListFilesDestination(
        parsed: ParsedSpecialInput,
        forceNewest: Boolean
    ): SpecialPageDestination.ListFiles {
        val rawUser = parsed.subpage
            .ifBlank { parsed.queryParam("user", "uploader", "aiuser") }
            .trim('/')
            .let { if (it.isNotBlank()) WikiUserIdentity.normalizeUsername(it) else "" }
        val rawPrefix = parsed.queryParam("ilsearch", "prefix", "aiprefix")
            .replace('_', ' ')
            .trim()
        val preferNewest = when {
            forceNewest -> true
            rawUser.isNotBlank() -> true
            rawPrefix.isNotBlank() -> false
            else -> true
        }
        return SpecialPageDestination.ListFiles(
            initialUser = rawUser,
            initialPrefix = rawPrefix,
            preferNewest = preferNewest
        )
    }

    private fun resolveNewPagesDestination(parsed: ParsedSpecialInput): SpecialPageDestination.NewPages {
        val ns = ThbSpecialNamespaces.parseNamespaceParam(parsed.queryParam("namespace", "ns"))
        val rawHideRedirs = parsed.queryParam("hideredirs", "hideredirects")
        val excludeRedirects = when (rawHideRedirs.lowercase(Locale.ROOT)) {
            "0", "false", "no" -> false
            "1", "true", "yes" -> true
            else -> true
        }
        val creator = parsed.queryParam("username", "user", "rcuser")
            .let { if (it.isNotBlank()) WikiUserIdentity.normalizeUsername(it) else "" }
        return SpecialPageDestination.NewPages(
            namespaceId = ns,
            excludeRedirects = excludeRedirects,
            creator = creator
        )
    }

    private fun resolveRecentChangesLinkedDestination(
        parsed: ParsedSpecialInput
    ): SpecialPageDestination.RecentChangesLinked {
        val target = parsed.subpage
            .ifBlank { parsed.queryParam("target", "page") }
            .replace('_', ' ')
            .trim()
        val ns = ThbSpecialNamespaces.parseNamespaceParam(parsed.queryParam("namespace", "ns"))
        val days = parsed.queryParam("days").toIntOrNull()?.coerceIn(1, 30) ?: 7
        val rawHideBots = parsed.queryParam("hidebots")
        val hideBots = when (rawHideBots.lowercase(Locale.ROOT)) {
            "0", "false", "no" -> false
            "1", "true", "yes" -> true
            else -> true
        }
        return SpecialPageDestination.RecentChangesLinked(
            targetTitle = target,
            showLinkedTo = parsed.queryFlag("showlinkedto"),
            namespaceId = ns,
            days = days,
            hideMinor = parsed.queryFlag("hideminor"),
            hideBots = hideBots
        )
    }

    private fun resolveCiteThisPageDestination(
        parsed: ParsedSpecialInput
    ): SpecialPageDestination.CiteThisPage {
        val target = parsed.subpage
            .ifBlank { parsed.queryParam("page", "target") }
            .replace('_', ' ')
            .trim()
        val revId = parsed.queryParam("id", "oldid", "revid").toLongOrNull()?.takeIf { it > 0L }
        return SpecialPageDestination.CiteThisPage(
            targetTitle = target,
            revId = revId
        )
    }

    private fun resolveContributionScoresDestination(
        parsed: ParsedSpecialInput
    ): SpecialPageDestination.ContributionScores {
        val subSegments = parsed.subpage
            .split('/')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        val daysToken = parsed.queryParam("days", "period")
            .ifBlank { subSegments.getOrNull(1).orEmpty() }
            .ifBlank { subSegments.firstOrNull().orEmpty() }
        val period = if (daysToken.isBlank()) {
            ContributionScoresPeriod.DAYS_7
        } else {
            ContributionScoresPeriod.fromDaysToken(daysToken)
        }
        return SpecialPageDestination.ContributionScores(period = period)
    }

    private fun parseSpecialInput(rawTitle: String): ParsedSpecialInput? {
        val trimmed = rawTitle.trim()
        if (trimmed.isEmpty()) return null

        val hashIdx = trimmed.indexOf('#')
        val beforeHash = if (hashIdx < 0) trimmed else trimmed.substring(0, hashIdx).trim()
        val fragment = if (hashIdx < 0) null else trimmed.substring(hashIdx + 1).trim().takeIf { it.isNotEmpty() }

        val qIdx = beforeHash.indexOf('?')
        val rawPagePart: String
        val rawQuery: String?
        if (qIdx >= 0 && WikiQueryParams.isLikelyQueryString(beforeHash.substring(qIdx + 1))) {
            rawPagePart = beforeHash.substring(0, qIdx).trim()
            rawQuery = beforeHash.substring(qIdx + 1)
        } else {
            rawPagePart = beforeHash
            rawQuery = null
        }

        val normalizedPathPart = rawPagePart.trimStart('/')
        val pagePart = if (normalizedPathPart.equals("index.php", ignoreCase = true) ||
            normalizedPathPart.endsWith("/index.php", ignoreCase = true)
        ) {
            val titleParam = WikiQueryParams.extractRawQueryParam(rawQuery, "title").orEmpty()
            runCatching { URLDecoder.decode(titleParam, "UTF-8") }.getOrDefault(titleParam)
        } else {
            rawPagePart
        }

        val cleanTitle = pagePart.replace('_', ' ').trim()
        val body = when {
            cleanTitle.startsWith("特殊:") -> cleanTitle.removePrefix("特殊:").trim()
            cleanTitle.startsWith("Special:", ignoreCase = true) -> cleanTitle.substring("Special:".length).trim()
            else -> return null
        }

        val slashIdx = body.indexOf('/')
        val baseName = (if (slashIdx >= 0) body.substring(0, slashIdx) else body).trim()
        val subpage = (if (slashIdx >= 0) body.substring(slashIdx + 1) else "").trim()

        val allRawParams = WikiQueryParams.parseRawQuery(rawQuery, stripPageControlParams = false)
        val lowerParams = LinkedHashMap<String, String>(allRawParams.size)
        for ((k, v) in allRawParams) {
            lowerParams[k.lowercase(Locale.ROOT)] = v
        }

        return ParsedSpecialInput(
            cleanTitle = cleanTitle,
            baseName = baseName,
            subpage = subpage,
            rawQueryParams = lowerParams,
            fragment = fragment
        )
    }

    private fun ParsedSpecialInput.toTargetRef(): WikiTargetRef = WikiTargetRef(
        pageTitle = cleanTitle,
        fragment = fragment,
        queryParams = rawQueryParams.filterKeys { it != "title" }
    )

    fun buildSpecialWebUrl(cleanTitle: String, targetRef: WikiTargetRef? = null): String {
        val encodedPath = cleanTitle
            .replace(' ', '_')
            .split('/')
            .joinToString("/") { segment ->
                URLEncoder.encode(segment, "UTF-8").replace("+", "%20")
            }
        val base = "${ThbWikiSiteConfig.SITE_BASE.trimEnd('/')}/$encodedPath"
        val query = targetRef?.queryParams.orEmpty()
        val withQuery = if (query.isEmpty()) {
            base
        } else {
            val qs = query.entries.joinToString("&") { (k, v) ->
                "${URLEncoder.encode(k, "UTF-8")}=${URLEncoder.encode(v, "UTF-8")}"
            }
            "$base?$qs"
        }
        val fragment = targetRef?.fragment?.takeIf { it.isNotBlank() }
        return if (fragment != null) {
            "$withQuery#${URLEncoder.encode(fragment, "UTF-8").replace("+", "%20")}"
        } else {
            withQuery
        }
    }
}
