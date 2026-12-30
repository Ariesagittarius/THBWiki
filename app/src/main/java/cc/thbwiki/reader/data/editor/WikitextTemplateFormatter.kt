package cc.thbwiki.reader.data.editor

import cc.thbwiki.reader.data.template.WikitextAstNode
import cc.thbwiki.reader.data.template.WikitextAstParser
import cc.thbwiki.reader.data.template.WikitextTemplateAnalyzer

/**
 * Configuration for [WikitextTemplateFormatter].
 *
 * - [useCommentNewlines] = `false` (default, Tier 1): inserts/normalizes whitespace ONLY at
 *   positions where MediaWiki's own preprocessor/parser specification unconditionally trims
 *   leading & trailing whitespace (named template parameters and `#if`/`#ifeq`/`#ifexist`/
 *   `#ifexpr`/`#switch` arguments). Injects zero extra characters.
 * - [useCommentNewlines] = `true` (Tier 2): additionally inserts preprocessor-stripped comment
 *   newlines (`<!--\n  -->`) at block-level HTML / adjacent parser-function boundaries in
 *   single-line compressed templates (such as `<tr>...</tr>{{#if:...}}{{#if:...}}`). MediaWiki's
 *   preprocessor strips `<!-- ... -->` before block-level parsing, keeping expanded output
 *   byte-for-byte identical without triggering `<p>` blank gaps inside `<table>`.
 */
data class WikitextFormatOptions(
    val indentUnit: String = "  ",
    val useCommentNewlines: Boolean = false,
    val minExpandLength: Int = 60,
    val maxDepth: Int = 24
)

data class WikitextFormatResult(
    val formatted: String,
    val changed: Boolean,
    val formattedNodeCount: Int,
    val skippedUnsafeCount: Int,
    val verifiedSemanticallyEquivalent: Boolean,
    val fallbackReason: String? = null
)

/**
 * Pure Kotlin, AST-driven, deterministic, semantics-preserving Wikitext template formatter.
 *
 * Architectural guarantees:
 * 1. **Lossless passthrough**: Every untouched or opaque AST node is emitted verbatim via
 *    `source.substring(node.startOffset, node.endOffset)` — never reconstructed from parsed strings.
 * 2. **Strict opaque/verbatim zones**: `<nowiki>`, `<pre>`, `<syntaxhighlight>`, `<source>`,
 *    `<math>`, `<poem>`, `<script>`, `<style>`, `<!-- ... -->`, `-{ ... }-`, `[[...]]`, `[...]`,
 *    `{{{...}}}`, positional template arguments, whitespace-sensitive parser functions
 *    (`#arraymap`, `#arraymaptemplate`, etc.), and any unclosed construct are preserved byte-for-byte.
 * 3. **Fail-closed post-format verification**: Before returning formatted output, runs a structural
 *    semantic-equivalence verifier comparing original and formatted ASTs (after stripping
 *    pure-whitespace comments). Any mismatch aborts and returns [source] unchanged.
 */
object WikitextTemplateFormatter {

    /**
     * MediaWiki ParserFunctions whose PHP implementations call `trim()` on every argument,
     * making leading/trailing newlines and indentation at `|` / `}}` boundaries provably
     * semantics-preserving.
     */
    private val TRIMMING_PARSER_FUNCTIONS = setOf(
        "#if",
        "#ifeq",
        "#ifexist",
        "#ifexpr",
        "#switch"
    )

    private val EXTRA_OPAQUE_TAGS = setOf(
        "poem", "script", "style", "templatestyles", "gallery", "timeline", "score", "hiero"
    )

    private val COMMENT_BREAK_AFTER_OPEN_TAGS = setOf(
        "includeonly", "noinclude", "onlyinclude", "table", "tbody", "thead", "tfoot"
    )

    private val COMMENT_BREAK_AFTER_CLOSE_TAGS = setOf(
        "tr", "table", "tbody", "thead", "tfoot", "includeonly", "noinclude", "onlyinclude"
    )

    private val COMMENT_BREAK_BEFORE_CLOSE_TAGS = setOf(
        "table", "tbody", "thead", "tfoot", "includeonly", "noinclude", "onlyinclude"
    )

