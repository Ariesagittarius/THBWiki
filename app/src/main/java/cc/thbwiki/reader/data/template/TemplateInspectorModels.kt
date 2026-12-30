package cc.thbwiki.reader.data.template

import androidx.compose.runtime.Immutable
import cc.thbwiki.reader.data.editor.TemplateDataSchema
import cc.thbwiki.reader.data.editor.TemplateParamInfo
import cc.thbwiki.reader.data.lua.analysis.LuaModuleAnalysisReport
import cc.thbwiki.reader.data.model.WikiBlock
import cc.thbwiki.reader.data.model.WikiFootnote

enum class TemplateBrowserFilter(val label: String, val shortLabel: String) {
    ALL("全部模板", "全部"),
    LUA("Lua 驱动", "Lua"),
    INFOBOX("信息模板", "信息框"),
    TEMPLATE_DATA("有 TemplateData", "TD")
}

@Immutable
data class TemplateBrowserItem(
    val name: String,
    val fullTitle: String,
    val description: String = "",
    val isLuaDriven: Boolean = false,
    val hasTemplateData: Boolean = false,
    val isInfobox: Boolean = false,
    val pageId: Int = 0
)

@Immutable
data class TemplateBrowserPage(
    val items: List<TemplateBrowserItem>,
    val nextContinue: String? = null
)

enum class TemplateMetadataSource(val label: String) {
    TEMPLATE_DATA("TD"),
    DOC("文档"),
    WIKITEXT("源码"),
    LUA("Lua")
}

enum class TemplateParamNecessity(val label: String) {
    REQUIRED("必填"),
    SUGGESTED("推荐"),
    CONDITIONAL("条件分支"),
    OPTIONAL("可选"),
    DEPRECATED("废弃")
}

/**
 * Explicit confidence level for statically analyzed template metadata so uncertain heuristics
 * (e.g., unknown THBWiki parser functions or complex expressions) are never presented to editors
 * as guaranteed facts.
 */
enum class TemplateInferenceConfidence(val label: String) {
    CONFIRMED("确定"),
    INFERRED("推断"),
    UNKNOWN("未知")
}

enum class TemplateParamTypeHint(val label: String, val templateDataType: String) {
    STRING("文本", "string"),
    NUMBER("数值", "number"),
    DATE("日期", "date"),
    FILE("文件", "wiki-file-name"),
    CATEGORY("分类", "wiki-page-name"),
    WIKI_PAGE("词条", "wiki-page-name"),
    URL("链接", "url"),
    SMW_PROPERTY("SMW 属性", "string"),
    LIST("列表", "string"),
    BOOLEAN("布尔", "boolean"),
    COLOR("颜色", "string")
}

enum class TemplateArrayLoopKind(val label: String) {
    ARRAYMAP("#arraymap"),
    MULTIMAP("#multimap"),
    COUNTMAP("#countmap"),
    ARRAYDEFINE("#arraydefine"),
    ARRAYPRINT("#arrayprint")
}

enum class ParamDependencyKind(
    val label: String,
    val shortLabel: String
) {
    GUARDS("条件控制", "条件"),
    FALLBACK("默认值回退", "回退"),
    VAR_FLOW("页面变量传递", "变量"),
    DERIVES("派生计算", "派生")
}

/**
 * Directed static dependency edge between two template parameters extracted strictly from
 * verifiable AST structures (never fabricated from opaque THBWiki parser functions or Lua).
 */
@Immutable
data class ParamDependencyEdge(
    val fromParam: String,
    val toParam: String,
    val kind: ParamDependencyKind,
    val viaVariable: String? = null,
    val viaConstruct: String? = null,
    val confidence: TemplateInferenceConfidence = TemplateInferenceConfidence.CONFIRMED
)

enum class TemplateFlowEndpointKind {
    PARAM,
    VARIABLE,
    SUBTEMPLATE,
    LUA_MODULE,
    SMW_PROPERTY
}

enum class TemplateParserFunctionCategory(val label: String) {
    CONTROL("条件"),
    VARIABLE("变量"),
    LOOP("循环"),
    SMW("SMW"),
    LUA("Lua"),
    STYLE("样式"),
    UTILITY("工具"),
    OTHER("其他")
}

@Immutable
data class TemplateParserFunctionUsage(
    val name: String,
    val hasHash: Boolean,
    val category: TemplateParserFunctionCategory,
    val callCount: Int = 1,
    val sampleFirstArg: String? = null,
    val isKnown: Boolean = true
) {
    val bareName: String get() = name.removePrefix("#")
}

