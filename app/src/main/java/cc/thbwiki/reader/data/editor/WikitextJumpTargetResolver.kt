package cc.thbwiki.reader.data.editor

import androidx.compose.runtime.Immutable
import cc.thbwiki.reader.data.template.WikitextAstNode
import cc.thbwiki.reader.data.template.WikitextAstParser
import cc.thbwiki.reader.data.template.WikitextTemplateAnalyzer
import cc.thbwiki.reader.ui.navigation.ThbWikiLinkRouter
import cc.thbwiki.reader.ui.navigation.ThbWikiLinkTarget

enum class WikitextJumpKind(val badge: String) {
    ARTICLE("词条"),
    TEMPLATE("模板"),
    LUA_MODULE("模块"),
    FILE("文件"),
    CATEGORY("分类")
}

/**
 * Resolved one-click navigation target extracted from either the user's selected text or the
 * Wikitext construct under the cursor (`[[词条#锚点|显示]]`, `{{模板|...}}`, `{{#invoke:模块|函数}}`,
 * `[[文件:...]]`, `[[分类:...]]`, or THBWiki URLs).
 */
@Immutable
data class WikitextJumpTarget(
    val kind: WikitextJumpKind,
    val displayLabel: String,
    val routeTarget: String,
    val bareName: String,
    val functionName: String? = null,
    val anchor: String? = null,
    val sourceStart: Int,
    val sourceEnd: Int
)

/**
 * Pure Kotlin jump target resolver reusing [WikitextLinkScanner], [WikitextAstParser],
 * [WikitextTemplateAnalyzer], and [ThbWikiLinkRouter].
 */
object WikitextJumpTargetResolver {

    private val FILE_PREFIXES = listOf("文件:", "File:", "Image:", "图像:")
    private val CATEGORY_PREFIXES = listOf("分类:", "Category:")
    private val TEMPLATE_PREFIXES = listOf("模板:", "Template:")
    private val MODULE_PREFIXES = listOf("模块:", "Module:")
    private val IGNORED_MAGIC_WORDS = setOf(
        "!", "=", "(", ")", "!-", "!!",
        "PAGENAME", "FULLPAGENAME", "BASEPAGENAME", "SUBPAGENAME", "NAMESPACE", "SITENAME"
    )
    private val MULTI_SPACE_REGEX = Regex("[ \\t]+")

    fun resolve(
        text: CharSequence,
        selectionStart: Int,
        selectionEnd: Int = selectionStart,
        interwikiPrefixes: Set<String> = emptySet(),
        pageTitle: String? = null
    ): WikitextJumpTarget? {
        val len = text.length
        if (len == 0) return null
        val safeStart = selectionStart.coerceIn(0, len)
        val safeEnd = selectionEnd.coerceIn(safeStart, len)

        // 1. If user selected text, interpret the selection directly first.
        //    Do NOT fall back to an enclosing TemplateCall (e.g. `{{fact|selected prose}}`),
        //    only fall back if the selection sits inside a `[[...]]` internal link.
        if (safeEnd > safeStart) {
            val selected = text.subSequence(safeStart, safeEnd).toString().trim()
            if (selected.isNotEmpty() && selected.length <= 240) {
                resolveFromSelectedSnippet(
                    snippet = selected,
                    sourceStart = safeStart,
                    sourceEnd = safeEnd,
                    interwikiPrefixes = interwikiPrefixes,
                    pageTitle = pageTitle
                )?.let { return it }
            }
            return resolveWikiLinkAtOffset(
                text = text,
                offset = safeStart,
                interwikiPrefixes = interwikiPrefixes,
                pageTitle = pageTitle
            )
        }

        // 2. Otherwise resolve construct at cursor
        val probeOffset = safeStart
        return resolveAtOffset(
            text = text,
            offset = probeOffset,
            interwikiPrefixes = interwikiPrefixes,
            pageTitle = pageTitle
        )
    }

