package cc.thbwiki.reader.ui.navigation

import android.content.Context
import android.content.Intent
import android.content.pm.verify.domain.DomainVerificationManager
import android.content.pm.verify.domain.DomainVerificationUserState
import android.net.Uri
import android.os.Build
import android.provider.Settings
import cc.thbwiki.reader.data.model.WikiQueryParams
import cc.thbwiki.reader.data.model.WikiTargetRef
import cc.thbwiki.reader.data.model.WikiUserIdentity
import cc.thbwiki.reader.data.network.ThbWikiSiteConfig
import java.net.URI
import java.net.URLDecoder

/**
 * Structured classification of a THBWiki URL so special system pages (such as
 * `特殊:用户贡献/<name>` / `Special:Contributions/<name>`) are never misrouted into
 * normal article `action=parse` calls that fail with `pagecannotexist`.
 */
sealed interface ThbWikiLinkTarget {
    data class Article(
        val title: String,
        val queryParams: Map<String, String> = emptyMap()
    ) : ThbWikiLinkTarget
    data class UserContributions(val username: String) : ThbWikiLinkTarget
    data class ExternalSpecialPage(val title: String, val rawUrl: String) : ThbWikiLinkTarget
}

/**
 * Pure navigation decision for an internal wiki link tapped inside an active article screen.
 * Separates same-page anchor scrolls, same-page `#urlget` query updates (in-place replace without
 * growing the back stack), user profile routes, and cross-article pushes.
 */
sealed interface InArticleNavigationAction {
    data class ScrollToAnchor(val fragment: String) : InArticleNavigationAction
    data class ReplaceInPlace(val targetRef: WikiTargetRef) : InArticleNavigationAction {
        val routeTarget: String get() = targetRef.toRouteTarget()
    }
    data class OpenUserProfile(val username: String) : InArticleNavigationAction
    data class OpenArticle(val routeTarget: String, val targetRef: WikiTargetRef) : InArticleNavigationAction
}

/**
 * Unified, pure-Kotlin + Android-native link router for seamless switching
 * between external browsers (e.g. Chrome) and THBWiki-Android:
 * - Handles `ACTION_VIEW` deep links (`https://thwiki.cc/...`, `index.php?title=...`, `#section`)
 * - Handles `ACTION_SEND` (`text/plain`) browser share sheets (extracts `thwiki.cc` URLs from shared text)
 * - Recognizes `特殊:用户贡献/<name>` / `Special:Contributions/<name>` and refuses to intercept
 *   non-article `特殊:` / `Special:` system pages as regular articles
 * - Inspects & opens Android 12+ (`API 31+`) "Open by default" domain verification settings
 */
object ThbWikiLinkRouter {

    val PRIMARY_HOST: String get() = ThbWikiSiteConfig.PRIMARY_HOST

    private val CONTRIBUTIONS_PREFIXES = listOf(
        "特殊:用户贡献/",
        "特殊:贡献/",
        "Special:Contributions/",
        "Special:Contribs/"
    )

    private val CONTRIBUTIONS_EXACT_TITLES = setOf(
        "特殊:用户贡献",
        "特殊:贡献",
        "special:contributions",
        "special:contribs"
    )

    fun extractTitleFromIntent(intent: Intent?): String? {
        if (intent == null) return null
        return when (intent.action) {
            Intent.ACTION_VIEW -> intent.data?.toString()?.let(::extractTitleFromUrl)
            Intent.ACTION_SEND -> {
                if (intent.type?.startsWith("text/") == true) {
                    val sharedText = intent.getStringExtra(Intent.EXTRA_TEXT)
                        ?: intent.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.text?.toString()
                    sharedText?.let(::extractTitleFromSharedText)
                } else {
                    null
                }
            }
            else -> intent.data?.toString()?.let(::extractTitleFromUrl)
        }
    }

    fun extractTitleFromSharedText(text: String): String? {
        val match = ThbWikiSiteConfig.WIKI_URL_REGEX.find(text) ?: return null
        return extractTitleFromUrl(match.value)
    }

    /**
     * Returns true when [rawTitle] belongs to MediaWiki's `特殊:` / `Special:` namespace.
     */
    fun isSpecialPageTitle(rawTitle: String): Boolean {
        val pageTitle = WikiTargetRef.parse(rawTitle).pageTitle.replace('_', ' ').trim()
        return pageTitle.startsWith("特殊:") || pageTitle.startsWith("Special:", ignoreCase = true)
    }

