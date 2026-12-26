package cc.thbwiki.reader.data.parser.templates.filterdict

import androidx.compose.runtime.Immutable
import cc.thbwiki.reader.data.model.WikiBlock
import cc.thbwiki.reader.data.model.WikiInlineSpan

/**
 * Distinguishes the two THBWiki filterable dictionary pages sharing the Family B MD3E engine.
 */
enum class FilterDictionaryKind(
    val displayTitle: String,
    val itemUnit: String,
    val searchPlaceholder: String,
    val filterButtonLabel: String
) {
    NETA(
        displayTitle = "捏他词典",
        itemUnit = "条捏他",
        searchPlaceholder = "搜索捏他名称、释义、角色或标签…",
        filterButtonLabel = "筛选"
    ),
    CP(
        displayTitle = "东方 CP 词典",
        itemUnit = "对 CP",
        searchPlaceholder = "搜索 CP 名称、角色、别称或 tag…",
        filterButtonLabel = "角色筛选"
    )
}

/**
 * High-level taxonomy dimension inside the multi-dimensional filter bottom sheet.
 */
enum class FilterTagCategory(val label: String) {
    WORK("作品"),
    CHARACTER("角色"),
    OTHER("其他")
}

/**
 * Multi-tag matching strategy: intersection (AND) or union (OR).
 */
enum class FilterMatchMode(val label: String) {
    AND("满足全部 (交集)"),
    OR("满足任一 (并集)")
}

@Immutable
data class FilterTagOption(
    val value: String,
    val label: String = value,
    val category: FilterTagCategory = FilterTagCategory.CHARACTER,
    val targetPage: String? = null
)

@Immutable
data class FilterTagGroup(
    val groupName: String,
    val category: FilterTagCategory,
    val options: List<FilterTagOption>
)

@Immutable
data class FilterSectionTab(
    val id: String,
    val label: String
)

@Immutable
data class DictionaryEntryTag(
    val value: String,
    val label: String = value,
    val category: FilterTagCategory = FilterTagCategory.OTHER,
    val targetPage: String? = null,
    val isOptional: Boolean = false
)

@Immutable
data class DictionaryEntry(
    val id: String,
    val title: String,
    val titleSpans: List<WikiInlineSpan> = emptyList(),
    val aliases: List<String> = emptyList(),
    val sectionKey: String = "",
    val warningText: String = "",
    val tags: List<DictionaryEntryTag> = emptyList(),
    val extraBadges: List<String> = emptyList(),
    val originBlocks: List<WikiBlock> = emptyList(),
    val bodyBlocks: List<WikiBlock> = emptyList(),
    val searchableText: String = ""
) {
    val tagValuesLower: Set<String>
        get() = tags.map { it.value.trim().lowercase() }.toSet()
}

@Immutable
data class FilterDictionaryData(
    val kind: FilterDictionaryKind,
    val title: String,
    val filterGroups: List<FilterTagGroup>,
    val sectionTabs: List<FilterSectionTab> = emptyList(),
    val entries: List<DictionaryEntry>,
    val initialSelectedTags: List<String> = emptyList()
) {
    val availableCategories: List<FilterTagCategory>
        get() = filterGroups.map { it.category }.distinct()

    /**
     * Pure local filter engine (100% in-memory, zero network, unit-testable).
     */
    fun filterEntries(
        query: String = "",
        selectedTags: Set<String> = emptySet(),
        matchMode: FilterMatchMode = FilterMatchMode.AND,
        sectionKey: String? = null
    ): List<DictionaryEntry> {
        val cleanQuery = query.trim().lowercase()
        val normTags = selectedTags.map { it.trim().lowercase() }.filter { it.isNotEmpty() }.toSet()
        return entries.filter { entry ->
            val sectionOk = sectionKey.isNullOrBlank() || entry.sectionKey == sectionKey
            if (!sectionOk) return@filter false

            val tagsOk = if (normTags.isEmpty()) {
                true
            } else {
                val entryTags = entry.tagValuesLower
                when (matchMode) {
                    FilterMatchMode.AND -> normTags.all { it in entryTags }
                    FilterMatchMode.OR -> normTags.any { it in entryTags }
                }
            }
            if (!tagsOk) return@filter false

            if (cleanQuery.isEmpty()) {
                true
            } else {
                entry.searchableText.contains(cleanQuery)
            }
        }
    }
}
