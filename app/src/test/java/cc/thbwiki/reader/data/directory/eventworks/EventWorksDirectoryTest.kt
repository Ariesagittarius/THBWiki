package cc.thbwiki.reader.data.directory.eventworks

import cc.thbwiki.reader.data.model.WikiBlock
import cc.thbwiki.reader.data.parser.WikiHtmlParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure JVM unit tests for Family A (Event Works Directory) using verbatim live SMW JSON
 * and HTML samples captured from `thwiki.cc`.
 */
class EventWorksDirectoryTest {

    @Test
    fun parseEventsAskJsonExtractsMetadataDatesBoothsAndContinueOffset() {
        val sampleJson = """
            {
              "query-continue-offset": 500,
              "query": {
                "results": [
                  {
                    "Comic Market#105": {
                      "printouts": {
                        "展会名称": ["Comic Market 105"],
                        "展会译名": ["Comic Market 105"],
                        "展会日期": [{"timestamp": "1735516800", "raw": "1/2024/12/30"}],
                        "地点": ["东京都 东京国际展示场"],
                        "摊位数": [704]
                      },
                      "fulltext": "Comic Market#105",
                      "displaytitle": "Comic Market"
                    }
                  },
                  {
                    "东方红楼梦#22": {
                      "printouts": {
                        "展会名称": ["東方紅楼夢（第22回）"],
                        "展会译名": ["东方红楼梦22"],
                        "展会日期": [{"timestamp": "1791504000", "raw": "1/2026/10/11"}],
                        "地点": ["大阪市 INTEX大阪"],
                        "摊位数": [420]
                      },
                      "fulltext": "东方红楼梦#22",
                      "displaytitle": "东方红楼梦"
                    }
                  }
                ]
              }
            }
        """.trimIndent()

        val page = EventWorksRepository.parseEventsAskJson(sampleJson)
        assertEquals(500, page.nextOffset)
        assertTrue(page.hasMore)
        assertEquals(2, page.events.size)

        val c105 = page.events[0]
        assertEquals("Comic Market#105", c105.eventId)
        assertEquals("Comic Market", c105.pageTitle)
        assertEquals("Comic Market 105", c105.displayName)
        assertEquals("", c105.secondaryName) // identical to displayName -> suppressed
        assertEquals("2024-12-30", c105.dateIso)
        assertEquals("2024", c105.year)
        assertEquals("东京都 东京国际展示场", c105.location)
        assertEquals(704, c105.boothCount)

        val kouroumu = page.events[1]
        assertEquals("東方紅楼夢（第22回）", kouroumu.displayName)
        assertEquals("东方红楼梦22", kouroumu.secondaryName)
        assertEquals("2026", kouroumu.year)
    }

