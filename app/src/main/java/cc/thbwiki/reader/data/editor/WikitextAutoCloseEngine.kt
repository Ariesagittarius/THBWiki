package cc.thbwiki.reader.data.editor

/**
 * Result of an automatic bracket/tag closing computation.
 */
data class WikitextAutoCloseAction(
    val insertOffset: Int,
    val textToInsert: String,
    val cursorOffsetAfter: Int
)

/**
 * Pure Kotlin auto-closing and formatting engine for MediaWiki Wikitext.
 *
 * All functions honor [isComposingIme] so Chinese/CJK IME composition (Pinyin/Wubi) is never
 * disrupted mid-composition.
 */
object WikitextAutoCloseEngine {

    private val HTML_VOID_TAGS = setOf(
        "area", "base", "br", "col", "embed", "hr", "img", "input",
        "link", "meta", "param", "track", "wbr", "templatestyles"
    )

    private val STANDARD_CLOSEABLE_TAGS = setOf(
        "ref", "references", "nowiki", "pre", "poem", "gallery", "syntaxhighlight", "source",
        "math", "noinclude", "includeonly", "onlyinclude", "tabber", "tabs", "spoiler",
        "section", "translate", "tvar", "score", "timeline", "hiero", "imagemap", "inputbox",
        "div", "span", "p", "small", "big", "sub", "sup", "s", "del", "ins", "u", "b", "i",
        "code", "tt", "kbd", "var", "samp", "blockquote", "center", "ruby", "rt", "rp",
        "table", "thead", "tbody", "tfoot", "tr", "td", "th", "caption", "ul", "ol", "li",
        "dl", "dt", "dd", "h1", "h2", "h3", "h4", "h5", "h6", "bdi", "bdo", "abbr", "cite",
        "q", "mark", "time", "data", "figure", "figcaption", "details", "summary"
    )

    private val VERBATIM_TAGS = setOf("nowiki", "pre", "syntaxhighlight", "source", "math")

    /**
     * Guard predicate for Sora's [io.github.rosemoe.sora.widget.SymbolPairMatch.SymbolPair.SymbolPairEx].
     * Prevents auto-pairing while Chinese IME is composing, when the closing delimiter already
     * immediately follows the cursor, or inside HTML comments / verbatim blocks.
     */
    fun shouldAutoPairSymbol(
        lineText: CharSequence,
        column: Int,
        openDelimiter: String,
        closeDelimiter: String,
        isComposingIme: Boolean,
        fullText: CharSequence? = null,
        absoluteOffset: Int = column
    ): Boolean {
        if (isComposingIme) return false
        val safeCol = column.coerceIn(0, lineText.length)
        // Do not double-insert when the exact closing delimiter already follows the cursor
        if (closeDelimiter.isNotEmpty() &&
            safeCol + closeDelimiter.length <= lineText.length &&
            startsWithAt(lineText, closeDelimiter, safeCol, lineText.length)
        ) {
            return false
        }
        // For `{{`, do not re-trigger when typing a 3rd `{` inside `{{|}}` (handled by upgrade logic)
        if (openDelimiter == "{{" &&
            safeCol >= 2 &&
            lineText[safeCol - 1] == '{' &&
            lineText[safeCol - 2] == '{'
        ) {
            return false
        }
        if (fullText != null && openDelimiter != "<!--") {
            if (isOffsetInsideCommentOrVerbatim(fullText, absoluteOffset)) {
                return false
            }
        }
        return true
    }

