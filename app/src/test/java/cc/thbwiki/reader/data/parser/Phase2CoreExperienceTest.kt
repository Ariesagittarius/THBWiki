package cc.thbwiki.reader.data.parser

import cc.thbwiki.reader.data.model.DialogueBubbleStyle
import cc.thbwiki.reader.data.model.WikiBlock
import cc.thbwiki.reader.data.model.WikiInlineSpan
import cc.thbwiki.reader.data.parser.templates.TemplateParserRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Phase 2 regression test suite covering all P1 core reading-experience tasks (`C8–C14`):
 * - C8: `table.musicTable` / `.template-tracklist` / `.template-video-program-list` -> `WikiBlock.AlbumTracklist`
 * - C9: `mw-customtoggle-*` + `tr#mw-customcollapsible-*.mw-collapsed` row-level folding (`TableRowMeta`)
 * - C10: `bg-color-danger/success/info/warning/neutral-*`, `Yes`/`No`/`Yes2`, and Pass 1 `data-thb-media` cell tones
 * - C11: `模板:Fact` (`VERIFIED`) vs `模板:NoFact` (`DUBIOUS`) vs `模板:二设代表作品` (`FANWORK`)
 * - C12: `模板:循环纵列图像` multi-image `.thumb` (`WikiBlock.Gallery`) & `模板:店铺特典` mobile-duplicate dedup
 * - C13: `首页` `.swiper-slide` banners with `data-start`/`data-end`/`data-repeat` date-window filtering
 * - C14: `模板:简单对话Beta` `.dialogue-tag`, `.dialogue-avatar.reverse`, `bb-sharp`/`bb-cloud`/`bb-cloudgray`
 */
class Phase2CoreExperienceTest {

    @Test
    fun c8ParsesMusicTableDoujinAlbumTracklistAndContractTracklists() {
        val html = """
            <div class="mw-parser-output">
              <table class="wikitable musicTable" border="1">
                <caption>Disc 1</caption>
                <tbody>
                  <tr>
                    <td id="t1" class="infoRD"><b>01</b></td>
                    <td colspan="2" class="title"><a href="/Bad_Apple!!">Bad Apple!!</a></td>
                    <td class="time">05:19</td>
                  </tr>
                  <tr>
                    <td class="left"></td>
                    <td class="label">编曲</td>
                    <td class="text" colspan="2"><a href="/Masayoshi_Minoshima">Masayoshi Minoshima</a> <span class="thcsearchlinks"><a class="external text" href="https://cd.thwiki.cc?arr=Minoshima"><span title="检索编曲"></span></a></span></td>
                  </tr>
                  <tr>
                    <td class="left"></td>
                    <td class="label">原曲</td>
                    <td class="text" colspan="2">
                      <div class="ogmusic">Bad Apple!!</div>
                      <div class="source">东方幻想乡</div>
                    </td>
                  </tr>
                  <tr>
                    <td id="t2" class="infoYD"><b>02</b></td>
                    <td colspan="2" class="title">红楼 ～ Eastern Dream...</td>
                    <td class="time">04:08</td>
                  </tr>
                  <tr>
                    <td class="left"></td>
                    <td class="label">社团</td>
                    <td class="text" colspan="2">Alstroemeria Records</td>
                  </tr>
                </tbody>
              </table>
              <table class="wikitable template-tracklist template-video-program-list">
                <tbody>
                  <tr><th colspan="4">第15回东方NICO童祭 节目单</th></tr>
                  <tr>
                    <td class="infoO" data-thb-track-no="P1">P1</td>
                    <td colspan="2" class="title">开场动画</td>
                    <td class="time">03:20</td>
                  </tr>
                </tbody>
              </table>
            </div>
        """.trimIndent()

        assertTrue(TemplateParserRegistry.registeredIds().contains("album_tracklist"))

        val parsed = WikiHtmlParser.parseSync(html)
        val tracklists = parsed.blocks.filterIsInstance<WikiBlock.AlbumTracklist>()
        assertEquals(2, tracklists.size)

        val disc1 = tracklists[0]
        assertEquals("Disc 1", disc1.title)
        assertEquals(2, disc1.tracks.size)

        val t1 = disc1.tracks[0]
        assertEquals("01", t1.trackNumber)
        assertEquals("vocal", t1.trackKind)
        assertEquals("Bad Apple!!", t1.titlePlain)
        assertEquals("05:19", t1.duration)
        assertEquals(2, t1.fields.size)
        assertEquals("编曲", t1.fields[0].label)
        assertTrue(t1.fields[0].spans.any { it is WikiInlineSpan.Link && it.targetPage == "Masayoshi Minoshima" })
        assertTrue(t1.fields[0].spans.none { it is WikiInlineSpan.SearchAction })
        assertTrue(t1.fields[0].searchActions.any { it.label == "检索编曲" && !it.isSimilarTrack && it.url.contains("arr=Minoshima") })
        assertEquals("原曲", t1.fields[1].label)
        assertEquals(1, t1.fields[1].ogTracks.size)
        assertTrue(t1.fields[1].ogTracks[0].any { it is WikiInlineSpan.Text && it.text.contains("Bad Apple!!") })
        assertEquals(1, t1.fields[1].sources.size)
        assertTrue(t1.fields[1].sources[0].any { it is WikiInlineSpan.Text && it.text.contains("东方幻想乡") })

        val t2 = disc1.tracks[1]
        assertEquals("02", t2.trackNumber)
        assertEquals("arrange", t2.trackKind)
        assertEquals("04:08", t2.duration)

        val programList = tracklists[1]
        assertEquals("第15回东方NICO童祭 节目单", programList.title)
        assertEquals(1, programList.tracks.size)
        assertEquals("P1", programList.tracks[0].trackNumber)
        assertEquals("rearrange", programList.tracks[0].trackKind)
        assertEquals("开场动画", programList.tracks[0].titlePlain)
    }

