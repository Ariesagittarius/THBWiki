package cc.thbwiki.reader.data.editor

/**
 * Represents a scanned internal wiki link or file reference in Wikitext source.
 * [startIndex] and [endIndex] point to the target title span inside `[[...]]`
 * (excluding leading `[[`, optional `:`, `#anchor`, `|display`, and trailing `]]`).
 */
data class ScannedWikitextLink(
    val startIndex: Int,
    val endIndex: Int,
    val normalizedTitle: String,
    val isFile: Boolean
)

/**
 * Pure Kotlin scanner that extracts all internal wiki links and file references from Wikitext,
 * automatically ignoring `<!-- ... -->` comments and `<nowiki>`, `<pre>`, `<syntaxhighlight>`,
 * `<source>`, and `<math>` blocks.
 */
object WikitextLinkScanner {

    private val FILE_PREFIXES = listOf("文件:", "File:", "Image:", "图像:")
    private val CATEGORY_PREFIXES = listOf("分类:", "Category:")
    private val IGNORED_PREFIXES = listOf("Special:", "特殊:", "Media:", "媒体:")
    private const val MAX_NESTING_DEPTH = 16
    private const val MAX_LINK_SCAN_SPAN = 4096

    fun scan(
        text: CharSequence,
        interwikiPrefixes: Set<String> = emptySet(),
        pageTitle: String? = null
    ): List<ScannedWikitextLink> {
        if (text.length < 4) return emptyList()
        val results = ArrayList<ScannedWikitextLink>()
        scanRange(text, 0, text.length, interwikiPrefixes, pageTitle, depth = 0, out = results)
        return results
    }

    /**
     * Resolves MediaWiki relative subpage links (`[[/子页]]`, `[[/子页/]]`, `[[../兄弟页]]`,
     * `[[../../上级/某页]]`) against [pageTitle].
     *
     * Returns:
     * - The resolved full page title when [rawTarget] is relative and valid for [pageTitle].
     * - `null` when [rawTarget] is a malformed relative path (e.g. bare `/` or climbing above root).
     * - Normalized [rawTarget] unchanged when it is not a relative subpage path (or [pageTitle] is blank).
     */
    fun resolveRelativeSubpageTitle(
        rawTarget: String,
        pageTitle: String?
    ): String? {
        val normalizedRaw = normalizeTitlePart(rawTarget)
        if (normalizedRaw.isEmpty()) return null

        val isChildRelative = normalizedRaw.startsWith("/")
        val isParentRelative = normalizedRaw == ".." || normalizedRaw.startsWith("../")
        if (!isChildRelative && !isParentRelative) {
            return normalizedRaw
        }

        val normalizedBase = pageTitle?.let { normalizeTitlePart(it).trimEnd('/') }.orEmpty()
        if (normalizedBase.isEmpty()) {
            return null
        }

        if (isChildRelative) {
            val childPath = normalizedRaw.trimStart('/').trimEnd('/').trim()
            if (childPath.isEmpty()) return null
            return normalizeRelativeSegments(normalizedBase.split('/'), childPath)
        }

        // `../` or `..` upward traversal
        val baseSegments = normalizedBase.split('/').toMutableList()
        var rest = normalizedRaw
        var popCount = 0
        while (rest == ".." || rest.startsWith("../")) {
            popCount++
            rest = if (rest == "..") "" else rest.removePrefix("../")
        }
        // MediaWiki forbids climbing past the root page title itself
        if (popCount >= baseSegments.size) return null
        repeat(popCount) { baseSegments.removeAt(baseSegments.lastIndex) }

        val tail = rest.trimStart('/').trimEnd('/').trim()
        return if (tail.isEmpty()) {
            baseSegments.joinToString("/")
        } else {
            normalizeRelativeSegments(baseSegments, tail)
        }
    }

    private fun normalizeRelativeSegments(
        baseSegments: List<String>,
        relativeTail: String
    ): String? {
        val out = baseSegments.toMutableList()
        for (rawSeg in relativeTail.split('/')) {
            val seg = rawSeg.trim()
            when {
                seg.isEmpty() || seg == "." -> continue
                seg == ".." -> {
                    if (out.size <= 1) return null
                    out.removeAt(out.lastIndex)
                }
                else -> out.add(seg)
            }
        }
        return out.takeIf { it.isNotEmpty() }?.joinToString("/")
    }