    /**
     * Computes a follow-up auto-close insertion immediately after the user inserts [insertedText]
     * at [insertStart] in [textAfterInsert].
     *
     * Handles:
     * 1. Auto-closing XML/HTML/extension tags on `>` using balanced tag-stack counting
     *    (e.g. `<ref>` -> `</ref>`, `<nowiki>` -> `</nowiki>`, `<ref name="a">` -> `</ref>`).
     * 2. Upgrading `{{|}}` when user types a 3rd `{` into `{{{|}}}`.
     */
    fun computeAutoCloseAfterInsert(
        textAfterInsert: CharSequence,
        insertStart: Int,
        insertedText: CharSequence,
        isComposingIme: Boolean,
        extensionTags: Set<String> = WikitextSiteInfo.BUILTIN_FALLBACK.extensionTags
    ): WikitextAutoCloseAction? {
        if (isComposingIme || insertedText.length != 1) return null
        val afterPos = insertStart + 1
        if (insertStart < 0 || afterPos > textAfterInsert.length) return null

        val ch = insertedText[0]

        // 1. Upgrade `{{|}}` + `{` -> `{{{|}}}`
        if (ch == '{') {
            if (insertStart >= 2 &&
                textAfterInsert[insertStart - 1] == '{' &&
                textAfterInsert[insertStart - 2] == '{' &&
                afterPos + 2 <= textAfterInsert.length &&
                textAfterInsert[afterPos] == '}' &&
                textAfterInsert[afterPos + 1] == '}' &&
                (afterPos + 2 >= textAfterInsert.length || textAfterInsert[afterPos + 2] != '}')
            ) {
                return WikitextAutoCloseAction(
                    insertOffset = afterPos,
                    textToInsert = "}",
                    cursorOffsetAfter = afterPos
                )
            }
            return null
        }

        // 2. Auto-close tag on `>`
        if (ch == '>') {
            return computeTagAutoCloseOnGt(textAfterInsert, insertStart, extensionTags)
        }

        return null
    }

    private fun computeTagAutoCloseOnGt(
        text: CharSequence,
        gtOffset: Int,
        extensionTags: Set<String>
    ): WikitextAutoCloseAction? {
        // Ignore comment closer `-->` or self-closing `<tag/>`
        if (gtOffset >= 1 && text[gtOffset - 1] == '/') return null
        if (gtOffset >= 2 && text[gtOffset - 1] == '-' && text[gtOffset - 2] == '-') return null

        // Scan backwards on current line (max 256 chars) for matching `<`
        val minScan = (gtOffset - 256).coerceAtLeast(0)
        var ltOffset = -1
        var quote: Char? = null
        var i = gtOffset - 1
        while (i >= minScan) {
            val c = text[i]
            if (c == '\n' || c == '\r') break
            if (quote != null) {
                if (c == quote) quote = null
            } else {
                if (c == '"' || c == '\'') {
                    quote = c
                } else if (c == '>') {
                    return null
                } else if (c == '<') {
                    ltOffset = i
                    break
                }
            }
            i--
        }
        if (ltOffset < 0 || ltOffset + 1 >= gtOffset) return null
        // Skip closing tags `</tag>` and comments/declarations `<!...>`
        val firstAfterLt = text[ltOffset + 1]
        if (firstAfterLt == '/' || firstAfterLt == '!' || firstAfterLt == '?') return null
        if (!firstAfterLt.isLetter()) return null

        var nameEnd = ltOffset + 1
        while (nameEnd < gtOffset &&
            (text[nameEnd].isLetterOrDigit() || text[nameEnd] == '-' || text[nameEnd] == '_')
        ) {
            nameEnd++
        }
        if (nameEnd < gtOffset && !text[nameEnd].isWhitespace()) return null
        val tagName = text.subSequence(ltOffset + 1, nameEnd).toString()
        val lower = tagName.lowercase()
        if (lower in HTML_VOID_TAGS) return null
        if (lower !in STANDARD_CLOSEABLE_TAGS && lower !in extensionTags) return null

        // Do not auto-close tags typed inside an HTML comment or an ALREADY-OPEN verbatim block
        if (isOffsetInsideCommentOrVerbatim(text, ltOffset)) return null

        // Check immediate next characters: if `</tagName>` is already right after cursor, skip
        val afterPos = gtOffset + 1
        if (startsWithIgnoreCaseAt(text, "</$lower>", afterPos, text.length)) {
            return null
        }

        // Tag-stack balance check: only insert `</tagName>` if total unclosed opens > closes
        if (!needsClosingTag(text, lower)) {
            return null
        }

        return WikitextAutoCloseAction(
            insertOffset = afterPos,
            textToInsert = "</$tagName>",
            cursorOffsetAfter = afterPos
        )
    }

