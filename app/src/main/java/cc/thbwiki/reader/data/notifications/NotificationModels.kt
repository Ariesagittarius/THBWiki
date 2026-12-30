package cc.thbwiki.reader.data.notifications

import androidx.compose.runtime.Immutable
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

@Immutable
enum class NotificationReadFilter(
    val label: String,
    val apiFilter: String
) {
    ALL("全部", "read|!read"),
    UNREAD("未读", "!read"),
    READ("已读", "read")
}

@Immutable
enum class NotificationSection(
    val label: String,
    val apiValue: String
) {
    ALL("全部类型", "alert|message"),
    ALERT("提醒", "alert"),
    MESSAGE("消息", "message")
}

@Immutable
data class NotificationLink(
    val url: String,
    val label: String,
    val description: String = "",
    val icon: String = "",
    val prioritized: Boolean = false
)

@Immutable
data class NotificationItem(
    val id: Long,
    val type: String,
    val category: String,
    val section: String,
    val timestampUtcIso: String,
    val timestampEpochMs: Long,
    val isRead: Boolean,
    val titleFull: String? = null,
    val agentName: String? = null,
    val agentId: Int = 0,
    val headerHtml: String = "",
    val headerPlain: String = "",
    val bodyPlain: String = "",
    val iconKey: String = "",
    val primaryLink: NotificationLink? = null,
    val secondaryLinks: List<NotificationLink> = emptyList(),
    val bundledIds: List<Long> = emptyList()
) {
    val allIds: List<Long>
        get() = if (bundledIds.isEmpty()) listOf(id) else (listOf(id) + bundledIds).distinct()

    val isAlert: Boolean
        get() = section.equals("alert", ignoreCase = true)
}

@Immutable
data class NotificationsPage(
    val items: List<NotificationItem>,
    val nextContinue: String?,
    val unreadCount: Int,
    val rawUnreadCount: Int,
    val seenAlertIso: String? = null,
    val seenMessageIso: String? = null
)

@Immutable
data class NotificationDateGroup(
    val dateKey: String,
    val displayLabel: String,
    val items: List<NotificationItem>
) {
    val unreadIds: List<Long>
        get() = items.asSequence()
            .filter { !it.isRead }
            .flatMap { it.allIds.asSequence() }
            .distinct()
            .toList()

    val unreadItemCount: Int
        get() = items.count { !it.isRead }
}

object NotificationFormatters {
    private val DATE_KEY_FMT = DateTimeFormatter.ISO_LOCAL_DATE
    private val FULL_DATE_ZH_FMT = DateTimeFormatter.ofPattern("yyyy年M月d日")
    private val MONTH_DAY_ZH_FMT = DateTimeFormatter.ofPattern("M月d日")
    private val SHORT_DATE_FMT = DateTimeFormatter.ofPattern("yyyy/M/d")

    fun parseTimestampEpochMs(isoOrMw: String?): Long {
        val raw = isoOrMw?.trim().orEmpty()
        if (raw.isEmpty()) return 0L
        runCatching {
            return Instant.parse(raw).toEpochMilli()
        }
        // Fallback: MediaWiki 14-digit UTC timestamp `YYYYMMDDHHMMSS`
        if (raw.length == 14 && raw.all { it.isDigit() }) {
            runCatching {
                val formatted = "${raw.substring(0, 4)}-${raw.substring(4, 6)}-${raw.substring(6, 8)}" +
                    "T${raw.substring(8, 10)}:${raw.substring(10, 12)}:${raw.substring(12, 14)}Z"
                return Instant.parse(formatted).toEpochMilli()
            }
        }
        return 0L
    }

    fun groupByDate(
        items: List<NotificationItem>,
        zoneId: ZoneId = ZoneId.systemDefault(),
        today: LocalDate = LocalDate.now(zoneId)
    ): List<NotificationDateGroup> {
        if (items.isEmpty()) return emptyList()
        val buckets = LinkedHashMap<String, MutableList<NotificationItem>>()
        val labels = HashMap<String, String>()
        for (item in items) {
            val localDate = if (item.timestampEpochMs > 0L) {
                Instant.ofEpochMilli(item.timestampEpochMs).atZone(zoneId).toLocalDate()
            } else {
                null
            }
            val key = localDate?.format(DATE_KEY_FMT) ?: "unknown"
            if (key !in labels) {
                labels[key] = if (localDate != null) {
                    formatDateGroupLabel(localDate, today)
                } else {
                    "更早"
                }
            }
            buckets.getOrPut(key) { mutableListOf() }.add(item)
        }
        return buckets.entries.map { (key, list) ->
            NotificationDateGroup(
                dateKey = key,
                displayLabel = labels[key] ?: key,
                items = list
            )
        }
    }

    fun formatDateGroupLabel(date: LocalDate, today: LocalDate): String {
        val daysDiff = ChronoUnit.DAYS.between(date, today)
        return when {
            daysDiff == 0L -> "今天"
            daysDiff == 1L -> "昨天"
            daysDiff == 2L -> "前天"
            daysDiff in 3L..6L -> when (date.dayOfWeek) {
                DayOfWeek.MONDAY -> "星期一"
                DayOfWeek.TUESDAY -> "星期二"
                DayOfWeek.WEDNESDAY -> "星期三"
                DayOfWeek.THURSDAY -> "星期四"
                DayOfWeek.FRIDAY -> "星期五"
                DayOfWeek.SATURDAY -> "星期六"
                DayOfWeek.SUNDAY -> "星期日"
            }
            else -> date.format(FULL_DATE_ZH_FMT)
        }
    }

    fun formatRelativeTime(
        epochMs: Long,
        nowMs: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault()
    ): String {
        if (epochMs <= 0L) return ""
        val diffMs = (nowMs - epochMs).coerceAtLeast(0L)
        val minutes = diffMs / 60_000L
        val hours = diffMs / 3_600_000L
        val days = diffMs / 86_400_000L
        return when {
            minutes < 1L -> "刚刚"
            minutes < 60L -> "${minutes}分钟前"
            hours < 24L -> "${hours}小时前"
            days < 30L -> "${days}天前"
            else -> {
                val target = ZonedDateTime.ofInstant(Instant.ofEpochMilli(epochMs), zoneId)
                val current = ZonedDateTime.ofInstant(Instant.ofEpochMilli(nowMs), zoneId)
                if (target.year == current.year) {
                    target.format(MONTH_DAY_ZH_FMT)
                } else {
                    target.format(SHORT_DATE_FMT)
                }
            }
        }
    }
}
