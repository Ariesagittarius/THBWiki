package cc.thbwiki.reader.data.parser

import cc.thbwiki.reader.data.model.ChartDataPoint
import cc.thbwiki.reader.data.model.WikiAnchorTarget
import cc.thbwiki.reader.data.model.WikiBlock
import cc.thbwiki.reader.data.model.WikiInlineSpan
import cc.thbwiki.reader.data.model.WikiSection
import cc.thbwiki.reader.data.parser.templates.TemplateParserRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Regression tests for decoupled THBWiki template handlers and document post-processors,
 * verified against real MediaWiki API HTML structures from thwiki.cc.
 */
class TemplateRegistryTest {

    @Test
    fun registryPrioritizesSpecializedTemplatesOverGenericInfobox() {
        val ids = TemplateParserRegistry.registeredIds()
        assertTrue(ids.contains("musicroom_table"))
        assertTrue(ids.contains("volume_info"))
        assertTrue(ids.contains("infobox"))
        assertTrue(ids.indexOf("musicroom_table") < ids.indexOf("volume_info"))
        assertTrue(ids.indexOf("volume_info") < ids.indexOf("infobox"))
        assertEquals("infobox", ids.last())
    }

    @Test
    fun volumeInfoTemplateParsesMultiVolumeBookWithoutDroppingColumns() {
        val html = """
            <div class="mw-parser-output">
              <table class="infobox infobox2 volume-info noclear">
                <tbody>
                  <tr><td colspan="4">
                    <table><tbody>
                      <tr><td rowspan="10"><a class="image"><img src="//upload.thwiki.cc/thumb/vol1.jpg" alt="Vol1"/></a></td><th>规格信息</th></tr>
                      <tr><th>尺寸</th></tr><tr><td>A5</td></tr>
                      <tr><th>页数</th></tr><tr><td>192</td></tr>
                      <tr><th>话数</th></tr><tr><td>7话</td></tr>
                      <tr><th>附带附赠</th></tr><tr><td>无</td></tr>
                    </tbody></table>
                  </td></tr>
                  <tr><th class="titleH1" colspan="4">东方醉蝶华单行本第一卷</th></tr>
                  <tr><th class="titleH2">出版信息</th><td><a href="/角川集团">角川集团</a></td><td>2020年08月26日</td><td>840JPY</td></tr>
                  <tr><th class="titleH1" colspan="4"><a href="/东方醉蝶华/单行本设计">其他语言版</a></th></tr>
                  <tr><th class="titleH2">内地版信息</th><td><a href="/北京工艺美术出版社">北京工艺美术出版社</a></td><td>2023年05月</td><td><a class="extiw" href="http://thwiki.cc/Special:BookSources/9787514025859">60RMB</a></td></tr>
                </tbody>
              </table>
            </div>
        """.trimIndent()

        val result = WikiHtmlParser.parseSync(html)
        val catalog = result.blocks.filterIsInstance<WikiBlock.VolumeInfoCatalog>().firstOrNull()
        assertNotNull("Expected VolumeInfoCatalog block", catalog)
        assertEquals(1, catalog!!.volumes.size)

        val vol = catalog.volumes.first()
        assertEquals("东方醉蝶华单行本第一卷", vol.title)
        assertEquals("第一卷", vol.shortTabLabel)
        assertNotNull(vol.coverImage)
        assertEquals(4, vol.specs.size)
        assertEquals("A5", vol.specs[0].value)
        assertEquals("192", vol.specs[1].value)

        val pubRow = vol.rows.first { it.label == "出版信息" }
        assertEquals("2020年08月26日", pubRow.dateText)
        assertTrue(pubRow.priceSpans.any { it is WikiInlineSpan.Text && it.text.contains("840JPY") })

        val subHeader = vol.rows.first { it.isSubHeader }
        assertEquals("其他语言版", subHeader.label)

        val cnRow = vol.rows.first { it.label == "内地版信息" }
        assertEquals("2023年05月", cnRow.dateText)
        assertTrue(cnRow.priceSpans.isNotEmpty())
    }

    @Test
    fun genericInfoboxPreservesMultiColumnsAndSectionHeaders() {
        val html = """
            <div class="mw-parser-output">
              <table class="infobox">
                <tbody>
                  <tr><th colspan="3">测试条目</th></tr>
                  <tr><th>发售</th><td>2024年</td><td>1500JPY</td></tr>
                  <tr><th colspan="3">补充信息</th></tr>
                  <tr><th>备注</th><td colspan="2">附带CD</td></tr>
                </tbody>
              </table>
            </div>
        """.trimIndent()

        val result = WikiHtmlParser.parseSync(html)
        val infobox = result.blocks.filterIsInstance<WikiBlock.Infobox>().firstOrNull()
        assertNotNull(infobox)
        assertEquals("测试条目", infobox!!.title)
        assertEquals(3, infobox.rows.size)
        assertTrue(infobox.rows[1].isSectionHeader)
        assertEquals("补充信息", infobox.rows[1].label)
        val joined = infobox.rows[0].valueSpans.filterIsInstance<WikiInlineSpan.Text>().joinToString("") { it.text }
        assertTrue(joined.contains("2024年") && joined.contains("1500JPY"))
    }

    @Test
    fun musicRoomTableExtractsSourceAndFootnotes() {
        val html = """
            <div class="mw-parser-output">
              <table class="tt-type-musicroom">
                <tbody>
                  <tr class="tt-header">
                    <td class="tt-category">标题画面</td>
                    <td class="tt-titleja">A Sacred Lot<sup class="reference"><a href="#cite_note-1">1</a></sup></td>
                    <td class="tt-titlezh"><a href="/A_Sacred_Lot">A Sacred Lot</a></td>
                    <td class="tt-composer">ZUN</td>
                  </tr>
                  <tr class="tt-source"><td class="tt-source" colspan="4">REIMU.MDT<sup class="reference"><a href="#cite_note-2">2</a></sup></td></tr>
                  <tr class="tt-comment"><td class="tt-ja" colspan="2">A Sacred Lot</td><td class="tt-zh" colspan="2">A Sacred Lot</td></tr>
                </tbody>
              </table>
            </div>
        """.trimIndent()

        val result = WikiHtmlParser.parseSync(html)
        val mr = result.blocks.filterIsInstance<WikiBlock.MusicRoomSection>().firstOrNull()
        assertNotNull(mr)
        val track = mr!!.tracks.first()
        assertEquals("A Sacred Lot", track.titleJa)
        assertEquals("REIMU.MDT", track.sourceLabel)
        assertEquals(1, track.titleFootnotes.size)
        assertEquals("cite_note-1", track.titleFootnotes.first().footnoteId)
        assertEquals(1, track.sourceFootnotes.size)
        assertEquals("cite_note-2", track.sourceFootnotes.first().footnoteId)
    }

    @Test
    fun fullPageFootnotePostProcessorResolvesCrossSectionRefsAndPreservesReferencesSection() {
        val html = """
            <div class="mw-parser-output">
              <p>导语引用<sup class="reference" id="cite_ref-1"><a href="#cite_note-1">[1]</a></sup></p>
              <h2><span class="mw-headline" id="目录">目录</span></h2>
              <p>第57话<sup class="reference" id="cite_ref-named"><a href="#cite_note-%E6%B1%82%E9%97%BB-2">[注 1]</a></sup></p>
              <h2><span class="mw-headline" id="注释">注释</span></h2>
              <div class="mw-references-wrap">
                <ol class="references">
                  <li id="cite_note-1"><span class="mw-cite-backlink">↑</span> <span class="reference-text">导语出处说明。</span></li>
                  <li id="cite_note-求闻-2"><span class="mw-cite-backlink">↑</span> <span class="reference-text">“遺る”在连载中误写作“遣る”，下同。</span></li>
                </ol>
              </div>
            </div>
        """.trimIndent()

        val result = WikiHtmlParser.parseSync(html)
        assertEquals(2, result.footnotes.size)
        assertEquals("导语出处说明。", result.footnotes["cite_note-1"]?.text)
        assertEquals("1", result.footnotes["cite_note-1"]?.label)
        assertEquals("“遺る”在连载中误写作“遣る”，下同。", result.footnotes["cite_note-求闻-2"]?.text)
        assertEquals("注 1", result.footnotes["cite_note-求闻-2"]?.label)

        // Lead and body FootnoteRef IDs must resolve cleanly to decoded footnote keys
        val leadRef = result.leadBlocks.filterIsInstance<WikiBlock.Paragraph>().first()
            .spans.filterIsInstance<WikiInlineSpan.FootnoteRef>().first()
        assertEquals("cite_note-1", leadRef.footnoteId)

        val bodySec = result.sections.first { it.section.title == "目录" }
        val bodyRef = bodySec.blocks.filterIsInstance<WikiBlock.Paragraph>().first()
            .spans.filterIsInstance<WikiInlineSpan.FootnoteRef>().first()
        assertEquals("cite_note-求闻-2", bodyRef.footnoteId)

        // Dedicated 注释 section must preserve ol.references natively as an ordered ListBlock without ↑ backlink leak
        val refSec = result.sections.first { it.section.title == "注释" }
        val refList = refSec.blocks.filterIsInstance<WikiBlock.ListBlock>().single()
        assertTrue(refList.ordered)
        assertEquals(2, refList.items.size)
        val firstItemText = refList.items[0].spans.filterIsInstance<WikiInlineSpan.Text>().joinToString("") { it.text }
        assertTrue(firstItemText.contains("导语出处说明") && !firstItemText.contains("↑"))
    }

