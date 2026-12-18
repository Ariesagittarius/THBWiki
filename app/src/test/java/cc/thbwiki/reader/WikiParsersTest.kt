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
}
