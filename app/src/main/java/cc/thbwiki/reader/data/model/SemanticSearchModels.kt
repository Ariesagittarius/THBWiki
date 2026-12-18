package cc.thbwiki.reader.data.model

import kotlinx.serialization.Serializable
import java.util.UUID

/**
 * CirrusSearch namespace scopes for full-text search.
 */
enum class CirrusSearchScope(
    val id: String,
    val label: String,
    val namespaces: String
) {
    ALL("all", "全部", "0|506|508|512"),
    MAIN("main", "词条", "0"),
    LYRICS("lyrics", "歌词", "512"),
    DIALOGUE("dialogue", "对话", "508"),
    OMAKE("omake", "附带文档", "506"),
    CATEGORY("category", "分类", "14")
}

/**
 * Semantic MediaWiki (SMW) comparison operators supported by THBWiki's action=ask.
 */
@Serializable
enum class SmwOperator(
    val shortLabel: String,
    val label: String,
    val requiresValue: Boolean = true
) {
    EQUALS("=", "等于", true),
    CONTAINS("包含", "模糊包含", true),
    GTE("≥", "不小于", true),
    LTE("≤", "不大于", true),
    EXISTS("存在", "任意非空", false)
}

@Serializable
data class SmwFilterCondition(
    val id: String = UUID.randomUUID().toString(),
    val property: String,
    val operator: SmwOperator = SmwOperator.EQUALS,
    val value: String = "",
    val values: List<String> = emptyList()
) {
    /**
     * Normalized non-blank values supporting both legacy single-value presets and multi-value OR logic.
     */
    fun effectiveValues(): List<String> {
        val multi = values.map { it.trim() }.filter { it.isNotBlank() }.distinct()
        if (multi.isNotEmpty()) return multi
        val single = value.trim()
        return if (single.isNotBlank()) listOf(single) else emptyList()
    }

    fun displayValueSummary(): String {
        val vals = effectiveValues()
        return when {
            vals.isEmpty() -> ""
            vals.size == 1 -> vals.first()
            vals.size == 2 -> "${vals[0]} 或 ${vals[1]}"
            else -> "${vals[0]} / ${vals[1]} +${vals.size - 2}"
        }
    }

    fun isValid(): Boolean {
        if (property.isBlank()) return false
        return !operator.requiresValue || effectiveValues().isNotEmpty()
    }

    fun toAskClause(): String? {
        val prop = sanitizeSmwToken(property)
        if (prop.isBlank()) return null
        val vals = effectiveValues().map { sanitizeSmwValue(it) }.filter { it.isNotBlank() }
        return when (operator) {
            SmwOperator.EXISTS -> "[[$prop::+]]"
            SmwOperator.EQUALS -> {
                if (vals.isEmpty()) null else "[[$prop::${vals.joinToString("||")}]]"
            }
            SmwOperator.CONTAINS -> {
                if (vals.isEmpty()) null else "[[$prop::${vals.joinToString("||") { "~*$it*" }}]]"
            }
            SmwOperator.GTE -> {
                val first = vals.firstOrNull() ?: return null
                "[[$prop::>=$first]]"
            }
            SmwOperator.LTE -> {
                val first = vals.firstOrNull() ?: return null
                "[[$prop::<=$first]]"
            }
        }
    }

    companion object {
        private fun sanitizeSmwToken(raw: String): String =
            raw.trim().replace("[", "").replace("]", "").replace("|", "").replace("::", "")

        private fun sanitizeSmwValue(raw: String): String =
            raw.trim().replace("[", "").replace("]", "").replace("|", "")
    }
}

/**
 * Decoupled request payload for pivoting from an Article's semantic attribute(s) into SMW Search.
 */
data class SmwPivotRequest(
    val sourceTitle: String,
    val conditions: List<SmwFilterCondition>,
    val templateId: String? = null
)

/**
 * Human-readable semantic property & values attached to a single THBWiki subject (via action=browsebysubject).
 */
data class SubjectSemanticProperty(
    val property: String,
    val values: List<String>
)

data class SmwQuerySpec(
    val templateId: String? = null,
    val baseConditions: List<SmwFilterCondition> = emptyList(),
    val userConditions: List<SmwFilterCondition> = emptyList(),
    val printouts: List<String> = emptyList(),
    val sortProperty: String? = null,
    val sortDesc: Boolean = true,
    val limit: Int = 20,
    val offset: Int = 0
) {
    /**
     * Compiles this structured spec into a valid THBWiki `action=ask` query string.
     */
    fun toAskQueryString(): String {
        val effectiveConditions = buildList {
            // Avoid duplicating a base EXISTS condition if the user already constrained the same property
            val userProps = userConditions.mapNotNull {
                if (it.isValid()) it.property.trim() else null
            }.toSet()
            baseConditions.forEach { base ->
                if (base.isValid()) {
                    if (base.operator == SmwOperator.EXISTS && base.property.trim() in userProps) {
                        return@forEach
                    }
                    add(base)
                }
            }
            userConditions.forEach { cond ->
                if (cond.isValid()) add(cond)
            }
        }

        val conditionStr = effectiveConditions.mapNotNull { it.toAskClause() }.joinToString("")
        if (conditionStr.isBlank()) return ""

        val effectivePrintouts = buildList {
            addAll(printouts)
            // Always surface any user-queried properties in results too
            userConditions.forEach { cond ->
                val p = cond.property.trim()
                if (p.isNotBlank() && p !in this) add(p)
            }
        }.distinct().take(8)

        val parts = mutableListOf(conditionStr)
        effectivePrintouts.forEach { p -> parts.add("?$p") }
        parts.add("limit=${limit.coerceIn(1, 50)}")
        if (offset > 0) parts.add("offset=$offset")
        if (!sortProperty.isNullOrBlank()) {
            parts.add("sort=${sortProperty.trim()}")
            parts.add("order=${if (sortDesc) "desc" else "asc"}")
        }
        return parts.joinToString("|")
    }
}