    /**
     * Resolves ONLY an enclosing `[[...]]` wiki link (including relative `/subpage` and `../sibling`
     * links, files, and categories) at [offset]. Never resolves enclosing templates or plain prose.
     * Used for long-press / selection jump on internal links in the editor canvas.
     */
    fun resolveWikiLinkAtOffset(
        text: CharSequence,
        offset: Int,
        interwikiPrefixes: Set<String> = emptySet(),
        pageTitle: String? = null
    ): WikitextJumpTarget? {
        val len = text.length
        if (len < 4) return null
        val safeOffset = offset.coerceIn(0, len)

        val ast = WikitextAstParser.parse(text)
        resolveInnermostWikiLinkNode(ast, safeOffset, interwikiPrefixes, pageTitle)?.let { return it }

        val scannedLinks = WikitextLinkScanner.scan(text, interwikiPrefixes, pageTitle)
        val hit = scannedLinks.firstOrNull { safeOffset in (it.startIndex - 2)..(it.endIndex + 2) } ?: return null
        return classifyCanonicalTitle(
            rawTitle = hit.normalizedTitle,
            sourceStart = hit.startIndex,
            sourceEnd = hit.endIndex,
            interwikiPrefixes = interwikiPrefixes,
            pageTitle = pageTitle
        )
    }

    private fun resolveInnermostWikiLinkNode(
        nodes: List<WikitextAstNode>,
        offset: Int,
        interwikiPrefixes: Set<String>,
        pageTitle: String?
    ): WikitextJumpTarget? {
        for (node in nodes) {
            if (offset < node.startOffset || offset > node.endOffset) continue
            when (node) {
                is WikitextAstNode.Comment,
                is WikitextAstNode.Nowiki -> return null

                is WikitextAstNode.WikiLink -> {
                    for (seg in node.segments) {
                        if (offset in seg.startOffset..seg.endOffset) {
                            resolveInnermostWikiLinkNode(seg.rawNodes, offset, interwikiPrefixes, pageTitle)?.let { return it }
                        }
                    }
                    return extractFromWikiLink(node, interwikiPrefixes, pageTitle)
                }

                is WikitextAstNode.TemplateCall -> {
                    for (entry in node.arguments.entries) {
                        if (offset in entry.startOffset..entry.endOffset) {
                            resolveInnermostWikiLinkNode(entry.rawNodes, offset, interwikiPrefixes, pageTitle)?.let { return it }
                        }
                    }
                    resolveInnermostWikiLinkNode(node.targetNodes, offset, interwikiPrefixes, pageTitle)?.let { return it }
                }

                is WikitextAstNode.ParserFunctionCall -> {
                    for (arg in node.allArgs) {
                        resolveInnermostWikiLinkNode(arg, offset, interwikiPrefixes, pageTitle)?.let { return it }
                    }
                }

                is WikitextAstNode.TemplateParamRef -> {
                    resolveInnermostWikiLinkNode(node.nameNodes, offset, interwikiPrefixes, pageTitle)?.let { return it }
                    node.defaultNodes?.let { def ->
                        resolveInnermostWikiLinkNode(def, offset, interwikiPrefixes, pageTitle)?.let { return it }
                    }
                }

                else -> Unit
            }
        }
        return null
    }