    @Test
    fun spellCardListTableExpandsRowSpanWithoutColumnShift() {
        // Real DOM pattern from https://thwiki.cc/api.php?action=parse&page=符卡列表&section=1
        val html = """
            <div class="mw-parser-output">
              <table class="wikitable sortable center">
                <tbody>
                  <tr><th colspan="6"><a href="/东方红魔乡">东方红魔乡</a>符卡列表</th></tr>
                  <tr><th>关卡</th><th>角色</th><th>符卡号/编号</th><th>难度</th><th>符卡名</th><th>符卡翻译名</th></tr>
                  <tr>
                    <td rowspan="2">自机符卡</td>
                    <td rowspan="2"><a href="/博丽灵梦">博丽灵梦</a></td>
                    <td rowspan="1">灵之御札</td>
                    <td>Spell card</td>
                    <td rowspan="1">霊符「夢想封印」</td>
                    <td rowspan="1">灵符「梦想封印」</td>
                  </tr>
                  <tr>
                    <td rowspan="1">梦之御札</td>
                    <td>Spell card</td>
                    <td rowspan="1">夢符「封魔陣」</td>
                    <td rowspan="1">梦符「封魔阵」</td>
                  </tr>
                  <tr>
                    <td rowspan="2">Stage 1</td>
                    <td rowspan="2"><a href="/露米娅">露米娅</a></td>
                    <td rowspan="2">01</td>
                    <td>Hard</td>
                    <td rowspan="2">月符「ムーンライトレイ」</td>
                    <td rowspan="2">月符「Moonlight Ray」</td>
                  </tr>
                  <tr>
                    <td>Lunatic</td>
                  </tr>
                </tbody>
              </table>
            </div>
        """.trimIndent()

        val result = WikiHtmlParser.parseSync(html)
        val table = result.blocks.filterIsInstance<WikiBlock.DataTable>().firstOrNull()
        assertNotNull("Expected DataTable block", table)
        assertEquals("东方红魔乡符卡列表", table!!.caption)
        assertEquals(6, table.headers.size)
        assertEquals(4, table.rows.size)

        // Row 1 (梦之御札) must keep 6 columns and not shift left into column 0
        val row1 = table.rows[1]
        assertEquals(6, row1.size)
        assertTrue(row1[0].isRowSpanContinuation)
        assertTrue(row1[1].isRowSpanContinuation)
        assertEquals("梦之御札", row1[2].spans.filterIsInstance<WikiInlineSpan.Text>().joinToString("") { it.text })

        // Row 3 (<td>Lunatic</td>) must expand to 6 columns with Lunatic in column 3 (难度), NOT as a 1-cell banner
        val row3 = table.rows[3]
        assertEquals(6, row3.size)
        assertTrue(row3[0].isRowSpanContinuation)
        assertTrue(row3[1].isRowSpanContinuation)
        assertTrue(row3[2].isRowSpanContinuation)
        assertEquals("Lunatic", row3[3].spans.filterIsInstance<WikiInlineSpan.Text>().joinToString("") { it.text })
        assertTrue(row3[4].isRowSpanContinuation)
        assertTrue(row3[5].isRowSpanContinuation)
    }

    @Test
    fun nestedCollapsiblesInsideTableCellPreserveHierarchyAndTitles() {
        // Real DOM pattern from https://thwiki.cc/api.php?action=parse&page=人类村落&section=1
        val html = """
            <div class="mw-parser-output">
              <table class="wikitable">
                <tbody>
                  <tr><th colspan="2">基本信息</th></tr>
                  <tr><td>名称</td><td>人类村落</td></tr>
                  <tr><td rowspan="3"><b>出现作品</b></td></tr>
                  <tr><td>
                    <div class="mw-collapsible mw-collapsed">
                      游戏作品
                      <div class="mw-collapsible-content">
                        <div class="mw-collapsible">
                          <a href="/东方永夜抄">东方永夜抄</a>
                          <div class="mw-collapsible-content">
                            <ul><li class="c">Stage 3</li></ul>
                          </div>
                        </div>
                      </div>
                    </div>
                  </td></tr>
                  <tr><td>
                    <div class="mw-collapsible mw-collapsed">
                      书籍作品
                      <div class="mw-collapsible-content">
                        <div class="mw-collapsible">
                          <a href="/东方三月精">东方三月精</a>
                          <div class="mw-collapsible-content">
                            <ul><li class="c">第1、4话</li></ul>
                          </div>
                        </div>
                      </div>
                    </div>
                  </td></tr>
                </tbody>
              </table>
            </div>
        """.trimIndent()

        val result = WikiHtmlParser.parseSync(html)
        val table = result.blocks.filterIsInstance<WikiBlock.DataTable>().firstOrNull()
        assertNotNull("Expected DataTable block", table)
        // Spacer rowspan-only tr[2] should collapse cleanly so 出现作品 aligns with 游戏作品
        assertEquals(3, table!!.rows.size)

        val gamesRow = table.rows[1]
        assertEquals("出现作品", gamesRow[0].spans.filterIsInstance<WikiInlineSpan.Text>().joinToString("") { it.text })
        assertTrue(!gamesRow[0].isRowSpanContinuation)
        val gamesCollapsible = gamesRow[1].blocks.filterIsInstance<WikiBlock.Collapsible>().firstOrNull()
        assertNotNull("Expected nested Collapsible for 游戏作品", gamesCollapsible)
        assertEquals("游戏作品", gamesCollapsible!!.title)
        assertTrue(gamesCollapsible.initiallyCollapsed)

        val inWork = gamesCollapsible.blocks.filterIsInstance<WikiBlock.Collapsible>().firstOrNull()
        assertNotNull("Expected inner Collapsible for 东方永夜抄", inWork)
        assertEquals("东方永夜抄", inWork!!.title)
        assertTrue(inWork.titleSpans.any { it is WikiInlineSpan.Link && it.targetPage == "东方永夜抄" })
        assertTrue(inWork.blocks.any { it is WikiBlock.ListBlock })

        val booksRow = table.rows[2]
        assertTrue(booksRow[0].isRowSpanContinuation)
        val booksCollapsible = booksRow[1].blocks.filterIsInstance<WikiBlock.Collapsible>().firstOrNull()
        assertEquals("书籍作品", booksCollapsible?.title)
    }

    @Test
    fun galleryPreservesCaptionTextAndWikiLinks() {
        // Real DOM pattern from https://thwiki.cc/api.php?action=parse&page=人类村落&section=5 and section=6
        val html = """
            <div class="mw-parser-output">
              <ul class="gallery mw-gallery-packed">
                <li class="gallerycaption">并非ZUN绘制的</li>
                <li class="gallerybox"><div class="thumb"><img src="https://upload.thbwiki.cc/thumb/a/ad/test.png/320px-test.png" alt="场景"/></div><div class="gallerytext">人类村落（心绮楼场景）昼</div></li>
              </ul>
              <ul class="gallery mw-gallery-packed">
                <li class="gallerycaption"><a href="/东方求闻史纪" title="东方求闻史纪">东方求闻史纪</a></li>
                <li class="gallerybox"><div class="thumb"><img src="https://upload.thbwiki.cc/thumb/f/f1/test2.jpg/170px-test2.jpg" alt="求闻史纪"/></div><div class="gallerytext">人类村落（求闻史纪）</div></li>
              </ul>
            </div>
        """.trimIndent()

        val result = WikiHtmlParser.parseSync(html)
        val galleries = result.blocks.filterIsInstance<WikiBlock.Gallery>()
        assertEquals(2, galleries.size)
        assertEquals("并非ZUN绘制的", galleries[0].captionSpans.filterIsInstance<WikiInlineSpan.Text>().joinToString("") { it.text })
        assertTrue(galleries[1].captionSpans.any { it is WikiInlineSpan.Link && it.targetPage == "东方求闻史纪" })
    }