    private fun scanRange(
        text: CharSequence,
        start: Int,
        end: Int,
        interwikiPrefixes: Set<String>,
        pageTitle: String?,
        depth: Int,
        out: MutableList<ScannedWikitextLink>,
        ignoredLoopVars: Set<String> = emptySet()
    ) {
        if (depth > MAX_NESTING_DEPTH) return
        var i = start
        while (i < end) {
            if (startsWithAt(text, "<!--", i, end)) {
                val closeIdx = indexOfIgnoringCase(text, "-->", i + 4, end)
                if (closeIdx < 0) return
                i = closeIdx + 3
                continue
            }
            val verbatimSkip = trySkipVerbatimBlock(text, i, end)
            if (verbatimSkip == VERBATIM_UNCLOSED) return
            if (verbatimSkip > i) {
                i = verbatimSkip
                continue
            }

            if (startsWithAt(text, "{{", i, end) && !startsWithAt(text, "{{{", i, end)) {
                val arrayMap = tryParseArrayMapCall(text, i, end)
                if (arrayMap != null) {
                    val nextVars = if (arrayMap.loopVar.isNotEmpty()) {
                        ignoredLoopVars + arrayMap.loopVar
                    } else {
                        ignoredLoopVars
                    }
                    // Scan value arg with outer vars, formula arg with loopVar suppressed
                    if (arrayMap.valueStart < arrayMap.valueEnd) {
                        scanRange(
                            text = text,
                            start = arrayMap.valueStart,
                            end = arrayMap.valueEnd,
                            interwikiPrefixes = interwikiPrefixes,
                            pageTitle = pageTitle,
                            depth = depth + 1,
                            out = out,
                            ignoredLoopVars = ignoredLoopVars
                        )
                    }
                    if (arrayMap.formulaStart >= 0 && arrayMap.formulaStart < arrayMap.formulaEnd) {
                        scanRange(
                            text = text,
                            start = arrayMap.formulaStart,
                            end = arrayMap.formulaEnd,
                            interwikiPrefixes = interwikiPrefixes,
                            pageTitle = pageTitle,
                            depth = depth + 1,
                            out = out,
                            ignoredLoopVars = nextVars
                        )
                    }
                    i = arrayMap.afterCloseIndex
                    continue
                }
            }

            if (startsWithAt(text, "[[", i, end)) {
                val parsed = parseLinkAt(text, i, end, interwikiPrefixes, pageTitle, ignoredLoopVars)
                if (parsed != null) {
                    parsed.link?.let { out.add(it) }
                    if (parsed.captionStart >= 0 && parsed.captionStart < parsed.captionEnd) {
                        scanRange(
                            text = text,
                            start = parsed.captionStart,
                            end = parsed.captionEnd,
                            interwikiPrefixes = interwikiPrefixes,
                            pageTitle = pageTitle,
                            depth = depth + 1,
                            out = out,
                            ignoredLoopVars = ignoredLoopVars
                        )
                    }
                    i = parsed.afterCloseIndex
                } else {
                    i += 2
                }
            } else {
                i += 1
            }
        }
    }

    private data class ArrayMapSpan(
        val valueStart: Int,
        val valueEnd: Int,
        val loopVar: String,
        val formulaStart: Int,
        val formulaEnd: Int,
        val afterCloseIndex: Int
    )

