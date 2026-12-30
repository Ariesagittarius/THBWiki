package cc.thbwiki.reader.data.editor

import androidx.compose.runtime.Immutable
import cc.thbwiki.reader.data.model.RevisionDiffHunk
import kotlinx.serialization.Serializable

/**
 * Diff rendering mode switchable in the Editor Diff pane:
 * - [LOCAL_INSTANT]: Zero-latency on-device inline diff with collapsible gaps & single-hunk revert.
 * - [SERVER_PST]: Server-side `POST action=compare&topst=1` showing post-PST (`subst:` / `~~~~`) differences.
 */
enum class EditorDiffMode(val label: String) {
    LOCAL_INSTANT("本地即时"),
    SERVER_PST("服务端 PST")
}

@Immutable
data class ServerCompareDiffResult(
    val hunks: List<RevisionDiffHunk>,
    val addedCount: Int,
    val removedCount: Int,
    val fromRevId: Long = 0L,
    val isEmpty: Boolean = hunks.isEmpty()
) {
    val hasChanges: Boolean
        get() = !isEmpty && hunks.isNotEmpty()
}

@Immutable
data class EditConflictPrecheckResult(
    val hasConflict: Boolean,
    val baseRevId: Long,
    val latestRevId: Long,
    val latestEditor: String = "",
    val latestTimestampIso: String = "",
    val latestComment: String = ""
)

@Immutable
data class StashEditPrewarmResult(
    val status: String,
    val stashedTextHash: String? = null
)

// --- Wave 3: Page protection & watched sync ---

@Immutable
data class EditorProtectionRule(
    val type: String,
    val level: String,
    val expiry: String = "",
    val isCascading: Boolean = false
)

@Immutable
data class EditorPagePermissionState(
    val title: String,
    val isWatched: Boolean,
    val protections: List<EditorProtectionRule> = emptyList(),
    val effectiveEditLevel: String? = null,
    val isCascadingProtection: Boolean = false,
    val canCurrentUserEdit: Boolean = true,
    val badgeLabel: String? = null,
    val statusHint: String? = null
) {
    val isProtected: Boolean
        get() = !effectiveEditLevel.isNullOrBlank()
}

// --- Wave 3: MediaWiki:Edittools quick symbol palette ---

@Immutable
@Serializable
data class EditToolToken(
    val label: String,
    val prefix: String,
    val suffix: String = ""
)

@Immutable
@Serializable
data class EditToolGroup(
    val title: String,
    val tokens: List<EditToolToken>
)

@Immutable
@Serializable
data class CachedEditToolsSnapshot(
    val groups: List<EditToolGroup>,
    val fetchedAtMs: Long = 0L,
    val isFallback: Boolean = false
)

// --- Wave 3: Template expansion & SMW debug ---

@Immutable
data class ExpandTemplatesResult(
    val expandedWikitext: String,
    val isVolatile: Boolean = false
)

enum class SmwDebugTab(val label: String) {
    SUBJECT("当前词条"),
    PROPERTIES("属性检索"),
    CATEGORIES("分类关联")
}

@Immutable
data class SmwDebugPropertyEntry(
    val name: String,
    val values: List<String> = emptyList(),
    val usageCount: Int? = null
)

// --- Wave 3: Pre-submit blacklist risk check ---

@Immutable
data class SpamBlacklistCheckResult(
    val isBlacklisted: Boolean,
    val matchedUrls: List<String> = emptyList()
)

@Immutable
data class TitleBlacklistCheckResult(
    val isBlacklisted: Boolean,
    val reason: String = "",
    val matchedRule: String = ""
)

@Immutable
data class PreSubmitRiskCheckResult(
    val spamBlockedUrls: List<String> = emptyList(),
    val titleBlockedReason: String? = null,
    val titleBlockedRule: String? = null
) {
    val isBlocked: Boolean
        get() = spamBlockedUrls.isNotEmpty() || !titleBlockedReason.isNullOrBlank()
}

// --- Wave 3: In-place image upload (`action=upload`) ---

@Immutable
data class EditorUploadWarning(
    val code: String,
    val message: String,
    val details: List<String> = emptyList()
)

@Immutable
sealed interface EditorUploadOutcome {
    @Immutable
    data class Success(
        val canonicalFilename: String,
        val imageUrl: String? = null
    ) : EditorUploadOutcome

    @Immutable
    data class Warnings(
        val warnings: List<EditorUploadWarning>,
        val fileKey: String? = null
    ) : EditorUploadOutcome

    @Immutable
    data class Failure(
        val code: String?,
        val message: String
    ) : EditorUploadOutcome
}
