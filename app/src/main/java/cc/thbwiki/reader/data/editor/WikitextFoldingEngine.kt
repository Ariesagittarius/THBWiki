package cc.thbwiki.reader.data.editor

import androidx.compose.runtime.Immutable

enum class WikitextBlockKind(val label: String) {
    SECTION("章节"),
    TEMPLATE("模板"),
    TABLE("表格"),
    REF("注释")
}

@Immutable
data class WikitextFoldableBlock(
    val kind: WikitextBlockKind,
    val title: String,
    val startLine: Int,
    val endLine: Int,
    val startOffset: Int,
    val endOffset: Int,
    val foldStartOffset: Int,
    val foldEndOffset: Int,
    val level: Int = 0
) {
    val lineSpan: Int get() = (endLine - startLine + 1).coerceAtLeast(1)
}

@Immutable
data class FoldedRegionEntry(
    val id: Int,
    val kind: WikitextBlockKind,
    val label: String,
    val placeholder: String,
    val originalContent: String
)

data class FoldTransformResult(
    val newDisplayText: String,
    val foldedCount: Int,
    val affectedEntries: List<FoldedRegionEntry>
)

/**
 * Pure Kotlin structural scanner extracting foldable Wikitext blocks (sections, multi-line
 * templates, wiki tables, and `<ref>...</ref>` tags) and computing sticky-scroll scopes.
 */
object WikitextBlockScanner {

    private val HEADING_REGEX = Regex("""^(={1,6})\s*(.+?)\s*\1\s*$""")
    private val REF_NAME_REGEX = Regex("""\bname\s*=\s*(?:"([^"]+)"|'([^']+)'|([^\s/>]+))""", RegexOption.IGNORE_CASE)

