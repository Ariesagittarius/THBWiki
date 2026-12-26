package cc.thbwiki.reader.data.model

import androidx.compose.runtime.Immutable
import org.jsoup.Jsoup
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

/**
 * Filter state for THBWiki site-wide Recent Changes (`action=query&list=recentchanges`).
 */
@Immutable
data class RecentChangesFilter(
    val mainNamespaceOnly: Boolean = false,
    val hideBots: Boolean = true,
    val hideMinor: Boolean = false,
    val editsAndNewOnly: Boolean = true,
    val newPagesOnly: Boolean = false,
    val days: Int = 7,
    val limit: Int = 50
) {
    val effectiveDays: Int
        get() = days.coerceIn(1, 90)

    val effectiveLimit: Int
        get() = limit.coerceIn(10, 500)

    val rcNamespaceParam: String?
        get() = if (mainNamespaceOnly) "0" else null

    val rcShowParam: String?
        get() = buildList {
            if (hideBots) add("!bot")
            if (hideMinor) add("!minor")
        }.takeIf { it.isNotEmpty() }?.joinToString("|")

    val rcTypeParam: String?
        get() = when {
            newPagesOnly -> "new"
            editsAndNewOnly -> "edit|new"
            else -> null
        }

    fun computeRcEndIso(nowMillis: Long = System.currentTimeMillis()): String {
        val cutoff = Instant.ofEpochMilli(nowMillis)
            .minus(Duration.ofDays(effectiveDays.toLong()))
            .truncatedTo(ChronoUnit.SECONDS)
        return DateTimeFormatter.ISO_INSTANT.format(cutoff)
    }

    val cacheKey: String
        get() = "ns=${mainNamespaceOnly}_bot=${hideBots}_minor=${hideMinor}_en=${editsAndNewOnly}_new=${newPagesOnly}_days=${effectiveDays}_lim=${effectiveLimit}"
}

/**
 * Full-fidelity site-wide recent change record returned by
 * `action=query&list=recentchanges&rcprop=title|ids|sizes|flags|user|userid|timestamp|comment|parsedcomment|tags`.
 */
@Immutable
data class RecentChangeEntry(
    val rcId: Long,
    val type: String,
    val namespace: Int,
    val title: String,
    val pageId: Int = 0,
    val revId: Long = 0L,
    val oldRevId: Long = 0L,
    val user: String = "",
    val userId: Int = 0,
    val timestampIso: String = "",
    val oldLen: Int = 0,
    val newLen: Int = 0,
    val comment: String = "",
    val parsedCommentHtml: String = "",
    val isMinor: Boolean = false,
    val isNew: Boolean = false,
    val isBot: Boolean = false,
    val isAnon: Boolean = false,
    val tags: List<String> = emptyList()
) {
    val diffBytes: Int
        get() = newLen - oldLen

    val hasRevisionDiff: Boolean
        get() = revId > 0L && (type == "edit" || type == "new")

    fun toDiffTarget(): RevisionDiffTarget = RevisionDiffTarget(
        title = title,
        namespace = namespace,
        revId = revId,
        parentId = oldRevId,
        user = user,
        userId = userId,
        timestampIso = timestampIso,
        comment = comment.ifBlank { WikiRevisionFormatters.extractPlainSummary(parsedCommentHtml) },
        sizeDiff = diffBytes,
        isNewPage = isNew || type == "new" || oldRevId <= 0L,
        isMinor = isMinor,
        isBot = isBot,
        tags = tags
    )

    fun toRevisionSnapshot(): ArticleRevisionSnapshot = ArticleRevisionSnapshot(
        title = title,
        revId = revId,
        parentId = oldRevId,
        namespace = namespace,
        user = user,
        userId = userId,
        timestampIso = timestampIso,
        comment = comment.ifBlank { WikiRevisionFormatters.extractPlainSummary(parsedCommentHtml) },
        sizeBytes = newLen.takeIf { it > 0 },
        sizeDiff = diffBytes,
        isMinor = isMinor,
        isNewPage = isNew || type == "new" || oldRevId <= 0L,
        tags = tags
    )
}

@Immutable
data class RecentChangesPage(
    val items: List<RecentChangeEntry> = emptyList(),
    val nextContinue: String? = null
)

/**
 * Single historical revision entry for a wiki article returned by
 * `action=query&prop=revisions&rvprop=ids|timestamp|flags|user|userid|size|comment|parsedcomment|tags`.
 */
