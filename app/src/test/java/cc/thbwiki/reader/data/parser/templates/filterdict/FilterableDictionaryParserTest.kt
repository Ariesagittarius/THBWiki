package cc.thbwiki.reader.data.parser.templates.filterdict

import cc.thbwiki.reader.data.model.WikiBlock
import cc.thbwiki.reader.data.parser.WikiHtmlParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure JVM unit tests for Family B (Filterable Dictionary: `捏他列表` & `东方CP列表`),
 * verified against real HTML DOM structures captured from `thwiki.cc`.
 */
class FilterableDictionaryParserTest {

    @Test
    fun netaDirectoryParsesMultiDimensionFilterTreeCardsWarningsFootnotesAndPreservesSurroundingContent() {
        val html = """
            <div class="mw-parser-output">
              <p>本页面按照拼音顺序来列出各个<a href="/%E6%8D%8F%E4%BB%96">捏他</a>。</p>
              <table class="navbox" id="filter">
                <thead><tr><th colspan="2">点击展开折叠筛选</th></tr></thead>
                <tbody>
                  <tr><td colspan="2" class="navbox-abovebelow"><b>作品标签（点击展开折叠）</b></td></tr>
                  <tr><td class="navbox-group">整数作 </td><td class="navbox-list"><a href="/index.php?title=%E6%8D%8F%E4%BB%96%E5%88%97%E8%A1%A8&amp;tag=东方红魔乡#filter">东方红魔乡</a> &#8226; <a href="/index.php?title=%E6%8D%8F%E4%BB%96%E5%88%97%E8%A1%A8&amp;tag=东方妖妖梦#filter">东方妖妖梦</a></td></tr>
                  <tr><td colspan="2" class="navbox-abovebelow"><b>角色标签（点击展开折叠）</b></td></tr>
                  <tr><td class="navbox-group">东方红魔乡 </td><td class="navbox-list"><a href="/index.php?title=%E6%8D%8F%E4%BB%96%E5%88%97%E8%A1%A8&amp;tag=冴月麟#filter">冴月麟</a> &#8226; <a href="/index.php?title=%E6%8D%8F%E4%BB%96%E5%88%97%E8%A1%A8&amp;tag=蕾米莉亚·斯卡蕾特#filter">蕾米莉亚·斯卡蕾特</a></td></tr>
                  <tr><td class="navbox-group">东方妖妖梦 </td><td class="navbox-list"><a href="/index.php?title=%E6%8D%8F%E4%BB%96%E5%88%97%E8%A1%A8&amp;tag=八云紫#filter">八云紫</a></td></tr>
                  <tr><td colspan="2" class="navbox-abovebelow"><b>其他标签</b></td></tr>
                  <tr><td class="navbox-group">自定义标签 </td><td class="navbox-list"><a href="/index.php?title=%E6%8D%8F%E4%BB%96%E5%88%97%E8%A1%A8&amp;tag=谐音#filter">谐音</a></td></tr>
                </tbody>
              </table>
              <ul><li>本列表共有 3 条捏他</li></ul>
              <h2><span class="mw-headline" id="列表">列表</span></h2>
              <h3><span class="mw-headline" id="A">A</span></h3>
              <div class="neta-card" id="阿卡麟">
                <div class="neta-body">
                  <div class="neta-title">阿卡麟</div>
                  <div class="neta-content"><p>指<a href="/%E5%86%B4%E6%9C%88%E9%BA%9F">冴月麟</a>，衍生出此梗<sup class="reference" id="cite_ref-1"><a href="#cite_note-1">[1]</a></sup>。</p></div>
                </div>
                <div class="neta-footer">
                  <a href="/index.php?title=%E6%8D%8F%E4%BB%96%E5%88%97%E8%A1%A8&amp;tag=%E5%86%B4%E6%9C%88%E9%BA%9F#filter">#冴月麟</a>
                  <a href="/index.php?title=%E6%8D%8F%E4%BB%96%E5%88%97%E8%A1%A8&amp;tag=%E8%B0%90%E9%9F%B3#filter">#谐音</a>
                </div>
              </div>
              <h3><span class="mw-headline" id="B">B</span></h3>
              <div class="neta-card" id="BBA">
                <div class="neta-body">
                  <div class="neta-title">BBA<span class="neta-warning">（建议谨慎使用）</span></div>
                  <div class="neta-content"><p>常用于形容<a href="/%E5%85%AB%E4%BA%91%E7%B4%AB">八云紫</a>。</p></div>
                </div>
                <div class="neta-footer">
                  <a href="/index.php?title=%E6%8D%8F%E4%BB%96%E5%88%97%E8%A1%A8&amp;tag=%E5%85%AB%E4%BA%91%E7%B4%AB#filter">#八云紫</a>
                  <a href="/index.php?title=%E6%8D%8F%E4%BB%96%E5%88%97%E8%A1%A8&amp;tag=%E4%B8%9C%E6%96%B9%E5%A6%96%E5%A6%96%E6%A2%A6#filter">#东方妖妖梦</a>
                </div>
              </div>
              <div class="neta-card" id="抱头蹲防">
                <div class="neta-body">
                  <div class="neta-title">抱头蹲防</div>
                  <div class="neta-content"><p>指<a href="/%E8%95%BE%E7%B1%B3%E8%8E%89%E4%BA%9A">蕾米莉亚</a>的蹲防姿势。</p></div>
                </div>
                <div class="neta-footer">
                  <a href="/index.php?title=%E6%8D%8F%E4%BB%96%E5%88%97%E8%A1%A8&amp;tag=%E8%95%BE%E7%B1%B3%E8%8E%89%E4%BA%9A%C2%B7%E6%96%AF%E5%8D%A1%E8%95%BE%E7%89%B9#filter">#蕾米莉亚·斯卡蕾特</a>
                  <a href="/index.php?title=%E6%8D%8F%E4%BB%96%E5%88%97%E8%A1%A8&amp;tag=%E4%B8%9C%E6%96%B9%E7%BA%A2%E9%AD%94%E4%B9%A1#filter">#东方红魔乡</a>
                </div>
              </div>
              <h2><span class="mw-headline" id="注释">注释</span></h2>
              <div class="mw-references-wrap"><ol class="references"><li id="cite_note-1"><span class="mw-cite-backlink">↑</span> <span class="reference-text">捏他来源注记</span></li></ol></div>
            </div>
        """.trimIndent()

        val result = WikiHtmlParser.parseSync(html, queryParams = mapOf("tag" to "冴月麟"))

        // Prefix intro paragraph and trailing 注释 section + footnote are preserved
        assertTrue(result.leadBlocks.any { it is WikiBlock.Paragraph })
        assertEquals(1, result.footnotes.size)
        assertEquals("捏他来源注记", result.footnotes["cite_note-1"]?.text)
        assertTrue(result.sections.any { it.section.title == "注释" })

        val plugin = result.blocks.filterIsInstance<WikiBlock.PluginBlock>().singleOrNull()
        assertNotNull("Expected FilterDictionary PluginBlock", plugin)
        assertEquals(FilterDictionaryPlugin.PLUGIN_ID, plugin!!.pluginId)

        val dict = plugin.payload as FilterDictionaryData
        assertEquals(FilterDictionaryKind.NETA, dict.kind)
        assertEquals(listOf("冴月麟"), dict.initialSelectedTags)
        assertEquals(listOf(FilterTagCategory.WORK, FilterTagCategory.CHARACTER, FilterTagCategory.OTHER), dict.availableCategories)
        assertEquals(listOf("A", "B"), dict.sectionTabs.map { it.label })
        assertEquals(3, dict.entries.size)

        // Warning extracted cleanly out of `.neta-title`
        val bba = dict.entries[1]
        assertEquals("BBA", bba.title)
        assertEquals("建议谨慎使用", bba.warningText)
        assertEquals("B", bba.sectionKey)
        assertEquals(FilterTagCategory.CHARACTER, bba.tags[0].category)
        assertEquals("八云紫", bba.tags[0].targetPage)
        assertEquals(FilterTagCategory.WORK, bba.tags[1].category)

        // Local filtering: AND vs OR + keyword + letter section
        assertEquals(1, dict.filterEntries(selectedTags = setOf("冴月麟", "谐音"), matchMode = FilterMatchMode.AND).size)
        assertEquals(2, dict.filterEntries(selectedTags = setOf("冴月麟", "八云紫"), matchMode = FilterMatchMode.OR).size)
        assertEquals(0, dict.filterEntries(selectedTags = setOf("冴月麟", "八云紫"), matchMode = FilterMatchMode.AND).size)
        assertEquals(2, dict.filterEntries(sectionKey = "B").size)
        assertEquals(1, dict.filterEntries(query = "蹲防").size)
    }

