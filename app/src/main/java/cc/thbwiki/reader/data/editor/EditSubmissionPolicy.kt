package cc.thbwiki.reader.data.editor

import androidx.compose.runtime.Immutable
import cc.thbwiki.reader.data.auth.AuthUserSession
import cc.thbwiki.reader.data.network.ThbWikiSiteConfig
import java.net.URLEncoder

@Immutable
sealed interface EditSubmissionDecision {
    @Immutable
    data class Allowed(val reason: AllowedReason) : EditSubmissionDecision

    @Immutable
    data class WebOnlyRestricted(
        val title: String,
        val webEditUrl: String
    ) : EditSubmissionDecision
}

enum class AllowedReason {
    ADMIN_GROUP,
    APP_DEVELOPER,
    SANDBOX_PAGE
}

/**
 * Pure, JVM-testable policy governing which THBWiki pages may be submitted directly from the
 * Android client versus guided gently to the full web editor.
 *
 * Policy:
 * - Administrators (`sysop`, `bureaucrat`, `interface-admin`, `administrator`) and the app
 *   developer (`Ariesagittarius`) may submit edits to any page.
 * - Regular users may submit edits ONLY on sandbox pages (`沙盒`, `THBWiki:沙盒`, subpage `/沙盒`,
 *   namespace `:沙盒`, `Sandbox`, `THBWiki:Sandbox`, subpage `/Sandbox`, namespace `:Sandbox`).
 * - On all other pages, regular users may still inspect source, edit Wikitext, preview live
 *   rendering, compare diffs, and keep local drafts; submission is gently routed to the web editor.
 */
object EditSubmissionPolicy {

    private val ADMIN_GROUPS = setOf(
        "sysop",
        "bureaucrat",
        "interface-admin",
        "administrator"
    )

    private val DEVELOPER_USERNAMES = setOf(
        "ariesagittarius"
    )

    fun isPrivilegedEditor(user: AuthUserSession?): Boolean {
        if (user == null) return false
        return resolvePrivilegedReason(user) != null
    }

    private fun resolvePrivilegedReason(user: AuthUserSession?): AllowedReason? {
        if (user == null) return null
        val normalizedName = user.username
            .trim()
            .replace('_', ' ')
            .lowercase()
        if (normalizedName in DEVELOPER_USERNAMES) {
            return AllowedReason.APP_DEVELOPER
        }
        val hasAdminGroup = user.groups.any { group ->
            group.trim().lowercase() in ADMIN_GROUPS
        }
        if (hasAdminGroup) {
            return AllowedReason.ADMIN_GROUP
        }
        return null
    }

    fun isSandboxTitle(title: String): Boolean {
        val normalized = title
            .trim()
            .replace('_', ' ')
            .replace(Regex("\\s+"), " ")
            .lowercase()
        if (normalized.isEmpty()) return false
        return normalized == "沙盒" ||
            normalized == "thbwiki:沙盒" ||
            normalized.endsWith("/沙盒") ||
            normalized.endsWith(":沙盒") ||
            normalized == "sandbox" ||
            normalized == "thbwiki:sandbox" ||
            normalized.endsWith("/sandbox") ||
            normalized.endsWith(":sandbox")
    }

    fun buildWebEditUrl(
        title: String,
        section: String? = null
    ): String {
        val cleanTitle = title.trim().replace(' ', '_')
        val encodedTitle = URLEncoder.encode(cleanTitle, "UTF-8").replace("+", "%20")
        val base = "${ThbWikiSiteConfig.INDEX_URL}?title=$encodedTitle&action=edit"
        val cleanSection = section?.trim()?.takeIf { it.isNotEmpty() }
        return if (cleanSection != null) {
            val encodedSection = URLEncoder.encode(cleanSection, "UTF-8")
            "$base&section=$encodedSection"
        } else {
            base
        }
    }

    fun evaluate(
        title: String,
        user: AuthUserSession?,
        section: String? = null
    ): EditSubmissionDecision {
        val privileged = resolvePrivilegedReason(user)
        if (privileged != null) {
            return EditSubmissionDecision.Allowed(privileged)
        }
        if (isSandboxTitle(title)) {
            return EditSubmissionDecision.Allowed(AllowedReason.SANDBOX_PAGE)
        }
        return EditSubmissionDecision.WebOnlyRestricted(
            title = title.trim(),
            webEditUrl = buildWebEditUrl(title = title, section = section)
        )
    }
}
