package cc.thbwiki.reader.data.network

import cc.thbwiki.reader.BuildConfig
import cc.thbwiki.reader.data.model.WikiBlock
import cc.thbwiki.reader.data.model.WikiInlineSpan
import cc.thbwiki.reader.data.model.WikiSection
import cc.thbwiki.reader.data.parser.WikiHtmlParser
import cc.thbwiki.reader.ui.navigation.ThbWikiLinkRouter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.UnknownHostException

/**
 * Dual-site compatibility regression suite covering both production (`thwiki.cc`, MW 1.39 / SMW 4.x)
 * and the upcoming upgrade stack (`test.thwiki.cc`, MW 1.47 / SMW 7.4 / TabberNeue 4.1 / Citizen).
 */
class TestDomainCompatibilityTest {

    @Test
    fun siteConfigCentralizesActiveHostAndAcceptsAllWikiAliases() {
        val expectedHost = BuildConfig.WIKI_PRIMARY_HOST.trim().lowercase()
        assertEquals(expectedHost, ThbWikiSiteConfig.PRIMARY_HOST)
        assertEquals("https://$expectedHost", ThbWikiSiteConfig.SITE_BASE)
        assertEquals("https://$expectedHost/api.php", ThbWikiSiteConfig.API_BASE)
        assertEquals("https://$expectedHost/", ThbWikiSiteConfig.REFERER)

        assertTrue(ThbWikiSiteConfig.isWikiHost("thwiki.cc"))
        assertTrue(ThbWikiSiteConfig.isWikiHost("www.thwiki.cc"))
        assertTrue(ThbWikiSiteConfig.isWikiHost("m.thwiki.cc"))
        assertTrue(ThbWikiSiteConfig.isWikiHost("test.thwiki.cc"))
        assertTrue(ThbWikiSiteConfig.isWikiHost("thbwiki.cc"))

        // Sister/CDN subdomains must NOT be hijacked as wiki article hosts
        assertFalse(ThbWikiSiteConfig.isWikiHost("cd.thwiki.cc"))
        assertFalse(ThbWikiSiteConfig.isWikiHost("dream.thwiki.cc"))
        assertFalse(ThbWikiSiteConfig.isWikiHost("upload.thbwiki.cc"))

        // Media CDNs receive safe site Referer
        assertTrue(ThbWikiSiteConfig.isSiteOrMediaHost("upload.thbwiki.cc"))
        assertTrue(ThbWikiSiteConfig.isSiteOrMediaHost("static.thbwiki.cc"))
        assertTrue(ThbWikiSiteConfig.isSiteOrMediaHost("avatar.thbwiki.cc"))

        // Relative URL resolution targets active SITE_BASE
        assertEquals("https://$expectedHost/-/2gk", ThbWikiSiteConfig.resolveSiteUrl("/-/2gk"))
        assertEquals("https://upload.thbwiki.cc/a/ab/x.png", ThbWikiSiteConfig.resolveSiteUrl("//upload.thbwiki.cc/a/ab/x.png"))
        assertEquals(
            "https://$expectedHost/%E6%B8%B8%E6%88%8F%E6%94%BB%E7%95%A5/%E4%B8%9C%E6%96%B9%E7%81%B5%E5%BC%82%E4%BC%A0",
            ThbWikiSiteConfig.articleUrl("游戏攻略/东方灵异传")
        )
    }

    @Test
    fun linkRouterExtractsFromBothProductionAndTestDomains() {
        assertEquals(
            "博丽灵梦",
            ThbWikiLinkRouter.extractTitleFromUrl("https://test.thwiki.cc/%E5%8D%9A%E4%B8%BD%E7%81%B5%E6%A2%A6")
        )
        assertEquals(
            "东方绀珠传#角色",
            ThbWikiLinkRouter.extractTitleFromUrl("https://test.thwiki.cc/index.php?title=%E4%B8%9C%E6%96%B9%E7%BB%80%E7%8F%A0%E4%BC%A0#%E8%A7%92%E8%89%B2")
        )
        assertEquals(
            "博丽灵梦",
            ThbWikiLinkRouter.extractTitleFromSharedText("博丽灵梦 - THBWiki https://test.thwiki.cc/%E5%8D%9A%E4%B8%BD%E7%81%B5%E6%A2%A6")
        )
        assertEquals(
            "博丽灵梦",
            ThbWikiLinkRouter.extractTitleFromSharedText("现网分享 https://thwiki.cc/%E5%8D%9A%E4%B8%BD%E7%81%B5%E6%A2%A6")
        )
        assertNull(ThbWikiLinkRouter.extractTitleFromUrl("https://cd.thwiki.cc/?arrange=ELEMENTAS"))
    }

