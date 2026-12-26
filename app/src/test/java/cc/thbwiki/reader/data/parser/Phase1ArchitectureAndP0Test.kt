package cc.thbwiki.reader.data.parser

import cc.thbwiki.reader.data.model.WikiAnchorTarget
import cc.thbwiki.reader.data.model.WikiBlock
import cc.thbwiki.reader.data.model.WikiInlineSpan
import cc.thbwiki.reader.data.parser.templates.BlockTemplateRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Phase 1 regression test suite covering:
 * - C3: `span.thcsearchlinks` / `.template-search-link` empty-text external search link recovery
 * - C4: `<dl><dt><dd>` -> `WikiBlock.DefinitionList` & `<pre>` -> `WikiBlock.CodeBlock` (decoupled from Quote)
 * - C5: `模板:黑幕` (`.inside` / `.template-heimu`), `模板:Info` (`.common-box`), `模板:Fmbox` (`.fmbox`),
 *   and `模板:限制头部` (`danger` tone)
 * - C6: `Widget:nico` (`ext.nicovideo.jp/thumb/`), `Widget:thvideo` (`.thvideo-video-container`),
 *   and Pass 1 `.template-embed[data-thb-platform][data-thb-id]`
 * - C7: `模板:子页导航` multi-branch routes (`prevLinks` / `nextLinks`) & Pass 1 `.template-subpage-nav`
 * - C22 + C24 foundation: `BlockTemplateRegistry` & Pass 1 `.template-*` / `data-thb-*` contract-first parsing
 */
class Phase1ArchitectureAndP0Test {

    @Test
    fun blockTemplateRegistryMaintainsDeterministicPriorityOrder() {
        val ids = BlockTemplateRegistry.registeredIds()
        assertTrue(ids.contains("contract_ignore"))
        assertTrue(ids.contains("media_embed"))
        assertTrue(ids.contains("navbox"))
        assertTrue(ids.contains("notice_container"))
        assertTrue(ids.contains("quote_container"))
        assertTrue(ids.indexOf("contract_ignore") < ids.indexOf("media_embed"))
        assertTrue(ids.indexOf("media_embed") < ids.indexOf("collapsible_container"))
    }

    @Test
    fun c3RecoversEmptyTextThcSearchLinksAndFutureContractSearchLinks() {
        val html = """
            <div class="mw-parser-output">
              <p>作词：<a href="/ZUN">ZUN</a> <span class="thcsearchlinks"><a rel="nofollow" class="external text" href="https://cd.thwiki.cc?lyric=ZUN&amp;fromwiki=Test"><span title="ZUN作词"></span></a></span></p>
              <p>专辑检索：<span class="thcsearchlinks"><a class="external text" href="https://cd.thwiki.cc?album=Scarlet"><span></span></a></span></p>
              <p>契约检索：<span class="thcsearchlinks template-search-link" data-thb-label="同人音乐流通检索"><a class="external text" href="https://cd.thwiki.cc?circle=SOUND_HOLIC"><span></span></a></span></p>
            </div>
        """.trimIndent()

        val parsed = WikiHtmlParser.parseSync(html)
        val paragraphs = parsed.blocks.filterIsInstance<WikiBlock.Paragraph>()
        assertEquals(3, paragraphs.size)

        val action1 = paragraphs[0].spans.filterIsInstance<WikiInlineSpan.SearchAction>().single()
        assertEquals("ZUN作词", action1.label)
        assertTrue(!action1.isSimilarTrack)
        assertTrue(action1.url.startsWith("https://cd.thwiki.cc?lyric=ZUN"))

        val action2 = paragraphs[1].spans.filterIsInstance<WikiInlineSpan.SearchAction>().single()
        assertEquals("流通检索", action2.label)
        assertTrue(!action2.isSimilarTrack)
        assertEquals("https://cd.thwiki.cc?album=Scarlet", action2.url)

        val action3 = paragraphs[2].spans.filterIsInstance<WikiInlineSpan.SearchAction>().single()
        assertEquals("同人音乐流通检索", action3.label)
        assertTrue(!action3.isSimilarTrack)
        assertEquals("https://cd.thwiki.cc?circle=SOUND_HOLIC", action3.url)
    }

