package cc.thbwiki.reader.data.model

import cc.thbwiki.reader.data.network.ThbWikiApiClient
import cc.thbwiki.reader.data.network.UserProfileExtraApi
import cc.thbwiki.reader.data.parser.WikiHtmlParser
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class RecentChangesHistoryAndTalkTest {

    private val apiClient = ThbWikiApiClient(OkHttpClient())
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    @Test
    fun bidirectionalNamespaceTalkPairsCoverAllCoreThbWikiNamespaces() {
        val pairs = listOf(
            "博丽灵梦" to "讨论:博丽灵梦",
            "分类:官方角色" to "分类讨论:官方角色",
            "模板:东方红魔乡" to "模板讨论:东方红魔乡",
            "帮助:编辑入门" to "帮助讨论:编辑入门",
            "用户:囧仙" to "用户讨论:囧仙",
            "THBWiki:沙盒" to "THBWiki讨论:沙盒",
            "文件:Th06cover.jpg" to "文件讨论:Th06cover.jpg",
            "歌词:坏苹果" to "歌词讨论:坏苹果",
            "附带文档:东方红魔乡" to "附带文档讨论:东方红魔乡",
            "游戏对话:东方红魔乡" to "游戏对话讨论:东方红魔乡",
            "模块:Navbox" to "模块讨论:Navbox",
            "用户Wiki:囧仙" to "用户Wiki讨论:囧仙"
        )
        for ((subject, talk) in pairs) {
            val fromSubject = WikiNamespaceMapper.resolvePair(subject)
            assertNotNull("Expected talk pair for $subject", fromSubject)
            assertEquals(subject, fromSubject!!.subjectTitle)
            assertEquals(talk, fromSubject.talkTitle)
            assertFalse("Subject $subject must not be marked talk", fromSubject.isCurrentlyTalk)
            assertEquals(talk, fromSubject.peerTitle)

            val fromTalk = WikiNamespaceMapper.resolvePair(talk)
            assertNotNull("Expected subject pair for $talk", fromTalk)
            assertEquals(subject, fromTalk!!.subjectTitle)
            assertEquals(talk, fromTalk.talkTitle)
            assertTrue("Talk $talk must be marked talk", fromTalk.isCurrentlyTalk)
            assertEquals(subject, fromTalk.peerTitle)
        }
    }

    @Test
    fun normalizesEnglishAliasesAndDistinguishesFlowVsWikitextTalkNamespaces() {
        val fromEnTalk = WikiNamespaceMapper.resolvePair("Category talk:官方角色")
        assertNotNull(fromEnTalk)
        assertEquals("分类:官方角色", fromEnTalk!!.subjectTitle)
        assertEquals("分类讨论:官方角色", fromEnTalk.talkTitle)
        assertTrue(fromEnTalk.isCurrentlyTalk)
        assertTrue("NS 15 should default to Flow board", fromEnTalk.isFlowDefaultTalk)

        val fromProject = WikiNamespaceMapper.resolvePair("Project:方针")
        assertNotNull(fromProject)
        assertEquals("THBWiki:方针", fromProject!!.subjectTitle)
        assertEquals("THBWiki讨论:方针", fromProject.talkTitle)
        assertTrue(fromProject.isFlowDefaultTalk)

        val userWikiTalk = WikiNamespaceMapper.resolvePair("用户Wiki讨论:测试")
        assertNotNull(userWikiTalk)
        assertEquals("用户Wiki:测试", userWikiTalk!!.subjectTitle)
        assertFalse("NS 201 uses Wikitext by default on THBWiki", userWikiTalk.isFlowDefaultTalk)

        assertTrue(WikiNamespaceMapper.isSiteDiscussionBoard("讨论:讨论板"))
        assertTrue(WikiNamespaceMapper.isSiteDiscussionBoard("Talk:讨论板"))
        assertFalse(WikiNamespaceMapper.isSiteDiscussionBoard("讨论:博丽灵梦"))

        assertNull(WikiNamespaceMapper.resolvePair("特殊:最近更改"))
        assertNull(WikiNamespaceMapper.resolvePair("Special:RecentChanges"))
        assertNull(WikiNamespaceMapper.resolvePair("Topic:xyz123"))
    }

    @Test
    fun formatsUtcTimestampsInStrictEast8ShanghaiTime() {
        // 2026-04-12T16:30:00Z is 2026-04-13 00:30 in UTC+8 (crosses calendar midnight)
        val crossMidnightUtc = "2026-04-12T16:30:00Z"
        assertEquals("2026-04-13 00:30", WikiRevisionFormatters.formatCstFullDateTime(crossMidnightUtc))

        // 15 minutes later (2026-04-13 00:45 CST)
        val nowPlus15m = Instant.parse("2026-04-12T16:45:00Z").toEpochMilli()
        assertEquals(
            "15 分钟前 · 00:30",
            WikiRevisionFormatters.formatCstTime(crossMidnightUtc, nowMillis = nowPlus15m)
        )

        // Same CST calendar day (2026-04-13 10:00 CST)
        val sameDayLater = Instant.parse("2026-04-13T02:00:00Z").toEpochMilli()
        assertEquals(
            "今天 00:30",
            WikiRevisionFormatters.formatCstTime(crossMidnightUtc, nowMillis = sameDayLater)
        )

        // Previous CST calendar day (now is 2026-04-14 01:00 CST)
        val nextDayCst = Instant.parse("2026-04-13T17:00:00Z").toEpochMilli()
        assertEquals(
            "昨天 00:30",
            WikiRevisionFormatters.formatCstTime(crossMidnightUtc, nowMillis = nextDayCst)
        )

        assertEquals("移动端", WikiRevisionFormatters.localizeTag("mobile edit"))
        assertEquals("撤销", WikiRevisionFormatters.localizeTag("mw-undo"))
        assertEquals(
            "→ 角色能力：补充官方设定",
            WikiRevisionFormatters.extractPlainSummary("<span class=\"autocomment\">→ 角色能力：</span>补充官方设定")
        )
    }

    @Test
    fun parsesRecentChangesFormatVersion2JsonWithFlagsTagsAndContinue() {
        val payload = """
            {
              "continue": {
                "rccontinue": "20260413001200|987654",
                "continue": "-||"
              },
              "query": {
                "recentchanges": [
                  {
                    "type": "edit",
                    "ns": 0,
                    "title": "博丽灵梦",
                    "pageid": 1001,
                    "revid": 984763,
                    "old_revid": 984700,
                    "rcid": 555001,
                    "user": "测试编者",
                    "userid": 42,
                    "timestamp": "2026-04-13T00:15:00Z",
                    "oldlen": 12000,
                    "newlen": 12345,
                    "minor": true,
                    "comment": "/* 人物设定 */ 补充参考来源",
                    "parsedcomment": "<span class=\"autocomment\">人物设定</span> 补充参考来源",
                    "tags": ["wikieditor", "mobile edit"]
                  },
                  {
                    "type": "new",
                    "ns": 14,
                    "title": "分类:新建测试",
                    "pageid": 1002,
                    "revid": 984764,
                    "old_revid": 0,
                    "rcid": 555002,
                    "user": "BotUser",
                    "userid": 99,
                    "timestamp": "2026-04-13T00:10:00Z",
                    "oldlen": 0,
                    "newlen": 256,
                    "new": true,
                    "bot": true,
                    "comment": "创建分类",
                    "tags": []
                  }
                ]
              }
            }
        """.trimIndent()

        val page = apiClient.parseRecentChangesPageJson(json.parseToJsonElement(payload).jsonObject)
        assertEquals("20260413001200|987654", page.nextContinue)
        assertEquals(2, page.items.size)

        val first = page.items[0]
        assertEquals("博丽灵梦", first.title)
        assertEquals(984763L, first.revId)
        assertEquals(984700L, first.oldRevId)
        assertEquals(345, first.diffBytes)
        assertTrue(first.isMinor)
        assertFalse(first.isNew)
        assertFalse(first.isBot)
        assertEquals(listOf("wikieditor", "mobile edit"), first.tags)

        val second = page.items[1]
        assertEquals(14, second.namespace)
        assertEquals(256, second.diffBytes)
        assertTrue(second.isNew)
        assertTrue(second.isBot)
    }

    @Test
    fun parsesPageRevisionsAndComputesByteDeltasAcrossHistory() {
        val payload = """
            {
              "continue": {
                "rvcontinue": "20260410080000|900000",
                "continue": "||"
              },
              "query": {
                "pages": [
                  {
                    "pageid": 1001,
                    "ns": 0,
                    "title": "雾雨魔理沙",
                    "revisions": [
                      {
                        "revid": 985000,
                        "parentid": 984900,
                        "user": "编者A",
                        "userid": 10,
                        "timestamp": "2026-04-13T01:00:00Z",
                        "size": 5200,
                        "minor": true,
                        "comment": "修正错别字",
                        "tags": ["wikieditor"]
                      },
                      {
                        "revid": 984900,
                        "parentid": 984800,
                        "user": "编者B",
                        "userid": 11,
                        "timestamp": "2026-04-12T12:00:00Z",
                        "size": 5250,
                        "comment": "整理排版"
                      },
                      {
                        "revid": 984800,
                        "parentid": 0,
                        "user": "创建者",
                        "userid": 12,
                        "timestamp": "2026-04-11T08:00:00Z",
                        "size": 1000,
                        "comment": "创建词条"
                      }
                    ]
                  }
                ]
              }
            }
        """.trimIndent()

        val page = apiClient.parsePageRevisionsPageJson(
            root = json.parseToJsonElement(payload).jsonObject,
            fallbackTitle = "雾雨魔理沙"
        )
        assertEquals("雾雨魔理沙", page.canonicalTitle)
        assertEquals("20260410080000|900000", page.nextContinue)
        assertEquals(3, page.items.size)

        assertEquals(-50, page.items[0].sizeDiff)
        assertEquals(4250, page.items[1].sizeDiff)
        assertEquals(1000, page.items[2].sizeDiff)
        assertTrue(page.items[2].isNewPage)
    }

    @Test
    fun parsesEmptyFlowBoardIntoEmptyFlowDiscussionBlock() = runBlocking {
        val emptyFlowHtml = """
            <div class="mw-parser-output">
              <div class="flow-component flow-board-page" data-flow-component="board">
                <div class="flow-board-header">
                  <div class="flow-board-header-content">欢迎来到讨论页</div>
                </div>
                <div class="flow-board">
                  <div class="flow-topics"></div>
                </div>
              </div>
            </div>
        """.trimIndent()

        val parsed = WikiHtmlParser.parse(emptyFlowHtml)
        val flowBlock = parsed.blocks.filterIsInstance<WikiBlock.FlowDiscussion>().firstOrNull()
        assertNotNull("Empty Flow board should emit a WikiBlock.FlowDiscussion instead of null", flowBlock)
        assertFalse(flowBlock!!.isSingleTopic)
        assertTrue(flowBlock.topics.isEmpty())
    }

    @Test
    fun wikitextFallbackDiffBuildsReadableChangedHunks() {
        val diff = UserProfileExtraApi.buildDiffDataFromWikitext(
            title = "博丽灵梦",
            oldRevId = 100L,
            newRevId = 101L,
            user = "编者A",
            timestampIso = "2026-04-13T01:00:00Z",
            comment = "更新介绍",
            fromSize = 40,
            toSize = 46,
            sizeDiff = 6,
            oldText = "第一行\n旧的内容\n第三行",
            newText = "第一行\n新的内容！\n第三行"
        )

        assertEquals(100L, diff.parentId)
        assertEquals(101L, diff.revId)
        assertFalse(diff.isEmptyDiff)
        assertTrue(diff.hunks.isNotEmpty())
        assertEquals(1, diff.addedLineCount)
        assertEquals(1, diff.deletedLineCount)
        val allLines = diff.hunks.flatMap { it.lines }
        assertTrue(allLines.any { it.kind == RevisionDiffLineKind.DELETED })
        assertTrue(allLines.any { it.kind == RevisionDiffLineKind.ADDED })
        assertTrue(allLines.any { it.kind == RevisionDiffLineKind.CONTEXT })
    }
}