    fun scanBlocks(text: CharSequence): List<WikitextFoldableBlock> {
        if (text.isEmpty()) return emptyList()
        val lineStarts = computeLineStartOffsets(text)
        val totalLines = lineStarts.size
        val blocks = ArrayList<WikitextFoldableBlock>(32)

        fun lineOf(offset: Int): Int {
            var lo = 0
            var hi = lineStarts.lastIndex
            while (lo <= hi) {
                val mid = (lo + hi) ushr 1
                if (lineStarts[mid] <= offset) lo = mid + 1 else hi = mid - 1
            }
            return (lo - 1).coerceIn(0, totalLines - 1)
        }

        // 1. Scan section headings (outside comments and verbatim blocks)
        data class OpenSection(val level: Int, val title: String, val startLine: Int, val lineStartOffset: Int, val lineEndOffset: Int)
        val openSections = ArrayList<OpenSection>()

        val len = text.length
        val commentOrVerbatimMask = buildIgnoredLineMask(text, lineStarts)
        for (lineIdx in 0 until totalLines) {
            if (commentOrVerbatimMask[lineIdx]) continue
            val ls = lineStarts[lineIdx]
            val le = if (lineIdx + 1 < totalLines) lineStarts[lineIdx + 1] - 1 else len
            val rawEnd = if (le > ls && text[le - 1] == '\r') le - 1 else le
            val lineStr = text.subSequence(ls, rawEnd).toString()
            val match = HEADING_REGEX.matchEntire(lineStr) ?: continue
            val level = match.groupValues[1].length
            val title = match.groupValues[2].trim()

            // Close any open section of >= level
            while (openSections.isNotEmpty() && openSections.last().level >= level) {
                val closed = openSections.removeAt(openSections.lastIndex)
                val endLine = (lineIdx - 1).coerceAtLeast(closed.startLine)
                if (endLine > closed.startLine) {
                    val bodyEndOffset = ls
                    if (bodyEndOffset > closed.lineEndOffset) {
                        blocks.add(
                            WikitextFoldableBlock(
                                kind = WikitextBlockKind.SECTION,
                                title = closed.title,
                                startLine = closed.startLine,
                                endLine = endLine,
                                startOffset = closed.lineStartOffset,
                                endOffset = bodyEndOffset,
                                foldStartOffset = closed.lineEndOffset,
                                foldEndOffset = bodyEndOffset,
                                level = closed.level
                            )
                        )
                    }
                }
            }
            openSections.add(OpenSection(level, title, lineIdx, ls, rawEnd))
        }
        while (openSections.isNotEmpty()) {
            val closed = openSections.removeAt(openSections.lastIndex)
            val endLine = totalLines - 1
            if (endLine > closed.startLine && len > closed.lineEndOffset) {
                blocks.add(
                    WikitextFoldableBlock(
                        kind = WikitextBlockKind.SECTION,
                        title = closed.title,
                        startLine = closed.startLine,
                        endLine = endLine,
                        startOffset = closed.lineStartOffset,
                        endOffset = len,
                        foldStartOffset = closed.lineEndOffset,
                        foldEndOffset = len,
                        level = closed.level
                    )
                )
            }
        }

        // 2. Scan multi-line templates `{{...}}`, tables `{|...|}`, and `<ref>...</ref>`
        data class OpenTemplate(val startOffset: Int, val startLine: Int, val name: String)
        data class OpenTable(val startOffset: Int, val startLine: Int)
        data class OpenRef(val startOffset: Int, val startLine: Int, val refName: String?)

        val tplStack = ArrayDeque<OpenTemplate>()
        val tableStack = ArrayDeque<OpenTable>()
        val refStack = ArrayDeque<OpenRef>()
        var i = 0
        while (i < len) {
            if (startsWithAt(text, "<!--", i, len)) {
                val close = indexOfIgnoringCase(text, "-->", i + 4, len)
                if (close < 0) break
                i = close + 3
                continue
            }
            val verbSkip = trySkipVerbatimBlock(text, i, len)
            if (verbSkip == VERBATIM_UNCLOSED) break
            if (verbSkip > i) {
                i = verbSkip
                continue
            }

            // `<ref ...>` and `</ref>`
            if (text[i] == '<') {
                if (startsWithIgnoreCaseAt(text, "<ref", i, len)) {
                    val boundary = if (i + 4 < len) text[i + 4] else ' '
                    if (boundary.isWhitespace() || boundary == '>' || boundary == '/') {
                        val gt = findTagCloseGt(text, i + 4, len)
                        if (gt != null) {
                            val selfClosing = gt > i + 1 && text[gt - 1] == '/'
                            if (!selfClosing) {
                                val attrs = text.subSequence(i + 4, gt).toString()
                                val refName = REF_NAME_REGEX.find(attrs)?.let { m ->
                                    m.groupValues[1].ifBlank { m.groupValues[2].ifBlank { m.groupValues[3] } }
                                }?.takeIf { it.isNotBlank() }
                                refStack.addLast(OpenRef(i, lineOf(i), refName))
                            }
                            i = gt + 1
                            continue
                        }
                    }
                } else if (startsWithIgnoreCaseAt(text, "</ref", i, len)) {
                    val gt = findTagCloseGt(text, i + 5, len)
                    if (gt != null && refStack.isNotEmpty()) {
                        val open = refStack.removeLast()
                        val endOffset = gt + 1
                        val endLine = lineOf(gt)
                        val label = open.refName?.let { "ref:$it" } ?: "ref"
                        blocks.add(
                            WikitextFoldableBlock(
                                kind = WikitextBlockKind.REF,
                                title = label,
                                startLine = open.startLine,
                                endLine = endLine,
                                startOffset = open.startOffset,
                                endOffset = endOffset,
                                foldStartOffset = open.startOffset,
                                foldEndOffset = endOffset
                            )
                        )
                        i = endOffset
                        continue
                    }
                }
            }

            // Wiki table `{|` / `|}`
            if (startsWithAt(text, "{|", i, len)) {
                tableStack.addLast(OpenTable(i, lineOf(i)))
                i += 2
                continue
            }
            if (startsWithAt(text, "|}", i, len)) {
                if (tableStack.isNotEmpty()) {
                    val open = tableStack.removeLast()
                    val endLine = lineOf(i + 1)
                    if (endLine > open.startLine) {
                        blocks.add(
                            WikitextFoldableBlock(
                                kind = WikitextBlockKind.TABLE,
                                title = "表格",
                                startLine = open.startLine,
                                endLine = endLine,
                                startOffset = open.startOffset,
                                endOffset = i + 2,
                                foldStartOffset = open.startOffset,
                                foldEndOffset = i + 2
                            )
                        )
                    }
                }
                i += 2
                continue
            }

            // Skip `{{{` and `}}}` so parameter refs aren't confused with templates
            if (startsWithAt(text, "{{{", i, len)) {
                i += 3
                continue
            }
            if (startsWithAt(text, "}}}", i, len)) {
                i += 3
                continue
            }

            // Multi-line template `{{ ... }}`
            if (startsWithAt(text, "{{", i, len)) {
                val name = extractQuickTemplateName(text, i + 2, len)
                tplStack.addLast(OpenTemplate(i, lineOf(i), name))
                i += 2
                continue
            }
            if (startsWithAt(text, "}}", i, len)) {
                if (tplStack.isNotEmpty()) {
                    val open = tplStack.removeLast()
                    val endLine = lineOf(i + 1)
                    if (endLine > open.startLine) {
                        blocks.add(
                            WikitextFoldableBlock(
                                kind = WikitextBlockKind.TEMPLATE,
                                title = open.name.ifBlank { "模板" },
                                startLine = open.startLine,
                                endLine = endLine,
                                startOffset = open.startOffset,
                                endOffset = i + 2,
                                foldStartOffset = open.startOffset,
                                foldEndOffset = i + 2
                            )
                        )
                    }
                }
                i += 2
                continue
            }

            i++
        }

        return blocks.sortedWith(compareBy<WikitextFoldableBlock> { it.startOffset }.thenByDescending { it.endOffset })
    }

