package cc.thbwiki.reader.data.model

import cc.thbwiki.reader.data.network.ThbWikiApiClient
import cc.thbwiki.reader.data.parser.WikiHtmlParser
import cc.thbwiki.reader.ui.navigation.InArticleNavigationAction
import cc.thbwiki.reader.ui.navigation.ThbWikiLinkRouter
import cc.thbwiki.reader.ui.navigation.ThbWikiLinkTarget
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.InetAddress
import java.net.ServerSocket
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit

class WikiQueryParamsAndNavigationTest {

    @Test
    fun wikiTargetRefParsesCustomQueryParamsStripsControlParamsAndPreservesQuestionMarkTitles() {
        // 1. Standard `#urlget` target with custom params + fragment
        val gameRef = WikiTargetRef.parse("沙盒/网页游戏?start=1&x=2&y=3#board")
        assertEquals("沙盒/网页游戏", gameRef.pageTitle)
        assertEquals("board", gameRef.fragment)
        assertEquals(mapOf("start" to "1", "x" to "2", "y" to "3"), gameRef.queryParams)
        assertTrue(gameRef.hasQueryParams)
        assertFalse(gameRef.isSamePageAnchor)
        assertEquals("沙盒/网页游戏?start=1&x=2&y=3#board", gameRef.toRouteTarget())

        // 2. MediaWiki index.php target strips all MediaWiki page-control parameters
        val indexRef = WikiTargetRef.parse(
            "index.php?title=%E5%B1%95%E4%BC%9A%E5%90%8C%E4%BA%BA%E5%BF%97%E5%88%97%E8%A1%A8" +
                "&e=%E4%BE%8B%E5%A4%A7%E7%A5%AD21&action=view&oldid=999&diff=prev&veaction=edit" +
                "&redlink=1&printable=yes&useskin=citizen&uselang=zh-hans&section=1&direction=next" +
                "&curid=42&variant=zh-cn&mobileaction=toggle_view_mobile#list"
        )
        assertEquals("展会同人志列表", indexRef.pageTitle)
        assertEquals("list", indexRef.fragment)
        assertEquals(mapOf("e" to "例大祭21"), indexRef.queryParams)

        // 3. Relative same-page query link
        val relQuery = WikiTargetRef.parse("?start=1&x=4")
        assertEquals("", relQuery.pageTitle)
        assertTrue(relQuery.isSamePageQuery)
        assertFalse(relQuery.isSamePageAnchor)
        assertEquals(mapOf("start" to "1", "x" to "4"), relQuery.queryParams)

        // 4. Literal titles containing `?` must NOT be misparsed as query strings
        val trailingQ = WikiTargetRef.parse("Who Done It?")
        assertEquals("Who Done It?", trailingQ.pageTitle)
        assertTrue(trailingQ.queryParams.isEmpty())

        val midQ = WikiTargetRef.parse("What? Really?#note")
        assertEquals("What? Really?", midQ.pageTitle)
        assertEquals("note", midQ.fragment)
        assertTrue(midQ.queryParams.isEmpty())

        // 5. Title containing literal `?` combined with custom query params round-trips losslessly
        val combined = WikiTargetRef(
            pageTitle = "Who Done It?",
            fragment = "sec",
            queryParams = mapOf("mode" to "hard")
        )
        val roundTripped = WikiTargetRef.parse(combined.toRouteTarget())
        assertEquals("Who Done It?", roundTripped.pageTitle)
        assertEquals("sec", roundTripped.fragment)
        assertEquals(mapOf("mode" to "hard"), roundTripped.queryParams)
    }

