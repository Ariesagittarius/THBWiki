package cc.thbwiki.reader.ui.components

import androidx.compose.ui.unit.dp
import cc.thbwiki.reader.data.model.WikiBlock
import cc.thbwiki.reader.data.parser.WikiHtmlParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class UiLayoutAndMotionSafetyTest {

    @Test
    fun safeNormalizedFractionGuardsNaNInfinityAndOvershoot() {
        assertEquals(0f, safeNormalizedFraction(Float.NaN), 0.0001f)
        assertEquals(0f, safeNormalizedFraction(Float.NEGATIVE_INFINITY), 0.0001f)
        assertEquals(0f, safeNormalizedFraction(Float.POSITIVE_INFINITY), 0.0001f)
        assertEquals(0f, safeNormalizedFraction(-0.095f), 0.0001f)
        assertEquals(1f, safeNormalizedFraction(1.14f), 0.0001f)
        assertEquals(0.58f, safeNormalizedFraction(0.58f), 0.0001f)

        // Custom range (used by press scale animations)
        assertEquals(0.85f, safeNormalizedFraction(Float.NaN, min = 0.85f, max = 1.08f), 0.0001f)
        assertEquals(0.85f, safeNormalizedFraction(0.50f, min = 0.85f, max = 1.08f), 0.0001f)
        assertEquals(1.08f, safeNormalizedFraction(1.25f, min = 0.85f, max = 1.08f), 0.0001f)
        assertEquals(0.955f, safeNormalizedFraction(0.955f, min = 0.85f, max = 1.08f), 0.0001f)
    }

    @Test
    fun safeNonNegativeDpPreventsSpatialSpringNegativePaddingCrash() {
        // Reproduces underdamped M3E fastSpatialSpec() overshoot when animating 1.dp -> 0.dp
        assertEquals(0.dp, safeNonNegativeDp((-0.095f).dp))
        assertEquals(0.dp, safeNonNegativeDp((-12).dp))
        assertEquals(0.dp, safeNonNegativeDp(Float.NaN.dp))
        assertEquals(0.dp, safeNonNegativeDp(Float.NEGATIVE_INFINITY.dp))
        assertEquals(0.dp, safeNonNegativeDp(Float.POSITIVE_INFINITY.dp))
        assertEquals(16.dp, safeNonNegativeDp(16.dp))
        assertEquals(4.dp, safeNonNegativeDp((-1).dp, min = 4.dp))
        assertEquals(0.dp, safeNonNegativeDp((-1).dp, min = (-2).dp))
    }

    @Test
    fun lyricsPageCollapsibleTrackTableAndLyricsTableParseCleanly() {
        // Mirrors real THBWiki `歌词:ネクロファンタジア` DOM structure:
        // collapsible track-info wikitable (`mw-collapsible`) + bilingual lyrics table (`tt-type-lyrics`).
        val lyricsHtml = """
            <div class="mw-parser-output">
              <table class="wikitable mw-collapsible" style="width:100%">
                <tr><th colspan="2">曲目信息</th></tr>
                <tr><th>原曲</th><td><a href="/ネクロファンタジア">ネクロファンタジア</a></td></tr>
                <tr><th>演唱</th><td>岸田教団&amp;THE明星ロケッツ</td></tr>
              </table>
              <table class="wikitable tt-table tt-type-lyrics">
                <tr><th class="tt-h-ja">日文</th><th class="tt-h-zh">中文</th></tr>
                <tr><td class="tt-ja">境界の向こう側</td><td class="tt-zh">境界的彼方</td></tr>
              </table>
            </div>
        """.trimIndent()

        val parsed = WikiHtmlParser.parseSync(lyricsHtml)
        val collapsibles = parsed.blocks.filterIsInstance<WikiBlock.Collapsible>()
        assertTrue(
            "Expected mw-collapsible table to parse into Collapsible block",
            collapsibles.isNotEmpty()
        )
        assertTrue(
            "Expected Collapsible block to hold nested DataTable block",
            collapsibles.any { c -> c.blocks.any { it is WikiBlock.DataTable } }
        )
        assertTrue(
            "Expected lyrics table to parse into a rendered wiki block",
            parsed.blocks.size >= 2
        )
    }

    @Test
    fun uiPackageContainsZeroActiveIntrinsicSizeQueries() {
        val uiRoot = locateUiSourceRoot()
        assertTrue("Expected UI source root to exist at ${uiRoot.absolutePath}", uiRoot.isDirectory)

        val violations = mutableListOf<String>()
        uiRoot.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .forEach { file ->
                file.readLines().forEachIndexed { idx, rawLine ->
                    val trimmed = rawLine.trim()
                    if (trimmed.startsWith("//") || trimmed.startsWith("*") || trimmed.startsWith("/*")) {
                        return@forEachIndexed
                    }
                    val codePart = rawLine.substringBefore("//")
                    if (codePart.contains("IntrinsicSize.Min") || codePart.contains("IntrinsicSize.Max")) {
                        violations += "${file.relativeTo(uiRoot).path}:${idx + 1}: $trimmed"
                    }
                }
            }

        assertTrue(
            "Found active IntrinsicSize queries in UI layer (risk of SubcomposeLayout crash):\n${violations.joinToString("\n")}",
            violations.isEmpty()
        )
    }

    @Test
    fun memberDirectoryDoesNotPassSpringAnimatedDpIntoPadding() {
        val uiRoot = locateUiSourceRoot()
        val memberScreen = File(uiRoot, "screens/MemberDirectoryScreen.kt")
        assertTrue("Expected MemberDirectoryScreen.kt to exist", memberScreen.isFile)
        val source = memberScreen.readText()
        assertFalse(
            "MemberDirectoryScreen must not animate avatar padding with animateDpAsState (overshoots < 0.dp under fastSpatialSpec)",
            source.contains("animateDpAsState")
        )
    }

    private fun locateUiSourceRoot(): File {
        val candidates = listOf(
            File("src/main/java/cc/thbwiki/reader/ui"),
            File("app/src/main/java/cc/thbwiki/reader/ui")
        )
        return candidates.firstOrNull { it.isDirectory } ?: candidates.first()
    }
}
