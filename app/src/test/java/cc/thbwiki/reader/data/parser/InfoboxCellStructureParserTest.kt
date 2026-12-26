package cc.thbwiki.reader.data.parser

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Article
import androidx.compose.material.icons.rounded.AlternateEmail
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.ShoppingBag
import cc.thbwiki.reader.data.model.InfoboxCellContent
import cc.thbwiki.reader.data.model.InfoboxEndpoint
import cc.thbwiki.reader.data.model.InfoboxEndpointKind
import cc.thbwiki.reader.data.model.InfoboxGroupTone
import cc.thbwiki.reader.data.model.InfoboxRow
import cc.thbwiki.reader.data.model.WikiBlock
import cc.thbwiki.reader.data.model.WikiInlineSpan
import cc.thbwiki.reader.data.parser.templates.infobox.InfoboxSemanticRules
import cc.thbwiki.reader.ui.components.ExternalLinkExtractor
import cc.thbwiki.reader.ui.components.ExternalLinkTone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure JVM unit tests covering the 4-layer Infobox cell architecture:
 * - Layer 1: [InfoboxCellContent] / [InfoboxRow] backward compatibility
 * - Layer 2: [InfoboxSemanticRules] (group tones, `EMAIL_REGEX`, link/bracket-safe item splitting)
 *   and [ExternalLinkExtractor] (emails, explicit `preferredLabel`, readable bare-URL fallback)
 * - Layer 3: [cc.thbwiki.reader.data.parser.templates.infobox.InfoboxCellStructureParser] via
 *   [WikiHtmlParser.parseSync] on real `RD-Sounds` HTML, `<dl><dt><dd>`, generic nested 2-column
 *   tables, official store links, and block-level anti-gluing guardrails.
 */
class InfoboxCellStructureParserTest {

