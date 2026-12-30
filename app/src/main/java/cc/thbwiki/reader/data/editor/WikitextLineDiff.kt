package cc.thbwiki.reader.data.editor

import androidx.compose.runtime.Immutable

enum class DiffLineType {
    CONTEXT,
    ADDED,
    REMOVED
}

@Immutable
data class DiffInlineSpan(
    val text: String,
    val isChanged: Boolean
)

@Immutable
data class DiffLine(
    val type: DiffLineType,
    val oldLineNumber: Int?,
    val newLineNumber: Int?,
    val text: String,
    val inlineSpans: List<DiffInlineSpan> = emptyList()
)

@Immutable
data class DiffHunk(
    val oldStart: Int,
    val oldCount: Int,
    val newStart: Int,
    val newCount: Int,
    val lines: List<DiffLine>
) {
    val headerLabel: String
        get() = "@@ -$oldStart,$oldCount +$newStart,$newCount @@"
}

/**
 * Unchanged lines collapsed before [beforeHunkIndex] (where `beforeHunkIndex == hunks.size`
 * represents trailing unchanged lines after the final hunk).
 */
@Immutable
data class DiffCollapsedGap(
    val id: String,
    val beforeHunkIndex: Int,
    val oldStartLine: Int,
    val newStartLine: Int,
    val lines: List<DiffLine>
) {
    val lineCount: Int
        get() = lines.size
}

@Immutable
data class WikitextDiffResult(
    val hunks: List<DiffHunk>,
    val addedCount: Int,
    val removedCount: Int,
    val collapsedGaps: List<DiffCollapsedGap> = emptyList()
) {
    val hasChanges: Boolean
        get() = addedCount > 0 || removedCount > 0
}

/**
 * Pure Kotlin single-hunk revert helper. Restores [hunkIndex] back to [originalText] while
 * leaving every unchanged line and every other diff hunk in [currentText] bit-for-bit intact.
 */
fun revertDiffHunk(
    originalText: String,
    currentText: String,
    hunkIndex: Int,
    contextLines: Int = 2
): String = WikitextLineDiff.revertDiffHunk(
    originalText = originalText,
    currentText = currentText,
    hunkIndex = hunkIndex,
    contextLines = contextLines
)

/**
 * Pure Kotlin line- and inline-level diff engine for Wikitext editing preview.
 *
 * Strategy:
 * 1. Normalizes line endings (`\r\n` / `\r` -> `\n`) and trims identical prefix/suffix lines
 *    so localized edits in long pages run in O(changed^2) time and near-zero memory.
 * 2. Computes an exact LCS alignment when the changed middle window fits within
 *    [MAX_EXACT_DP_CELLS]; falls back to a bounded anchor-matching diff for giant pastes so
 *    memory stays strictly bounded.
 * 3. Collapses unchanged context lines into readable hunks with [contextLines] surrounding
 *    each change, emitting [DiffCollapsedGap] records for expandable unchanged sections.
 * 4. Computes word/character inline highlight spans for paired REMOVED/ADDED lines with strict
 *    length & DP-cell guards so ultra-long lines never stall the UI.
 */
object WikitextLineDiff {

    private const val MAX_EXACT_DP_CELLS = 1_200_000L
    internal const val MAX_INLINE_LINE_CHARS = 1_600
    private const val MAX_INLINE_DP_CELLS = 64_000

    fun compute(
        original: String,
        modified: String,
        contextLines: Int = 2
    ): WikitextDiffResult {
        val oldNorm = normalizeLines(original)
        val newNorm = normalizeLines(modified)

        if (oldNorm == newNorm) {
            return WikitextDiffResult(emptyList(), addedCount = 0, removedCount = 0)
        }

        val fullOps = computeFullLineOps(oldNorm, newNorm)
        var added = 0
        var removed = 0
        for (op in fullOps) {
            when (op.type) {
                DiffLineType.ADDED -> added++
                DiffLineType.REMOVED -> removed++
                DiffLineType.CONTEXT -> Unit
            }
        }
        if (added == 0 && removed == 0) {
            return WikitextDiffResult(emptyList(), addedCount = 0, removedCount = 0)
        }

        val safeContext = contextLines.coerceAtLeast(0)
        val ranges = computeHunkRanges(fullOps, safeContext)
        val hunks = ranges.map { range ->
            val rawSlice = fullOps.subList(range.first, range.last + 1).toList()
            val decoratedSlice = decorateWithInlineDiffSpans(rawSlice)
            val oldStart = decoratedSlice.firstNotNullOfOrNull { it.oldLineNumber } ?: 1
            val newStart = decoratedSlice.firstNotNullOfOrNull { it.newLineNumber } ?: 1
            val oldCount = decoratedSlice.count { it.type != DiffLineType.ADDED }
            val newCount = decoratedSlice.count { it.type != DiffLineType.REMOVED }
            DiffHunk(
                oldStart = oldStart,
                oldCount = oldCount,
                newStart = newStart,
                newCount = newCount,
                lines = decoratedSlice
            )
        }
        val gaps = buildCollapsedGaps(fullOps, ranges)
        return WikitextDiffResult(
            hunks = hunks,
            addedCount = added,
            removedCount = removed,
            collapsedGaps = gaps
        )
    }

