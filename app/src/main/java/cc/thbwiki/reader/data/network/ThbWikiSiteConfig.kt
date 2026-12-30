package cc.thbwiki.reader.data.network

import android.content.Context
import cc.thbwiki.reader.BuildConfig
import cc.thbwiki.reader.data.model.WikiQueryParams
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.net.URI
import java.net.URLEncoder

data class BuiltInSiteOption(
    val host: String,
    val label: String
)

/**
 * Single centralized source of truth for THBWiki site domains, API endpoints,
 * CDN media hosts, request headers, and cross-domain URL normalization.
 *
 * Defaults to `thwiki.cc` in production builds and can be switched at runtime
 * by privileged users (administrators & app developer) across built-in domains
 * (`thwiki.cc`, `thbwiki.cc`, `test.thwiki.cc`) for cross-site verification.
 */
object ThbWikiSiteConfig {

    private const val PREFS_NAME = "thbwiki_site_config"
    private const val KEY_ACTIVE_HOST = "active_wiki_host"

    val BUILT_IN_SITES: List<BuiltInSiteOption> = listOf(
        BuiltInSiteOption(host = "thwiki.cc", label = "主站"),
        BuiltInSiteOption(host = "thbwiki.cc", label = "备用站"),
        BuiltInSiteOption(host = "test.thwiki.cc", label = "测试站")
    )

    private val defaultHost: String = BuildConfig.WIKI_PRIMARY_HOST.trim().lowercase()
    private val _activeHostFlow = MutableStateFlow(defaultHost)
    val activeHostFlow: StateFlow<String> = _activeHostFlow.asStateFlow()

    /** Active primary host (defaults to `BuildConfig.WIKI_PRIMARY_HOST`, dynamically switchable). */
    val PRIMARY_HOST: String get() = _activeHostFlow.value

    val SITE_BASE: String get() = "https://$PRIMARY_HOST"
    val API_BASE: String get() = "$SITE_BASE/api.php"
    val INDEX_URL: String get() = "$SITE_BASE/index.php"

    /**
     * Media / CDN hosts empirically verified against both `thwiki.cc` (MW 1.39)
     * and `test.thwiki.cc` (MW 1.47): uploads, static logos, and avatars serve from `*.thbwiki.cc`.
     */
    const val UPLOAD_BASE: String = "https://upload.thbwiki.cc"
    const val STATIC_BASE: String = "https://static.thbwiki.cc"
    const val AVATAR_BASE: String = "https://avatar.thbwiki.cc"
    const val AVATAR_WIKI_ID: String = "thwikicc_wiki"

    val USER_AGENT: String
        get() = "THBWikiNativeAndroid/${BuildConfig.VERSION_NAME} (Pure-Native Reader; $SITE_BASE)"

    val REFERER: String get() = "$SITE_BASE/"

    fun init(context: Context) {
        val saved = runCatching {
            context.applicationContext
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getString(KEY_ACTIVE_HOST, null)
                ?.trim()
                ?.lowercase()
        }.getOrNull()
        if (!saved.isNullOrBlank() && BUILT_IN_SITES.any { it.host == saved }) {
            _activeHostFlow.value = saved
        }
    }

    fun selectBuiltInHost(context: Context?, host: String): Boolean {
        val normalized = host.trim().lowercase()
        if (BUILT_IN_SITES.none { it.host == normalized }) return false
        _activeHostFlow.value = normalized
        if (context != null) {
            runCatching {
                context.applicationContext
                    .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    .edit()
                    .putString(KEY_ACTIVE_HOST, normalized)
                    .apply()
            }
        }
        return true
    }

    /**
     * All recognized THBWiki wiki hosts for internal link interception and Share-to-App extraction.
     * Deliberately excludes external sister subdomains such as `cd.thwiki.cc`, `dream.thwiki.cc`,
     * and media CDNs (`upload.thbwiki.cc`) so they continue opening externally or as media.
     */
    val SUPPORTED_WIKI_HOSTS: Set<String> = linkedSetOf(
        defaultHost,
        "thwiki.cc",
        "www.thwiki.cc",
        "m.thwiki.cc",
        "test.thwiki.cc",
        "thbwiki.cc",
        "www.thbwiki.cc"
    )

    val MEDIA_CDN_HOSTS: Set<String> = setOf(
        "upload.thbwiki.cc",
        "static.thbwiki.cc",
        "avatar.thbwiki.cc"
    )