    @Test
    fun sourceCitationBadgePreservesMultipleSourcesWithIndependentLinks() {
        // Real DOM pattern from https://thwiki.cc/api.php?action=parse&page=妖怪&section=3
        val html = """
            <div class="mw-parser-output">
              <p>历史上的妖怪是从人类恐惧之中诞生的存在。<sup class="noprint Template-Fact"><span style="white-space: nowrap;" title="来源">[<a href="/%E4%B8%9C%E6%96%B9%E9%93%83%E5%A5%88%E5%BA%B5/%E7%AC%AC%E5%9B%9B%E5%8D%81%E5%85%AB%E8%AF%9D#P5-4" title="东方铃奈庵/第四十八话">铃奈庵</a>、<a href="/%E4%B8%9C%E6%96%B9%E6%B1%82%E9%97%BB%E5%8F%A3%E6%8E%88/%E7%AC%AC%E4%BA%8C%E9%83%A8%E5%88%86/%E4%B8%AD%E6%97%A5%E5%AF%B9%E7%85%A7#=-108" title="东方求闻口授/第二部分/中日对照">口授</a>、<a href="/%E4%B8%9C%E6%96%B9%E8%8C%A8%E6%AD%8C%E4%BB%99/%E7%AC%AC%E4%B9%9D%E8%AF%9D#P11-3" title="东方茨歌仙/第九话">茨歌仙</a>]</span></sup></p>
            </div>
        """.trimIndent()

        val result = WikiHtmlParser.parseSync(html)
        val para = result.blocks.filterIsInstance<WikiBlock.Paragraph>().first()
        val badge = para.spans.filterIsInstance<WikiInlineSpan.SourceBadge>().firstOrNull()
        assertNotNull("Expected SourceBadge", badge)
        assertEquals("铃奈庵、口授、茨歌仙", badge!!.label)
        assertEquals(3, badge.resolvedItems.size)
        assertEquals("铃奈庵", badge.resolvedItems[0].label)
        assertEquals("东方铃奈庵/第四十八话#P5-4", badge.resolvedItems[0].targetPage)
        assertEquals("口授", badge.resolvedItems[1].label)
        assertEquals("东方求闻口授/第二部分/中日对照#=-108", badge.resolvedItems[1].targetPage)
        assertEquals("茨歌仙", badge.resolvedItems[2].label)
        assertEquals("东方茨歌仙/第九话#P11-3", badge.resolvedItems[2].targetPage)
    }

    @Test
    fun cssColorParserPreservesNamedRgbAndFontColors() {
        // Real DOM pattern from https://thwiki.cc/api.php?action=parse&page=妖怪&section=6
        val html = """
            <div class="mw-parser-output">
              <p>妖怪<span style="color:DarkGray;">（×1容易混淆的是）</span><span style="color: rgb(25, 118, 210);">蓝色</span><font color="DimGrey">暗灰</font></p>
            </div>
        """.trimIndent()

        val result = WikiHtmlParser.parseSync(html)
        val para = result.blocks.filterIsInstance<WikiBlock.Paragraph>().first()
        val texts = para.spans.filterIsInstance<WikiInlineSpan.Text>()
        assertEquals("#8C8C8C", texts.first { it.text.contains("容易混淆") }.colorHex)
        assertEquals("#1976D2", texts.first { it.text == "蓝色" }.colorHex)
        assertEquals("#696969", texts.first { it.text == "暗灰" }.colorHex)
    }

    @Test
    fun headerlessInfoboxDoesNotFabricateBasicInfoTitle() {
        // Real DOM pattern from 妖怪 -> 东方求闻史纪 stats table (no header row)
        val html = """
            <div class="mw-parser-output">
              <table border="0">
                <tbody>
                  <tr><td>主要危险度</td><td>各种各样</td></tr>
                  <tr><td>遭遇频率</td><td>各种各样</td></tr>
                </tbody>
              </table>
            </div>
        """.trimIndent()

        val result = WikiHtmlParser.parseSync(html)
        val infobox = result.blocks.filterIsInstance<WikiBlock.Infobox>().firstOrNull()
        assertNotNull("Expected Infobox", infobox)
        assertEquals("", infobox!!.title)
        assertEquals(2, infobox.rows.size)
    }

    @Test
    fun poemBlockPreservesNestedTranslationDivsAlongsideParagraphs() {
        // Real DOM pattern from https://thwiki.cc/api.php?action=parse&page=八云紫&section=26
        val html = """
            <div class="mw-parser-output">
              <div class="poem">
                <p><b>Level EX-3</b> 境符「色与空的界线」<br /></p>
                <div class="tt-zh tt-type-omake" lang="zh"><div class="poem">从镜头看过去那个攻击<br />还真是让人无处可藏呢。<br />不过在这架照相机面前一切都是徒劳的啦。</div></div><br />
                <p><br /><b>Level EX-4</b> 境符「波与粒的界线」<br /></p>
                <div class="tt-zh tt-type-omake" lang="zh"><div class="poem">简直就像是被施了催眠术一样。<br />波纹变成微粒，微粒又变回波纹。<br />通过照片能感受得到吗？</div></div>
              </div>
            </div>
        """.trimIndent()

        val result = WikiHtmlParser.parseSync(html)
        val poem = result.blocks.filterIsInstance<WikiBlock.Poem>().firstOrNull()
        assertNotNull("Expected Poem block", poem)
        val joined = poem!!.spans.filterIsInstance<WikiInlineSpan.Text>().joinToString("") { it.text }
        assertTrue(joined.contains("Level EX-3"))
        assertTrue(joined.contains("从镜头看过去那个攻击"))
        assertTrue(joined.contains("不过在这架照相机面前一切都是徒劳的啦。"))
        assertTrue(joined.contains("Level EX-4"))
        assertTrue(joined.contains("简直就像是被施了催眠术一样。"))
        assertTrue(joined.contains("通过照片能感受得到吗？"))
    }

    @Test
    fun dataTableHandlesSkillInfoColSpanBannersAndRowSpanIcons() {
        // Real DOM pattern from https://thwiki.cc/api.php?action=parse&page=八云紫&section=41 (东方凭依华 wikitable skillinfo)
        val html = """
            <div class="mw-parser-output">
              <table class="wikitable skillinfo" lang="zh">
                <tbody>
                  <tr style="text-align:center"><td colspan="3"><div class="tt-zhh">必杀技</div></td></tr>
                  <tr><td>必杀</td><td colspan="2"><div class="tt-zh">时空的破裂</div></td></tr>
                  <tr style="text-align:center"><td colspan="3"><div class="tt-zhh">符卡</div></td></tr>
                  <tr>
                    <td rowspan="2">射击+必杀</td>
                    <td rowspan="2" style="width:50px"><a class="image"><img src="https://upload.thbwiki.cc/thumb/a/a1/card.png/50px-card.png" width="50" height="75" /></a></td>
                    <td><div class="tt-zh"><a href="/式神「八云蓝&amp;橙」">式神「八云蓝&amp;橙」</a></div></td>
                  </tr>
                  <tr><td>Cost: 800</td></tr>
                  <tr style="text-align:center"><td colspan="3"><div class="tt-zhh">怪LastWord</div></td></tr>
                  <tr><td>必杀+怪奇</td><td colspan="2"><a href="/＊把你美丽的脚拿来！＊">＊把你美丽的脚拿来！＊</a></td></tr>
                </tbody>
              </table>
            </div>
        """.trimIndent()

        val result = WikiHtmlParser.parseSync(html)
        val table = result.blocks.filterIsInstance<WikiBlock.DataTable>().firstOrNull()
        assertNotNull("Expected DataTable", table)
        // Row 0: full-row banner "必杀技"
        assertEquals(1, table!!.rows[0].size)
        assertTrue(table.rows[0][0].alignCenter)
        // Row 1: "必杀" (colSpan=1) + "时空的破裂" (colSpan=2) + continuation
        assertEquals(3, table.rows[1].size)
        assertEquals(2, table.rows[1][1].colSpan)
        assertTrue(table.rows[1][2].isColSpanContinuation)
        // Row 3 & 4: rowspan=2 spellcard + Cost: 800 aligned in col 2
        assertEquals(3, table.rows[3].size)
        assertEquals(1, table.rows[3][1].images.size)
        assertEquals(3, table.rows[4].size)
        assertTrue(table.rows[4][0].isRowSpanContinuation)
        assertTrue(table.rows[4][1].isRowSpanContinuation)
        val costText = table.rows[4][2].spans.filterIsInstance<WikiInlineSpan.Text>().joinToString("") { it.text }
        assertEquals("Cost: 800", costText)
        // Row 5: full-row banner "怪LastWord"
        assertEquals(1, table.rows[5].size)
        // Row 6: "必杀+怪奇" + colSpan=2 link
        assertEquals(2, table.rows[6][1].colSpan)
    }