/**
 * Directed data-flow link across template layers (parameter -> page variable -> dependent parameter
 * -> subtemplate / SMW output) backing the Structure tab layered DAG visualization.
 */
@Immutable
data class TemplateDataFlowLink(
    val fromKind: TemplateFlowEndpointKind,
    val fromName: String,
    val toKind: TemplateFlowEndpointKind,
    val toName: String,
    val viaConstruct: String? = null,
    val confidence: TemplateInferenceConfidence = TemplateInferenceConfidence.CONFIRMED
)

@Immutable
data class InspectedTemplateParam(
    val name: String,
    val aliases: List<String> = emptyList(),
    val label: String = "",
    val description: String = "",
    val necessity: TemplateParamNecessity = TemplateParamNecessity.OPTIONAL,
    val isPositional: Boolean = false,
    val isDeprecated: Boolean = false,
    val isDynamicExpanded: Boolean = false,
    val isDynamicKey: Boolean = false,
    val dynamicPattern: String? = null,
    val dynamicDomain: List<String> = emptyList(),
    val indexedGroupKey: String? = null,
    val defaultValue: String? = null,
    val example: String? = null,
    val enumValues: List<String> = emptyList(),
    val isList: Boolean = false,
    val listDelimiter: String? = null,
    val typeHints: Set<TemplateParamTypeHint> = emptySet(),
    val smwProperties: List<String> = emptyList(),
    val relatedVariables: List<String> = emptyList(),
    val sources: Set<TemplateMetadataSource> = emptySet(),
    val rawTemplateDataType: String? = null,
    val confidence: TemplateInferenceConfidence = TemplateInferenceConfidence.CONFIRMED,
    val necessityConfidence: TemplateInferenceConfidence = TemplateInferenceConfidence.CONFIRMED,
    val defaultValueConfidence: TemplateInferenceConfidence = TemplateInferenceConfidence.UNKNOWN,
    val delimiterConfidence: TemplateInferenceConfidence = TemplateInferenceConfidence.UNKNOWN
) {
    val primaryTypeHint: TemplateParamTypeHint?
        get() = typeHints.firstOrNull { it != TemplateParamTypeHint.STRING }
            ?: typeHints.firstOrNull()

    val isLuaSourced: Boolean
        get() = TemplateMetadataSource.LUA in sources

    val hasSmw: Boolean
        get() = smwProperties.isNotEmpty() || TemplateParamTypeHint.SMW_PROPERTY in typeHints

    val usesPageVariable: Boolean
        get() = relatedVariables.isNotEmpty()
}

@Immutable
data class TemplateIndexedParamGroup(
    val groupKey: String,
    val prefix: String,
    val suffix: String,
    val indices: List<Int>,
    val memberNames: List<String>,
    val isDynamicExpanded: Boolean = false,
    val dynamicPattern: String? = null
)

@Immutable
data class TemplateDynamicParamFamily(
    val pattern: String,
    val placeholder: String,
    val domainValues: List<String>,
    val expandedNames: List<String>,
    val compactLabel: String,
    val source: TemplateMetadataSource = TemplateMetadataSource.WIKITEXT
)

@Immutable
data class TemplateSubtemplateCall(
    val name: String,
    val fullTitle: String,
    val callCount: Int = 1
)

@Immutable
data class TemplateLuaInvocation(
    val moduleName: String,
    val fullModuleTitle: String,
    val functionName: String,
    val explicitArgs: List<String> = emptyList(),
    val passedParams: List<String> = emptyList(),
    val hasLoadedSource: Boolean = false
)

@Immutable
data class TemplateVariableUsage(
    val name: String,
    val readCount: Int = 0,
    val writeCount: Int = 0,
    val sources: Set<TemplateMetadataSource> = emptySet()
)

@Immutable
data class TemplateArrayLoopInfo(
    val kind: TemplateArrayLoopKind,
    val targetOrKey: String,
    val delimiter: String = "",
    val placeholder: String = "",
    val staticItems: List<String> = emptyList(),
    val boundParam: String? = null
)

@Immutable
data class TemplateSmwPropertyUsage(
    val propertyName: String,
    val sourceParams: List<String> = emptyList(),
    val viaSet: Boolean = false
)

@Immutable
data class LuaStaticTableHint(
    val moduleName: String,
    val tableName: String,
    val keys: List<String>,
    val boundParam: String? = null
)

