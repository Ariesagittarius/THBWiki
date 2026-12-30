package cc.thbwiki.reader.data.editor

/**
 * Pure Kotlin representation of the editing context at the current cursor offset inside Wikitext.
 * Completely decoupled from Android Views / Sora Editor for deterministic JVM unit testing.
 */
sealed interface WikitextCursorContext {
    val query: String
    val replaceStart: Int
    val replaceEnd: Int

    /**
     * Cursor is inside a template invocation name: `{{人物|` (before any top-level `|`).
     */
    data class TemplateName(
        override val query: String,
        override val replaceStart: Int,
        override val replaceEnd: Int
    ) : WikitextCursorContext

    /**
     * Cursor is typing a parser function name: `{{#arr` or `{{#` (before any `:` or `|`).
     */
    data class ParserFunctionName(
        override val query: String,
        val hasHashPrefix: Boolean = true,
        override val replaceStart: Int,
        override val replaceEnd: Int
    ) : WikitextCursorContext

    /**
     * Cursor is typing a parameter key inside a template invocation: `{{人物信息|名` or `{{人物信息|\n|名`.
     */
    data class TemplateParam(
        val templateName: String,
        override val query: String,
        val existingParams: Set<String>,
        override val replaceStart: Int,
        override val replaceEnd: Int
    ) : WikitextCursorContext

    /**
     * Cursor is inside a file/image link target: `[[文件:Rei` / `[[File:Rei` / `[[Image:Rei` / `[[图像:Rei`.
     */
    data class FileLink(
        override val query: String,
        val namespacePrefix: String,
        override val replaceStart: Int,
        override val replaceEnd: Int
    ) : WikitextCursorContext

    /**
     * Cursor is inside a category link target: `[[分类:东方` / `[[Category:Tou`.
     */
    data class CategoryLink(
        override val query: String,
        val namespacePrefix: String,
        override val replaceStart: Int,
        override val replaceEnd: Int
    ) : WikitextCursorContext

    /**
     * Cursor is inside a standard internal wiki link target before `|` or `]]`: `[[博丽`.
     */
    data class WikiLink(
        override val query: String,
        override val replaceStart: Int,
        override val replaceEnd: Int
    ) : WikitextCursorContext
}

private sealed interface ContextFrame {
    val openIndex: Int

    data class Template(override val openIndex: Int) : ContextFrame
    data class TemplateVar(override val openIndex: Int) : ContextFrame
    data class Link(override val openIndex: Int) : ContextFrame
}

private val FILE_NAMESPACE_PREFIXES = listOf("文件:", "File:", "Image:", "图像:")
private val CATEGORY_NAMESPACE_PREFIXES = listOf("分类:", "Category:")
private val VERBATIM_TAG_NAMES = listOf("nowiki", "pre", "syntaxhighlight", "source", "math")

/**
 * Detects the active Wikitext completion context at [cursorIndex] in [text].
 *
 * - Returns `null` immediately when [isComposingIme] is `true` so Chinese/CJK IME composition
 *   (pinyin/wubi) is never interrupted.
 * - Ignores text inside `<!-- ... -->` comments and `<nowiki>` / `<pre>` / `<syntaxhighlight>` /
 *   `<source>` / `<math>` blocks.
 * - Properly balances nested `{{...}}`, `{{{...}}}`, and `[[...]]` frames.
 */