    /**
     * Computes up to [maxScopes] enclosing sticky-scroll scopes for [firstVisibleLine]
     * (used natively when wordwrap is enabled and Sora disables its own canvas sticky scroll).
     */
    fun findStickyScopes(
        blocks: List<WikitextFoldableBlock>,
        firstVisibleLine: Int,
        maxScopes: Int = 2
    ): List<WikitextFoldableBlock> {
        if (firstVisibleLine <= 0 || blocks.isEmpty()) return emptyList()
        return blocks
            .asSequence()
            .filter { block ->
                block.kind != WikitextBlockKind.REF &&
                    block.startLine < firstVisibleLine &&
                    block.endLine >= firstVisibleLine
            }
            .sortedWith(compareBy<WikitextFoldableBlock> { it.startLine }.thenBy { it.kind.ordinal })
            .distinctBy { it.startLine }
            .toList()
            .takeLast(maxScopes)
    }

    private fun computeLineStartOffsets(text: CharSequence): IntArray {
        var count = 1
        for (i in 0 until text.length) {
            if (text[i] == '\n') count++
        }
        val starts = IntArray(count)
        var line = 1
        starts[0] = 0
        for (i in 0 until text.length) {
            if (text[i] == '\n') {
                starts[line++] = i + 1
            }
        }
        return starts
    }

    private fun buildIgnoredLineMask(text: CharSequence, lineStarts: IntArray): BooleanArray {
        val mask = BooleanArray(lineStarts.size)
        val len = text.length
        var lineIdx = 0
        var i = 0
        fun advanceLineTo(offset: Int) {
            while (lineIdx + 1 < lineStarts.size && lineStarts[lineIdx + 1] <= offset) {
                lineIdx++
            }
        }
        while (i < len) {
            if (startsWithAt(text, "<!--", i, len)) {
                val close = indexOfIgnoringCase(text, "-->", i + 4, len)
                val stop = if (close >= 0) close + 3 else len
                advanceLineTo(i)
                val startLine = lineIdx
                advanceLineTo((stop - 1).coerceAtLeast(i))
                for (l in startLine..lineIdx) mask[l] = true
                i = stop
                continue
            }
            val verb = trySkipVerbatimBlock(text, i, len)
            if (verb == VERBATIM_UNCLOSED) {
                advanceLineTo(i)
                for (l in lineIdx until mask.size) mask[l] = true
                break
            }
            if (verb > i) {
                advanceLineTo(i)
                val startLine = lineIdx
                advanceLineTo((verb - 1).coerceAtLeast(i))
                for (l in startLine..lineIdx) mask[l] = true
                i = verb
                continue
            }
            i++
        }
        return mask
    }