    @Test
    fun rdSoundsRealHtmlParsesGroupedAffiliationsOfficialSiteAndPersonalEndpoints() {
        val html = """
            <div class="mw-parser-output">
              <table class="infobox chara-info">
                <tbody>
                  <tr><th colspan="2">RD-Sounds</th></tr>
                  <tr>
                    <th>所属社团</th>
                    <td><b>当前</b><div style="margin-left:2em;"><a href="/凋叶棕">凋叶棕</a>、<a class="external text" href="http://www.feuille-morte.com/">Feuille-Morte</a></div><b>过往</b><div style="margin-left:2em;"><a href="/砂蒸しパンキャビン">砂蒸しパンキャビン</a>，<a href="/きらきら☆クッキー">きらきら☆クッキー</a></div></td>
                  </tr>
                  <tr>
                    <th>官网页面</th>
                    <td><a rel="nofollow" class="external free" href="http://www.rd-sounds.com/">http://www.rd-sounds.com/</a></td>
                  </tr>
                  <tr>
                    <th>个人页面</th>
                    <td><table border="0" cellpadding="0" style="border-spacing: 5px 0; margin-left: -5px;"><tbody>
                      <tr><td><b>Blog</b></td><td><a class="external free" href="http://rdsounds.blog.shinobi.jp">http://rdsounds.blog.shinobi.jp</a></td></tr>
                      <tr><td><b>Twitter</b></td><td><a class="external free" href="https://twitter.com/rdwithleaf">https://twitter.com/rdwithleaf</a></td></tr>
                      <tr><td><b>Soundcloud</b></td><td><a class="external free" href="https://soundcloud.com/withleaf">https://soundcloud.com/withleaf</a></td></tr>
                      <tr><td><b>Email</b></td><td>info@rd-sounds.com</td></tr>
                      <tr><td><b>Youtube</b></td><td><a class="external free" href="https://www.youtube.com/@rd-soundsofficial">https://www.youtube.com/@rd-soundsofficial</a></td></tr>
                    </tbody></table></td>
                  </tr>
                </tbody>
              </table>
            </div>
        """.trimIndent()

        val infobox = WikiHtmlParser.parseSync(html).blocks
            .filterIsInstance<WikiBlock.Infobox>()
            .single()
        assertEquals("RD-Sounds", infobox.title)
        assertEquals(3, infobox.rows.size)

        // 1. 所属社团 -> GroupedSections (ACTIVE + HISTORICAL)
        val circleRow = infobox.rows.first { it.label == "所属社团" }
        val grouped = circleRow.content as? InfoboxCellContent.GroupedSections
        assertNotNull("所属社团 should parse as GroupedSections", grouped)
        assertEquals(2, grouped!!.groups.size)

        val activeGroup = grouped.groups[0]
        assertEquals("当前", activeGroup.title)
        assertEquals(InfoboxGroupTone.ACTIVE, activeGroup.tone)
        assertEquals(2, activeGroup.items.size)
        val diaoYeZong = activeGroup.items[0].single() as WikiInlineSpan.Link
        assertEquals("凋叶棕", diaoYeZong.text)
        assertEquals("凋叶棕", diaoYeZong.targetPage)
        assertFalse(diaoYeZong.isExternal)
        val feuilleMorte = activeGroup.items[1].single() as WikiInlineSpan.Link
        assertEquals("Feuille-Morte", feuilleMorte.text)
        assertTrue(feuilleMorte.isExternal)
        assertEquals("http://www.feuille-morte.com/", feuilleMorte.externalUrl)

        val historicalGroup = grouped.groups[1]
        assertEquals("过往", historicalGroup.title)
        assertEquals(InfoboxGroupTone.HISTORICAL, historicalGroup.tone)
        assertEquals(2, historicalGroup.items.size)
        assertEquals("砂蒸しパンキャビン", (historicalGroup.items[0].single() as WikiInlineSpan.Link).text)
        assertEquals("きらきら☆クッキー", (historicalGroup.items[1].single() as WikiInlineSpan.Link).text)

        // Fallback spans remain searchable and properly separated with newlines (never glued)
        val circleFallback = flattenText(circleRow.valueSpans)
        assertTrue(circleFallback.contains("当前\n凋叶棕、Feuille-Morte"))
        assertTrue(circleFallback.contains("过往\n砂蒸しパンキャビン、きらきら☆クッキー"))

        // 2. 官网页面 -> EndpointChips with clean domain label
        val siteRow = infobox.rows.first { it.label == "官网页面" }
        val siteContent = siteRow.content as? InfoboxCellContent.EndpointChips
        assertNotNull("官网页面 should parse as EndpointChips", siteContent)
        assertEquals(1, siteContent!!.endpoints.size)
        assertEquals("http://www.rd-sounds.com/", siteContent.endpoints[0].target)
        assertEquals(InfoboxEndpointKind.URL, siteContent.endpoints[0].kind)
        assertEquals("", siteContent.endpoints[0].label)

        val parsedSiteChip = ExternalLinkExtractor.fromEndpoint(siteContent.endpoints[0])
        assertEquals("rd-sounds.com", parsedSiteChip.label)
        assertFalse(parsedSiteChip.label.contains("http://"))
        assertEquals(Icons.Rounded.Public, parsedSiteChip.icon)
        assertEquals(ExternalLinkTone.PRIMARY, parsedSiteChip.tone)

        // 3. 个人页面 -> Nested 2-col pure-endpoint table promoted to EndpointChips
        val personalRow = infobox.rows.first { it.label == "个人页面" }
        val personalContent = personalRow.content as? InfoboxCellContent.EndpointChips
        assertNotNull("个人页面 nested endpoint table should promote to EndpointChips", personalContent)
        assertEquals(5, personalContent!!.endpoints.size)

        assertEquals(
            listOf(
                InfoboxEndpoint("Blog", "http://rdsounds.blog.shinobi.jp", InfoboxEndpointKind.URL),
                InfoboxEndpoint("Twitter", "https://twitter.com/rdwithleaf", InfoboxEndpointKind.URL),
                InfoboxEndpoint("Soundcloud", "https://soundcloud.com/withleaf", InfoboxEndpointKind.URL),
                InfoboxEndpoint("Email", "info@rd-sounds.com", InfoboxEndpointKind.EMAIL),
                InfoboxEndpoint("Youtube", "https://www.youtube.com/@rd-soundsofficial", InfoboxEndpointKind.URL)
            ),
            personalContent.endpoints
        )

        val personalChips = ExternalLinkExtractor.fromEndpoints(personalContent.endpoints)
        assertEquals(listOf("Blog", "Twitter", "Soundcloud", "Email", "Youtube"), personalChips.map { it.label })

        // Verify platform icons, tones, and mailto/copyText semantics
        assertEquals(Icons.AutoMirrored.Rounded.Article, personalChips[0].icon)
        assertEquals(Icons.Rounded.AlternateEmail, personalChips[1].icon)
        assertEquals(ExternalLinkTone.SECONDARY, personalChips[1].tone)
        assertEquals(Icons.Rounded.MusicNote, personalChips[2].icon)
        assertEquals(ExternalLinkTone.TERTIARY, personalChips[2].tone)

        val emailChip = personalChips[3]
        assertTrue(emailChip.isEmail)
        assertEquals("mailto:info@rd-sounds.com", emailChip.url)
        assertEquals("info@rd-sounds.com", emailChip.copyText)
        assertEquals(Icons.Rounded.Email, emailChip.icon)

        assertEquals(Icons.Rounded.PlayCircle, personalChips[4].icon)
        assertEquals(ExternalLinkTone.SECONDARY, personalChips[4].tone)
    }