    private fun resolveFromSelectedSnippet(
        snippet: String,
        sourceStart: Int,
        sourceEnd: Int,
        interwikiPrefixes: Set<String>,
        pageTitle: String?
    ): WikitextJumpTarget? {
        // Check THBWiki URL via ThbWikiLinkRouter
        if (snippet.startsWith("http://", ignoreCase = true) || snippet.startsWith("https://", ignoreCase = true)) {
            val routed = ThbWikiLinkRouter.resolveUrl(snippet)
            if (routed is ThbWikiLinkTarget.Article) {
                return classifyCanonicalTitle(
                    rawTitle = routed.title,
                    sourceStart = sourceStart,
                    sourceEnd = sourceEnd,
                    interwikiPrefixes = interwikiPrefixes,
                    pageTitle = pageTitle
                )
            }
        }

        // Check if selection itself contains a structured Wikitext node (`[[...]]`, `{{...}}`, `{{#invoke:...}}`)
        if (snippet.contains("[[") || snippet.contains("{{")) {
            val ast = WikitextAstParser.parse(snippet)
            val fromAst = findBestJumpNodeInList(ast, baseOffset = sourceStart, interwikiPrefixes = interwikiPrefixes, pageTitle = pageTitle)
            if (fromAst != null) return fromAst
        }

        // Check if selection is a single-line plain page/module/template/file/category title
        if (!snippet.contains('\n') && !snippet.contains('\r') && !containsIllegalSelectionChars(snippet)) {
            val cleaned = snippet.trim()
            if (cleaned.isNotEmpty() && cleaned.length <= 120) {
                return classifyCanonicalTitle(
                    rawTitle = cleaned,
                    sourceStart = sourceStart,
                    sourceEnd = sourceEnd,
                    interwikiPrefixes = interwikiPrefixes,
                    pageTitle = pageTitle
                )
            }
        }
        return null
    }

    private fun resolveAtOffset(
        text: CharSequence,
        offset: Int,
        interwikiPrefixes: Set<String>,
        pageTitle: String?
    ): WikitextJumpTarget? {
        // Fast check via WikitextLinkScanner for standard internal & file links
        val scannedLinks = WikitextLinkScanner.scan(text, interwikiPrefixes, pageTitle)
        val hitLink = scannedLinks.firstOrNull { offset in (it.startIndex - 2)..(it.endIndex + 2) }

        // Parse AST for complete innermost construct (handling [[分类:...]], #anchor, {{模板}}, {{#invoke:模块}})
        val ast = WikitextAstParser.parse(text)
        val innermost = resolveInnermostAstNode(ast, offset, interwikiPrefixes, pageTitle)
        if (innermost != null) return innermost

        // Fallback to hitLink if AST did not capture it
        if (hitLink != null) {
            return classifyCanonicalTitle(
                rawTitle = hitLink.normalizedTitle,
                sourceStart = hitLink.startIndex,
                sourceEnd = hitLink.endIndex,
                interwikiPrefixes = interwikiPrefixes,
                pageTitle = pageTitle
            )
        }

        // Check if cursor is on a bare THBWiki URL on the current line
        return resolveUrlAtOffset(text, offset, interwikiPrefixes, pageTitle)
    }

    private fun resolveInnermostAstNode(
        nodes: List<WikitextAstNode>,
        offset: Int,
        interwikiPrefixes: Set<String>,
        pageTitle: String?
    ): WikitextJumpTarget? {
        for (node in nodes) {
            if (offset < node.startOffset || offset > node.endOffset) continue
            when (node) {
                is WikitextAstNode.Comment,
                is WikitextAstNode.Nowiki -> return null

                is WikitextAstNode.WikiLink -> {
                    // Prefer nested link inside caption if cursor is inside a caption link
                    for (seg in node.segments) {
                        if (offset in seg.startOffset..seg.endOffset) {
                            resolveInnermostAstNode(seg.rawNodes, offset, interwikiPrefixes, pageTitle)?.let { return it }
                        }
                    }
                    return extractFromWikiLink(node, interwikiPrefixes, pageTitle)
                }

                is WikitextAstNode.ParserFunctionCall -> {
                    for (arg in node.allArgs) {
                        resolveInnermostAstNode(arg, offset, interwikiPrefixes, pageTitle)?.let { return it }
                    }
                    if (node.normalizedName == "#invoke") {
                        return extractFromInvoke(node)
                    }
                }

                is WikitextAstNode.TemplateCall -> {
                    for (entry in node.arguments.entries) {
                        if (offset in entry.startOffset..entry.endOffset) {
                            // Inside a template argument: resolve nested links/modules only,
                            // never hijack argument prose as a template jump target.
                            return resolveInnermostAstNode(entry.rawNodes, offset, interwikiPrefixes, pageTitle)
                        }
                    }
                    resolveInnermostAstNode(node.targetNodes, offset, interwikiPrefixes, pageTitle)?.let { return it }
                    val targetEnd = node.targetNodes.lastOrNull()?.endOffset ?: (node.startOffset + 2)
                    if (offset in node.startOffset..targetEnd) {
                        return extractFromTemplateCall(node)
                    }
                    return null
                }

                is WikitextAstNode.TemplateParamRef -> {
                    resolveInnermostAstNode(node.nameNodes, offset, interwikiPrefixes, pageTitle)?.let { return it }
                    node.defaultNodes?.let { def ->
                        resolveInnermostAstNode(def, offset, interwikiPrefixes, pageTitle)?.let { return it }
                    }
                }

                is WikitextAstNode.ExternalLink -> {
                    val rawUrl = WikitextAstParser.extractPlainText(node.urlNodes, includeNowiki = false).trim()
                    val routed = ThbWikiLinkRouter.resolveUrl(rawUrl)
                    if (routed is ThbWikiLinkTarget.Article) {
                        return classifyCanonicalTitle(
                            rawTitle = routed.title,
                            sourceStart = node.startOffset,
                            sourceEnd = node.endOffset,
                            interwikiPrefixes = interwikiPrefixes,
                            pageTitle = pageTitle
                        )
                    }
                }

                else -> Unit
            }
        }
        return null
    }