fun detectWikitextCursorContext(
    text: CharSequence,
    cursorIndex: Int,
    isComposingIme: Boolean = false
): WikitextCursorContext? {
    if (isComposingIme) return null
    if (cursorIndex < 2 || cursorIndex > text.length) return null
    // Guard against splitting a UTF-16 surrogate pair (e.g., Emoji / SMP characters)
    if (cursorIndex < text.length &&
        text[cursorIndex - 1].isHighSurrogate() &&
        text[cursorIndex].isLowSurrogate()
    ) {
        return null
    }

    val stack = ArrayList<ContextFrame>(8)
    var i = 0
    while (i < cursorIndex) {
        if (startsWithAt(text, "<!--", i, cursorIndex)) {
            val closeIdx = indexOfIgnoringCase(text, "-->", i + 4, cursorIndex)
            if (closeIdx < 0) return null // Cursor is inside an unclosed comment
            i = closeIdx + 3
            continue
        }

        val verbatimSkip = trySkipVerbatimBlock(text, i, cursorIndex)
        if (verbatimSkip == VERBATIM_UNCLOSED) return null
        if (verbatimSkip > i) {
            i = verbatimSkip
            continue
        }

        when {
            startsWithAt(text, "{{{", i, cursorIndex) -> {
                stack.add(ContextFrame.TemplateVar(i))
                i += 3
            }

            startsWithAt(text, "{{", i, cursorIndex) -> {
                stack.add(ContextFrame.Template(i))
                i += 2
            }

            startsWithAt(text, "[[", i, cursorIndex) -> {
                stack.add(ContextFrame.Link(i))
                i += 2
            }

            startsWithAt(text, "}}}", i, cursorIndex) -> {
                when (stack.lastOrNull()) {
                    is ContextFrame.TemplateVar -> {
                        stack.removeAt(stack.lastIndex)
                        i += 3
                    }
                    is ContextFrame.Template -> {
                        stack.removeAt(stack.lastIndex)
                        i += 2
                    }
                    else -> i += 1
                }
            }

            startsWithAt(text, "}}", i, cursorIndex) -> {
                when (val top = stack.lastOrNull()) {
                    is ContextFrame.Template -> {
                        stack.removeAt(stack.lastIndex)
                        i += 2
                    }
                    is ContextFrame.Link -> {
                        // Recover from an unclosed broken `[[` before closing an outer template
                        if (stack.any { it is ContextFrame.Template } &&
                            !hasPipeBetween(text, top.openIndex + 2, i) &&
                            hasNewlineBetween(text, top.openIndex + 2, i)
                        ) {
                            while (stack.isNotEmpty() && stack.last() !is ContextFrame.Template) {
                                stack.removeAt(stack.lastIndex)
                            }
                            if (stack.lastOrNull() is ContextFrame.Template) {
                                stack.removeAt(stack.lastIndex)
                                i += 2
                            } else {
                                i += 1
                            }
                        } else {
                            i += 1
                        }
                    }
                    else -> i += 1
                }
            }

            startsWithAt(text, "]]", i, cursorIndex) -> {
                if (stack.lastOrNull() is ContextFrame.Link) {
                    stack.removeAt(stack.lastIndex)
                    i += 2
                } else {
                    i += 1
                }
            }

            else -> i += 1
        }
    }

    val topFrame = stack.lastOrNull() ?: return null
    return when (topFrame) {
        is ContextFrame.TemplateVar -> null
        is ContextFrame.Link -> analyzeLinkFrame(text, topFrame.openIndex, cursorIndex)
        is ContextFrame.Template -> analyzeTemplateFrame(text, topFrame.openIndex, cursorIndex)
    }
}