    @Test
    fun officialStoreLinksAndShortNotesProduceEndpointChipsWhileLongProseStaysRich() {
        val html = """
            <div class="mw-parser-output">
              <table class="infobox">
                <tbody>
                  <tr><th colspan="2">东方红魔乡</th></tr>
                  <tr>
                    <th>官方通贩</th>
                    <td><a class="external text" href="https://store.steampowered.com/app/12345">Steam（新典）</a>、<a class="external text" href="https://booth.pm/items/999">BOOTH</a></td>
                  </tr>
                  <tr>
                    <th>官网页面</th>
                    <td><a class="external free" href="http://www.rd-sounds.com/">http://www.rd-sounds.com/</a> 官网</td>
                  </tr>
                  <tr>
                    <th>备注</th>
                    <td>本作首次公开于博丽神社例大祭，更多开发访谈与修订勘误记录请查阅<a class="external text" href="https://example.com/notes">官方开发笔记</a>页面。</td>
                  </tr>
                </tbody>
              </table>
            </div>
        """.trimIndent()

        val infobox = WikiHtmlParser.parseSync(html).blocks
            .filterIsInstance<WikiBlock.Infobox>()
            .single()

        // 官方通贩
        val storeContent = infobox.rows[0].content as InfoboxCellContent.EndpointChips
        assertEquals(2, storeContent.endpoints.size)
        val storeChips = ExternalLinkExtractor.fromEndpoints(storeContent.endpoints)
        assertEquals("Steam（新典）", storeChips[0].label)
        assertEquals(Icons.Rounded.ShoppingBag, storeChips[0].icon)
        assertEquals(ExternalLinkTone.TERTIARY, storeChips[0].tone)
        assertEquals("BOOTH", storeChips[1].label)

        // 官网页面 with short note
        val siteWithNote = infobox.rows[1].content as InfoboxCellContent.EndpointChips
        assertEquals(1, siteWithNote.endpoints.size)
        assertEquals("官网", flattenText(siteWithNote.trailingSpans))

        // Long prose stays Rich
        assertTrue(infobox.rows[2].content is InfoboxCellContent.Rich)
    }

    @Test
    fun nonEndpointNestedTwoColumnTableProducesNestedKeyValuesWithPerRowEndpoints() {
        val html = """
            <div class="mw-parser-output">
              <table class="infobox">
                <tbody>
                  <tr><th colspan="2">专辑规格</th></tr>
                  <tr>
                    <th>版本信息</th>
                    <td><table border="0"><tbody>
                      <tr><td><b>通常版</b></td><td>2024年5月3日（1500JPY）</td></tr>
                      <tr><td><b>限定版</b></td><td>2024年5月3日（2500JPY，附带小册子）</td></tr>
                      <tr><td><b>特设页</b></td><td><a class="external free" href="https://example.org/album">https://example.org/album</a></td></tr>
                      <tr><td><b>联络</b></td><td>staff@example.org</td></tr>
                    </tbody></table></td>
                  </tr>
                </tbody>
              </table>
            </div>
        """.trimIndent()

        val infobox = WikiHtmlParser.parseSync(html).blocks
            .filterIsInstance<WikiBlock.Infobox>()
            .single()

        val nested = infobox.rows.single().content as? InfoboxCellContent.NestedKeyValues
        assertNotNull("Mixed nested 2-column table should produce NestedKeyValues", nested)
        assertEquals(4, nested!!.entries.size)

        assertEquals("通常版", nested.entries[0].key)
        assertEquals("2024年5月3日（1500JPY）", flattenText(nested.entries[0].valueSpans))
        assertTrue(nested.entries[0].endpoints.isEmpty())

        assertEquals("限定版", nested.entries[1].key)
        assertTrue(flattenText(nested.entries[1].valueSpans).contains("2500JPY"))
        assertTrue(nested.entries[1].endpoints.isEmpty())

        assertEquals("特设页", nested.entries[2].key)
        assertEquals(1, nested.entries[2].endpoints.size)
        assertEquals("https://example.org/album", nested.entries[2].endpoints[0].target)
        assertEquals(InfoboxEndpointKind.URL, nested.entries[2].endpoints[0].kind)

        assertEquals("联络", nested.entries[3].key)
        assertEquals(1, nested.entries[3].endpoints.size)
        assertEquals("staff@example.org", nested.entries[3].endpoints[0].target)
        assertEquals(InfoboxEndpointKind.EMAIL, nested.entries[3].endpoints[0].kind)
        // Inside NestedKeyValues, left column already shows key, so email chip displays email itself
        val emailChip = ExternalLinkExtractor.fromEndpoint(nested.entries[3].endpoints[0])
        assertEquals("staff@example.org", emailChip.label)
        assertEquals("mailto:staff@example.org", emailChip.url)
        assertEquals("staff@example.org", emailChip.copyText)
    }