    private fun findBestJumpNodeInList(
        nodes: List<WikitextAstNode>,
        baseOffset: Int,
        interwikiPrefixes: Set<String>,
        pageTitle: String?
    ): WikitextJumpTarget? {
        for (node in nodes) {
            when (node) {
                is WikitextAstNode.WikiLink -> {
                    extractFromWikiLink(node, interwikiPrefixes, pageTitle)?.let {
                        return it.copy(
                            sourceStart = baseOffset + node.startOffset,
                            sourceEnd = baseOffset + node.endOffset
                        )
                    }
                }
                is WikitextAstNode.ParserFunctionCall -> {
                    if (node.normalizedName == "#invoke") {
                        extractFromInvoke(node)?.let {
                            return it.copy(
                                sourceStart = baseOffset + node.startOffset,
                                sourceEnd = baseOffset + node.endOffset
                            )
                        }
                    }
                    node.allArgs.forEach { arg ->
                        findBestJumpNodeInList(arg, baseOffset, interwikiPrefixes, pageTitle)?.let { return it }
                    }
                }
                is WikitextAstNode.TemplateCall -> {
                    extractFromTemplateCall(node)?.let {
                        return it.copy(
                            sourceStart = baseOffset + node.startOffset,
                            sourceEnd = baseOffset + node.endOffset
                        )
                    }
                }
                else -> Unit
            }
        }
        return null
    }

    private fun extractFromWikiLink(
        node: WikitextAstNode.WikiLink,
        interwikiPrefixes: Set<String>,
        pageTitle: String?
    ): WikitextJumpTarget? {
        if (!WikitextAstParser.isPureLiteral(node.targetNodes, allowNowiki = false)) return null
        val raw = WikitextAstParser.extractPlainText(node.targetNodes, includeNowiki = false).trim()
        if (raw.isEmpty() || raw.startsWith("#")) return null
        // SMW property syntax `[[属性::值]]` -> jump to value or property only if not SMW annotation
        val smwIdx = raw.indexOf("::")
        val effectiveTarget = if (smwIdx > 0) {
            val propName = raw.substring(0, smwIdx).trim()
            if (propName.isNotEmpty()) "属性:$propName" else return null
        } else {
            raw
        }
        return classifyCanonicalTitle(
            rawTitle = effectiveTarget,
            sourceStart = node.startOffset,
            sourceEnd = node.endOffset,
            interwikiPrefixes = interwikiPrefixes,
            pageTitle = pageTitle
        )
    }