data class SmwResultItem(
    val fullKey: String,
    val pageTitle: String,
    val subobjectAnchor: String?,
    val displayTitle: String,
    val fullUrl: String,
    val printouts: Map<String, List<String>>
)

data class SmwQueryResponse(
    val items: List<SmwResultItem>,
    val nextOffset: Int?,
    val queryTimeSec: Float?,
    val rawAskQuery: String
)

@Serializable
data class SavedSmwPreset(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val templateId: String? = null,
    val conditions: List<SmwFilterCondition>,
    val printouts: List<String> = emptyList(),
    val sortProperty: String? = null,
    val sortDesc: Boolean = true,
    val createdAt: Long = System.currentTimeMillis()
)

data class SmwPropertyGroup(
    val title: String,
    val properties: List<String>
)

data class SmwSearchTemplate(
    val id: String,
    val name: String,
    val subtitle: String,
    val baseConditions: List<SmwFilterCondition>,
    val starterConditions: List<SmwFilterCondition>,
    val suggestedProperties: List<String>,
    val defaultPrintouts: List<String>,
    val defaultSort: String?,
    val defaultSortDesc: Boolean = true,
    val sortOptions: List<String>
)

object SmwSearchCatalog {
    val propertyGroups: List<SmwPropertyGroup> = listOf(
        SmwPropertyGroup(
            title = "同人音乐",
            properties = listOf(
                "专辑名称", "专辑风格", "发售年份", "发售日期", "发售展会",
                "曲目原曲", "曲目名称", "编曲", "演唱", "作词", "作曲", "曲目类型"
            )
        ),
        SmwPropertyGroup(
            title = "角色与官方",
            properties = listOf(
                "角色中文名", "角色日文名", "角色初登场作品", "角色登场作品数",
                "原曲名称", "原曲首发作品", "官方游戏编号"
            )
        ),
        SmwPropertyGroup(
            title = "游戏与同人志",
            properties = listOf(
                "软件名称", "运行平台", "游戏类型", "软件类型", "制作方",
                "同人志名称", "同人志类型", "同人志登场人物", "年龄限制"
            )
        ),
        SmwPropertyGroup(
            title = "社团与展会",
            properties = listOf(
                "社团名称", "社团作品类别", "社团状态", "社团地区", "社团成立年份",
                "展会名称", "展会日期", "展会城市", "展会地区", "出品方"
            )
        )
    )