    @Test
    fun c4DecouplesDlAndPreFromQuoteBlocksWhilePreservingAnchors() {
        val html = """
            <div class="mw-parser-output">
              <dl id="第10届">
                <dt>第10届博丽神社例大祭</dt>
                <dd>参演社团：<a href="/岸田教团">岸田教团</a></dd>
                <dd>现场演奏《明星火箭》</dd>
              </dl>
              <pre>Stage 1: Reimu
Score: 100,000</pre>
            </div>
        """.trimIndent()

        val parsed = WikiHtmlParser.parseSync(html)
        assertTrue("Neither <dl> nor <pre> should produce WikiBlock.Quote", parsed.blocks.none { it is WikiBlock.Quote })

        val defList = parsed.blocks.filterIsInstance<WikiBlock.DefinitionList>().single()
        assertEquals(2, defList.items.size)
        assertTrue(defList.items[0].termSpans.any { it is WikiInlineSpan.Text && it.text.contains("第10届博丽神社例大祭") })
        assertTrue(defList.items[0].descriptionSpans.any { it is WikiInlineSpan.Link && it.targetPage == "岸田教团" })
        assertTrue(defList.items[1].termSpans.isEmpty())
        assertTrue(defList.items[1].descriptionSpans.any { it is WikiInlineSpan.Text && it.text.contains("明星火箭") })
        assertEquals(WikiAnchorTarget.LeadBlock(0), parsed.anchorTargets["第10届"])

        val code = parsed.blocks.filterIsInstance<WikiBlock.CodeBlock>().single()
        assertEquals("", code.language)
        assertTrue(code.code.contains("Stage 1: Reimu"))
        assertTrue(code.code.contains("Score: 100,000"))
    }

    @Test
    fun c5FixesHeimuInsideInfoCommonBoxFmboxAndRestrictedDangerHeader() {
        val html = """
            <div class="mw-parser-output">
              <div title="" class="page-content-header searchaux danger">
                本页含有<span style="color:red;font-weight: bold;">R-18内容</span>，未必适合所有读者。
              </div>
              <table class="common-box" style="border-left: 10px solid #1e90ff;">
                <tbody>
                  <tr>
                    <td><img src="https://upload.thbwiki.cc/Icon-info.png" width="50" height="50" /></td>
                    <td><div>本词条附有高分辨率扫图来源说明。</div></td>
                  </tr>
                </tbody>
              </table>
              <table class="plainlinks fmbox fmbox-warning">
                <tbody>
                  <tr><td class="mbox-text">这是页脚警告信息框。</td></tr>
                </tbody>
              </table>
              <p>隐藏真相：<span class="inside" title="你知道的太多了">其实这是黑幕</span>，以及<span class="inside template-heimu">新版黑幕</span>。</p>
            </div>
        """.trimIndent()

        val parsed = WikiHtmlParser.parseSync(html)
        val callouts = parsed.blocks.filterIsInstance<WikiBlock.Callout>()
        assertEquals(3, callouts.size)

        assertEquals("danger", callouts[0].tone)
        assertEquals("内容限制警示", callouts[0].title)
        assertTrue(callouts[0].text.contains("R-18内容"))

        assertEquals("info", callouts[1].tone)
        assertTrue(callouts[1].text.contains("高分辨率扫图"))
        assertNotNull(callouts[1].iconUrl)

        assertEquals("danger", callouts[2].tone)
        assertTrue(callouts[2].text.contains("页脚警告信息框"))

        val p = parsed.blocks.filterIsInstance<WikiBlock.Paragraph>().single()
        val heimus = p.spans.filterIsInstance<WikiInlineSpan.Heimu>()
        assertEquals(2, heimus.size)
        assertEquals("其实这是黑幕", heimus[0].text)
        assertEquals("新版黑幕", heimus[1].text)
    }

    @Test
    fun c6ParsesNicoThumbIframeThVideoWidgetAndContractMediaEmbeds() {
        val html = """
            <div class="mw-parser-output">
              <p><iframe src="https://ext.nicovideo.jp/thumb/sm12345678" width="312" height="176"></iframe></p>
              <table class="wikitable thvideo-video-container" data-vid="42" data-page="2" data-title="第4回东方NICO童祭OP">
                <tbody>
                  <tr><th><a class="thvideo-title external text" href="//thvideo.tv/v/th42#2">第4回东方NICO童祭OP</a></th></tr>
                </tbody>
              </table>
              <div class="template-embed template-embed-bandlab" data-thb-platform="bandlab" data-thb-id="abc-999" data-thb-label="BandLab 试听版"></div>
              <div class="template-audio">
                <div class="template-audio-title">竹取飞翔 (Demo)</div>
                <audio src="/audio/taketori.mp3"></audio>
              </div>
            </div>
        """.trimIndent()

        val parsed = WikiHtmlParser.parseSync(html)
        val videoCard = parsed.blocks.filterIsInstance<WikiBlock.VideoCard>().single()
        assertEquals(3, videoCard.links.size)

        val nico = videoCard.links.first { it.platform == "Niconico" }
        assertEquals("https://www.nicovideo.jp/watch/sm12345678", nico.watchUrl)
        assertEquals("sm12345678", nico.videoId)

        val thv = videoCard.links.first { it.platform == "东方视频站" }
        assertEquals("第4回东方NICO童祭OP", thv.label)
        assertEquals("https://thvideo.tv/v/th42#2", thv.watchUrl)

        val bandlab = videoCard.links.first { it.platform == "BandLab" }
        assertEquals("BandLab 试听版", bandlab.label)
        assertEquals("https://www.bandlab.com/revisions/abc-999", bandlab.watchUrl)

        val audio = parsed.blocks.filterIsInstance<WikiBlock.AudioTrack>().single()
        assertEquals("竹取飞翔 (Demo)", audio.title)
        assertTrue(audio.audioUrl.endsWith("/audio/taketori.mp3"))
    }