    /**
     * Precisely reverts only the diff hunk at [hunkIndex] (computed with [contextLines]) back to
     * [originalText], keeping every other hunk and unchanged line from [currentText] untouched.
     */
    fun revertDiffHunk(
        originalText: String,
        currentText: String,
        hunkIndex: Int,
        contextLines: Int = 2
    ): String {
        if (hunkIndex < 0) return currentText
        val oldNorm = normalizeLines(originalText)
        val newNorm = normalizeLines(currentText)
        if (oldNorm == newNorm) return currentText

        val fullOps = computeFullLineOps(oldNorm, newNorm)
        val ranges = computeHunkRanges(fullOps, contextLines.coerceAtLeast(0))
        if (hunkIndex !in ranges.indices) return currentText

        val targetRange = ranges[hunkIndex]
        val resultLines = ArrayList<String>(maxOf(oldNorm.size, newNorm.size))
        for (idx in fullOps.indices) {
            val op = fullOps[idx]
            if (idx in targetRange) {
                if (op.type != DiffLineType.ADDED) {
                    resultLines.add(op.text)
                }
            } else {
                if (op.type != DiffLineType.REMOVED) {
                    resultLines.add(op.text)
                }
            }
        }
        if (resultLines.isEmpty()) return ""
        val lineSep = if (currentText.contains("\r\n") || (currentText.isEmpty() && originalText.contains("\r\n"))) {
            "\r\n"
        } else {
            "\n"
        }
        return resultLines.joinToString(lineSep)
    }

