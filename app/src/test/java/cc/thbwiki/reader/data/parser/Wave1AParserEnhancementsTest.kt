package cc.thbwiki.reader.data.parser

import cc.thbwiki.reader.data.model.DialogueEntry
import cc.thbwiki.reader.data.model.TranslationRowKind
import cc.thbwiki.reader.data.model.TranslationTableType
import cc.thbwiki.reader.data.model.WikiBlock
import cc.thbwiki.reader.data.model.WikiInlineSpan
import cc.thbwiki.reader.data.parser.templates.TemplateParserRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Wave 1A unit test suite covering:
 * 1. `thcsearchlinks` -> `WikiInlineSpan.SearchAction` semantic extraction in prose & album tracklists
 * 2. Standalone Navbox (`模板:资料概念导航`) `initialExpanded`, `navbox-image`, and nested `navbox-subgroup`
 * 3. Unified TT HTML handler (`tt-type-dialogue`, `tt-type-omaketxt`/`tt-type-omake`, `tt-type-lyrics`)
 *    and hardened `WikiDslParsers` offline fallback
 */
class Wave1AParserEnhancementsTest {

    @Test
    fun albumTracklistSeparatesTitleSimilarSearchAndField流通SearchCleanly() {
        val html = """
            <div class="mw-parser-output">
              <table class="wikitable musicTable" border="1">
                <tbody>
                  <tr>
                    <td id="1" class="infoYD"><b>01</b></td>
                    <td id="ほおずきみたいに紅い魂" colspan="2" class="title">ほおずきみたいに紅い魂<span class="thcsearchlinks"><a rel="nofollow" class="external text" href="https://cd.thwiki.cc?arrange=%E7%A8%B2%E4%BA%95%E3%82%86%E3%81%86&amp;ogmusic=%E3%81%BB%E3%81%8A%E3%81%9A%E3%81%8D&amp;fromwiki=Scarlet_Inferno"><span title="搜索相似同人曲"></span></a></span></td>
                    <td class="time">03:50</td>
                  </tr>
                  <tr>
                    <td class="left"></td>
                    <td class="label">编曲</td>
                    <td class="text" colspan="2"><a href="/%E7%A8%B2%E4%BA%95%E3%82%86%E3%81%86" title="稲井ゆう">稲井ゆう</a><span class="thcsearchlinks"><a rel="nofollow" class="external text" href="https://cd.thwiki.cc?arrange=%E7%A8%B2%E4%BA%95%E3%82%86%E3%81%86&amp;fromwiki=Scarlet_Inferno"><span></span></a></span></td>
                  </tr>
                  <tr>
                    <td class="left"></td>
                    <td class="label">原曲</td>
                    <td class="text" colspan="2"><span class="thcsearchlinks"><a rel="nofollow" class="external text" href="https://cd.thwiki.cc?ogmusic=%E3%81%BB%E3%81%8A%E3%81%9A%E3%81%8D&amp;fromwiki=Scarlet_Inferno"><span></span></a></span><div class="ogmusic"><a href="/ほおずきみたいに紅い魂">ほおずきみたいに紅い魂</a></div><div class="source"><a href="/东方红魔乡">东方红魔乡</a></div></td>
                  </tr>
                </tbody>
              </table>
              <p>正文中的流通检索：<span class="thcsearchlinks"><a class="external text" href="https://cd.thwiki.cc?circle=Test"><span></span></a></span></p>
            </div>
        """.trimIndent()

        val parsed = WikiHtmlParser.parseSync(html)
        val tracklist = parsed.blocks.filterIsInstance<WikiBlock.AlbumTracklist>().single()
        val track = tracklist.tracks.single()

        // Title keeps clean song name without SearchAction or emoji leak; SearchAction lifted to track.searchActions
        assertEquals("ほおずきみたいに紅い魂", track.titlePlain)
        assertTrue(track.titleSpans.none { it is WikiInlineSpan.SearchAction })
        assertTrue(track.titleSpans.none { it is WikiInlineSpan.Link && it.text.contains("🔍") })
        assertEquals(1, track.searchActions.size)
        assertEquals("搜索相似同人曲", track.searchActions[0].label)
        assertTrue(track.searchActions[0].isSimilarTrack)

        // 编曲 field lifts SearchAction to searchActions, keeping spans clean
        val arrField = track.fields[0]
        assertEquals("编曲", arrField.label)
        assertTrue(arrField.spans.none { it is WikiInlineSpan.SearchAction })
        assertTrue(arrField.spans.any { it is WikiInlineSpan.Link && it.targetPage == "稲井ゆう" })
        assertEquals(1, arrField.searchActions.size)
        assertEquals("流通检索", arrField.searchActions[0].label)
        assertFalse(arrField.searchActions[0].isSimilarTrack)

        // 原曲 field lifts SearchAction out of spans so spans is empty (no extra top line!)
        val ogField = track.fields[1]
        assertEquals("原曲", ogField.label)
        assertTrue("Original track field should not waste a top spans line on thcsearchlinks", ogField.spans.isEmpty())
        assertEquals(1, ogField.ogTracks.size)
        assertEquals(1, ogField.sources.size)
        assertEquals(1, ogField.searchActions.size)
        assertEquals("流通检索", ogField.searchActions[0].label)

        // Prose paragraph emits WikiInlineSpan.SearchAction (no emoji Link)
        val prose = parsed.blocks.filterIsInstance<WikiBlock.Paragraph>().single()
        val proseAction = prose.spans.filterIsInstance<WikiInlineSpan.SearchAction>().single()
        assertEquals("流通检索", proseAction.label)
        assertFalse(proseAction.isSimilarTrack)
        assertTrue(prose.spans.none { it is WikiInlineSpan.Link })
    }