    private val PURE_WS_COMMENT_NEWLINE_REGEX = Regex("""<!--[\t ]*\r?\n[\t ]*-->""")

    fun format(
        source: String,
        options: WikitextFormatOptions = WikitextFormatOptions()
    ): WikitextFormatResult {
        if (source.isBlank()) {
            return WikitextFormatResult(
                formatted = source,
                changed = false,
                formattedNodeCount = 0,
                skippedUnsafeCount = 0,
                verifiedSemanticallyEquivalent = true
            )
        }

        val ast = WikitextAstParser.parse(source, maxDepth = options.maxDepth.coerceAtLeast(8))
        if (ast.isEmpty()) {
            return WikitextFormatResult(
                formatted = source,
                changed = false,
                formattedNodeCount = 0,
                skippedUnsafeCount = 0,
                verifiedSemanticallyEquivalent = true
            )
        }

        val ctx = FormatContext(source = source, options = options)
        val candidate = ctx.formatNodeSequence(
            nodes = ast,
            depth = 0,
            allowCommentBreaks = options.useCommentNewlines
        )

        if (candidate == source) {
            return WikitextFormatResult(
                formatted = source,
                changed = false,
                formattedNodeCount = ctx.formattedCount,
                skippedUnsafeCount = ctx.skippedUnsafeCount,
                verifiedSemanticallyEquivalent = true
            )
        }

        val verificationError = verifySemanticEquivalence(source, candidate, options.maxDepth)
        if (verificationError != null) {
            return WikitextFormatResult(
                formatted = source,
                changed = false,
                formattedNodeCount = 0,
                skippedUnsafeCount = ctx.skippedUnsafeCount + 1,
                verifiedSemanticallyEquivalent = false,
                fallbackReason = verificationError
            )
        }

        return WikitextFormatResult(
            formatted = candidate,
            changed = true,
            formattedNodeCount = ctx.formattedCount,
            skippedUnsafeCount = ctx.skippedUnsafeCount,
            verifiedSemanticallyEquivalent = true
        )
    }

    /**
     * Reversibly removes pure-whitespace comment-wrapped newlines (`<!--\n  -->`) outside
     * verbatim blocks, restoring single-line compactness while preserving all real comments.
     */
    fun compactCommentNewlines(source: String): WikitextFormatResult {
        if (source.isBlank() || !source.contains("<!--")) {
            return WikitextFormatResult(
                formatted = source,
                changed = false,
                formattedNodeCount = 0,
                skippedUnsafeCount = 0,
                verifiedSemanticallyEquivalent = true
            )
        }
        val ast = WikitextAstParser.parse(source)
        val sb = StringBuilder(source.length)
        var removed = 0
        var i = 0
        while (i < ast.size) {
            val node = ast[i]
            val opaqueEnd = findOpaqueTagRegionEnd(ast, i)
            if (opaqueEnd > i) {
                sb.append(source, node.startOffset, ast[opaqueEnd].endOffset)
                i = opaqueEnd + 1
                continue
            }
            removed += appendCompactedNode(source, node, sb)
            i++
        }
        val result = sb.toString()
        if (result == source) {
            return WikitextFormatResult(
                formatted = source,
                changed = false,
                formattedNodeCount = 0,
                skippedUnsafeCount = 0,
                verifiedSemanticallyEquivalent = true
            )
        }
        val err = verifySemanticEquivalence(source, result, maxDepth = 24)
        if (err != null) {
            return WikitextFormatResult(
                formatted = source,
                changed = false,
                formattedNodeCount = 0,
                skippedUnsafeCount = 1,
                verifiedSemanticallyEquivalent = false,
                fallbackReason = err
            )
        }
        return WikitextFormatResult(
            formatted = result,
            changed = true,
            formattedNodeCount = removed,
            skippedUnsafeCount = 0,
            verifiedSemanticallyEquivalent = true
        )
    }

