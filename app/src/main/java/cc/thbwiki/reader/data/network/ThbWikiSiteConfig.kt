package cc.thbwiki.reader.data.network

import cc.thbwiki.reader.BuildConfig
import cc.thbwiki.reader.data.model.WikiQueryParams
import java.net.URI
import java.net.URLEncoder

/**
 * Single centralized source of truth for THBWiki site domains, API endpoints,
 * CDN media hosts, request headers, and cross-domain URL normalization.
 *
 * Defaults to `thwiki.cc` in production builds and can be pointed to `test.thwiki.cc`
 * (or any future domain) via `-PwikiPrimaryHost=<host>` or updating `app/build.gradle.kts`.
 */
object ThbWikiSiteConfig {

    /** Active primary host (configured in `app/build.gradle.kts` via `BuildConfig.WIKI_PRIMARY_HOST`). */
    val PRIMARY_HOST: String = BuildConfig.WIKI_PRIMARY_HOST.trim().lowercase()

    val SITE_BASE: String = "https://$PRIMARY_HOST"
    val API_BASE: String = "$SITE_BASE/api.php"
    val INDEX_URL: String = "$SITE_BASE/index.php"

    /**
     * Media / CDN hosts empirically verified against both `thwiki.cc` (MW 1.39)
     * and `test.thwiki.cc` (MW 1.47): uploads, static logos, and avatars serve from `*.thbwiki.cc`.
     */
    const val UPLOAD_BASE: String = "https://upload.thbwiki.cc"
    const val STATIC_BASE: String = "https://static.thbwiki.cc"
    const val AVATAR_BASE: String = "https://avatar.thbwiki.cc"
    const val AVATAR_WIKI_ID: String = "thwikicc_wiki"

    val USER_AGENT: String =
        "THBWikiNativeAndroid/${BuildConfig.VERSION_NAME} (Pure-Native Reader; $SITE_BASE)"

    val REFERER: String = "$SITE_BASE/"

    /**
     * All recognized THBWiki wiki hosts for internal link interception and Share-to-App extraction.
     * Deliberately excludes external sister subdomains such as `cd.thwiki.cc`, `dream.thwiki.cc`,
     * and media CDNs (`upload.thbwiki.cc`) so they continue opening externally or as media.
     */
    val SUPPORTED_WIKI_HOSTS: Set<String> = linkedSetOf(
        PRIMARY_HOST,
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
