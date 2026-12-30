package cc.thbwiki.reader.data.template

/**
 * Pure Kotlin recursive-descent Wikitext AST modeling template calls, parameter references,
 * parser function calls, verbatim/nowiki blocks, HTML comments, HTML tags, links, and
 * strictly scope-bounded argument lists (`|` and `=` splitting).
 *
 * Shared by [WikitextTemplateAnalyzer] and live editor intelligence / linting modules.
 */
sealed interface WikitextAstNode {
    val startOffset: Int
    val endOffset: Int

    data class Text(
        val content: String,
        override val startOffset: Int,
        override val endOffset: Int
    ) : WikitextAstNode

    data class Comment(
        val raw: String,
        override val startOffset: Int,
        override val endOffset: Int
    ) : WikitextAstNode

    data class Nowiki(
        val tagName: String,
        val rawContent: String,
        override val startOffset: Int,
        override val endOffset: Int
    ) : WikitextAstNode

    data class HtmlTag(
        val tagName: String,
        val attributesRaw: String,
        val isClosing: Boolean,
        val isSelfClosing: Boolean,
        val attributeNodes: List<WikitextAstNode> = emptyList(),
        override val startOffset: Int,
        override val endOffset: Int
    ) : WikitextAstNode

    data class WikiLink(
        val targetNodes: List<WikitextAstNode>,
        val segments: List<ArgumentList.Entry>,
        override val startOffset: Int,
        override val endOffset: Int
    ) : WikitextAstNode

    data class ExternalLink(
        val urlNodes: List<WikitextAstNode>,
        val labelNodes: List<WikitextAstNode>,
        override val startOffset: Int,
        override val endOffset: Int
    ) : WikitextAstNode

    data class TemplateParamRef(
        val nameNodes: List<WikitextAstNode>,
        val defaultNodes: List<WikitextAstNode>?,
        override val startOffset: Int,
        override val endOffset: Int,
        val isClosed: Boolean = true
    ) : WikitextAstNode {
        val hasPipe: Boolean get() = defaultNodes != null
    }

    data class ArgumentList(
        val entries: List<Entry>,
        override val startOffset: Int,
        override val endOffset: Int
    ) : WikitextAstNode {
        data class Entry(
            val nameNodes: List<WikitextAstNode>?,
            val valueNodes: List<WikitextAstNode>,
            val rawNodes: List<WikitextAstNode>,
            val startOffset: Int,
            val endOffset: Int,
            val equalsOffset: Int?
        ) {
            val isNamed: Boolean get() = nameNodes != null
        }
    }

    data class TemplateCall(
        val targetNodes: List<WikitextAstNode>,
        val arguments: ArgumentList,
        val isClosed: Boolean = true,
        override val startOffset: Int,
        override val endOffset: Int
    ) : WikitextAstNode

    data class ParserFunctionCall(
        val rawFunctionName: String,
        val normalizedName: String,
        val firstArgNodes: List<WikitextAstNode>,
        val extraArguments: ArgumentList,
        val isClosed: Boolean = true,
        override val startOffset: Int,
        override val endOffset: Int
    ) : WikitextAstNode {
        /** Ordered argument list starting with the `:` argument followed by pipe arguments. */
        val allArgs: List<List<WikitextAstNode>>
            get() = listOf(firstArgNodes) + extraArguments.entries.map { it.rawNodes }
    }
}

/**
 * Recursive-descent Wikitext parser with strict scope boundaries for `|`, `=`, `{{...}}`,
 * `{{{...}}}`, `[[...]]`, HTML comments, verbatim tags (`<nowiki>`, `<pre>`, `<syntaxhighlight>`,
 * `<source>`, `<math>`), and HTML/extension tags.
 */
object WikitextAstParser {

    internal val VERBATIM_TAG_NAMES = setOf("nowiki", "pre", "syntaxhighlight", "source", "math")

