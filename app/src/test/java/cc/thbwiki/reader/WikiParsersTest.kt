package cc.thbwiki.reader

import cc.thbwiki.reader.data.model.DialogueEntry
import cc.thbwiki.reader.data.model.WikiBlock
import cc.thbwiki.reader.data.model.WikiInlineSpan
import cc.thbwiki.reader.data.parser.WikiDslParsers
import cc.thbwiki.reader.data.parser.WikiHtmlParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WikiParsersTest {

    @Test
    fun htmlParserExtractsNavboxFootnotesHeimuAndInfobox() {
        val sampleHtml = """
            <div class="mw-parser-output">
              <table class="infobox chara-info">
                <tr><th>博丽灵梦</th></tr>
                <tr><th>种族</th><td>人类</td></tr>
                <tr><th>能力</th><td>主要是在空中飞翔程度的能力</td></tr>
              </table>
              <p>她是<a href="/博丽神社">博丽神社</a>的巫女<span class="heimu" title="你知道的太多了">其实很缺香火钱</span><sup class="reference"><a href="#cite_note-1">[1]</a></sup>，还有<a href="/index.php?title=不存在的词条&action=edit&redlink=1" class="new">红链</a>。</p>
              <div class="mw-collapsible mw-collapsed">
                <div>剧透内容</div>
                <div class="mw-collapsible-content"><p>隐藏的设定说明。</p></div>
              </div>
              <table class="navbox">
                <tr><th class="navbox-title">东方红魔乡 导航</th></tr>
                <tr><td class="navbox-list"><a href="/博丽灵梦">博丽灵梦</a> · <a href="/雾雨魔理沙">雾雨魔理沙</a></td></tr>
              </table>
              <ol class="references">
                <li id="cite_note-1"><span class="reference-text">出自《东方红魔乡》附带文档。</span></li>
              </ol>
            </div>
        """.trimIndent()

        val parsed = WikiHtmlParser.parseSync(sampleHtml)

        // Navbox extracted and stripped from body blocks
        assertEquals(1, parsed.navboxes.size)
        assertEquals("东方红魔乡 导航", parsed.navboxes.first().title)
        assertEquals(2, parsed.navboxes.first().links.size)

        // Footnotes extracted
        assertTrue(parsed.footnotes.containsKey("cite_note-1"))
        assertEquals("出自《东方红魔乡》附带文档。", parsed.footnotes["cite_note-1"]?.text)

        // Infobox + Paragraph + Collapsible present
        assertTrue(parsed.blocks.any { it is WikiBlock.Infobox })
        assertTrue(parsed.blocks.any { it is WikiBlock.Collapsible })

        val paragraph = parsed.blocks.filterIsInstance<WikiBlock.Paragraph>().first()
        assertTrue(paragraph.spans.any { it is WikiInlineSpan.Link && it.targetPage == "博丽神社" && !it.isRedLink })
        assertTrue(paragraph.spans.any { it is WikiInlineSpan.Heimu && it.text == "其实很缺香火钱" })
        assertTrue(paragraph.spans.any { it is WikiInlineSpan.FootnoteRef && it.footnoteId == "cite_note-1" })
        assertTrue(paragraph.spans.any { it is WikiInlineSpan.Link && it.isRedLink })
    }

    @Test
    fun dslParserParsesDialogueLyricsAndOmake() {
        val dialogueRaw = """
            __DIALOGUE__
            == Stage 1 ==
            bgm: ほおずきみたいに紅い魂
            char: 博丽灵梦
            ja: 昼間から暗いなんて不気味ね。
            zh: 大白天就这么暗真让人毛骨悚然呢。
            char: 露米娅
            ja: そーなのかー
            zh: 是这样吗—
        """.trimIndent()
        val dialogue = WikiDslParsers.parseDialogue("东方红魔乡/灵梦A", dialogueRaw)
        assertEquals(4, dialogue.entries.size)
        assertTrue(dialogue.entries[0] is DialogueEntry.Banner)
        assertTrue(dialogue.entries[1] is DialogueEntry.Banner)
        val firstSpeech = dialogue.entries[2] as DialogueEntry.Speech
        assertEquals("博丽灵梦", firstSpeech.speaker)
        assertEquals("大白天就这么暗真让人毛骨悚然呢。", firstSpeech.zhText)

        val lyricsRaw = """
            __LYRICS__
            {{歌词信息|语言=日语|译者=测试}}
            lyrics=
            time=00:01
            ja=流れてく 時の中ででも
            zh=即使在流逝的时光之中
            sep=
            ja=気だるさが ほらグルグル廻って
            zh=慵懒的感觉仍在不停盘旋
        """.trimIndent()
        val lyrics = WikiDslParsers.parseLyrics("Bad Apple!!", lyricsRaw)
        assertEquals("日语", lyrics.metadata["语言"])
        assertEquals(3, lyrics.lines.size)
        assertTrue(lyrics.lines[1].isSeparator)

        val omakeRaw = """
            __OMAKETXT__
            == 序言 ==
            ja
            これは幻想郷の物語。
            zh
            这是幻想乡的故事。
        """.trimIndent()
        val omake = WikiDslParsers.parseOmake("东方红魔乡/Omake", omakeRaw)
        assertEquals(1, omake.sections.size)
        assertEquals("序言", omake.sections.first().heading)
        assertEquals(listOf("这是幻想乡的故事。"), omake.sections.first().zhParagraphs)
    }

    @Test
    fun dataTableExtractsInlineMp3AndMidiAudioTracks() {
        val html = """
            <div class="mw-parser-output">
              <table class="wikitable" border="1">
                <tbody>
                  <tr><td width="100"><b>官方MIDI</b></td><td><a href="/%E6%96%87%E4%BB%B6:th08_08.mid" title="文件:th08 08.mid">th08_08.mid</a></td></tr>
                  <tr><td><b>MP3格式</b></td><td><a href="/%E6%96%87%E4%BB%B6:th08_08.mp3" title="文件:th08 08.mp3">th08_08.mp3</a><br /><audio src="https://upload.thbwiki.cc/9/9c/th08_08.mp3" loop="" controls="" preload="none"></audio></td></tr>
                </tbody>
              </table>
            </div>
        """.trimIndent()
        val parsed = WikiHtmlParser.parseSync(html)
        val table = parsed.blocks.filterIsInstance<WikiBlock.DataTable>().first()
        val midiCell = table.rows[0][1]
        val mp3Cell = table.rows[1][1]

        val midiTrack = midiCell.blocks.filterIsInstance<WikiBlock.AudioTrack>().firstOrNull()
        val mp3Track = mp3Cell.blocks.filterIsInstance<WikiBlock.AudioTrack>().firstOrNull()
        assertEquals("https://upload.thbwiki.cc/c/c5/th08_08.mid", midiTrack?.audioUrl)
        assertEquals("https://upload.thbwiki.cc/9/9c/th08_08.mp3", mp3Track?.audioUrl)
    }

    @Test
    fun lyricsDslHandlesMixedLanguageAndUntranslatedSongs() {
        val raw = """
            __LYRICS__
            {{歌词信息|
            | 语言 = 日文，英文，
            | 翻译 =
            | 译者 =
            }}
            lyrics=
            time=
            en=(Fly to the sky…)
            zh=
            sep=
            time=
            ja={{lang|en|stab&dance}}　{{ruby|天鵞絨|ビロード}}
            zh=
        """.trimIndent()
        val doc = WikiDslParsers.parseLyrics("&dance", raw)
        assertEquals(false, doc.hasTranslation)
        assertEquals(listOf("日文", "英文"), doc.originalLanguages)
        val nonSep = doc.lines.filterNot { it.isSeparator }
        assertEquals(2, nonSep.size)
        assertEquals("en", nonSep[0].originalLang)
        assertEquals("(Fly to the sky…)", nonSep[0].originalText)
        assertEquals("ja", nonSep[1].originalLang)
        assertEquals("stab&dance　天鵞絨（ビロード）", nonSep[1].originalText)
    }

    @Test
    fun parsesTquoteRquoteCquoteWithoutDecorativeBracketImageLeak() {
        val html = """
            <div class="mw-parser-output">
              <div style="display: table; margin: auto;">
                <div style="display: table-row;">
                  <div style="display: table-cell;">
                    <div style="display: table; margin: 0px 35px 0px 35px;">
                      <div style="display: table-row;">
                        <div style="display: table-cell; vertical-align: top; padding: 10px;">
                          <img alt="Corner bracket left sh1.svg" src="https://upload.thbwiki.cc/thumb/a/a7/Corner_bracket_left_sh1.svg/20px-Corner_bracket_left_sh1.svg.png" width="20" height="29" />
                        </div>
                        <div style="display: table-cell; text-align: left; padding: 15px;">觉大师自大唐引声念佛御相传归朝之时。<br/>于船中有虚空声告云。我名摩多罗神。</div>
                        <div style="display: table-cell; vertical-align: bottom; padding: 10px;">
                          <img alt="Corner bracket right sh1.svg" src="https://upload.thbwiki.cc/thumb/d/d4/Corner_bracket_right_sh1.svg/20px-Corner_bracket_right_sh1.svg.png" width="20" height="29" />
                        </div>
                      </div>
                    </div>
                  </div>
                </div>
                <div style="display: table-row;">
                  <div style="display: table-cell; font-size: small; text-align: right; padding-right: 50px;">——溪岚拾叶集<sup class="reference" id="cite_ref-3"><a href="#cite_note-3">3</a></sup></div>
                </div>
              </div>
              <div style="display: table; margin: auto;">
                <div style="display: table-row;">
                  <div style="display: table-cell;">
                    <div style="display: table; margin: 0px 35px 0px 35px;">
                      <div style="display: table-row;">
                        <div style="display: table-cell; vertical-align: top; padding: 5px;">
                          <img alt="Open Iconic double quote sans left.svg" src="https://upload.thbwiki.cc/thumb/1/11/Open_Iconic_double_quote_sans_left.svg/25px-Open_Iconic_double_quote_sans_left.svg.png" width="25" height="25" />
                        </div>
                        <div style="display: table-cell; text-align: left; padding: 15px;">这是双引号引文测试。</div>
                        <div style="display: table-cell; vertical-align: bottom; padding: 5px;">
                          <img alt="Open Iconic double quote sans right.svg" src="https://upload.thbwiki.cc/thumb/2/22/Open_Iconic_double_quote_sans_right.svg/25px-Open_Iconic_double_quote_sans_right.svg.png" width="25" height="25" />
                        </div>
                      </div>
                    </div>
                  </div>
                </div>
                <div style="display: table-row;">
                  <div style="display: table-cell; font-size: small; text-align: right; padding-right: 50px;">——东方文花帖</div>
                </div>
              </div>
              <blockquote class="templatequote">
                <div>经典引用正文。</div>
                <div class="templatequotecite">——<cite>幻想乡缘起</cite></div>
              </blockquote>
            </div>
        """.trimIndent()

        val parsed = WikiHtmlParser.parseSync(html)
        assertTrue(parsed.blocks.filterIsInstance<WikiBlock.ImageFigure>().isEmpty())
        val quotes = parsed.blocks.filterIsInstance<WikiBlock.Quote>()
        assertEquals(3, quotes.size)
        assertEquals(WikiBlock.QuoteStyle.CORNER_BRACKET, quotes[0].style)
        assertTrue(quotes[0].spans.any { it is WikiInlineSpan.Text && it.text.contains("摩多罗神") })
        assertTrue(quotes[0].attributionSpans.any { it is WikiInlineSpan.Text && it.text.contains("溪岚拾叶集") })
        assertEquals(WikiBlock.QuoteStyle.DOUBLE_QUOTE, quotes[1].style)
        assertTrue(quotes[1].attributionSpans.any { it is WikiInlineSpan.Text && it.text.contains("东方文花帖") })
        assertEquals(WikiBlock.QuoteStyle.CLASSIC, quotes[2].style)
        assertTrue(quotes[2].attributionSpans.any { it is WikiInlineSpan.Text && it.text.contains("幻想乡缘起") })
    }

    @Test
    fun linkRouterExtractsDirectQueryAnchorAndBrowserShareUrls() {
        assertEquals(
            "摩多罗隐岐奈/分析考据",
            cc.thbwiki.reader.ui.navigation.ThbWikiLinkRouter.extractTitleFromUrl(
                "https://thwiki.cc/%E6%91%A9%E5%A4%9A%E7%BD%97%E9%9A%90%E5%B2%90%E5%A5%88/%E5%88%86%E6%9E%90%E8%80%83%E6%8D%AE"
            )
        )
        assertEquals(
            "摩多罗隐岐奈/分析考据#来源",
            cc.thbwiki.reader.ui.navigation.ThbWikiLinkRouter.extractTitleFromUrl(
                "https://thwiki.cc/index.php?title=%E6%91%A9%E5%A4%9A%E7%BD%97%E9%9A%90%E5%B2%90%E5%A5%88/%E5%88%86%E6%9E%90%E8%80%83%E6%8D%AE#%E6%9D%A5%E6%BA%90"
            )
        )
        assertEquals(
            "博丽灵梦",
            cc.thbwiki.reader.ui.navigation.ThbWikiLinkRouter.extractTitleFromSharedText(
                "博丽灵梦 - THBWiki · 专业性的东方Project维基百科 https://thwiki.cc/%E5%8D%9A%E4%B8%BD%E7%81%B5%E6%A2%A6"
            )
        )
        assertEquals(
            null,
            cc.thbwiki.reader.ui.navigation.ThbWikiLinkRouter.extractTitleFromUrl("https://thwiki.cc/首页")
        )
        assertEquals(
            null,
            cc.thbwiki.reader.ui.navigation.ThbWikiLinkRouter.extractTitleFromSharedText("https://example.com/test")
        )
    }

    @Test
    fun preservesInlineSpritesAndMixedParagraphImagesWithoutBlockSplit() {
        val html = """
            <div class="mw-parser-output">
              <h4><span class="mw-headline" id="P点">P点</span></h4>
              <p><a href="/文件:P点（灵异传）.gif" class="image"><img alt="P点（灵异传）.gif" src="https://upload.thbwiki.cc/8/8e/P.gif" width="25" height="25" data-file-width="25" data-file-height="25" /></a></p>
              <h4><span class="mw-headline" id="反弹圆球与反弹杆">反弹圆球与反弹杆</span></h4>
              <p><a href="/文件:反弹圆球（灵异传）.gif" class="image"><img alt="反弹圆球（灵异传）.gif" src="https://upload.thbwiki.cc/7/75/Ball.gif" width="26" height="26" /></a>与<a href="/文件:反弹杆（灵异传）.gif" class="image"><img alt="反弹杆（灵异传）.gif" src="https://upload.thbwiki.cc/0/0d/Bar.gif" width="66" height="8" /></a></p>
              <div class="thumb tright"><div class="thumbinner"><a href="/文件:灵异传游戏截图.jpg" class="image"><img alt="灵异传游戏截图.jpg" src="https://upload.thbwiki.cc/c/cc/Shot.jpg" width="640" height="400" class="thumbimage" /></a><div class="thumbcaption">游戏画面</div></div></div>
            </div>
        """.trimIndent()

        val parsed = WikiHtmlParser.parseSync(html)
        // Small sprites must stay inline inside Paragraph (zero Gallery / zero stretched ImageFigure for sprites)
        assertTrue(parsed.blocks.filterIsInstance<WikiBlock.Gallery>().isEmpty())
        val figures = parsed.blocks.filterIsInstance<WikiBlock.ImageFigure>()
        assertEquals(1, figures.size)
        assertEquals("游戏画面", figures.first().image.caption)

        val paragraphs = parsed.blocks.filterIsInstance<WikiBlock.Paragraph>()
        assertEquals(2, paragraphs.size)
        val pPointImg = paragraphs[0].spans.single() as WikiInlineSpan.InlineImage
        assertEquals(25, pPointImg.widthPx)
        assertEquals(25, pPointImg.heightPx)

        val mixed = paragraphs[1].spans
        assertEquals(3, mixed.size)
        assertTrue(mixed[0] is WikiInlineSpan.InlineImage)
        assertEquals("与", (mixed[1] as WikiInlineSpan.Text).text)
        val barImg = mixed[2] as WikiInlineSpan.InlineImage
        assertEquals(66, barImg.widthPx)
        assertEquals(8, barImg.heightPx)
    }
}
