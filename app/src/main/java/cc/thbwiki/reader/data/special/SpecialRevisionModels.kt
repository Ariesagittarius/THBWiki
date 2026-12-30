package cc.thbwiki.reader.data.special

import androidx.compose.runtime.Immutable
import cc.thbwiki.reader.data.model.ArticleRevisionSnapshot
import cc.thbwiki.reader.data.model.RevisionDiffData

/**
 * Relative comparison direction accepted by MediaWiki `action=compare&torelative=...`
 * and `Special:Diff/<revid>/<prev|next|cur>`.
 */
enum class DiffRelativeMode(val apiValue: String, val label: String) {
    PREV("prev", "上一版本"),
    NEXT("next", "下一版本"),
    CUR("cur", "最新版本");

    companion object {
        fun fromToken(raw: String?): DiffRelativeMode? = when (raw?.trim()?.lowercase()) {
            "prev", "previous" -> PREV
            "next" -> NEXT
            "cur", "current", "latest" -> CUR
            else -> null
        }
    }
}

/**
 * Normalized input specification for `Special:Diff` (`特殊:差异`).
 */
@Immutable
data class SpecialDiffRequest(
    val fromRevId: Long? = null,
    val toRevId: Long? = null,
    val relative: DiffRelativeMode? = null
) {
    val hasQueryableRevision: Boolean
        get() = (fromRevId != null && fromRevId > 0L) || (toRevId != null && toRevId > 0L)
}

/**
 * Full metadata for one side (old or new) of a MediaWiki `action=compare` diff.
 */
@Immutable
data class DiffSideMetadata(
    val revId: Long,
    val pageId: Int = 0,
    val namespace: Int = 0,
    val title: String = "",
    val user: String = "",
    val userId: Int = 0,
    val timestampIso: String = "",
    val sizeBytes: Int? = null,
    val comment: String = ""
) {
    fun toRevisionSnapshot(sizeDiff: Int? = null, parentId: Long = 0L): ArticleRevisionSnapshot =
        ArticleRevisionSnapshot(
            title = title,
            revId = revId,
            parentId = parentId,
            namespace = namespace,
            user = user,
            userId = userId,
            timestampIso = timestampIso,
            comment = comment,
            sizeBytes = sizeBytes,
            sizeDiff = sizeDiff,
            isNewPage = parentId <= 0L && revId > 0L
        )
}

/**
 * Complete resolved diff payload for `特殊:差异`, combining dual-side metadata with
 * the shared unified hunk representation [RevisionDiffData].
 */
@Immutable
data class SpecialDiffResult(
    val fromSide: DiffSideMetadata?,
    val toSide: DiffSideMetadata,
    val diff: RevisionDiffData,
    val isCrossPage: Boolean = false
)

/**
 * Resolved permanent link target for `特殊:固定链接/<revid>`.
 */
@Immutable
data class ResolvedPermalink(
    val snapshot: ArticleRevisionSnapshot,
    val canonicalTitle: String,
    val pageId: Int = 0,
    val latestRevId: Long? = null,
    val isLatest: Boolean = false
)