    internal val COLON_PARSER_FUNCTIONS = setOf(
        "lc", "uc", "lcfirst", "ucfirst", "urlencode", "urldecode", "anchorencode",
        "ns", "nse", "localurl", "localurle", "fullurl", "fullurle", "canonicalurl", "canonicalurle",
        "filepath", "formatnum", "formatdate", "color",
        "padleft", "padright", "plural", "grammar", "gender", "int",
        "pagesincategory", "pagesize", "protectionlevel", "defaultsort", "displaytitle",
        "subst", "safesubst", "msgnw", "msg", "raw", "special", "speciale",
        "pagename", "pagenamee", "fullpagename", "fullpagenamee",
        "basepagename", "basepagenamee", "subpagename", "subpagenamee",
        "rootpagename", "rootpagenamee", "talkpagename", "talkpagenamee",
        "subjectpagename", "subjectpagenamee", "namespace", "namespacee",
        "namespacenumber", "talkspace", "subjectspace"
    )

    internal val TRANSCLUSION_NAMESPACE_PREFIXES = setOf(
        "template", "模板", "user", "用户", "user talk", "用户讨论",
        "talk", "讨论", "help", "帮助", "help talk", "帮助讨论",
        "category", "分类", "category talk", "分类讨论",
        "thbwiki", "project", "thbwiki讨论", "project talk",
        "module", "模块", "module talk", "模块讨论",
        "file", "文件", "image", "图像", "mediawiki", "mediawiki talk", "mediawiki讨论",
        "property", "属性", "form", "表单", "draft", "草稿", "sandbox", "沙盒"
    )

    private const val DEFAULT_MAX_DEPTH = 64

    fun parse(
        source: CharSequence,
        maxDepth: Int = DEFAULT_MAX_DEPTH,
        extraColonParserFunctions: Set<String> = emptySet()
    ): List<WikitextAstNode> {
        if (source.isEmpty()) return emptyList()
        return ParserState(source, maxDepth, extraColonParserFunctions).parseTopLevel()
    }

    /**
     * Renders plain static text from [nodes], ignoring comments (and optionally excluding nested
     * dynamic structures when [strictLiteralOnly] is true).
     */
    fun extractPlainText(
        nodes: List<WikitextAstNode>,
        includeNowiki: Boolean = true
    ): String {
        if (nodes.isEmpty()) return ""
        val sb = StringBuilder()
        for (node in nodes) {
            when (node) {
                is WikitextAstNode.Text -> sb.append(node.content)
                is WikitextAstNode.Nowiki -> if (includeNowiki) sb.append(node.rawContent)
                is WikitextAstNode.Comment -> Unit
                else -> Unit
            }
        }
        return sb.toString()
    }

    /**
     * Returns true if [nodes] contain only literal text (plus optional comments and nowiki)
     * and no dynamic template calls, parser functions, param refs, or HTML tags.
     */
    fun isPureLiteral(nodes: List<WikitextAstNode>, allowNowiki: Boolean = true): Boolean {
        for (node in nodes) {
            when (node) {
                is WikitextAstNode.Text,
                is WikitextAstNode.Comment -> Unit
                is WikitextAstNode.Nowiki -> if (!allowNowiki) return false
                else -> return false
            }
        }
        return true
    }

    /**
     * Splits a single argument's [nodes] at the first top-level `=` occurring in a direct [WikitextAstNode.Text]
     * node. `=` inside nested HTML tag attributes, templates, param refs, links, or comments is ignored.
     */
    fun splitArgumentEntry(
        nodes: List<WikitextAstNode>,
        startOffset: Int,
        endOffset: Int
    ): WikitextAstNode.ArgumentList.Entry {
        for (idx in nodes.indices) {
            val node = nodes[idx]
            if (node is WikitextAstNode.Text) {
                val eqInText = node.content.indexOf('=')
                if (eqInText >= 0) {
                    val eqOffset = node.startOffset + eqInText
                    val nameNodes = ArrayList<WikitextAstNode>(idx + 1)
                    for (j in 0 until idx) nameNodes.add(nodes[j])
                    if (eqInText > 0) {
                        nameNodes.add(
                            WikitextAstNode.Text(
                                content = node.content.substring(0, eqInText),
                                startOffset = node.startOffset,
                                endOffset = eqOffset
                            )
                        )
                    }
                    val valueNodes = ArrayList<WikitextAstNode>(nodes.size - idx)
                    if (eqInText + 1 < node.content.length) {
                        valueNodes.add(
                            WikitextAstNode.Text(
                                content = node.content.substring(eqInText + 1),
                                startOffset = eqOffset + 1,
                                endOffset = node.endOffset
                            )
                        )
                    }
                    for (j in (idx + 1) until nodes.size) valueNodes.add(nodes[j])
                    return WikitextAstNode.ArgumentList.Entry(
                        nameNodes = nameNodes,
                        valueNodes = valueNodes,
                        rawNodes = nodes,
                        startOffset = startOffset,
                        endOffset = endOffset,
                        equalsOffset = eqOffset
                    )
                }
            }
        }
        return WikitextAstNode.ArgumentList.Entry(
            nameNodes = null,
            valueNodes = nodes,
            rawNodes = nodes,
            startOffset = startOffset,
            endOffset = endOffset,
            equalsOffset = null
        )
    }