    @Test
    fun standaloneNavboxExtractsUncollapsedStateImageAndNestedSubgroups() {
        // Real DOM structure from `模板:资料概念导航`
        val templateHtml = """
            <div class="mw-parser-output">
              <table class="navbox navigation-not-searchable nav-misc" cellspacing="0">
                <tbody><tr><td>
                  <table cellspacing="0" class="nowraplinks mw-collapsible uncollapsed" style="width:100%;">
                    <tbody>
                      <tr>
                        <th colspan="3" class="navbox-title">
                          <div class="navbar"><a class="mw-selflink selflink">查</a> • <a href="/index.php?title=模板:资料概念导航&amp;action=edit">编</a></div>
                          <span>资料概念导航</span>
                        </th>
                      </tr>
                      <tr>
                        <td class="navbox-group">基础概念</td>
                        <td class="navbox-list navbox-odd">
                          <div></div>
                          <table cellspacing="0" class="nowraplinks navbox-subgroup" style="width:100%;">
                            <tbody>
                              <tr><td class="navbox-group"><div>东方</div></td><td class="navbox-list navbox-odd"><div><a href="/东方Project">东方Project</a> • <a href="/世界观">世界观</a></div></td></tr>
                              <tr><td class="navbox-group"><div>制作方</div></td><td class="navbox-list navbox-even"><div><a href="/上海爱丽丝幻乐团">上海爱丽丝幻乐团</a> • <a href="/ZUN">ZUN</a></div></td></tr>
                            </tbody>
                          </table>
                          <div></div>
                        </td>
                        <td class="navbox-image" rowspan="3">
                          <a href="/文件:上海爱丽丝幻乐团.png" class="image">
                            <img alt="上海爱丽丝幻乐团.png" src="https://upload.thbwiki.cc/thumb/0/0a/logo.png/250px-logo.png" srcset="https://upload.thbwiki.cc/thumb/0/0a/logo.png/500px-logo.png 2x" width="250" height="93" />
                          </a>
                        </td>
                      </tr>
                      <tr>
                        <td class="navbox-group">资料</td>
                        <td class="navbox-list navbox-even">
                          <table cellspacing="0" class="nowraplinks navbox-subgroup" style="width:100%;">
                            <tbody>
                              <tr><td class="navbox-group"><div>其他资料</div></td><td class="navbox-list navbox-odd"><div><a href="/模板:细节资料导航">细节资料导航</a> • <a href="/东方相关站点">东方相关站点</a></div></td></tr>
                            </tbody>
                          </table>
                        </td>
                      </tr>
                    </tbody>
                  </table>
                </td></tr></tbody>
              </table>
            </div>
        """.trimIndent()

        val parsed = WikiHtmlParser.parseSync(templateHtml)
        val navCard = parsed.blocks.filterIsInstance<WikiBlock.NavboxCard>().single()
        val group = navCard.group

        assertEquals("资料概念导航", group.title)
        assertTrue("uncollapsed navbox must default to expanded", group.initialExpanded)
        assertNotNull("td.navbox-image img must be extracted", group.imageUrl)
        assertTrue(group.imageUrl!!.contains("logo.png"))
        assertEquals(2, group.sections.size)
        assertEquals("基础概念", group.sections[0].label)
        assertEquals(listOf("东方", "制作方"), group.sections[0].children.map { it.label })
        assertEquals("资料", group.sections[1].label)
        assertEquals("其他资料", group.sections[1].children.single().label)
        // Template link inside navbox-list preserved while navbar 查/编 stripped
        assertTrue(group.links.any { it.title == "细节资料导航" && it.targetPage == "模板:细节资料导航" })
        assertTrue(group.links.none { it.title == "查" || it.title == "编" })

        // Article with body content + collapsed navbox must stay collapsed by default
        val articleWithCollapsedNavbox = """
            <div class="mw-parser-output">
              <p>这是一篇普通词条正文。</p>
              <table class="navbox"><tbody><tr><td>
                <table class="nowraplinks mw-collapsible mw-collapsed"><tbody>
                  <tr><th class="navbox-title">底部折叠导航</th></tr>
                  <tr><td class="navbox-list"><a href="/博丽灵梦">博丽灵梦</a></td></tr>
                </tbody></table>
              </td></tr></tbody></table>
            </div>
        """.trimIndent()
        val articleParsed = WikiHtmlParser.parseSync(articleWithCollapsedNavbox)
        val articleNav = articleParsed.blocks.filterIsInstance<WikiBlock.NavboxCard>().single().group
        assertFalse("mw-collapsed navbox inside normal article must stay collapsed", articleNav.initialExpanded)

        // Standalone template page containing ONLY a navbox promotes initialExpanded = true
        val standaloneCollapsed = """
            <div class="mw-parser-output">
              <table class="navbox"><tbody><tr><td>
                <table class="nowraplinks mw-collapsible mw-collapsed"><tbody>
                  <tr><th class="navbox-title">独立模板页导航</th></tr>
                  <tr><td class="navbox-list"><a href="/博丽灵梦">博丽灵梦</a></td></tr>
                </tbody></table>
              </td></tr></tbody></table>
            </div>
        """.trimIndent()
        val standaloneParsed = WikiHtmlParser.parseSync(standaloneCollapsed)
        assertTrue(
            "Navbox-only page must auto-expand",
            standaloneParsed.blocks.filterIsInstance<WikiBlock.NavboxCard>().single().group.initialExpanded
        )
    }

