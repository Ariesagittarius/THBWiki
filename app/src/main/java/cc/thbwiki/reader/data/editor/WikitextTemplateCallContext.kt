package cc.thbwiki.reader.data.editor

import androidx.compose.runtime.Immutable
import cc.thbwiki.reader.data.template.InspectedTemplateParam
import cc.thbwiki.reader.data.template.TemplateInferenceConfidence
import cc.thbwiki.reader.data.template.TemplateInspectionReport
import cc.thbwiki.reader.data.template.TemplateParamNecessity
import cc.thbwiki.reader.data.template.WikitextAstNode
import cc.thbwiki.reader.data.template.WikitextAstParser
import cc.thbwiki.reader.data.template.WikitextTemplateAnalyzer

@Immutable
data class ProvidedTemplateParam(
    val rawKey: String,
    val isPositional: Boolean,
    val valueText: String,
    val entryStart: Int,
    val entryEnd: Int,
    val valueStart: Int,
    val valueEnd: Int
)

/**
 * Pure Kotlin representation of the innermost `{{模板名|...}}` call enclosing the editor cursor.
 * Works regardless of whether the cursor is on the template name, parameter key, or parameter value.
 */
@Immutable
data class ActiveTemplateCallContext(
    val templateName: String,
    val callStart: Int,
    val callEnd: Int,
    val isClosed: Boolean,
    val providedParams: List<ProvidedTemplateParam>,
    val activeParam: ProvidedTemplateParam?,
    val cursorInValue: Boolean,
    val insertNewParamOffset: Int,
    val isMultiline: Boolean
)

@Immutable
data class FilledTemplateParamSemantic(
    val provided: ProvidedTemplateParam,
    val meta: InspectedTemplateParam?,
    val isDuplicate: Boolean,
    val isDeprecated: Boolean
)

/**
 * Evaluated real-time semantic summary fusing [ActiveTemplateCallContext] with static/TemplateData
 * [TemplateInspectionReport] for editor `signatureHelp` / `hover` / `inlayHints` UI.
 */
@Immutable
data class TemplateCallSemanticSummary(
    val context: ActiveTemplateCallContext,
    val report: TemplateInspectionReport?,
    val isLoading: Boolean,
    val missingRequired: List<InspectedTemplateParam>,
    val missingSuggested: List<InspectedTemplateParam>,
    val deprecatedUsed: List<FilledTemplateParamSemantic>,
    val duplicateKeys: List<String>,
    val activeParamMeta: InspectedTemplateParam?,
    val filledSemantics: List<FilledTemplateParamSemantic>
) {
    val hasWarnings: Boolean
        get() = missingRequired.isNotEmpty() || deprecatedUsed.isNotEmpty() || duplicateKeys.isNotEmpty()
}

/**
 * Pure Kotlin AST-powered engine resolving the active template call at cursor and extracting
 * distinct template names referenced in a Wikitext document for live diagnostics.
 */
object WikitextTemplateCallContextResolver {

    /**
     * Finds the innermost [ActiveTemplateCallContext] enclosing [cursorOffset] in [text].
     * Returns `null` when cursor is outside any template call or inside a parser function (`{{#if:...}}`).
     */
    fun detectAtCursor(
        text: CharSequence,
        cursorOffset: Int
    ): ActiveTemplateCallContext? {
        if (text.length < 4 || cursorOffset < 2 || cursorOffset > text.length) return null
        val ast = WikitextAstParser.parse(text)
        val innermost = findInnermostTemplateCall(ast, cursorOffset) ?: return null
        if (!WikitextAstParser.isPureLiteral(innermost.targetNodes, allowNowiki = false)) return null
        val rawTarget = WikitextAstParser.extractPlainText(innermost.targetNodes, includeNowiki = false).trim()
        val bareName = WikitextTemplateAnalyzer.normalizeTemplateName(rawTarget)
        if (bareName.isEmpty() || bareName.startsWith("/") || bareName.startsWith("#")) return null

        val provided = ArrayList<ProvidedTemplateParam>(innermost.arguments.entries.size)
        var positionalIndex = 0
        var activeParam: ProvidedTemplateParam? = null
        var cursorInValue = false

        for (entry in innermost.arguments.entries) {
            val item = if (entry.isNamed) {
                val key = WikitextAstParser.extractPlainText(entry.nameNodes.orEmpty(), includeNowiki = false).trim()
                val eqOffset = entry.equalsOffset ?: entry.startOffset
                val rawValStart = (eqOffset + 1).coerceAtMost(entry.endOffset)
                val valStart = skipHorizontalWhitespace(text, rawValStart, entry.endOffset)
                val valEnd = shrinkTrailingNewlinesAndIndent(text, valStart, entry.endOffset)
                val valText = text.subSequence(valStart, valEnd).toString().trim()
                ProvidedTemplateParam(
                    rawKey = key,
                    isPositional = false,
                    valueText = valText,
                    entryStart = entry.startOffset,
                    entryEnd = entry.endOffset,
                    valueStart = valStart,
                    valueEnd = valEnd
                )
            } else {
                positionalIndex++
                val valStart = skipHorizontalWhitespace(text, entry.startOffset, entry.endOffset)
                val valEnd = shrinkTrailingNewlinesAndIndent(text, valStart, entry.endOffset)
                val valText = text.subSequence(valStart, valEnd).toString().trim()
                ProvidedTemplateParam(
                    rawKey = positionalIndex.toString(),
                    isPositional = true,
                    valueText = valText,
                    entryStart = entry.startOffset,
                    entryEnd = entry.endOffset,
                    valueStart = valStart,
                    valueEnd = valEnd
                )
            }
            provided.add(item)

            if (cursorOffset in entry.startOffset..entry.endOffset) {
                activeParam = item
                cursorInValue = if (entry.isNamed) {
                    val eqOff = entry.equalsOffset
                    eqOff != null && cursorOffset > eqOff
                } else {
                    true
                }
            }
        }

        val insertOffset = if (innermost.isClosed && innermost.endOffset >= innermost.startOffset + 2) {
            innermost.endOffset - 2
        } else {
            innermost.endOffset
        }
        val isMultiline = text.subSequence(innermost.startOffset, innermost.endOffset).contains('\n')

        return ActiveTemplateCallContext(
            templateName = bareName,
            callStart = innermost.startOffset,
            callEnd = innermost.endOffset,
            isClosed = innermost.isClosed,
            providedParams = provided,
            activeParam = activeParam,
            cursorInValue = cursorInValue,
            insertNewParamOffset = insertOffset,
            isMultiline = isMultiline
        )
    }