    @Test
    fun definitionListGroupedCellAssignsSemanticTonesAndPreservesAtomicLinksAndParentheses() {
        val html = """
            <div class="mw-parser-output">
              <table class="infobox">
                <tbody>
                  <tr><th colspan="2">创作者信息</th></tr>
                  <tr>
                    <th>社团履历</th>
                    <td>
                      <dl>
                        <dt>现役</dt>
                        <dd><a href="/Color&amp;Color+">Color&amp;Color+</a>、<a href="/A,_B">A, B</a></dd>
                        <dt>已解散</dt>
                        <dd><a href="/旧社团" class="new">旧社团</a></dd>
                        <dt>特别企划</dt>
                        <dd><a href="/企划甲">企划甲</a>（主催、编曲）、<a href="/企划乙">企划乙</a></dd>
                      </dl>
                    </td>
                  </tr>
                </tbody>
              </table>
            </div>
        """.trimIndent()

        val infobox = WikiHtmlParser.parseSync(html).blocks
            .filterIsInstance<WikiBlock.Infobox>()
            .single()

        val grouped = infobox.rows.single().content as? InfoboxCellContent.GroupedSections
        assertNotNull("<dl><dt><dd> cell should produce GroupedSections", grouped)
        assertEquals(3, grouped!!.groups.size)

        // Group 1: ACTIVE + atomic links containing '&' and ','
        assertEquals("现役", grouped.groups[0].title)
        assertEquals(InfoboxGroupTone.ACTIVE, grouped.groups[0].tone)
        assertEquals(2, grouped.groups[0].items.size)
        assertEquals("Color&Color+", (grouped.groups[0].items[0].single() as WikiInlineSpan.Link).text)
        assertEquals("A, B", (grouped.groups[0].items[1].single() as WikiInlineSpan.Link).text)

        // Group 2: HISTORICAL + red-link preserved
        assertEquals("已解散", grouped.groups[1].title)
        assertEquals(InfoboxGroupTone.HISTORICAL, grouped.groups[1].tone)
        val redLink = grouped.groups[1].items.single().single() as WikiInlineSpan.Link
        assertEquals("旧社团", redLink.text)
        assertTrue(redLink.isRedLink)

        // Group 3: NEUTRAL + comma inside parentheses does NOT split entity
        assertEquals("特别企划", grouped.groups[2].title)
        assertEquals(InfoboxGroupTone.NEUTRAL, grouped.groups[2].tone)
        assertEquals(2, grouped.groups[2].items.size)
        assertEquals("企划甲（主催、编曲）", flattenText(grouped.groups[2].items[0]))
        assertEquals("企划乙", flattenText(grouped.groups[2].items[1]))
    }

    @Test
    fun semanticRulesCoverToneRegexEmailRegexAndLegacyExtractorCompatibility() {
        // Tone regex coverage
        for (active in listOf("当前", "现役", "在籍", "现属", "主要", "目前", "当前所属")) {
            assertEquals("Expected ACTIVE for $active", InfoboxGroupTone.ACTIVE, InfoboxSemanticRules.classifyGroupTone(active))
        }
        for (hist in listOf("过往", "曾属", "前任", "历史", "曾用", "已解散", "曾经", "过往社团")) {
            assertEquals("Expected HISTORICAL for $hist", InfoboxGroupTone.HISTORICAL, InfoboxSemanticRules.classifyGroupTone(hist))
        }
        for (neutral in listOf("特邀", "合作", "2020年", "其他")) {
            assertEquals("Expected NEUTRAL for $neutral", InfoboxGroupTone.NEUTRAL, InfoboxSemanticRules.classifyGroupTone(neutral))
        }

        // EMAIL_REGEX & extractEmail coverage
        assertTrue(InfoboxSemanticRules.EMAIL_REGEX.matches("info@rd-sounds.com"))
        assertTrue(InfoboxSemanticRules.EMAIL_REGEX.matches("user.name+tag_1@sub.domain.co.jp"))
        assertFalse(InfoboxSemanticRules.EMAIL_REGEX.matches("info@localhost"))
        assertFalse(InfoboxSemanticRules.EMAIL_REGEX.matches("@rd-sounds.com"))
        assertFalse(InfoboxSemanticRules.EMAIL_REGEX.matches("https://twitter.com/@rdwithleaf"))
        assertEquals("info@rd-sounds.com", InfoboxSemanticRules.extractEmail("mailto:info@rd-sounds.com?subject=Hi"))
        assertNull(InfoboxSemanticRules.extractEmail("普通文本"))

        // Backward compatibility of ExternalLinkExtractor.extractFromValues (ArticleScreen / UserProfileScreen)
        val smwResult = ExternalLinkExtractor.extractFromValues(
            values = listOf(
                "https://twitter.com/rdwithleaf",
                "https://soundcloud.com/withleaf（试听）",
                "info@rd-sounds.com",
                "额外说明文字"
            )
        )
        assertEquals(3, smwResult.links.size)
        assertEquals("X · @rdwithleaf", smwResult.links[0].label)
        assertEquals("SoundCloud · 试听", smwResult.links[1].label)
        assertTrue(smwResult.links[2].isEmail)
        assertEquals("mailto:info@rd-sounds.com", smwResult.links[2].url)
        assertEquals("info@rd-sounds.com", smwResult.links[2].copyText)
        assertEquals("额外说明文字", smwResult.remainingText)
    }

