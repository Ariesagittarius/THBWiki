package cc.thbwiki.reader.data.editor

/**
 * Pure Kotlin multi-character bracket/delimiter match result mapping directly onto Sora's
 * [io.github.rosemoe.sora.lang.brackets.PairedBracket].
 */
data class WikitextBracketMatch(
    val leftStart: Int,
    val leftLength: Int,
    val rightStart: Int,
    val rightLength: Int
)

/**
 * Pure Kotlin delimiter & tag matcher supporting Wikitext multi-char pairs:
 * - `{{{...}}}` (template parameter)
 * - `{{...}}` (template / parser function)
 * - `[[...]]` (wiki link)
 * - `{|...|}` (wiki table)
 * - `<!--...-->` (HTML comment)
 * - `<tag ...>...</tag>` (HTML & MediaWiki extension tags with nesting)
 * - `(...)` and single `[...]`
 *
 * Scopes out comments and `<nowiki>` / `<pre>` / `<syntaxhighlight>` / `<source>` / `<math>`
 * bodies so inner delimiters never cross-match outer syntax.
 */
object WikitextBracketMatcher {

    private const val MAX_SCAN_WINDOW = 32_768

    private val VOID_TAGS = setOf(
        "area", "base", "br", "col", "embed", "hr", "img", "input",
        "link", "meta", "param", "track", "wbr", "templatestyles"
    )
    private val VERBATIM_TAGS = setOf("nowiki", "pre", "syntaxhighlight", "source", "math")

    private enum class DelimKind {
        PARAM_VAR,  // {{{ ... }}}
        TEMPLATE,   // {{ ... }}
        WIKI_LINK,  // [[ ... ]]
        TABLE,      // {| ... |}
        COMMENT,    // <!-- ... -->
        TAG,        // <tag> ... </tag>
        PAREN,      // ( ... )
        BRACKET     // [ ... ]
    }

    private data class DelimToken(
        val kind: DelimKind,
        val isOpen: Boolean,
        val start: Int,
        val length: Int,
        val tagName: String = ""
    ) {
        val end: Int get() = start + length
        fun touchesCursor(cursor: Int): Boolean = cursor in start..end
    }

    fun findMatchAt(text: CharSequence, cursorIndex: Int): WikitextBracketMatch? {
        val len = text.length
        if (len < 2 || cursorIndex < 0 || cursorIndex > len) return null

        val windowStart = (cursorIndex - MAX_SCAN_WINDOW).coerceAtLeast(0)
        val windowEnd = (cursorIndex + MAX_SCAN_WINDOW).coerceAtMost(len)
        val tokens = tokenizeDelimiters(text, windowStart, windowEnd)
        if (tokens.isEmpty()) return null

        // Prefer a token directly surrounding/adjacent to cursor (preferring right-at-cursor if two touch)
        val candidates = tokens.filter { it.touchesCursor(cursorIndex) }
        if (candidates.isEmpty()) return null
        val ordered = candidates.sortedByDescending { tok ->
            when {
                cursorIndex in (tok.start + 1) until tok.end -> 3
                tok.start == cursorIndex -> 2
                else -> 1
            }
        }

        for (target in ordered) {
            val targetIdx = tokens.indexOf(target)
            if (targetIdx < 0) continue
            val paired = matchToken(tokens, targetIdx)
            if (paired != null) return paired
        }
        return null
    }

    private fun matchToken(tokens: List<DelimToken>, targetIdx: Int): WikitextBracketMatch? {
        val tok = tokens[targetIdx]
        if (tok.isOpen) {
            var depth = 0
            for (i in targetIdx until tokens.size) {
                val cur = tokens[i]
                if (!samePairFamily(tok, cur)) continue
                if (cur.isOpen) {
                    depth++
                } else {
                    depth--
                    if (depth == 0) {
                        return WikitextBracketMatch(
                            leftStart = tok.start,
                            leftLength = tok.length,
                            rightStart = cur.start,
                            rightLength = cur.length
                        )
                    }
                }
            }
        } else {
            var depth = 0
            for (i in targetIdx downTo 0) {
                val cur = tokens[i]
                if (!samePairFamily(tok, cur)) continue
                if (!cur.isOpen) {
                    depth++
                } else {
                    depth--
                    if (depth == 0) {
                        return WikitextBracketMatch(
                            leftStart = cur.start,
                            leftLength = cur.length,
                            rightStart = tok.start,
                            rightLength = tok.length
                        )
                    }
                }
            }
        }
        return null
    }

