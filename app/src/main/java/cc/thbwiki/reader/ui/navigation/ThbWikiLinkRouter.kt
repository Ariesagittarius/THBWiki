package cc.thbwiki.reader.ui.navigation

import android.content.Context
import android.content.Intent
import android.content.pm.verify.domain.DomainVerificationManager
import android.content.pm.verify.domain.DomainVerificationUserState
import android.net.Uri
import android.os.Build
import android.provider.Settings
import java.net.URI
import java.net.URLDecoder

/**
 * Unified, pure-Kotlin + Android-native link router for seamless switching
 * between external browsers (e.g. Chrome) and THBWiki-Android:
 * - Handles `ACTION_VIEW` deep links (`https://thwiki.cc/...`, `index.php?title=...`, `#section`)
 * - Handles `ACTION_SEND` (`text/plain`) browser share sheets (extracts `thwiki.cc` URLs from shared text)
 * - Inspects & opens Android 12+ (`API 31+`) "Open by default" domain verification settings
 */
object ThbWikiLinkRouter {

    const val PRIMARY_HOST = "thwiki.cc"
    private val supportedHosts = setOf("thwiki.cc", "www.thwiki.cc", "m.thwiki.cc")

    private val thbUrlRegex = Regex(
        pattern = "https?://(?:(?:www|m)\\.)?thwiki\\.cc[^\\s<>\"'\\])）}」』】]*",
        option = RegexOption.IGNORE_CASE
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
        val match = thbUrlRegex.find(text) ?: return null
        return extractTitleFromUrl(match.value)
    }

    /**
     * Pure JVM-testable parser supporting:
     * - `https://thwiki.cc/摩多罗隐岐奈/分析考据`
     * - `https://thwiki.cc/摩多罗隐岐奈/分析考据#来源`
     * - `https://thwiki.cc/index.php?title=摩多罗隐岐奈/分析考据&oldid=123`
     * - Percent-encoded paths & underscores
     */
    fun extractTitleFromUrl(rawUrl: String): String? {
        val uri = runCatching { URI(rawUrl.trim()) }.getOrNull() ?: return null
        val host = uri.host?.lowercase() ?: return null
        if (host !in supportedHosts) return null

        val rawPath = uri.rawPath.orEmpty().removePrefix("/").trim()
        val rawTitle = if (rawPath.equals("index.php", ignoreCase = true) || rawPath.isBlank()) {
            extractQueryParam(uri.rawQuery, "title").orEmpty()
        } else {
            rawPath
        }

        val decodedTitle = decodeUtf8(rawTitle).replace('_', ' ').trim()
        if (decodedTitle.isBlank() || decodedTitle == "首页") return null

        val decodedFragment = uri.rawFragment?.let(::decodeUtf8)?.replace('_', ' ')?.trim().orEmpty()
        return if (decodedFragment.isNotBlank()) {
            "$decodedTitle#$decodedFragment"
        } else {
            decodedTitle
        }
    }

    private fun extractQueryParam(rawQuery: String?, key: String): String? {
        if (rawQuery.isNullOrBlank()) return null
        for (pair in rawQuery.split('&')) {
            val idx = pair.indexOf('=')
            if (idx <= 0) continue
            val k = pair.substring(0, idx)
            if (k == key) return pair.substring(idx + 1)
        }
        return null
    }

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