private fun analyzeLinkFrame(
    text: CharSequence,
    openIndex: Int,
    cursorIndex: Int
): WikitextCursorContext? {
    val contentStart = openIndex + 2
    if (contentStart > cursorIndex) return null

    // Link target cannot contain '|', '#', newlines, brackets, braces, or HTML/comment delimiters
    for (idx in contentStart until cursorIndex) {
        val ch = text[idx]
        if (ch == '|' || ch == '#' || ch == '\n' || ch == '\r' ||
            ch == '[' || ch == ']' || ch == '{' || ch == '}' ||
            ch == '<' || ch == '>'
        ) {
            return null
        }
    }

    // Skip optional leading horizontal whitespace and optional ':' (e.g. [[:分类:...]])
    var pos = contentStart
    while (pos < cursorIndex && (text[pos] == ' ' || text[pos] == '\t')) {
        pos++
    }
    if (pos < cursorIndex && text[pos] == ':') {
        pos++
        while (pos < cursorIndex && (text[pos] == ' ' || text[pos] == '\t')) {
            pos++
        }
    }

    for (prefix in FILE_NAMESPACE_PREFIXES) {
        if (startsWithIgnoreCaseAt(text, prefix, pos, cursorIndex)) {
            val matchedPrefix = text.subSequence(pos, pos + prefix.length).toString()
            var replaceStart = pos + prefix.length
            while (replaceStart < cursorIndex && (text[replaceStart] == ' ' || text[replaceStart] == '\t')) {
                replaceStart++
            }
            val query = text.subSequence(replaceStart, cursorIndex).toString()
            val replaceEnd = findLinkReplaceEnd(text, cursorIndex)
            return WikitextCursorContext.FileLink(
                query = query,
                namespacePrefix = matchedPrefix,
                replaceStart = replaceStart,
                replaceEnd = replaceEnd
            )
        }
    }

    for (prefix in CATEGORY_NAMESPACE_PREFIXES) {
        if (startsWithIgnoreCaseAt(text, prefix, pos, cursorIndex)) {
            val matchedPrefix = text.subSequence(pos, pos + prefix.length).toString()
            var replaceStart = pos + prefix.length
            while (replaceStart < cursorIndex && (text[replaceStart] == ' ' || text[replaceStart] == '\t')) {
                replaceStart++
            }
            val query = text.subSequence(replaceStart, cursorIndex).toString()
            val replaceEnd = findLinkReplaceEnd(text, cursorIndex)
            return WikitextCursorContext.CategoryLink(
                query = query,
                namespacePrefix = matchedPrefix,
                replaceStart = replaceStart,
                replaceEnd = replaceEnd
            )
        }
    }

    val query = text.subSequence(pos, cursorIndex).toString()
    val replaceEnd = findLinkReplaceEnd(text, cursorIndex)
    return WikitextCursorContext.WikiLink(
        query = query,
        replaceStart = pos,
        replaceEnd = replaceEnd
    )
}

private fun analyzeTemplateFrame(
    text: CharSequence,
    openIndex: Int,
    cursorIndex: Int
): WikitextCursorContext? {
    val contentStart = openIndex + 2
    if (contentStart > cursorIndex) return null

    val topLevelPipes = collectTopLevelPipes(text, contentStart, cursorIndex)
    if (topLevelPipes.isEmpty()) {
        val raw = text.subSequence(contentStart, cursorIndex).toString()
        if (containsForbiddenTargetChars(raw)) return null
        val leadingWs = raw.indexOfFirst { it != ' ' && it != '\t' }.let { if (it < 0) raw.length else it }
        val query = raw.substring(leadingWs)
        if (query.startsWith("#")) {
            if (query.contains(':')) return null
            val fnQuery = query.removePrefix("#")
            val replaceEnd = findParserFunctionNameReplaceEnd(text, cursorIndex)
            return WikitextCursorContext.ParserFunctionName(
                query = fnQuery,
                hasHashPrefix = true,
                replaceStart = contentStart + leadingWs,
                replaceEnd = replaceEnd
            )
        }
        val replaceEnd = findTemplateNameReplaceEnd(text, cursorIndex)
        return WikitextCursorContext.TemplateName(
            query = query,
            replaceStart = contentStart + leadingWs,
            replaceEnd = replaceEnd
        )
    }

    val firstPipe = topLevelPipes.first()
    val rawTemplateName = text.subSequence(contentStart, firstPipe).toString()
    val trimmedTemplateName = rawTemplateName.trim()
    if (trimmedTemplateName.isEmpty() ||
        trimmedTemplateName.contains('\n') ||
        trimmedTemplateName.contains('\r') ||
        trimmedTemplateName.startsWith("#")
    ) return null
    val cleanTemplateName = stripTemplateNamespacePrefix(trimmedTemplateName)
    if (cleanTemplateName.isEmpty()) return null

    val lastPipe = topLevelPipes.last()
    val currentSegmentStart = lastPipe + 1
    // If the current segment already has a top-level '=', cursor is inside parameter value
    if (findTopLevelEquals(text, currentSegmentStart, cursorIndex) >= 0) {
        return null
    }

    val rawCurrent = text.subSequence(currentSegmentStart, cursorIndex).toString()
    if (containsForbiddenTargetChars(rawCurrent)) return null
    val leadingWs = rawCurrent.indexOfFirst { it != ' ' && it != '\t' }.let { if (it < 0) rawCurrent.length else it }
    val query = rawCurrent.substring(leadingWs)

    val existingParams = linkedSetOf<String>()
    // Collect params from segments before the current segment
    for (pIdx in 0 until topLevelPipes.size - 1) {
        val segStart = topLevelPipes[pIdx] + 1
        val segEnd = topLevelPipes[pIdx + 1]
        extractParamName(text, segStart, segEnd)?.let { existingParams.add(it) }
    }
    // Also collect params from segments after the cursor up to the matching closing '}}'
    collectTrailingTemplateParams(text, cursorIndex, existingParams)

    val replaceEnd = findTemplateParamReplaceEnd(text, cursorIndex)
    return WikitextCursorContext.TemplateParam(
        templateName = cleanTemplateName,
        query = query,
        existingParams = existingParams,
        replaceStart = currentSegmentStart + leadingWs,
        replaceEnd = replaceEnd
    )
}

