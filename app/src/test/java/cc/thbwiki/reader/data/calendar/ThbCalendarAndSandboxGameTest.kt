package cc.thbwiki.reader.data.calendar

import cc.thbwiki.reader.data.model.WikiBlock
import cc.thbwiki.reader.data.parser.WikiHtmlParser
import cc.thbwiki.reader.ui.components.plugins.SandboxWebGamePlugin
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class ThbCalendarAndSandboxGameTest {

    @Test
    fun `ThbCalendarRepository parses real calendar api json and extracts wiki targets`() {
        val sampleJson = """
            {
              "results": [
                {
                  "id": "Anime Market#ev-3",
                  "startStr": "2026-05-01",
                  "endStr": "2026-05-02",
                  "title": "Anime Market 03",
                  "desc": "Anime Market 03 于 上海市 国家会展中心 举办",
                  "url": "https://thwiki.cc/Anime_Market#ev-3",
                  "type": ["展会"]
                },
                {
                  "id": "ZUN#ev-1",
                  "startStr": "2026-05-05",
                  "endStr": "2026-05-05",
                  "title": "ZUN 广播",
                  "desc": "官方放送",
                  "url": "https://thwiki.cc/ZUN",
                  "type": ["ZUN", "连载"]
                }
              ]
            }
        """.trimIndent()

        val events = ThbCalendarRepository.parseEventsJson(sampleJson)
        assertEquals(2, events.size)

        val expo = events[0]
        assertEquals(ThbCalendarCategory.EXHIBITION, expo.category)
        assertTrue(expo.isMultiDay)
        assertTrue(expo.coversDate(LocalDate.of(2026, 5, 2)))
        assertEquals("Anime Market#ev-3", expo.wikiTarget)

        val official = events[1]
        assertEquals(ThbCalendarCategory.OFFICIAL, official.category)
        assertEquals("ZUN", official.wikiTarget)
    }

    @Test
    fun `WikiHtmlParser emits native ThbCalendar block for app-calendar widget`() = runBlocking {
        val html = """
            <div class="mw-parser-output">
              <p><div class="app-calendar"></div></p>
            </div>
        """.trimIndent()
        val parsed = WikiHtmlParser.parse(html)
        val allBlocks = parsed.leadBlocks + parsed.sections.flatMap { it.blocks }
        assertTrue(allBlocks.any { it is WikiBlock.ThbCalendar })
    }

    @Test
    fun `SandboxWebGamePlugin parses 9x9 bgcolor board and 6 urlget control links`() = runBlocking {
        val rowEmpty = "<tr>" + "<td>　</td>".repeat(9) + "</tr>"
        val rowMid = "<tr><td>　</td><td>　</td><td bgcolor=\"red\">　</td><td bgcolor=\"yellow\">　</td>" +
            "<td bgcolor=\"blue\"><center><font color=\"white\">↑</font></center></td>" +
            "<td bgcolor=\"yellow\">　</td><td>　</td><td>　</td><td>　</td></tr>"
        val html = """
            <div class="mw-parser-output">
              <p>
                <span class="plainlinks"><a class="external text" href="https://thwiki.cc/index.php?title=%E6%B2%99%E7%9B%92/%E7%BD%91%E9%A1%B5%E6%B8%B8%E6%88%8F&amp;start=1&amp;x=0&amp;y=1&amp;ena=38&amp;dir=4">↑</a></span>
                <span class="plainlinks"><a class="external text" href="https://thwiki.cc/index.php?title=%E6%B2%99%E7%9B%92/%E7%BD%91%E9%A1%B5%E6%B8%B8%E6%88%8F&amp;start=1&amp;x=-1&amp;y=0&amp;ena=38&amp;dir=3">←</a></span>
                <span class="plainlinks"><a class="external text" href="https://thwiki.cc/index.php?title=%E6%B2%99%E7%9B%92/%E7%BD%91%E9%A1%B5%E6%B8%B8%E6%88%8F&amp;start=1&amp;x=1&amp;y=0&amp;ena=38&amp;dir=1">→</a></span>
                <span class="plainlinks"><a class="external text" href="https://thwiki.cc/index.php?title=%E6%B2%99%E7%9B%92/%E7%BD%91%E9%A1%B5%E6%B8%B8%E6%88%8F&amp;start=1&amp;x=0&amp;y=0&amp;ena=38&amp;dir=4&amp;att=1">攻击</a></span>
                <span class="plainlinks"><a class="external text" href="https://thwiki.cc/%E6%B2%99%E7%9B%92/%E7%BD%91%E9%A1%B5%E6%B8%B8%E6%88%8F">重新开始</a></span>
                <span class="plainlinks"><a class="external text" href="https://thwiki.cc/index.php?title=%E6%B2%99%E7%9B%92/%E7%BD%91%E9%A1%B5%E6%B8%B8%E6%88%8F&amp;start=1&amp;x=0&amp;y=-1&amp;ena=38&amp;dir=2">↓</a></span>
              </p>
              <table style="border: 2px solid; height: 300px; width: 300px;" frame="border" rules="all">
                <tbody>
                  $rowEmpty$rowEmpty$rowEmpty$rowEmpty$rowMid$rowEmpty$rowEmpty$rowEmpty$rowEmpty
                </tbody>
              </table>
              <p>(38,61,30,32,40)</p>
            </div>
        """.trimIndent()

        val parsed = WikiHtmlParser.parse(html)
        val allBlocks = parsed.leadBlocks + parsed.sections.flatMap { it.blocks }
        val pluginBlock = allBlocks.filterIsInstance<WikiBlock.PluginBlock>()
            .firstOrNull { it.pluginId == SandboxWebGamePlugin.PLUGIN_ID }
        assertNotNull("Expected SandboxWebGamePlugin block", pluginBlock)

        val state = pluginBlock!!.payload as SandboxWebGamePlugin.BoardState
        assertEquals(9, state.rows.size)
        assertEquals(SandboxWebGamePlugin.CellKind.ENEMY, state.rows[4][2].kind)
        assertEquals(SandboxWebGamePlugin.CellKind.ATTACK, state.rows[4][3].kind)
        assertEquals(SandboxWebGamePlugin.CellKind.PLAYER, state.rows[4][4].kind)
        assertEquals("↑", state.rows[4][4].glyph)
        assertNotNull(state.controls.upTarget)
        assertTrue(state.controls.attackTarget!!.contains("att=1"))
        assertEquals("(38,61,30,32,40)", state.debugCoords)
    }
}