    private fun extractFromInvoke(
        node: WikitextAstNode.ParserFunctionCall
    ): WikitextJumpTarget? {
        if (!WikitextAstParser.isPureLiteral(node.firstArgNodes, allowNowiki = false)) return null
        val rawMod = WikitextAstParser.extractPlainText(node.firstArgNodes, includeNowiki = false).trim()
        val bareMod = WikitextTemplateAnalyzer.normalizeModuleName(rawMod)
        if (bareMod.isEmpty()) return null
        val fnName = node.extraArguments.entries.firstOrNull()
            ?.takeIf { WikitextAstParser.isPureLiteral(it.rawNodes, allowNowiki = false) }
            ?.let { WikitextAstParser.extractPlainText(it.rawNodes, includeNowiki = false).trim() }
            ?.takeIf { it.isNotEmpty() && !it.contains('=') && !it.contains('\n') }
        val display = if (fnName != null) "$bareMod.$fnName" else bareMod
        return WikitextJumpTarget(
            kind = WikitextJumpKind.LUA_MODULE,
            displayLabel = display,
            routeTarget = "模块:$bareMod",
            bareName = bareMod,
            functionName = fnName,
            sourceStart = node.startOffset,
            sourceEnd = node.endOffset
        )
    }

    private fun extractFromTemplateCall(
        node: WikitextAstNode.TemplateCall
    ): WikitextJumpTarget? {
        if (!WikitextAstParser.isPureLiteral(node.targetNodes, allowNowiki = false)) return null
        val rawName = WikitextAstParser.extractPlainText(node.targetNodes, includeNowiki = false).trim()
        if (rawName.isEmpty() || rawName.startsWith("/") || rawName.startsWith("#")) return null
        val bare = WikitextTemplateAnalyzer.normalizeTemplateName(rawName)
        if (bare.isEmpty() || bare.uppercase() in IGNORED_MAGIC_WORDS) return null
        return WikitextJumpTarget(
            kind = WikitextJumpKind.TEMPLATE,
            displayLabel = bare,
            routeTarget = "模板:$bare",
            bareName = bare,
            sourceStart = node.startOffset,
            sourceEnd = node.endOffset
        )
    }