    val templates: List<SmwSearchTemplate> = listOf(
        SmwSearchTemplate(
            id = "custom",
            name = "自由构建",
            subtitle = "任意组合 THBWiki 的 217 项 SMW 语义属性",
            baseConditions = emptyList(),
            starterConditions = emptyList(),
            suggestedProperties = listOf(
                "专辑风格", "曲目原曲", "编曲", "角色初登场作品",
                "运行平台", "同人志类型", "社团作品类别", "发售年份"
            ),
            defaultPrintouts = emptyList(),
            defaultSort = null,
            defaultSortDesc = true,
            sortOptions = listOf("发售日期", "发售年份", "角色登场作品数", "展会日期", "社团成立年份")
        ),
        SmwSearchTemplate(
            id = "album",
            name = "同人专辑",
            subtitle = "按曲风、年份、发售展会与年龄限制筛选",
            baseConditions = listOf(
                SmwFilterCondition(id = "base_album", property = "专辑名称", operator = SmwOperator.EXISTS)
            ),
            starterConditions = listOf(
                SmwFilterCondition(id = "st_album_style", property = "专辑风格", operator = SmwOperator.EQUALS, value = "Rock")
            ),
            suggestedProperties = listOf("专辑风格", "发售年份", "发售展会", "出品方", "年龄限制", "发售日期"),
            defaultPrintouts = listOf("专辑名称", "发售日期", "发售展会", "专辑风格", "出品方"),
            defaultSort = "发售日期",
            defaultSortDesc = true,
            sortOptions = listOf("发售日期", "发售年份", "专辑音轨数")
        ),
        SmwSearchTemplate(
            id = "track",
            name = "单曲 / 原曲",
            subtitle = "按原曲、编曲、演唱、作词反查专辑音轨",
            baseConditions = emptyList(),
            starterConditions = listOf(
                SmwFilterCondition(id = "st_track_orig", property = "曲目原曲", operator = SmwOperator.EQUALS, value = "U.N.Owen就是她吗？")
            ),
            suggestedProperties = listOf("曲目原曲", "编曲", "演唱", "作词", "曲目类型", "曲目名称", "曲目语言"),
            defaultPrintouts = listOf("曲目名称", "曲目原曲", "编曲", "演唱", "作词"),
            defaultSort = null,
            defaultSortDesc = true,
            sortOptions = listOf("曲目名称", "曲目音轨号")
        ),
        SmwSearchTemplate(
            id = "character",
            name = "角色",
            subtitle = "按初登场作品与登场次数检索角色",
            baseConditions = listOf(
                SmwFilterCondition(id = "base_char", property = "角色中文名", operator = SmwOperator.EXISTS)
            ),
            starterConditions = listOf(
                SmwFilterCondition(id = "st_char_debut", property = "角色初登场作品", operator = SmwOperator.EQUALS, value = "东方红魔乡")
            ),
            suggestedProperties = listOf("角色初登场作品", "角色登场作品数", "角色中文名", "角色日文名"),
            defaultPrintouts = listOf("角色中文名", "角色日文名", "角色初登场作品", "角色登场作品数"),
            defaultSort = "角色登场作品数",
            defaultSortDesc = true,
            sortOptions = listOf("角色登场作品数", "角色中文名")
        ),
        SmwSearchTemplate(
            id = "game",
            name = "同人游戏",
            subtitle = "按平台、游戏类型、制作方与发售时间筛选",
            baseConditions = listOf(
                SmwFilterCondition(id = "base_game", property = "软件名称", operator = SmwOperator.EXISTS)
            ),
            starterConditions = listOf(
                SmwFilterCondition(id = "st_game_plat", property = "运行平台", operator = SmwOperator.EQUALS, value = "Windows")
            ),
            suggestedProperties = listOf("运行平台", "游戏类型", "软件类型", "制作方", "年龄限制", "发售日期"),
            defaultPrintouts = listOf("软件名称", "制作方", "发售日期", "游戏类型", "运行平台", "年龄限制"),
            defaultSort = "发售日期",
            defaultSortDesc = true,
            sortOptions = listOf("发售日期", "软件名称")
        ),
        SmwSearchTemplate(
            id = "doujinshi",
            name = "同人志",
            subtitle = "按登场人物、类型与分级检索书籍作品",
            baseConditions = listOf(
                SmwFilterCondition(id = "base_dj", property = "同人志名称", operator = SmwOperator.EXISTS)
            ),
            starterConditions = listOf(
                SmwFilterCondition(id = "st_dj_type", property = "同人志类型", operator = SmwOperator.EQUALS, value = "漫画")
            ),
            suggestedProperties = listOf("同人志类型", "同人志登场人物", "出品方", "年龄限制", "发售日期"),
            defaultPrintouts = listOf("同人志名称", "同人志类型", "同人志登场人物", "发售日期", "年龄限制"),
            defaultSort = "发售日期",
            defaultSortDesc = true,
            sortOptions = listOf("发售日期", "同人志名称")
        ),
        SmwSearchTemplate(
            id = "circle",
            name = "社团",
            subtitle = "按作品类别、活动状态、地区与成立年份筛选",
            baseConditions = listOf(
                SmwFilterCondition(id = "base_circle", property = "社团名称", operator = SmwOperator.EXISTS)
            ),
            starterConditions = listOf(
                SmwFilterCondition(id = "st_circle_cat", property = "社团作品类别", operator = SmwOperator.EQUALS, value = "同人音乐")
            ),
            suggestedProperties = listOf("社团作品类别", "社团状态", "社团地区", "社团成立年份"),
            defaultPrintouts = listOf("社团名称", "社团状态", "社团地区", "社团成立年份", "社团作品类别"),
            defaultSort = null,
            defaultSortDesc = true,
            sortOptions = listOf("社团成立年份", "社团名称")
        ),
        SmwSearchTemplate(
            id = "event",
            name = "展会",
            subtitle = "按展会地区、城市与举办日期检索线下活动",
            baseConditions = listOf(
                SmwFilterCondition(id = "base_event", property = "展会日期", operator = SmwOperator.EXISTS)
            ),
            starterConditions = emptyList(),
            suggestedProperties = listOf("展会日期", "展会城市", "展会地区", "展会系列", "展会名称"),
            defaultPrintouts = listOf("展会名称", "展会日期", "展会城市", "展会地区"),
            defaultSort = "展会日期",
            defaultSortDesc = true,
            sortOptions = listOf("展会日期", "展会名称")
        )
    )

    fun findTemplate(id: String?): SmwSearchTemplate =
        templates.firstOrNull { it.id == id } ?: templates.first()
}
