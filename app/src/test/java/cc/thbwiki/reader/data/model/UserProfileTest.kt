package cc.thbwiki.reader.data.model

import cc.thbwiki.reader.data.network.ThbWikiApiClient
import cc.thbwiki.reader.ui.navigation.UserProfileRoute
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneOffset

class UserProfileTest {

    private val apiClient = ThbWikiApiClient(OkHttpClient())
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    @Test
    fun routeUsernameEncodingRoundTripsChineseSpacesAndSpecialSymbols() {
        val samples = listOf(
            "囧仙",
            "博丽 灵梦",
            "User/With?Query#Hash%Pct+Plus&Eq=1",
            "雾雨魔理沙 (Test)",
            "114.114.114.114",
            "2001:db8::1",
            "A+B C"
        )
        for (raw in samples) {
            val encoded = WikiUserIdentity.encodeRouteUsername(raw)
            assertFalse("Encoded route must not contain raw slash for $raw", encoded.contains('/'))
            assertFalse("Encoded route must not contain raw question mark for $raw", encoded.contains('?'))
            assertFalse("Encoded route must not contain raw hash for $raw", encoded.contains('#'))
            assertEquals("Roundtrip mismatch for $raw", raw, WikiUserIdentity.decodeRouteUsername(encoded))

            val route = UserProfileRoute.create(raw, userId = 42)
            assertEquals(WikiUserIdentity.normalizeUsername(raw), route.decodedUsername())
            assertEquals(42, route.userId)
        }
    }

    @Test
    fun classifiesRegisteredIpAndAnonymousUsersAccurately() {
        assertTrue(WikiUserIdentity.isIpv4("127.0.0.1"))
        assertTrue(WikiUserIdentity.isIpv4("192.168.0.255"))
        assertFalse(WikiUserIdentity.isIpv4("999.1.1.1"))
        assertFalse(WikiUserIdentity.isIpv4("1.2.3"))

        assertTrue(WikiUserIdentity.isIpv6("2001:db8::1"))
        assertTrue(WikiUserIdentity.isIpv6("::1"))
        assertTrue(WikiUserIdentity.isIpv6("2001:0db8:85a3:0000:0000:8a2e:0370:7334"))
        assertFalse(WikiUserIdentity.isIpv6("not:an:ipv6:zz"))

        assertEquals(WikiUserAccountKind.REGISTERED, WikiUserIdentity.classifyInitial("囧仙", 19))
        assertEquals(WikiUserAccountKind.IP_ADDRESS, WikiUserIdentity.classifyInitial("114.114.114.114", 0))
        assertEquals(WikiUserAccountKind.IP_ADDRESS, WikiUserIdentity.classifyInitial("2001:db8::1", 0))
        assertEquals(WikiUserAccountKind.ANONYMOUS_GUEST, WikiUserIdentity.classifyInitial("匿名访客", 0))
        assertEquals(WikiUserAccountKind.ANONYMOUS_GUEST, WikiUserIdentity.classifyInitial("114.114.*.*", 0))
        assertEquals(WikiUserAccountKind.ANONYMOUS_GUEST, WikiUserIdentity.classifyInitial("", 0))
    }

    @Test
    fun extractsDirectUserPageTargetExcludingSubpagesAndTalkPages() {
        assertEquals("囧仙", WikiUserIdentity.extractDirectUserPageName("用户:囧仙"))
        assertEquals("Hakurei Reimu", WikiUserIdentity.extractDirectUserPageName("User:Hakurei_Reimu#bio"))
        assertNull(WikiUserIdentity.extractDirectUserPageName("用户:囧仙/沙盒"))
        assertNull(WikiUserIdentity.extractDirectUserPageName("用户讨论:囧仙"))
        assertNull(WikiUserIdentity.extractDirectUserPageName("博丽灵梦"))
    }

    @Test
    fun resolvesAuthenticThbWikiUserGroupBadgesWithPriority() {
        val staffBadges = WikiUserGroupCatalog.resolveBadges(
            rawGroups = listOf("*", "user", "autoconfirmed", "textop", "sysop", "bureaucrat"),
            accountKind = WikiUserAccountKind.REGISTERED
        )
        assertEquals(listOf("权限姬", "管理姬", "词条管理姬"), staffBadges.map { it.label })
        assertEquals(UserGroupTier.ADMIN, staffBadges[0].tier)
        assertEquals(UserGroupTier.EDITOR, staffBadges[2].tier)

        val defaultBadges = WikiUserGroupCatalog.resolveBadges(
            rawGroups = listOf("*", "user"),
            accountKind = WikiUserAccountKind.REGISTERED
        )
        assertEquals(listOf("注册用户"), defaultBadges.map { it.label })

        val ipBadges = WikiUserGroupCatalog.resolveBadges(emptyList(), WikiUserAccountKind.IP_ADDRESS)
        assertEquals(listOf("IP 访客"), ipBadges.map { it.label })
    }