    /**
     * Computes word/character-level inline diff highlight spans for a paired removed/added line.
     *
     * - Tokenizes CJK characters individually, ASCII identifiers/numbers as words, whitespace runs,
     *   and punctuation/Wikitext delimiters cleanly.
     * - Guards against pathological super-long lines via [MAX_INLINE_LINE_CHARS] and
     *   [MAX_INLINE_DP_CELLS], falling back to fast O(N) prefix/suffix diffing when exceeded.
     */
    fun computeInlineDiff(
        removedText: String,
        addedText: String
    ): Pair<List<DiffInlineSpan>, List<DiffInlineSpan>> {
        if (removedText == addedText) {
            val unchanged = if (removedText.isEmpty()) emptyList() else listOf(DiffInlineSpan(removedText, false))
            return unchanged to unchanged
        }
        if (removedText.isEmpty()) {
            return emptyList<DiffInlineSpan>() to listOf(DiffInlineSpan(addedText, true))
        }
        if (addedText.isEmpty()) {
            return listOf(DiffInlineSpan(removedText, true)) to emptyList()
        }

        // Fast O(N) guard for ultra-long lines
        if (removedText.length > MAX_INLINE_LINE_CHARS || addedText.length > MAX_INLINE_LINE_CHARS) {
            return computePrefixSuffixInlineDiff(removedText, addedText)
        }

        val oldTokens = tokenizeForInlineDiff(removedText)
        val newTokens = tokenizeForInlineDiff(addedText)

        var prefixLen = 0
        val minTokens = minOf(oldTokens.size, newTokens.size)
        while (prefixLen < minTokens && oldTokens[prefixLen] == newTokens[prefixLen]) {
            prefixLen++
        }
        var suffixLen = 0
        val maxSuffix = minTokens - prefixLen
        while (
            suffixLen < maxSuffix &&
            oldTokens[oldTokens.size - 1 - suffixLen] == newTokens[newTokens.size - 1 - suffixLen]
        ) {
            suffixLen++
        }

        val midOld = oldTokens.subList(prefixLen, oldTokens.size - suffixLen)
        val midNew = newTokens.subList(prefixLen, newTokens.size - suffixLen)

        if (midOld.size.toLong() * midNew.size.toLong() > MAX_INLINE_DP_CELLS) {
            val prefixStr = oldTokens.subList(0, prefixLen).joinToString("")
            val suffixStr = oldTokens.subList(oldTokens.size - suffixLen, oldTokens.size).joinToString("")
            val midOldStr = midOld.joinToString("")
            val midNewStr = midNew.joinToString("")
            return buildSimpleSpans(prefixStr, midOldStr, suffixStr) to
                buildSimpleSpans(prefixStr, midNewStr, suffixStr)
        }

        val m = midOld.size
        val n = midNew.size
        val stride = n + 1
        val dp = IntArray((m + 1) * stride)
        for (i in m - 1 downTo 0) {
            val row = i * stride
            val nextRow = (i + 1) * stride
            val tok = midOld[i]
            for (j in n - 1 downTo 0) {
                dp[row + j] = if (tok == midNew[j]) {
                    dp[nextRow + j + 1] + 1
                } else {
                    maxOf(dp[nextRow + j], dp[row + j + 1])
                }
            }
        }

        val removedSpans = ArrayList<DiffInlineSpan>(oldTokens.size)
        val addedSpans = ArrayList<DiffInlineSpan>(newTokens.size)

        if (prefixLen > 0) {
            val prefixStr = oldTokens.subList(0, prefixLen).joinToString("")
            removedSpans.add(DiffInlineSpan(prefixStr, false))
            addedSpans.add(DiffInlineSpan(prefixStr, false))
        }

        var i = 0
        var j = 0
        while (i < m && j < n) {
            when {
                midOld[i] == midNew[j] -> {
                    removedSpans.add(DiffInlineSpan(midOld[i], false))
                    addedSpans.add(DiffInlineSpan(midNew[j], false))
                    i++
                    j++
                }
                dp[(i + 1) * stride + j] >= dp[i * stride + j + 1] -> {
                    removedSpans.add(DiffInlineSpan(midOld[i], true))
                    i++
                }
                else -> {
                    addedSpans.add(DiffInlineSpan(midNew[j], true))
                    j++
                }
            }
        }
        while (i < m) {
            removedSpans.add(DiffInlineSpan(midOld[i++], true))
        }
        while (j < n) {
            addedSpans.add(DiffInlineSpan(midNew[j++], true))
        }

        if (suffixLen > 0) {
            val suffixStr = oldTokens.subList(oldTokens.size - suffixLen, oldTokens.size).joinToString("")
            removedSpans.add(DiffInlineSpan(suffixStr, false))
            addedSpans.add(DiffInlineSpan(suffixStr, false))
        }

        return coalesceInlineSpans(removedSpans) to coalesceInlineSpans(addedSpans)
    }

    internal fun normalizeLines(text: String): List<String> {
        if (text.isEmpty()) return emptyList()
        return text.replace("\r\n", "\n").replace('\r', '\n').split('\n')
    }

    private fun computePrefixSuffixInlineDiff(
        removedText: String,
        addedText: String
    ): Pair<List<DiffInlineSpan>, List<DiffInlineSpan>> {
        val minLen = minOf(removedText.length, addedText.length)
        var prefix = 0
        while (prefix < minLen && removedText[prefix] == addedText[prefix]) {
            prefix++
        }
        // Avoid splitting a UTF-16 surrogate pair
        if (prefix > 0 && prefix < minLen && removedText[prefix - 1].isHighSurrogate()) {
            prefix--
        }
        var suffix = 0
        val maxSuffix = minLen - prefix
        while (
            suffix < maxSuffix &&
            removedText[removedText.length - 1 - suffix] == addedText[addedText.length - 1 - suffix]
        ) {
            suffix++
        }
        if (suffix > 0 && suffix < maxSuffix &&
            removedText[removedText.length - suffix].isLowSurrogate()
        ) {
            suffix--
        }
        val prefixStr = removedText.substring(0, prefix)
        val removedMid = removedText.substring(prefix, removedText.length - suffix)
        val addedMid = addedText.substring(prefix, addedText.length - suffix)
        val suffixStr = removedText.substring(removedText.length - suffix)
        return buildSimpleSpans(prefixStr, removedMid, suffixStr) to
            buildSimpleSpans(prefixStr, addedMid, suffixStr)
    }