    private fun tryParseArrayMapCall(
        text: CharSequence,
        openIndex: Int,
        limit: Int
    ): ArrayMapSpan? {
        var pos = openIndex + 2
        while (pos < limit && text[pos].isWhitespace()) pos++
        val prefixLen = when {
            startsWithIgnoreCaseAt(text, "#arraymaptemplate:", pos, limit) -> "#arraymaptemplate:".length
            startsWithIgnoreCaseAt(text, "#arraymap:", pos, limit) -> "#arraymap:".length
            else -> return null
        }
        val firstArgStart = pos + prefixLen
        val pipeOffsets = ArrayList<Int>(5)
        // Track exact brace widths (`2` for `{{`, `3` for `{{{`) so adjacent closers like
        // `{{#arraymap:...|,|x|[[x]]|, }}}}` close `{{` (width 2) instead of greedily eating `}}}`.
        val braceStack = ArrayDeque<Int>()
        braceStack.addLast(2)
        var depthLink = 0
        var i = firstArgStart
        val scanLimit = (openIndex + MAX_LINK_SCAN_SPAN * 2).coerceAtMost(limit)
        while (i < scanLimit) {
            if (startsWithAt(text, "<!--", i, scanLimit)) {
                val closeIdx = indexOfIgnoringCase(text, "-->", i + 4, scanLimit)
                if (closeIdx < 0) return null
                i = closeIdx + 3
                continue
            }
            val verbatimSkip = trySkipVerbatimBlock(text, i, scanLimit)
            if (verbatimSkip == VERBATIM_UNCLOSED) return null
            if (verbatimSkip > i) {
                i = verbatimSkip
                continue
            }
            when {
                startsWithAt(text, "{{{", i, scanLimit) -> {
                    braceStack.addLast(3)
                    i += 3
                }
                startsWithAt(text, "{{", i, scanLimit) -> {
                    braceStack.addLast(2)
                    i += 2
                }
                braceStack.lastOrNull() == 3 && startsWithAt(text, "}}}", i, scanLimit) -> {
                    braceStack.removeLast()
                    i += 3
                }
                startsWithAt(text, "}}", i, scanLimit) -> {
                    braceStack.removeLast()
                    if (braceStack.isEmpty()) {
                        // Args: [0]=value, [1]=delim, [2]=var, [3]=formula, [4]=new_delim
                        val valueEnd = pipeOffsets.getOrNull(0) ?: i
                        val varStart = pipeOffsets.getOrNull(1)?.plus(1) ?: -1
                        val varEnd = pipeOffsets.getOrNull(2) ?: i
                        val loopVar = if (varStart in 0 until varEnd) {
                            text.subSequence(varStart, varEnd).toString().trim()
                        } else {
                            ""
                        }
                        val formulaStart = pipeOffsets.getOrNull(2)?.plus(1) ?: -1
                        val formulaEnd = pipeOffsets.getOrNull(3) ?: i
                        return ArrayMapSpan(
                            valueStart = firstArgStart,
                            valueEnd = valueEnd,
                            loopVar = loopVar,
                            formulaStart = formulaStart,
                            formulaEnd = formulaEnd,
                            afterCloseIndex = i + 2
                        )
                    }
                    i += 2
                }
                startsWithAt(text, "[[", i, scanLimit) -> {
                    depthLink++
                    i += 2
                }
                startsWithAt(text, "]]", i, scanLimit) -> {
                    if (depthLink > 0) depthLink--
                    i += 2
                }
                text[i] == '|' && braceStack.size == 1 && depthLink == 0 -> {
                    pipeOffsets.add(i)
                    i += 1
                }
                else -> i += 1
            }
        }
        return null
    }

    private fun startsWithIgnoreCaseAt(text: CharSequence, prefix: String, offset: Int, limit: Int): Boolean {
        if (offset + prefix.length > limit) return false
        for (k in prefix.indices) {
            if (!text[offset + k].equals(prefix[k], ignoreCase = true)) return false
        }
        return true
    }

    private data class ParsedLinkBlock(
        val link: ScannedWikitextLink?,
        val captionStart: Int,
        val captionEnd: Int,
        val afterCloseIndex: Int
    )

    private fun parseLinkAt(
        text: CharSequence,
        openIndex: Int,
        limit: Int,
        interwikiPrefixes: Set<String>,
        pageTitle: String?,
        ignoredLoopVars: Set<String>
    ): ParsedLinkBlock? {
        val contentStart = openIndex + 2
        val scanLimit = (openIndex + MAX_LINK_SCAN_SPAN).coerceAtMost(limit)
        var firstPipe = -1
        var depthLink = 1
        var depthTemplate = 0
        var i = contentStart
        while (i < scanLimit) {
            if (startsWithAt(text, "<!--", i, scanLimit)) {
                val closeIdx = indexOfIgnoringCase(text, "-->", i + 4, scanLimit)
                if (closeIdx < 0) return null
                i = closeIdx + 3
                continue
            }
            val verbatimSkip = trySkipVerbatimBlock(text, i, scanLimit)
            if (verbatimSkip == VERBATIM_UNCLOSED) return null
            if (verbatimSkip > i) {
                i = verbatimSkip
                continue
            }

            // Before first '|', newlines invalidate an internal link target
            if (firstPipe < 0 && depthLink == 1 && depthTemplate == 0 && (text[i] == '\n' || text[i] == '\r')) {
                return null
            }

            when {
                startsWithAt(text, "{{", i, scanLimit) -> {
                    depthTemplate++
                    i += 2
                }
                startsWithAt(text, "}}", i, scanLimit) -> {
                    if (depthTemplate > 0) {
                        depthTemplate--
                        i += 2
                    } else {
                        i += 1
                    }
                }
                startsWithAt(text, "[[", i, scanLimit) -> {
                    depthLink++
                    i += 2
                }
                startsWithAt(text, "]]", i, scanLimit) -> {
                    depthLink--
                    if (depthLink == 0) {
                        val targetBound = if (firstPipe >= 0) firstPipe else i
                        val link = extractLinkTarget(
                            text = text,
                            start = contentStart,
                            end = targetBound,
                            interwikiPrefixes = interwikiPrefixes,
                            pageTitle = pageTitle,
                            ignoredLoopVars = ignoredLoopVars
                        )
                        return ParsedLinkBlock(
                            link = link,
                            captionStart = if (firstPipe >= 0) firstPipe + 1 else -1,
                            captionEnd = if (firstPipe >= 0) i else -1,
                            afterCloseIndex = i + 2
                        )
                    }
                    i += 2
                }
                text[i] == '|' && depthLink == 1 && depthTemplate == 0 && firstPipe < 0 -> {
                    firstPipe = i
                    i += 1
                }
                else -> i += 1
            }
        }
        return null
    }

