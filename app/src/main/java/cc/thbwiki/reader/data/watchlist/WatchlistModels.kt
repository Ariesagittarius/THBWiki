package cc.thbwiki.reader.data.watchlist

import androidx.compose.runtime.Immutable
import cc.thbwiki.reader.data.model.ArticleRevisionSnapshot
import cc.thbwiki.reader.data.model.RevisionDiffTarget
import cc.thbwiki.reader.data.settings.WikiOptionCatalog
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Query filter for `action=query&list=watchlist`, hydrated from [UserSettingsCoordinator.feedDefaults].
 */
@Immutable
data class WatchlistChangesFilter(
    val days: Int = WikiOptionCatalog.WATCHLIST_DAYS.defaultValue,
    val limit: Int = WikiOptionCatalog.WATCHLIST_LIMIT.defaultValue,
    val hideMinor: Boolean = WikiOptionCatalog.WATCHLIST_HIDE_MINOR.defaultValue,
    val hideBots: Boolean = false,
    val mainNamespaceOnly: Boolean = false
) {
    val effectiveDays: Int
        get() = days.coerceIn(1, 90)

    val effectiveLimit: Int
        get() = limit.coerceIn(10, 500)

    val wlShowParam: String?
        get() = buildList {
            if (hideBots) add("!bot")
            if (hideMinor) add("!minor")
        }.takeIf { it.isNotEmpty() }?.joinToString("|")

    val cacheKey: String
        get() = "wl|d=$effectiveDays|l=$effectiveLimit|m=$hideMinor|b=$hideBots|ns0=$mainNamespaceOnly"

    fun computeWlEndIso(nowMs: Long = System.currentTimeMillis()): String {
        val endMs = (nowMs - effectiveDays.toLong() * 24L * 60L * 60L * 1000L).coerceAtLeast(0L)
        val fmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        return fmt.format(Date(endMs))
    }
}

/**
 * Single change item returned by MediaWiki `action=query&list=watchlist`.
 */
@Immutable
data class WatchlistChangeItem(
    val title: String,
    val namespace: Int = 0,
    val pageId: Int = 0,
    val revId: Long = 0L,
    val oldRevId: Long = 0L,
    val type: String = "edit",
    val timestampIso: String = "",
    val user: String = "",
    val userId: Int = 0,
    val comment: String = "",
    val oldLen: Int = 0,
    val newLen: Int = 0,
    val isMinor: Boolean = false,
    val isBot: Boolean = false,
    val isNew: Boolean = false,
    val logType: String? = null,
    val logAction: String? = null
) {
    val sizeDiff: Int
        get() = newLen - oldLen

    val isLogEntry: Boolean
        get() = type.equals("log", ignoreCase = true) || !logType.isNullOrBlank()

    val canInspectDiff: Boolean
        get() = !isLogEntry && revId > 0L

    val stableKey: String
        get() = "${pageId}_${revId}_${oldRevId}_${timestampIso}_${title}"

    fun toDiffTarget(): RevisionDiffTarget? {
        if (!canInspectDiff) return null
        return RevisionDiffTarget(
            title = title,
            namespace = namespace,
            revId = revId,
            parentId = oldRevId,
            user = user,
            userId = userId,
            timestampIso = timestampIso,
            comment = comment,
            sizeDiff = sizeDiff,
            isNewPage = isNew || type.equals("new", ignoreCase = true) || oldRevId <= 0L,
            isMinor = isMinor,
            isBot = isBot
        )
    }

    fun toRevisionSnapshot(): ArticleRevisionSnapshot? {
        if (revId <= 0L) return null
        return ArticleRevisionSnapshot(
            title = title,
            revId = revId,
            parentId = oldRevId,
            user = user,
            userId = userId,
            timestampIso = timestampIso,
            comment = comment,
            sizeBytes = newLen,
            sizeDiff = sizeDiff,
            isMinor = isMinor
        )
    }
}

@Immutable
data class WatchlistChangesPage(
    val items: List<WatchlistChangeItem> = emptyList(),
    val nextContinue: String? = null
)

/**
 * Single watched page returned by MediaWiki `action=query&list=watchlistraw`.
 */
@Immutable
data class WatchlistRawItem(
    val title: String,
    val namespace: Int = 0,
    val changedIso: String? = null
)

@Immutable
data class WatchlistRawPage(
    val items: List<WatchlistRawItem> = emptyList(),
    val nextContinue: String? = null
)