    private enum class ScopeStop {
        NONE,
        TEMPLATE_CALL,      // stops on `|` or `}}`
        TEMPLATE_PARAM_NAME,// stops on `|` or `}}}`
        TEMPLATE_PARAM_DEF, // stops on `}}}`
        WIKI_LINK,          // stops on `|` or `]]`
        EXTERNAL_LINK       // stops on `]` or newline
    }

    private class ParserState(
        private val src: CharSequence,
        private val maxDepth: Int,
        private val extraColonParserFunctions: Set<String>
    ) {
        private val len: Int = src.length
        private var pos: Int = 0
        private var depth: Int = 0
        private val failedParamRefStarts = HashSet<Int>()

        fun parseTopLevel(): List<WikitextAstNode> {
            return parseSequence(ScopeStop.NONE)
        }

        private fun parseSequence(stop: ScopeStop): List<WikitextAstNode> {
            val out = ArrayList<WikitextAstNode>()
            var textStart = pos

            fun flushText(upTo: Int) {
                if (upTo > textStart) {
                    out.add(
                        WikitextAstNode.Text(
                            content = src.subSequence(textStart, upTo).toString(),
                            startOffset = textStart,
                            endOffset = upTo
                        )
                    )
                }
            }

            while (pos < len) {
                val c = src[pos]

                // Check scope stop delimiters before descending
                if (shouldStopHere(stop, c)) {
                    flushText(pos)
                    return out
                }

                // 1. HTML comment <!-- ... -->
                if (c == '<' && startsWith("<!--", pos)) {
                    flushText(pos)
                    out.add(parseComment())
                    textStart = pos
                    continue
                }

                // 2. HTML / Extension / Verbatim tag `<...>`
                if (c == '<') {
                    val tagNode = tryParseTag()
                    if (tagNode != null) {
                        flushText(tagNode.startOffset)
                        out.add(tagNode)
                        textStart = pos
                        continue
                    }
                }

                // 3. Brace constructs `{{{...}}}` and `{{...}}` with MediaWiki Preprocessor_Hash backtracking
                if (c == '{' && depth < maxDepth) {
                    val run = countRun(pos, '{')
                    if (run >= 2) {
                        // MediaWiki LanguageConverter `-{` immediately followed by `{{{param}}}` (`-{{{{param}}}}-`)
                        if (run == 4 && pos > 0 && src[pos - 1] == '-') {
                            pos++
                            continue
                        }
                        val take = chooseOpenBraceCount(run)
                        if (take == 3 && pos !in failedParamRefStarts) {
                            flushText(pos)
                            textStart = pos
                            val paramNode = tryParseTemplateParamRef()
                            if (paramNode != null) {
                                out.add(paramNode)
                                textStart = pos
                                continue
                            }
                            // No matching `}}}` (e.g. `{{{!}}` or `{{{tpl|a}}`):
                            // split leading `{` as literal text so remaining `{{...}}` parses cleanly.
                            failedParamRefStarts.add(pos)
                            pos++
                            continue
                        } else {
                            flushText(pos)
                            out.add(parseTemplateOrParserFunction())
                            textStart = pos
                            continue
                        }
                    }
                }

                // 4. Internal wiki link `[[...]]`
                if (c == '[' && pos + 1 < len && src[pos + 1] == '[' && depth < maxDepth) {
                    val savedPos = pos
                    val linkNode = tryParseWikiLink()
                    if (linkNode != null) {
                        flushText(savedPos)
                        out.add(linkNode)
                        textStart = pos
                        continue
                    }
                }

                // 5. External link `[http(s)://... label]` or `[{{{url|}}} label]`
                if (c == '[' &&
                    (pos + 1 >= len || src[pos + 1] != '[') &&
                    stop != ScopeStop.EXTERNAL_LINK &&
                    depth < maxDepth &&
                    looksLikeExternalLinkStart(pos + 1)
                ) {
                    val savedPos = pos
                    val extNode = tryParseExternalLink()
                    if (extNode != null) {
                        flushText(savedPos)
                        out.add(extNode)
                        textStart = pos
                        continue
                    }
                }

                pos++
            }

            flushText(pos)
            return out
        }

        private fun shouldStopHere(stop: ScopeStop, c: Char): Boolean = when (stop) {
            ScopeStop.NONE -> false
            ScopeStop.TEMPLATE_CALL -> {
                c == '|' || (c == '}' && pos + 1 < len && src[pos + 1] == '}')
            }
            ScopeStop.TEMPLATE_PARAM_NAME -> {
                c == '|' || (c == '}' && pos + 1 < len && src[pos + 1] == '}')
            }
            ScopeStop.TEMPLATE_PARAM_DEF -> {
                c == '}' && pos + 1 < len && src[pos + 1] == '}'
            }
            ScopeStop.WIKI_LINK -> {
                c == '|' || (c == ']' && pos + 1 < len && src[pos + 1] == ']')
            }
            ScopeStop.EXTERNAL_LINK -> {
                c == ']' || c == '\n' || c == '\r'
            }
        }

        private fun parseComment(): WikitextAstNode.Comment {
            val start = pos
            val closeIdx = indexOf("-->", pos + 4)
            pos = if (closeIdx >= 0) closeIdx + 3 else len
            return WikitextAstNode.Comment(
                raw = src.subSequence(start, pos).toString(),
                startOffset = start,
                endOffset = pos
            )
        }

        private fun tryParseTag(): WikitextAstNode? {
            val start = pos
            if (start + 2 >= len || src[start] != '<') return null
            var cur = start + 1
            val isClosing = src[cur] == '/'
            if (isClosing) cur++
            if (cur >= len || !src[cur].isLetter()) return null
            val nameStart = cur
            while (cur < len && (src[cur].isLetterOrDigit() || src[cur] == '-' || src[cur] == '_')) {
                cur++
            }
            val tagName = src.subSequence(nameStart, cur).toString()
            if (cur < len && !src[cur].isWhitespace() && src[cur] != '>' && src[cur] != '/') {
                return null
            }

            // Scan to matching `>`, honoring quotes AND nested `{{...}}` / `{{{...}}}` in attributes
            val attrStart = cur
            var quote: Char? = null
            var braceDepth = 0
            var closeGt = -1
            while (cur < len) {
                val ch = src[cur]
                if (ch == '{' && cur + 1 < len && src[cur + 1] == '{') {
                    val run = countRun(cur, '{')
                    braceDepth += run
                    cur += run
                    continue
                }
                if (ch == '}' && braceDepth > 0 && cur + 1 < len && src[cur + 1] == '}') {
                    val run = countRun(cur, '}')
                    braceDepth = (braceDepth - run).coerceAtLeast(0)
                    cur += run
                    continue
                }
                if (braceDepth == 0) {
                    if (quote != null) {
                        if (ch == quote) quote = null
                    } else {
                        if (ch == '"' || ch == '\'') {
                            quote = ch
                        } else if (ch == '>') {
                            closeGt = cur
                            break
                        } else if (ch == '<') {
                            // Unclosed `<tag` interrupted by another `<`
                            return null
                        }
                    }
                }
                cur++
            }
            if (closeGt < 0) return null

            val isSelfClosing = !isClosing && closeGt > attrStart && src[closeGt - 1] == '/'
            val attrEnd = if (isSelfClosing) closeGt - 1 else closeGt
            val attrRaw = if (attrEnd > attrStart) src.subSequence(attrStart, attrEnd).toString() else ""
            pos = closeGt + 1

            val lowerName = tagName.lowercase()
            if (!isClosing && !isSelfClosing && lowerName in VERBATIM_TAG_NAMES) {
                val bodyStart = pos
                val closeTagRange = findClosingVerbatimTag(lowerName, bodyStart)
                if (closeTagRange != null) {
                    val rawBody = src.subSequence(bodyStart, closeTagRange.first).toString()
                    pos = closeTagRange.second
                    return WikitextAstNode.Nowiki(
                        tagName = lowerName,
                        rawContent = rawBody,
                        startOffset = start,
                        endOffset = pos
                    )
                } else {
                    val rawBody = src.subSequence(bodyStart, len).toString()
                    pos = len
                    return WikitextAstNode.Nowiki(
                        tagName = lowerName,
                        rawContent = rawBody,
                        startOffset = start,
                        endOffset = pos
                    )
                }
            }

            val attrNodes = if (!isClosing && attrRaw.contains("{{") && depth < maxDepth) {
                ParserState(attrRaw, maxDepth - depth - 1, extraColonParserFunctions).parseTopLevel()
            } else {
                emptyList()
            }
            return WikitextAstNode.HtmlTag(
                tagName = tagName,
                attributesRaw = attrRaw,
                isClosing = isClosing,
                isSelfClosing = isSelfClosing,
                attributeNodes = attrNodes,
                startOffset = start,
                endOffset = pos
            )
        }

        private fun tryParseTemplateParamRef(): WikitextAstNode.TemplateParamRef? {
            val savedPos = pos
            pos += 3 // consume `{{{`
            depth++
            val nameNodes = parseSequence(ScopeStop.TEMPLATE_PARAM_NAME)
            var defaultNodes: List<WikitextAstNode>? = null
            if (pos < len && src[pos] == '|') {
                pos++ // consume first top-level `|`
                defaultNodes = parseSequence(ScopeStop.TEMPLATE_PARAM_DEF)
            }
            val hasThreeClose = pos + 2 < len && src[pos] == '}' && src[pos + 1] == '}' && src[pos + 2] == '}'
            if (hasThreeClose) {
                pos += 3
                depth--
                return WikitextAstNode.TemplateParamRef(
                    nameNodes = nameNodes,
                    defaultNodes = defaultNodes,
                    startOffset = savedPos,
                    endOffset = pos,
                    isClosed = true
                )
            }
            // Stopped on unmatched `}}` (2 closing braces, e.g. `{{{!}}`): backtrack to `{` + `{{...}}`
            if (pos + 1 < len && src[pos] == '}' && src[pos + 1] == '}') {
                pos = savedPos
                depth--
                return null
            }
            depth--
            return WikitextAstNode.TemplateParamRef(
                nameNodes = nameNodes,
                defaultNodes = defaultNodes,
                startOffset = savedPos,
                endOffset = pos,
                isClosed = false
            )
        }

        private fun parseTemplateOrParserFunction(): WikitextAstNode {
            val start = pos
            pos += 2 // consume `{{`
            depth++

            val segments = ArrayList<Triple<Int, Int, List<WikitextAstNode>>>(4)
            var isClosed = false
            while (pos <= len) {
                val segStart = pos
                val segNodes = parseSequence(ScopeStop.TEMPLATE_CALL)
                val segEnd = pos
                segments.add(Triple(segStart, segEnd, segNodes))

                if (pos < len && src[pos] == '|') {
                    pos++
                    continue
                }
                if (pos + 1 < len && src[pos] == '}' && src[pos + 1] == '}') {
                    pos += 2
                    isClosed = true
                }
                break
            }
            depth--

            val firstSeg = segments.firstOrNull()
            val targetNodes = firstSeg?.third.orEmpty()
            val parserFnSplit = trySplitParserFunctionHead(targetNodes)

            val extraEntries = ArrayList<WikitextAstNode.ArgumentList.Entry>((segments.size - 1).coerceAtLeast(0))
            val argsStart = segments.getOrNull(1)?.first ?: pos
            var argsEnd = argsStart
            for (i in 1 until segments.size) {
                val (sStart, sEnd, sNodes) = segments[i]
                extraEntries.add(splitArgumentEntry(sNodes, sStart, sEnd))
                argsEnd = sEnd
            }
            val argList = WikitextAstNode.ArgumentList(
                entries = extraEntries,
                startOffset = argsStart,
                endOffset = argsEnd
            )

            return if (parserFnSplit != null) {
                val (rawName, normalizedName, firstArgNodes) = parserFnSplit
                WikitextAstNode.ParserFunctionCall(
                    rawFunctionName = rawName,
                    normalizedName = normalizedName,
                    firstArgNodes = firstArgNodes,
                    extraArguments = argList,
                    isClosed = isClosed,
                    startOffset = start,
                    endOffset = pos
                )
            } else {
                WikitextAstNode.TemplateCall(
                    targetNodes = targetNodes,
                    arguments = argList,
                    isClosed = isClosed,
                    startOffset = start,
                    endOffset = pos
                )
            }
        }

        private fun trySplitParserFunctionHead(
            targetNodes: List<WikitextAstNode>
        ): Triple<String, String, List<WikitextAstNode>>? {
            if (targetNodes.isEmpty()) return null
            val prefixBuilder = StringBuilder()
            for (idx in targetNodes.indices) {
                val node = targetNodes[idx]
                when (node) {
                    is WikitextAstNode.Comment -> continue
                    is WikitextAstNode.Text -> {
                        val colonIdx = node.content.indexOf(':')
                        if (colonIdx >= 0) {
                            prefixBuilder.append(node.content, 0, colonIdx)
                            val rawName = prefixBuilder.toString().trim()
                            val normalized = rawName.lowercase()
                            val isFn = rawName.isNotEmpty() &&
                                normalized !in TRANSCLUSION_NAMESPACE_PREFIXES &&
                                (normalized.startsWith("#") ||
                                    normalized in COLON_PARSER_FUNCTIONS ||
                                    normalized in extraColonParserFunctions)
                            if (!isFn) return null

                            val firstArg = ArrayList<WikitextAstNode>(targetNodes.size - idx)
                            if (colonIdx + 1 < node.content.length) {
                                firstArg.add(
                                    WikitextAstNode.Text(
                                        content = node.content.substring(colonIdx + 1),
                                        startOffset = node.startOffset + colonIdx + 1,
                                        endOffset = node.endOffset
                                    )
                                )
                            }
                            for (j in (idx + 1) until targetNodes.size) {
                                firstArg.add(targetNodes[j])
                            }
                            return Triple(rawName, normalized, firstArg)
                        } else {
                            prefixBuilder.append(node.content)
                            // If a newline appeared before `:`, it is not a parser function
                            if (node.content.contains('\n') || node.content.contains('\r')) return null
                        }
                    }
                    else -> return null
                }
            }
            return null
        }

        private fun tryParseWikiLink(): WikitextAstNode.WikiLink? {
            val start = pos
            pos += 2 // consume `[[`
            depth++

            val segments = ArrayList<Triple<Int, Int, List<WikitextAstNode>>>(2)
            var closed = false
            while (pos <= len) {
                val segStart = pos
                val segNodes = parseSequence(ScopeStop.WIKI_LINK)
                val segEnd = pos
                segments.add(Triple(segStart, segEnd, segNodes))

                if (pos < len && src[pos] == '|') {
                    pos++
                    continue
                }
                if (pos + 1 < len && src[pos] == ']' && src[pos + 1] == ']') {
                    pos += 2
                    closed = true
                }
                break
            }
            depth--

            if (!closed) {
                // Backtrack on unclosed `[[` so it never swallows enclosing templates/parser functions
                pos = start
                return null
            }

            val targetNodes = segments.firstOrNull()?.third.orEmpty()
            val extra = ArrayList<WikitextAstNode.ArgumentList.Entry>((segments.size - 1).coerceAtLeast(0))
            for (i in 1 until segments.size) {
                val (sStart, sEnd, sNodes) = segments[i]
                extra.add(splitArgumentEntry(sNodes, sStart, sEnd))
            }
            return WikitextAstNode.WikiLink(
                targetNodes = targetNodes,
                segments = extra,
                startOffset = start,
                endOffset = pos
            )
        }

        private fun tryParseExternalLink(): WikitextAstNode.ExternalLink? {
            val start = pos
            pos += 1 // consume `[`
            depth++
            val inner = parseSequence(ScopeStop.EXTERNAL_LINK)
            val closed = pos < len && src[pos] == ']'
            if (closed) pos += 1
            depth--
            if (!closed) {
                pos = start
                return null
            }
            // Split first whitespace in direct Text nodes into urlNodes vs labelNodes
            val urlNodes = ArrayList<WikitextAstNode>()
            val labelNodes = ArrayList<WikitextAstNode>()
            var inLabel = false
            for (node in inner) {
                if (inLabel) {
                    labelNodes.add(node)
                } else if (node is WikitextAstNode.Text) {
                    val wsIdx = node.content.indexOfFirst { it == ' ' || it == '\t' }
                    if (wsIdx >= 0) {
                        if (wsIdx > 0) {
                            urlNodes.add(
                                WikitextAstNode.Text(
                                    content = node.content.substring(0, wsIdx),
                                    startOffset = node.startOffset,
                                    endOffset = node.startOffset + wsIdx
                                )
                            )
                        }
                        if (wsIdx + 1 < node.content.length) {
                            labelNodes.add(
                                WikitextAstNode.Text(
                                    content = node.content.substring(wsIdx + 1),
                                    startOffset = node.startOffset + wsIdx + 1,
                                    endOffset = node.endOffset
                                )
                            )
                        }
                        inLabel = true
                    } else {
                        urlNodes.add(node)
                    }
                } else {
                    urlNodes.add(node)
                }
            }
            return WikitextAstNode.ExternalLink(
                urlNodes = urlNodes,
                labelNodes = labelNodes,
                startOffset = start,
                endOffset = pos
            )
        }

        private fun looksLikeExternalLinkStart(index: Int): Boolean {
            if (index >= len) return false
            return startsWithIgnoreCase("http://", index) ||
                startsWithIgnoreCase("https://", index) ||
                startsWith("//", index) ||
                startsWith("{{{", index)
        }

        private fun chooseOpenBraceCount(run: Int): Int = when {
            run == 3 -> 3
            run == 2 -> 2
            run == 4 -> 2
            run == 5 -> 2 // `{{{{{1|a}}}}}` => `{{` + `{{{1|a}}}`
            run % 3 == 0 -> 3
            else -> 2
        }

        private fun countRun(start: Int, ch: Char): Int {
            var r = 0
            while (start + r < len && src[start + r] == ch) r++
            return r
        }

        private fun startsWith(prefix: String, offset: Int): Boolean {
            if (offset < 0 || offset + prefix.length > len) return false
            for (i in prefix.indices) {
                if (src[offset + i] != prefix[i]) return false
            }
            return true
        }

        private fun startsWithIgnoreCase(prefix: String, offset: Int): Boolean {
            if (offset < 0 || offset + prefix.length > len) return false
            for (i in prefix.indices) {
                val a = src[offset + i]
                val b = prefix[i]
                if (a != b && a.lowercaseChar() != b.lowercaseChar()) return false
            }
            return true
        }

        private fun indexOf(needle: String, fromIndex: Int): Int {
            val maxStart = len - needle.length
            var i = fromIndex
            while (i <= maxStart) {
                if (startsWith(needle, i)) return i
                i++
            }
            return -1
        }

        private fun findClosingVerbatimTag(lowerTagName: String, fromIndex: Int): Pair<Int, Int>? {
            val needle = "</$lowerTagName"
            var i = fromIndex
            val maxStart = len - needle.length
            while (i <= maxStart) {
                if (startsWithIgnoreCase(needle, i)) {
                    var cur = i + needle.length
                    while (cur < len && src[cur].isWhitespace()) cur++
                    if (cur < len && src[cur] == '>') {
                        return i to (cur + 1)
                    }
                }
                i++
            }
            return null
        }
    }
}