    /**
     * Evaluates semantic hints, missing required/suggested params, duplicates, and active parameter
     * documentation by combining [context] with [report].
     */
    fun evaluateSemantics(
        context: ActiveTemplateCallContext,
        report: TemplateInspectionReport?,
        isLoading: Boolean = false
    ): TemplateCallSemanticSummary {
        val aliasToCanonical = HashMap<String, String>()
        val paramByCanonical = HashMap<String, InspectedTemplateParam>()
        report?.params?.forEach { p ->
            paramByCanonical[p.name] = p
            aliasToCanonical[p.name] = p.name
            p.aliases.forEach { alias -> aliasToCanonical[alias] = p.name }
        }

        val seenCanonical = HashSet<String>()
        val duplicateKeys = linkedSetOf<String>()
        val filledSemantics = ArrayList<FilledTemplateParamSemantic>(context.providedParams.size)
        val deprecatedUsed = ArrayList<FilledTemplateParamSemantic>()

        for (p in context.providedParams) {
            if (p.rawKey.isBlank()) continue
            val canonical = aliasToCanonical[p.rawKey] ?: p.rawKey
            val isDup = !seenCanonical.add(canonical)
            if (isDup) duplicateKeys += p.rawKey
            val meta = paramByCanonical[canonical]
            val isDep = meta != null && (meta.isDeprecated || meta.necessity == TemplateParamNecessity.DEPRECATED)
            val sem = FilledTemplateParamSemantic(
                provided = p,
                meta = meta,
                isDuplicate = isDup,
                isDeprecated = isDep
            )
            filledSemantics.add(sem)
            if (isDep) deprecatedUsed.add(sem)
        }

        val missingRequired = report?.params?.filter { p ->
            p.necessity == TemplateParamNecessity.REQUIRED &&
                p.necessityConfidence == TemplateInferenceConfidence.CONFIRMED &&
                !p.isDeprecated &&
                p.name !in seenCanonical
        }.orEmpty()

        val missingSuggested = report?.params?.filter { p ->
            (p.necessity == TemplateParamNecessity.SUGGESTED ||
                (p.necessity == TemplateParamNecessity.REQUIRED &&
                    p.necessityConfidence != TemplateInferenceConfidence.CONFIRMED)) &&
                !p.isDeprecated &&
                !p.isDynamicKey &&
                p.name !in seenCanonical
        }.orEmpty()

        val activeParamMeta = context.activeParam?.rawKey
            ?.takeIf { it.isNotBlank() }
            ?.let { raw -> paramByCanonical[aliasToCanonical[raw] ?: raw] }

        return TemplateCallSemanticSummary(
            context = context,
            report = report,
            isLoading = isLoading,
            missingRequired = missingRequired,
            missingSuggested = missingSuggested,
            deprecatedUsed = deprecatedUsed,
            duplicateKeys = duplicateKeys.toList(),
            activeParamMeta = activeParamMeta,
            filledSemantics = filledSemantics
        )
    }