    private fun findTagCloseGt(text: CharSequence, start: Int, limit: Int): Int? {
        var quote: Char? = null
        for (i in start until limit) {
            val c = text[i]
            if (quote != null) {
                if (c == quote) quote = null
            } else {
                if (c == '"' || c == '\'') quote = c
                else if (c == '>') return i
            }
        }
        return null
    }

    private fun extractQuickTemplateName(text: CharSequence, start: Int, limit: Int): String {
        val maxEnd = (start + 48).coerceAtMost(limit)
        var i = start
        while (i < maxEnd) {
            val c = text[i]
            if (c == '|' || c == '}' || c == '\n' || c == '\r' || c == '{') break
            i++
        }
        return text.subSequence(start, i).toString().trim()
    }
}

/**
 * Lossless folding session manager for Sora Editor 0.23.7.
 *
 * Replaces folded spans in the visible editor buffer with distinct `⟪label#id⟫` placeholders while
 * guaranteeing that [expandAll] ALWAYS reconstructs the exact original Wikitext (including nested
 * folds) for Preview, Diff, Draft persistence, and Publish.
 */
class WikitextFoldManager {

    private var nextId = 1
    private val entries = LinkedHashMap<Int, FoldedRegionEntry>()

    val activeFoldCount: Int get() = entries.size

    fun activeFolds(): List<FoldedRegionEntry> = entries.values.toList()

    fun clear() {
        entries.clear()
        nextId = 1
    }

    /**
     * Folds all non-overlapping `<ref ...>...</ref>` tags in [displayText] in one shot.
     */
    fun foldAllRefs(displayText: String): FoldTransformResult {
        val refs = WikitextBlockScanner.scanBlocks(displayText)
            .filter { it.kind == WikitextBlockKind.REF }
        return foldBlocks(displayText, refs)
    }

    /**
     * Folds a single [block] in [displayText].
     */
    fun foldBlock(displayText: String, block: WikitextFoldableBlock): FoldTransformResult {
        return foldBlocks(displayText, listOf(block))
    }

    private fun foldBlocks(
        displayText: String,
        blocks: List<WikitextFoldableBlock>
    ): FoldTransformResult {
        if (blocks.isEmpty()) return FoldTransformResult(displayText, 0, emptyList())
        // Filter out overlapping ranges, keeping outermost spans
        val sorted = blocks.sortedWith(compareBy<WikitextFoldableBlock> { it.foldStartOffset }.thenByDescending { it.foldEndOffset })
        val nonOverlapping = ArrayList<WikitextFoldableBlock>(sorted.size)
        var lastEnd = -1
        for (b in sorted) {
            if (b.foldStartOffset < 0 || b.foldEndOffset > displayText.length || b.foldEndOffset <= b.foldStartOffset) continue
            if (b.foldStartOffset >= lastEnd) {
                nonOverlapping.add(b)
                lastEnd = b.foldEndOffset
            }
        }
        if (nonOverlapping.isEmpty()) return FoldTransformResult(displayText, 0, emptyList())

        val created = ArrayList<FoldedRegionEntry>(nonOverlapping.size)
        val sb = StringBuilder(displayText.length)
        var cursor = 0
        for (b in nonOverlapping) {
            sb.append(displayText, cursor, b.foldStartOffset)
            val original = displayText.substring(b.foldStartOffset, b.foldEndOffset)
            val entry = allocateEntry(b, original, displayText)
            entries[entry.id] = entry
            created.add(entry)
            sb.append(entry.placeholder)
            cursor = b.foldEndOffset
        }
        sb.append(displayText, cursor, displayText.length)
        return FoldTransformResult(
            newDisplayText = sb.toString(),
            foldedCount = created.size,
            affectedEntries = created
        )
    }

