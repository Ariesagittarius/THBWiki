package cc.thbwiki.reader.data.parser

import cc.thbwiki.reader.data.model.WikiAnchorTarget
import cc.thbwiki.reader.data.model.WikiBlock
import cc.thbwiki.reader.data.model.WikiInlineSpan
import cc.thbwiki.reader.data.parser.templates.BlockTemplateRegistry
import cc.thbwiki.reader.data.parser.templates.TemplateParserRegistry
import cc.thbwiki.reader.data.parser.templates.style.CssColorParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Phase 3 & C25 regression suite covering:
 * - C15: `.hide-header` / `.template-hidden-heading` & `.toclimit-N` TOC depth limiting
 * - C16: `.neta-card` (`模板:捏他列表`) & `NavboxParser` filter exclusion defense-in-depth
 * - C17: `.detail_work` (`模板:详细作品信息`), `table.skillinfo` (`技能信息框架`), `.rellink`/`.template-catmain`
 * - C18: `CssColorParser` transparent gradient safety, `.noprint` `.external-box`/`.template-external-box`,
 *        inline `.anchor[id]` & trailing anchors, Interwiki (`//zh.wikipedia.org`, `omakezh:`),
 *        `i.touhou98`, `.template-game-input`, `.template-inline-badge`/`.template-status-badge`
 * - C19: `Widget:取用限制` (`#comfirm-access` / `.template-age-gate`) & pure-JS interactive fallbacks
 * - C25: Dual-site Golden HTML regression snapshots across `thwiki.cc` (MW 1.39) & `test.thwiki.cc` (MW 1.47)
 *        for all 8 canonical benchmark pages.
 */
class Phase3AndGoldenRegressionTest {

    @Test
    fun c15SuppressesHiddenHeadersWhileKeepingAnchorsAndEnforcesTocLimit() {
        val html = """
            <div class="mw-parser-output">
              <div class="toclimit-2"><div id="toc" class="toc"><ul><li>TOC</li></ul></div></div>
              <div class="hide-header"><h6 id="隐藏锚点1"><span class="mw-headline" id="隐藏锚点1">隐藏标题一</span></h6></div>
              <p>开篇导语段落。</p>
              <div class="mw-heading mw-heading2"><h2 id="一设资料">一设资料</h2></div>
              <p>一设正文。</p>
              <div class="mw-heading mw-heading3"><h3 id="深层小节">深层小节</h3></div>
              <p>深层正文。</p>
              <div class="template-hidden-heading"><div class="mw-heading mw-heading6"><h6 id="尾部隐藏锚点">尾部隐藏锚点</h6></div></div>
            </div>
        """.trimIndent()

        val parsed = WikiHtmlParser.parseSync(html)

        // Hidden headers must NOT appear as visible Heading blocks
        val headings = parsed.blocks.filterIsInstance<WikiBlock.Heading>()
        assertEquals(listOf("一设资料", "深层小节"), headings.map { it.text })

        // Hidden header anchors MUST remain jumpable in anchorTargets
        assertEquals(WikiAnchorTarget.LeadBlock(0), parsed.anchorTargets["隐藏锚点1"])
        assertEquals(WikiAnchorTarget.LeadBlock(0), parsed.anchorTargets["隐藏标题一"])
        assertNotNull("Trailing hidden heading anchor must attach to last block", parsed.anchorTargets["尾部隐藏锚点"])

        // `.toclimit-2` limits TOC to htmlLevel <= 2 (h2 only) while preserving deep anchorTargets!
        assertEquals(2, parsed.tocMaxLevel)
        assertEquals(listOf("一设资料"), parsed.tocSections.map { it.title })
        assertNotNull("Deep h3 anchor must remain jumpable even when hidden from TOC", parsed.anchorTargets["深层小节"])
    }