    private fun appendCompactedNode(source: String, node: WikitextAstNode, out: StringBuilder): Int {
        return when (node) {
            is WikitextAstNode.Comment -> {
                if (PURE_WS_COMMENT_NEWLINE_REGEX.matches(node.raw)) {
                    1
                } else {
                    out.append(source, node.startOffset, node.endOffset)
                    0
                }
            }
            is WikitextAstNode.TemplateCall -> {
                val raw = source.substring(node.startOffset, node.endOffset)
                val replaced = stripPureWsCommentNewlinesInRaw(source, node)
                out.append(replaced.first)
                replaced.second
            }
            is WikitextAstNode.ParserFunctionCall -> {
                val replaced = stripPureWsCommentNewlinesInRaw(source, node)
                out.append(replaced.first)
                replaced.second
            }
            else -> {
                out.append(source, node.startOffset, node.endOffset)
                0
            }
        }
    }

    private fun stripPureWsCommentNewlinesInRaw(source: String, root: WikitextAstNode): Pair<String, Int> {
        val commentSpans = ArrayList<IntRange>()
        fun collect(nodes: List<WikitextAstNode>) {
            var idx = 0
            while (idx < nodes.size) {
                val n = nodes[idx]
                val opaqueEnd = findOpaqueTagRegionEnd(nodes, idx)
                if (opaqueEnd > idx) {
                    idx = opaqueEnd + 1
                    continue
                }
                when (n) {
                    is WikitextAstNode.Comment -> {
                        if (PURE_WS_COMMENT_NEWLINE_REGEX.matches(n.raw)) {
                            commentSpans.add(n.startOffset until n.endOffset)
                        }
                    }
                    is WikitextAstNode.TemplateCall -> {
                        collect(n.targetNodes)
                        n.arguments.entries.forEach { collect(it.rawNodes) }
                    }
                    is WikitextAstNode.ParserFunctionCall -> {
                        n.allArgs.forEach { collect(it) }
                    }
                    else -> Unit
                }
                idx++
            }
        }
        collect(listOf(root))
        if (commentSpans.isEmpty()) {
            return source.substring(root.startOffset, root.endOffset) to 0
        }
        val sb = StringBuilder(root.endOffset - root.startOffset)
        var cursor = root.startOffset
        for (span in commentSpans.sortedBy { it.first }) {
            if (span.first >= cursor && span.last + 1 <= root.endOffset) {
                sb.append(source, cursor, span.first)
                cursor = span.last + 1
            }
        }
        sb.append(source, cursor, root.endOffset)
        return sb.toString() to commentSpans.size
    }