    @Test
    fun parsesMediaWiki147HeadingsFiguresAndStandaloneMwFileSpans() {
        // Real DOM patterns captured from https://test.thwiki.cc (MediaWiki 1.47.0)
        val html = """
            <div class="mw-content-ltr mw-parser-output" lang="zh" dir="ltr">
              <div class="mw-heading mw-heading2"><h2 id="角色信息"><span id=".E8.A7.92.E8.89.B2.E4.BF.A1.E6.81.AF"></span><span class="mw-headline">角色信息</span></h2></div>
              <figure class="mw-halign-right" typeof="mw:File/Thumb">
                <a href="/%E6%96%87%E4%BB%B6:%E4%B8%9C%E6%96%B9%E7%BB%80%E7%8F%A0%E4%BC%A0%E5%B0%81%E9%9D%A2.png" class="mw-file-description">
                  <img src="https://upload.thbwiki.cc/thumb/c/c8/cover.png/300px-cover.png" srcset="https://upload.thbwiki.cc/thumb/c/c8/cover.png/600px-cover.png 2x" width="300" height="296" class="mw-file-element" />
                </a>
                <figcaption>东方绀珠传封面</figcaption>
              </figure>
              <span typeof="mw:File">
                <a href="/%E6%96%87%E4%BB%B6:banner.png" class="mw-file-description">
                  <img src="https://upload.thbwiki.cc/1/12/banner.png" width="480" height="200" class="mw-file-element" alt="横幅图" />
                </a>
              </span>
              <p>站内链接：<a href="https://test.thwiki.cc/%E5%8D%9A%E4%B8%BD%E7%81%B5%E6%A2%A6">测试站灵梦</a>、<a href="https://thwiki.cc/%E9%9B%BE%E9%9B%A8%E9%AD%94%E7%90%86%E6%B2%99">旧站魔理沙</a>、<a class="external text" href="https://cd.thwiki.cc/?arrange=A-One">CD站</a>。<sup class="reference"><a href="#cite_note-1">1</a></sup></p>
              <ol class="references"><li id="cite_note-1"><span class="reference-text">无方括号脚注测试。</span></li></ol>
            </div>
        """.trimIndent()

        val apiSections = listOf(
            WikiSection(index = "1", level = 1, title = "角色信息", number = "1", anchor = "角色信息", htmlLevel = 2)
        )
        val parsed = WikiHtmlParser.parseSync(html, apiSections = apiSections)

        assertEquals(1, parsed.sections.size)
        assertEquals("角色信息", parsed.sections.first().section.title)
        val secBlocks = parsed.sections.first().blocks
        val figures = secBlocks.filterIsInstance<WikiBlock.ImageFigure>()
        assertEquals(2, figures.size)
        assertEquals("东方绀珠传封面", figures[0].image.caption)
        assertEquals(300, figures[0].image.widthPx)
        assertEquals("https://upload.thbwiki.cc/thumb/c/c8/cover.png/600px-cover.png", figures[0].image.thumbnailUrl)
        assertEquals("https://upload.thbwiki.cc/c/c8/cover.png", figures[0].image.fullUrl)
        assertEquals("横幅图", figures[1].image.caption)

        val p = secBlocks.filterIsInstance<WikiBlock.Paragraph>().first()
        val links = p.spans.filterIsInstance<WikiInlineSpan.Link>()
        assertEquals(3, links.size)
        assertFalse(links[0].isExternal)
        assertEquals("博丽灵梦", links[0].targetPage)
        assertFalse(links[1].isExternal)
        assertEquals("雾雨魔理沙", links[1].targetPage)
        assertTrue(links[2].isExternal)
        assertEquals("https://cd.thwiki.cc/?arrange=A-One", links[2].externalUrl)

        val fnRef = p.spans.filterIsInstance<WikiInlineSpan.FootnoteRef>().single()
        assertEquals("1", fnRef.label)
        assertEquals("cite_note-1", fnRef.footnoteId)
        assertEquals("无方括号脚注测试。", parsed.footnotes["cite_note-1"]?.text)
    }