@Immutable
data class PageRevisionItem(
    val revId: Long,
    val parentId: Long,
    val title: String,
    val namespace: Int = 0,
    val user: String = "",
    val userId: Int = 0,
    val timestampIso: String = "",
    val sizeBytes: Int? = null,
    val sizeDiff: Int? = null,
    val comment: String = "",
    val parsedCommentHtml: String = "",
    val isMinor: Boolean = false,
    val isAnon: Boolean = false,
    val tags: List<String> = emptyList()
) {
    val isNewPage: Boolean
        get() = parentId <= 0L

    fun toDiffTarget(): RevisionDiffTarget = RevisionDiffTarget(
        title = title,
        namespace = namespace,
        revId = revId,
        parentId = parentId,
        user = user,
        userId = userId,
        timestampIso = timestampIso,
        comment = comment.ifBlank { WikiRevisionFormatters.extractPlainSummary(parsedCommentHtml) },
        sizeDiff = sizeDiff,
        isNewPage = isNewPage,
        isMinor = isMinor,
        isBot = false,
        tags = tags
    )

    fun toRevisionSnapshot(): ArticleRevisionSnapshot = ArticleRevisionSnapshot(
        title = title,
        revId = revId,
        parentId = parentId,
        namespace = namespace,
        user = user,
        userId = userId,
        timestampIso = timestampIso,
        comment = comment.ifBlank { WikiRevisionFormatters.extractPlainSummary(parsedCommentHtml) },
        sizeBytes = sizeBytes,
        sizeDiff = sizeDiff,
        isMinor = isMinor,
        isNewPage = isNewPage,
        tags = tags
    )
}

@Immutable
data class PageRevisionsPage(
    val canonicalTitle: String,
    val pageId: Int = 0,
    val namespace: Int = 0,
    val items: List<PageRevisionItem> = emptyList(),
    val nextContinue: String? = null
)

/**
 * Metadata describing a historical revision snapshot rendered natively inside `ArticleScreen`
 * via `action=parse&oldid=<revId>`.
 */
@Immutable
data class ArticleRevisionSnapshot(
    val title: String,
    val revId: Long,
    val parentId: Long = 0L,
    val namespace: Int = 0,
    val user: String = "",
    val userId: Int = 0,
    val timestampIso: String = "",
    val comment: String = "",
    val sizeBytes: Int? = null,
    val sizeDiff: Int? = null,
    val isMinor: Boolean = false,
    val isNewPage: Boolean = parentId <= 0L,
    val tags: List<String> = emptyList()
) {
    fun toDiffTarget(): RevisionDiffTarget = RevisionDiffTarget(
        title = title,
        namespace = namespace,
        revId = revId,
        parentId = parentId,
        user = user,
        userId = userId,
        timestampIso = timestampIso,
        comment = comment,
        sizeDiff = sizeDiff,
        isNewPage = isNewPage,
        isMinor = isMinor,
        tags = tags
    )
}

/**
 * Unified input descriptor for [cc.thbwiki.reader.ui.components.RevisionDiffBottomSheet],
 * usable from UserProfile contributions, site-wide Recent Changes, Page History, and Snapshot Banner.
 */
@Immutable
data class RevisionDiffTarget(
    val title: String,
    val namespace: Int = 0,
    val revId: Long,
    val parentId: Long = 0L,
    val user: String = "",
    val userId: Int = 0,
    val timestampIso: String = "",
    val comment: String = "",
    val sizeDiff: Int? = null,
    val isNewPage: Boolean = false,
    val isMinor: Boolean = false,
    val isBot: Boolean = false,
    val tags: List<String> = emptyList()
) {
    fun toRevisionSnapshot(): ArticleRevisionSnapshot = ArticleRevisionSnapshot(
        title = title,
        revId = revId,
        parentId = parentId,
        namespace = namespace,
        user = user,
        userId = userId,
        timestampIso = timestampIso,
        comment = comment,
        sizeDiff = sizeDiff,
        isMinor = isMinor,
        isNewPage = isNewPage,
        tags = tags
    )

    companion object {
        fun fromContribution(
            item: UserContributionItem,
            username: String = "",
            userId: Int = 0
        ): RevisionDiffTarget = RevisionDiffTarget(
            title = item.title,
            namespace = item.namespace,
            revId = item.revId,
            parentId = item.parentId,
            user = username,
            userId = userId,
            timestampIso = item.timestampIso,
            comment = item.comment,
            sizeDiff = item.sizeDiff,
            isNewPage = item.isNewPage,
            isMinor = item.isMinor
        )
    }
}

/**
 * Pure JVM-testable CST (UTC+8 / `Asia/Shanghai`) timestamp, edit tag, and adjacent revision delta helpers.
 */
object WikiRevisionFormatters {

    val SHANGHAI_ZONE: ZoneId = ZoneId.of("Asia/Shanghai")

    private val TIME_ONLY_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm", Locale.CHINA)
    private val MONTH_DAY_TIME_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("MM-dd HH:mm", Locale.CHINA)
    private val FULL_DATETIME_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm", Locale.CHINA)