    @Test
    fun linkRouterAndHtmlParserExtractCustomQueryParamsAndStripControlParams() {
        // ThbWikiLinkRouter: path-style with custom params + control params
        val pathResolved = ThbWikiLinkRouter.resolveUrl(
            "https://thwiki.cc/%E6%8D%8F%E4%BB%96%E5%88%97%E8%A1%A8?tag=%E9%BB%91%E5%B9%95&useskin=citizen&printable=yes#top"
        ) as ThbWikiLinkTarget.Article
        assertEquals(mapOf("tag" to "黑幕"), pathResolved.queryParams)
        val parsedPath = WikiTargetRef.parse(pathResolved.title)
        assertEquals("捏他列表", parsedPath.pageTitle)
        assertEquals("top", parsedPath.fragment)
        assertEquals(mapOf("tag" to "黑幕"), parsedPath.queryParams)

        // ThbWikiLinkRouter: index.php?title=... with custom params
        val indexRef = ThbWikiLinkRouter.resolveArticleTargetRef(
            "https://test.thwiki.cc/index.php?title=%E9%9F%B3%E4%B9%90%E5%90%8D%E6%A8%A1%E6%9D%BF%E7%9B%AE%E5%BD%95&type=%E5%8E%9F%E6%9B%B2&oldid=12"
        )
        assertNotNull(indexRef)
        assertEquals("音乐名模板目录", indexRef!!.pageTitle)
        assertEquals(mapOf("type" to "原曲"), indexRef.queryParams)

        // WikiHtmlParser: extracts custom params from fullurl, root-relative, and `?k=v` links while
        // keeping redlinks parameterless
        val html = """
            <div class="mw-parser-output">
              <p>
                <a class="external text" href="https://thwiki.cc/index.php?title=%E6%B2%99%E7%9B%92/%E7%BD%91%E9%A1%B5%E6%B8%B8%E6%88%8F&amp;start=1&amp;x=2&amp;useskin=vector">向右走</a>
                <a href="/%E5%B1%95%E4%BC%9A%E5%90%8C%E4%BA%BA%E5%BF%97%E5%88%97%E8%A1%A8?e=C100&amp;printable=yes">C100列表</a>
                <a href="?start=1&amp;x=3#board">同页移动</a>
                <a class="new" href="/index.php?title=%E4%B8%8D%E5%AD%98%E5%9C%A8%E9%A1%B5&amp;action=edit&amp;redlink=1">红链</a>
              </p>
            </div>
        """.trimIndent()
        val parsed = WikiHtmlParser.parseSync(html)
        val links = parsed.blocks.filterIsInstance<WikiBlock.Paragraph>().single().spans
            .filterIsInstance<WikiInlineSpan.Link>()
        assertEquals(4, links.size)

        val moveRef = WikiTargetRef.parse(links[0].targetPage)
        assertFalse(links[0].isExternal)
        assertEquals("沙盒/网页游戏", moveRef.pageTitle)
        assertEquals(mapOf("start" to "1", "x" to "2"), moveRef.queryParams)

        val eventRef = WikiTargetRef.parse(links[1].targetPage)
        assertEquals("展会同人志列表", eventRef.pageTitle)
        assertEquals(mapOf("e" to "C100"), eventRef.queryParams)

        val samePageRef = WikiTargetRef.parse(links[2].targetPage)
        assertTrue(samePageRef.isSamePageQuery)
        assertEquals(mapOf("start" to "1", "x" to "3"), samePageRef.queryParams)
        assertEquals("board", samePageRef.fragment)

        assertTrue(links[3].isRedLink)
        assertEquals("不存在页", links[3].targetPage)
    }

    @Test
    fun apiParseSecurityFilterBlocksReservedParamsAndEnforcesLimits() {
        val adversarial = linkedMapOf(
            // Reserved MediaWiki API params (including mixed-case tampering attempts)
            "action" to "edit",
            "ACTION" to "delete",
            "format" to "xml",
            "formatversion" to "1",
            "page" to "其他页面",
            "pageid" to "123",
            "oldid" to "456",
            "prop" to "wikitext",
            "text" to "{{evil}}",
            "title" to "伪造标题",
            "uselang" to "en",
            "origin" to "*",
            "maxlag" to "99",
            "redirects" to "0",
            "disablelimitreport" to "0",
            "disableeditsection" to "0",
            "mobileformat" to "1",
            "errorformat" to "raw",
            "errorsuselocal" to "1",
            "errorlang" to "qqx",
            "utf8" to "0",
            "assert" to "anon",
            "token" to "stolen",
            // Malformed keys / values
            "bad key" to "1",
            "k\r\n" to "1",
            "evilval" to "a\nb",
            "x".repeat(WikiQueryParams.MAX_KEY_LENGTH + 5) to "1",
            "toolongval" to "v".repeat(WikiQueryParams.MAX_VALUE_LENGTH + 5),
            // Legitimate `#urlget` custom parameters
            "e" to "C100",
            "start" to "1",
            "x" to "5"
        )

        val sanitized = WikiQueryParams.sanitizeApiParseExtraParams(adversarial)
        assertEquals(mapOf("e" to "C100", "start" to "1", "x" to "5"), sanitized)

        // Merged into buildFullPageParseParams: base API params remain untouched
        val parseParams = ThbWikiApiClient.buildFullPageParseParams("沙盒/网页游戏", adversarial)
        assertEquals("parse", parseParams["action"])
        assertEquals("沙盒/网页游戏", parseParams["page"])
        assertEquals("text|sections|displaytitle|categories|revid", parseParams["prop"])
        assertEquals("1", parseParams["redirects"])
        assertEquals("C100", parseParams["e"])
        assertEquals("1", parseParams["start"])
        assertEquals("5", parseParams["x"])
        assertFalse(parseParams.containsKey("token"))
        assertFalse(parseParams.containsKey("assert"))
        assertFalse(parseParams.containsKey("text"))

        // Parameter count cap is strictly enforced
        val flooded = (1..50).associate { "p$it" to "v$it" }
        val capped = WikiQueryParams.sanitizeApiParseExtraParams(flooded)
        assertEquals(WikiQueryParams.MAX_PARAM_COUNT, capped.size)
    }