    @Test
    fun parsesMediaWikiUsersJsonForRegisteredIpAndMissingAccounts() {
        val regJson = json.parseToJsonElement(
            """
            {
              "batchcomplete": true,
              "query": {
                "users": [
                  {
                    "userid": 19,
                    "name": "囧仙",
                    "editcount": 2048,
                    "registration": "2012-01-17T19:23:06Z",
                    "groups": ["*", "user", "autoconfirmed", "sysop", "textop"],
                    "gender": "male"
                  }
                ]
              }
            }
            """.trimIndent()
        ).jsonObject

        val regInfo = apiClient.parseUserInfoJson(regJson, "囧仙")
        assertEquals(WikiUserAccountKind.REGISTERED, regInfo.accountKind)
        assertEquals(19, regInfo.userId)
        assertEquals(2048, regInfo.editCount)
        assertEquals("2012-01-17T19:23:06Z", regInfo.registrationIso)
        assertEquals("male", regInfo.gender)
        assertTrue(regInfo.avatarUrl.contains("thwikicc_wiki_19_l.jpg"))
        assertTrue(regInfo.badges.any { it.label == "管理姬" })
        assertTrue(regInfo.badges.any { it.label == "词条管理姬" })

        val ipJson = json.parseToJsonElement(
            """{"query":{"users":[{"name":"127.0.0.1","invalid":true}]}}"""
        ).jsonObject
        val ipInfo = apiClient.parseUserInfoJson(ipJson, "127.0.0.1")
        assertEquals(WikiUserAccountKind.IP_ADDRESS, ipInfo.accountKind)
        assertEquals(0, ipInfo.userId)
        assertNull(ipInfo.editCount)

        val missingJson = json.parseToJsonElement(
            """{"query":{"users":[{"name":"GhostUser999","missing":true}]}}"""
        ).jsonObject
        val missingInfo = apiClient.parseUserInfoJson(missingJson, "GhostUser999")
        assertEquals(WikiUserAccountKind.MISSING, missingInfo.accountKind)
    }

    @Test
    fun parsesMediaWikiUserContribsJsonWithSizeDiffAndContinueToken() {
        val contribJson = json.parseToJsonElement(
            """
            {
              "continue": {
                "uccontinue": "20260501120000|9991",
                "continue": "-||"
              },
              "query": {
                "usercontribs": [
                  {
                    "revid": 5001,
                    "ns": 0,
                    "title": "幻想乡年表",
                    "timestamp": "2026-05-02T08:15:00Z",
                    "comment": "/* 旧作~红魔乡 */ 补充时间线",
                    "sizediff": 865,
                    "new": true
                  },
                  {
                    "revid": 5000,
                    "ns": 512,
                    "title": "歌词:Bad Apple!!",
                    "timestamp": "2026-05-01T12:00:00Z",
                    "comment": "修正错别字",
                    "sizediff": -12,
                    "minor": true
                  }
                ]
              }
            }
            """.trimIndent()
        ).jsonObject

        val page = apiClient.parseUserContributionsJson(contribJson)
        assertEquals("20260501120000|9991", page.nextContinue)
        assertEquals(2, page.items.size)

        val first = page.items[0]
        assertEquals("幻想乡年表", first.title)
        assertEquals(865, first.sizeDiff)
        assertTrue(first.isNewPage)
        assertFalse(first.isMinor)

        val second = page.items[1]
        assertEquals(512, second.namespace)
        assertEquals(-12, second.sizeDiff)
        assertTrue(second.isMinor)
    }

    @Test
    fun formatsUserProfileMetricsTimestampsAndEditComments() {
        val now = Instant.parse("2026-12-24T12:00:00Z").toEpochMilli()
        assertEquals("2012-01-17", UserProfileFormatters.formatRegistrationDate("2012-01-17T19:23:06Z", ZoneOffset.UTC))
        assertEquals("14 年 11 个月", UserProfileFormatters.formatTenureDuration("2012-01-17T19:23:06Z", now, ZoneOffset.UTC))
        assertEquals("30 分钟前", UserProfileFormatters.formatContributionTime("2026-12-24T11:30:00Z", now, ZoneOffset.UTC))
        assertEquals("2 小时前", UserProfileFormatters.formatContributionTime("2026-12-24T10:00:00Z", now, ZoneOffset.UTC))
        assertEquals("+865", UserProfileFormatters.formatSizeDiff(865))
        assertEquals("-12", UserProfileFormatters.formatSizeDiff(-12))
        assertEquals("0", UserProfileFormatters.formatSizeDiff(0))
        assertEquals("—", UserProfileFormatters.formatSizeDiff(null))
        assertEquals("12,345", UserProfileFormatters.formatEditCount(12345))

        val (sec, body) = UserProfileFormatters.parseEditComment("/* 人物设定 */ 补充官方出处")
        assertEquals("人物设定", sec)
        assertEquals("补充官方出处", body)
    }
}