    @Test
    fun c9ParsesCustomRowLevelCollapsibleTableGroupsAndPreservesDisplayNoneRows() {
        val html = """
            <div class="mw-parser-output">
              <table class="wikitable mw-collapsible">
                <tbody>
                  <tr><th colspan="2">曲目信息</th></tr>
                  <tr><th>曲名</th><td>少女绮想曲 ～ Dream Battle</td></tr>
                  <tr><th colspan="2" class="mw-customtoggle-othervers-1">其他版本</th></tr>
                  <tr class="mw-collapsible mw-collapsed" id="mw-customcollapsible-othervers-1" style="display:none">
                    <th>永夜抄版</th><td>东方永夜抄</td>
                  </tr>
                  <tr class="mw-collapsible mw-collapsed" id="mw-customcollapsible-othervers-1">
                    <th>凭依华版</th><td>东方凭依华</td>
                  </tr>
                </tbody>
              </table>
            </div>
        """.trimIndent()

        val parsed = WikiHtmlParser.parseSync(html)
        val collapsible = parsed.blocks.filterIsInstance<WikiBlock.Collapsible>().single()
        assertFalse(collapsible.initiallyCollapsed)

        val table = collapsible.blocks.filterIsInstance<WikiBlock.DataTable>().single()
        assertEquals(4, table.rows.size)
        assertEquals(4, table.rowMetas.size)

        // Row 0: 曲名 (always visible)
        assertNull(table.rowMetas[0].toggleTargetId)
        assertNull(table.rowMetas[0].collapsibleGroupId)

        // Row 1: toggle row for group `othervers-1`
        assertEquals("othervers-1", table.rowMetas[1].toggleTargetId)
        assertNull(table.rowMetas[1].collapsibleGroupId)

        // Rows 2 & 3: collapsed members of `othervers-1` (even when style="display:none" is present!)
        assertEquals("othervers-1", table.rowMetas[2].collapsibleGroupId)
        assertTrue(table.rowMetas[2].initiallyCollapsed)
        assertEquals("othervers-1", table.rowMetas[3].collapsibleGroupId)
        assertTrue(table.rowMetas[3].initiallyCollapsed)
    }