    /**
     * Checks tag stack balance across [text] for [targetLowerTag] (ignoring comments and other
     * verbatim blocks) and returns true when opening count exceeds closing count.
     */
    private fun needsClosingTag(text: CharSequence, targetLowerTag: String): Boolean {
        val len = text.length
        var balance = 0
        var i = 0
        while (i < len) {
            if (startsWithAt(text, "<!--", i, len)) {
                val close = indexOfIgnoringCase(text, "-->", i + 4, len)
                if (close < 0) break
                i = close + 3
                continue
            }
            if (text[i] == '<') {
                val parsed = parseTagHeader(text, i, len)
                if (parsed != null) {
                    val lower = parsed.name.lowercase()
                    if (lower == targetLowerTag) {
                        if (!parsed.isSelfClosing) {
                            if (parsed.isClosing) balance-- else balance++
                        }
                        i = parsed.afterGt
                        continue
                    }
                    // Skip bodies of other verbatim tags (e.g. `<nowiki><ref></nowiki>` must not count `<ref>`)
                    if (!parsed.isClosing && !parsed.isSelfClosing && lower in VERBATIM_TAGS) {
                        val closeVerb = findClosingTagAfter(text, lower, parsed.afterGt, len)
                        if (closeVerb < 0) break
                        i = closeVerb
                        continue
                    }
                    i = parsed.afterGt
                    continue
                }
            }
            i++
        }
        return balance > 0
    }

    private data class TagHeader(
        val name: String,
        val isClosing: Boolean,
        val isSelfClosing: Boolean,
        val afterGt: Int
    )

    private fun parseTagHeader(text: CharSequence, start: Int, len: Int): TagHeader? {
        if (start + 2 >= len || text[start] != '<') return null
        var cur = start + 1
        val isClosing = text[cur] == '/'
        if (isClosing) cur++
        if (cur >= len || !text[cur].isLetter()) return null
        val nameStart = cur
        while (cur < len && (text[cur].isLetterOrDigit() || text[cur] == '-' || text[cur] == '_')) {
            cur++
        }
        val name = text.subSequence(nameStart, cur).toString()
        if (cur < len && !text[cur].isWhitespace() && text[cur] != '>' && text[cur] != '/') return null
        var quote: Char? = null
        while (cur < len) {
            val c = text[cur]
            if (quote != null) {
                if (c == quote) quote = null
            } else {
                if (c == '"' || c == '\'') quote = c
                else if (c == '>') {
                    val isSelfClosing = !isClosing && cur > start + 1 && text[cur - 1] == '/'
                    return TagHeader(name, isClosing, isSelfClosing, cur + 1)
                } else if (c == '<') return null
            }
            cur++
        }
        return null
    }

    private fun findClosingTagAfter(text: CharSequence, lowerTag: String, start: Int, len: Int): Int {
        val needle = "</$lowerTag"
        var scan = start
        while (scan < len) {
            val idx = indexOfIgnoringCase(text, needle, scan, len)
            if (idx < 0) return -1
            var cur = idx + needle.length
            while (cur < len && text[cur].isWhitespace()) cur++
            if (cur < len && text[cur] == '>') return cur + 1
            scan = idx + needle.length
        }
        return -1
    }

    internal fun isOffsetInsideCommentOrVerbatim(text: CharSequence, offset: Int): Boolean {
        val limit = offset.coerceIn(0, text.length)
        var i = 0
        while (i < limit) {
            if (startsWithAt(text, "<!--", i, limit)) {
                val close = indexOfIgnoringCase(text, "-->", i + 4, limit)
                if (close < 0) return true
                i = close + 3
                continue
            }
            val verb = trySkipVerbatimBlock(text, i, limit)
            if (verb == VERBATIM_UNCLOSED) return true
            if (verb > i) {
                i = verb
                continue
            }
            i++
        }
        return false
    }

    /**
     * Pure helper for toolbar & keyboard shortcut heading level formatting on a single line.
     * E.g. `toggleHeadingLine("人物背景", 2)` -> `"== 人物背景 =="`;
     * `toggleHeadingLine("== 人物背景 ==", 3)` -> `"=== 人物背景 ==="`;
     * `toggleHeadingLine("== 人物背景 ==", 2)` -> `"人物背景"`.
     */
    fun toggleHeadingLine(line: String, level: Int): String {
        val clamped = level.coerceIn(2, 6)
        val trimmed = line.trim()
        val match = HEADING_LINE_REGEX.matchEntire(trimmed)
        val eq = "=".repeat(clamped)
        if (match != null) {
            val currentLevel = match.groupValues[1].length
            val inner = match.groupValues[2].trim()
            return if (currentLevel == clamped) {
                inner
            } else {
                "$eq $inner $eq"
            }
        }
        val content = trimmed.ifEmpty { "标题" }
        return "$eq $content $eq"
    }

    private val HEADING_LINE_REGEX = Regex("""^(={1,6})\s*(.*?)\s*\1$""")
}
