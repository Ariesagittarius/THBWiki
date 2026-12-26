package cc.thbwiki.reader.data.directory.eventworks

import androidx.compose.runtime.Immutable

/**
 * Which of the three THBWiki event-works directory pages initiated the native view.
 * All three share the same SMW engine while choosing an appropriate default category tab.
 */
enum class EventWorksPageMode(
    val canonicalTitle: String,
    val displayTitle: String,
    val defaultCategory: EventWorkCategory
) {
    ALL_WORKS(
        canonicalTitle = "展会作品列表",
        displayTitle = "展会作品目录",
        defaultCategory = EventWorkCategory.ALBUM
    ),
    DOUJINSHI(
        canonicalTitle = "展会同人志列表",
        displayTitle = "展会同人志目录",
        defaultCategory = EventWorkCategory.DOUJINSHI
    ),
    ALBUMS(
        canonicalTitle = "展会专辑列表",
        displayTitle = "展会专辑目录",
        defaultCategory = EventWorkCategory.ALBUM
    );

    companion object {
        fun fromPageTitle(rawTitle: String): EventWorksPageMode? {
            val normalized = rawTitle.trim().replace('_', ' ')
            return entries.firstOrNull { it.canonicalTitle == normalized }
        }
    }
}

/**
 * SMW work categories featured on THBWiki event directories.
 */
enum class EventWorkCategory(
    val smwCategory: String,
    val label: String,
    val shortLabel: String,
    val unitLabel: String
) {
    SOFTWARE(
        smwCategory = "同人软件",
        label = "同人软件",
        shortLabel = "软件",
        unitLabel = "款软件"
    ),
    DOUJINSHI(
        smwCategory = "同人志",
        label = "同人志",
        shortLabel = "同人志",
        unitLabel = "本同人志"
    ),
    ALBUM(
        smwCategory = "同人专辑",
        label = "同人专辑",
        shortLabel = "专辑",
        unitLabel = "张专辑"
    ),
    VIDEO(
        smwCategory = "同人视频",
        label = "同人视频",
        shortLabel = "视频",
        unitLabel = "部视频"
    )
}

@Immutable
data class EventSummary(
    val eventId: String,
    val pageTitle: String,
    val name: String,
    val translatedName: String = "",
    val dateIso: String = "",
    val location: String = "",
    val boothCount: Int? = null
) {
    val year: String
        get() = dateIso.takeIf { it.length >= 4 && it.take(4).all(Char::isDigit) }?.take(4).orEmpty()

    val displayName: String
        get() = name.ifBlank { eventId.substringBefore('#') }

    val secondaryName: String
        get() = translatedName.takeIf {
            it.isNotBlank() && !it.equals(displayName, ignoreCase = true)
        }.orEmpty()
}

@Immutable
data class EventWorkLink(
    val url: String,
    val label: String = ""
)

@Immutable
data class EventWorkItem(
    val pageTitle: String,
    val title: String,
    val translatedTitle: String = "",
    val category: EventWorkCategory,
    val circles: List<String> = emptyList(),
    val catalogNumber: String = "",
    val types: List<String> = emptyList(),
    val ageRating: String = "",
    val size: String = "",
    val pages: Int? = null,
    val trackCount: Int? = null,
    val discCount: Int? = null,
    val prices: List<String> = emptyList(),
    val officialLinks: List<EventWorkLink> = emptyList(),
    val coverFileTitle: String? = null,
    val coverThumbUrl: String? = null
) {
    val displayTitle: String
        get() = title.ifBlank { pageTitle }

    val secondaryTitle: String
        get() = translatedTitle.takeIf {
            it.isNotBlank() && !it.equals(displayTitle, ignoreCase = true)
        }.orEmpty()
}

@Immutable
data class EventListPage(
    val events: List<EventSummary>,
    val nextOffset: Int? = null
) {
    val hasMore: Boolean get() = nextOffset != null
}

@Immutable
data class EventWorksPage(
    val items: List<EventWorkItem>,
    val nextOffset: Int? = null
) {
    val hasMore: Boolean get() = nextOffset != null
}

/**
 * Payload embedded inside [cc.thbwiki.reader.data.model.WikiBlock.PluginBlock] for Family A.
 */
@Immutable
data class EventWorksDirectoryPayload(
    val mode: EventWorksPageMode,
    val initialEventId: String? = null,
    val fallbackEvents: List<EventSummary> = emptyList()
)
