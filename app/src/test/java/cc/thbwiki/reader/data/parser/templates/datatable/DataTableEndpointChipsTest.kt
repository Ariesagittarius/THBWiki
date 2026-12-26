package cc.thbwiki.reader.data.parser.templates.datatable

import cc.thbwiki.reader.data.model.InfoboxEndpointKind
import cc.thbwiki.reader.data.model.WikiBlock
import cc.thbwiki.reader.data.parser.WikiHtmlParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DataTableEndpointChipsTest {

    @Test
    fun circleInfoOfficialLinksParseIntoEndpointChipsWithInlineLabels() {
        val html = """
            <div class="mw-parser-output">
              <table class="wikitable" border="1">
                <tbody>
                  <tr>
                    <td style="width:120px"><b>社团名称</b></td>
                    <td>嫉妬殿</td>
                  </tr>
                  <tr>
                    <td><b>官网页面</b></td>
                    <td>
                      <a rel="nofollow" class="external free" href="https://www.melonbooks.co.jp/circle/index.php?circle_id=24916">https://www.melonbooks.co.jp/circle/index.php?circle_id=24916</a> Melonbooks<br />
                      <a rel="nofollow" class="external free" href="http://sittonoutage147.blog.fc2.com">http://sittonoutage147.blog.fc2.com</a> Fc2<br />
                      <a rel="nofollow" class="external free" href="https://sittomasuku.booth.pm">https://sittomasuku.booth.pm</a> Booth
                    </td>
                  </tr>
                </tbody>
              </table>
            </div>
        """.trimIndent()

        val parsed = WikiHtmlParser.parseSync(html)
        val table = parsed.leadBlocks.filterIsInstance<WikiBlock.DataTable>().firstOrNull()
        assertNotNull("Expected wikitable to parse as DataTable", table)

        val nameCell = table!!.rows[0][1]
        assertNull("Plain text cell should not produce endpointChips", nameCell.endpointChips)

        val linksCell = table.rows[1][1]
        val chips = linksCell.endpointChips
        assertNotNull("Official links cell should parse into EndpointChips", chips)
        assertEquals(3, chips!!.endpoints.size)

        assertEquals("Melonbooks", chips.endpoints[0].label)
        assertEquals("https://www.melonbooks.co.jp/circle/index.php?circle_id=24916", chips.endpoints[0].target)
        assertEquals(InfoboxEndpointKind.URL, chips.endpoints[0].kind)

        assertEquals("Fc2", chips.endpoints[1].label)
        assertEquals("http://sittonoutage147.blog.fc2.com", chips.endpoints[1].target)

        assertEquals("Booth", chips.endpoints[2].label)
        assertEquals("https://sittomasuku.booth.pm", chips.endpoints[2].target)

        assertTrue("Inline platform labels should attach to chips instead of duplicating in trailingSpans", chips.trailingSpans.isEmpty())
    }
}