    @Test
    fun parseWorksAskJsonHandlesAllFourCategoriesPricesLinksAndCovers() {
        val albumJson = """
            {
              "query-continue-offset": 60,
              "query": {
                "results": [
                  {
                    "Amateras Records Best Vol.4": {
                      "printouts": {
                        "专辑名称": ["Amateras Records Best Vol.4"],
                        "专辑译名": [],
                        "封面图片": [{"fulltext": "文件:Amateras Records Best Vol.4封面.jpg"}],
                        "制作方": [{"fulltext": "Amateras Records"}],
                        "系列编号": ["AMRC-0076"],
                        "专辑类型": ["精选集"],
                        "专辑音轨数": [15],
                        "专辑碟数": [1],
                        "发售价格": ["JPY 00001500.00", "JPY 00002000.00"],
                        "官网页面": ["https://amateras-records.net/discography/AMRC-0076/ 官网"]
                      },
                      "fulltext": "Amateras Records Best Vol.4"
                    }
                  },
                  {
                    "Invisible Girl": {
                      "printouts": {
                        "专辑名称": ["Invisible Girl"],
                        "专辑译名": [],
                        "封面图片": [{"fulltext": "文件:Invisible Girl封面.jpg"}],
                        "制作方": [{"fulltext": "2nd-Phase"}],
                        "系列编号": [],
                        "专辑类型": ["单曲"],
                        "专辑音轨数": [3],
                        "专辑碟数": [1],
                        "发售价格": ["J 0 00000000.00"],
                        "官网页面": ["https://x.com/2nd_phase_K/status/1873295394857463903 X"]
                      },
                      "fulltext": "Invisible Girl"
                    }
                  }
                ]
              }
            }
        """.trimIndent()

        val albums = EventWorksRepository.parseWorksAskJson(albumJson, EventWorkCategory.ALBUM)
        assertEquals(60, albums.nextOffset)
        assertEquals(2, albums.items.size)

        val a1 = albums.items[0]
        assertEquals("Amateras Records Best Vol.4", a1.displayTitle)
        assertEquals(listOf("Amateras Records"), a1.circles)
        assertEquals("AMRC-0076", a1.catalogNumber)
        assertEquals(15, a1.trackCount)
        assertEquals(1, a1.discCount)
        assertEquals(listOf("1500日元", "2000日元"), a1.prices)
        assertEquals("https://amateras-records.net/discography/AMRC-0076/", a1.officialLinks.single().url)
        assertEquals("官网", a1.officialLinks.single().label)
        assertEquals("文件:Amateras Records Best Vol.4封面.jpg", a1.coverFileTitle)

        // Unset SMW sentinel `J 0 00000000.00` must be omitted instead of leaking raw string
        val a2 = albums.items[1]
        assertTrue(a2.prices.isEmpty())
        assertEquals("X", a2.officialLinks.single().label)

        val doujinshiJson = """
            {
              "query": {
                "results": [
                  {
                    "ワガママダイサクセン": {
                      "printouts": {
                        "同人志名称": ["ワガママダイサクセン"],
                        "制作方": [{"fulltext": "-M"}],
                        "尺寸": ["B5"],
                        "同人志类型": ["漫画"],
                        "年龄限制": ["一般向"],
                        "页数": [20],
                        "发售价格": ["JPY 00000500.00"],
                        "官网页面": ["https://www.pixiv.net/artworks/125488053 Pixiv"]
                      },
                      "fulltext": "ワガママダイサクセン"
                    }
                  }
                ]
              }
            }
        """.trimIndent()

        val books = EventWorksRepository.parseWorksAskJson(doujinshiJson, EventWorkCategory.DOUJINSHI)
        assertFalse(books.hasMore)
        val book = books.items.single()
        assertEquals("B5", book.size)
        assertEquals(20, book.pages)
        assertEquals("一般向", book.ageRating)
        assertEquals(listOf("漫画"), book.types)
        assertEquals(listOf("500日元"), book.prices)

        val softJson = """
            {
              "query": {
                "results": [
                  {
                    "東方脱部録": {
                      "printouts": {
                        "软件名称": ["東方脱部録"],
                        "制作方": [{"fulltext": "Bee Cradle"}],
                        "游戏类型": ["PUZ"],
                        "软件类型": ["游戏"],
                        "发售价格": ["JPY 00000000.00"]
                      },
                      "fulltext": "東方脱部録"
                    }
                  }
                ]
              }
            }
        """.trimIndent()

        val soft = EventWorksRepository.parseWorksAskJson(softJson, EventWorkCategory.SOFTWARE).items.single()
        assertEquals(listOf("PUZ", "游戏"), soft.types)
        assertEquals(listOf("免费"), soft.prices)
    }