    private fun samePairFamily(a: DelimToken, b: DelimToken): Boolean {
        if (a.kind != b.kind) return false
        if (a.kind == DelimKind.TAG) {
            return a.tagName.equals(b.tagName, ignoreCase = true)
        }
        return true
    }

    private fun tokenizeDelimiters(
        text: CharSequence,
        start: Int,
        end: Int
    ): List<DelimToken> {
        val out = ArrayList<DelimToken>(64)
        var i = start
        while (i < end) {
            val c = text[i]

            // 1. HTML comment `<!-- ... -->`
            if (c == '<' && startsWithAt(text, "<!--", i, end)) {
                out.add(DelimToken(DelimKind.COMMENT, isOpen = true, start = i, length = 4))
                val close = indexOfIgnoringCase(text, "-->", i + 4, end)
                if (close < 0) break
                out.add(DelimToken(DelimKind.COMMENT, isOpen = false, start = close, length = 3))
                i = close + 3
                continue
            }

            // 2. HTML / Extension tag `<tag ...>` or `</tag>`
            if (c == '<') {
                val tag = parseTag(text, i, end)
                if (tag != null) {
                    val lower = tag.tagName.lowercase()
                    if (!tag.isSelfClosing && lower !in VOID_TAGS) {
                        out.add(
                            DelimToken(
                                kind = DelimKind.TAG,
                                isOpen = !tag.isClosing,
                                start = i,
                                length = tag.end - i,
                                tagName = lower
                            )
                        )
                        if (!tag.isClosing && lower in VERBATIM_TAGS) {
                            val closeSpan = findClosingVerbatimSpan(text, lower, tag.end, end)
                            if (closeSpan != null) {
                                out.add(
                                    DelimToken(
                                        kind = DelimKind.TAG,
                                        isOpen = false,
                                        start = closeSpan.first,
                                        length = closeSpan.second - closeSpan.first,
                                        tagName = lower
                                    )
                                )
                                i = closeSpan.second
                                continue
                            } else {
                                break
                            }
                        }
                    }
                    i = tag.end
                    continue
                }
            }

            // 3. Wiki table `{|` / `|}`
            if (c == '{' && i + 1 < end && text[i + 1] == '|') {
                out.add(DelimToken(DelimKind.TABLE, isOpen = true, start = i, length = 2))
                i += 2
                continue
            }
            if (c == '|' && i + 1 < end && text[i + 1] == '}') {
                out.add(DelimToken(DelimKind.TABLE, isOpen = false, start = i, length = 2))
                i += 2
                continue
            }

            // 4. Template / param braces `{{{` / `{{` / `}}}` / `}}`
            if (c == '{') {
                var run = 0
                while (i + run < end && text[i + run] == '{') run++
                var consumed = 0
                while (run - consumed >= 2) {
                    val rem = run - consumed
                    val take = when {
                        rem == 3 -> 3
                        rem == 2 -> 2
                        rem == 4 -> 2
                        rem == 5 -> 2
                        rem % 3 == 0 -> 3
                        else -> 2
                    }
                    out.add(
                        DelimToken(
                            kind = if (take == 3) DelimKind.PARAM_VAR else DelimKind.TEMPLATE,
                            isOpen = true,
                            start = i + consumed,
                            length = take
                        )
                    )
                    consumed += take
                }
                i += run
                continue
            }
            if (c == '}') {
                var run = 0
                while (i + run < end && text[i + run] == '}') run++
                // Match against active open brace tokens in reverse order for exact `}}}}}` split
                val pending = ArrayDeque<DelimKind>()
                for (tok in out) {
                    if (tok.kind == DelimKind.PARAM_VAR || tok.kind == DelimKind.TEMPLATE) {
                        if (tok.isOpen) pending.addLast(tok.kind)
                        else if (pending.lastOrNull() == tok.kind) pending.removeLast()
                    }
                }
                var consumed = 0
                while (run - consumed >= 2) {
                    val rem = run - consumed
                    val expected = pending.lastOrNull()
                    val take = when {
                        expected == DelimKind.PARAM_VAR && rem >= 3 -> {
                            pending.removeLast()
                            3
                        }
                        expected == DelimKind.TEMPLATE && rem >= 2 -> {
                            pending.removeLast()
                            2
                        }
                        rem == 3 -> 3
                        else -> 2
                    }
                    out.add(
                        DelimToken(
                            kind = if (take == 3) DelimKind.PARAM_VAR else DelimKind.TEMPLATE,
                            isOpen = false,
                            start = i + consumed,
                            length = take
                        )
                    )
                    consumed += take
                }
                i += run
                continue
            }

            // 5. Links `[[` / `]]` and single `[` / `]`
            if (c == '[') {
                if (i + 1 < end && text[i + 1] == '[') {
                    out.add(DelimToken(DelimKind.WIKI_LINK, isOpen = true, start = i, length = 2))
                    i += 2
                } else {
                    out.add(DelimToken(DelimKind.BRACKET, isOpen = true, start = i, length = 1))
                    i += 1
                }
                continue
            }
            if (c == ']') {
                if (i + 1 < end && text[i + 1] == ']') {
                    out.add(DelimToken(DelimKind.WIKI_LINK, isOpen = false, start = i, length = 2))
                    i += 2
                } else {
                    out.add(DelimToken(DelimKind.BRACKET, isOpen = false, start = i, length = 1))
                    i += 1
                }
                continue
            }

            // 6. Parentheses `(` / `)`
            if (c == '(') {
                out.add(DelimToken(DelimKind.PAREN, isOpen = true, start = i, length = 1))
            } else if (c == ')') {
                out.add(DelimToken(DelimKind.PAREN, isOpen = false, start = i, length = 1))
            }

            i++
        }
        return out
    }