    @Test
    fun parsesTabberNeue41DomWithHeaderTabLabels() {
        // Real TabberNeue 4.1.0 DOM captured from https://test.thwiki.cc/八云紫
        val html = """
            <div class="mw-content-ltr mw-parser-output" lang="zh" dir="ltr">
              <div class="tabber tabber--init">
                <header class="tabber__header">
                  <button class="tabber__header__prev" tabindex="-1" type="button" aria-hidden="true"></button>
                  <nav class="tabber__tabs" role="tablist">
                    <a class="tabber__tab" role="tab" id="tabber-中文-label" href="#tabber-中文" aria-controls="tabber-中文">中文</a>
                    <a class="tabber__tab" role="tab" id="tabber-日文-label" href="#tabber-日文" aria-controls="tabber-日文">日文</a>
                  </nav>
                  <button class="tabber__header__next" tabindex="-1" type="button" aria-hidden="true"></button>
                </header>
                <div class="tabber__section">
                  <div class="tabber__panel" role="tabpanel" tabindex="0" id="tabber-中文" aria-labelledby="tabber-中文-label">
                    <p>幻想的结界组中文介绍</p>
                  </div>
                  <div class="tabber__panel" role="tabpanel" tabindex="0" id="tabber-日文" aria-labelledby="tabber-日文-label">
                    <p>幻想の結界組</p>
                  </div>
                </div>
              </div>
            </div>
        """.trimIndent()

        val parsed = WikiHtmlParser.parseSync(html)
        val tabber = parsed.blocks.filterIsInstance<WikiBlock.Tabber>().single()
        assertEquals(2, tabber.tabs.size)
        assertEquals("中文", tabber.tabs[0].title)
        assertEquals("日文", tabber.tabs[1].title)
    }

    @Test
    fun homePortalParserHandlesMw147WrappedHeadings() {
        val html = """
            <div class="mw-parser-output">
              <div class="mw-heading mw-heading2"><h2 id="近期热点"><span class="mw-headline">近期热点</span></h2></div>
              <div><ul><li><a href="/东方锦上京">东方锦上京发售</a></li></ul></div>
              <div class="mw-heading mw-heading2"><h2 id="最近更新官方词条"><span class="mw-headline">最近更新官方词条</span></h2></div>
              <div><ul><li>[更新] <a href="/博丽灵梦">博丽灵梦</a> 补充最新设定</li></ul></div>
            </div>
        """.trimIndent()

        val portal = WikiHtmlParser.parseHomePortalSync(html)
        assertEquals(1, portal.hotNews.size)
        assertEquals("东方锦上京", portal.hotNews.first().targetPage)
        assertEquals(1, portal.officialUpdates.size)
        assertEquals("博丽灵梦", portal.officialUpdates.first().targetPage)
    }

    @Test
    fun networkErrorFormatterReportsActiveHostAndMediaWikiApiErrorsClearly() {
        val host = ThbWikiSiteConfig.PRIMARY_HOST
        val dnsErr = NetworkErrorFormatter.format(UnknownHostException(host), "词条")
        assertTrue(dnsErr.reason.contains(host))

        val srfErr = NetworkErrorFormatter.format(
            MediaWikiApiException("internal_api_error_Error", "Call to undefined method makeConfigSetScript()"),
            "词条「竹取飞翔」"
        )
        assertEquals("服务端扩展渲染异常", srfErr.title)
        assertTrue(srfErr.reason.contains(host))
    }
}