    @Test
    fun c7PreservesAllBranchingLinksInSubpagePagerLegacyAndContractModes() {
        val legacyHtml = """
            <div class="mw-parser-output">
              <table style="width: 40%;">
                <tbody>
                  <tr>
                    <td>&lt;</td>
                    <td><a href="/东方永夜抄/Stage_4A">Stage 4A</a><br/><a href="/东方永夜抄/Stage_4B">Stage 4B</a></td>
                    <td><a href="/东方永夜抄/攻略">东方永夜抄</a></td>
                    <td><a href="/东方永夜抄/Stage_6A">Stage 6A</a><br/><a href="/东方永夜抄/Stage_6B">Stage 6B</a></td>
                    <td>&gt;</td>
                  </tr>
                </tbody>
              </table>
            </div>
        """.trimIndent()

        val legacyPager = WikiHtmlParser.parseSync(legacyHtml).blocks.filterIsInstance<WikiBlock.PagePager>().single()
        assertEquals(listOf("Stage 4A", "Stage 4B"), legacyPager.resolvedPrevLinks.map { it.title })
        assertEquals(listOf("东方永夜抄/Stage 4A", "东方永夜抄/Stage 4B"), legacyPager.resolvedPrevLinks.map { it.targetPage })
        assertEquals("东方永夜抄", legacyPager.centerTitle)
        assertEquals(listOf("Stage 6A", "Stage 6B"), legacyPager.resolvedNextLinks.map { it.title })
        assertEquals("东方永夜抄/Stage 4A", legacyPager.prevTarget)
        assertEquals("东方永夜抄/Stage 6A", legacyPager.nextTarget)

        val contractHtml = """
            <div class="mw-parser-output">
              <table class="template-subpage-nav">
                <tbody>
                  <tr>
                    <td class="template-subpage-nav-arrow-prev">‹</td>
                    <td class="template-subpage-nav-prev"><a href="/前话">前话</a></td>
                    <td class="template-subpage-nav-center">本话</td>
                    <td class="template-subpage-nav-next"><a href="/后话A">后话A</a> / <a href="/后话B">后话B</a></td>
                    <td class="template-subpage-nav-arrow-next">›</td>
                  </tr>
                </tbody>
              </table>
            </div>
        """.trimIndent()

        val contractPager = WikiHtmlParser.parseSync(contractHtml).blocks.filterIsInstance<WikiBlock.PagePager>().single()
        assertEquals(1, contractPager.resolvedPrevLinks.size)
        assertEquals(2, contractPager.resolvedNextLinks.size)
        assertEquals("本话", contractPager.centerTitle)
    }

