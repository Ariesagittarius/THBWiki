package cc.thbwiki.reader.data.editor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure JVM unit tests for [WikitextLineDiff]:
 * - Identical text & CRLF/LF normalization
 * - Pure additions & pure deletions
 * - Localized edits with accurate 1-based line numbers & context windows
 * - Distant edits splitting into multiple grouped hunks for `SegmentedListItem` rendering
 */
class WikitextLineDiffTest {

    @Test
    fun identicalTextsAndLineEndingVariantsProduceNoChanges() {
        val sample = "== 简介 ==\n'''博丽灵梦'''是[[博丽神社]]的巫女。\n{{人物信息|名称=博丽灵梦}}"
        val same = WikitextLineDiff.compute(sample, sample)
        assertFalse(same.hasChanges)
        assertEquals(0, same.addedCount)
        assertEquals(0, same.removedCount)
        assertTrue(same.hunks.isEmpty())

        val crlf = sample.replace("\n", "\r\n")
        val normalized = WikitextLineDiff.compute(sample, crlf)
        assertFalse(normalized.hasChanges)
        assertTrue(normalized.hunks.isEmpty())
    }

    @Test
    fun pureInsertionAndPureDeletionComputeAccurateCountsAndLineNumbers() {
        val inserted = WikitextLineDiff.compute(
            original = "",
            modified = "__LYRICS__\nja=幻想の空へ\nzh=飞向幻想的天空"
        )
        assertTrue(inserted.hasChanges)
        assertEquals(3, inserted.addedCount)
        assertEquals(0, inserted.removedCount)
        assertEquals(1, inserted.hunks.size)
        val lines = inserted.hunks[0].lines
        assertEquals(listOf(1, 2, 3), lines.map { it.newLineNumber })
        assertTrue(lines.all { it.oldLineNumber == null && it.type == DiffLineType.ADDED })

        val deleted = WikitextLineDiff.compute(
            original = "行1\n行2",
            modified = ""
        )
        assertTrue(deleted.hasChanges)
        assertEquals(0, deleted.addedCount)
        assertEquals(2, deleted.removedCount)
        assertEquals(1, deleted.hunks.size)
        assertEquals(listOf(1, 2), deleted.hunks[0].lines.map { it.oldLineNumber })
        assertTrue(deleted.hunks[0].lines.all { it.newLineNumber == null && it.type == DiffLineType.REMOVED })
    }

    @Test
    fun localizedReplacementEmitsRemovedBeforeAddedWithContextWindow() {
        val before = """
            == 能力 ==
            主要在空中飞翔程度的能力
            * 初次登场于[[东方灵异传]]
            * 居住在[[博丽神社]]
            <!-- 注释 -->
        """.trimIndent()

        val after = """
            == 能力 ==
            主要在空中飞翔程度的能力
            * 初次登场于[[东方红魔乡]]<ref>官方新作起点</ref>
            * 居住在[[博丽神社]]
            <!-- 注释 -->
        """.trimIndent()

        val diff = WikitextLineDiff.compute(before, after, contextLines = 1)
        assertTrue(diff.hasChanges)
        assertEquals(1, diff.removedCount)
        assertEquals(1, diff.addedCount)
        assertEquals(1, diff.hunks.size)

        val hunk = diff.hunks[0]
        assertEquals(2, hunk.oldStart)
        assertEquals(2, hunk.newStart)
        assertEquals(3, hunk.oldCount)
        assertEquals(3, hunk.newCount)
        assertEquals("@@ -2,3 +2,3 @@", hunk.headerLabel)

        assertEquals(DiffLineType.CONTEXT, hunk.lines[0].type)
        assertEquals(2, hunk.lines[0].oldLineNumber)
        assertEquals(2, hunk.lines[0].newLineNumber)

        assertEquals(DiffLineType.REMOVED, hunk.lines[1].type)
        assertEquals(3, hunk.lines[1].oldLineNumber)
        assertNull(hunk.lines[1].newLineNumber)
        assertTrue(hunk.lines[1].text.contains("东方灵异传"))

        assertEquals(DiffLineType.ADDED, hunk.lines[2].type)
        assertNull(hunk.lines[2].oldLineNumber)
        assertEquals(3, hunk.lines[2].newLineNumber)
        assertTrue(hunk.lines[2].text.contains("东方红魔乡"))

        assertEquals(DiffLineType.CONTEXT, hunk.lines[3].type)
        assertEquals(4, hunk.lines[3].oldLineNumber)
        assertEquals(4, hunk.lines[3].newLineNumber)
    }

    @Test
    fun distantEditsSplitIntoDistinctHunks() {
        val originalLines = (1..20).map { "第 $it 行原始正文" }
        val modifiedLines = originalLines.toMutableList().apply {
            this[1] = "第 2 行已修订"
            this[17] = "第 18 行已修订"
            add(18, "第 18.5 行新增补充")
        }

        val diff = WikitextLineDiff.compute(
            original = originalLines.joinToString("\n"),
            modified = modifiedLines.joinToString("\n"),
            contextLines = 2
        )
        assertTrue(diff.hasChanges)
        assertEquals(3, diff.addedCount)
        assertEquals(2, diff.removedCount)
        assertEquals(2, diff.hunks.size)

        val firstHunk = diff.hunks[0]
        assertEquals(1, firstHunk.oldStart)
        assertTrue(firstHunk.lines.any { it.type == DiffLineType.REMOVED && it.oldLineNumber == 2 })
        assertTrue(firstHunk.lines.any { it.type == DiffLineType.ADDED && it.newLineNumber == 2 })

        val secondHunk = diff.hunks[1]
        assertEquals(16, secondHunk.oldStart)
        assertEquals(16, secondHunk.newStart)
        assertTrue(secondHunk.lines.any { it.type == DiffLineType.ADDED && it.text.contains("18.5") })
    }
}
