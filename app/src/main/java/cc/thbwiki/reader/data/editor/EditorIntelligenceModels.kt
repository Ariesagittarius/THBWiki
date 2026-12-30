package cc.thbwiki.reader.data.editor

import androidx.compose.runtime.Immutable
import kotlinx.serialization.Serializable

@Immutable
@Serializable
data class WikitextSiteInfo(
    val extensionTags: Set<String>,
    val functionHooks: Set<String>,
    val magicWords: Set<String>,
    val interwikiPrefixes: Set<String> = emptySet(),
    val fetchedAtMs: Long = 0L,
    val isFromFallback: Boolean = false
) {
    companion object {
        val BUILTIN_FALLBACK = WikitextSiteInfo(
            extensionTags = setOf(
                "pre", "nowiki", "gallery", "indicator", "poem", "ref", "references",
                "syntaxhighlight", "source", "math", "tabber", "tabs", "templatestyles",
                "translate", "tvar", "charinsert", "categorytree", "score", "timeline",
                "hiero", "imagemap", "inputbox", "section", "spoiler", "noinclude",
                "includeonly", "onlyinclude"
            ),
            functionHooks = setOf(
                "ns", "nse", "urlencode", "lcfirst", "ucfirst", "lc", "uc",
                "localurl", "fullurl", "canonicalurl", "filepath", "formatnum",
                "grammar", "gender", "plural", "int", "padleft", "padright",
                "anchorencode", "defaultsort", "displaytitle", "pagesincategory",
                "pagesize", "protectionlevel", "if", "ifeq", "ifexpr", "ifexist",
                "iferror", "switch", "expr", "time", "timel", "rel2abs", "titleparts",
                "len", "pos", "rpos", "sub", "count", "replace", "explode",
                "urldecode", "tag", "invoke", "ask", "show", "set",
                "set_recurring_event", "declare", "subobject", "concept", "info",
                "var", "vardefine", "vardefineecho", "var_final", "widget", "urlget"
            ),
            magicWords = setOf(
                "__NOTOC__", "__TOC__", "__FORCETOC__", "__NOEDITSECTION__",
                "__NOINDEX__", "__INDEX__", "__NEWSECTIONLINK__", "__NONEWSECTIONLINK__",
                "__HIDDENCAT__", "__STATICREDIRECT__", "__NOGALLERY__", "__DISAMBIG__",
                "__LYRICS__", "__DIALOGUE__", "__OMAKE__", "__OMAKETXT__",
                "SITENAME", "PAGENAME", "FULLPAGENAME", "BASEPAGENAME", "SUBPAGENAME",
                "NAMESPACE", "CURRENTYEAR", "CURRENTMONTH", "CURRENTDAY"
            ),
            interwikiPrefixes = setOf(
                "en", "ja", "zh", "wikipedia", "w", "commons", "thb", "touhouwiki",
                "nicovideo", "pixiv", "bilibili"
            ),
            fetchedAtMs = 0L,
            isFromFallback = true
        )
    }
}

@Immutable
data class TemplateCompletionCandidate(
    val name: String,
    val fullTitle: String,
    val description: String = ""
)

@Immutable
data class TemplateParamInfo(
    val name: String,
    val aliases: List<String> = emptyList(),
    val label: String = "",
    val description: String = "",
    val type: String = "string",
    val defaultValue: String? = null,
    val example: String? = null,
    val required: Boolean = false,
    val suggested: Boolean = false,
    val deprecated: Boolean = false,
    val isAlreadyFilled: Boolean = false,
    val listDelimiter: String? = null,
    val enumValues: List<String> = emptyList(),
    val confidenceLabel: String? = null
)

@Immutable
data class TemplateDataSchema(
    val title: String,
    val description: String = "",
    val params: List<TemplateParamInfo>,
    val paramOrder: List<String> = emptyList()
)

@Immutable
data class WikiLinkSuggestion(
    val title: String,
    val displayTitle: String,
    val description: String = "",
    val thumbnailUrl: String? = null,
    val namespaceId: Int = 0,
    val isFile: Boolean = false
)

@Immutable
data class CategorySuggestion(
    val name: String,
    val size: Int? = null
)

@Immutable
sealed interface EditorCompletionItem {
    @Immutable
    data class TemplateItem(val candidate: TemplateCompletionCandidate) : EditorCompletionItem

    @Immutable
    data class TemplateParamItem(val param: TemplateParamInfo) : EditorCompletionItem

    @Immutable
    data class LinkItem(val suggestion: WikiLinkSuggestion) : EditorCompletionItem

    @Immutable
    data class CategoryItem(val suggestion: CategorySuggestion) : EditorCompletionItem

    @Immutable
    data class ParserFunctionItem(
        val name: String,
        val hasHashPrefix: Boolean = true,
        val summary: String = "",
        val syntax: String = "",
        val docEntry: ParserFunctionDocEntry? = null
    ) : EditorCompletionItem
}

@Immutable
data class LinkDiagnosticResult(
    val missingTitles: Set<String>
)