    @Test
    fun priceNormalizerEventIdNormalizerAndImageInfoResolverHandleRealEdgeCases() {
        assertEquals("1500日元", EventWorksRepository.parsePriceValue("JPY 00001500.00"))
        assertEquals("45.5元", EventWorksRepository.parsePriceValue("CNY 00000045.50"))
        assertEquals("10美元", EventWorksRepository.parsePriceValue("USD 00000010.00"))
        assertEquals("免费", EventWorksRepository.parsePriceValue("JPY 00000000.00"))
        assertNull(EventWorksRepository.parsePriceValue("J 0 00000000.00"))
        assertNull(EventWorksRepository.parsePriceValue("C 0 00000000.00"))
        assertNull(EventWorksRepository.parsePriceValue("U 0 00000000.00"))

        assertEquals("Comic Market#105", EventWorksRepository.normalizeEventId("Comic_Market#105"))
        assertEquals("Comic Market#105", EventWorksRepository.normalizeEventId("Comic+Market%23105"))
        assertEquals("Comic Market#105", EventWorksRepository.normalizeEventId("Comic Market", "105"))
        assertNull(EventWorksRepository.normalizeEventId("   "))

        val imageInfoJson = """
            {
              "query": {
                "normalized": [
                  {"from": "文件:Invisible_Girl封面.jpg", "to": "文件:Invisible Girl封面.jpg"}
                ],
                "pages": [
                  {
                    "title": "文件:Invisible Girl封面.jpg",
                    "imageinfo": [
                      {
                        "thumburl": "https://upload.thbwiki.cc/thumb/e/e3/Invisible_Girl%E5%B0%81%E9%9D%A2.jpg/240px-Invisible_Girl%E5%B0%81%E9%9D%A2.jpg",
                        "url": "https://upload.thbwiki.cc/e/e3/Invisible_Girl%E5%B0%81%E9%9D%A2.jpg"
                      }
                    ]
                  }
                ]
              }
            }
        """.trimIndent()
        val thumbMap = EventWorksRepository.parseImageInfoThumbnailsJson(imageInfoJson)
        assertEquals(
            "https://upload.thbwiki.cc/thumb/e/e3/Invisible_Girl%E5%B0%81%E9%9D%A2.jpg/240px-Invisible_Girl%E5%B0%81%E9%9D%A2.jpg",
            thumbMap["文件:Invisible Girl封面.jpg"]
        )
        assertEquals(
            thumbMap["文件:Invisible Girl封面.jpg"],
            thumbMap["文件:Invisible_Girl封面.jpg"]
        )
    }

    @Test
    fun htmlFallbackHandlerRecognizesEventPickerAndIgnoresUnrelatedLists() {
        val eventPickerHtml = """
            <div class="mw-parser-output">
              <h2><span class="mw-headline" id="请选择展会">请选择展会</span></h2>
              <div class="columns-4">
                <ul class="smw-format ul-format">
                  <li class="smw-row"><a href="/展会专辑列表?e=Comic+Market%23109">Comic Market 109</a></li>
                  <li class="smw-row"><a href="/展会专辑列表?e=%E4%B8%9C%E6%96%B9%E7%BA%A2%E6%A5%BC%E6%A2%A6%2322">東方紅楼夢22</a></li>
                </ul>
              </div>
            </div>
        """.trimIndent()

        val parsed = WikiHtmlParser.parseSync(eventPickerHtml)
        val plugin = parsed.blocks.filterIsInstance<WikiBlock.PluginBlock>().singleOrNull()
        assertNotNull("Expected EventWorks PluginBlock", plugin)
        assertEquals(EventWorksDirectoryPlugin.PLUGIN_ID, plugin!!.pluginId)
        val payload = plugin.payload as EventWorksDirectoryPayload
        assertEquals(EventWorksPageMode.ALBUMS, payload.mode)
        assertEquals(2, payload.fallbackEvents.size)
        assertEquals("Comic Market#109", payload.fallbackEvents[0].eventId)
        assertEquals("东方红楼梦#22", payload.fallbackEvents[1].eventId)

        // Unrelated `.columns-4` list must fall back to ordinary ListBlock
        val unrelatedHtml = """
            <div class="mw-parser-output">
              <div class="columns-4">
                <ul class="smw-format ul-format">
                  <li class="smw-row"><a href="/博丽灵梦">博丽灵梦</a></li>
                </ul>
              </div>
            </div>
        """.trimIndent()
        val unrelatedParsed = WikiHtmlParser.parseSync(unrelatedHtml)
        assertTrue(unrelatedParsed.blocks.filterIsInstance<WikiBlock.PluginBlock>().isEmpty())
    }
}