    private fun classifyCanonicalTitle(
        rawTitle: String,
        sourceStart: Int,
        sourceEnd: Int,
        interwikiPrefixes: Set<String>,
        pageTitle: String? = null
    ): WikitextJumpTarget? {
        val rawTrimmed = rawTitle.trim()
        val hadLeadingColon = rawTrimmed.startsWith(":")
        val trimmed = if (hadLeadingColon) rawTrimmed.trimStart(':').trim() else rawTrimmed
        if (trimmed.isEmpty()) return null

        val hashIdx = trimmed.indexOf('#')
        val rawPagePart = normalizeTitlePart(if (hashIdx >= 0) trimmed.substring(0, hashIdx) else trimmed)
        val anchor = if (hashIdx >= 0) {
            trimmed.substring(hashIdx + 1).replace('_', ' ').trim().takeIf { it.isNotEmpty() }
        } else {
            null
        }
        if (rawPagePart.isEmpty()) return null

        val isRelative = !hadLeadingColon && (
            rawPagePart.startsWith("/") ||
                rawPagePart == ".." ||
                rawPagePart.startsWith("../")
            )
        val pagePart = if (isRelative) {
            WikitextLinkScanner.resolveRelativeSubpageTitle(rawPagePart, pageTitle) ?: return null
        } else {
            rawPagePart
        }
        if (pagePart.isEmpty()) return null

        if (interwikiPrefixes.isNotEmpty()) {
            val colonIdx = pagePart.indexOf(':')
            if (colonIdx > 0) {
                val prefix = pagePart.substring(0, colonIdx).trim().lowercase()
                if (prefix in interwikiPrefixes) return null
            }
        }

        for (prefix in MODULE_PREFIXES) {
            if (pagePart.startsWith(prefix, ignoreCase = true)) {
                val bare = normalizeTitlePart(pagePart.substring(prefix.length))
                if (bare.isEmpty()) return null
                return WikitextJumpTarget(
                    kind = WikitextJumpKind.LUA_MODULE,
                    displayLabel = bare,
                    routeTarget = "模块:$bare",
                    bareName = bare,
                    anchor = anchor,
                    sourceStart = sourceStart,
                    sourceEnd = sourceEnd
                )
            }
        }

        for (prefix in TEMPLATE_PREFIXES) {
            if (pagePart.startsWith(prefix, ignoreCase = true)) {
                val bare = normalizeTitlePart(pagePart.substring(prefix.length))
                if (bare.isEmpty()) return null
                return WikitextJumpTarget(
                    kind = WikitextJumpKind.TEMPLATE,
                    displayLabel = bare,
                    routeTarget = "模板:$bare",
                    bareName = bare,
                    anchor = anchor,
                    sourceStart = sourceStart,
                    sourceEnd = sourceEnd
                )
            }
        }

        for (prefix in FILE_PREFIXES) {
            if (pagePart.startsWith(prefix, ignoreCase = true)) {
                val bare = normalizeTitlePart(pagePart.substring(prefix.length))
                if (bare.isEmpty()) return null
                return WikitextJumpTarget(
                    kind = WikitextJumpKind.FILE,
                    displayLabel = bare,
                    routeTarget = "文件:$bare",
                    bareName = bare,
                    anchor = anchor,
                    sourceStart = sourceStart,
                    sourceEnd = sourceEnd
                )
            }
        }

        for (prefix in CATEGORY_PREFIXES) {
            if (pagePart.startsWith(prefix, ignoreCase = true)) {
                val bare = normalizeTitlePart(pagePart.substring(prefix.length))
                if (bare.isEmpty()) return null
                return WikitextJumpTarget(
                    kind = WikitextJumpKind.CATEGORY,
                    displayLabel = bare,
                    routeTarget = "分类:$bare",
                    bareName = bare,
                    anchor = anchor,
                    sourceStart = sourceStart,
                    sourceEnd = sourceEnd
                )
            }
        }

        val route = if (anchor != null) "$pagePart#$anchor" else pagePart
        return WikitextJumpTarget(
            kind = WikitextJumpKind.ARTICLE,
            displayLabel = route,
            routeTarget = route,
            bareName = pagePart,
            anchor = anchor,
            sourceStart = sourceStart,
            sourceEnd = sourceEnd
        )
    }

    private fun resolveUrlAtOffset(
        text: CharSequence,
        offset: Int,
        interwikiPrefixes: Set<String>,
        pageTitle: String?
    ): WikitextJumpTarget? {
        val len = text.length
        var start = offset.coerceIn(0, len)
        while (start > 0 && !text[start - 1].isWhitespace() && text[start - 1] != '[' && text[start - 1] != ']') {
            start--
        }
        var end = offset.coerceIn(0, len)
        while (end < len && !text[end].isWhitespace() && text[end] != '[' && text[end] != ']') {
            end++
        }
        if (end <= start) return null
        val token = text.subSequence(start, end).toString()
        if (!token.startsWith("http://", ignoreCase = true) && !token.startsWith("https://", ignoreCase = true)) {
            return null
        }
        val routed = ThbWikiLinkRouter.resolveUrl(token) as? ThbWikiLinkTarget.Article ?: return null
        return classifyCanonicalTitle(
            rawTitle = routed.title,
            sourceStart = start,
            sourceEnd = end,
            interwikiPrefixes = interwikiPrefixes,
            pageTitle = pageTitle
        )
    }

    private fun containsIllegalSelectionChars(raw: String): Boolean {
        for (c in raw) {
            when (c) {
                '<', '>', '{', '}', '[', ']', '|', '=' -> return true
            }
        }
        return false
    }

    private fun normalizeTitlePart(raw: String): String =
        raw.replace('_', ' ')
            .replace(MULTI_SPACE_REGEX, " ")
            .trim()
}