    @Test
    fun c16ParsesNetaCardsAndRejectsFilterTablesInNavboxParser() {
        val html = """
            <div class="mw-parser-output">
              <table class="navbox" id="filter">
                <tbody>
                  <tr><th class="navbox-title">捏他列表筛选</th></tr>
                  <tr><td class="navbox-list"><a href="/东方Project">全部</a></td></tr>
                </tbody>
              </table>
              <div class="neta-card">
                <div class="neta-title"><a href="/博丽灵梦">博丽灵梦</a>相关捏他</div>
                <div class="neta-warning">含东方茨歌仙剧透。</div>
                <div class="neta-content">
                  <p>关于塞钱箱常年空空如也的经典梗。</p>
                </div>
                <div class="neta-footer">标签：官方漫画 · 日常</div>
              </div>
            </div>
        """.trimIndent()

        assertTrue(BlockTemplateRegistry.registeredIds().contains("neta_card"))
        val parsed = WikiHtmlParser.parseSync(html)

        // Filter table must never pollute navboxes
        assertTrue(parsed.navboxes.isEmpty())

        // `.neta-card` converts cleanly to an expanded structured card with warning + body + footer
        val card = parsed.blocks.filterIsInstance<WikiBlock.Collapsible>().single()
        assertFalse(card.initiallyCollapsed)
        assertEquals("博丽灵梦相关捏他", card.title)
        assertTrue(card.titleSpans.any { it is WikiInlineSpan.Link && it.targetPage == "博丽灵梦" })
        val warning = card.blocks.filterIsInstance<WikiBlock.Callout>().single()
        assertEquals("warning", warning.tone)
        assertTrue(warning.text.contains("东方茨歌仙"))
        val paragraphs = card.blocks.filterIsInstance<WikiBlock.Paragraph>()
        assertEquals(2, paragraphs.size)
        assertTrue(paragraphs[0].spans.any { it is WikiInlineSpan.Text && it.text.contains("塞钱箱") })
        assertTrue(paragraphs[1].spans.any { it is WikiInlineSpan.Text && it.text.contains("官方漫画") })
    }

    @Test
    fun c17ParsesDetailWorkCardsSkillInfoTablesAndRellinkHatnotes() {
        val html = """
            <div class="mw-parser-output">
              <div class="rellink">关于同名原曲，请参见<a href="/坏苹果">坏苹果</a>。</div>
              <dl class="template-catmain"><dd>本分类的主条目是<a href="/东方红魔乡">东方红魔乡</a>。</dd></dl>
              <div class="detail_work">
                <div class="detail_work-header"><a href="/东方永夜抄">东方永夜抄</a></div>
                <div class="detail_work-cover"><img src="https://upload.thbwiki.cc/th08.jpg" width="200" height="200" alt="东方永夜抄" /></div>
                <div class="detail_work-props">
                  <div>发售日期：2004年8月15日</div>
                  <div>社团：<a href="/上海爱丽丝幻乐团">上海爱丽丝幻乐团</a></div>
                </div>
                <div class="detail_work-desc">东方Project第八作弹幕射击游戏。</div>
              </div>
              <table class="wikitable skillinfo">
                <tbody>
                  <tr><th colspan="2">魔炮「Final Spark」</th></tr>
                  <tr>
                    <td rowspan="2"><img src="https://upload.thbwiki.cc/spark.png" width="240" height="180" alt="魔炮截图" /></td>
                    <td>指令：<kbd>236</kbd> + <kbd>C</kbd></td>
                  </tr>
                  <tr>
                    <td>发射巨大的彩虹激光横扫前方。</td>
                  </tr>
                </tbody>
              </table>
              <table class="wikitable skillinfo">
                <tbody>
                  <tr><th>招式名</th><th>指令</th><th>属性</th></tr>
                  <tr><td>星屑幻想</td><td><kbd>214B</kbd></td><td>射击</td></tr>
                </tbody>
              </table>
            </div>
        """.trimIndent()

        assertTrue(TemplateParserRegistry.registeredIds().contains("skill_info"))
        val parsed = WikiHtmlParser.parseSync(html)

        // Hatnotes (.rellink + .template-catmain)
        val hatnotes = parsed.blocks.filterIsInstance<WikiBlock.DisambigHatnote>()
        assertEquals(2, hatnotes.size)
        assertEquals("延伸参见", hatnotes[0].badgeLabel)
        assertEquals("主条目", hatnotes[1].badgeLabel)

        // `.detail_work` -> WorkCard
        val work = parsed.blocks.filterIsInstance<WikiBlock.WorkCard>().single()
        assertEquals("东方永夜抄", work.title)
        assertEquals("东方永夜抄", work.targetPage)
        assertEquals("https://upload.thbwiki.cc/th08.jpg", work.coverUrl)
        assertEquals(3, work.propLines.size)

        // Single-skill `table.skillinfo` -> vertical mobile Infobox card
        val skillCard = parsed.blocks.filterIsInstance<WikiBlock.Infobox>().single()
        assertEquals("魔炮「Final Spark」", skillCard.title)
        assertEquals("https://upload.thbwiki.cc/spark.png", skillCard.imageUrl)
        assertTrue(skillCard.rows.any { row -> row.valueSpans.any { it is WikiInlineSpan.KeyCap && it.text == "236" } })

        // Multi-column 3-header `table.skillinfo` matrix -> falls back cleanly to DataTable
        val skillMatrix = parsed.blocks.filterIsInstance<WikiBlock.DataTable>().single()
        assertEquals(3, skillMatrix.headers.size)
        assertEquals(1, skillMatrix.rows.size)
    }