    fun unfoldById(displayText: String, foldId: Int): String {
        val entry = entries[foldId] ?: return displayText
        val idx = displayText.indexOf(entry.placeholder)
        if (idx < 0) {
            entries.remove(foldId)
            return displayText
        }
        entries.remove(foldId)
        return displayText.replaceRange(idx, idx + entry.placeholder.length, entry.originalContent)
    }

    fun unfoldAll(displayText: String): String {
        val expanded = expandAll(displayText)
        entries.clear()
        return expanded
    }

    /**
     * Pure, non-mutating expansion of all active fold placeholders (including nested folds)
     * to guarantee lossless canonical Wikitext for Preview, Diff, Draft, and Publish.
     */
    fun expandAll(displayText: String): String {
        if (entries.isEmpty() || !displayText.contains(FOLD_OPEN)) return displayText
        var current = displayText
        repeat(MAX_NESTED_EXPAND_PASSES) {
            var changed = false
            // Iterate in reverse insertion order so outer folds expand before inner nested folds
            val snapshot = entries.values.toList().asReversed()
            for (entry in snapshot) {
                if (current.contains(entry.placeholder)) {
                    current = current.replace(entry.placeholder, entry.originalContent)
                    changed = true
                }
            }
            if (!changed) return current
        }
        return current
    }

    /**
     * Synchronizes internal fold table with [displayText] (for example, if the user pressed Undo
     * after folding, restoring original text and removing placeholders).
     */
    fun syncWithDisplayText(displayText: String): Int {
        if (entries.isEmpty()) return 0
        // Keep any entry that appears directly in displayText OR inside another still-active entry
        val directlyPresent = entries.values.filter { displayText.contains(it.placeholder) }.map { it.id }.toMutableSet()
        var grew = true
        while (grew) {
            grew = false
            val currentIds = directlyPresent.toList()
            for (id in currentIds) {
                val body = entries[id]?.originalContent ?: continue
                for (candidate in entries.values) {
                    if (candidate.id !in directlyPresent && body.contains(candidate.placeholder)) {
                        directlyPresent.add(candidate.id)
                        grew = true
                    }
                }
            }
        }
        entries.keys.retainAll(directlyPresent)
        return entries.size
    }

    fun findFoldAtOffset(displayText: String, offset: Int): FoldedRegionEntry? {
        if (entries.isEmpty() || offset < 0 || offset > displayText.length) return null
        for (entry in entries.values) {
            var searchFrom = 0
            while (searchFrom < displayText.length) {
                val idx = displayText.indexOf(entry.placeholder, searchFrom)
                if (idx < 0) break
                val end = idx + entry.placeholder.length
                if (offset in idx..end) return entry
                searchFrom = end
            }
        }
        return null
    }

    private fun allocateEntry(
        block: WikitextFoldableBlock,
        original: String,
        existingText: String
    ): FoldedRegionEntry {
        val compactTitle = block.title.replace(FOLD_OPEN, "").replace(FOLD_CLOSE, "").trim().take(18)
        val label = when (block.kind) {
            WikitextBlockKind.REF -> compactTitle.ifBlank { "ref" }
            WikitextBlockKind.SECTION -> "§ ${compactTitle.ifBlank { "章节" }} (${block.lineSpan}行)"
            WikitextBlockKind.TEMPLATE -> "${compactTitle.ifBlank { "模板" }} (${block.lineSpan}行)"
            WikitextBlockKind.TABLE -> "表格 (${block.lineSpan}行)"
        }
        var id = nextId++
        var placeholder = "$FOLD_OPEN$label#$id$FOLD_CLOSE"
        while (existingText.contains(placeholder) || entries.values.any { it.placeholder == placeholder }) {
            id = nextId++
            placeholder = "$FOLD_OPEN$label#$id$FOLD_CLOSE"
        }
        return FoldedRegionEntry(
            id = id,
            kind = block.kind,
            label = label,
            placeholder = placeholder,
            originalContent = original
        )
    }

    companion object {
        const val FOLD_OPEN = "⟪"
        const val FOLD_CLOSE = "⟫"
        private const val MAX_NESTED_EXPAND_PASSES = 16
    }
}
