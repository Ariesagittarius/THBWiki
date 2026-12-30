package cc.thbwiki.reader.data.template

/**
 * Pure Kotlin extractor for template transclusion sections (`<onlyinclude>`, `<noinclude>`,
 * `<includeonly>`), HTML comment masking, and `/doc` or `<noinclude>` usage skeleton hints.
 */
internal object WikitextTemplateDocExtractor {

    private val NOINCLUDE_REGEX = Regex("""<noinclude\b[^>]*>([\s\S]*?)</noinclude\s*>""", RegexOption.IGNORE_CASE)
    private val ONLYINCLUDE_REGEX = Regex("""<onlyinclude\b[^>]*>([\s\S]*?)</onlyinclude\s*>""", RegexOption.IGNORE_CASE)
    private val INCLUDEONLY_TAG_REGEX = Regex("""</?includeonly\b[^>]*>""", RegexOption.IGNORE_CASE)

    data class SplitSections(
        val rawBody: String,
        val noincludeDoc: String
    )

    data class DocSkeletonExtraction(
        val paramOrder: List<String>,
        val descriptions: Map<String, String>,
        val requiredParams: Set<String>,
        val deprecatedParams: Set<String>,
        val rawSnippet: String?
    )

    fun splitTemplateSections(rawWikitext: String): SplitSections {
        if (rawWikitext.isBlank()) return SplitSections("", "")
        val commentMasked = maskHtmlComments(rawWikitext)

        val noincludeRanges = NOINCLUDE_REGEX.findAll(commentMasked).map { it.range }.toList()
        val noincludeDoc = noincludeRanges
            .mapNotNull { range ->
                val rawSlice = rawWikitext.substring(range.first, range.last + 1)
                NOINCLUDE_REGEX.matchEntire(rawSlice)?.groupValues?.getOrNull(1)?.trim()
            }
            .filter { it.isNotEmpty() }
            .joinToString("\n\n")

        val onlyincludeMatches = ONLYINCLUDE_REGEX.findAll(commentMasked).toList()
        val rawBody = if (onlyincludeMatches.isNotEmpty()) {
            onlyincludeMatches.joinToString("") { m ->
                val innerRange = m.groups[1]?.range ?: return@joinToString ""
                val slice = rawWikitext.substring(innerRange.first, innerRange.last + 1)
                val innerMasked = maskHtmlComments(slice)
                stripRangesPreservingLength(slice, NOINCLUDE_REGEX.findAll(innerMasked).map { it.range }.toList())
                    .replace(INCLUDEONLY_TAG_REGEX, "")
            }
        } else {
            stripRangesPreservingLength(rawWikitext, noincludeRanges)
                .replace(INCLUDEONLY_TAG_REGEX, "")
        }

        return SplitSections(rawBody = rawBody, noincludeDoc = noincludeDoc)
    }

    /**
     * Replaces every non-newline character inside `<!-- ... -->` HTML comments with a space
     * so character positions and line offsets remain intact.
     */
    fun maskHtmlComments(text: String): String {
        if (!text.contains("<!--")) return text
        val chars = text.toCharArray()
        var i = 0
        val n = chars.size
        while (i < n - 3) {
            if (chars[i] == '<' && chars[i + 1] == '!' && chars[i + 2] == '-' && chars[i + 3] == '-') {
                val close = text.indexOf("-->", i + 4)
                val stop = if (close >= 0) close + 3 else n
                for (k in i until stop) {
                    if (chars[k] != '\n' && chars[k] != '\r') {
                        chars[k] = ' '
                    }
                }
                i = stop
            } else {
                i++
            }
        }
        return String(chars)
    }

    private fun stripRangesPreservingLength(src: String, ranges: List<IntRange>): String {
        if (ranges.isEmpty()) return src
        val chars = src.toCharArray()
        for (r in ranges) {
            val lo = r.first.coerceAtLeast(0)
            val hi = r.last.coerceAtMost(chars.lastIndex)
            for (k in lo..hi) {
                if (chars[k] != '\n' && chars[k] != '\r') chars[k] = ' '
            }
        }
        return String(chars)
    }