    @Test
    fun inArticleNavigationReplacesSamePageQueryChangesInPlaceWithoutStackPush() {
        // 1. Pure same-page anchor scrolls without reload
        val anchorAction = ThbWikiLinkRouter.resolveInArticleNavigation(
            currentCleanTitle = "沙盒/网页游戏",
            currentResolvedTitle = "沙盒/网页游戏",
            currentQueryParams = mapOf("start" to "1", "x" to "1"),
            rawTarget = "#游戏玩法"
        )
        assertEquals(InArticleNavigationAction.ScrollToAnchor("游戏玩法"), anchorAction)

        // 2. Same page + SAME query + anchor scrolls in place
        val sameQueryAnchor = ThbWikiLinkRouter.resolveInArticleNavigation(
            currentCleanTitle = "沙盒/网页游戏",
            currentResolvedTitle = "沙盒/网页游戏",
            currentQueryParams = mapOf("start" to "1", "x" to "1"),
            rawTarget = "沙盒/网页游戏?x=1&start=1#游戏玩法"
        )
        assertEquals(InArticleNavigationAction.ScrollToAnchor("游戏玩法"), sameQueryAnchor)

        // 3. Same page + CHANGED query (+ anchor) MUST replace in-place (never push or anchor-only)
        val changedQuery = ThbWikiLinkRouter.resolveInArticleNavigation(
            currentCleanTitle = "沙盒/网页游戏",
            currentResolvedTitle = "沙盒/网页游戏",
            currentQueryParams = mapOf("start" to "1", "x" to "1"),
            rawTarget = "沙盒/网页游戏?start=1&x=2#board"
        )
        assertTrue(changedQuery is InArticleNavigationAction.ReplaceInPlace)
        val replaceTarget = (changedQuery as InArticleNavigationAction.ReplaceInPlace).targetRef
        assertEquals("沙盒/网页游戏", replaceTarget.pageTitle)
        assertEquals("board", replaceTarget.fragment)
        assertEquals(mapOf("start" to "1", "x" to "2"), replaceTarget.queryParams)

        // 4. Relative `?k=v` query link resolves against current resolved title & replaces in-place
        val relativeQuery = ThbWikiLinkRouter.resolveInArticleNavigation(
            currentCleanTitle = "同人志列表",
            currentResolvedTitle = "展会同人志列表",
            currentQueryParams = emptyMap(),
            rawTarget = "?e=C100"
        )
        assertTrue(relativeQuery is InArticleNavigationAction.ReplaceInPlace)
        assertEquals(
            "展会同人志列表?e=C100",
            (relativeQuery as InArticleNavigationAction.ReplaceInPlace).routeTarget
        )

        // 5. Redirected page clicking canonical title with different query replaces in-place
        val redirectedSamePage = ThbWikiLinkRouter.resolveInArticleNavigation(
            currentCleanTitle = "同人志列表",
            currentResolvedTitle = "展会同人志列表",
            currentQueryParams = mapOf("e" to "C100"),
            rawTarget = "展会同人志列表"
        )
        assertTrue(redirectedSamePage is InArticleNavigationAction.ReplaceInPlace)
        assertTrue((redirectedSamePage as InArticleNavigationAction.ReplaceInPlace).targetRef.queryParams.isEmpty())

        // 6. Different page opens as a normal article navigation
        val otherPage = ThbWikiLinkRouter.resolveInArticleNavigation(
            currentCleanTitle = "展会同人志列表",
            currentResolvedTitle = "展会同人志列表",
            currentQueryParams = mapOf("e" to "C100"),
            rawTarget = "博丽灵梦"
        )
        assertTrue(otherPage is InArticleNavigationAction.OpenArticle)
        assertEquals("博丽灵梦", (otherPage as InArticleNavigationAction.OpenArticle).routeTarget)

        // 7. Bare user page routes to UserProfile
        val userPage = ThbWikiLinkRouter.resolveInArticleNavigation(
            currentCleanTitle = "展会同人志列表",
            currentResolvedTitle = "展会同人志列表",
            currentQueryParams = emptyMap(),
            rawTarget = "用户:博丽灵梦"
        )
        assertEquals(InArticleNavigationAction.OpenUserProfile("博丽灵梦"), userPage)
    }