    @Test
    fun omikujiTemplateExtractsSlipNameplateVerseNotesAndCommentary() {
        // Real DOM pattern from https://thwiki.cc/api.php?action=parse&page=八云紫&section=61 (模板:幻存神签展示)
        val html = """
            <div class="mw-parser-output">
              <div class="omikuji-container">
                <div class="omikuji-pic">
                  <div class="pic-content"><a class="image"><img alt="东方幻存神签（八云紫）.png" src="https://upload.thbwiki.cc/thumb/8/84/omikuji.png/300px-omikuji.png" width="300" height="426" /></a></div>
                  <p class="pic-actor">本页画师：<a href="/べにしゃけ">べにしゃけ</a></p>
                </div>
                <div class="omikuji-paper">
                  <div class="omikuji-content">
                    <div class="omikuji-head">
                      <div class="omikuji-no"><div class="tt-zhh"><div class="poem">第 <big>20</big> 号</div></div></div>
                      <div class="omikuji-status"><div class="tt-zhh"><div class="poem"><big>吉凶分界线</big></div></div></div>
                    </div>
                    <div class="omikuji-intro">
                      <div class="tt-zhh"><div class="poem">潜伏于一切间隙中的妖怪</div></div>
                      <a class="mw-selflink selflink"><div class="tt-zhh"><div class="poem"><big>八云紫</big></div></div></a>
                      <div class="tt-zh"><div class="poem">操纵界线程度的能力</div></div>
                    </div>
                    <div class="omikuji-remark">
                      <div class="tt-zhh"><div class="poem"><big>是从何时起<br />你不再相信<br />御神签了呢？<br />真是可怜呀。</big></div></div>
                    </div>
                    <div class="omikuji-note">
                      <div class="tt-zh"><div class="poem">运势：幸运与厄运错综交织。</div></div>
                      <div class="tt-zh"><div class="poem">交易：若能瞄准小众需求即可成功。</div></div>
                    </div>
                    <div class="omikuji-note">
                      <div class="tt-zh"><div class="poem">健康：长命百岁，苍天无眼。</div></div>
                    </div>
                  </div>
                </div>
                <div class="omikuji-comment">
                  <div class="tt-zhh"><div class="poem">[<small>评论</small>]上海爱丽丝幻乐团</div></div>
                  <div class="tt-zh"><div class="poem">　在幻想乡中，隶属于妖怪这一种族的大多妖怪都能细分。</div></div>
                  <div class="tt-zh"><div class="poem">　她操纵界线的能力，在幻想乡的创建中起到了不可或缺的作用。</div></div>
                </div>
              </div>
            </div>
        """.trimIndent()

        val result = WikiHtmlParser.parseSync(html)
        val omikuji = result.blocks.filterIsInstance<WikiBlock.Omikuji>().firstOrNull()
        assertNotNull("Expected Omikuji block", omikuji)
        assertNotNull(omikuji!!.image)
        assertEquals("第 20 号", omikuji.numberText)
        assertEquals("吉凶分界线", omikuji.statusText)
        assertEquals("潜伏于一切间隙中的妖怪", omikuji.characterTitle)
        assertEquals("八云紫", omikuji.characterName)
        assertEquals("操纵界线程度的能力", omikuji.characterAbility)
        assertEquals(4, omikuji.remarkLines.size)
        assertEquals("是从何时起", omikuji.remarkLines[0])
        assertEquals("真是可怜呀。", omikuji.remarkLines[3])
        assertEquals(2, omikuji.noteGroups.size)
        assertEquals(2, omikuji.noteGroups[0].size)
        assertEquals(1, omikuji.noteGroups[1].size)
        assertTrue(omikuji.commentHeaderSpans.isNotEmpty())
        assertEquals(2, omikuji.commentParagraphs.size)
    }

    @Test
    fun navboxParserPreservesNestedSubgroupsAboveNotesAndCurrentPage() {
        // Real DOM pattern from https://thwiki.cc/api.php?action=parse&page=八云紫 (官方角色导航)
        val html = """
            <div class="mw-parser-output">
              <table class="navbox navigation-not-searchable nav-misc">
                <tbody><tr><td>
                  <table class="nowraplinks mw-collapsible mw-collapsed">
                    <tbody>
                      <tr><th class="navbox-title" colspan="2"><div class="navbar"><a href="/模板:官方角色导航">查</a> • <a href="/index.php?action=edit">编</a></div><span>官方角色导航</span></th></tr>
                      <tr><td class="navbox-abovebelow" colspan="2">所列出的只有有确切造型和设计的角色，详细见<b><a href="/官方角色列表">官方角色列表</a></b></td></tr>
                      <tr>
                        <td class="navbox-group">官方游戏</td>
                        <td class="navbox-list">
                          <table class="nowraplinks navbox-subgroup">
                            <tbody><tr><td class="navbox-list" colspan="2">
                              <table class="nowraplinks mw-collapsible mw-collapsed navbox-subgroup">
                                <tbody>
                                  <tr><th class="navbox-title" colspan="2"><span>PC-98平台</span></th></tr>
                                  <tr><td class="navbox-group">东方灵异传</td><td class="navbox-list"><div><a href="/博丽灵梦">博丽灵梦</a> • <a href="/神玉">神玉</a></div></td></tr>
                                  <tr><td class="navbox-group">东方封魔录</td><td class="navbox-list"><div><a href="/玄爷">玄爷</a> • <a class="mw-selflink selflink">八云紫</a></div></td></tr>
                                </tbody>
                              </table>
                            </td></tr></tbody>
                          </table>
                        </td>
                      </tr>
                    </tbody>
                  </table>
                </td></tr></tbody>
              </table>
            </div>
        """.trimIndent()

        val result = WikiHtmlParser.parseSync(html)
        val card = result.blocks.filterIsInstance<WikiBlock.NavboxCard>().firstOrNull()
        assertNotNull("Expected NavboxCard", card)
        val group = card!!.group
        assertEquals("官方角色导航", group.title)
        assertTrue(group.aboveSpans.isNotEmpty())
        assertEquals(1, group.sections.size)
        val games = group.sections[0]
        assertEquals("官方游戏", games.label)
        assertEquals(1, games.children.size)
        val pc98 = games.children[0]
        assertEquals("PC-98平台", pc98.label)
        assertTrue(pc98.collapsible)
        assertEquals(2, pc98.children.size)
        assertEquals("东方灵异传", pc98.children[0].label)
        assertEquals(2, pc98.children[0].links.size)
        assertTrue(pc98.children[1].links.any { it.title == "八云紫" && it.isCurrentPage })
    }

    @Test
    fun mediaShowcaseHandlesSpellCardBilingualHeaderAndSideDescription() {
        // Real DOM pattern from https://thwiki.cc/api.php?action=parse&page=东方萃梦想/雾雨魔理沙&section=2
        val html = """
            <div class="mw-parser-output">
              <table cellpadding="0" style="width: 100%" class="wikitable">
                <tbody><tr>
                  <th class="jah1" width="50%" lang="ja"><p>恋符「マスタースパーク」</p></th>
                  <th style="border-left:none;"></th>
                  <th class="zhh1" width="50%"><p><a href="/恋符「Master_Spark」">恋符「Master Spark」</a>（极限火花）</p></th>
                </tr></tbody>
              </table>
              <table id="萃梦想1">
                <tbody><tr>
                  <td>
                    <div class="thumb multi-image tnone">
                      <div class="thumbinner multi-image-inner">
                        <div class="multi-image-row">
                          <div class="multi-image-item"><div class="thumbimage"><a class="image"><img alt="恋符「Master Spark」（萃梦想）.png" src="https://upload.thbwiki.cc/thumb/6/61/spark.png/300px-spark.png" width="300" height="225" /></a></div></div>
                        </div>
                        <div class="multi-image-row">
                          <div class="thumbcaption multi-image-footer">恋符「Master Spark」（极限火花）</div>
                        </div>
                      </div>
                    </div>
                  </td>
                  <td style="padding-left: 20px">角色雾雨魔理沙的上位置壱符。</td>
                </tr></tbody>
              </table>
            </div>
        """.trimIndent()

        val result = WikiHtmlParser.parseSync(html)
        val banner = result.blocks.filterIsInstance<WikiBlock.BilingualBanner>().firstOrNull()
        assertNotNull("Expected BilingualBanner", banner)
        assertTrue(banner!!.jaSpans.isNotEmpty())
        assertTrue(banner.zhSpans.isNotEmpty())

        val showcase = result.blocks.filterIsInstance<WikiBlock.MediaShowcase>().firstOrNull()
        assertNotNull("Expected MediaShowcase", showcase)
        assertEquals(1, showcase!!.images.size)
        assertTrue(showcase.captionSpans.isNotEmpty())
        val desc = showcase.descriptionSpans.filterIsInstance<WikiInlineSpan.Text>().joinToString("") { it.text }
        assertTrue(desc.contains("角色雾雨魔理沙的上位置壱符"))
    }

    @Test
    fun bigWrappedListAndTranslationPoemHeadingsArePreserved() {
        // Real DOM patterns from 伊吹萃香 section 53 (东方书谱) & section 59 (其他内容)
        val html = """
            <div class="mw-parser-output">
              <div class="tt-zhh tt-type-omake" lang="zh"><div class="poem">萃集的梦、虚幻、随后百鬼夜行  伊吹萃香</div></div>
              <div class="tt-zh tt-type-omake" lang="zh"><div class="poem">和其他角色的姿势不太一样…</div></div>
              <big><ul>
                <li><a href="/伊吹萃香/分析考据">分析与考据</a></li>
                <li><a href="/伊吹萃香/二次设定">二次设定与创作</a></li>
              </ul></big>
            </div>
        """.trimIndent()

        val result = WikiHtmlParser.parseSync(html)
        val poems = result.blocks.filterIsInstance<WikiBlock.Poem>()
        assertEquals(2, poems.size)
        assertTrue(poems[0].isHeading)
        assertTrue(!poems[1].isHeading)

        val listBlock = result.blocks.filterIsInstance<WikiBlock.ListBlock>().firstOrNull()
        assertNotNull("Expected ListBlock inside <big>", listBlock)
        assertEquals(2, listBlock!!.items.size)
    }

