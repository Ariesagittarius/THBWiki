package cc.thbwiki.reader.data.editor

import androidx.compose.runtime.Immutable

enum class DiffLineType {
    CONTEXT,
    ADDED,
    REMOVED
}

@Immutable
data class DiffLine(
    val type: DiffLineType,
    val oldLineNumber: Int?,
    val newLineNumber: Int?,
    val text: String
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

@Immutable
data class WikitextDiffResult(
    val hunks: List<DiffHunk>,
    val addedCount: Int,
    val removedCount: Int
) {
    val hasChanges: Boolean
        get() = addedCount > 0 || removedCount > 0
}

/**
 * Pure Kotlin line-level diff engine for Wikitext editing preview.
 *
 * Strategy:
 * 1. Normalizes line endings (`\r\n` / `\r` -> `\n`) and trims identical prefix/suffix lines
 *    so localized edits in long pages run in O(changed^2) time and near-zero memory.
 * 2. Computes an exact LCS alignment when the changed middle window fits within
 *    [MAX_EXACT_DP_CELLS]; falls back to a bounded anchor-matching diff for giant pastes so
 *    memory stays strictly bounded.
 * 3. Collapses unchanged context lines into readable hunks with [contextLines] surrounding
 *    each change for grouped MD3E `SegmentedListItem` rendering.
 */
object WikitextLineDiff {

    private const val MAX_EXACT_DP_CELLS = 1_200_000L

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

        val hunks = buildHunks(fullOps, contextLines.coerceAtLeast(0))
        return WikitextDiffResult(
            hunks = hunks,
            addedCount = added,
            removedCount = removed
        )
    }

    internal fun normalizeLines(text: String): List<String> {
        if (text.isEmpty()) return emptyList()
        return text.replace("\r\n", "\n").replace('\r', '\n').split('\n')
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
        // Flat IntArray avoids allocating thousands of row arrays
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
                // Prefer emitting REMOVED before ADDED for natural git-like replacement blocks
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

    private fun buildHunks(allOps: List<DiffLine>, contextLines: Int): List<DiffHunk> {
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

        return ranges.map { range ->
            val slice = allOps.subList(range.first, range.last + 1).toList()
            val oldStart = slice.firstNotNullOfOrNull { it.oldLineNumber } ?: 1
            val newStart = slice.firstNotNullOfOrNull { it.newLineNumber } ?: 1
            val oldCount = slice.count { it.type != DiffLineType.ADDED }
            val newCount = slice.count { it.type != DiffLineType.REMOVED }
            DiffHunk(
                oldStart = oldStart,
                oldCount = oldCount,
                newStart = newStart,
                newCount = newCount,
                lines = slice
            )
        }
    }
}