    @Test
    fun antiGluingGuardrailSeparatesBlockLevelChildrenInRichFallbackCells() {
        val html = """
            <div class="mw-parser-output">
              <table class="infobox">
                <tbody>
                  <tr><th colspan="2">防黏连测试</th></tr>
                  <tr>
                    <th>多行Div</th>
                    <td><div>第一行</div><div>第二行</div></td>
                  </tr>
                  <tr>
                    <th>段落混合</th>
                    <td><p>段落甲</p><p>段落乙</p>尾随说明</td>
                  </tr>
                  <tr>
                    <th>列表项</th>
                    <td><ul><li>条目一</li><li>条目二</li></ul></td>
                  </tr>
                  <tr>
                    <th>三列嵌套表</th>
                    <td><table><tbody>
                      <tr><td>版本</td><td>日期</td><td>价格</td></tr>
                      <tr><td>初版</td><td>2020</td><td>1000</td></tr>
                    </tbody></table></td>
                  </tr>
                  <tr>
                    <th>内联块</th>
                    <td><div style="display:inline-block;">标签</div>同行文本</td>
                  </tr>
                </tbody>
              </table>
            </div>
        """.trimIndent()

        val infobox = WikiHtmlParser.parseSync(html).blocks
            .filterIsInstance<WikiBlock.Infobox>()
            .single()

        val multiDiv = infobox.rows[0].content as InfoboxCellContent.Rich
        assertEquals("第一行\n第二行", flattenText(multiDiv.spans))

        val mixedP = infobox.rows[1].content as InfoboxCellContent.Rich
        assertEquals("段落甲\n段落乙\n尾随说明", flattenText(mixedP.spans))

        val listCell = infobox.rows[2].content as InfoboxCellContent.Rich
        assertEquals("条目一\n条目二", flattenText(listCell.spans))

        val threeColTable = infobox.rows[3].content as InfoboxCellContent.Rich
        val tableText = flattenText(threeColTable.spans)
        assertTrue("3-col nested table rows should be newline separated: $tableText", tableText.contains("\n"))
        assertEquals("版本  日期  价格\n初版  2020  1000", tableText)

        val inlineBlock = infobox.rows[4].content as InfoboxCellContent.Rich
        assertEquals("标签同行文本", flattenText(inlineBlock.spans))
    }

    @Test
    fun infoboxRowConstructorRemainsBackwardCompatible() {
        val spans = listOf(WikiInlineSpan.Text("人类"))
        val row = InfoboxRow(label = "种族", valueSpans = spans)
        assertEquals(InfoboxCellContent.Rich(spans), row.content)
        assertFalse(row.isSectionHeader)
        assertTrue(row.valueBlocks.isEmpty())
    }

    private fun flattenText(spans: List<WikiInlineSpan>): String = buildString {
        for (span in spans) {
            when (span) {
                is WikiInlineSpan.Text -> append(span.text)
                is WikiInlineSpan.Link -> append(span.text)
                is WikiInlineSpan.Ruby -> append(span.base)
                is WikiInlineSpan.Heimu -> append(span.text)
                is WikiInlineSpan.KeyCap -> append(span.text)
                is WikiInlineSpan.Tooltip -> append(span.text)
                else -> Unit
            }
        }
    }
}