/**
 * Forward lookahead for WikiLink / FileLink / CategoryLink: stops at `|`, `#`, `]]`, `\r`, `\n`,
 * or nested link/template/tag delimiters without crossing construct boundaries.
 */
private fun findLinkReplaceEnd(text: CharSequence, cursorIndex: Int): Int {
    var i = cursorIndex
    val len = text.length
    while (i < len) {
        val ch = text[i]
        if (ch == '|' || ch == '#' || ch == '\r' || ch == '\n' ||
            ch == ']' || ch == '[' || ch == '{' || ch == '}' ||
            ch == '<' || ch == '>'
        ) {
            break
        }
        i++
    }
    return i
}

/**
 * Forward lookahead for TemplateName: stops at top-level `|`, `}}`, `}}}`, `\r`, `\n`,
 * or nested `{{` / `[[` / HTML delimiters, then trims trailing horizontal whitespace `' '` / `'\t'`.
 */
private fun findTemplateNameReplaceEnd(text: CharSequence, cursorIndex: Int): Int {
    var i = cursorIndex
    val len = text.length
    while (i < len) {
        val ch = text[i]
        if (ch == '|' || ch == '\r' || ch == '\n' ||
            ch == '<' || ch == '>' ||
            ch == '{' || ch == '}' ||
            ch == '[' || ch == ']'
        ) {
            break
        }
        i++
    }
    var end = i
    while (end > cursorIndex && (text[end - 1] == ' ' || text[end - 1] == '\t')) {
        end--
    }
    return end
}

private fun findParserFunctionNameReplaceEnd(text: CharSequence, cursorIndex: Int): Int {
    var i = cursorIndex
    val len = text.length
    while (i < len) {
        val ch = text[i]
        if (ch == ':' || ch == '|' || ch == ' ' || ch == '\t' ||
            ch == '\r' || ch == '\n' ||
            ch == '<' || ch == '>' ||
            ch == '{' || ch == '}' ||
            ch == '[' || ch == ']'
        ) {
            break
        }
        i++
    }
    return i
}