    private fun buildSimpleSpans(
        prefix: String,
        changedMid: String,
        suffix: String
    ): List<DiffInlineSpan> {
        val out = ArrayList<DiffInlineSpan>(3)
        if (prefix.isNotEmpty()) out.add(DiffInlineSpan(prefix, false))
        if (changedMid.isNotEmpty()) out.add(DiffInlineSpan(changedMid, true))
        if (suffix.isNotEmpty()) out.add(DiffInlineSpan(suffix, false))
        return out
    }

    private fun tokenizeForInlineDiff(text: String): List<String> {
        val tokens = ArrayList<String>(text.length.coerceAtMost(256))
        var i = 0
        val len = text.length
        while (i < len) {
            val c = text[i]
            when {
                c.isHighSurrogate() && i + 1 < len && text[i + 1].isLowSurrogate() -> {
                    tokens.add(text.substring(i, i + 2))
                    i += 2
                }
                c == ' ' || c == '\t' -> {
                    val start = i
                    while (i < len && (text[i] == ' ' || text[i] == '\t')) i++
                    tokens.add(text.substring(start, i))
                }
                isAsciiWordChar(c) -> {
                    val start = i
                    while (i < len && isAsciiWordChar(text[i])) i++
                    tokens.add(text.substring(start, i))
                }
                else -> {
                    tokens.add(c.toString())
                    i++
                }
            }
        }
        return tokens
    }

    private fun isAsciiWordChar(c: Char): Boolean =
        (c in 'a'..'z') || (c in 'A'..'Z') || (c in '0'..'9') || c == '_'

    private fun coalesceInlineSpans(raw: List<DiffInlineSpan>): List<DiffInlineSpan> {
        if (raw.isEmpty()) return emptyList()
        val merged = ArrayList<DiffInlineSpan>(raw.size)
        for (span in raw) {
            if (span.text.isEmpty()) continue
            val last = merged.lastOrNull()
            if (last != null && last.isChanged == span.isChanged) {
                merged[merged.lastIndex] = last.copy(text = last.text + span.text)
            } else {
                merged.add(span)
            }
        }
        return merged
    }

    private fun decorateWithInlineDiffSpans(lines: List<DiffLine>): List<DiffLine> {
        val out = lines.toMutableList()
        var i = 0
        while (i < out.size) {
            if (out[i].type != DiffLineType.REMOVED) {
                i++
                continue
            }
            val remStart = i
            while (i < out.size && out[i].type == DiffLineType.REMOVED) i++
            val remEnd = i
            val addStart = i
            while (i < out.size && out[i].type == DiffLineType.ADDED) i++
            val addEnd = i

            val pairCount = minOf(remEnd - remStart, addEnd - addStart)
            for (k in 0 until pairCount) {
                val remLine = out[remStart + k]
                val addLine = out[addStart + k]
                val (remSpans, addSpans) = computeInlineDiff(remLine.text, addLine.text)
                out[remStart + k] = remLine.copy(inlineSpans = remSpans)
                out[addStart + k] = addLine.copy(inlineSpans = addSpans)
            }
        }
        return out
    }