    private class FormatContext(
        val source: String,
        val options: WikitextFormatOptions
    ) {
        var formattedCount: Int = 0
        var skippedUnsafeCount: Int = 0

        fun indent(depth: Int): String =
            if (depth <= 0) "" else options.indentUnit.repeat(depth.coerceAtMost(12))

        fun formatNodeSequence(
            nodes: List<WikitextAstNode>,
            depth: Int,
            allowCommentBreaks: Boolean
        ): String {
            if (nodes.isEmpty()) return ""
            val sb = StringBuilder()
            var langConvDepth = 0
            var i = 0
            while (i < nodes.size) {
                val node = nodes[i]
                // Preserve opaque tag regions like <poem>...</poem> verbatim
                val opaqueEnd = findOpaqueTagRegionEnd(nodes, i)
                if (opaqueEnd > i) {
                    sb.append(source, node.startOffset, nodes[opaqueEnd].endOffset)
                    i = opaqueEnd + 1
                    continue
                }

                // Optionally insert a comment-wrapped newline BEFORE block closing tags
                if (allowCommentBreaks && langConvDepth == 0 && i > 0 && shouldBreakBefore(nodes[i - 1], node, sb)) {
                    sb.append("<!--\n").append(indent(depth)).append("-->")
                    formattedCount++
                }

                when (node) {
                    is WikitextAstNode.Text -> {
                        val raw = source.substring(node.startOffset, node.endOffset)
                        langConvDepth = updateLangConverterDepth(raw, langConvDepth)
                        sb.append(raw)
                    }
                    is WikitextAstNode.TemplateCall -> {
                        if (langConvDepth > 0 || depth >= options.maxDepth) {
                            sb.append(source, node.startOffset, node.endOffset)
                        } else {
                            sb.append(formatTemplateCall(node, depth))
                        }
                    }
                    is WikitextAstNode.ParserFunctionCall -> {
                        if (langConvDepth > 0 || depth >= options.maxDepth) {
                            sb.append(source, node.startOffset, node.endOffset)
                        } else {
                            sb.append(formatParserFunction(node, depth))
                        }
                    }
                    else -> {
                        sb.append(source, node.startOffset, node.endOffset)
                    }
                }

                // Optionally insert a comment-wrapped newline AFTER block tags / adjacent parser functions
                if (allowCommentBreaks && langConvDepth == 0 && i + 1 < nodes.size &&
                    shouldBreakAfter(node, nodes[i + 1], sb)
                ) {
                    sb.append("<!--\n").append(indent(depth)).append("-->")
                    formattedCount++
                }

                i++
            }
            return sb.toString()
        }

        private fun shouldBreakBefore(
            prev: WikitextAstNode,
            curr: WikitextAstNode,
            currentOut: StringBuilder
        ): Boolean {
            if (alreadyEndedWithNewlineOrCommentBreak(currentOut)) return false
            if (prev is WikitextAstNode.Comment && PURE_WS_COMMENT_NEWLINE_REGEX.matches(prev.raw)) return false
            if (curr is WikitextAstNode.HtmlTag && curr.isClosing &&
                curr.tagName.lowercase() in COMMENT_BREAK_BEFORE_CLOSE_TAGS
            ) {
                return true
            }
            return false
        }

        private fun shouldBreakAfter(
            curr: WikitextAstNode,
            next: WikitextAstNode,
            currentOut: StringBuilder
        ): Boolean {
            if (alreadyEndedWithNewlineOrCommentBreak(currentOut)) return false
            if (next is WikitextAstNode.Comment && PURE_WS_COMMENT_NEWLINE_REGEX.matches(next.raw)) return false
            if (next is WikitextAstNode.Text && next.content.startsWith("\n")) return false

            // After `</tr>`, `<table>`, `<includeonly>`, etc.
            if (curr is WikitextAstNode.HtmlTag) {
                val lower = curr.tagName.lowercase()
                if (!curr.isClosing && !curr.isSelfClosing && lower in COMMENT_BREAK_AFTER_OPEN_TAGS) {
                    return next is WikitextAstNode.HtmlTag || next is WikitextAstNode.ParserFunctionCall
                }
                if (curr.isClosing && lower in COMMENT_BREAK_AFTER_CLOSE_TAGS) {
                    return next is WikitextAstNode.HtmlTag || next is WikitextAstNode.ParserFunctionCall
                }
            }

            // Between adjacent parser functions (`{{#if:...}}{{#if:...}}`) or parser function followed by `<tr>`
            if (curr is WikitextAstNode.ParserFunctionCall && curr.normalizedName in TRIMMING_PARSER_FUNCTIONS) {
                if (next is WikitextAstNode.ParserFunctionCall && next.normalizedName in TRIMMING_PARSER_FUNCTIONS) {
                    return true
                }
                if (next is WikitextAstNode.HtmlTag && !next.isClosing && next.tagName.lowercase() == "tr") {
                    return true
                }
            }
            return false
        }

        private fun alreadyEndedWithNewlineOrCommentBreak(sb: StringBuilder): Boolean {
            if (sb.isEmpty()) return true
            var idx = sb.length - 1
            while (idx >= 0 && (sb[idx] == ' ' || sb[idx] == '\t')) idx--
            if (idx < 0) return true
            if (sb[idx] == '\n' || sb[idx] == '\r') return true
            if (sb.length >= 7 && sb.endsWith("-->")) {
                val open = sb.lastIndexOf("<!--")
                if (open >= 0) {
                    val tail = sb.substring(open)
                    if (PURE_WS_COMMENT_NEWLINE_REGEX.matches(tail)) return true
                }
            }
            return false
        }

        private fun formatTemplateCall(node: WikitextAstNode.TemplateCall, depth: Int): String {
            val raw = source.substring(node.startOffset, node.endOffset)
            if (!node.isClosed || node.arguments.entries.isEmpty()) {
                if (!node.isClosed) skippedUnsafeCount++
                return raw
            }
            // MediaWiki ONLY trims named parameters (`key = value`). If ANY positional argument
            // exists, whitespace may be semantically significant -> preserve verbatim.
            if (node.arguments.entries.any { !it.isNamed }) {
                skippedUnsafeCount++
                return raw
            }
            // Target must be pure literal (no dynamic template-name expressions with comments/newlines)
            if (!WikitextAstParser.isPureLiteral(node.targetNodes, allowNowiki = false)) {
                return raw
            }
            val rawTarget = source.substring(
                node.targetNodes.first().startOffset,
                node.targetNodes.last().endOffset
            ).trim()
            if (rawTarget.isEmpty() || rawTarget.contains('\n')) return raw

            val shouldExpand = node.arguments.entries.size >= 2 ||
                raw.length >= options.minExpandLength ||
                raw.contains('\n')
            if (!shouldExpand) return raw

            val baseIndent = indent(depth)
            val sb = StringBuilder(raw.length + 32)
            sb.append("{{").append(rawTarget)
            for (entry in node.arguments.entries) {
                val nameNodes = entry.nameNodes ?: return raw
                if (nameNodes.isEmpty()) return raw
                val rawKey = source.substring(
                    nameNodes.first().startOffset,
                    nameNodes.last().endOffset
                ).trim()
                val formattedVal = formatNodeSequence(
                    nodes = entry.valueNodes,
                    depth = depth + 1,
                    allowCommentBreaks = options.useCommentNewlines
                ).trim()
                sb.append('\n').append(baseIndent).append("| ").append(rawKey).append(" =")
                if (formattedVal.isNotEmpty()) {
                    sb.append(' ').append(formattedVal)
                }
            }
            sb.append('\n').append(baseIndent).append("}}")
            val result = sb.toString()
            if (result != raw) formattedCount++
            return result
        }

        private fun formatParserFunction(node: WikitextAstNode.ParserFunctionCall, depth: Int): String {
            val raw = source.substring(node.startOffset, node.endOffset)
            if (!node.isClosed || node.normalizedName !in TRIMMING_PARSER_FUNCTIONS) {
                if (!node.isClosed) skippedUnsafeCount++
                return raw
            }
            val extraEntries = node.extraArguments.entries
            if (extraEntries.isEmpty()) return raw

            val hasNestedBlock = hasNestedBlockConstruct(node)
            val shouldExpand = raw.length >= options.minExpandLength ||
                raw.contains('\n') ||
                hasNestedBlock ||
                (node.normalizedName == "#switch" && extraEntries.size >= 2)
            if (!shouldExpand) return raw

            val baseIndent = indent(depth)
            val childIndent = indent(depth + 1)
            val fnName = node.rawFunctionName.trim()
            val firstArgFormatted = formatNodeSequence(
                nodes = node.firstArgNodes,
                depth = depth + 1,
                allowCommentBreaks = false
            ).trim()

            val sb = StringBuilder(raw.length + 48)
            when (node.normalizedName) {
                "#ifeq" -> {
                    val secondArg = formatNodeSequence(
                        nodes = extraEntries[0].rawNodes,
                        depth = depth + 1,
                        allowCommentBreaks = false
                    ).trim()
                    sb.append("{{").append(fnName).append(": ")
                        .append(firstArgFormatted).append(" | ").append(secondArg)
                    for (idx in 1 until extraEntries.size) {
                        val branchFormatted = formatNodeSequence(
                            nodes = extraEntries[idx].rawNodes,
                            depth = depth + 1,
                            allowCommentBreaks = options.useCommentNewlines
                        ).trim()
                        sb.append('\n').append(childIndent).append("| ")
                        if (branchFormatted.isNotEmpty()) sb.append(branchFormatted)
                    }
                    sb.append('\n').append(baseIndent).append("}}")
                }
                "#switch" -> {
                    sb.append("{{").append(fnName).append(": ").append(firstArgFormatted)
                    for (entry in extraEntries) {
                        if (entry.isNamed && !entry.nameNodes.isNullOrEmpty()) {
                            val caseKey = formatNodeSequence(
                                nodes = entry.nameNodes,
                                depth = depth + 1,
                                allowCommentBreaks = false
                            ).trim()
                            val caseVal = formatNodeSequence(
                                nodes = entry.valueNodes,
                                depth = depth + 1,
                                allowCommentBreaks = options.useCommentNewlines
                            ).trim()
                            sb.append('\n').append(childIndent).append("| ").append(caseKey).append(" =")
                            if (caseVal.isNotEmpty()) sb.append(' ').append(caseVal)
                        } else {
                            val fallthrough = formatNodeSequence(
                                nodes = entry.rawNodes,
                                depth = depth + 1,
                                allowCommentBreaks = false
                            ).trim()
                            sb.append('\n').append(childIndent).append("| ")
                            if (fallthrough.isNotEmpty()) sb.append(fallthrough)
                        }
                    }
                    sb.append('\n').append(baseIndent).append("}}")
                }
                else -> {
                    // `#if`, `#ifexist`, `#ifexpr`
                    sb.append("{{").append(fnName).append(": ").append(firstArgFormatted)
                    for (entry in extraEntries) {
                        val branchFormatted = formatNodeSequence(
                            nodes = entry.rawNodes,
                            depth = depth + 1,
                            allowCommentBreaks = options.useCommentNewlines
                        ).trim()
                        sb.append('\n').append(childIndent).append("| ")
                        if (branchFormatted.isNotEmpty()) sb.append(branchFormatted)
                    }
                    sb.append('\n').append(baseIndent).append("}}")
                }
            }

            val result = sb.toString()
            if (result != raw) formattedCount++
            return result
        }

        private fun hasNestedBlockConstruct(node: WikitextAstNode.ParserFunctionCall): Boolean {
            for (arg in node.allArgs) {
                for (child in arg) {
                    if (child is WikitextAstNode.ParserFunctionCall && child.normalizedName in TRIMMING_PARSER_FUNCTIONS) {
                        return true
                    }
                    if (child is WikitextAstNode.TemplateCall && child.arguments.entries.size >= 2) {
                        return true
                    }
                    if (child is WikitextAstNode.HtmlTag && child.tagName.lowercase() == "tr") {
                        return true
                    }
                }
            }
            return false
        }
    }