/**
 * Forward lookahead for TemplateParam key: respects nesting boundaries (never crosses `{{` / `[[`),
 * stops before top-level `=`, `|`, `}}`, `\r`, `\n`, and trims horizontal whitespace `' '` / `'\t'`
 * preceding `=` so existing `=` alignment is preserved without inserting duplicate ` = `.
 */
private fun findTemplateParamReplaceEnd(text: CharSequence, cursorIndex: Int): Int {
    var i = cursorIndex
    val len = text.length
    while (i < len) {
        val ch = text[i]
        if (ch == '=') {
            var end = i
            while (end > cursorIndex && (text[end - 1] == ' ' || text[end - 1] == '\t')) {
                end--
            }
            return end
        }
        if (ch == '|' || ch == '\r' || ch == '\n' ||
            ch == '<' || ch == '>' ||
            ch == '{' || ch == '}' ||
            ch == '[' || ch == ']'
        ) {
            return i
        }
        i++
    }
    return i
}

private fun containsForbiddenTargetChars(raw: String): Boolean {
    for (i in raw.indices) {
        when (raw[i]) {
            '\n', '\r', '<', '>', '{', '}', '[', ']' -> return true
        }
    }
    return false
}

private fun stripTemplateNamespacePrefix(raw: String): String {
    val trimmed = raw.trim()
    return when {
        trimmed.startsWith("Template:", ignoreCase = true) -> trimmed.substring("Template:".length).trim()
        trimmed.startsWith("模板:") -> trimmed.substring("模板:".length).trim()
        else -> trimmed
    }
}

private fun collectTopLevelPipes(
    text: CharSequence,
    start: Int,
    end: Int
): List<Int> {
    val pipes = ArrayList<Int>(8)
    var depthTemplate = 0
    var depthTemplateVar = 0
    var depthLink = 0
    var i = start
    while (i < end) {
        if (startsWithAt(text, "<!--", i, end)) {
            val closeIdx = indexOfIgnoringCase(text, "-->", i + 4, end)
            if (closeIdx < 0) break
            i = closeIdx + 3
            continue
        }
        val verbatimSkip = trySkipVerbatimBlock(text, i, end)
        if (verbatimSkip == VERBATIM_UNCLOSED) break
        if (verbatimSkip > i) {
            i = verbatimSkip
            continue
        }

        when {
            startsWithAt(text, "{{{", i, end) -> {
                depthTemplateVar++
                i += 3
            }
            startsWithAt(text, "{{", i, end) -> {
                depthTemplate++
                i += 2
            }
            startsWithAt(text, "[[", i, end) -> {
                depthLink++
                i += 2
            }
            startsWithAt(text, "}}}", i, end) -> {
                if (depthTemplateVar > 0) {
                    depthTemplateVar--
                    i += 3
                } else if (depthTemplate > 0) {
                    depthTemplate--
                    i += 2
                } else {
                    i += 1
                }
            }
            startsWithAt(text, "}}", i, end) -> {
                if (depthTemplate > 0) {
                    depthTemplate--
                    i += 2
                } else {
                    i += 1
                }
            }
            startsWithAt(text, "]]", i, end) -> {
                if (depthLink > 0) {
                    depthLink--
                    i += 2
                } else {
                    i += 1
                }
            }
            text[i] == '|' && depthTemplate == 0 && depthTemplateVar == 0 && depthLink == 0 -> {
                pipes.add(i)
                i += 1
            }
            else -> i += 1
        }
    }
    return pipes
}