    @Test
    fun translationTableCompiledHtmlPreservesPoemIndentsLinksFootnotesAndDialogue() {
        // Real DOM from https://thwiki.cc/api.php?action=parse&page=东方求闻史纪/特典 (full page)
        val html = """
            <div class="mw-parser-output">
              <table class="wikitable tt-table tt-type-setting">
                <tbody>
                  <tr class="tt-content" id="虎之穴特典-1">
                    <td class="tt-ja" lang="ja"><div class="poem">稗田家の<br /><span class="mw-poem-indented" style="display: inline-block; margin-inline-start: 1em;">帰り吹く風</span><br /><span class="mw-poem-indented" style="display: inline-block; margin-inline-start: 2em;">ねはんにし</span><br /><span class="mw-poem-indented" style="display: inline-block; margin-inline-start: 5em;">博麗霊夢</span></div></td>
                    <td class="tt-zh" lang="zh"><div class="poem">稗田家的<br /><span class="mw-poem-indented" style="display: inline-block; margin-inline-start: 1em;">归路上吹起</span><br /><span class="mw-poem-indented" style="display: inline-block; margin-inline-start: 2em;">涅槃西风<sup id="cite_ref-1" class="reference"><a href="#cite_note-1">1</a></sup></span><br /><span class="mw-poem-indented" style="display: inline-block; margin-inline-start: 5em;"><a href="/博丽灵梦">博丽灵梦</a></span></div></td>
                  </tr>
                </tbody>
              </table>
              <table class="wikitable tt-table tt-type-setting">
                <tbody>
                  <tr class="tt-dialogue">
                    <td id="阿求" class="tt-char" lang="zh"><div class="poem">阿求</div></td>
                    <td class="tt-ja" lang="ja"><div class="poem">読み終わったら<br />早めに<br />返してくださいねー</div></td>
                    <td class="tt-zh" lang="zh"><div class="poem">看完以后<br />早点还来<br />好吗~</div></td>
                  </tr>
                  <tr class="tt-dialogue">
                    <td id="灵梦" class="tt-char" lang="zh"><div class="poem">灵梦</div></td>
                    <td class="tt-ja" lang="ja"><div class="poem">…（～♪）</div></td>
                    <td class="tt-zh" lang="zh"><div class="poem">…（～♪）</div></td>
                  </tr>
                </tbody>
              </table>
            </div>
        """.trimIndent()

        val result = WikiHtmlParser.parseSync(html)
        val tables = result.blocks.filterIsInstance<WikiBlock.TranslationTable>()
        assertEquals(2, tables.size)

        val poemRow = tables[0].rows.single()
        assertEquals(4, poemRow.jaLines.size)
        assertEquals(0f, poemRow.jaLines[0].indentEm)
        assertEquals(1f, poemRow.jaLines[1].indentEm)
        assertEquals(2f, poemRow.jaLines[2].indentEm)
        assertEquals(5f, poemRow.jaLines[3].indentEm)
        assertTrue(poemRow.zhLines[2].spans.any { it is WikiInlineSpan.FootnoteRef })
        assertTrue(poemRow.zhLines[3].spans.any { it is WikiInlineSpan.Link && it.targetPage == "博丽灵梦" })

        val dlgRows = tables[1].rows
        assertEquals(2, dlgRows.size)
        assertEquals("阿求", dlgRows[0].speakerSpans.filterIsInstance<WikiInlineSpan.Text>().joinToString("") { it.text })
        assertEquals(3, dlgRows[0].jaLines.size)
        assertEquals(3, dlgRows[0].zhLines.size)
        assertEquals("灵梦", dlgRows[1].speakerSpans.filterIsInstance<WikiInlineSpan.Text>().joinToString("") { it.text })
    }

    @Test
    fun translationTableSectionRawMarkupParsesDlIndentDepthAndDialogueRows() {
        // Real DOM from https://thwiki.cc/api.php?action=parse&page=东方求闻史纪/特典&section=1
        val html = """
            <div class="mw-parser-output">
              <div style="max-width: 400px">
                <p>ja
稗田家の</p>
                <dl><dd>帰り吹く風<dl><dd>ねはんにし</dd></dl></dd><dd>彼女は人か<dl><dd>彼岸の人か<dl><dd><dl><dd><dl><dd>博麗霊夢</dd></dl></dd></dl></dd></dl></dd></dl></dd></dl>
                <p>zh
稗田家的</p>
                <dl><dd>归路上吹起<dl><dd>涅槃西风<sup id="cite_ref-1" class="reference"><a href="#cite_note-1">1</a></sup></dd></dl></dd><dd>她是人吗<dl><dd>是彼岸之人吗<sup id="cite_ref-2" class="reference"><a href="#cite_note-2">2</a></sup><dl><dd><dl><dd><dl><dd><a href="/博丽灵梦">博丽灵梦</a></dd></dl></dd></dl></dd></dl></dd></dl></dd></dl>
                <p>xx</p>
                <p>char
阿求
ja
読み終わったら<br />早めに<br />返してくださいねー
zh
看完以后<br />早点还来<br />好吗~
char
灵梦
ja
…（～♪）
zh
…（～♪）
xx</p>
              </div>
            </div>
        """.trimIndent()

        val result = WikiHtmlParser.parseSync(html)
        val tables = result.blocks.filterIsInstance<WikiBlock.TranslationTable>()
        assertEquals(2, tables.size)

        val poemRow = tables[0].rows.single()
        assertEquals(listOf(0f, 1f, 2f, 1f, 2f, 5f), poemRow.jaLines.map { it.indentEm })
        assertEquals(listOf(0f, 1f, 2f, 1f, 2f, 5f), poemRow.zhLines.map { it.indentEm })
        assertTrue(poemRow.zhLines[2].spans.any { it is WikiInlineSpan.FootnoteRef })
        assertTrue(poemRow.zhLines[4].spans.any { it is WikiInlineSpan.FootnoteRef })
        assertTrue(poemRow.zhLines[5].spans.any { it is WikiInlineSpan.Link && it.targetPage == "博丽灵梦" })

        val dlgRows = tables[1].rows
        assertEquals(2, dlgRows.size)
        assertEquals("阿求", dlgRows[0].speakerSpans.filterIsInstance<WikiInlineSpan.Text>().joinToString("") { it.text })
        assertEquals(3, dlgRows[0].jaLines.size)
        assertEquals(3, dlgRows[0].zhLines.size)
        assertEquals("灵梦", dlgRows[1].speakerSpans.filterIsInstance<WikiInlineSpan.Text>().joinToString("") { it.text })
    }

    @Test
    fun decoupledNoticeTabberAndPagePagerHandlersParseCleanly() {
        val html = """
            <div class="mw-parser-output">
              <div class="page-content-header ambox-notice" title="词条提示"><div class="mbox-text">本页面正在施工完善中。</div></div>
              <div class="tabber">
                <section class="tabber__section">
                  <article class="tabber__panel" data-mw-tabber-title="红魔乡"><p>博丽灵梦登场。</p></article>
                  <article class="tabber__panel" data-mw-tabber-title="妖妖梦"><p>八云紫登场。</p></article>
                </section>
              </div>
              <table><tbody><tr>
                <td>←</td>
                <td><a href="/第一章">第一章</a></td>
                <td><a href="/目录">目录</a></td>
                <td><a href="/第三章">第三章</a></td>
                <td>→</td>
              </tr></tbody></table>
            </div>
        """.trimIndent()

        val result = WikiHtmlParser.parseSync(html)
        val callout = result.blocks.filterIsInstance<WikiBlock.Callout>().firstOrNull()
        assertNotNull("Expected Callout", callout)
        assertEquals("construction", callout!!.tone)

        val tabber = result.blocks.filterIsInstance<WikiBlock.Tabber>().firstOrNull()
        assertNotNull("Expected Tabber", tabber)
        assertEquals(2, tabber!!.tabs.size)
        assertEquals("红魔乡", tabber.tabs[0].title)

        val pager = result.blocks.filterIsInstance<WikiBlock.PagePager>().firstOrNull()
        assertNotNull("Expected PagePager", pager)
        assertEquals("第一章", pager!!.prevTarget)
        assertEquals("目录", pager.centerTarget)
        assertEquals("第三章", pager.nextTarget)
    }