    /**
     * Extracts `<name>` if [rawTitle] points to `特殊:用户贡献/<name>` or `Special:Contributions/<name>`
     * (or `Special:Contribs/<name>`), otherwise returns null.
     */
    fun extractContributionsUsernameFromTitle(rawTitle: String): String? {
        val pageTitle = WikiTargetRef.parse(rawTitle).pageTitle.replace('_', ' ').trim()
        if (pageTitle.isBlank()) return null
        for (prefix in CONTRIBUTIONS_PREFIXES) {
            if (pageTitle.startsWith(prefix, ignoreCase = true)) {
                val rawUser = pageTitle.substring(prefix.length).trim().trim('/')
                if (rawUser.isNotBlank()) {
                    return WikiUserIdentity.normalizeUsername(rawUser)
                }
            }
        }
        return null
    }

    /**
     * Extracts `<name>` if [rawUrl] points to a THBWiki user contributions special page
     * (either path-style `/特殊:用户贡献/<name>` or query-style `index.php?title=Special:Contributions&target=<name>`).
     */
    fun extractContributionsUsernameFromUrl(rawUrl: String): String? =
        (resolveUrl(rawUrl) as? ThbWikiLinkTarget.UserContributions)?.username

    /**
     * Classifies a THBWiki URL into an in-app [ThbWikiLinkTarget.Article], a specialized
     * [ThbWikiLinkTarget.UserContributions] target, or a non-article [ThbWikiLinkTarget.ExternalSpecialPage].
     */
    fun resolveUrl(rawUrl: String): ThbWikiLinkTarget? {
        val trimmedUrl = rawUrl.trim()
        val uri = runCatching { URI(trimmedUrl) }.getOrNull() ?: return null
        val host = uri.host?.lowercase() ?: return null
        if (!ThbWikiSiteConfig.isWikiHost(host)) return null

        val rawPath = uri.rawPath.orEmpty().removePrefix("/").trim()
        val isIndexOrRoot = rawPath.equals("index.php", ignoreCase = true) ||
            rawPath.endsWith("/index.php", ignoreCase = true) ||
            rawPath.isBlank()
        val rawTitle = if (isIndexOrRoot) {
            WikiQueryParams.extractRawQueryParam(uri.rawQuery, "title").orEmpty()
        } else {
            rawPath
        }

        val decodedTitle = decodeUtf8(rawTitle).replace('_', ' ').trim()
        if (decodedTitle.isBlank() || decodedTitle == "首页") return null

        // Dedicated recognition for 特殊:用户贡献/<name> and Special:Contributions/<name>
        extractContributionsUsernameFromTitle(decodedTitle)?.let { username ->
            return ThbWikiLinkTarget.UserContributions(username)
        }
        if (decodedTitle.lowercase() in CONTRIBUTIONS_EXACT_TITLES) {
            val targetParam = WikiQueryParams.extractRawQueryParam(uri.rawQuery, "target")
                ?.let(::decodeUtf8)
                ?.trim()
                ?.takeIf { it.isNotBlank() }
            return if (targetParam != null) {
                ThbWikiLinkTarget.UserContributions(WikiUserIdentity.normalizeUsername(targetParam))
            } else {
                ThbWikiLinkTarget.ExternalSpecialPage(title = decodedTitle, rawUrl = trimmedUrl)
            }
        }

        // Do not intercept other 特殊: / Special: system pages as normal wiki articles
        if (isSpecialPageTitle(decodedTitle)) {
            return ThbWikiLinkTarget.ExternalSpecialPage(title = decodedTitle, rawUrl = trimmedUrl)
        }

        val customQueryParams = WikiQueryParams.parseRawQuery(
            rawQuery = uri.rawQuery,
            stripPageControlParams = true
        )
        val decodedFragment = uri.rawFragment
            ?.let(WikiTargetRef::decodeFragment)
            ?.replace('_', ' ')
            ?.trim()
            ?.takeIf { it.isNotBlank() }
        val targetRef = WikiTargetRef(
            pageTitle = decodedTitle,
            fragment = decodedFragment,
            queryParams = customQueryParams
        )
        return ThbWikiLinkTarget.Article(
            title = targetRef.toRouteTarget(),
            queryParams = customQueryParams
        )
    }

    /**
     * Resolves an article URL into a structured [WikiTargetRef] carrying pageTitle, fragment,
     * and custom `#urlget` query parameters (or null for non-article URLs).
     */
    fun resolveArticleTargetRef(rawUrl: String): WikiTargetRef? {
        val article = resolveUrl(rawUrl) as? ThbWikiLinkTarget.Article ?: return null
        return WikiTargetRef.parse(article.title)
    }