    @Test
    fun c10PreservesSemanticCellTonesForLegacyAndContractTables() {
        val html = """
            <div class="mw-parser-output">
              <table class="wikitable template-character-appearances">
                <tbody>
                  <tr><th>作品分类</th><th>作品名</th><th>登场</th><th>备注</th></tr>
                  <tr>
                    <td class="bg-color-danger-30">游戏</td>
                    <td>东方红魔乡</td>
                    <td class="table-yes">是</td>
                    <td class="bg-color-warning-30">自机</td>
                  </tr>
                  <tr>
                    <td class="bg-color-success-30">书籍</td>
                    <td>东方茨歌仙</td>
                    <td class="table-no">否</td>
                    <td class="bg-color-neutral-30">提及</td>
                  </tr>
                  <tr>
                    <td data-thb-media="music">音乐</td>
                    <td>蓬莱人形</td>
                    <td class="template-cell-yes">收录</td>
                    <td class="template-cell-no">无台词</td>
                  </tr>
                  <tr>
                    <td class="bg-color-info-10 template-group-cell">分组</td>
                    <td data-thb-media="game">弹幕</td>
                    <td data-thb-media="book">漫画</td>
                    <td data-thb-media="other">其他</td>
                  </tr>
                </tbody>
              </table>
            </div>
        """.trimIndent()

        val table = WikiHtmlParser.parseSync(html).blocks.filterIsInstance<WikiBlock.DataTable>().single()
        assertEquals(4, table.rows.size)

        assertEquals(listOf("danger", null, "success", "warning"), table.rows[0].map { it.semanticTone })
        assertEquals(listOf("success", null, "danger", "neutral"), table.rows[1].map { it.semanticTone })
        assertEquals(listOf("info", null, "success", "danger"), table.rows[2].map { it.semanticTone })
        assertEquals(listOf("info", "danger", "success", "neutral"), table.rows[3].map { it.semanticTone })
    }

    @Test
    fun c11DistinguishesFactNoFactAndFanworkRefCitationsInLegacyAndContractHtml() {
        val html = """
            <div class="mw-parser-output">
              <p>
                <span class="noprint bg-color-info-10 bg-color-info-30-hover" title="出自东方求闻史纪">博丽灵梦管理博丽大结界</span><sup class="noprint Template-Fact"><span title="来源">[<a href="/东方求闻史纪">史纪</a>]</span></sup>，
                <span class="noprint bg-color-warning-30" title="不确定或有争议的内容">传闻她擅长打麻将</span><sup class="noprint Template-Fact"><span>[不确定的内容]</span></sup>，
                <span class="noprint bg-color-info-10 bg-color-info-30-hover" title="可以参考二设作品">节操常年不足</span><sup class="noprint Template-Fact"><span>[<a href="/二设作品A">二设作品A</a>]</span></sup>。
              </p>
              <p>
                <span class="noprint template-fact-scope">契约官方来源</span><sup class="noprint template-fact"><span>[公式书]</span></sup>
                <span class="noprint template-nofact-scope">契约存疑设定</span><sup class="noprint template-nofact"><span>[来源请求]</span></sup>
                <span class="noprint template-fanwork-ref-scope">契约二设代表</span><sup class="noprint template-fanwork-ref"><span>[幻想万华镜]</span></sup>
              </p>
            </div>
        """.trimIndent()

        val paragraphs = WikiHtmlParser.parseSync(html).blocks.filterIsInstance<WikiBlock.Paragraph>()
        assertEquals(2, paragraphs.size)

        // Legacy THBWiki HTML
        val legacyScopes = paragraphs[0].spans.filterIsInstance<WikiInlineSpan.SourceScope>()
        val legacyBadges = paragraphs[0].spans.filterIsInstance<WikiInlineSpan.SourceBadge>()
        assertEquals(3, legacyScopes.size)
        assertEquals(3, legacyBadges.size)

        assertEquals(WikiInlineSpan.SourceCitationKind.VERIFIED, legacyScopes[0].kind)
        assertEquals(WikiInlineSpan.SourceCitationKind.VERIFIED, legacyBadges[0].kind)

        assertEquals(WikiInlineSpan.SourceCitationKind.DUBIOUS, legacyScopes[1].kind)
        assertEquals(WikiInlineSpan.SourceCitationKind.DUBIOUS, legacyBadges[1].kind)

        assertEquals(WikiInlineSpan.SourceCitationKind.FANWORK, legacyScopes[2].kind)
        assertEquals(WikiInlineSpan.SourceCitationKind.FANWORK, legacyBadges[2].kind)

        // Pass 1 Contract HTML
        val contractScopes = paragraphs[1].spans.filterIsInstance<WikiInlineSpan.SourceScope>()
        val contractBadges = paragraphs[1].spans.filterIsInstance<WikiInlineSpan.SourceBadge>()
        assertEquals(
            listOf(
                WikiInlineSpan.SourceCitationKind.VERIFIED,
                WikiInlineSpan.SourceCitationKind.DUBIOUS,
                WikiInlineSpan.SourceCitationKind.FANWORK
            ),
            contractScopes.map { it.kind }
        )
        assertEquals(
            listOf(
                WikiInlineSpan.SourceCitationKind.VERIFIED,
                WikiInlineSpan.SourceCitationKind.DUBIOUS,
                WikiInlineSpan.SourceCitationKind.FANWORK
            ),
            contractBadges.map { it.kind }
        )
    }