    @Test
    fun disambiguationParserExtractsCollisionInjectedEntriesAndNoticeBox() {
        // Real server-rendered #mw-content-text from https://thwiki.cc/魔理沙
        val renderedHtml = """
            <html><body>
            <div id="mw-content-text" class="mw-body-content mw-content-ltr" lang="zh" dir="ltr">您要访问的页面名称包含或涉及如下几个含义，请选择：<ul><li><b><a href="/%E9%9B%BE%E9%9B%A8%E9%AD%94%E7%90%86%E6%B2%99" title="雾雨魔理沙">雾雨魔理沙</a></b> - 新作角色。普通的魔法使，最爱偷窃书籍</li><li><b><a href="/%E9%9B%BE%E9%9B%A8%E9%AD%94%E7%90%86%E6%B2%99%EF%BC%88%E6%97%A7%E4%BD%9C%E8%A7%92%E8%89%B2%EF%BC%89" title="雾雨魔理沙（旧作角色）">雾雨魔理沙（旧作角色）</a></b> - 旧作角色。魔法使小姐，自负而有实力的普通少女</li><li><b><a href="/%E9%9B%BE%E9%9B%A8%E9%AD%94%E7%90%86%E6%B2%99%EF%BC%88%E8%A5%BF%E6%96%B9%EF%BC%89" title="雾雨魔理沙（西方）">雾雨魔理沙（西方）</a></b> - 西方系列作品角色</li><li><b><a href="/%E9%9B%BE%E9%9B%A8%E9%AD%94%E7%90%86%E6%B2%99%EF%BC%88%E6%AD%A6%E5%8B%87%E5%BD%95%EF%BC%89" title="雾雨魔理沙（武勇录）">雾雨魔理沙（武勇录）</a></b> - 二次同人角色</li></ul><div class="disambig-box"><div class="disambig-box-text"><b>这是一个消歧义页</b>，列出了有相同或相近的标题，或会被以相同的词汇称呼，但內容不同的词条。<br />可以根据您的需求，按照说明访问您真正需要访问的词条。</div></div><div class="mw-parser-output"><div class="disambig-description" style="display:none;">魔理沙 - 作品包含多个名为“魔理沙”的角色</div><div class="disambig-description" style="display:none;">魔理沙 - 消歧义页面</div></div></div>
            </body></html>
        """.trimIndent()

        val block = cc.thbwiki.reader.data.parser.templates.disambiguation.DisambiguationParser
            .parseRenderedHtml(renderedHtml)
        assertNotNull("Expected DisambiguationPage block", block)
        assertEquals(4, block!!.entries.size)
        assertEquals("雾雨魔理沙", block.entries[0].title)
        assertEquals("雾雨魔理沙", block.entries[0].targetPage)
        assertTrue(block.entries[0].description.contains("普通的魔法使"))
        assertEquals("雾雨魔理沙（武勇录）", block.entries[3].targetPage)
        assertEquals("二次同人角色", block.entries[3].description)
        assertEquals("这是一个消歧义页", block.noticeTitle)
        assertTrue(block.noticeBody.contains("相同或相近的标题"))
        assertTrue(block.summaryHint.contains("多个名为“魔理沙”的角色"))
    }

    @Test
    fun decoupledDialogueWorkCardMediaAndHomePortalParsersWorkCleanly() {
        val html = """
            <div class="mw-parser-output">
              <div class="dialogue-card player">
                <div class="dialogue-avatar"><img src="//upload.thbwiki.cc/reimu.png" alt="灵梦"/></div>
                <div class="dialogue-char">博丽灵梦</div>
                <div class="dialogue-content">异变又开始了呢。</div>
              </div>
              <div class="simple_work">
                <div class="simple_work-cover"><img src="//upload.thbwiki.cc/cover.jpg" alt="封面"/></div>
                <div class="simple_work-title"><a href="/东方红魔乡" title="东方红魔乡">东方红魔乡</a></div>
                <div class="simple_work-props"><div>发售：2002年8月11日</div></div>
              </div>
              <div class="bilibili-video-container" data-bvid="BV1xx411c7mD"></div>
              <audio src="/audio/demo.mp3"></audio>
            </div>
        """.trimIndent()

        val result = WikiHtmlParser.parseSync(html)
        val turn = result.blocks.filterIsInstance<WikiBlock.DialogueTurn>().firstOrNull()
        assertNotNull("Expected DialogueTurn", turn)
        assertEquals("博丽灵梦", turn!!.speaker)
        assertTrue(turn.isPlayer)

        val work = result.blocks.filterIsInstance<WikiBlock.WorkCard>().firstOrNull()
        assertNotNull("Expected WorkCard", work)
        assertEquals("东方红魔乡", work!!.title)
        assertEquals("东方红魔乡", work.targetPage)
        assertEquals(1, work.propLines.size)

        val video = result.blocks.filterIsInstance<WikiBlock.VideoCard>().firstOrNull()
        assertNotNull("Expected VideoCard", video)
        assertTrue(video!!.links.any { it.watchUrl.contains("BV1xx411c7mD") })

        val audio = result.blocks.filterIsInstance<WikiBlock.AudioTrack>().firstOrNull()
        assertNotNull("Expected AudioTrack", audio)
        assertEquals("demo.mp3", audio!!.fileName)

        val homeHtml = """
            <div class="game-item">
              <div class="game-cover"><img src="//upload.thbwiki.cc/th19.jpg"/></div>
              <div class="game-title"><a href="/东方兽王园">东方兽王园</a></div>
              <div class="game-info">第19作弹幕对战</div>
            </div>
            <h2>近期热点</h2>
            <ul><li><a href="/例大祭">第二十一回博丽神社例大祭</a></li></ul>
        """.trimIndent()
        val portal = WikiHtmlParser.parseHomePortalSync(homeHtml)
        assertEquals(1, portal.officialWorks.size)
        assertEquals("东方兽王园", portal.officialWorks[0].targetPage)
        assertEquals(1, portal.hotNews.size)
        assertEquals("例大祭", portal.hotNews[0].targetPage)
    }

    @Test
    fun p0AndP1TemplatesParseLyricsHideStaffMultiImageNovelMusicRoomCitationAndSoundCloud() {
        val html = """
            <div class="mw-parser-output">
              <table class="mw-collapsible mw-collapsed wikitable">
                <tbody>
                  <tr><th>剧透折叠标题</th></tr>
                  <tr><td><p>隐藏的正文内容</p></td></tr>
                </tbody>
              </table>
              <p><iframe src="https://w.soundcloud.com/player/?url=https%3A//api.soundcloud.com/tracks/123456789"></iframe></p>
              <table class="wikitable tt-table tt-type-lyrics">
                <tbody>
                  <tr class="tt-lyrics-header"><td class="tt-lyrics"></td><td class="tt-mainh">日文</td><td class="tt-tranh">中文</td></tr>
                  <tr class="tt-main-ja"><td class="tt-time"><div class="poem">00:30.41</div></td><td class="tt-ja"><div class="poem">遠い夕べの</div></td><td class="tt-zh"><div class="poem">远方夕阳中</div></td></tr>
                  <tr class="tt-lyrics-sep"><td class="tt-sep" colspan="3"></td></tr>
                  <tr class="tt-main-ja"><td class="tt-time"><div class="poem">00:44.99</div></td><td class="tt-ja"><div class="poem">甘い嘘</div></td><td class="tt-zh"><div class="poem">甜美的谎言</div></td></tr>
                </tbody>
              </table>
              <div class="stafflist-wrapper">
                <table class="stafflist"><tbody>
                  <tr><td><a href="/稲井ゆう">稲井ゆう</a></td><td></td><td>Tr.1-3/5</td></tr>
                </tbody></table>
              </div>
              <div class="multi-image">
                <div class="multi-image-header">封面对比</div>
                <div class="multi-image-row">
                  <div class="multi-image-item"><div class="thumbimage"><img src="https://upload.thbwiki.cc/a.png" alt="初版"/></div><div class="thumbcaption">初版</div></div>
                  <div class="multi-image-item"><div class="thumbimage"><img src="https://upload.thbwiki.cc/b.png" alt="再版"/></div><div class="thumbcaption">再版</div></div>
                </div>
              </div>
              <div class="novel-text tt-zh">午后之时，那银白色的幻想乡。</div>
              <div class="novel-text tt-header"></div>
              <div class="novel-text tt-zhr">森近霖之助</div>
              <div class="musicroom-citation">
                <div class="tt-category">1面主题曲</div>
                <div class="tt-titlezh"><a href="/妖魔夜行">妖魔夜行</a></div>
                <div class="tt-titleja">妖魔夜行</div>
                <div class="tt-composer">ZUN</div>
                <div class="tt-zh">夜晚的妖怪主题曲。</div>
              </div>
            </div>
        """.trimIndent()

        val result = WikiHtmlParser.parseSync(html)

        val hideBox = result.blocks.filterIsInstance<WikiBlock.Collapsible>().firstOrNull()
        assertNotNull("Expected Collapsible for 模板:Hide", hideBox)
        assertEquals("剧透折叠标题", hideBox!!.title)
        assertTrue(hideBox.initiallyCollapsed)

        val scVideo = result.blocks.filterIsInstance<WikiBlock.VideoCard>().firstOrNull()
        assertNotNull("Expected VideoCard for SoundCloud", scVideo)
        assertEquals("SoundCloud", scVideo!!.links.first().platform)

        val lyrics = result.blocks.filterIsInstance<WikiBlock.LyricsSheet>().firstOrNull()
        assertNotNull("Expected LyricsSheet", lyrics)
        assertTrue(lyrics!!.hasTimeCodes)
        assertTrue(lyrics.hasTranslation)
        assertEquals(3, lyrics.lines.size)
        assertTrue(lyrics.lines[1].isSeparator)

        val staff = result.blocks.filterIsInstance<WikiBlock.StaffList>().firstOrNull()
        assertNotNull("Expected StaffList", staff)
        assertEquals("Tr.1-3/5", staff!!.entries.first().roleOrTracks)

        val multi = result.blocks.filterIsInstance<WikiBlock.MultiImageRow>().firstOrNull()
        assertNotNull("Expected MultiImageRow", multi)
        assertEquals("封面对比", multi!!.header)
        assertEquals(2, multi.items.size)

        val novel = result.blocks.filterIsInstance<WikiBlock.NovelSection>().firstOrNull()
        assertNotNull("Expected NovelSection", novel)
        assertEquals(3, novel!!.paragraphs.size)
        assertTrue(novel.paragraphs[1].isSceneBreak)
        assertTrue(novel.paragraphs[2].isRightAligned)

        val mrCite = result.blocks.filterIsInstance<WikiBlock.MusicRoomCitation>().firstOrNull()
        assertNotNull("Expected MusicRoomCitation", mrCite)
        assertEquals("妖魔夜行", mrCite!!.titleZh)
        assertEquals("ZUN", mrCite.composer)
    }