    /** Regex matching any HTTP(S) URL pointing to a recognized THBWiki host inside shared text. */
    val WIKI_URL_REGEX: Regex = Regex(
        pattern = "https?://(?:${SUPPORTED_WIKI_HOSTS.joinToString("|") { Regex.escape(it) }})[^\\s<>\"'\\])）}」』】]*",
        option = RegexOption.IGNORE_CASE
    )

    fun isWikiHost(host: String?): Boolean {
        val normalized = host?.trim()?.lowercase()?.takeIf { it.isNotEmpty() } ?: return false
        return normalized in SUPPORTED_WIKI_HOSTS
    }

    fun isSiteOrMediaHost(host: String?): Boolean {
        val normalized = host?.trim()?.lowercase()?.takeIf { it.isNotEmpty() } ?: return false
        return normalized in SUPPORTED_WIKI_HOSTS || normalized in MEDIA_CDN_HOSTS
    }

    /** Builds a canonical article URL on the active [SITE_BASE], preserving `/` subpage separators. */
    fun articleUrl(title: String): String = articleUrl(title, emptyMap())

    /**
     * Builds a canonical article URL on the active [SITE_BASE], preserving `/` subpage separators
     * and optional custom `#urlget` query parameters.
     */
    fun articleUrl(title: String, queryParams: Map<String, String>): String {
        val clean = title.trim().replace(' ', '_')
        if (clean.isBlank()) return SITE_BASE
        val encodedPath = clean.split('/').joinToString("/") { segment ->
            runCatching { URLEncoder.encode(segment, "UTF-8").replace("+", "%20") }
                .getOrDefault(segment)
        }
        val baseUrl = "$SITE_BASE/$encodedPath"
        if (queryParams.isEmpty()) return baseUrl
        val encodedQuery = WikiQueryParams.encodeQueryString(queryParams)
        return if (encodedQuery.isNotBlank()) "$baseUrl?$encodedQuery" else baseUrl
    }

    /**
     * Resolves an absolute, protocol-relative (`//...`), or site-relative (`/...`) URL
     * against [SITE_BASE]. Returns null for blank or unsupported schemes.
     */
    fun resolveSiteUrl(rawUrl: String): String? {
        val trimmed = rawUrl.trim()
        if (trimmed.isBlank()) return null
        return when {
            trimmed.startsWith("https://", ignoreCase = true) ||
                trimmed.startsWith("http://", ignoreCase = true) -> trimmed
            trimmed.startsWith("//") -> "https:$trimmed"
            trimmed.startsWith("/") -> "$SITE_BASE$trimmed"
            else -> null
        }
    }

    /** Resolves an absolute, protocol-relative, root-relative, or bare relative media URL. */
    fun resolveRelativeOrMediaUrl(rawUrl: String): String {
        val trimmed = rawUrl.trim()
        return resolveSiteUrl(trimmed) ?: "$SITE_BASE/${trimmed.removePrefix("/")}"
    }

    /**
     * Extracts the site-relative path+query+fragment if [href] points to a recognized THBWiki host
     * (either `http(s)://...` or `//...`), or returns [href] directly if it is already root-relative.
     * Returns `null` if [href] points to an external host (such as `cd.thwiki.cc` or `wikipedia.org`).
     */
    fun extractInternalWikiHref(href: String): String? {
        val trimmed = href.trim()
        if (trimmed.isBlank()) return null
        if (trimmed.startsWith("/") && !trimmed.startsWith("//")) {
            return trimmed
        }
        val normalized = when {
            trimmed.startsWith("//") -> "https:$trimmed"
            trimmed.startsWith("http://", ignoreCase = true) ||
                trimmed.startsWith("https://", ignoreCase = true) -> trimmed
            else -> return null
        }
        val uri = runCatching { URI(normalized) }.getOrNull() ?: return null
        if (!isWikiHost(uri.host)) return null
        val path = uri.rawPath.orEmpty().ifBlank { "/" }
        val query = uri.rawQuery?.let { "?$it" }.orEmpty()
        val fragment = uri.rawFragment?.let { "#$it" }.orEmpty()
        return "$path$query$fragment"
    }

    fun avatarUrl(userId: Int): String =
        if (userId > 0) "$AVATAR_BASE/${AVATAR_WIKI_ID}_${userId}_l.jpg"
        else "$AVATAR_BASE/default_l.jpg"

    fun uploadFileUrl(md5: String, encodedFileName: String): String =
        "$UPLOAD_BASE/${md5[0]}/${md5.substring(0, 2)}/$encodedFileName"
}