    @Test
    fun c12ExtractsAllImagesFromVerticalThumbGalleryAndDeduplicatesStoreBonusMobileRows() {
        val html = """
            <div class="mw-parser-output">
              <div class="thumb infobox noclear">
                <div class="thumbinner">
                  <div class="thumbimage"><img src="https://upload.thbwiki.cc/p1.jpg" width="240" height="320" alt="P1" /></div>
                  <div class="thumbcaption">封面 P001</div>
                  <div class="thumbimage"><img src="https://upload.thbwiki.cc/p2.jpg" width="240" height="320" alt="P2" /></div>
                  <div class="thumbcaption">插页 P002</div>
                  <div class="thumbimage"><img src="https://upload.thbwiki.cc/p3.jpg" width="240" height="320" alt="P3" /></div>
                  <div class="thumbcaption">封底 P003</div>
                </div>
              </div>
              <table class="wikitable store-bonus template-store-bonus">
                <tbody>
                  <tr>
                    <th colspan="2">Melonbooks</th>
                    <td class="bonus-image" rowspan="3"><img src="https://upload.thbwiki.cc/melon.jpg" width="160" height="160" alt="Melon特典" /></td>
                  </tr>
                  <tr>
                    <td class="bonus-image-mobile" colspan="2"><img src="https://upload.thbwiki.cc/melon.jpg" width="160" height="160" alt="Melon特典" /></td>
                  </tr>
                  <tr>
                    <th>特典内容</th>
                    <td>B2 挂画</td>
                  </tr>
                  <tr>
                    <th colspan="2">虎之穴</th>
                    <td class="bonus-image" rowspan="3"><img src="https://upload.thbwiki.cc/tora.jpg" width="160" height="160" alt="虎穴特典" /></td>
                  </tr>
                  <tr>
                    <td class="bonus-image-mobile" colspan="2"><img src="https://upload.thbwiki.cc/tora.jpg" width="160" height="160" alt="虎穴特典" /></td>
                  </tr>
                  <tr>
                    <th>特典内容</th>
                    <td>透明文件夹</td>
                  </tr>
                </tbody>
              </table>
            </div>
        """.trimIndent()

        val parsed = WikiHtmlParser.parseSync(html)

        val gallery = parsed.blocks.filterIsInstance<WikiBlock.Gallery>().single()
        assertEquals(3, gallery.items.size)
        assertEquals(listOf("封面 P001", "插页 P002", "封底 P003"), gallery.items.map { it.caption })

        val bonusTable = parsed.blocks.filterIsInstance<WikiBlock.DataTable>().single()
        // 4 logical rows (2 stores x (header + detail)); the 2 mobile-duplicate rows must be skipped
        // AND rowspan stepping must stay aligned so store 2 doesn't shift into column 3!
        assertEquals(4, bonusTable.rows.size)
        val nonContinuationImages = bonusTable.rows.flatten()
            .filter { !it.isRowSpanContinuation }
            .flatMap { it.images }
        assertEquals(
            listOf("https://upload.thbwiki.cc/melon.jpg", "https://upload.thbwiki.cc/tora.jpg"),
            nonContinuationImages.map { it.thumbnailUrl }
        )
        // Store 2 header row (index 2) must occupy exactly 3 columns, not 4 (proving rowspan step consumed on skipped mobile row)
        assertEquals(3, bonusTable.rows[2].size)
    }