    @Test
    fun cpDirectoryParsesBothDualAndMultiCpTablesWithSwappedHeadersAndOptionalMembers() {
        val html = """
            <div class="mw-parser-output">
              <p>本列表收录角色之间的 CP 组合。</p>
              <table class="navbox" id="filter">
                <thead><tr><th colspan="2">点击展开折叠角色筛选</th></tr></thead>
                <tbody>
                  <tr><td class="navbox-group">主角二人组 </td><td class="navbox-list"><a href="/index.php?title=%E4%B8%9C%E6%96%B9CP%E5%88%97%E8%A1%A8&amp;char=博丽灵梦#filter">博丽灵梦</a> &#8226; <a href="/index.php?title=%E4%B8%9C%E6%96%B9CP%E5%88%97%E8%A1%A8&amp;char=雾雨魔理沙#filter">雾雨魔理沙</a></td></tr>
                  <tr><td class="navbox-group">东方红魔乡 </td><td class="navbox-list"><a href="/index.php?title=%E4%B8%9C%E6%96%B9CP%E5%88%97%E8%A1%A8&amp;char=十六夜咲夜#filter">十六夜咲夜</a></td></tr>
                  <tr><td class="navbox-group">东方妖妖梦 </td><td class="navbox-list"><a href="/index.php?title=%E4%B8%9C%E6%96%B9CP%E5%88%97%E8%A1%A8&amp;char=魂魄妖梦#filter">魂魄妖梦</a></td></tr>
                </tbody>
              </table>
              <h2><span class="mw-headline" id="双人CP">双人CP</span></h2>
              <ul><li>本列表共有 1 对CP</li></ul>
              <table class="wikitable sortable">
                <tbody>
                  <tr><th>角色</th><th>名称</th><th>来源</th><th>简介</th></tr>
                  <tr>
                    <td><a href="/%E5%8D%9A%E4%B8%BD%E7%81%B5%E6%A2%A6" title="博丽灵梦">博丽灵梦</a><br /><a href="/%E9%9B%BE%E9%9B%A8%E9%AD%94%E7%90%86%E6%B2%99" title="雾雨魔理沙">雾雨魔理沙</a></td>
                    <td>主角组<br />灵魔组（レイマリ）<br />魔灵组（マリレイ）</td>
                    <td><div class="poem"><p>两人同为东方Project主角。</p></div></td>
                    <td><div class="poem"><p>二创日常。<br />tag：僕の見つけた真実はレイマリ<small>（灵魔是在下所见之真实）</small></p></div></td>
                  </tr>
                </tbody>
              </table>
              <h2><span class="mw-headline" id="多人CP">多人CP</span></h2>
              <ul><li>本列表共有 1 对CP</li></ul>
              <table class="wikitable sortable">
                <tbody>
                  <tr><th>名称</th><th>成员</th><th>来源</th><th>简介</th></tr>
                  <tr>
                    <td>人类自机组（人間自機組）<br />城管组</td>
                    <td><a href="/%E5%8D%9A%E4%B8%BD%E7%81%B5%E6%A2%A6">博丽灵梦</a>、<a href="/%E9%9B%BE%E9%9B%A8%E9%AD%94%E7%90%86%E6%B2%99">雾雨魔理沙</a>、<a href="/%E5%8D%81%E5%85%AD%E5%A4%9C%E5%92%B2%E5%A4%9C">十六夜咲夜</a>、<i><a href="/%E9%AD%82%E9%AD%84%E5%A6%96%E6%A2%A6">魂魄妖梦</a></i></td>
                    <td><div class="poem"><p>多次担任自机的人类角色。</p></div></td>
                    <td><div class="poem"><p>妖梦为半人半灵。</p></div></td>
                  </tr>
                </tbody>
              </table>
              <h2><span class="mw-headline" id="外部链接">外部链接</span></h2>
              <ul><li><a class="external text" href="https://dic.pixiv.net/a/test">Pixiv</a></li></ul>
            </div>
        """.trimIndent()

        val result = WikiHtmlParser.parseSync(html, queryParams = mapOf("char" to "博丽灵梦"))
        assertTrue(result.sections.any { it.section.title == "外部链接" })

        val plugin = result.blocks.filterIsInstance<WikiBlock.PluginBlock>().singleOrNull()
        assertNotNull(plugin)
        val dict = plugin!!.payload as FilterDictionaryData
        assertEquals(FilterDictionaryKind.CP, dict.kind)
        assertEquals(listOf("博丽灵梦"), dict.initialSelectedTags)
        assertEquals(listOf("双人CP", "多人CP"), dict.sectionTabs.map { it.label })
        assertEquals(2, dict.entries.size)

        val reimari = dict.entries[0]
        assertEquals("主角组", reimari.title)
        assertEquals(listOf("灵魔组（レイマリ）", "魔灵组（マリレイ）"), reimari.aliases)
        assertEquals("双人CP", reimari.sectionKey)
        assertEquals(listOf("博丽灵梦", "雾雨魔理沙"), reimari.tags.map { it.label })
        assertTrue(reimari.originBlocks.isNotEmpty())
        assertTrue(reimari.bodyBlocks.isNotEmpty())
        assertTrue(reimari.extraBadges.any { it.contains("レイマリ") })

        val multi = dict.entries[1]
        assertEquals("人类自机组（人間自機組）", multi.title)
        assertEquals(listOf("城管组"), multi.aliases)
        assertEquals("多人CP", multi.sectionKey)
        assertEquals(4, multi.tags.size)
        assertFalse(multi.tags[0].isOptional)
        assertTrue("Italicized member 魂魄妖梦 should be marked optional", multi.tags[3].isOptional)

        // Multi-character AND filter isolates 多人CP when selecting 博丽灵梦 + 十六夜咲夜
        val hits = dict.filterEntries(selectedTags = setOf("博丽灵梦", "十六夜咲夜"), matchMode = FilterMatchMode.AND)
        assertEquals(1, hits.size)
        assertEquals("人类自机组（人間自機組）", hits.single().title)
    }

    @Test
    fun standaloneSingleNetaCardWithoutFilterTableFallsBackToNormalNetaCardParser() {
        val html = """
            <div class="mw-parser-output">
              <div class="neta-card" id="测试梗">
                <div class="neta-body">
                  <div class="neta-title">测试梗</div>
                  <div class="neta-content"><p>仅用于单卡片演示。</p></div>
                </div>
              </div>
            </div>
        """.trimIndent()
        val result = WikiHtmlParser.parseSync(html)
        assertTrue(result.blocks.filterIsInstance<WikiBlock.PluginBlock>().isEmpty())
        assertTrue(result.blocks.filterIsInstance<WikiBlock.Collapsible>().isNotEmpty())
    }
}
