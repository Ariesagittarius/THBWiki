package cc.thbwiki.reader.data.settings

import cc.thbwiki.reader.data.model.RecentChangesFilter
import cc.thbwiki.reader.data.network.MediaWikiApiException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class WikiOptionDescriptorTest {

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    @Test
    fun booleanDescriptorsEncodeDecodeAndApplyDefaults() {
        assertEquals("1", WikiOptionCatalog.MINOR_DEFAULT.encodeCoerced(true))
        assertEquals("0", WikiOptionCatalog.MINOR_DEFAULT.encodeCoerced(false))

        assertTrue(WikiOptionCatalog.MINOR_DEFAULT.decodeCoerced("1"))
        assertTrue(WikiOptionCatalog.MINOR_DEFAULT.decodeCoerced("true"))
        assertTrue(WikiOptionCatalog.MINOR_DEFAULT.decodeCoerced("TRUE"))
        assertFalse(WikiOptionCatalog.MINOR_DEFAULT.decodeCoerced("0"))
        assertFalse(WikiOptionCatalog.MINOR_DEFAULT.decodeCoerced("false"))
        assertFalse(WikiOptionCatalog.MINOR_DEFAULT.decodeCoerced(""))
        assertFalse(WikiOptionCatalog.MINOR_DEFAULT.decodeCoerced(null))

        // `useeditwarning` defaults to true when absent or null
        assertTrue(WikiOptionCatalog.USE_EDIT_WARNING.decodeFrom(emptyMap()))
        assertTrue(WikiOptionCatalog.USE_EDIT_WARNING.decodeCoerced(null))
        assertFalse(WikiOptionCatalog.USE_EDIT_WARNING.decodeCoerced("0"))
        assertFalse(WikiOptionCatalog.USE_EDIT_WARNING.decodeCoerced("false"))
        assertTrue(WikiOptionCatalog.USE_EDIT_WARNING.decodeCoerced("1"))
    }

    @Test
    fun numericDescriptorsClampOutOfRangeAndParseFloatStrings() {
        // rcdays: 1..90, default 7
        assertEquals(7, WikiOptionCatalog.RC_DAYS.decodeFrom(emptyMap()))
        assertEquals(1, WikiOptionCatalog.RC_DAYS.decodeCoerced("0"))
        assertEquals(1, WikiOptionCatalog.RC_DAYS.decodeCoerced("-12"))
        assertEquals(90, WikiOptionCatalog.RC_DAYS.decodeCoerced("365"))
        assertEquals(14, WikiOptionCatalog.RC_DAYS.decodeCoerced("14"))
        assertEquals(7, WikiOptionCatalog.RC_DAYS.decodeCoerced("not-a-number"))
        assertEquals("1", WikiOptionCatalog.RC_DAYS.encodeCoerced(-10))
        assertEquals("90", WikiOptionCatalog.RC_DAYS.encodeCoerced(200))

        // rclimit: 10..500, default 50
        assertEquals(50, WikiOptionCatalog.RC_LIMIT.decodeFrom(emptyMap()))
        assertEquals(10, WikiOptionCatalog.RC_LIMIT.decodeCoerced("3"))
        assertEquals(500, WikiOptionCatalog.RC_LIMIT.decodeCoerced("9999"))
        assertEquals(100, WikiOptionCatalog.RC_LIMIT.decodeCoerced("100"))
        assertEquals("10", WikiOptionCatalog.RC_LIMIT.encodeCoerced(1))
        assertEquals("500", WikiOptionCatalog.RC_LIMIT.encodeCoerced(1000))

        // watchlistdays: 1..90, default 7 (MediaWiki can return float strings like "14.0")
        assertEquals(7, WikiOptionCatalog.WATCHLIST_DAYS.decodeFrom(emptyMap()))
        assertEquals(14, WikiOptionCatalog.WATCHLIST_DAYS.decodeCoerced("14.0"))
        assertEquals(8, WikiOptionCatalog.WATCHLIST_DAYS.decodeCoerced("7.5"))
        assertEquals(90, WikiOptionCatalog.WATCHLIST_DAYS.decodeCoerced("120.5"))

        // wllimit: 10..500, default 250
        assertEquals(250, WikiOptionCatalog.WATCHLIST_LIMIT.decodeFrom(emptyMap()))
        assertEquals(10, WikiOptionCatalog.WATCHLIST_LIMIT.decodeCoerced("0"))
        assertEquals(500, WikiOptionCatalog.WATCHLIST_LIMIT.decodeCoerced("800"))
    }

    @Test
    fun editFontDescriptorRoundTripsAndFallsBackToMonospace() {
        for (font in WikiEditFont.entries) {
            val encoded = WikiOptionCatalog.EDIT_FONT.encodeCoerced(font)
            assertEquals(font.remoteValue, encoded)
            assertEquals(font, WikiOptionCatalog.EDIT_FONT.decodeCoerced(encoded))
        }
        assertEquals(WikiEditFont.SANS_SERIF, WikiOptionCatalog.EDIT_FONT.decodeCoerced("  SANS-SERIF "))
        assertEquals(WikiEditFont.SERIF, WikiOptionCatalog.EDIT_FONT.decodeCoerced("serif"))
        assertEquals(WikiEditFont.MONOSPACE, WikiOptionCatalog.EDIT_FONT.decodeCoerced("unknown"))
        assertEquals(WikiEditFont.MONOSPACE, WikiOptionCatalog.EDIT_FONT.decodeCoerced(null))
    }

    @Test
    fun domainSnapshotsDecodeFromRawOptionsAndPreserveSafePhase2Defaults() {
        val raw = mapOf(
            "minordefault" to "1",
            "forceeditsummary" to "true",
            "useeditwarning" to "0",
            "editfont" to "serif",
            "rcdays" to "30",
            "rclimit" to "200",
            "hideminor" to "1",
            "watchlistdays" to "999",
            "wllimit" to "5",
            "watchlisthideminor" to "1",
            "showhiddencats" to "1"
        )

        val editor = EditorDefaultsSnapshot.fromRawOptions(raw)
        assertTrue(editor.minorDefault)
        assertTrue(editor.forceEditSummary)
        assertFalse(editor.useEditWarning)
        assertEquals(WikiEditFont.SERIF, editor.editFont)

        val feed = FeedDefaultsSnapshot.fromRawOptions(raw)
        assertEquals(30, feed.recentChangesDays)
        assertEquals(200, feed.recentChangesLimit)
        assertTrue(feed.recentChangesHideMinor)
        assertEquals(90, feed.watchlistDays)
        assertEquals(10, feed.watchlistLimit)
        assertTrue(feed.watchlistHideMinor)

        val reading = ReadingDisplayDefaultsSnapshot.fromRawOptions(raw)
        assertTrue(reading.showHiddenCategories)
        assertTrue(reading.contentRating.isAllRestrictedHidden)
        assertFalse(reading.contentRating.showR15)
        assertFalse(reading.contentRating.showR18)
        assertFalse(reading.contentRating.showR18G)
    }

    @Test
    fun encodeChangeParamFormatsPipeAndUnitSeparatorAndNullResets() {
        val standard = WikiAccountPreferencesApi.encodeChangeParam(
            linkedMapOf(
                "minordefault" to "1",
                "rcdays" to "30",
                "editfont" to null
            )
        )
        assertEquals("minordefault=1|rcdays=30|editfont", standard)

        val withPipe = WikiAccountPreferencesApi.encodeChangeParam(
            linkedMapOf(
                "custom" to "a|b",
                "rcdays" to "14"
            )
        )
        assertEquals("\u001Fcustom=a|b\u001Frcdays=14", withPipe)
    }

    @Test
    fun parseUserOptionsJsonHandlesMixedTypesAndRejectsAnonymous() {
        val payload = """
            {
              "batchcomplete": true,
              "query": {
                "userinfo": {
                  "id": 42,
                  "name": "Reimu",
                  "options": {
                    "minordefault": 1,
                    "forceeditsummary": true,
                    "useeditwarning": false,
                    "editfont": "sans-serif",
                    "rcdays": 14,
                    "showhiddencats": null
                  }
                }
              }
            }
        """.trimIndent()
        val parsed = WikiAccountPreferencesApi.parseUserOptionsJson(json.parseToJsonElement(payload).jsonObject)
        assertEquals("1", parsed["minordefault"])
        assertEquals("true", parsed["forceeditsummary"])
        assertEquals("false", parsed["useeditwarning"])
        assertEquals("sans-serif", parsed["editfont"])
        assertEquals("14", parsed["rcdays"])
        assertTrue(parsed.containsKey("showhiddencats"))
        assertEquals(null, parsed["showhiddencats"])

        val anonPayload = """{"query":{"userinfo":{"id":0,"name":"127.0.0.1","anon":true}}}"""
        var thrown: MediaWikiApiException? = null
        try {
            WikiAccountPreferencesApi.parseUserOptionsJson(json.parseToJsonElement(anonPayload).jsonObject)
        } catch (e: MediaWikiApiException) {
            thrown = e
        }
        assertEquals("notloggedin", thrown?.code)
    }

    @Test
    fun recentChangesFilterEncodesHideMinorAndDayCutoff() {
        val filter = RecentChangesFilter(
            hideBots = true,
            hideMinor = true,
            days = 14,
            limit = 100
        )
        assertEquals("!bot|!minor", filter.rcShowParam)
        assertEquals(14, filter.effectiveDays)
        assertEquals(100, filter.effectiveLimit)

        val nowMs = Instant.parse("2026-04-15T12:00:00Z").toEpochMilli()
        assertEquals("2026-04-01T12:00:00Z", filter.computeRcEndIso(nowMs))
    }
}