    @Test
    fun p2TemplatesAndExtensionsParseKeyCapMathCodeCategoryTreeStoreSysReqAndBooths() {
        val html = """
            <div class="mw-parser-output">
              <p>按住 <kbd class="keyboard-key nowrap">⇧ Shift</kbd> 低速移动，能量公式为 <span class="smj-container">[math]\displaystyle{ E = mc^2 + \frac{1}{2} \alpha }[/math]</span>。</p>
              <div class="mw-highlight mw-highlight-lang-lua mw-content-ltr" dir="ltr"><pre><span></span><span class="kd">local</span> x = 1</pre></div>
              <div class="CategoryTreeTag">
                <div class="CategoryTreeSection">
                  <div class="CategoryTreeItem"><a href="/分类:官方游戏" title="分类:官方游戏">官方游戏</a></div>
                  <div class="CategoryTreeChildren">
                    <div class="CategoryTreeSection">
                      <div class="CategoryTreeItem"><a href="/分类:旧作" title="分类:旧作">旧作</a></div>
                    </div>
                  </div>
                </div>
              </div>
              <table class="wikitable doujininfo" border="1">
                <tbody>
                  <tr><th colspan="3">通贩信息</th></tr>
                  <tr><td class="label">官方通贩</td><td colspan="2"><a class="external text" href="https://store.steampowered.com/">Steam</a></td></tr>
                  <tr><td class="label">授权代理</td><td colspan="2"><a class="external text" href="https://www.melonbooks.co.jp/">Melonbooks</a></td></tr>
                </tbody>
              </table>
              <table class="wikitable" border="1">
                <tbody>
                  <tr><th colspan="2">配置需求</th></tr>
                  <tr><td><b>CPU</b></td><td>Pentium 1.2GHz 以上</td></tr>
                  <tr><td><b>内存</b></td><td>1GB 以上</td></tr>
                  <tr><td colspan="2">※ 通信对战功能在支持范围之外。</td></tr>
                </tbody>
              </table>
              <table class="wikitable doujininfo" border="1">
                <tbody>
                  <tr><th>摊位编号</th><th>社团名称</th><th>官网页面</th><th>宣传页面</th><th>备注</th></tr>
                  <tr><td>东-03ab</td><td><a href="/THB梦缘社">THBWiki</a></td><td><a class="external text" href="https://dream.thwiki.cc/">官网</a></td><td><a class="external text" href="https://weibo.com/">微博</a></td><td>另有PC98试玩</td></tr>
                </tbody>
              </table>
            </div>
        """.trimIndent()

        val result = WikiHtmlParser.parseSync(html)

        val p = result.blocks.filterIsInstance<WikiBlock.Paragraph>().firstOrNull()
        assertNotNull("Expected Paragraph with KeyCap & MathFormula", p)
        assertTrue(p!!.spans.any { it is WikiInlineSpan.KeyCap && it.text == "⇧ Shift" })
        val math = p.spans.filterIsInstance<WikiInlineSpan.MathFormula>().firstOrNull()
        assertNotNull("Expected MathFormula", math)
        assertTrue(math!!.displayText.contains("mc²"))
        assertTrue(math.displayText.contains("α"))

        val code = result.blocks.filterIsInstance<WikiBlock.CodeBlock>().firstOrNull()
        assertNotNull("Expected CodeBlock", code)
        assertEquals("LUA", code!!.language)
        assertTrue(code.code.contains("local x = 1"))

        val catTree = result.blocks.filterIsInstance<WikiBlock.CategoryTree>().firstOrNull()
        assertNotNull("Expected CategoryTree", catTree)
        assertEquals(2, catTree!!.nodes.size)
        assertEquals(0, catTree.nodes[0].depth)
        assertEquals(1, catTree.nodes[1].depth)

        val store = result.blocks.filterIsInstance<WikiBlock.StoreLinks>().firstOrNull()
        assertNotNull("Expected StoreLinks", store)
        assertEquals(2, store!!.channels.size)
        assertEquals("官方通贩", store.channels[0].label)

        val sysReq = result.blocks.filterIsInstance<WikiBlock.SystemRequirements>().firstOrNull()
        assertNotNull("Expected SystemRequirements", sysReq)
        assertEquals(2, sysReq!!.specs.size)
        assertEquals(1, sysReq.notes.size)

        val booths = result.blocks.filterIsInstance<WikiBlock.BoothDirectory>().firstOrNull()
        assertNotNull("Expected BoothDirectory", booths)
        assertEquals(1, booths!!.booths.size)
        assertEquals("东-03ab", booths.booths[0].code)
        assertEquals("THBWiki", booths.booths[0].circlePlainName)
    }

    @Test
    fun helpCommonAndSpecialCodeEffectsParseUnderlineSubSupTooltipHrCenterHatnoteAndScrollableImages() {
        val html = """
            <div class="mw-parser-output">
              <div style="text-align: center">居中文字</div>
              <p><u>下划线</u> <small>小字</small> H<sub>2</sub>O x<sup>2</sup> <span title="东方主题Wiki" style="border-bottom:1px dotted">THBWiki</span></p>
              <hr />
              <div class="disambig-box">
                <div class="disambig-box-text">
                  <div class="mw-collapsible">
                    <div class="mw-collapsible-caption"><b>本文介绍的是：</b>东方文花帖（游戏）。</div>
                    <div class="mw-collapsible-content"><ul><li><a href="/东方文花帖（书籍）">东方文花帖（书籍）</a></li></ul></div>
                  </div>
                </div>
              </div>
              <div class="thumb tnone"><div class="thumbinner"><div class="overflowbugx" style="overflow:auto;"><img src="https://upload.thbwiki.cc/wide.jpg" width="1600" height="400"/></div><div class="thumbcaption">东方集合绘</div></div></div>
              <div class="thumb tleft"><div class="thumbinner"><div class="overflowbugy" style="height:300px;overflow:auto;"><img src="https://upload.thbwiki.cc/tall.jpg" width="250" height="1487"/></div><div class="thumbcaption">竖长集合绘</div></div></div>
            </div>
        """.trimIndent()

        val result = WikiHtmlParser.parseSync(html)

        val paragraphs = result.blocks.filterIsInstance<WikiBlock.Paragraph>()
        assertTrue(paragraphs.any { it.alignCenter })
        val richP = paragraphs.first { !it.alignCenter }
        assertTrue(richP.spans.any { it is WikiInlineSpan.Text && it.underline })
        assertTrue(richP.spans.any { it is WikiInlineSpan.Text && it.small })
        assertTrue(richP.spans.any { it is WikiInlineSpan.Text && it.subscript && it.text == "2" })
        assertTrue(richP.spans.any { it is WikiInlineSpan.Text && it.superscript && it.text == "2" })
        assertTrue(richP.spans.any { it is WikiInlineSpan.Tooltip && it.text == "THBWiki" && it.hint == "东方主题Wiki" })

        assertTrue(result.blocks.any { it is WikiBlock.Divider })

        val hatnote = result.blocks.filterIsInstance<WikiBlock.DisambigHatnote>().firstOrNull()
        assertNotNull("Expected DisambigHatnote", hatnote)
        assertTrue(hatnote!!.detailBlocks.isNotEmpty())

        val scrollImgs = result.blocks.filterIsInstance<WikiBlock.ScrollableImage>()
        assertEquals(2, scrollImgs.size)
        assertTrue(scrollImgs[0].isPanoramic)
        assertTrue(!scrollImgs[1].isPanoramic)
    }