@Immutable
data class TemplateInspectionReport(
    val templateName: String,
    val fullTitle: String,
    val description: String = "",
    val params: List<InspectedTemplateParam> = emptyList(),
    val indexedGroups: List<TemplateIndexedParamGroup> = emptyList(),
    val dynamicFamilies: List<TemplateDynamicParamFamily> = emptyList(),
    val subtemplates: List<TemplateSubtemplateCall> = emptyList(),
    val parserFunctions: List<TemplateParserFunctionUsage> = emptyList(),
    val luaInvocations: List<TemplateLuaInvocation> = emptyList(),
    val luaModuleReports: Map<String, LuaModuleAnalysisReport> = emptyMap(),
    val variables: List<TemplateVariableUsage> = emptyList(),
    val arrayLoops: List<TemplateArrayLoopInfo> = emptyList(),
    val smwProperties: List<TemplateSmwPropertyUsage> = emptyList(),
    val luaStaticTables: List<LuaStaticTableHint> = emptyList(),
    val callSkeleton: String = "",
    val docSourceTitle: String? = null,
    val docWikitextUsed: String = "",
    val rawBodyWikitext: String = "",
    val rawWikitext: String = "",
    val luaSources: Map<String, String> = emptyMap(),
    val hasTemplateData: Boolean = false,
    val hasLua: Boolean = false,
    val isRedirect: Boolean = false,
    val redirectTarget: String? = null,
    val unknownParserFunctions: List<String> = emptyList(),
    val dependencies: List<ParamDependencyEdge> = emptyList(),
    val dataFlowLinks: List<TemplateDataFlowLink> = emptyList()
) {
    /**
     * Converts this static/fused inspection report into an editor-compatible [TemplateDataSchema]
     * so `EditorIntelligenceRepository` can seamlessly power parameter completion for templates
     * without official MediaWiki TemplateData.
     */
    fun toTemplateDataSchema(): TemplateDataSchema {
        val mappedParams = params
            .filterNot { it.isDynamicKey }
            .map { p ->
                val resolvedType = p.rawTemplateDataType?.takeIf { it.isNotBlank() }
                    ?: p.primaryTypeHint?.templateDataType
                    ?: "string"
                val conciseDesc = buildString {
                    if (p.description.isNotBlank()) {
                        append(p.description)
                    } else {
                        val parts = mutableListOf<String>()
                        if (p.enumValues.isNotEmpty()) {
                            val preview = p.enumValues.take(5).joinToString("/")
                            parts += if (p.enumValues.size > 5) "可选: $preview…" else "可选: $preview"
                        }
                        if (p.isList) {
                            parts += if (!p.listDelimiter.isNullOrBlank()) {
                                "列表（${p.listDelimiter}分隔）"
                            } else {
                                "列表"
                            }
                        }
                        if (p.smwProperties.isNotEmpty()) {
                            parts += "SMW: ${p.smwProperties.take(2).joinToString("、")}"
                        } else {
                            p.primaryTypeHint?.takeIf {
                                it != TemplateParamTypeHint.STRING && it != TemplateParamTypeHint.LIST
                            }?.let { parts += it.label }
                        }
                        if (p.defaultValue != null) {
                            parts += "默认: ${p.defaultValue}"
                        }
                        if (p.isDynamicExpanded && !p.indexedGroupKey.isNullOrBlank()) {
                            parts += "展开组 ${p.indexedGroupKey}"
                        }
                        append(parts.joinToString(" · "))
                    }
                }
                TemplateParamInfo(
                    name = p.name,
                    aliases = p.aliases,
                    label = p.label,
                    description = conciseDesc,
                    type = resolvedType,
                    defaultValue = p.defaultValue,
                    example = p.example,
                    required = p.necessity == TemplateParamNecessity.REQUIRED,
                    suggested = p.necessity == TemplateParamNecessity.SUGGESTED,
                    deprecated = p.isDeprecated || p.necessity == TemplateParamNecessity.DEPRECATED,
                    listDelimiter = p.listDelimiter,
                    enumValues = p.enumValues,
                    confidenceLabel = if (p.confidence == TemplateInferenceConfidence.CONFIRMED) null else p.confidence.label
                )
            }
        return TemplateDataSchema(
            title = fullTitle,
            description = description,
            params = mappedParams,
            paramOrder = mappedParams.map { it.name }
        )
    }
}

@Immutable
data class InspectedTemplateBundle(
    val report: TemplateInspectionReport,
    val docBlocks: List<WikiBlock> = emptyList(),
    val docFootnotes: Map<String, WikiFootnote> = emptyMap()
)