    private fun findOpaqueTagRegionEnd(nodes: List<WikitextAstNode>, startIndex: Int): Int {
        val open = nodes[startIndex] as? WikitextAstNode.HtmlTag ?: return startIndex
        if (open.isClosing || open.isSelfClosing) return startIndex
        val lower = open.tagName.lowercase()
        if (lower !in EXTRA_OPAQUE_TAGS) return startIndex
        var depth = 1
        for (j in (startIndex + 1) until nodes.size) {
            val candidate = nodes[j] as? WikitextAstNode.HtmlTag ?: continue
            if (candidate.tagName.equals(lower, ignoreCase = true) && !candidate.isSelfClosing) {
                if (candidate.isClosing) {
                    depth--
                    if (depth == 0) return j
                } else {
                    depth++
                }
            }
        }
        // Unclosed opaque tag: treat remainder of sequence as opaque
        return nodes.lastIndex
    }

    private fun updateLangConverterDepth(rawText: String, initialDepth: Int): Int {
        var depth = initialDepth
        var i = 0
        val len = rawText.length
        while (i + 1 < len) {
            if (rawText[i] == '-' && rawText[i + 1] == '{') {
                depth++
                i += 2
            } else if (rawText[i] == '}' && rawText[i + 1] == '-') {
                if (depth > 0) depth--
                i += 2
            } else {
                i++
            }
        }
        return depth
    }

