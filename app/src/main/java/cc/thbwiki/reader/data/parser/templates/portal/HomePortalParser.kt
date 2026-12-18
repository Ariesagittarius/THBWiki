package cc.thbwiki.reader.data.parser.templates.portal

import cc.thbwiki.reader.data.model.HomeDoujinItem
import cc.thbwiki.reader.data.model.HomeNewsItem
import cc.thbwiki.reader.data.model.HomeOfficialUpdate
import cc.thbwiki.reader.data.model.HomeOfficialWork
import cc.thbwiki.reader.data.model.HomePortalData
import cc.thbwiki.reader.data.parser.templates.TemplateParseContext
import org.jsoup.Jsoup

/**
 * Decoupled parser for THBWiki Main Page (首页) portal cards, doujin releases,
 * hot news, and recent official updates.
 */
object HomePortalParser {

    fun parse(html: String, ctx: TemplateParseContext): HomePortalData {
        if (html.isBlank()) return HomePortalData()
        val doc = Jsoup.parseBodyFragment(html)

        val officialWorks = doc.select(".game-item").mapNotNull { item ->
            val coverImg = item.selectFirst(".game-cover img")
            val coverUrl = coverImg?.let { ctx.extractBestImageUrl(it) }?.let { ctx.deriveFullImageUrl(it) }
            val titleAnchor = item.selectFirst(".game-title a[href], .game-info a[href], a[href]") ?: return@mapNotNull null
            val target = ctx.extractWikiTarget(titleAnchor) ?: return@mapNotNull null
            val title = titleAnchor.text().trim().ifBlank { target }
            val rawText = item.text().trim().removePrefix(title).trim()
            HomeOfficialWork(
                title = title,
                targetPage = target,
                coverUrl = coverUrl,
                summary = rawText.take(110)
            )
        }.distinctBy { it.targetPage }.take(8)

        val doujinItems = doc.select(".doujin-item").mapNotNull { item ->
            val coverImg = item.selectFirst(".doujin-item-cover img, img")
            val coverUrl = coverImg?.let { ctx.extractBestImageUrl(it) }
            val links = item.select("a[href]").filter { it.text().isNotBlank() }
            val titleA = links.firstOrNull() ?: return@mapNotNull null
            val target = ctx.extractWikiTarget(titleA) ?: return@mapNotNull null
            val title = titleA.text().trim()
            val circle = links.getOrNull(1)?.text()?.trim().orEmpty()
            HomeDoujinItem(
                title = title,
                targetPage = target,
                circle = circle,
                coverUrl = coverUrl
            )
        }.distinctBy { it.targetPage }.take(12)

        val hotNews = mutableListOf<HomeNewsItem>()
        val hotHeader = doc.select("h2, h3").firstOrNull { it.text().contains("近期热点") }
        val hotContainer = hotHeader?.nextElementSibling()
        hotContainer?.select("li")?.take(10)?.forEach { li ->
            val text = li.text().trim()
            val target = li.selectFirst("a[href]")?.let { ctx.extractWikiTarget(it) }
            if (text.isNotBlank()) {
                hotNews += HomeNewsItem(text = text, targetPage = target)
            }
        }

        val officialUpdates = mutableListOf<HomeOfficialUpdate>()
        val updHeader = doc.select("h2, h3").firstOrNull { it.text().contains("最近更新官方词条") }
        val updContainer = updHeader?.nextElementSibling()
        updContainer?.select("li")?.take(10)?.forEach { li ->
            val raw = li.text().trim()
            val tagMatch = Regex("^\\[([^\\]]+)]\\s*").find(raw)
            val tag = tagMatch?.groupValues?.getOrNull(1).orEmpty().ifBlank { "更新" }
            val a = li.selectFirst("a[href]")
            val target = a?.let { ctx.extractWikiTarget(it) } ?: return@forEach
            val title = a.text().trim().ifBlank { target }
            val note = raw.removePrefix(tagMatch?.value.orEmpty()).removePrefix(title).trimStart('，', ',', ' ')
            officialUpdates += HomeOfficialUpdate(
                tag = tag,
                title = title,
                targetPage = target,
                note = note
            )
        }

        return HomePortalData(
            officialWorks = officialWorks,
            doujinReleases = doujinItems,
            hotNews = hotNews,
            officialUpdates = officialUpdates
        )
    }
}