    @Test
    fun unifiedTtHandlerParsesDialogueOmakeAndLyricsServerHtml() {
        assertTrue(TemplateParserRegistry.registeredIds().contains("tt_unified"))

        // 1. tt-type-dialogue with leading ul, ambox, scene thumb, remark, header-white (jaw/zhw), bgm, status, content (ruby/link/ref), bbsharp, narrator
        val dialogueHtml = """
            <div class="mw-parser-output">
              <ul><li>本词条内容为<b><a href="/东方绯想天">东方绯想天</a></b>的游戏对话</li></ul>
              <table class="metadata plainlinks ambox ambox-notice"><tbody><tr><td class="mbox-text">本词条为中日对照对话表</td></tr></tbody></table>
              <h2><span class="mw-headline" id="Stage_1">Stage 1</span></h2>
              <div class="thumb tnone"><div class="thumbinner"><a href="/文件:场景.jpg" class="image"><img src="https://upload.thbwiki.cc/scene1.jpg" width="225" height="168" /></a><div class="thumbcaption">1面场景</div></div></div>
              <table class="wikitable tt-table tt-type-dialogue">
                <tbody>
                  <tr class="tt-remark"><td class="tt-remark"></td><td class="tt-ja"><div class="poem">緋色の霧雨</div></td><td class="tt-zh"><div class="poem">绯色的雾雨</div></td></tr>
                  <tr class="tt-header-white"><td class="tt-w"></td><td class="tt-jaw"><div class="poem">快晴</div></td><td class="tt-zhw"><div class="poem">晴朗</div></td></tr>
                  <tr class="tt-bgm"><td class="tt-bgm"></td><td class="tt-ja"><div class="poem">BGM: 日常坐臥</div></td><td class="tt-zh"><div class="poem">BGM: 日常坐卧</div></td></tr>
                  <tr class="tt-status-header"><td class="tt-s"></td><td colspan="2" class="tt-status"><div class="poem"><a href="/露米娅">露米娅</a> 登场</div></td></tr>
                  <tr class="tt-content">
                    <td class="tt-char"><div class="poem">博丽灵梦</div></td>
                    <td class="tt-ja"><div class="poem"><ruby>鈍<rt>なま</rt></ruby>っていない！</div></td>
                    <td class="tt-zh"><div class="poem">去<a href="/红魔馆">红魔馆</a>看看<sup id="cite_ref-1" class="reference"><a href="#cite_note-1">1</a></sup></div></td>
                  </tr>
                  <tr class="tt-bbsharp">
                    <td class="tt-bbsharp"><div class="poem">豫母都日狭美</div></td>
                    <td class="tt-ja"><div class="poem">地獄の流儀に従って頂きます！</div></td>
                    <td class="tt-zh"><div class="poem">还请您配合一下地狱的规矩！</div></td>
                  </tr>
                  <tr class="tt-narrator"><td class="tt-narrator"></td><td class="tt-ja"><div class="poem">夏の博麗神社</div></td><td class="tt-zh"><div class="poem">夏季的博丽神社</div></td></tr>
                </tbody>
              </table>
              <ol class="references"><li id="cite_note-1"><span class="reference-text">测试脚注说明。</span></li></ol>
            </div>
        """.trimIndent()

        val dlgParsed = WikiHtmlParser.parseSync(dialogueHtml)
        assertTrue(dlgParsed.leadBlocks.any { it is WikiBlock.ListBlock })
        assertTrue(dlgParsed.leadBlocks.any { it is WikiBlock.Callout })
        val stage1Blocks = dlgParsed.sections.single().blocks
        assertTrue("Scene figure before tt-table must be preserved", stage1Blocks.any { it is WikiBlock.ImageFigure })
        val dlgTable = stage1Blocks.filterIsInstance<WikiBlock.TranslationTable>().single()
        assertEquals(TranslationTableType.DIALOGUE, dlgTable.tableType)
        assertEquals(7, dlgTable.rows.size)

        assertEquals(TranslationRowKind.REMARK, dlgTable.rows[0].rowKind)
        assertEquals(TranslationRowKind.HEADER_WHITE, dlgTable.rows[1].rowKind)
        assertTrue(dlgTable.rows[1].isHeading)
        assertTrue(dlgTable.rows[1].jaLines.single().spans.any { it is WikiInlineSpan.Text && it.text.contains("快晴") })
        assertTrue(dlgTable.rows[1].zhLines.single().spans.any { it is WikiInlineSpan.Text && it.text.contains("晴朗") })

        assertEquals(TranslationRowKind.BGM, dlgTable.rows[2].rowKind)
        assertEquals(TranslationRowKind.STATUS, dlgTable.rows[3].rowKind)
        assertTrue(dlgTable.rows[3].zhLines.single().spans.any { it is WikiInlineSpan.Link && it.targetPage == "露米娅" })

        val speechRow = dlgTable.rows[4]
        assertEquals(TranslationRowKind.DIALOGUE, speechRow.rowKind)
        assertEquals("博丽灵梦", speechRow.speakerSpans.filterIsInstance<WikiInlineSpan.Text>().joinToString("") { it.text })
        assertTrue(speechRow.jaLines.single().spans.any { it is WikiInlineSpan.Ruby && it.base == "鈍" && it.annotation == "なま" })
        assertTrue(speechRow.zhLines.single().spans.any { it is WikiInlineSpan.Link && it.targetPage == "红魔馆" })
        assertTrue(speechRow.zhLines.single().spans.any { it is WikiInlineSpan.FootnoteRef && it.footnoteId == "cite_note-1" })

        val sharpRow = dlgTable.rows[5]
        assertEquals(TranslationRowKind.DIALOGUE, sharpRow.rowKind)
        assertTrue(sharpRow.isEmphasis)
        assertEquals("豫母都日狭美", sharpRow.speakerSpans.filterIsInstance<WikiInlineSpan.Text>().joinToString("") { it.text })

        assertEquals(TranslationRowKind.NARRATOR, dlgTable.rows[6].rowKind)

        // 2. tt-type-omaketxt preserving leading ul + notice + image
        val omakeHtml = """
            <div class="mw-parser-output">
              <ul><li>本词条内容为官方游戏TH06<b><a href="/东方红魔乡">东方红魔乡</a></b>的附带文档之一</li></ul>
              <table class="wikitable tt-table tt-type-omaketxt">
                <tbody>
                  <tr class="tt-content">
                    <td class="tt-ja" lang="ja"><div class="poem">あとがき　上海アリス通信 vol.1</div></td>
                    <td class="tt-zh" lang="zh"><div class="poem">后记 上海爱丽丝通信 vol.1</div></td>
                  </tr>
                </tbody>
              </table>
            </div>
        """.trimIndent()
        val omakeParsed = WikiHtmlParser.parseSync(omakeHtml)
        assertTrue(omakeParsed.blocks.any { it is WikiBlock.ListBlock })
        val omakeTable = omakeParsed.blocks.filterIsInstance<WikiBlock.TranslationTable>().single()
        assertEquals(TranslationTableType.OMAKE, omakeTable.tableType)
        assertEquals(1, omakeTable.rows.size)
        assertTrue(omakeTable.rows.single().zhLines.single().spans.any { it is WikiInlineSpan.Text && it.text.contains("上海爱丽丝通信") })

        // 3. tt-type-lyrics routed through unified handler to LyricsSheet
        val lyricsHtml = """
            <div class="mw-parser-output">
              <table class="wikitable tt-table tt-type-lyrics">
                <tbody>
                  <tr class="tt-lyrics-header"><td class="tt-lyrics"></td><td class="tt-mainh">日文</td><td class="tt-tranh">中文</td></tr>
                  <tr class="tt-main-en"><td class="tt-time"></td><td class="tt-en"><div class="poem">(Fly to the sky…)</div></td><td class="tt-zh"></td></tr>
                  <tr class="tt-lyrics-sep"><td class="tt-sep"></td><td class="tt-text"></td><td class="tt-tran"></td></tr>
                  <tr class="tt-main-ja"><td class="tt-time">00:12</td><td class="tt-ja"><div class="poem">作り物の安寧に</div></td><td class="tt-zh"><div class="poem">在虚假的安宁里</div></td></tr>
                </tbody>
              </table>
            </div>
        """.trimIndent()
        val lyricsSheet = WikiHtmlParser.parseSync(lyricsHtml).blocks.filterIsInstance<WikiBlock.LyricsSheet>().single()
        assertTrue(lyricsSheet.hasTimeCodes)
        assertTrue(lyricsSheet.hasTranslation)
        assertEquals(3, lyricsSheet.lines.size)
        assertTrue(lyricsSheet.lines[1].isSeparator)
    }