    @Test
    fun fullPageParseSplitsLeadSectionsSubheadingsDuplicateTitlesAndExcludesDtFromToc() {
        val html = """
            <div class="mw-parser-output">
              <table class="infobox">
                <tbody>
                  <tr><th colspan="2">博丽灵梦</th></tr>
                  <tr><th>种族</th><td>人类</td></tr>
                </tbody>
              </table>
              <p>导语介绍段落，含行内图标<img src="https://upload.thbwiki.cc/p.gif" width="24" height="24" alt="P点" />与<a href="/博丽神社">博丽神社</a>。</p>
              <dl><dt>术语提示</dt><dd>定义列表中的 dt 不应被切分为顶层章节。</dd></dl>
              <h2><span class="mw-headline" id="基本信息">基本信息</span></h2>
              <p>第一处基本信息正文。</p>
              <h3><span class="mw-headline" id="姓名">姓名</span></h3>
              <p>关于姓名的考据。</p>
              <div class="mw-heading mw-heading2"><h2 id="基本信息_2">基本信息</h2></div>
              <p>第二处同名章节（如不同作品）。</p>
              <h2><span class="mw-headline" id="注释">注释</span></h2>
              <ol class="references">
                <li id="cite_note-1"><span class="reference-text">参考文献一条。</span></li>
              </ol>
            </div>
        """.trimIndent()

        val apiSections = listOf(
            WikiSection(index = "1", level = 1, title = "基本信息", number = "1", anchor = "基本信息", htmlLevel = 2),
            WikiSection(index = "2", level = 2, title = "姓名", number = "1.1", anchor = "姓名", htmlLevel = 3),
            WikiSection(index = "3", level = 1, title = "基本信息", number = "2", anchor = "基本信息_2", htmlLevel = 2),
            WikiSection(index = "4", level = 1, title = "注释", number = "3", anchor = "注释", htmlLevel = 2)
        )

        val parsed = WikiHtmlParser.parseSync(html, apiSections = apiSections)

        // Lead preserves Infobox, inline-sprite Paragraph, and <dl><dt>/<dd> as DefinitionList (never Quote or section)
        assertTrue(parsed.leadBlocks.any { it is WikiBlock.Infobox })
        val leadPara = parsed.leadBlocks.filterIsInstance<WikiBlock.Paragraph>().first()
        assertTrue(leadPara.spans.any { it is WikiInlineSpan.InlineImage && it.widthPx == 24 })
        assertTrue(leadPara.spans.any { it is WikiInlineSpan.Link && it.targetPage == "博丽神社" })
        val defList = parsed.leadBlocks.filterIsInstance<WikiBlock.DefinitionList>().single()
        assertEquals(1, defList.items.size)
        assertTrue(defList.items.first().termSpans.any { it is WikiInlineSpan.Text && it.text.contains("术语提示") })
        assertTrue(defList.items.first().descriptionSpans.any { it is WikiInlineSpan.Text && it.text.contains("定义列表") })
        assertTrue(parsed.leadBlocks.none { it is WikiBlock.Quote })

        // Exactly 3 top-level sections in document order, with duplicate titles mapped to distinct indices
        assertEquals(listOf("1", "3", "4"), parsed.sections.map { it.section.index })
        assertEquals(listOf("基本信息", "基本信息_2", "注释"), parsed.sections.map { it.section.anchor })

        // First section must not duplicate its own h2, and must keep h3 "姓名" inside its blocks
        val sec1 = parsed.sections[0]
        assertTrue(sec1.blocks.none { it is WikiBlock.Heading && it.level == 2 })
        val subH3Idx = sec1.blocks.indexOfFirst { it is WikiBlock.Heading && it.level == 3 && it.text == "姓名" }
        assertTrue("Expected h3 姓名 inside section 1", subH3Idx >= 0)

        // Anchor map resolves both duplicate top-level anchors and nested subheading accurately
        assertEquals(WikiAnchorTarget.SectionHeader("1"), parsed.anchorTargets["基本信息"])
        assertEquals(WikiAnchorTarget.SectionHeader("3"), parsed.anchorTargets["基本信息 2"])
        assertEquals(WikiAnchorTarget.SectionBlock("1", subH3Idx), parsed.anchorTargets["姓名"])

        // Without apiSections, parser synthesizes hierarchical TOC numbers automatically
        val synthesized = WikiHtmlParser.parseSync(html)
        assertEquals(4, synthesized.tocSections.size)
        assertEquals(listOf("1", "1.1", "2", "3"), synthesized.tocSections.map { it.number })
        assertEquals(3, synthesized.sections.size)
    }

    @Test
    fun fullPageMixedDslAndNormalSectionsKeepDslParsersScopedPerSection() {
        val html = """
            <div class="mw-parser-output">
              <p>导语正常段落，包含<a href="/博丽灵梦">博丽灵梦</a>和行内图<img src="https://upload.thbwiki.cc/dot.png" width="20" height="20" />。</p>
              <h2><span class="mw-headline" id="MusicRoom">MusicRoom</span></h2>
              <p>category
1面主题曲
titleJA=妖魔夜行
titleZH=<a href="/妖魔夜行">妖魔夜行</a>
composer=ZUN
ja
夜の妖怪のテーマです。
zh
夜晚妖怪的主题曲。</p>
              <h2><span class="mw-headline" id="故事正文">故事正文</span></h2>
              <p>jah
第一章
zhh
第一章
ja
幻想郷の朝。
zh
幻想乡的清晨。</p>
              <h2><span class="mw-headline" id="说明">说明</span></h2>
              <p>结尾普通段落，提及 category 字样也不应被吞掉，且保留<a href="/东方红魔乡">东方红魔乡</a>链接。</p>
            </div>
        """.trimIndent()

        val parsed = WikiHtmlParser.parseSync(html)

        // Lead paragraph must NOT be mangled by MusicRoomDslParser or BilingualDslParser
        val leadPara = parsed.leadBlocks.filterIsInstance<WikiBlock.Paragraph>().single()
        assertTrue(leadPara.spans.any { it is WikiInlineSpan.Link && it.targetPage == "博丽灵梦" })
        assertTrue(leadPara.spans.any { it is WikiInlineSpan.InlineImage && it.widthPx == 20 })

        assertEquals(3, parsed.sections.size)

        // Section 1 -> MusicRoomSection
        val mrSection = parsed.sections[0]
        assertEquals("MusicRoom", mrSection.section.title)
        val mrBlock = mrSection.blocks.filterIsInstance<WikiBlock.MusicRoomSection>().single()
        assertEquals("妖魔夜行", mrBlock.tracks.single().titleZh)

        // Section 2 -> BilingualSection
        val biSection = parsed.sections[1]
        assertEquals("故事正文", biSection.section.title)
        assertTrue(biSection.blocks.any { it is WikiBlock.BilingualSection })

        // Section 3 -> Normal Paragraph preserving links
        val tailSection = parsed.sections[2]
        assertEquals("说明", tailSection.section.title)
        val tailPara = tailSection.blocks.filterIsInstance<WikiBlock.Paragraph>().single()
        assertTrue(tailPara.spans.any { it is WikiInlineSpan.Link && it.targetPage == "东方红魔乡" })
    }

    @Test
    fun fullPageResolvesCustomDomAnchorsAndPlacesJqPlotChartsInline() {
        val html = """
            <div class="mw-parser-output">
              <p><span id="顶部别名"></span></p>
              <p>导语段落。</p>
              <h2><span class="mw-headline" id="统计图表">统计图表</span></h2>
              <div class="srf-jqplot-bar" id="jqplot-bar-1"></div>
              <table class="wikitable" id="数据总表">
                <tbody>
                  <tr><th>项目</th><th>数值</th></tr>
                  <tr id="关键行-1"><td>得票</td><td>1024</td></tr>
                </tbody>
              </table>
              <div class="mw-collapsible mw-collapsed">
                <div>折叠详情</div>
                <div class="mw-collapsible-content">
                  <h3><span class="mw-headline" id="折叠内锚点">折叠内锚点</span></h3>
                  <p>内部内容</p>
                </div>
              </div>
            </div>
        """.trimIndent()

        val inlineChart = WikiBlock.StatChart(
            chartId = "jqplot-bar-1",
            title = "角色票数统计",
            chartType = "bar",
            points = listOf(ChartDataPoint("博丽灵梦", 1024.0))
        )
        val fallbackChart = WikiBlock.StatChart(
            chartId = "jqplot-extra-2",
            title = "趋势补充",
            chartType = "line",
            points = listOf(ChartDataPoint("2025", 500.0))
        )

        val parsed = WikiHtmlParser.parseSync(
            html = html,
            chartsById = linkedMapOf(
                inlineChart.chartId to inlineChart,
                fallbackChart.chartId to fallbackChart
            )
        )

        // Empty <span id="顶部别名"> attaches cleanly to the next lead paragraph
        assertEquals(WikiAnchorTarget.LeadBlock(0), parsed.anchorTargets["顶部别名"])

        val chartSec = parsed.sections.single()
        // Inline chart placed at index 0 inside 统计图表 section, DataTable at index 1, Collapsible at index 2, fallback chart at index 3
        assertTrue(chartSec.blocks[0] is WikiBlock.StatChart)
        assertEquals("jqplot-bar-1", (chartSec.blocks[0] as WikiBlock.StatChart).chartId)
        assertTrue(chartSec.blocks[1] is WikiBlock.DataTable)
        assertTrue(chartSec.blocks[2] is WikiBlock.Collapsible)
        assertTrue(chartSec.blocks[3] is WikiBlock.StatChart)
        assertEquals("jqplot-extra-2", (chartSec.blocks[3] as WikiBlock.StatChart).chartId)

        // Custom table/tr/collapsible DOM IDs map directly to their exact section blocks
        assertEquals(WikiAnchorTarget.SectionBlock(chartSec.section.index, 1), parsed.anchorTargets["数据总表"])
        assertEquals(WikiAnchorTarget.SectionBlock(chartSec.section.index, 1), parsed.anchorTargets["关键行-1"])
        assertEquals(WikiAnchorTarget.SectionBlock(chartSec.section.index, 2), parsed.anchorTargets["折叠内锚点"])
    }
}