    @Test
    fun c18HandlesTransparentGradientColorsExternalNoprintInterwikiAnchorsAndInlineBadges() {
        // 1. CssColorParser transparent safety
        assertNull(CssColorParser.parseCssColor("transparent"))
        assertNull(CssColorParser.parseCssColor("rgba(0, 0, 0, 0)"))
        assertNull(CssColorParser.parseCssColor("rgba(255, 100, 50, 0.0)"))
        assertNull(CssColorParser.parseCssColor("#FF000000"))
        assertEquals("#FF0000", CssColorParser.parseCssColor("#FF0000FF"))

        // 2. Inline polish + `.noprint` external box + protocol-relative Interwiki + omakezh + anchors
        val html = """
            <div class="mw-parser-output">
              <div class="anchor-group"><span class="anchor" id="设定锚点"></span></div>
              <p>
                <span style="background: linear-gradient(red, blue); color: transparent;">渐变标题文字</span>，
                参见<a class="extiw" href="//zh.wikipedia.org/wiki/%E5%8D%9A%E4%B8%BD%E7%81%B5%E6%A2%A6" title="wikipedia:zh:博丽灵梦">维基百科</a>与
                <a href="/omakezh:东方红魔乡">中文附带文档</a>，
                旧作表情<i class="touhou98" title="PC98笑脸"></i>，
                招式<span class="template-game-input">↓↘→+A</span>，
                语言<span class="languageicon template-inline-badge">(日文)</span>，
                状态<span class="template-status-badge">休止</span>。
              </p>
              <div class="noprint template-external-box">
                <p>外链参考：<a class="external text" href="https://example.org/ref">官方站</a></p>
              </div>
              <div class="noprint plainlinks">
                <p>旧版外链：<a class="external text" href="https://example.org/old">旧官方站</a></p>
              </div>
            </div>
        """.trimIndent()

        val parsed = WikiHtmlParser.parseSync(html)
        assertEquals(WikiAnchorTarget.LeadBlock(0), parsed.anchorTargets["设定锚点"])

        val paragraphs = parsed.blocks.filterIsInstance<WikiBlock.Paragraph>()
        assertEquals(3, paragraphs.size)

        val mainSpans = paragraphs[0].spans
        // Transparent gradient text must NOT carry transparent colorHex
        val gradText = mainSpans.filterIsInstance<WikiInlineSpan.Text>().first { it.text.contains("渐变标题文字") }
        assertNull(gradText.colorHex)

        // Protocol-relative Wikipedia Interwiki -> clickable external HTTPS link
        val wpLink = mainSpans.filterIsInstance<WikiInlineSpan.Link>().first { it.text == "维基百科" }
        assertTrue(wpLink.isExternal)
        assertTrue(wpLink.externalUrl!!.startsWith("https://zh.wikipedia.org/wiki/"))

        // `omakezh:` -> internal NS 506 `附带文档:` target
        val omakeLink = mainSpans.filterIsInstance<WikiInlineSpan.Link>().first { it.text == "中文附带文档" }
        assertFalse(omakeLink.isExternal)
        assertEquals("附带文档:东方红魔乡", omakeLink.targetPage)

        // `i.touhou98`, `.template-game-input`, `.template-inline-badge`, `.template-status-badge` -> KeyCap chips
        val keyCaps = mainSpans.filterIsInstance<WikiInlineSpan.KeyCap>().map { it.text }
        assertTrue(keyCaps.contains("PC98笑脸"))
        assertTrue(keyCaps.contains("↓↘→+A"))
        assertTrue(keyCaps.contains("日文"))
        assertTrue(keyCaps.contains("休止"))

        // `.noprint` external boxes preserved!
        assertTrue(paragraphs[1].spans.any { it is WikiInlineSpan.Link && it.externalUrl == "https://example.org/ref" })
        assertTrue(paragraphs[2].spans.any { it is WikiInlineSpan.Link && it.externalUrl == "https://example.org/old" })
    }