    /**
     * Extracts up to [maxTemplates] distinct normalized template names invoked in [text]
     * for background template-parameter linting.
     */
    fun extractDistinctTemplateNames(
        text: CharSequence,
        maxTemplates: Int = 12
    ): List<String> {
        if (text.length < 4) return emptyList()
        val ast = WikitextAstParser.parse(text)
        val names = linkedSetOf<String>()
        fun visit(nodes: List<WikitextAstNode>, depth: Int) {
            if (depth > 24 || names.size >= maxTemplates) return
            for (n in nodes) {
                when (n) {
                    is WikitextAstNode.TemplateCall -> {
                        if (WikitextAstParser.isPureLiteral(n.targetNodes, allowNowiki = false)) {
                            val raw = WikitextAstParser.extractPlainText(n.targetNodes, includeNowiki = false).trim()
                            val bare = WikitextTemplateAnalyzer.normalizeTemplateName(raw)
                            if (bare.isNotEmpty() && !bare.startsWith("/") && bare != "!" && bare != "=") {
                                names += bare
                            }
                        }
                        n.arguments.entries.forEach { visit(it.rawNodes, depth + 1) }
                    }
                    is WikitextAstNode.ParserFunctionCall -> n.allArgs.forEach { visit(it, depth + 1) }
                    is WikitextAstNode.TemplateParamRef -> n.defaultNodes?.let { visit(it, depth + 1) }
                    is WikitextAstNode.WikiLink -> n.segments.forEach { visit(it.rawNodes, depth + 1) }
                    else -> Unit
                }
            }
        }
        visit(ast, 0)
        return names.toList()
    }

    private fun findInnermostTemplateCall(
        nodes: List<WikitextAstNode>,
        cursorOffset: Int
    ): WikitextAstNode.TemplateCall? {
        for (node in nodes) {
            if (cursorOffset < node.startOffset || cursorOffset > node.endOffset) continue
            when (node) {
                is WikitextAstNode.TemplateCall -> {
                    // Check if cursor is strictly inside a nested construct inside target or arguments
                    val insideTarget = findInnermostTemplateCall(node.targetNodes, cursorOffset)
                    if (insideTarget != null) return insideTarget
                    for (entry in node.arguments.entries) {
                        if (cursorOffset in entry.startOffset..entry.endOffset) {
                            val nested = findInnermostTemplateCall(entry.rawNodes, cursorOffset)
                            if (nested != null) return nested
                        }
                    }
                    // Cursor must be strictly inside `{{` and `}}` (not on outer boundary outside `}}`)
                    val insideClosed = if (node.isClosed) {
                        cursorOffset >= node.startOffset + 2 && cursorOffset <= node.endOffset - 2
                    } else {
                        cursorOffset >= node.startOffset + 2 && cursorOffset <= node.endOffset
                    }
                    return if (insideClosed) node else null
                }
                is WikitextAstNode.ParserFunctionCall -> {
                    for (arg in node.allArgs) {
                        val nested = findInnermostTemplateCall(arg, cursorOffset)
                        if (nested != null) return nested
                    }
                }
                is WikitextAstNode.TemplateParamRef -> {
                    findInnermostTemplateCall(node.nameNodes, cursorOffset)?.let { return it }
                    node.defaultNodes?.let { def ->
                        findInnermostTemplateCall(def, cursorOffset)?.let { return it }
                    }
                }
                is WikitextAstNode.WikiLink -> {
                    findInnermostTemplateCall(node.targetNodes, cursorOffset)?.let { return it }
                    for (seg in node.segments) {
                        findInnermostTemplateCall(seg.rawNodes, cursorOffset)?.let { return it }
                    }
                }
                is WikitextAstNode.ExternalLink -> {
                    findInnermostTemplateCall(node.urlNodes, cursorOffset)?.let { return it }
                    findInnermostTemplateCall(node.labelNodes, cursorOffset)?.let { return it }
                }
                else -> Unit
            }
        }
        return null
    }

    private fun skipHorizontalWhitespace(text: CharSequence, start: Int, end: Int): Int {
        var pos = start.coerceIn(0, end)
        while (pos < end && (text[pos] == ' ' || text[pos] == '\t')) {
            pos++
        }
        return pos
    }

    private fun shrinkTrailingNewlinesAndIndent(
        text: CharSequence,
        minStart: Int,
        rawEnd: Int
    ): Int {
        var end = rawEnd.coerceAtLeast(minStart)
        while (end > minStart) {
            var scan = end
            while (scan > minStart && (text[scan - 1] == ' ' || text[scan - 1] == '\t')) {
                scan--
            }
            if (scan > minStart && (text[scan - 1] == '\r' || text[scan - 1] == '\n')) {
                while (scan > minStart && (text[scan - 1] == '\r' || text[scan - 1] == '\n')) {
                    scan--
                }
                end = scan
            } else {
                break
            }
        }
        return end
    }
}
