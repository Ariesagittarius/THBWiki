package cc.thbwiki.reader.data.special

import androidx.compose.runtime.Immutable
import cc.thbwiki.reader.data.model.WikiNamespaceMapper
import java.util.Locale

/**
 * Authoritative MediaWiki namespace descriptor verified against live THBWiki
 * (`https://thwiki.cc/api.php?action=query&meta=siteinfo&siprop=namespaces`).
 */
@Immutable
data class ThbNamespaceOption(
    val id: Int,
    val label: String,
    val canonicalName: String,
    val isContent: Boolean = false,
    val isTalk: Boolean = false
)

/**
 * Single source of truth for THBWiki's real namespace list used by Special page filters
 * (`特殊:链入页面`, `特殊:前缀索引`, `特殊:所有页面`, `特殊:日志`).
 */
object ThbSpecialNamespaces {

    /**
     * Complete verified non-virtual (`id >= 0`) namespace catalog on `thwiki.cc`.
     */
    val ALL_NAMESPACES: List<ThbNamespaceOption> = listOf(
        ThbNamespaceOption(0, "主词条", "", isContent = true),
        ThbNamespaceOption(506, "附带文档", "附带文档", isContent = true),
        ThbNamespaceOption(508, "游戏对话", "游戏对话", isContent = true),
        ThbNamespaceOption(512, "歌词", "歌词", isContent = true),
        ThbNamespaceOption(14, "分类", "Category"),
        ThbNamespaceOption(10, "模板", "Template"),
        ThbNamespaceOption(6, "文件", "File"),
        ThbNamespaceOption(4, "THBWiki", "Project"),
        ThbNamespaceOption(12, "帮助", "Help"),
        ThbNamespaceOption(828, "模块", "Module"),
        ThbNamespaceOption(2, "用户", "User"),
        ThbNamespaceOption(200, "用户Wiki", "UserWiki"),
        ThbNamespaceOption(202, "用户资料", "User profile"),
        ThbNamespaceOption(102, "属性", "Property"),
        ThbNamespaceOption(108, "概念", "Concept"),
        ThbNamespaceOption(8, "MediaWiki", "MediaWiki"),
        ThbNamespaceOption(112, "smw/schema", "smw/schema"),
        ThbNamespaceOption(114, "Rule", "Rule"),
        ThbNamespaceOption(274, "Widget", "Widget"),
        ThbNamespaceOption(2300, "Gadget", "Gadget"),
        ThbNamespaceOption(2302, "Gadget definition", "Gadget definition"),
        ThbNamespaceOption(2600, "话题", "Topic"),
        // Talk namespaces
        ThbNamespaceOption(1, "讨论", "Talk", isTalk = true),
        ThbNamespaceOption(3, "用户讨论", "User talk", isTalk = true),
        ThbNamespaceOption(5, "THBWiki讨论", "Project talk", isTalk = true),
        ThbNamespaceOption(7, "文件讨论", "File talk", isTalk = true),
        ThbNamespaceOption(9, "MediaWiki讨论", "MediaWiki talk", isTalk = true),
        ThbNamespaceOption(11, "模板讨论", "Template talk", isTalk = true),
        ThbNamespaceOption(13, "帮助讨论", "Help talk", isTalk = true),
        ThbNamespaceOption(15, "分类讨论", "Category talk", isTalk = true),
        ThbNamespaceOption(103, "属性讨论", "Property talk", isTalk = true),
        ThbNamespaceOption(109, "概念讨论", "Concept talk", isTalk = true),
        ThbNamespaceOption(113, "smw/schema talk", "smw/schema talk", isTalk = true),
        ThbNamespaceOption(115, "Rule talk", "Rule talk", isTalk = true),
        ThbNamespaceOption(201, "用户Wiki讨论", "UserWiki talk", isTalk = true),
        ThbNamespaceOption(203, "用户资料讨论", "User profile talk", isTalk = true),
        ThbNamespaceOption(275, "Widget讨论", "Widget talk", isTalk = true),
        ThbNamespaceOption(507, "附带文档讨论", "附带文档讨论", isTalk = true),
        ThbNamespaceOption(509, "游戏对话讨论", "游戏对话讨论", isTalk = true),
        ThbNamespaceOption(513, "歌词讨论", "歌词讨论", isTalk = true),
        ThbNamespaceOption(829, "模块讨论", "Module talk", isTalk = true),
        ThbNamespaceOption(2301, "Gadget talk", "Gadget talk", isTalk = true),
        ThbNamespaceOption(2303, "Gadget definition talk", "Gadget definition talk", isTalk = true)
    )