    @Test
    fun hardenedWikiDslParsersStripSwitchesMultilineTemplatesFilesAndHandleJawZhw() {
        val rawDialogue = """
            __DIALOGUE__
            __NOTOC__
            {{游戏对话提示头部
            |游戏编号=TH10.5
            |游戏名=东方绯想天
            |中日对照=1
            |补充内容=* 翻译：[[用户:测试]]
            }}
            == Stage 1 ==
            [[文件: 红魔乡1面场景.jpg|225px|thumb|center|红魔乡1面场景]]
            jaw
            快晴
            zhw
            晴朗
            bgm
            ja
            BGM: 日常坐臥
            zh
            BGM：日常坐卧
            char
            博丽灵梦
            ja
            {{ruby-ja|鈍|なま}}っていない！
            zh
            没有迟钝！<ref>隐藏注释不应混入台词</ref>
            [[分类:东方绯想天游戏对话]]
        """.trimIndent()

        val dlg = WikiDslParsers.parseDialogue("东方绯想天/博丽灵梦", rawDialogue)
        val allTexts = dlg.entries.flatMap { e ->
            when (e) {
                is DialogueEntry.Banner -> listOf(e.text)
                is DialogueEntry.Speech -> listOf(e.speaker, e.jaText, e.zhText, e.remark)
            }
        }
        val joined = allTexts.joinToString("\n")
        assertFalse("Behavior switch must be stripped", joined.contains("__NOTOC__"))
        assertFalse("Multiline template params must be stripped", joined.contains("游戏编号"))
        assertFalse("File embed must be stripped", joined.contains("红魔乡1面场景"))
        assertFalse("jaw key must not leak", joined.lines().any { it.trim().equals("jaw", ignoreCase = true) })
        assertFalse("zhw key must not leak", joined.lines().any { it.trim().equals("zhw", ignoreCase = true) })
        assertFalse("Ref body must not leak into dialogue", joined.contains("隐藏注释不应混入台词"))
        assertFalse("Category link must be stripped", joined.contains("分类:"))

        val headerBanner = dlg.entries.filterIsInstance<DialogueEntry.Banner>().firstOrNull { it.type == "header" }
        assertNotNull("jaw/zhw should produce header banner", headerBanner)
        assertTrue(headerBanner!!.text.contains("晴朗"))

        val bgmBanner = dlg.entries.filterIsInstance<DialogueEntry.Banner>().firstOrNull { it.type == "bgm" }
        assertNotNull("bgm block should produce bgm banner", bgmBanner)
        assertTrue(bgmBanner!!.text.contains("日常坐卧"))

        val speech = dlg.entries.filterIsInstance<DialogueEntry.Speech>().single()
        assertEquals("博丽灵梦", speech.speaker)
        assertEquals("鈍（なま）っていない！", speech.jaText)
        assertEquals("没有迟钝！", speech.zhText)

        // Omake DSL hardening (__OMAKE__, __TOC__, multiline template, [[File:...]], jaw/zhw, &#45;)
        val rawOmake = """
            __OMAKE__
            __TOC__
            {{附带文档提示头部
            |作品=东方红魔乡
            |备注=测试
            }}
            [[File:Cover.png|thumb|封面]]
            jaw
            あとがき
            zhw
            附带后记
            ja
            &#45;---テスト
            zh
            &#45;---测试正文
            [[分类:附带文档]]
        """.trimIndent()
        assertTrue(WikiDslParsers.isOmakeDsl(rawOmake))
        val omake = WikiDslParsers.parseOmake("东方红魔乡/Omake", rawOmake)
        assertEquals(1, omake.sections.size)
        assertEquals("附带后记", omake.sections.single().heading)
        assertEquals(listOf("----测试正文"), omake.sections.single().zhParagraphs)
        assertEquals(listOf("----テスト"), omake.sections.single().jaParagraphs)
    }
}