    // --- Fail-Closed Post-Format Semantic Equivalence Verifier ---

    /**
     * Verifies that [original] and [formatted] have identical MediaWiki semantic AST structure
     * once pure-whitespace comment-newlines and whitelisted trimmed boundaries are canonicalized.
     *
     * Returns `null` when verified equivalent, or a short diagnostic reason on mismatch.
     */
    internal fun verifySemanticEquivalence(
        original: String,
        formatted: String,
        maxDepth: Int
    ): String? {
        val origAst = WikitextAstParser.parse(original, maxDepth = maxDepth.coerceAtLeast(8))
        val fmtAst = WikitextAstParser.parse(formatted, maxDepth = maxDepth.coerceAtLeast(8))
        val origSig = buildCanonicalSignature(original, origAst, trimBoundaryWs = false)
        val fmtSig = buildCanonicalSignature(formatted, fmtAst, trimBoundaryWs = false)
        return if (origSig == fmtSig) null else "语义自检未通过（AST 结构签名不一致），已保留原文"
    }

    private fun buildCanonicalSignature(
        source: String,
        nodes: List<WikitextAstNode>,
        trimBoundaryWs: Boolean
    ): String {
        val sb = StringBuilder()
        var i = 0
        while (i < nodes.size) {
            val node = nodes[i]
            val opaqueEnd = findOpaqueTagRegionEnd(nodes, i)
            if (opaqueEnd > i) {
                sb.append("OPAQUE[").append(source, node.startOffset, nodes[opaqueEnd].endOffset).append(']')
                i = opaqueEnd + 1
                continue
            }
            when (node) {
                is WikitextAstNode.Comment -> {
                    if (!PURE_WS_COMMENT_NEWLINE_REGEX.matches(node.raw)) {
                        sb.append("CMT[").append(node.raw).append(']')
                    }
                }
                is WikitextAstNode.Nowiki -> {
                    sb.append("NW[").append(source, node.startOffset, node.endOffset).append(']')
                }
                is WikitextAstNode.Text -> {
                    sb.append(node.content)
                }
                is WikitextAstNode.HtmlTag -> {
                    sb.append("TAG[").append(source, node.startOffset, node.endOffset).append(']')
                }
                is WikitextAstNode.WikiLink -> {
                    sb.append("WL[").append(source, node.startOffset, node.endOffset).append(']')
                }
                is WikitextAstNode.ExternalLink -> {
                    sb.append("EL[").append(source, node.startOffset, node.endOffset).append(']')
                }
                is WikitextAstNode.TemplateParamRef -> {
                    sb.append("PR[").append(source, node.startOffset, node.endOffset).append(']')
                }
                is WikitextAstNode.TemplateCall -> {
                    if (!node.isClosed || node.arguments.entries.any { !it.isNamed }) {
                        sb.append("TPL_RAW[").append(source, node.startOffset, node.endOffset).append(']')
                    } else {
                        val target = if (node.targetNodes.isNotEmpty()) {
                            WikitextTemplateAnalyzer.normalizeTemplateName(
                                source.substring(node.targetNodes.first().startOffset, node.targetNodes.last().endOffset)
                            )
                        } else {
                            ""
                        }
                        sb.append("TPL(").append(target)
                        for (entry in node.arguments.entries) {
                            val k = entry.nameNodes?.takeIf { it.isNotEmpty() }?.let {
                                source.substring(it.first().startOffset, it.last().endOffset).trim()
                            }.orEmpty()
                            val v = buildCanonicalSignature(source, entry.valueNodes, trimBoundaryWs = true)
                            sb.append('|').append(k).append('=').append(v)
                        }
                        sb.append(')')
                    }
                }
                is WikitextAstNode.ParserFunctionCall -> {
                    if (!node.isClosed || node.normalizedName !in TRIMMING_PARSER_FUNCTIONS) {
                        sb.append("PF_RAW[").append(source, node.startOffset, node.endOffset).append(']')
                    } else {
                        sb.append("PF(").append(node.normalizedName).append(':')
                        sb.append(buildCanonicalSignature(source, node.firstArgNodes, trimBoundaryWs = true))
                        for (entry in node.extraArguments.entries) {
                            if (node.normalizedName == "#switch" && entry.isNamed && !entry.nameNodes.isNullOrEmpty()) {
                                val k = buildCanonicalSignature(source, entry.nameNodes, trimBoundaryWs = true)
                                val v = buildCanonicalSignature(source, entry.valueNodes, trimBoundaryWs = true)
                                sb.append('|').append(k).append('=').append(v)
                            } else {
                                sb.append('|').append(buildCanonicalSignature(source, entry.rawNodes, trimBoundaryWs = true))
                            }
                        }
                        sb.append(')')
                    }
                }
                else -> {
                    sb.append(source, node.startOffset, node.endOffset)
                }
            }
            i++
        }
        val built = sb.toString()
        return if (trimBoundaryWs) built.trim() else built
    }
}
