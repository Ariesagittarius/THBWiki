package cc.thbwiki.reader.data.parser.templates.musictemplate

import cc.thbwiki.reader.data.model.WikiBlock
import cc.thbwiki.reader.data.parser.WikiHtmlParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Pure JVM unit tests for Family C (`音乐名模板目录`), covering all 4 real table layouts
 * verified against `thwiki.cc` and verifying authentic THBWiki template syntax (`1=中, 2=日, 4=英`).
 */
class MusicTemplateCatalogParserTest {

    @Before
    fun resetCache() {
        MusicTemplateCatalogRepository.clearMemoryCacheForTest()
    }

    private fun buildSampleCatalogHtml(langLabel: String, track1Title: String, track2Title: String, albumVariant: String): String = """
        <div class="mw-parser-output">
          <div style="text-align: right; font-size: larger">
            <p>目前是<b>$langLabel</b>——切换语言：<a href="/index.php?title=%E9%9F%B3%E4%B9%90%E5%90%8D%E6%A8%A1%E6%9D%BF%E7%9B%AE%E5%BD%95&amp;type=1">中</a> • <a href="/index.php?title=%E9%9F%B3%E4%B9%90%E5%90%8D%E6%A8%A1%E6%9D%BF%E7%9B%AE%E5%BD%95&amp;type=2">日</a> • <a href="/index.php?title=%E9%9F%B3%E4%B9%90%E5%90%8D%E6%A8%A1%E6%9D%BF%E7%9B%AE%E5%BD%95&amp;type=3">英</a></p>
          </div>
          <div></div>
          <h2><span class="mw-headline" id="东方灵异传">东方灵异传</span></h2>
          <dl>
            <dt>东方灵异传　～ Highly Responsive to Prayers.</dt>
            <dd>映射表</dd>
            <dt>幺乐团的历史　～ Akyu's Untouched Score vol.5</dt>
            <dd>映射表</dd>
          </dl>
          <table class="wikitable sortable">
            <tbody>
              <tr><th colspan="4">灵异传音乐名</th><th colspan="2">幺乐团5音乐名</th></tr>
              <tr><th colspan="2">游戏内序号</th><th colspan="2">游戏关卡号</th><th colspan="2">专辑内序号</th></tr>
              <tr><td>1</td><td>$track1Title</td><td>T</td><td>$track1Title</td><td>1</td><td>$track1Title</td></tr>
              <tr><td>2</td><td>$track2Title</td><td></td><td></td><td>2</td><td>$albumVariant</td></tr>
            </tbody>
          </table>
          <h2><span class="mw-headline" id="东方红魔乡">东方红魔乡</span></h2>
          <dl><dt>东方红魔乡　～ the Embodiment of Scarlet Devil.</dt><dd>映射表</dd></dl>
          <table class="wikitable sortable">
            <tbody>
              <tr><th colspan="4">红魔乡音乐名</th><th colspan="2">不存在</th></tr>
              <tr><th colspan="2">游戏内序号</th><th colspan="2">游戏关卡号</th><th colspan="2">专辑内序号</th></tr>
              <tr><td>1</td><td>比赤色更鲜红的梦</td><td>T</td><td>比赤色更鲜红的梦</td><td></td><td></td></tr>
              <tr><td>2</td><td>宛如鬼灯的鲜红之魂</td><td>1-1</td><td>宛如鬼灯的鲜红之魂</td><td></td><td></td></tr>
            </tbody>
          </table>
          <h2><span class="mw-headline" id="东方萃梦想">东方萃梦想</span></h2>
          <dl><dt>东方萃梦想　～ Immaterial and Missing Power.</dt><dd>映射表</dd></dl>
          <table class="wikitable sortable">
            <tbody>
              <tr><th colspan="6">萃梦想音乐名</th></tr>
              <tr><th colspan="2">游戏内序号</th><th colspan="2">游戏关卡号</th><th colspan="2">专辑内序号</th></tr>
              <tr><td>1</td><td>萃梦想</td><td>T</td><td>萃梦想</td><td>N-1</td><td>萃梦想</td></tr>
            </tbody>
          </table>
          <h2><span class="mw-headline" id="蓬莱人形">蓬莱人形</span></h2>
          <dl><dt>蓬莱人形　～ Dolls in Pseudo Paradise</dt><dd>映射表</dd></dl>
          <table class="wikitable sortable">
            <tbody>
              <tr><th colspan="4">不存在</th><th colspan="2">蓬莱人形音乐名</th></tr>
              <tr><th colspan="2">游戏内序号</th><th colspan="2">游戏关卡号</th><th colspan="2">专辑内序号</th></tr>
              <tr><td></td><td></td><td></td><td></td><td>1</td><td>蓬莱传说</td></tr>
            </tbody>
          </table>
        </div>
    """.trimIndent()