    @Test
    fun fetchFullPageParseSendsSanitizedExtraQueryParamsAndBypassesHttpCache() = runTest {
        val capturedRequests = CopyOnWriteArrayList<Pair<String, Map<String, String>>>()
        val serverSocket = ServerSocket(0, 16, InetAddress.getByName("127.0.0.1"))
        val worker = Thread {
            try {
                while (!serverSocket.isClosed) {
                    val socket = try {
                        serverSocket.accept()
                    } catch (_: Throwable) {
                        break
                    }
                    socket.use { s ->
                        val reader = BufferedReader(InputStreamReader(s.getInputStream(), StandardCharsets.UTF_8))
                        val requestLine = reader.readLine().orEmpty()
                        val targetPath = requestLine.split(' ').getOrNull(1).orEmpty()
                        val headers = LinkedHashMap<String, String>()
                        while (true) {
                            val line = reader.readLine() ?: break
                            if (line.isEmpty()) break
                            val idx = line.indexOf(':')
                            if (idx > 0) {
                                headers[line.substring(0, idx).trim().lowercase()] = line.substring(idx + 1).trim()
                            }
                        }
                        capturedRequests += targetPath to headers
                        val body = """{"parse":{"title":"沙盒/网页游戏","pageid":777,"revid":9001,"displaytitle":"沙盒/网页游戏","text":"<div class=\"mw-parser-output\"><p>位置(2,3)</p></div>","sections":[],"categories":[]}}"""
                        val bodyBytes = body.toByteArray(StandardCharsets.UTF_8)
                        val resp = "HTTP/1.1 200 OK\r\nContent-Type: application/json; charset=utf-8\r\nContent-Length: ${bodyBytes.size}\r\nConnection: close\r\n\r\n"
                        s.getOutputStream().write(resp.toByteArray(StandardCharsets.UTF_8))
                        s.getOutputStream().write(bodyBytes)
                        s.getOutputStream().flush()
                    }
                }
            } catch (_: Throwable) {
                // Socket closed
            }
        }.apply {
            isDaemon = true
            start()
        }

        try {
            val client = OkHttpClient.Builder()
                .connectTimeout(3, TimeUnit.SECONDS)
                .readTimeout(3, TimeUnit.SECONDS)
                .build()
            val api = ThbWikiApiClient(
                okHttpClient = client,
                apiBaseUrlProvider = { "http://127.0.0.1:${serverSocket.localPort}/api.php" }
            )

            val parsed = api.fetchFullPageParse(
                title = "沙盒/网页游戏",
                extraQueryParams = mapOf(
                    "start" to "1",
                    "x" to "2",
                    "action" to "evil",
                    "token" to "bad"
                )
            )
            assertEquals(777, parsed.pageId)
            assertTrue(parsed.html.contains("位置(2,3)"))

            val (path, headers) = capturedRequests.single()
            val queryPart = path.substringAfter('?', "")
            val decodedPairs = queryPart.split('&').associate { pair ->
                val k = URLDecoder.decode(pair.substringBefore('='), "UTF-8")
                val v = URLDecoder.decode(pair.substringAfter('=', ""), "UTF-8")
                k to v
            }
            assertEquals("parse", decodedPairs["action"])
            assertEquals("沙盒/网页游戏", decodedPairs["page"])
            assertEquals("1", decodedPairs["start"])
            assertEquals("2", decodedPairs["x"])
            assertFalse(decodedPairs.containsKey("token"))
            assertTrue(
                "Dynamic #urlget parse must bypass OkHttp disk cache",
                headers["cache-control"].orEmpty().contains("no-cache", ignoreCase = true)
            )
        } finally {
            runCatching { serverSocket.close() }
            worker.join(500)
        }
    }
}
