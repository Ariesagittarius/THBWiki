package cc.thbwiki.reader.data.parser.templates.workcard

import cc.thbwiki.reader.data.model.WikiBlock
import cc.thbwiki.reader.data.parser.WikiHtmlParser
import cc.thbwiki.reader.data.settings.ContentRatingLevel
import cc.thbwiki.reader.data.settings.ThbContentRatingHtmlPreprocessor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class WorkCardContentRatingTest {

    @Test
    fun simpleWorkWithCommentAndRatingStartExtractsR18() {
        val html = """
            <rating-start-r18></rating-start-r18>
            <div class="simple_work bg-color-odd-even">
              <div class="simple_work-cover"><!--cr-r18-<a href="/File:Cover.jpg" class="image"><img alt="Cover" src="https://static.thwiki.cc/thumb/a/a1/Cover.jpg/100px-Cover.jpg" /></a>-r18-cr--></div>
              <div class="simple_work-title"><a href="/%E6%9D%B1%E6%96%B9%E8%AA%BF%E6%95%99%E5%8F%B2%E8%A8%98" title="東方調教史記">東方調教史記</a></div>
              <div class="simple_work-props">
                <div>首发日期：2013-12-30</div>
                <div>漫画（R18）</div>
              </div>
            </div>
            <rating-end-r18></rating-end-r18>
        """.trimIndent()

        val parsed = WikiHtmlParser.parseSync(html)
        val card = parsed.blocks.filterIsInstance<WikiBlock.WorkCard>().firstOrNull()
        assertNotNull("Expected parsed WorkCard", card)
        assertEquals(ContentRatingLevel.R18, card!!.coverContentRating)
    }

    @Test
    fun simpleWorkTextFallbackExtractsR18EvenWithoutCommentMarker() {
        val html = """
            <div class="simple_work">
              <div class="simple_work-cover"><a href="/File:Cover2.jpg" class="image"><img alt="Cover2" src="https://static.thwiki.cc/thumb/b/b2/Cover2.jpg/100px-Cover2.jpg" /></a></div>
              <div class="simple_work-title"><a href="/TestWork" title="TestWork">TestWork</a></div>
              <div class="simple_work-props">
                <div>漫画（R-18G）</div>
              </div>
            </div>
        """.trimIndent()

        val parsed = WikiHtmlParser.parseSync(html)
        val card = parsed.blocks.filterIsInstance<WikiBlock.WorkCard>().firstOrNull()
        assertNotNull("Expected parsed WorkCard", card)
        assertEquals(ContentRatingLevel.R18G, card!!.coverContentRating)
    }

    @Test
    fun extractRatingFromTextHandlesVariantsAndNormalText() {
        assertEquals(ContentRatingLevel.R18G, ThbContentRatingHtmlPreprocessor.extractRatingFromText("漫画（R18G）"))
        assertEquals(ContentRatingLevel.R18, ThbContentRatingHtmlPreprocessor.extractRatingFromText("漫画（R18）"))
        assertEquals(ContentRatingLevel.R15, ThbContentRatingHtmlPreprocessor.extractRatingFromText("画集 (R-15)"))
        assertEquals(ContentRatingLevel.NONE, ThbContentRatingHtmlPreprocessor.extractRatingFromText("全年龄漫画 B5 尺寸"))
    }
}
