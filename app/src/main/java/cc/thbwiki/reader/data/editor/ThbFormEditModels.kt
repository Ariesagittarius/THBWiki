package cc.thbwiki.reader.data.editor

import androidx.compose.runtime.Immutable
import kotlinx.serialization.Serializable

/**
 * Grouping for official THBWiki page framework templates (`模板:页面模板/...` / `分类:页面插入模板`).
 */
@Serializable
enum class ThbBoilerplateGroup(val label: String) {
    DOUJIN_WORKS("同人作品"),
    CHARACTERS_PEOPLE("角色与人物"),
    OFFICIAL_DATA("官方与资料"),
    LYRICS_DIALOGUE("歌词与对话"),
    EVENTS_LISTS("活动与列表")
}

/**
 * A single official THBWiki page framework template (`模板:页面模板/<name>`).
 */
@Immutable
@Serializable
data class ThbPageBoilerplateEntry(
    val name: String,
    val fullTitle: String,
    val group: ThbBoilerplateGroup,
    val recommendedNamespaceId: Int = 0,
    val linkedCategories: List<String> = emptyList()
)

@Immutable
@Serializable
data class CachedBoilerplateCatalog(
    val entries: List<ThbPageBoilerplateEntry>,
    val fetchedAtMs: Long = 0L,
    val isFallback: Boolean = false
)

/**
 * A single parameter or category editing hint parsed from THBWiki `MediaWiki:Edit-hint-definition`
 * (Form Edit Extension 0.7.2).
 */
@Immutable
@Serializable
data class ThbEditHintRule(
    val section: String,
    val paramName: String,
    val hintText: String,
    val categories: Set<String> = emptySet(),
    val supportsNumberedSuffix: Boolean = false,
    val cssClass: String = "edit-tip"
) {
    val isCategoryGeneralHint: Boolean
        get() = paramName.isEmpty()
}

@Immutable
@Serializable
data class ThbEditHintIndex(
    val rules: List<ThbEditHintRule> = emptyList(),
    val fetchedAtMs: Long = 0L
)

/**
 * A rule from THBWiki `MediaWiki:Suggest-definition` mapping a category/template/parameter
 * to a live `MediaWiki:Suggest-list-<listName>` definition or dynamic extraction (`get=`).
 */
@Immutable
@Serializable
data class ThbSuggestRule(
    val targetTemplate: String? = null,
    val targetParam: String? = null,
    val listName: String,
    val categories: Set<String> = emptySet(),
    val separator: String? = null,
    val numberPlaceholder: String? = null,
    val numberStart: Int = 1,
    val isFullMatch: Boolean = false,
    val isAjax: Boolean = false,
    val isRaw: Boolean = false,
    val limit: Int? = null,
    val getFromParams: List<String> = emptyList(),
    val splitDelimiter: String? = null
) {
    val isInitialSnippetRule: Boolean
        get() = targetTemplate == null && targetParam == null

    val isTemplateParamListRule: Boolean
        get() = !targetTemplate.isNullOrBlank() && targetParam == null

    val isParamValueRule: Boolean
        get() = !targetParam.isNullOrBlank()
}

@Immutable
@Serializable
data class ThbSuggestIndex(
    val rules: List<ThbSuggestRule> = emptyList(),
    val fetchedAtMs: Long = 0L
)

/**
 * A parsed entry inside `MediaWiki:Suggest-list-<name>`.
 */
@Immutable
@Serializable
data class ThbSuggestListEntry(
    val display: String,
    val insertValue: String,
    val aliases: List<String> = emptyList(),
    val requiredExistingParams: Set<String> = emptySet(),
    val forbiddenExistingParams: Set<String> = emptySet()
)

/**
 * A concrete, ready-to-insert suggestion evaluated against the current cursor & wikitext state.
 */
@Immutable
data class ThbResolvedSuggestion(
    val displayLabel: String,
    val insertText: String,
    val detail: String = "",
    val replaceStart: Int = -1,
    val replaceEnd: Int = -1,
    val sourceListName: String = ""
)

/**
 * Unified Form Edit Extension assist snapshot at the current cursor position.
 */
@Immutable
data class ThbActiveFormAssist(
    val inferredCategories: Set<String> = emptySet(),
    val activeParamName: String? = null,
    val activeParamHint: ThbEditHintRule? = null,
    val categoryGeneralHint: ThbEditHintRule? = null,
    val valueSuggestions: List<ThbResolvedSuggestion> = emptyList(),
    val matchedSuggestListName: String? = null,
    val valueSeparator: String? = null
) {
    val hasHint: Boolean
        get() = activeParamHint != null || categoryGeneralHint != null

    val hasValueSuggestions: Boolean
        get() = valueSuggestions.isNotEmpty()
}