    private val KNOWN_TAG_LABELS: Map<String, String> = mapOf(
        "wikieditor" to "WikiEditor",
        "visualeditor" to "可视化编辑",
        "visualeditor-wikitext" to "源码编辑器",
        "mobile edit" to "移动端",
        "mobile web edit" to "移动网页",
        "mw-undo" to "撤销",
        "mw-rollback" to "回退",
        "mw-reverted" to "已被回退",
        "mw-manual-revert" to "手动还原",
        "mw-new-redirect" to "新建重定向",
        "mw-changed-redirect-target" to "修改重定向",
        "mw-removed-redirect" to "移除重定向",
        "mw-blank" to "清空页面",
        "mw-replace" to "大幅替换"
    )

    /**
     * Formats an ISO-8601 UTC MediaWiki timestamp in strict East-8 (`Asia/Shanghai`) time,
     * combining human recency with exact CST clock for today's edits.
     */
    fun formatCstTime(
        iso: String?,
        nowMillis: Long = System.currentTimeMillis()
    ): String {
        val cleaned = iso?.trim()?.takeIf { it.isNotEmpty() } ?: return ""
        val instant = runCatching { Instant.parse(cleaned) }.getOrNull() ?: return cleaned
        val zoned = instant.atZone(SHANGHAI_ZONE)
        val nowZoned = Instant.ofEpochMilli(nowMillis).atZone(SHANGHAI_ZONE)
        val deltaSec = Duration.between(instant, Instant.ofEpochMilli(nowMillis)).seconds

        if (deltaSec in 0..59) {
            return "刚刚 · ${TIME_ONLY_FMT.format(zoned)}"
        }
        if (deltaSec in 60..3599) {
            return "${deltaSec / 60} 分钟前 · ${TIME_ONLY_FMT.format(zoned)}"
        }
        if (zoned.toLocalDate() == nowZoned.toLocalDate() && deltaSec >= 0) {
            return "今天 ${TIME_ONLY_FMT.format(zoned)}"
        }
        if (zoned.toLocalDate() == nowZoned.toLocalDate().minusDays(1) && deltaSec >= 0) {
            return "昨天 ${TIME_ONLY_FMT.format(zoned)}"
        }
        return if (zoned.year == nowZoned.year) {
            MONTH_DAY_TIME_FMT.format(zoned)
        } else {
            FULL_DATETIME_FMT.format(zoned)
        }
    }

    /**
     * Exact full CST timestamp (`yyyy-MM-dd HH:mm (UTC+8)`), ideal for snapshot banners & diff headers.
     */
    fun formatCstFullDateTime(iso: String?): String {
        val cleaned = iso?.trim()?.takeIf { it.isNotEmpty() } ?: return ""
        val instant = runCatching { Instant.parse(cleaned) }.getOrNull() ?: return cleaned
        return FULL_DATETIME_FMT.format(instant.atZone(SHANGHAI_ZONE))
    }

    /**
     * Extracts readable plain text from MediaWiki `parsedcomment` HTML when raw `comment` is blank.
     */
    fun extractPlainSummary(parsedCommentHtml: String): String {
        if (parsedCommentHtml.isBlank()) return ""
        return runCatching {
            Jsoup.parseBodyFragment(parsedCommentHtml)
                .text()
                .replace('\u200E', ' ')
                .replace(Regex("\\s+"), " ")
                .trim()
        }.getOrDefault("")
    }

    /**
     * Maps raw MediaWiki change tags to concise Chinese display badges while filtering noisy internal tags.
     */
    fun localizeTag(rawTag: String): String {
        val trimmed = rawTag.trim()
        if (trimmed.isEmpty()) return ""
        return KNOWN_TAG_LABELS[trimmed.lowercase(Locale.ROOT)] ?: trimmed
    }

    /**
     * Computes exact byte deltas (`sizeDiff`) across a descending list of [PageRevisionItem]s by matching
     * each item's `parentId` (or immediate older neighbor) to its predecessor's `sizeBytes`.
     */
    fun computeRevisionSizeDiffs(revisions: List<PageRevisionItem>): List<PageRevisionItem> {
        if (revisions.isEmpty()) return emptyList()
        val sizeByRevId = HashMap<Long, Int>(revisions.size)
        for (rev in revisions) {
            val sz = rev.sizeBytes
            if (rev.revId > 0L && sz != null) {
                sizeByRevId[rev.revId] = sz
            }
        }
        return revisions.mapIndexed { idx, rev ->
            val computedDiff = when {
                rev.sizeBytes == null -> rev.sizeDiff
                rev.parentId <= 0L -> rev.sizeBytes
                sizeByRevId.containsKey(rev.parentId) -> rev.sizeBytes - sizeByRevId[rev.parentId]!!
                idx + 1 < revisions.size && revisions[idx + 1].revId == rev.parentId -> {
                    val prevSize = revisions[idx + 1].sizeBytes
                    if (prevSize != null) rev.sizeBytes - prevSize else rev.sizeDiff
                }
                else -> rev.sizeDiff
            }
            if (computedDiff != rev.sizeDiff) rev.copy(sizeDiff = computedDiff) else rev
        }
    }
}