private fun findTopLevelEquals(
    text: CharSequence,
    start: Int,
    end: Int
): Int {
    var depthTemplate = 0
    var depthTemplateVar = 0
    var depthLink = 0
    var i = start
    while (i < end) {
        if (startsWithAt(text, "<!--", i, end)) {
            val closeIdx = indexOfIgnoringCase(text, "-->", i + 4, end)
            if (closeIdx < 0) return -1
            i = closeIdx + 3
            continue
        }
        val verbatimSkip = trySkipVerbatimBlock(text, i, end)
        if (verbatimSkip == VERBATIM_UNCLOSED) return -1
        if (verbatimSkip > i) {
            i = verbatimSkip
            continue
        }

        when {
            startsWithAt(text, "{{{", i, end) -> {
                depthTemplateVar++
                i += 3
            }
            startsWithAt(text, "{{", i, end) -> {
                depthTemplate++
                i += 2
            }
            startsWithAt(text, "[[", i, end) -> {
                depthLink++
                i += 2
            }
            startsWithAt(text, "}}}", i, end) -> {
                if (depthTemplateVar > 0) {
                    depthTemplateVar--
                    i += 3
                } else if (depthTemplate > 0) {
                    depthTemplate--
                    i += 2
                } else {
                    i += 1
                }
            }
            startsWithAt(text, "}}", i, end) -> {
                if (depthTemplate > 0) {
                    depthTemplate--
                    i += 2
                } else {
                    i += 1
                }
            }
            startsWithAt(text, "]]", i, end) -> {
                if (depthLink > 0) {
                    depthLink--
                    i += 2
                } else {
                    i += 1
                }
            }
            text[i] == '=' && depthTemplate == 0 && depthTemplateVar == 0 && depthLink == 0 -> {
                return i
            }
            else -> i += 1
        }
    }
    return -1
}

private fun extractParamName(text: CharSequence, segStart: Int, segEnd: Int): String? {
    if (segStart >= segEnd) return null
    val eqIdx = findTopLevelEquals(text, segStart, segEnd)
    if (eqIdx < 0) return null
    return text.subSequence(segStart, eqIdx).toString().trim().takeIf { it.isNotEmpty() }
}

private fun collectTrailingTemplateParams(
    text: CharSequence,
    fromIndex: Int,
    out: MutableSet<String>
) {
    val limit = (fromIndex + 8192).coerceAtMost(text.length)
    var depthTemplate = 0
    var depthTemplateVar = 0
    var depthLink = 0
    var currentSegStart: Int? = null
    var i = fromIndex
    while (i < limit) {
        if (startsWithAt(text, "<!--", i, limit)) {
            val closeIdx = indexOfIgnoringCase(text, "-->", i + 4, limit)
            if (closeIdx < 0) break
            i = closeIdx + 3
            continue
        }
        val verbatimSkip = trySkipVerbatimBlock(text, i, limit)
        if (verbatimSkip == VERBATIM_UNCLOSED) break
        if (verbatimSkip > i) {
            i = verbatimSkip
            continue
        }

        when {
            startsWithAt(text, "{{{", i, limit) -> {
                depthTemplateVar++
                i += 3
            }
            startsWithAt(text, "{{", i, limit) -> {
                depthTemplate++
                i += 2
            }
            startsWithAt(text, "[[", i, limit) -> {
                depthLink++
                i += 2
            }
            startsWithAt(text, "}}}", i, limit) -> {
                if (depthTemplateVar > 0) {
                    depthTemplateVar--
                    i += 3
                } else if (depthTemplate > 0) {
                    depthTemplate--
                    i += 2
                } else {
                    currentSegStart?.let { start ->
                        extractParamName(text, start, i)?.let { out.add(it) }
                    }
                    return
                }
            }
            startsWithAt(text, "}}", i, limit) -> {
                if (depthTemplate > 0) {
                    depthTemplate--
                    i += 2
                } else {
                    currentSegStart?.let { start ->
                        extractParamName(text, start, i)?.let { out.add(it) }
                    }
                    return
                }
            }
            startsWithAt(text, "]]", i, limit) -> {
                if (depthLink > 0) {
                    depthLink--
                    i += 2
                } else {
                    i += 1
                }
            }
            text[i] == '|' && depthTemplate == 0 && depthTemplateVar == 0 && depthLink == 0 -> {
                currentSegStart?.let { start ->
                    extractParamName(text, start, i)?.let { out.add(it) }
                }
                currentSegStart = i + 1
                i += 1
            }
            else -> i += 1
        }
    }
}