    private fun extractLinkTarget(
        text: CharSequence,
        start: Int,
        end: Int,
        interwikiPrefixes: Set<String>,
        pageTitle: String?,
        ignoredLoopVars: Set<String> = emptySet()
    ): ScannedWikitextLink? {
        var s = start
        while (s < end && text[s].isWhitespace()) s++
        var hadLeadingColon = false
        if (s < end && text[s] == ':') {
            hadLeadingColon = true
            s++
            while (s < end && text[s].isWhitespace()) s++
        }

        // Strip #anchor
        var targetEnd = end
        for (idx in s until end) {
            if (text[idx] == '#') {
                targetEnd = idx
                break
            }
        }
        while (targetEnd > s && text[targetEnd - 1].isWhitespace()) {
            targetEnd--
        }
        if (s >= targetEnd) return null

        val raw = text.subSequence(s, targetEnd).toString()
        if (containsIllegalTitleChars(raw)) return null
        // Semantic MediaWiki property annotation (`[[Property::Value]]`), not a wiki page title
        if (raw.contains("::")) return null
        if (ignoredLoopVars.isNotEmpty()) {
            val trimmed = raw.trim()
            if (ignoredLoopVars.any { v -> v.isNotEmpty() && (trimmed == v || (v.length >= 2 && trimmed.contains(v))) }) {
                return null
            }
        }
        if (raw.startsWith("http://", ignoreCase = true) || raw.startsWith("https://", ignoreCase = true)) {
            return null
        }

        for (prefix in IGNORED_PREFIXES) {
            if (raw.startsWith(prefix, ignoreCase = true)) {
                return null
            }
        }

        if (interwikiPrefixes.isNotEmpty()) {
            val colonIdx = raw.indexOf(':')
            if (colonIdx > 0) {
                val prefix = raw.substring(0, colonIdx).trim().lowercase()
                if (prefix in interwikiPrefixes) {
                    return null
                }
            }
        }

        for (prefix in FILE_PREFIXES) {
            if (raw.startsWith(prefix, ignoreCase = true)) {
                val fileName = normalizeTitlePart(raw.substring(prefix.length))
                if (fileName.isEmpty()) return null
                return ScannedWikitextLink(
                    startIndex = s,
                    endIndex = targetEnd,
                    normalizedTitle = "File:$fileName",
                    isFile = true
                )
            }
        }

        for (prefix in CATEGORY_PREFIXES) {
            if (raw.startsWith(prefix, ignoreCase = true)) {
                if (!hadLeadingColon) {
                    // Category assignment tag (`[[分类:...]]`), not a clickable inline link
                    return null
                }
                val catName = normalizeTitlePart(raw.substring(prefix.length))
                if (catName.isEmpty()) return null
                return ScannedWikitextLink(
                    startIndex = s,
                    endIndex = targetEnd,
                    normalizedTitle = "Category:$catName",
                    isFile = false
                )
            }
        }

        val rawTrimmed = raw.trim()
        val isRelativeSubpage = !hadLeadingColon && (
            rawTrimmed.startsWith("/") ||
                rawTrimmed == ".." ||
                rawTrimmed.startsWith("../")
            )
        val normalized = if (isRelativeSubpage) {
            resolveRelativeSubpageTitle(rawTrimmed, pageTitle) ?: return null
        } else {
            normalizeTitlePart(raw)
        }
        if (normalized.isEmpty()) return null
        return ScannedWikitextLink(
            startIndex = s,
            endIndex = targetEnd,
            normalizedTitle = normalized,
            isFile = false
        )
    }

    private fun containsIllegalTitleChars(raw: String): Boolean {
        for (i in raw.indices) {
            when (raw[i]) {
                '<', '>', '{', '}', '[', ']' -> return true
            }
        }
        return false
    }

    private fun normalizeTitlePart(raw: String): String =
        raw.replace('_', ' ')
            .replace(MULTI_SPACE_REGEX, " ")
            .trim()

    private val MULTI_SPACE_REGEX = Regex("[ \\t]+")
}
