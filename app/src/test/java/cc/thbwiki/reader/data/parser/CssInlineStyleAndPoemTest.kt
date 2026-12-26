package cc.thbwiki.reader.data.parser

import cc.thbwiki.reader.data.model.WikiBlock
import cc.thbwiki.reader.data.model.WikiInlineSpan
import cc.thbwiki.reader.data.parser.templates.style.CssInlineStyleParser
import org.jsoup.Jsoup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CssInlineStyleAndPoemTest {

    @Test
    fun parsesCenteredLargeGlowingDiv() {
        val html = """
            <div class="mw-parser-output">
              <div style="text-align:center; text-shadow:0em 0em 0.3em #00BFFF; font-size:30px">欢迎来到我的用户Wiki</div>
            </div>
        """.trimIndent()
        val parsed = WikiHtmlParser.parseSync(html)
        val para = parsed.leadBlocks.filterIsInstance<WikiBlock.Paragraph>().firstOrNull()
        assertNotNull(para)
        assertTrue(para!!.alignCenter)
        val span = para.spans.filterIsInstance<WikiInlineSpan.Text>().first()
        assertEquals("欢迎来到我的用户Wiki", span.text)
        assertTrue("Expected fontScale > 1.8, was ${span.fontScale}", span.fontScale > 1.8f)
        assertEquals("#00BFFF", span.shadowColorHex)
        assertTrue(span.shadowBlurDp > 1f)
    }

    @Test
    fun preservesRichInlineStylesInHeadings() {
        val html = """
            <div class="mw-parser-output">
              <h2><span class="mw-headline" id="音乐天空璋">音乐<span style="color:#98ff4d">天</span><span style="color:#6cc136">空</span><span style="color:#006400">璋</span></span></h2>
              <h3><span class="mw-headline" id="春"><span style="color:#FF1493;text-shadow:0 0 0.3em #FF69B4">春</span></span></h3>
            </div>
        """.trimIndent()
        val parsed = WikiHtmlParser.parseSync(html)
        assertEquals(1, parsed.sections.size)
        val h2Section = parsed.sections.first()
        assertEquals("音乐天空璋", h2Section.section.title)
        assertTrue(h2Section.section.titleSpans.any { it is WikiInlineSpan.Text && it.colorHex == "#98FF4D" })

        val h3 = h2Section.blocks.filterIsInstance<WikiBlock.Heading>().firstOrNull()
        assertNotNull(h3)
        val springSpan = h3!!.titleSpans.filterIsInstance<WikiInlineSpan.Text>().first()
        assertEquals("春", springSpan.text)
        assertEquals("#FF1493", springSpan.colorHex)
        assertEquals("#FF69B4", springSpan.shadowColorHex)
    }

    @Test
    fun poemWithMixedParagraphsAndListsDoesNotFlattenTogether() {
        val html = """
            <div class="mw-parser-output">
              <div class="poem">
                <p><s><big><big><b><a href="/%E6%B8%B8%E6%88%8F%E5%AF%B9%E8%AF%9D" title="游戏对话">游戏对话</a></b></big></big></s> 已经大体完成<br /></p>
                <ul>
                  <li><s>修社团词条。</s> 已被修完</li>
                  <li>待删除页面已成功删除</li>
                </ul>
              </div>
            </div>
        """.trimIndent()
        val parsed = WikiHtmlParser.parseSync(html)
        val para = parsed.leadBlocks.filterIsInstance<WikiBlock.Paragraph>().firstOrNull()
        val list = parsed.leadBlocks.filterIsInstance<WikiBlock.ListBlock>().firstOrNull()
        assertNotNull("Expected Paragraph block separated from list", para)
        assertNotNull("Expected ListBlock separated from paragraph", list)
        assertEquals(2, list!!.items.size)

        val link = para!!.spans.filterIsInstance<WikiInlineSpan.Link>().first()
        assertEquals("游戏对话", link.text)
        assertTrue(link.bold)
        assertTrue(link.strikethrough)
        assertTrue("Expected nested <big><big> scale > 1.3, was ${link.fontScale}", link.fontScale > 1.3f)
    }

    @Test
    fun richInlinePreRendersAsWrappedQuoteWhileCodePreStaysCodeBlock() {
        val html = """
            <div class="mw-parser-output">
              <pre><b>并不是说只要成立了社团就可以写在THBWiki上。<a href="/%E4%B8%9C%E6%96%B9%E7%9B%B8%E5%85%B3QQ%E7%BE%A4%E7%BB%84%E5%88%97%E8%A1%A8" title="东方相关QQ群组列表">东方相关QQ群组列表</a></b></pre>
              <pre><code>val x = 1</code></pre>
            </div>
        """.trimIndent()
        val parsed = WikiHtmlParser.parseSync(html)
        val quote = parsed.leadBlocks.filterIsInstance<WikiBlock.Quote>().firstOrNull()
        val code = parsed.leadBlocks.filterIsInstance<WikiBlock.CodeBlock>().firstOrNull()
        assertNotNull("Rich HTML <pre> should parse as wrapped Quote", quote)
        assertTrue(quote!!.spans.any { it is WikiInlineSpan.Link && it.targetPage == "东方相关QQ群组列表" })
        assertNotNull("Explicit <pre><code> should stay CodeBlock", code)
        assertEquals("val x = 1", code!!.code)
    }

    @Test
    fun cssInlineStyleParserHandlesStandardSubsetSafely() {
        val el = Jsoup.parseBodyFragment(
            """<span style="font-weight:700; font-style:italic; text-decoration:underline line-through; font-size:150%; text-align:right; color:rgb(255, 20, 147)">x</span>"""
        ).selectFirst("span")!!
        val css = CssInlineStyleParser.parse(el)
        assertEquals(true, css.bold)
        assertEquals(true, css.italic)
        assertEquals(true, css.underline)
        assertEquals(true, css.strikethrough)
        assertEquals(1.5f, css.fontScale!!, 0.01f)
        assertEquals("end", css.textAlign)
        assertEquals("#FF1493", css.colorHex)
        assertFalse(css.isEmpty)
    }
}