internal const val VERBATIM_UNCLOSED = -2

/**
 * If [text] at [index] opens a verbatim block (`<nowiki>`, `<pre>`, `<syntaxhighlight>`,
 * `<source>`, `<math>`), returns the index immediately after its matching closing tag
 * (or after `/>` if self-closing), or [VERBATIM_UNCLOSED] if unclosed before [limit].
 * Returns [index] if [index] does not open a verbatim tag.
 */
internal fun trySkipVerbatimBlock(
    text: CharSequence,
    index: Int,
    limit: Int
): Int {
    if (index >= limit || text[index] != '<') return index
    for (tag in VERBATIM_TAG_NAMES) {
        val afterName = index + 1 + tag.length
        if (afterName <= limit && startsWithIgnoreCaseAt(text, tag, index + 1, limit)) {
            val boundary = if (afterName < limit) text[afterName] else null
            if (boundary == null || (!boundary.isLetterOrDigit() && boundary != '-' && boundary != '_')) {
                val openEnd = findTagEnd(text, afterName, limit) ?: return VERBATIM_UNCLOSED
                // Check self-closing `<nowiki />`
                if (openEnd >= 2 && text[openEnd - 1] == '/' && openEnd - 1 >= index + 1) {
                    return openEnd + 1
                }
                val closeTag = "</$tag"
                var search = openEnd + 1
                while (search < limit) {
                    val found = indexOfIgnoringCase(text, closeTag, search, limit)
                    if (found < 0) return VERBATIM_UNCLOSED
                    var closeAfterName = found + closeTag.length
                    while (closeAfterName < limit && text[closeAfterName].isWhitespace()) {
                        closeAfterName++
                    }
                    if (closeAfterName < limit && text[closeAfterName] == '>') {
                        return closeAfterName + 1
                    }
                    search = found + closeTag.length
                }
                return VERBATIM_UNCLOSED
            }
        }
    }
    return index
}

private fun findTagEnd(text: CharSequence, start: Int, limit: Int): Int? {
    var quote: Char? = null
    for (i in start until limit) {
        val c = text[i]
        if (quote != null) {
            if (c == quote) quote = null
        } else {
            if (c == '"' || c == '\'') {
                quote = c
            } else if (c == '>') {
                return i
            }
        }
    }
    return null
}

private fun hasPipeBetween(text: CharSequence, start: Int, end: Int): Boolean {
    for (i in start until end) {
        if (text[i] == '|') return true
    }
    return false
}

private fun hasNewlineBetween(text: CharSequence, start: Int, end: Int): Boolean {
    for (i in start until end) {
        if (text[i] == '\n' || text[i] == '\r') return true
    }
    return false
}

internal fun startsWithAt(
    text: CharSequence,
    prefix: String,
    index: Int,
    limit: Int = text.length
): Boolean {
    if (index < 0 || index + prefix.length > limit) return false
    for (j in prefix.indices) {
        if (text[index + j] != prefix[j]) return false
    }
    return true
}

internal fun startsWithIgnoreCaseAt(
    text: CharSequence,
    prefix: String,
    index: Int,
    limit: Int = text.length
): Boolean {
    if (index < 0 || index + prefix.length > limit) return false
    for (j in prefix.indices) {
        val a = text[index + j]
        val b = prefix[j]
        if (a != b && a.lowercaseChar() != b.lowercaseChar()) return false
    }
    return true
}

internal fun indexOfIgnoringCase(
    text: CharSequence,
    needle: String,
    startIndex: Int,
    limit: Int = text.length
): Int {
    if (needle.isEmpty()) return startIndex
    val maxStart = limit - needle.length
    var i = startIndex
    while (i <= maxStart) {
        if (startsWithIgnoreCaseAt(text, needle, i, limit)) return i
        i++
    }
    return -1
}