    /**
     * Frequently used THBWiki namespaces displayed directly as quick filter chips before
     * opening the full namespace picker bottom sheet.
     */
    val PRIMARY_FILTER_IDS: List<Int> = listOf(0, 506, 508, 512, 14, 10, 6, 4, 12, 828, 2, 200)

    private val BY_ID: Map<Int, ThbNamespaceOption> = ALL_NAMESPACES.associateBy { it.id }

    private val NAME_ALIASES: Map<String, Int> = buildMap {
        put("", 0)
        put("main", 0)
        put("主", 0)
        put("主词条", 0)
        put("词条", 0)
        put("主空间", 0)
        put("对话", 508)
        put("對話", 508)
        put("游戏对话", 508)
        put("遊戲對話", 508)
        put("附带文档", 506)
        put("附帶文檔", 506)
        put("歌词", 512)
        put("歌詞", 512)
        put("文件", 6)
        put("檔案", 6)
        put("file", 6)
        put("image", 6)
        put("模板", 10)
        put("template", 10)
        put("分类", 14)
        put("分類", 14)
        put("category", 14)
        put("帮助", 12)
        put("幫助", 12)
        put("help", 12)
        put("模块", 828)
        put("模組", 828)
        put("module", 828)
        put("用户", 2)
        put("用戶", 2)
        put("user", 2)
        put("用户wiki", 200)
        put("userwiki", 200)
        put("用户资料", 202)
        put("user profile", 202)
        put("thbwiki", 4)
        put("project", 4)
        put("mediawiki", 8)
        put("属性", 102)
        put("property", 102)
        put("概念", 108)
        put("concept", 108)
        put("讨论", 1)
        put("talk", 1)
        put("topic", 2600)
        put("话题", 2600)
        ALL_NAMESPACES.forEach { ns ->
            put(ns.label.lowercase(Locale.ROOT), ns.id)
            if (ns.canonicalName.isNotBlank()) {
                put(ns.canonicalName.lowercase(Locale.ROOT), ns.id)
            }
        }
    }

    val PRIMARY_FILTER_OPTIONS: List<ThbNamespaceOption> =
        PRIMARY_FILTER_IDS.mapNotNull { BY_ID[it] }

    fun findById(id: Int): ThbNamespaceOption? = BY_ID[id]

    fun labelForId(id: Int): String =
        BY_ID[id]?.label ?: WikiNamespaceMapper.labelForId(id)

    /**
     * Parses a numeric namespace query value (`"0"`, `"506"`, `"512"`) or localized/canonical
     * namespace name (`"模板"`, `"Template"`, `"歌词"`, `"对话"`) into a verified THBWiki namespace ID.
     * Returns `null` when blank, `"all"`, or unrecognized.
     */
    fun parseNamespaceParam(raw: String?): Int? {
        val cleaned = raw?.trim()?.replace('_', ' ').orEmpty()
        if (cleaned.isEmpty() || cleaned.equals("all", ignoreCase = true) || cleaned == "全部") {
            return null
        }
        cleaned.toIntOrNull()?.let { num ->
            return if (num >= 0 && (BY_ID.containsKey(num) || num <= 9999)) num else null
        }
        return NAME_ALIASES[cleaned.lowercase(Locale.ROOT)]
    }

    /**
     * Splits an optional namespace prefix from a PrefixIndex / AllPages subpath such as
     * `"模板:导航"` -> `(10, "导航")`, returning `null` if no recognized namespace prefix is present.
     */
    fun splitPrefixedTitle(raw: String): Pair<Int, String>? {
        val cleaned = raw.trim().replace('_', ' ')
        val colonIdx = cleaned.indexOf(':')
        if (colonIdx <= 0) return null
        val prefix = cleaned.substring(0, colonIdx).trim()
        val remainder = cleaned.substring(colonIdx + 1).trim()
        val nsId = NAME_ALIASES[prefix.lowercase(Locale.ROOT)] ?: return null
        return nsId to remainder
    }
}