    fun extractDocSkeleton(docText: String, bareTemplateName: String): DocSkeletonExtraction {
        if (docText.isBlank()) {
            return DocSkeletonExtraction(emptyList(), emptyMap(), emptySet(), emptySet(), null)
        }
        val codeBlockRegexes = listOf(
            Regex("""<pre\b[^>]*>([\s\S]*?)</pre\s*>""", RegexOption.IGNORE_CASE),
            Regex("""<syntaxhighlight\b[^>]*>([\s\S]*?)</syntaxhighlight\s*>""", RegexOption.IGNORE_CASE),
            Regex("""<source\b[^>]*>([\s\S]*?)</source\s*>""", RegexOption.IGNORE_CASE),
            Regex("""<nowiki\b[^>]*>([\s\S]*?)</nowiki\s*>""", RegexOption.IGNORE_CASE)
        )
        val candidates = mutableListOf<String>()
        for (rx in codeBlockRegexes) {
            rx.findAll(docText).forEach { m ->
                val block = m.groupValues[1].trim()
                if (block.contains("{{") && block.contains("|")) {
                    candidates += block
                }
            }
        }
        val spacePreBuilder = StringBuilder()
        for (line in docText.lines()) {
            if (line.startsWith(" ")) {
                spacePreBuilder.append(line.drop(1)).append('\n')
            } else {
                val flushed = spacePreBuilder.toString().trim()
                if (flushed.contains("{{") && flushed.contains("|")) {
                    candidates += flushed
                }
                spacePreBuilder.setLength(0)
            }
        }
        val tailFlushed = spacePreBuilder.toString().trim()
        if (tailFlushed.contains("{{") && tailFlushed.contains("|")) {
            candidates += tailFlushed
        }

        if (candidates.isEmpty()) {
            return DocSkeletonExtraction(emptyList(), emptyMap(), emptySet(), emptySet(), null)
        }

        val bestBlock = candidates.maxByOrNull { block ->
            val nameMatchBonus = if (bareTemplateName.isNotBlank() &&
                block.contains(bareTemplateName, ignoreCase = true)
            ) 1000 else 0
            nameMatchBonus + block.count { it == '|' }
        } ?: return DocSkeletonExtraction(emptyList(), emptyMap(), emptySet(), emptySet(), null)

        val firstCall = WikitextAstParser.parse(bestBlock)
            .filterIsInstance<WikitextAstNode.TemplateCall>()
            .firstOrNull { it.arguments.entries.isNotEmpty() }
            ?: return DocSkeletonExtraction(emptyList(), emptyMap(), emptySet(), emptySet(), bestBlock)

        val paramOrder = mutableListOf<String>()
        val descriptions = linkedMapOf<String, String>()
        val requiredParams = linkedSetOf<String>()
        val deprecatedParams = linkedSetOf<String>()

        var positionalCounter = 0
        for (entry in firstCall.arguments.entries) {
            if (entry.isNamed) {
                val rawKey = WikitextAstParser.extractPlainText(entry.nameNodes.orEmpty(), includeNowiki = false).trim()
                if (rawKey.isEmpty() || rawKey.contains('\n')) continue
                val rawVal = renderDocValueWithComments(entry.valueNodes)
                val hint = cleanDocInlineHint(rawVal)
                if (rawKey !in paramOrder) paramOrder += rawKey
                if (hint.isNotEmpty() && rawKey !in descriptions) {
                    descriptions[rawKey] = hint
                }
                if (hint.contains("必填") || hint.contains("必须") || hint.contains("required", ignoreCase = true)) {
                    requiredParams += rawKey
                }
                if (hint.contains("废弃") || hint.contains("已弃用") || hint.contains("deprecated", ignoreCase = true)) {
                    deprecatedParams += rawKey
                }
            } else {
                val rawVal = renderDocValueWithComments(entry.rawNodes)
                if (rawVal.isBlank()) continue
                positionalCounter++
                val key = positionalCounter.toString()
                val hint = cleanDocInlineHint(rawVal)
                if (key !in paramOrder) paramOrder += key
                if (hint.isNotEmpty() && key !in descriptions) {
                    descriptions[key] = hint
                }
            }
        }

        return DocSkeletonExtraction(
            paramOrder = paramOrder,
            descriptions = descriptions,
            requiredParams = requiredParams,
            deprecatedParams = deprecatedParams,
            rawSnippet = bestBlock
        )
    }

    private fun renderDocValueWithComments(nodes: List<WikitextAstNode>): String = buildString {
        for (n in nodes) {
            when (n) {
                is WikitextAstNode.Text -> append(n.content)
                is WikitextAstNode.Comment -> append(n.raw)
                is WikitextAstNode.Nowiki -> append(n.rawContent)
                else -> Unit
            }
        }
    }

    private fun cleanDocInlineHint(raw: String): String {
        if (raw.isBlank()) return ""
        return raw
            .replace("<!--", "")
            .replace("-->", "")
            .replace(Regex("""</?nowiki\s*>""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""\s+"""), " ")
            .trim()
            .take(120)
    }

    fun extractLeadDocSummary(docText: String): String {
        if (docText.isBlank()) return ""
        val cleaned = docText
            .replace(Regex("""<!--[\s\S]*?-->"""), "")
            .replace(Regex("""<pre\b[^>]*>[\s\S]*?</pre\s*>""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""<syntaxhighlight\b[^>]*>[\s\S]*?</syntaxhighlight\s*>""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""\{\{[^{}]*\}\}"""), "")
            .replace(Regex("""\[\[(?:分类|Category):[^\]]+]]""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""\[\[(?:[^|\]]*\|)?([^\]]+)]]"""), "$1")
            .replace(Regex("""<[^>]+>"""), "")
            .replace(Regex("""'''?"""), "")
        return cleaned.lines()
            .map { it.trim() }
            .firstOrNull { line ->
                line.length >= 4 &&
                    !line.startsWith("=") &&
                    !line.startsWith("|") &&
                    !line.startsWith("{") &&
                    !line.startsWith("}") &&
                    !line.startsWith("*") &&
                    !line.startsWith("#")
            }
            .orEmpty()
            .take(140)
    }
}
