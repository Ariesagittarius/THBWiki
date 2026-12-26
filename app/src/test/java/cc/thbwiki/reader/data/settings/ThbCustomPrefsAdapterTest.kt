package cc.thbwiki.reader.data.settings

import cc.thbwiki.reader.data.auth.AuthSessionState
import cc.thbwiki.reader.data.auth.AuthUserSession
import cc.thbwiki.reader.data.model.WikiBlock
import cc.thbwiki.reader.data.parser.WikiHtmlParser
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class ThbCustomPrefsAdapterTest {

    @Test
    fun contentRatingDescriptorsDefaultToHiddenAndDegradeGracefully() {
        val emptySnapshot = ThbCustomPrefsAdapter.decode(emptyMap())
        assertTrue(emptySnapshot.contentRating.isAllRestrictedHidden)
        assertFalse(emptySnapshot.contentRating.showR15)
        assertFalse(emptySnapshot.contentRating.showR18)
        assertFalse(emptySnapshot.contentRating.showR18G)
        assertEquals("", emptySnapshot.selectedAchievementTitleKey)

        // Malformed / unknown server values must strictly fall back to hidden
        val malformed = ThbCustomPrefsAdapter.decode(
            mapOf(
                "cr-allow-r15" to "unexpected_garbage",
                "cr-allow-r18" to null,
                "cr-allow-r18g" to "",
                "achievtitle" to "  edit-1000  "
            )
        )
        assertTrue(malformed.contentRating.isAllRestrictedHidden)
        assertEquals("edit-1000", malformed.selectedAchievementTitleKey)

        // Explicit opted-in keys decode accurately
        val optedIn = ThbCustomPrefsAdapter.decode(
            mapOf(
                "cr-allow-r15" to "1",
                "cr-allow-r18" to "0",
                "cr-allow-r18g" to "1",
                "achievtitle" to "user-vincent"
            )
        )
        assertTrue(optedIn.contentRating.showR15)
        assertFalse(optedIn.contentRating.showR18)
        assertTrue(optedIn.contentRating.showR18G)
        assertEquals("user-vincent", optedIn.selectedAchievementTitleKey)

        // Encoding uses verified MediaContentRating wire values ("1" / "0")
        assertEquals("1", ThbCustomOptionCatalog.CR_ALLOW_R15.encode(true))
        assertEquals("0", ThbCustomOptionCatalog.CR_ALLOW_R15.encode(false))
        assertEquals("1", ThbCustomOptionCatalog.CR_ALLOW_R18.encode(true))
        assertEquals("0", ThbCustomOptionCatalog.CR_ALLOW_R18G.encode(false))
    }

    @Test
    fun contentRatingPolicyMaskingRulesAreStrict() {
        val defaultPolicy = ContentRatingPolicy()
        assertFalse(defaultPolicy.shouldMask(ContentRatingLevel.NONE))
        assertTrue(defaultPolicy.shouldMask(ContentRatingLevel.R15))
        assertTrue(defaultPolicy.shouldMask(ContentRatingLevel.R18))
        assertTrue(defaultPolicy.shouldMask(ContentRatingLevel.R18G))

        val r15Only = ContentRatingPolicy(showR15 = true, showR18 = false, showR18G = false)
        assertFalse(r15Only.shouldMask(ContentRatingLevel.NONE))
        assertFalse(r15Only.shouldMask(ContentRatingLevel.R15))
        assertTrue(r15Only.shouldMask(ContentRatingLevel.R18))
        assertTrue(r15Only.shouldMask(ContentRatingLevel.R18G))

        assertEquals(ContentRatingLevel.R15, ContentRatingLevel.fromToken("R-15"))
        assertEquals(ContentRatingLevel.R18, ContentRatingLevel.fromToken("r18"))
        assertEquals(ContentRatingLevel.R18G, ContentRatingLevel.fromToken("R 18G"))
        assertEquals(ContentRatingLevel.NONE, ContentRatingLevel.fromToken("一般向"))
    }

    @Test
    fun htmlPreprocessorUnwrapsMediaContentRatingCommentsIntoTypedAstImages() {
        val rawHtml = """
            <div class="mw-parser-output">
              <div class="thumb tright">
                <div class="thumbinner">
                  <!--cr-r15-<a href="/文件:CoverR15.jpg" class="image"><img alt="R15封面" src="https://upload.thbwiki.cc/thumb/a/ab/CoverR15.jpg/300px-CoverR15.jpg" width="300" height="300" /></a>-r15-cr-->
                  <div class="thumbcaption">R15 样本图</div>
                </div>
              </div>
              <ul class="gallery mw-gallery-traditional">
                <li class="gallerybox">
                  <div class="thumb"><!--cr-r18-<a href="/文件:ArtR18.png" class="image"><img alt="R18插图" src="https://upload.thbwiki.cc/thumb/c/cd/ArtR18.png/200px-ArtR18.png" width="200" height="200" /></a>-r18-cr--></div>
                  <div class="gallerytext"><p>R18 画廊图</p></div>
                </li>
                <li class="gallerybox">
                  <div class="thumb"><a href="/文件:Normal.png" class="image"><img alt="正常图" src="https://upload.thbwiki.cc/thumb/e/ef/Normal.png/200px-Normal.png" width="200" height="200" /></a></div>
                  <div class="gallerytext"><p>一般向插图</p></div>
                </li>
              </ul>
              <rating-start-r18g></rating-start-r18g>
              <p><img alt="猎奇图" src="https://upload.thbwiki.cc/thumb/1/12/Gore.jpg/260px-Gore.jpg" width="260" height="200" /></p>
              <rating-end-r18g></rating-end-r18g>
            </div>
        """.trimIndent()

        val parsed = WikiHtmlParser.parseSync(rawHtml)
        val figures = parsed.blocks.filterIsInstance<WikiBlock.ImageFigure>()
        val galleries = parsed.blocks.filterIsInstance<WikiBlock.Gallery>()

        assertEquals(2, figures.size)
        assertEquals(ContentRatingLevel.R15, figures[0].image.contentRating)
        assertEquals("R15 样本图", figures[0].image.caption)
        assertEquals(ContentRatingLevel.R18G, figures[1].image.contentRating)

        assertEquals(1, galleries.size)
        assertEquals(2, galleries.single().items.size)
        assertEquals(ContentRatingLevel.R18, galleries.single().items[0].contentRating)
        assertEquals(ContentRatingLevel.NONE, galleries.single().items[1].contentRating)
    }

    @Test
    fun parseAchievementInfoJsonComputesNextLevelScoreAndProgress() {
        val raw = """
            {
              "batchcomplete": true,
              "query": {
                "achievementinfo": {
                  "achievementcount": 101,
                  "level": 7,
                  "score": 645,
                  "titlename": "〈小石头帽子〉",
                  "titledesc": "你，看得见我吗",
                  "titleimage": "/images/achiev/koishi.png"
                }
              }
            }
        """.trimIndent()
        val root = Json.parseToJsonElement(raw).jsonObject
        val summary = ThbAchievementsApi.parseAchievementInfoJson(root)
        assertNotNull(summary)
        assertEquals(101, summary!!.achievementCount)
        assertEquals(7, summary.level)
        assertEquals(645, summary.score)
        assertEquals(800, summary.nextLevelScore) // 8 * (8 + 2) * 10 = 800
        assertEquals(8, summary.progressPercent)  // (645 - 630) / (800 - 630) = 15 / 170 = 8%
        assertEquals("小石头帽子", summary.currentTitleName)
        assertEquals("你，看得见我吗", summary.currentTitleDescription)
        assertEquals("https://thwiki.cc/images/achiev/koishi.png", summary.currentTitleImageUrl)
    }

    @Test
    fun parsePreferencesAchievementsHtmlExtractsTitlesAndStagedProgressCards() {
        val sampleHtml = """
            <html><body>
            <fieldset id="mw-prefsection-achievements">
              <div id="mw-input-wpachievtitle">
                <div class="mw-htmlform-flatlist-item">
                  <input id="ooui-1" type="radio" name="wpachievtitle" value="" />
                  <label for="ooui-1">不显示</label>
                </div>
                <div class="mw-htmlform-flatlist-item">
                  <input id="ooui-2" type="radio" name="wpachievtitle" value="edit-1000" checked="checked" />
                  <label for="ooui-2"><a class="achievtitle" src="/images/reimu.png" title="1000编辑达成">〈乐园的巫女〉</a></label>
                </div>
              </div>
              <div class="achiev-item">
                <div class="achiev-image"><img src="/images/edit.png" /></div>
                <div class="achiev-body">
                  <div class="achiev-name">编辑数</div>
                  <div class="achiev-desc">达到一定编辑数</div>
                  <div class="achiev-prog">
                    <div class="achiev-bar" title="1250 / 5000 ( 25% )">
                      <div class="achiev-barfill" style="width:25%"></div>
                    </div>
                    <div class="achiev-bartext">1250 / 5000 ( 25% )</div>
                  </div>
                  <div class="achiev-note">
                    <span class="note-tooltip">活跃成就</span> ｜ <span class="note-tooltip">每周更新</span> ｜ <span class="note-tooltip">达成人数：420 / 128 / 32 / ?? / ??</span>
                  </div>
                </div>
                <div class="achiev-stage">
                  <div class="achiev-block achiev-block-c" title="普通的魔法使<br />100编辑达成<div class='achiev-note'>分数：10<br />达成日期：2023-05-01</div>">1</div>
                  <div class="achiev-block achiev-block-c" title="乐园的巫女<br />1000编辑达成<div class='achiev-note'>分数：30<br />达成日期：2024-02-10</div>">2</div>
                  <div class="achiev-block achiev-block-a" title="小小的百鬼夜行<br />5000编辑达成<div class='achiev-note'>分数：60<br />未达成</div>">3</div>
                  <div class="achiev-block" title="？？？">4</div>
                  <div class="achiev-block" title="？？？">5</div>
                </div>
              </div>
            </fieldset>
            </body></html>
        """.trimIndent()

        val parsed = ThbAchievementsApi.parsePreferencesAchievementsHtml(sampleHtml)
        assertTrue(parsed.foundSection)
        assertEquals("edit-1000", parsed.selectedTitleKey)
        assertEquals(2, parsed.titleOptions.size)
        assertTrue(parsed.titleOptions[0].isNone)
        assertEquals("不显示", parsed.titleOptions[0].displayName)
        assertEquals("edit-1000", parsed.titleOptions[1].key)
        assertEquals("乐园的巫女", parsed.titleOptions[1].displayName)
        assertEquals("1000编辑达成", parsed.titleOptions[1].description)

        assertEquals(1, parsed.achievements.size)
        val item = parsed.achievements.single()
        assertEquals("编辑数", item.name)
        assertEquals("达到一定编辑数", item.description)
        assertEquals(1250, item.currentCount)
        assertEquals(5000, item.targetCount)
        assertEquals(25, item.progressPercent)
        assertFalse(item.isCompleted)
        assertTrue(item.hasAchievedAnyStage)
        assertEquals(5, item.stages.size)
        assertEquals(AchievementStageStatus.ACHIEVED, item.stages[0].status)
        assertEquals(AchievementStageStatus.ACHIEVED, item.stages[1].status)
        assertEquals(AchievementStageStatus.ACTIVE, item.stages[2].status)
        assertEquals(AchievementStageStatus.LOCKED, item.stages[3].status)
        assertEquals(AchievementStageStatus.LOCKED, item.stages[4].status)
        assertEquals("普通的魔法使", item.stages[0].title)
        assertEquals("10", item.stages[0].scoreText)
        assertEquals("达成人数：420 / 128 / 32 / ?? / ??", item.achieversText)
        assertEquals(listOf("活跃成就", "每周更新"), item.tags)

        // Broken / missing section degrades cleanly without crashing
        val degraded = ThbAchievementsApi.parsePreferencesAchievementsHtml("<html><body>468 BrowserGate</body></html>")
        assertFalse(degraded.foundSection)
        assertTrue(degraded.titleOptions.isEmpty())
        assertTrue(degraded.achievements.isEmpty())
    }

    @Test
    fun coordinatorSyncsContentRatingAndTitleWithOptimisticRollbackAndLogoutReset() = runTest {
        val sessionFlow = MutableStateFlow<AuthSessionState>(
            AuthSessionState.LoggedIn(
                AuthUserSession(
                    userId = 88,
                    username = "Patchouli",
                    editCount = 500,
                    groups = listOf("*", "user")
                )
            )
        )
        var failWrites = false
        val submitted = mutableListOf<Map<String, String?>>()
        val gateway = object : WikiAccountPreferencesGateway {
            override suspend fun fetchUserOptions(): Map<String, String?> = mapOf(
                "cr-allow-r15" to "0",
                "cr-allow-r18" to "0",
                "cr-allow-r18g" to "0",
                "achievtitle" to ""
            )

            override suspend fun updateUserOptions(changes: Map<String, String?>) {
                submitted += LinkedHashMap(changes)
                if (failWrites) throw IOException("write failed")
            }
        }

        val coordScope = CoroutineScope(StandardTestDispatcher(testScheduler) + SupervisorJob())
        try {
            val coordinator = UserSettingsCoordinator(
                gateway = gateway,
                authSessionState = sessionFlow,
                snapshotStore = InMemoryRemoteOptionsSnapshotStore(),
                scope = coordScope,
                debounceMs = 500L
            )
            runCurrent()
            advanceUntilIdle()

            assertTrue(coordinator.contentRatingPolicy.value.isAllRestrictedHidden)
            assertEquals("", coordinator.selectedAchievementTitleKey.value)

            // Optimistic updates for R-15 and achievement title batch into single request
            assertTrue(coordinator.setShowR15(true))
            assertTrue(coordinator.setSelectedAchievementTitle("edit-100", "普通的魔法使"))
            assertTrue(coordinator.contentRatingPolicy.value.showR15)
            assertEquals("edit-100", coordinator.selectedAchievementTitleKey.value)
            assertEquals("普通的魔法使", coordinator.resolvedAchievementTitleDisplay.value)

            advanceTimeBy(550L)
            runCurrent()
            advanceUntilIdle()

            assertEquals(1, submitted.size)
            assertEquals(
                mapOf("cr-allow-r15" to "1", "achievtitle" to "edit-100"),
                submitted.single()
            )

            // Failed write rolls R-18 back to hidden
            failWrites = true
            assertTrue(coordinator.setShowR18(true))
            assertTrue(coordinator.contentRatingPolicy.value.showR18)
            advanceTimeBy(550L)
            runCurrent()
            advanceUntilIdle()
            assertFalse(coordinator.contentRatingPolicy.value.showR18)

            // Logout immediately resets all content rating overrides back to hidden
            sessionFlow.value = AuthSessionState.LoggedOut
            runCurrent()
            advanceUntilIdle()
            assertTrue(coordinator.contentRatingPolicy.value.isAllRestrictedHidden)
            assertEquals("", coordinator.selectedAchievementTitleKey.value)
            assertNull(coordinator.resolvedAchievementTitleDisplay.value)
        } finally {
            coordScope.cancel()
        }
    }

    @Test
    fun doujinInfoboxExtractsDesktopCoverArtworkAndR15RatingWithoutPollutingValueRow() = runTest {
        val html = """
            <table class="doujininfo">
              <tr><th colspan="3">基本信息</th></tr>
              <tr><td class="cover-artwork-mobile" colspan="2"><!--cr-r15-<a href="/%E6%96%87%E4%BB%B6:Punishment_And_Girls%E5%B0%81%E9%9D%A2.jpg" class="image"><img alt="封面图片" src="https://upload.thbwiki.cc/thumb/2/26/Punishment_And_Girls%E5%B0%81%E9%9D%A2.jpg/158px-Punishment_And_Girls%E5%B0%81%E9%9D%A2.jpg" width="158" height="224" /></a>-r15-cr--><div class="cover-char">角色：少名针妙丸</div></td></tr>
              <tr><td class="label">名称</td><td colspan="2">Punishment And Girls</td></tr>
              <tr><td class="label">制作方</td><td><a href="/%E3%81%A7%E3%81%98%E3%81%A7%E3%81%83%E3%81%B0">でじでぃば</a></td><td class="cover-artwork" rowspan="8"><!--cr-r15-<a href="/%E6%96%87%E4%BB%B6:Punishment_And_Girls%E5%B0%81%E9%9D%A2.jpg" class="image"><img alt="封面图片" src="https://upload.thbwiki.cc/thumb/2/26/Punishment_And_Girls%E5%B0%81%E9%9D%A2.jpg/158px-Punishment_And_Girls%E5%B0%81%E9%9D%A2.jpg" width="158" height="224" /></a>-r15-cr--><div class="cover-char">角色：少名针妙丸</div></td></tr>
              <tr><td class="label">分级指定</td><td>R15</td></tr>
            </table>
        """.trimIndent()

        val parsed = cc.thbwiki.reader.data.parser.WikiHtmlParser.parse(html = html, apiSections = emptyList())
        val infobox = parsed.leadBlocks.filterIsInstance<cc.thbwiki.reader.data.model.WikiBlock.Infobox>().single()

        assertTrue(infobox.imageUrl.orEmpty().contains("Punishment_And_Girls"))
        assertEquals(ContentRatingLevel.R15, infobox.imageContentRating)
        assertEquals("角色：少名针妙丸", infobox.imageCaption)

        val circleRow = infobox.rows.first { it.label == "制作方" }
        val circleText = circleRow.valueSpans.joinToString("") {
            when (it) {
                is cc.thbwiki.reader.data.model.WikiInlineSpan.Text -> it.text
                is cc.thbwiki.reader.data.model.WikiInlineSpan.Link -> it.text
                else -> ""
            }
        }
        assertEquals("でじでぃば", circleText)
    }
}