    @Test
    fun c19HandlesAgeGateAndWebInteractiveFallbackWidgets() {
        val html = """
            <div class="mw-parser-output">
              <div id="comfirm-access" class="template-age-gate" data-thb-rating-cond="R-18">
                本词条可能包含成人向或敏感内容，请确认您已满18周岁。
              </div>
              <div class="template-widget template-widget-calendar" data-thb-fallback="web-interactive">
                <div class="app-calendar"></div>
              </div>
              <div class="template-neta-filter" data-thb-fallback="web-interactive"></div>
            </div>
        """.trimIndent()

        val parsed = WikiHtmlParser.parseSync(html)
        val callouts = parsed.blocks.filterIsInstance<WikiBlock.Callout>()
        assertEquals(2, callouts.size)

        assertEquals("danger", callouts[0].tone)
        assertEquals("内容取用限制提示", callouts[0].title)
        assertTrue(callouts[0].text.contains("R-18"))

        // `.template-widget-calendar` / `.app-calendar` now upgrades to native WikiBlock.ThbCalendar
        assertTrue(parsed.blocks.any { it is WikiBlock.ThbCalendar })

        assertEquals("info", callouts[1].tone)
        assertEquals("网页交互筛选面板", callouts[1].title)
    }

    @Test
    fun templateWebOnlyContractExcludesNavboxHandlesFallbackAndPreservesNativeUrlGetTables() {
        val html = """
            <div class="mw-parser-output">
              <div class="template-web-only">
                <p>纯网页端动态脚本组件，详见<a href="/帮助:小工具">使用帮助</a>。</p>
              </div>
              <table class="navbox template-web-only">
                <tbody>
                  <tr><th class="navbox-title">借用Navbox外观的纯JS控件</th></tr>
                  <tr><td class="navbox-list"><span>无内链的JS按钮</span></td></tr>
                </tbody>
              </table>
              <div class="template-neta-filter template-web-only"></div>
              <div id="filter"><span>纯JS筛选占位</span></div>
              <table id="filter" class="navbox template-web-only">
                <tbody>
                  <tr><th>按标签筛选</th></tr>
                  <tr><td><a href="/捏他列表?tag=%E9%BB%91%E5%B9%95">黑幕</a> · <a href="/index.php?title=%E6%8D%8F%E4%BB%96%E5%88%97%E8%A1%A8&amp;tag=%E9%9F%B3%E4%B9%90">音乐</a></td></tr>
                </tbody>
              </table>
            </div>
        """.trimIndent()

        val parsed = WikiHtmlParser.parseSync(html)

        // All `.template-web-only` and `#filter` tables must be strictly excluded from Navbox parsing
        assertTrue("template-web-only and #filter tables must never pollute navboxes", parsed.navboxes.isEmpty())

        // The 4 non-`#urlget` web-only elements produce clean Callouts with accurate titles
        val callouts = parsed.blocks.filterIsInstance<WikiBlock.Callout>()
        assertEquals(4, callouts.size)
        assertEquals("网页交互组件", callouts[0].title)
        assertEquals("网页交互组件", callouts[1].title)
        assertEquals("网页交互筛选面板", callouts[2].title)
        assertEquals("网页交互筛选面板", callouts[3].title)

        // The `#urlget`-driven filter table must NOT be blocked; it renders as a native DataTable
        // with custom query targets preserved for Task 1's in-place refresh
        val filterTable = parsed.blocks.filterIsInstance<WikiBlock.DataTable>().single()
        val links = filterTable.rows.flatten().flatMap { it.spans }.filterIsInstance<WikiInlineSpan.Link>()
        assertEquals(2, links.size)
        val tag1 = cc.thbwiki.reader.data.model.WikiTargetRef.parse(links[0].targetPage)
        val tag2 = cc.thbwiki.reader.data.model.WikiTargetRef.parse(links[1].targetPage)
        assertEquals("捏他列表", tag1.pageTitle)
        assertEquals(mapOf("tag" to "黑幕"), tag1.queryParams)
        assertEquals("捏他列表", tag2.pageTitle)
        assertEquals(mapOf("tag" to "音乐"), tag2.queryParams)
    }