    @Test
    fun c22ContractFirstPass1MatchesFutureBatch1To6SemanticTemplatesDeterministically() {
        val html = """
            <div class="mw-parser-output">
              <div class="template-quote template-tquote">
                <div class="template-quote-decor"><img src="https://upload.thbwiki.cc/decor.svg" alt="" width="20" height="20" /></div>
                <div class="template-quote-body">契约优先角引号引文。</div>
                <div class="template-quote-cite">——幻想乡缘起</div>
              </div>
              <div class="template-mobile-duplicate"><p>移动端重复内容应被跳过</p></div>
              <table class="wikitable template-infobox template-infobox-circle">
                <tbody>
                  <tr><th colspan="2">上海爱丽丝幻乐团</th></tr>
                  <tr><th>主宰</th><td>ZUN</td></tr>
                </tbody>
              </table>
              <table class="wikitable template-store-links">
                <tbody>
                  <tr><th>购买渠道</th></tr>
                  <tr><td>官方</td><td><a class="external text" href="https://booth.pm/">BOOTH</a></td></tr>
                </tbody>
              </table>
              <table class="wikitable template-sysreq">
                <tbody>
                  <tr><th>运行规格</th></tr>
                  <tr><td>平台</td><td>Windows 10</td></tr>
                </tbody>
              </table>
              <table class="wikitable template-booth-list">
                <tbody>
                  <tr><th>编号</th><th>参展者</th></tr>
                  <tr><td class="template-booth-code">A-01</td><td class="template-booth-circle"><a href="/红魔馆">红魔馆</a></td></tr>
                </tbody>
              </table>
              <table class="template-spellcard-showcase">
                <tbody>
                  <tr>
                    <td class="template-spellcard-media"><img src="https://upload.thbwiki.cc/sc.png" width="320" height="240" alt="梦想封印" /></td>
                    <td class="template-spellcard-desc">这是一段超过四百五十个字符也能被契约模式精准识别的符卡介绍文本。</td>
                  </tr>
                </tbody>
              </table>
              <table class="template-layout-split template-book-layout">
                <tbody>
                  <tr><td><p>左栏正文</p></td><td><p>右栏正文</p></td></tr>
                </tbody>
              </table>
              <table class="template-manual-spec" border="0">
                <tbody>
                  <tr><td>机体</td><td>博丽灵梦</td></tr>
                  <tr><td>装备</td><td>阴阳玉</td></tr>
                </tbody>
              </table>
              <table class="navbox template-neta-filter" id="filter">
                <tbody>
                  <tr><th class="navbox-title">捏他筛选</th></tr>
                  <tr><td class="navbox-list"><a href="/捏他">全部</a></td></tr>
                </tbody>
              </table>
            </div>
        """.trimIndent()

        val parsed = WikiHtmlParser.parseSync(html)

        // 1. Contract Quote
        val quote = parsed.blocks.filterIsInstance<WikiBlock.Quote>().single()
        assertEquals(WikiBlock.QuoteStyle.CORNER_BRACKET, quote.style)
        assertTrue(quote.spans.any { it is WikiInlineSpan.Text && it.text.contains("契约优先角引号引文") })
        assertTrue(quote.attributionSpans.any { it is WikiInlineSpan.Text && it.text.contains("幻想乡缘起") })

        // 2. Mobile duplicate skipped
        assertTrue(parsed.blocks.filterIsInstance<WikiBlock.Paragraph>().none { p ->
            p.spans.any { it is WikiInlineSpan.Text && it.text.contains("移动端重复内容") }
        })

        // 3. Infobox, StoreLinks, SystemReq, BoothDirectory, MediaShowcase
        assertEquals("上海爱丽丝幻乐团", parsed.blocks.filterIsInstance<WikiBlock.Infobox>().single().title)
        assertEquals("BOOTH", parsed.blocks.filterIsInstance<WikiBlock.StoreLinks>().single().channels.single().spans.filterIsInstance<WikiInlineSpan.Link>().single().text)
        assertEquals("运行规格", parsed.blocks.filterIsInstance<WikiBlock.SystemRequirements>().single().title)
        assertEquals("A-01", parsed.blocks.filterIsInstance<WikiBlock.BoothDirectory>().single().booths.single().code)
        assertEquals(1, parsed.blocks.filterIsInstance<WikiBlock.MediaShowcase>().single().images.size)

        // 4. Layout-split unwrapped into paragraphs, while template-manual-spec stays a DataTable (not Infobox or unwrapped)
        val paragraphs = parsed.blocks.filterIsInstance<WikiBlock.Paragraph>()
        assertTrue(paragraphs.any { p -> p.spans.any { it is WikiInlineSpan.Text && it.text.contains("左栏正文") } })
        assertTrue(paragraphs.any { p -> p.spans.any { it is WikiInlineSpan.Text && it.text.contains("右栏正文") } })
        assertTrue(parsed.blocks.filterIsInstance<WikiBlock.DataTable>().any { dt ->
            dt.rows.any { row -> row.any { cell -> cell.spans.any { it is WikiInlineSpan.Text && it.text.contains("阴阳玉") } } }
        })

        // 5. Filter table with class="navbox" and id="filter" must NOT pollute navboxes
        assertTrue("table.navbox#filter must be excluded from navboxes", parsed.navboxes.isEmpty())

        // 6. Contract HomePortal selectors
        val homeHtml = """
            <div class="template-home-hot-news"><ul><li><a href="/热点词条">热点活动</a></li></ul></div>
            <div class="template-home-official-updates"><ul><li>[新增] <a href="/新官方词条">新官方词条</a> 简介</li></ul></div>
        """.trimIndent()
        val portal = WikiHtmlParser.parseHomePortalSync(homeHtml)
        assertEquals("热点词条", portal.hotNews.single().targetPage)
        assertEquals("新官方词条", portal.officialUpdates.single().targetPage)
    }
}
