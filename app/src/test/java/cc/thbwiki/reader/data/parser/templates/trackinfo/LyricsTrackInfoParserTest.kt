package cc.thbwiki.reader.data.parser.templates.trackinfo

import cc.thbwiki.reader.data.model.WikiBlock
import cc.thbwiki.reader.data.model.WikiInlineSpan
import cc.thbwiki.reader.data.parser.WikiHtmlParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricsTrackInfoParserTest {

    @Test
    fun parsesLiveBadAppleTrackInfoTableAndOtherVersions() {
        val html = """
            <div class="mw-parser-output">
              <table class="wikitable mw-collapsible" style="width: 100%;">
                <tbody>
                  <tr><th colspan="2">曲目信息</th></tr>
                  <tr>
                    <td colspan="2" style="padding-left: 1em;">
                      <div class="floatright"><a href="/%E6%96%87%E4%BB%B6:Lovelight%E5%B0%81%E9%9D%A2.jpg" class="image" title="Lovelight"><img alt="Lovelight" src="https://upload.thbwiki.cc/thumb/c/c5/Lovelight%E5%B0%81%E9%9D%A2.jpg/200px-Lovelight%E5%B0%81%E9%9D%A2.jpg" width="200" height="198" /></a></div>
                      <b><a href="/Lovelight#2" title="Lovelight">Bad Apple!! feat. nomico</a></b> [05:18]
                      <dl><dd>
                        <a href="/Lovelight" title="Lovelight">Lovelight</a> （2007-05-20）<br />
                        社团：<a href="/Alstroemeria_Records" title="Alstroemeria Records">Alstroemeria Records</a><br />
                        编曲：<a href="/Masayoshi_Minoshima" title="Masayoshi Minoshima">Masayoshi Minoshima</a><br />
                        演唱：<a href="/nomico" title="nomico">nomico</a><br />
                        作词：<a href="/Haruka" title="Haruka">Haruka</a><br />
                        原曲：<a href="/Bad_Apple!!" title="Bad Apple!!">Bad Apple!!</a><br />
                      </dd></dl>
                    </td>
                  </tr>
                  <tr><th colspan="2" class="mw-customtoggle-othervers-2">其他版本（点击展开/隐藏）</th></tr>
                  <tr class="mw-collapsible mw-collapsed" id="mw-customcollapsible-othervers-2">
                    <td style="width: 44px;"><div class="center"><div class="floatnone"><a href="/%E6%96%87%E4%BB%B6:Circuit_Breakers%E5%B0%81%E9%9D%A2.jpg" class="image" title="Circuit Breakers"><img alt="Circuit Breakers" src="https://upload.thbwiki.cc/thumb/4/45/Circuit_Breakers%E5%B0%81%E9%9D%A2.jpg/40px-Circuit_Breakers%E5%B0%81%E9%9D%A2.jpg" width="40" height="40" /></a></div></div></td>
                    <td style="padding-left: 1em;">
                      <b><a href="/Circuit_Breakers#4" title="Circuit Breakers">Bad Apple feat.nomico (Live)</a></b>
                      <dl><dd><a href="/Circuit_Breakers" title="Circuit Breakers">Circuit Breakers</a> （2007-08-17）<br /></dd></dl>
                    </td>
                  </tr>
                  <tr class="mw-collapsible mw-collapsed" id="mw-customcollapsible-othervers-2">
                    <td style="width: 44px;"><div class="center"><div class="floatnone"><a href="/%E6%96%87%E4%BB%B6:Dolls%E5%B0%81%E9%9D%A2.jpg" class="image" title="Dolls"><img alt="Dolls" src="https://upload.thbwiki.cc/thumb/d/dc/Dolls%E5%B0%81%E9%9D%A2.jpg/40px-Dolls%E5%B0%81%E9%9D%A2.jpg" width="40" height="30" /></a></div></div></td>
                    <td style="padding-left: 1em;">
                      <b><a href="/Dolls%EF%BC%88%E5%90%8C%E4%BA%BA%E4%B8%93%E8%BE%91%EF%BC%89#10" title="Dolls（同人专辑）">Bad Apple!! (Graph Tech Remix)</a></b> [04:52]
                      <dl><dd><a href="/Dolls%EF%BC%88%E5%90%8C%E4%BA%BA%E4%B8%93%E8%BE%91%EF%BC%89" title="Dolls（同人专辑）">Dolls</a> （2007-08-17）<br />再编曲：<a href="/Ryo_Ohnuki" title="Ryo Ohnuki">Ryo Ohnuki</a><br /></dd></dl>
                    </td>
                  </tr>
                </tbody>
              </table>
            </div>
        """.trimIndent()

        val parsed = WikiHtmlParser.parseSync(html)
        val block = parsed.blocks.filterIsInstance<WikiBlock.LyricsTrackInfo>().singleOrNull()
        assertNotNull("Expected WikiBlock.LyricsTrackInfo instead of generic Collapsible/DataTable", block)
        block!!

        assertEquals("曲目信息", block.headerTitle)
        assertFalse(block.initiallyCollapsed)
        assertEquals(1, block.primaryTracks.size)

        val primary = block.primaryTracks.first()
        assertEquals("Bad Apple!! feat. nomico", primary.titlePlain)
        assertEquals("05:18", primary.duration)
        assertEquals("2007-05-20", primary.releaseDate)
        assertNotNull(primary.coverUrl)
        assertTrue(primary.albumSpans.any { it is WikiInlineSpan.Link && it.text == "Lovelight" })
        assertEquals(listOf("社团", "编曲", "演唱", "作词", "原曲"), primary.fields.map { it.label })

        assertEquals("其他版本", block.otherVersionsLabel)
        assertEquals(2, block.otherVersions.size)
        assertEquals("Bad Apple feat.nomico (Live)", block.otherVersions[0].titlePlain)
        assertEquals("2007-08-17", block.otherVersions[0].releaseDate)
        assertEquals("Bad Apple!! (Graph Tech Remix)", block.otherVersions[1].titlePlain)
        assertEquals("04:52", block.otherVersions[1].duration)
        assertEquals(listOf("再编曲"), block.otherVersions[1].fields.map { it.label })
    }
}