    /**
     * C25 Dual-site Golden HTML regression snapshots across `thwiki.cc` (MW 1.39) and
     * `test.thwiki.cc` (MW 1.47) for all 8 canonical pages listed in the master action plan:
     * `八云紫`, `Scarlet Inferno`, `竹取飞翔`, `东方香霖堂/第1话`, `东方永夜抄/Stage 5`,
     * `东方萃梦想/雾雨魔理沙`, `首页`, `模板:Tquote/doc`.
     */
    @Test
    fun c25GoldenRegressionAcrossMw139AndMw147CanonicalPages() {
        // 1. `八云紫` (MW 1.47 `.mw-heading` + Infobox + Fact/NoFact + Character Appearance tones + Navbox)
        val yukariHtml = """
            <div class="mw-parser-output">
              <table class="wikitable chara">
                <tbody>
                  <tr><th colspan="2">八云紫</th></tr>
                  <tr><th>种族</th><td>妖怪</td></tr>
                </tbody>
              </table>
              <div class="mw-heading mw-heading2"><h2 id="基本设定">基本设定</h2></div>
              <p>
                <span class="noprint bg-color-info-10" title="出自东方妖妖梦">操纵境界程度的能力</span><sup class="noprint Template-Fact"><span title="来源">[<a href="/东方妖妖梦">妖妖梦</a>]</span></sup>，
                <span class="noprint bg-color-warning-30" title="不确定或有争议的内容">年龄永远17岁</span><sup class="noprint Template-Fact"><span>[不确定的内容]</span></sup>。
              </p>
              <table class="wikitable">
                <tbody>
                  <tr><th>分类</th><th>作品</th></tr>
                  <tr><td class="bg-color-danger-30">游戏</td><td><a href="/东方妖妖梦">东方妖妖梦</a></td></tr>
                  <tr><td class="bg-color-success-30">书籍</td><td><a href="/东方求闻史纪">东方求闻史纪</a></td></tr>
                </tbody>
              </table>
              <table class="navbox">
                <tbody>
                  <tr><th class="navbox-title">官方角色导航</th></tr>
                  <tr><td class="navbox-list"><a class="mw-selflink">八云紫</a> · <a href="/八云蓝">八云蓝</a></td></tr>
                </tbody>
              </table>
            </div>
        """.trimIndent()
        val yukari = WikiHtmlParser.parseSync(yukariHtml)
        assertEquals("八云紫", yukari.blocks.filterIsInstance<WikiBlock.Infobox>().single().title)
        assertEquals(listOf("基本设定"), yukari.tocSections.map { it.title })
        val yukariBadges = yukari.blocks.filterIsInstance<WikiBlock.Paragraph>().single().spans
            .filterIsInstance<WikiInlineSpan.SourceBadge>()
        assertEquals(
            listOf(WikiInlineSpan.SourceCitationKind.VERIFIED, WikiInlineSpan.SourceCitationKind.DUBIOUS),
            yukariBadges.map { it.kind }
        )
        val yukariAppearances = yukari.blocks.filterIsInstance<WikiBlock.DataTable>().single()
        assertEquals(listOf("danger", "success"), yukariAppearances.rows.map { it[0].semanticTone })
        assertEquals("官方角色导航", yukari.navboxes.single().title)

        // 2. `Scarlet Inferno` (Doujin album: cover dedup + `musicTable` tracklist + `.thcsearchlinks` + `.ogmusic`)
        val scarletHtml = """
            <div class="mw-parser-output">
              <table class="wikitable doujininfo">
                <tbody>
                  <tr><th colspan="2">Scarlet Inferno</th></tr>
                  <tr><td class="cover-artwork"><img src="https://upload.thbwiki.cc/si.jpg" width="300" height="300" /></td></tr>
                  <tr><td class="cover-artwork-mobile"><img src="https://upload.thbwiki.cc/si.jpg" width="300" height="300" /></td></tr>
                  <tr><th>社团</th><td><a href="/SOUND_HOLIC">SOUND HOLIC</a></td></tr>
                </tbody>
              </table>
              <table class="wikitable musicTable">
                <tbody>
                  <tr><td class="infoRD"><b>01</b></td><td colspan="2" class="title">Scarlet Inferno</td><td class="time">04:33</td></tr>
                  <tr>
                    <td class="left"></td><td class="label">原曲</td>
                    <td class="text" colspan="2">
                      <span class="thcsearchlinks"><a class="external text" href="https://cd.thwiki.cc?track=Scarlet"><span title="检索曲目"></span></a></span>
                      <div class="ogmusic">亡き王女の為のセプテット</div>
                    </td>
                  </tr>
                </tbody>
              </table>
            </div>
        """.trimIndent()
        val scarlet = WikiHtmlParser.parseSync(scarletHtml)
        assertEquals("Scarlet Inferno", scarlet.blocks.filterIsInstance<WikiBlock.Infobox>().single().title)
        val tracklist = scarlet.blocks.filterIsInstance<WikiBlock.AlbumTracklist>().single()
        assertEquals("01", tracklist.tracks.single().trackNumber)
        assertEquals("04:33", tracklist.tracks.single().duration)
        assertTrue(tracklist.tracks.single().fields.single().spans.isEmpty())
        assertTrue(tracklist.tracks.single().fields.single().searchActions.any { it.url == "https://cd.thwiki.cc?track=Scarlet" && it.label == "检索曲目" })
        assertEquals(1, tracklist.tracks.single().fields.single().ogTracks.size)

        // 3. `竹取飞翔` (Original music page: custom row-level collapsible "其他版本" + Niconico/THVideo embed)
        val taketoriHtml = """
            <div class="mw-parser-output">
              <table class="wikitable">
                <tbody>
                  <tr><th>原曲名</th><td>竹取飞翔 ～ Lunatic Princess</td></tr>
                  <tr><th colspan="2" class="mw-customtoggle-othervers-1">其他版本</th></tr>
                  <tr class="mw-collapsible mw-collapsed" id="mw-customcollapsible-othervers-1"><th>花映冢版</th><td>东方花映冢</td></tr>
                </tbody>
              </table>
              <p><iframe src="https://ext.nicovideo.jp/thumb/sm9999999"></iframe></p>
            </div>
        """.trimIndent()
        val taketori = WikiHtmlParser.parseSync(taketoriHtml)
        val taketoriTable = taketori.blocks.filterIsInstance<WikiBlock.DataTable>().single()
        assertEquals("othervers-1", taketoriTable.rowMetas[1].toggleTargetId)
        assertEquals("othervers-1", taketoriTable.rowMetas[2].collapsibleGroupId)
        assertEquals("sm9999999", taketori.blocks.filterIsInstance<WikiBlock.VideoCard>().single().links.single().videoId)

        // 4. `东方香霖堂/第1话` (Book spread layout unwrap + novel text + `<figure>` MW 1.47 image)
        val kourindouHtml = """
            <div class="mw-parser-output">
              <table class="template-book-layout">
                <tbody>
                  <tr><td><p>左页插画说明</p></td><td><p>右页章节导语</p></td></tr>
                </tbody>
              </table>
              <div class="novel-text"><p>香霖堂位于魔法森林边缘。</p></div>
              <figure typeof="mw:File/Thumb"><img src="https://upload.thbwiki.cc/kourindou1.jpg" width="300" height="400" /><figcaption>第1话插画</figcaption></figure>
            </div>
        """.trimIndent()
        val kourindou = WikiHtmlParser.parseSync(kourindouHtml)
        assertEquals(2, kourindou.blocks.filterIsInstance<WikiBlock.Paragraph>().size)
        assertEquals(1, kourindou.blocks.filterIsInstance<WikiBlock.NovelSection>().size)
        assertEquals("第1话插画", kourindou.blocks.filterIsInstance<WikiBlock.ImageFigure>().single().image.caption)

        // 5. `东方永夜抄/Stage 5` (Branching subpage pager preserving 4A/4B & 6A/6B + dialogue card with bubble style)
        val stage5Html = """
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
              <div class="dialogue-card">
                <div class="dialogue-char">铃仙</div>
                <div class="dialogue-tag">警戒</div>
                <div class="dialogue-content bb-sharp">不准再前进了！</div>
              </div>
            </div>
        """.trimIndent()
        val stage5 = WikiHtmlParser.parseSync(stage5Html)
        val pager = stage5.blocks.filterIsInstance<WikiBlock.PagePager>().single()
        assertEquals(2, pager.resolvedPrevLinks.size)
        assertEquals(2, pager.resolvedNextLinks.size)
        assertEquals("警戒", stage5.blocks.filterIsInstance<WikiBlock.DialogueTurn>().single().tag)

        // 6. `东方萃梦想/雾雨魔理沙` (TabberNeue 4.1 + `table.skillinfo` + `kbd` inputs)
        val suimusouHtml = """
            <div class="mw-parser-output">
              <div class="tabber tabber--init">
                <header class="tabber__header"><nav class="tabber__tabs"><a class="tabber__tab">中文</a><a class="tabber__tab">日文</a></nav></header>
                <section class="tabber__section">
                  <article class="tabber__panel" data-mw-tabber-title="中文">
                    <table class="wikitable skillinfo">
                      <tbody>
                        <tr><th colspan="2">仪符「Orreries Sun」</th></tr>
                        <tr><th>指令</th><td><kbd>236</kbd> + <kbd>D</kbd></td></tr>
                      </tbody>
                    </table>
                  </article>
                  <article class="tabber__panel" data-mw-tabber-title="日文">
                    <p>儀符「オーレリーズサン」</p>
                  </article>
                </section>
              </div>
            </div>
        """.trimIndent()
        val suimusou = WikiHtmlParser.parseSync(suimusouHtml)
        val tabber = suimusou.blocks.filterIsInstance<WikiBlock.Tabber>().single()
        assertEquals(listOf("中文", "日文"), tabber.tabs.map { it.title })
        assertEquals("仪符「Orreries Sun」", tabber.tabs[0].blocks.filterIsInstance<WikiBlock.Infobox>().single().title)

        // 7. `首页` (MW 1.47 `.mw-heading` + `.swiper-slide` banner + official works + hot news)
        val homeHtml = """
            <div class="swiper-slide" data-url="/东方锦上京"><img class="swiper-lazy" data-src="https://upload.thbwiki.cc/home_banner.jpg" alt="东方锦上京" /></div>
            <div class="game-item"><div class="game-cover"><img src="https://upload.thbwiki.cc/th20.jpg" /></div><div class="game-title"><a href="/东方锦上京">东方锦上京</a></div></div>
            <div class="mw-heading mw-heading2"><h2>近期热点</h2></div>
            <ul><li><a href="/博丽神社例大祭">第二十三回博丽神社例大祭</a></li></ul>
        """.trimIndent()
        val home = WikiHtmlParser.parseHomePortalSync(homeHtml, todayYmd = 20261223)
        assertEquals(1, home.banners.size)
        assertEquals("东方锦上京", home.officialWorks.single().targetPage)
        assertEquals("博丽神社例大祭", home.hotNews.single().targetPage)

        // 8. `模板:Tquote/doc` (Corner-bracket Tquote + `<pre>` CodeBlock + `<dl>` DefinitionList — never conflated!)
        val tquoteDocHtml = """
            <div class="mw-parser-output">
              <div class="template-quote template-tquote">
                <div class="template-quote-body">这是角引号示例。</div>
                <div class="template-quote-cite">——文档演示</div>
              </div>
              <pre>{{Tquote|这是角引号示例。|文档演示}}</pre>
              <dl><dt>参数 1</dt><dd>引文正文</dd></dl>
            </div>
        """.trimIndent()
        val tquoteDoc = WikiHtmlParser.parseSync(tquoteDocHtml)
        assertEquals(WikiBlock.QuoteStyle.CORNER_BRACKET, tquoteDoc.blocks.filterIsInstance<WikiBlock.Quote>().single().style)
        assertTrue(tquoteDoc.blocks.filterIsInstance<WikiBlock.CodeBlock>().single().code.contains("{{Tquote"))
        assertEquals(1, tquoteDoc.blocks.filterIsInstance<WikiBlock.DefinitionList>().single().items.size)
    }
}