    @Test
    fun c13ParsesHomeSwiperBannersWithDateWindowAndAnnualRepeatFiltering() {
        val homeHtml = """
            <div class="swiper-container">
              <div class="swiper-wrapper">
                <div class="swiper-slide" data-url="https://thwiki.cc/东方锦上京" data-start="2026-05-01" data-end="2026-06-01">
                  <img class="swiper-lazy" src="data:image/gif;base64,R0lGODlhAQABAAAAACw=" data-src="https://upload.thbwiki.cc/banner_active.jpg" alt="东方锦上京专题" />
                </div>
                <div class="swiper-slide" data-url="/过期活动" data-start="2025-01-01" data-end="2025-02-01">
                  <img class="swiper-lazy" data-src="https://upload.thbwiki.cc/banner_expired.jpg" alt="过期活动" />
                </div>
                <div class="swiper-slide" data-url="未来活动" data-start="2026-08-01" data-end="2026-09-01">
                  <img class="swiper-lazy" data-src="https://upload.thbwiki.cc/banner_future.jpg" alt="未来活动" />
                </div>
                <div class="swiper-slide" data-url="https://vote.thwiki.cc/" data-repeat="1" data-start="2020-05-10" data-end="2020-05-25">
                  <img class="swiper-lazy" data-src="https://upload.thbwiki.cc/banner_vote.jpg" alt="年度人气投票" />
                </div>
                <div class="swiper-slide" data-url="博丽神社例大祭">
                  <img src="https://upload.thbwiki.cc/banner_always.jpg" alt="常驻横幅" />
                </div>
              </div>
            </div>
        """.trimIndent()

        val portal = WikiHtmlParser.parseHomePortalSync(homeHtml, todayYmd = 20260515)
        assertEquals(3, portal.banners.size)

        val b1 = portal.banners[0]
        assertEquals("https://upload.thbwiki.cc/banner_active.jpg", b1.imageUrl)
        assertEquals("东方锦上京", b1.targetPage)
        assertNull(b1.externalUrl)
        assertEquals("东方锦上京专题", b1.title)

        val b2 = portal.banners[1]
        assertEquals("https://upload.thbwiki.cc/banner_vote.jpg", b2.imageUrl)
        assertNull(b2.targetPage)
        assertEquals("https://vote.thwiki.cc/", b2.externalUrl)
        assertEquals("年度人气投票", b2.title)

        val b3 = portal.banners[2]
        assertEquals("博丽神社例大祭", b3.targetPage)
        assertEquals("常驻横幅", b3.title)
    }

    @Test
    fun c14ParsesDialogueTagReversedAvatarAndBubbleStyleVariants() {
        val html = """
            <div class="mw-parser-output">
              <div class="dialogue-card player">
                <div class="dialogue-avatar reverse"><img src="https://upload.thbwiki.cc/reimu.png" width="64" height="64" /></div>
                <div class="dialogue-char">博丽灵梦</div>
                <div class="dialogue-tag">愤怒</div>
                <div class="dialogue-content bb-sharp">少在那里装傻了！</div>
              </div>
              <div class="dialogue-card">
                <div class="dialogue-avatar"><img src="https://upload.thbwiki.cc/marisa.png" width="64" height="64" /></div>
                <div class="dialogue-char">雾雨魔理沙</div>
                <div class="dialogue-tag">内心独白</div>
                <div class="dialogue-content bb-cloud">今天也去借点书吧……</div>
              </div>
              <div class="dialogue-card">
                <div class="dialogue-avatar"><img src="https://upload.thbwiki.cc/satori.png" width="64" height="64" /></div>
                <div class="dialogue-char">古明地觉</div>
                <div class="dialogue-content bb-cloudgray">（远方的回忆）</div>
              </div>
            </div>
        """.trimIndent()

        val turns = WikiHtmlParser.parseSync(html).blocks.filterIsInstance<WikiBlock.DialogueTurn>()
        assertEquals(3, turns.size)

        assertTrue(turns[0].isPlayer)
        assertTrue(turns[0].avatarReversed)
        assertEquals("博丽灵梦", turns[0].speaker)
        assertEquals("愤怒", turns[0].tag)
        assertEquals(DialogueBubbleStyle.SHARP, turns[0].bubbleStyle)

        assertFalse(turns[1].isPlayer)
        assertFalse(turns[1].avatarReversed)
        assertEquals("内心独白", turns[1].tag)
        assertEquals(DialogueBubbleStyle.CLOUD, turns[1].bubbleStyle)

        assertEquals(DialogueBubbleStyle.CLOUD_GRAY, turns[2].bubbleStyle)
        assertNotNull(turns[2].avatarUrl)
    }
}