    private fun computeFullLineOps(oldLines: List<String>, newLines: List<String>): List<DiffLine> {
        val oldSize = oldLines.size
        val newSize = newLines.size

        // 1. Common prefix
        var prefixLen = 0
        val minSize = minOf(oldSize, newSize)
        while (prefixLen < minSize && oldLines[prefixLen] == newLines[prefixLen]) {
            prefixLen++
        }

        // 2. Common suffix (not overlapping prefix)
        var suffixLen = 0
        val maxSuffix = minSize - prefixLen
        while (
            suffixLen < maxSuffix &&
            oldLines[oldSize - 1 - suffixLen] == newLines[newSize - 1 - suffixLen]
        ) {
            suffixLen++
        }

        val result = ArrayList<DiffLine>(oldSize + newSize)
        for (i in 0 until prefixLen) {
            result.add(
                DiffLine(
                    type = DiffLineType.CONTEXT,
                    oldLineNumber = i + 1,
                    newLineNumber = i + 1,
                    text = oldLines[i]
                )
            )
        }

        val midOld = oldLines.subList(prefixLen, oldSize - suffixLen)
        val midNew = newLines.subList(prefixLen, newSize - suffixLen)
        val midOps = when {
            midOld.isEmpty() -> midNew.mapIndexed { idx, line ->
                DiffLine(
                    type = DiffLineType.ADDED,
                    oldLineNumber = null,
                    newLineNumber = prefixLen + idx + 1,
                    text = line
                )
            }
            midNew.isEmpty() -> midOld.mapIndexed { idx, line ->
                DiffLine(
                    type = DiffLineType.REMOVED,
                    oldLineNumber = prefixLen + idx + 1,
                    newLineNumber = null,
                    text = line
                )
            }
            midOld.size.toLong() * midNew.size.toLong() <= MAX_EXACT_DP_CELLS -> {
                diffMiddleExactLcs(
                    oldSlice = midOld,
                    newSlice = midNew,
                    oldOffset = prefixLen,
                    newOffset = prefixLen
                )
            }
            else -> {
                diffMiddleBoundedGreedy(
                    oldSlice = midOld,
                    newSlice = midNew,
                    oldOffset = prefixLen,
                    newOffset = prefixLen
                )
            }
        }
        result.addAll(midOps)

        val oldSuffixStart = oldSize - suffixLen
        val newSuffixStart = newSize - suffixLen
        for (i in 0 until suffixLen) {
            result.add(
                DiffLine(
                    type = DiffLineType.CONTEXT,
                    oldLineNumber = oldSuffixStart + i + 1,
                    newLineNumber = newSuffixStart + i + 1,
                    text = oldLines[oldSuffixStart + i]
                )
            )
        }
        return result
    }

    private fun diffMiddleExactLcs(
        oldSlice: List<String>,
        newSlice: List<String>,
        oldOffset: Int,
        newOffset: Int
    ): List<DiffLine> {
        val m = oldSlice.size
        val n = newSlice.size
        val stride = n + 1
        val dp = IntArray((m + 1) * stride)

        for (i in m - 1 downTo 0) {
            val row = i * stride
            val nextRow = (i + 1) * stride
            val oldLine = oldSlice[i]
            for (j in n - 1 downTo 0) {
                dp[row + j] = if (oldLine == newSlice[j]) {
                    dp[nextRow + j + 1] + 1
                } else {
                    maxOf(dp[nextRow + j], dp[row + j + 1])
                }
            }
        }

        val ops = ArrayList<DiffLine>(m + n)
        var i = 0
        var j = 0
        while (i < m && j < n) {
            when {
                oldSlice[i] == newSlice[j] -> {
                    ops.add(
                        DiffLine(
                            type = DiffLineType.CONTEXT,
                            oldLineNumber = oldOffset + i + 1,
                            newLineNumber = newOffset + j + 1,
                            text = oldSlice[i]
                        )
                    )
                    i++
                    j++
                }
                dp[(i + 1) * stride + j] >= dp[i * stride + j + 1] -> {
                    ops.add(
                        DiffLine(
                            type = DiffLineType.REMOVED,
                            oldLineNumber = oldOffset + i + 1,
                            newLineNumber = null,
                            text = oldSlice[i]
                        )
                    )
                    i++
                }
                else -> {
                    ops.add(
                        DiffLine(
                            type = DiffLineType.ADDED,
                            oldLineNumber = null,
                            newLineNumber = newOffset + j + 1,
                            text = newSlice[j]
                        )
                    )
                    j++
                }
            }
        }
        while (i < m) {
            ops.add(
                DiffLine(
                    type = DiffLineType.REMOVED,
                    oldLineNumber = oldOffset + i + 1,
                    newLineNumber = null,
                    text = oldSlice[i]
                )
            )
            i++
        }
        while (j < n) {
            ops.add(
                DiffLine(
                    type = DiffLineType.ADDED,
                    oldLineNumber = null,
                    newLineNumber = newOffset + j + 1,
                    text = newSlice[j]
                )
            )
            j++
        }
        return ops
    }