    /**
     * Pure JVM-testable decision engine for internal wiki links clicked inside an open article.
     * Guarantees that same-page `#urlget` parameter changes replace the active page in-place instead
     * of pushing unbounded duplicates onto the navigation back stack.
     */
    fun resolveInArticleNavigation(
        currentCleanTitle: String,
        currentResolvedTitle: String,
        currentQueryParams: Map<String, String>,
        rawTarget: String
    ): InArticleNavigationAction {
        val ref = WikiTargetRef.parse(rawTarget)
        val effectiveCurrentTitle = currentResolvedTitle.ifBlank { currentCleanTitle }.trim()

        if (ref.isSamePageAnchor && !ref.fragment.isNullOrBlank()) {
            return InArticleNavigationAction.ScrollToAnchor(ref.fragment)
        }

        if (ref.isSamePageQuery) {
            val resolved = ref.copy(pageTitle = effectiveCurrentTitle)
            return InArticleNavigationAction.ReplaceInPlace(resolved)
        }

        val isSamePage = WikiTargetRef.isSamePageTitle(ref.pageTitle, currentResolvedTitle) ||
            WikiTargetRef.isSamePageTitle(ref.pageTitle, currentCleanTitle)

        if (isSamePage) {
            val sameQuery = WikiQueryParams.canonicalQueryKey(ref.queryParams) ==
                WikiQueryParams.canonicalQueryKey(currentQueryParams)
            if (sameQuery && !ref.fragment.isNullOrBlank()) {
                return InArticleNavigationAction.ScrollToAnchor(ref.fragment)
            }
            val canonicalTarget = ref.copy(
                pageTitle = effectiveCurrentTitle.ifBlank { ref.pageTitle }
            )
            return InArticleNavigationAction.ReplaceInPlace(canonicalTarget)
        }

        val cleanedPage = ref.pageTitle.trim()
        if (ref.fragment.isNullOrBlank() && !ref.hasQueryParams && !cleanedPage.contains('/')) {
            val userPrefix = when {
                cleanedPage.startsWith("用户:") -> "用户:"
                cleanedPage.startsWith("User:", ignoreCase = true) -> cleanedPage.substring(0, 5)
                else -> null
            }
            if (userPrefix != null) {
                val targetUser = cleanedPage.removePrefix(userPrefix).trim()
                if (targetUser.isNotBlank()) {
                    return InArticleNavigationAction.OpenUserProfile(targetUser)
                }
            }
        }

        return InArticleNavigationAction.OpenArticle(
            routeTarget = ref.toRouteTarget().ifBlank { rawTarget },
            targetRef = ref
        )
    }

    /**
     * Pure JVM-testable parser supporting:
     * - `https://thwiki.cc/摩多罗隐岐奈/分析考据`
     * - `https://thwiki.cc/摩多罗隐岐奈/分析考据#来源`
     * - `https://thwiki.cc/index.php?title=摩多罗隐岐奈/分析考据&oldid=123`
     * - Percent-encoded paths & underscores
     *
     * Returns `null` for `特殊:` / `Special:` pages (including `特殊:用户贡献/<name>` and
     * `Special:Contributions/<name>`) so they are never sent to `action=parse` as regular articles.
     */
    fun extractTitleFromUrl(rawUrl: String): String? =
        (resolveUrl(rawUrl) as? ThbWikiLinkTarget.Article)?.title

    private fun decodeUtf8(value: String): String =
        runCatching { URLDecoder.decode(value, "UTF-8") }.getOrDefault(value)

    /**
     * Returns whether `thwiki.cc` is currently approved to open in this app on Android 12+ (API 31+),
     * or `null` on Android 11 and below where the system resolver handles links automatically.
     */
    fun isThbWikiLinkHandlingEnabled(context: Context): Boolean? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return null
        return runCatching {
            val manager = context.getSystemService(DomainVerificationManager::class.java) ?: return null
            val state = manager.getDomainVerificationUserState(context.packageName) ?: return null
            if (!state.isLinkHandlingAllowed) return false
            val hostState = state.hostToStateMap[PRIMARY_HOST]
            hostState == DomainVerificationUserState.DOMAIN_STATE_VERIFIED ||
                hostState == DomainVerificationUserState.DOMAIN_STATE_SELECTED
        }.getOrNull()
    }

    /**
     * Opens the system "Open by default" domain selection screen on Android 12+,
     * with a safe fallback to App Details on older versions or custom OEM ROMs.
     */
    fun openAppLinkSettings(context: Context) {
        val pkgUri = Uri.parse("package:${context.packageName}")
        val primaryIntent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            Intent(Settings.ACTION_APP_OPEN_BY_DEFAULT_SETTINGS, pkgUri)
        } else {
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkgUri)
        }.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

        val opened = runCatching {
            context.startActivity(primaryIntent)
            true
        }.getOrDefault(false)

        if (!opened) {
            runCatching {
                context.startActivity(
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkgUri)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
        }
    }
}