    @Test
    fun parsesAllFourTableLayoutsAndFormatsExactChineseJapaneseAndEnglishTemplateCalls() {
        val zhResult = WikiHtmlParser.parseSync(
            buildSampleCatalogHtml("中文", "A Sacred Lot", "永远之巫女", "永远之巫女（专辑版）"),
            queryParams = mapOf("type" to "1")
        )
        val zhPlugin = zhResult.blocks.filterIsInstance<WikiBlock.PluginBlock>().singleOrNull()
        assertNotNull("Expected MusicTemplateCatalog PluginBlock", zhPlugin)
        assertEquals(MusicTemplateCatalogPlugin.PLUGIN_ID, zhPlugin!!.pluginId)

        val zhCatalog = zhPlugin.payload as MusicTemplateCatalogData
        assertEquals(MusicTemplateLang.ZH, zhCatalog.language)
        assertEquals(4, zhCatalog.sections.size)
        assertEquals(6, zhCatalog.totalTrackCount)

        // 1. Dual game + album table (东方灵异传 + 幺乐团5)
        val hrtpGroup = zhCatalog.sections[0].groups.single()
        assertEquals("灵异传音乐名", hrtpGroup.gameTemplateName)
        assertEquals("幺乐团5音乐名", hrtpGroup.albumTemplateName)
        assertEquals("{{灵异传音乐名|1|1}}", hrtpGroup.tracks[0].primaryTemplateCode)
        assertEquals("{{灵异传音乐名|1|T}}", hrtpGroup.tracks[0].stageTemplateCode)
        assertEquals("{{幺乐团5音乐名|1|1}}", hrtpGroup.tracks[0].albumTemplateCode)
        assertEquals("永远之巫女（专辑版）", hrtpGroup.tracks[1].albumVariantTitle)

        // 2. Game-only table (东方红魔乡)
        val eosdGroup = zhCatalog.sections[1].groups.single()
        assertEquals("红魔乡音乐名", eosdGroup.gameTemplateName)
        assertNull(eosdGroup.albumTemplateName)
        assertEquals("{{红魔乡音乐名|1|2}}", eosdGroup.tracks[1].primaryTemplateCode)
        assertEquals("{{红魔乡音乐名|1|1-1}}", eosdGroup.tracks[1].stageTemplateCode)
        assertNull(eosdGroup.tracks[1].albumTemplateCode)

        // 3. Unified colspan=6 table (东方萃梦想)
        val iampTrack = zhCatalog.sections[2].groups.single().tracks.single()
        assertEquals("{{萃梦想音乐名|1|1}}", iampTrack.primaryTemplateCode)
        assertEquals("{{萃梦想音乐名|1|T}}", iampTrack.stageTemplateCode)
        assertEquals("{{萃梦想音乐名|1|N-1}}", iampTrack.albumTemplateCode)

        // 4. Album-only table (蓬莱人形)
        val dippGroup = zhCatalog.sections[3].groups.single()
        assertNull(dippGroup.gameTemplateName)
        assertEquals("蓬莱人形音乐名", dippGroup.albumTemplateName)
        assertEquals("{{蓬莱人形音乐名|1|1}}", dippGroup.tracks.single().primaryTemplateCode)
        assertEquals("1", dippGroup.tracks.single().primaryBadgeIndex)

        // 5. English (url type=3) MUST emit template arg `4` (`{{灵异传音乐名|4|2}}`), NOT `3`!
        val enCatalog = MusicTemplateCatalogParser.parseFromHtml(
            buildSampleCatalogHtml("英文", "A Sacred Lot", "Eternal Shrine Maiden", "Eternal Shrine Maiden"),
            expectedLang = MusicTemplateLang.EN
        )
        assertNotNull(enCatalog)
        assertEquals(MusicTemplateLang.EN, enCatalog!!.language)
        val enTrack2 = enCatalog.sections[0].groups.single().tracks[1]
        assertEquals("Eternal Shrine Maiden", enTrack2.displayTitle)
        assertEquals("{{灵异传音乐名|4|2}}", enTrack2.primaryTemplateCode)

        // 6. Repository cross-language target resolution maps English track slot back to cached ZH target
        MusicTemplateCatalogRepository.seedCache(zhCatalog)
        MusicTemplateCatalogRepository.seedCache(enCatalog)
        assertEquals("永远之巫女", MusicTemplateCatalogRepository.resolveWikiTarget(enTrack2, MusicTemplateLang.EN))
    }

    @Test
    fun localSearchMatchesTrackTitleStageCodeAndTemplateName() {
        val catalog = MusicTemplateCatalogParser.parseFromHtml(
            buildSampleCatalogHtml("日文", "A Sacred Lot", "永遠の巫女", "永遠の巫女"),
            expectedLang = MusicTemplateLang.JA
        )!!
        assertEquals(MusicTemplateLang.JA, catalog.language)
        assertEquals("{{灵异传音乐名|2|2}}", catalog.sections[0].groups.single().tracks[1].primaryTemplateCode)

        val stageHit = catalog.filterSections(query = "1-1")
        assertEquals(1, stageHit.size)
        assertEquals("东方红魔乡", stageHit.single().sectionTitle)
        assertEquals(1, stageHit.single().totalTrackCount)

        val tplHit = catalog.filterSections(query = "蓬莱人形音乐名")
        assertEquals(1, tplHit.size)
        assertEquals("蓬莱人形", tplHit.single().sectionTitle)
    }

    @Test
    fun unrelatedWikitableFallsBackToDataTableWithoutHijacking() {
        val html = """
            <div class="mw-parser-output">
              <table class="wikitable">
                <tbody>
                  <tr><th>曲目</th><th>作曲</th></tr>
                  <tr><td>坏苹果</td><td>ZUN</td></tr>
                </tbody>
              </table>
            </div>
        """.trimIndent()
        val result = WikiHtmlParser.parseSync(html)
        assertTrue(result.blocks.filterIsInstance<WikiBlock.PluginBlock>().isEmpty())
        assertTrue(result.blocks.filterIsInstance<WikiBlock.DataTable>().isNotEmpty())
    }
}