    private data class ParsedTagSpan(
        val tagName: String,
        val isClosing: Boolean,
        val isSelfClosing: Boolean,
        val end: Int
    )

    private fun parseTag(text: CharSequence, start: Int, limit: Int): ParsedTagSpan? {
        if (start + 2 >= limit || text[start] != '<') return null
        var cur = start + 1
        val isClosing = text[cur] == '/'
        if (isClosing) cur++
        if (cur >= limit || !text[cur].isLetter()) return null
        val nameStart = cur
        while (cur < limit && (text[cur].isLetterOrDigit() || text[cur] == '-' || text[cur] == '_')) {
            cur++
        }
        val tagName = text.subSequence(nameStart, cur).toString()
        if (cur < limit && !text[cur].isWhitespace() && text[cur] != '>' && text[cur] != '/') return null
        var quote: Char? = null
        while (cur < limit) {
            val ch = text[cur]
            if (quote != null) {
                if (ch == quote) quote = null
            } else {
                if (ch == '"' || ch == '\'') quote = ch
                else if (ch == '>') {
                    val selfClose = !isClosing && cur > start + 1 && text[cur - 1] == '/'
                    return ParsedTagSpan(tagName, isClosing, selfClose, cur + 1)
                } else if (ch == '<') return null
            }
            cur++
        }
        return null
    }

    private fun findClosingVerbatimSpan(
        text: CharSequence,
        lowerTag: String,
        start: Int,
        limit: Int
    ): Pair<Int, Int>? {
        val needle = "</$lowerTag"
        var scan = start
        while (scan < limit) {
            val found = indexOfIgnoringCase(text, needle, scan, limit)
            if (found < 0) return null
            var cur = found + needle.length
            while (cur < limit && text[cur].isWhitespace()) cur++
            if (cur < limit && text[cur] == '>') return found to (cur + 1)
            scan = found + needle.length
        }
        return null
    }
}

/**
 * Pure Kotlin line matcher for `highlightSelectionMatches` inside Sora Editor.
 */
object WikitextSelectionMatcher {

    const val MAX_NEEDLE_LENGTH = 64
    const val MAX_MATCHES_PER_LINE = 64

    fun isEligibleSelection(selected: String): Boolean {
        if (selected.isBlank() || selected.length > MAX_NEEDLE_LENGTH) return false
        if (selected.contains('\n') || selected.contains('\r')) return false
        if (selected.length == 1) {
            // Allow single CJK character matches (e.g. selecting a character/symbol), skip single ASCII space/punct
            val code = selected[0].code
            return code in 0x4E00..0x9FFF || code in 0x3040..0x30FF
        }
        return true
    }

    fun findLineMatches(
        lineText: CharSequence,
        needle: String,
        ignoreCase: Boolean = false
    ): List<IntRange> {
        if (!isEligibleSelection(needle) || lineText.length < needle.length) return emptyList()
        val matches = ArrayList<IntRange>(4)
        var pos = 0
        val maxStart = lineText.length - needle.length
        while (pos <= maxStart && matches.size < MAX_MATCHES_PER_LINE) {
            val matched = if (ignoreCase) {
                startsWithIgnoreCaseAt(lineText, needle, pos, lineText.length)
            } else {
                startsWithAt(lineText, needle, pos, lineText.length)
            }
            if (matched) {
                matches.add(pos until (pos + needle.length))
                pos += needle.length
            } else {
                pos++
            }
        }
        return matches
    }
}