    private fun diffMiddleBoundedGreedy(
        oldSlice: List<String>,
        newSlice: List<String>,
        oldOffset: Int,
        newOffset: Int
    ): List<DiffLine> {
        val indexByLine = HashMap<String, ArrayDeque<Int>>(newSlice.size * 2)
        newSlice.forEachIndexed { idx, line ->
            indexByLine.getOrPut(line) { ArrayDeque() }.addLast(idx)
        }
        val ops = ArrayList<DiffLine>(oldSlice.size + newSlice.size)
        var i = 0
        var j = 0
        while (i < oldSlice.size && j < newSlice.size) {
            if (oldSlice[i] == newSlice[j]) {
                ops.add(
                    DiffLine(
                        type = DiffLineType.CONTEXT,
                        oldLineNumber = oldOffset + i + 1,
                        newLineNumber = newOffset + j + 1,
                        text = oldSlice[i]
                    )
                )
                i++
                j++
                continue
            }
            val candidates = indexByLine[oldSlice[i]]
            while (candidates != null && candidates.isNotEmpty() && candidates.first() < j) {
                candidates.removeFirst()
            }
            val nextMatchJ = candidates?.firstOrNull()
            if (nextMatchJ != null && nextMatchJ - j <= 32) {
                while (j < nextMatchJ) {
                    ops.add(
                        DiffLine(
                            type = DiffLineType.ADDED,
                            oldLineNumber = null,
                            newLineNumber = newOffset + j + 1,
                            text = newSlice[j]
                        )
                    )
                    j++
                }
            } else {
                ops.add(
                    DiffLine(
                        type = DiffLineType.REMOVED,
                        oldLineNumber = oldOffset + i + 1,
                        newLineNumber = null,
                        text = oldSlice[i]
                    )
                )
                i++
            }
        }
        while (i < oldSlice.size) {
            ops.add(
                DiffLine(
                    type = DiffLineType.REMOVED,
                    oldLineNumber = oldOffset + i + 1,
                    newLineNumber = null,
                    text = oldSlice[i]
                )
            )
            i++
        }
        while (j < newSlice.size) {
            ops.add(
                DiffLine(
                    type = DiffLineType.ADDED,
                    oldLineNumber = null,
                    newLineNumber = newOffset + j + 1,
                    text = newSlice[j]
                )
            )
            j++
        }
        return ops
    }

    private fun computeHunkRanges(allOps: List<DiffLine>, contextLines: Int): List<IntRange> {
        val changeIndices = ArrayList<Int>()
        allOps.forEachIndexed { idx, op ->
            if (op.type != DiffLineType.CONTEXT) changeIndices.add(idx)
        }
        if (changeIndices.isEmpty()) return emptyList()

        val ranges = ArrayList<IntRange>()
        var curStart = (changeIndices[0] - contextLines).coerceAtLeast(0)
        var curEnd = (changeIndices[0] + contextLines).coerceAtMost(allOps.lastIndex)

        for (k in 1 until changeIndices.size) {
            val nextStart = (changeIndices[k] - contextLines).coerceAtLeast(0)
            val nextEnd = (changeIndices[k] + contextLines).coerceAtMost(allOps.lastIndex)
            if (nextStart <= curEnd + 1) {
                curEnd = maxOf(curEnd, nextEnd)
            } else {
                ranges.add(curStart..curEnd)
                curStart = nextStart
                curEnd = nextEnd
            }
        }
        ranges.add(curStart..curEnd)
        return ranges
    }

    private fun buildCollapsedGaps(
        allOps: List<DiffLine>,
        ranges: List<IntRange>
    ): List<DiffCollapsedGap> {
        if (ranges.isEmpty() || allOps.isEmpty()) return emptyList()
        val gaps = ArrayList<DiffCollapsedGap>(ranges.size + 1)
        var cursor = 0
        ranges.forEachIndexed { hunkIdx, range ->
            if (range.first > cursor) {
                val slice = allOps.subList(cursor, range.first).toList()
                val oldStart = slice.firstNotNullOfOrNull { it.oldLineNumber } ?: 1
                val newStart = slice.firstNotNullOfOrNull { it.newLineNumber } ?: 1
                gaps.add(
                    DiffCollapsedGap(
                        id = "gap_${hunkIdx}_${oldStart}_${slice.size}",
                        beforeHunkIndex = hunkIdx,
                        oldStartLine = oldStart,
                        newStartLine = newStart,
                        lines = slice
                    )
                )
            }
            cursor = range.last + 1
        }
        if (cursor < allOps.size) {
            val slice = allOps.subList(cursor, allOps.size).toList()
            val oldStart = slice.firstNotNullOfOrNull { it.oldLineNumber } ?: 1
            val newStart = slice.firstNotNullOfOrNull { it.newLineNumber } ?: 1
            gaps.add(
                DiffCollapsedGap(
                    id = "gap_${ranges.size}_${oldStart}_${slice.size}",
                    beforeHunkIndex = ranges.size,
                    oldStartLine = oldStart,
                    newStartLine = newStart,
                    lines = slice
                )
            )
        }
        return gaps
    }
}
