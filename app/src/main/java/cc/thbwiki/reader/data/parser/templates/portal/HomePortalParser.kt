package cc.thbwiki.reader.data.parser.templates.portal

import cc.thbwiki.reader.data.model.HomeBannerSlide
import cc.thbwiki.reader.data.model.HomeDoujinItem
import cc.thbwiki.reader.data.model.HomeNewsItem
import cc.thbwiki.reader.data.model.HomeOfficialUpdate
import cc.thbwiki.reader.data.model.HomeOfficialWork
import cc.thbwiki.reader.data.model.HomePortalData
import cc.thbwiki.reader.data.network.ThbWikiSiteConfig
import cc.thbwiki.reader.data.parser.templates.TemplateContract
import cc.thbwiki.reader.data.parser.templates.TemplateParseContext
import cc.thbwiki.reader.data.settings.ThbContentRatingHtmlPreprocessor
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import java.net.URLDecoder
import java.util.Calendar

/**
 * Decoupled dual-channel parser for THBWiki Main Page (首页) portal cards, event banners
 * (`模板:轮播` / `.swiper-slide`), doujin releases, hot news, and recent official updates:
 * - **Pass 1 (Contract-first)**: `.template-home-hot-news` & `.template-home-official-updates`.
 * - **Pass 2 (MW 1.39 & MW 1.47 `.mw-heading` compatible)**: heading text lookup + sibling body.
 */
object HomePortalParser {

    private val fullDateRegex = Regex("(\\d{4})[-/.](\\d{1,2})[-/.](\\d{1,2})")
    private val monthDayRegex = Regex("(?<!\\d)(\\d{1,2})[-/.](\\d{1,2})(?!\\d)")

    fun parse(
        html: String,
        ctx: TemplateParseContext,
        todayYmd: Int = currentLocalYmd()
    ): HomePortalData {
        if (html.isBlank()) return HomePortalData()
        val doc = Jsoup.parseBodyFragment(ThbContentRatingHtmlPreprocessor.preprocess(html))

        val banners = parseBanners(doc, ctx, todayYmd)

        val officialWorks = doc.select(".game-item").mapNotNull { item ->
            val coverImg = item.selectFirst(".game-cover img")
            val coverUrl = coverImg?.let { ctx.extractBestImageUrl(it) }?.let { ctx.deriveFullImageUrl(it) }
            val titleAnchor = item.select(".game-title a[href], .game-info a[href]")
                .firstOrNull { !it.isCoverOrUploadRedlink() && it.text().isNotBlank() }
                ?: item.select("a[href]")
                    .firstOrNull { !it.isCoverOrUploadRedlink() && it.text().isNotBlank() }
                ?: return@mapNotNull null
            val target = ctx.extractWikiTarget(titleAnchor) ?: return@mapNotNull null
            val title = titleAnchor.text().trim().ifBlank { target }
            val infoText = item.selectFirst(".game-info")?.text()?.trim()
                ?: item.text().trim()
            val rawText = infoText.removePrefix(title).trim()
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
            val fallbackLinks = item.select("a[href]")
                .filter { !it.isCoverOrUploadRedlink() && it.text().isNotBlank() }
            val titleA = item.selectFirst(".doujin-item-title a[href]")
                ?.takeUnless { it.isCoverOrUploadRedlink() }
                ?: fallbackLinks.firstOrNull()
                ?: return@mapNotNull null
            val target = ctx.extractWikiTarget(titleA) ?: return@mapNotNull null
            val title = titleA.text().trim().ifBlank { target }
            val circle = item.selectFirst(".doujin-item-circle a[href]")
                ?.takeUnless { it.isCoverOrUploadRedlink() }
                ?.text()?.trim()
                ?.takeIf { it.isNotBlank() }
                ?: item.selectFirst(".doujin-item-circle")?.text()?.trim()?.takeIf { it.isNotBlank() }
                ?: fallbackLinks.firstOrNull { it != titleA }?.text()?.trim().orEmpty()
            val itemRating = ThbContentRatingHtmlPreprocessor.extractContentRating(coverImg)
                .takeIf { it.isRestricted }
                ?: ThbContentRatingHtmlPreprocessor.extractContentRating(item)
                    .takeIf { it.isRestricted }
                ?: ThbContentRatingHtmlPreprocessor.extractRatingFromText(item.text())
            HomeDoujinItem(
                title = title,
                targetPage = target,
                circle = circle,
                coverUrl = coverUrl,
                contentRating = itemRating
            )
        }.distinctBy { it.targetPage }.take(12)

        val hotNews = mutableListOf<HomeNewsItem>()
        val hotContainer = doc.selectFirst(".${TemplateContract.CLASS_HOME_HOT_NEWS}")
            ?: findSectionBodyAfterHeading(doc.select("h2, h3").firstOrNull { it.text().contains("近期热点") })
        hotContainer?.select("li")?.take(10)?.forEach { li ->
            val text = li.text().trim()
            val target = li.selectFirst("a[href]")?.let { ctx.extractWikiTarget(it) }
            if (text.isNotBlank()) {
                hotNews += HomeNewsItem(text = text, targetPage = target)
            }
        }

        val officialUpdates = mutableListOf<HomeOfficialUpdate>()
        val updContainer = doc.selectFirst(".${TemplateContract.CLASS_HOME_OFFICIAL_UPDATES}")
            ?: findSectionBodyAfterHeading(doc.select("h2, h3").firstOrNull { it.text().contains("最近更新官方词条") })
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
            banners = banners,
            officialWorks = officialWorks,
            doujinReleases = doujinItems,
            hotNews = hotNews,
            officialUpdates = officialUpdates
        )
    }

    private fun Element.isCoverOrUploadRedlink(): Boolean {
        if (closest(".doujin-item-cover, .game-cover") != null) return true
        val href = attr("href").trim()
        if (href.contains("wpDestFile", ignoreCase = true) ||
            href.contains("Special:Upload", ignoreCase = true) ||
            href.contains("特殊:上传文件", ignoreCase = true)
        ) {
            return true
        }
        val decodedHref = runCatching { URLDecoder.decode(href, "UTF-8") }.getOrDefault(href)
        if (decodedHref.contains("特殊:上传文件", ignoreCase = true) ||
            decodedHref.contains("Special:Upload", ignoreCase = true)
        ) {
            return true
        }
        return hasClass("new") && (
            decodedHref.contains("文件:", ignoreCase = true) ||
                decodedHref.contains("File:", ignoreCase = true) ||
                decodedHref.contains("action=edit", ignoreCase = true)
            )
    }

    private fun parseBanners(
        doc: Element,
        ctx: TemplateParseContext,
        todayYmd: Int
    ): List<HomeBannerSlide> {
        val slides = doc.select(".swiper-slide")
        if (slides.isEmpty()) return emptyList()

        val out = mutableListOf<HomeBannerSlide>()
        val seenImages = hashSetOf<String>()

        for (slide in slides) {
            val startRaw = slide.attr("data-start").trim()
            val endRaw = slide.attr("data-end").trim()
            val repeatRaw = slide.attr("data-repeat").trim()
            if (!isSlideActiveOn(startRaw, endRaw, repeatRaw, todayYmd)) continue

            val img = slide.selectFirst("img")
            val lazyUrl = img?.attr("data-src")?.trim()
                ?.takeIf { it.isNotBlank() && !it.startsWith("data:", ignoreCase = true) }
                ?.let { ThbWikiSiteConfig.resolveSiteUrl(it) }
            val rawImgUrl = lazyUrl ?: img?.let { ctx.extractBestImageUrl(it) }
                ?.takeUnless { it.startsWith("data:", ignoreCase = true) }
            if (rawImgUrl.isNullOrBlank()) continue
            val fullImageUrl = ctx.deriveFullImageUrl(rawImgUrl)
            if (!seenImages.add(fullImageUrl)) continue

            val anchor = slide.selectFirst("a[href]")
            val (targetPage, externalUrl) = resolveSlideTarget(
                dataUrl = slide.attr("data-url").trim(),
                anchor = anchor,
                ctx = ctx
            )

            val title = slide.attr("data-title").trim()
                .ifBlank { anchor?.attr("title")?.trim().orEmpty() }
                .ifBlank { img?.attr("alt")?.trim().orEmpty() }
                .ifBlank { slide.text().trim() }
                .ifBlank { targetPage.orEmpty() }

            out += HomeBannerSlide(
                imageUrl = fullImageUrl,
                targetPage = targetPage,
                externalUrl = externalUrl,
                title = title,
                startDate = startRaw,
                endDate = endRaw
            )
        }

        return out.take(12)
    }

    private fun resolveSlideTarget(
        dataUrl: String,
        anchor: Element?,
        ctx: TemplateParseContext
    ): Pair<String?, String?> {
        if (dataUrl.isNotBlank() && !dataUrl.startsWith("#") && !dataUrl.startsWith("javascript:", ignoreCase = true)) {
            val internalPath = ThbWikiSiteConfig.extractInternalWikiHref(dataUrl)
            if (internalPath != null) {
                val page = decodeWikiPathToPage(internalPath)
                if (!page.isNullOrBlank()) return page to null
            }
            if (dataUrl.startsWith("http://", ignoreCase = true) ||
                dataUrl.startsWith("https://", ignoreCase = true) ||
                dataUrl.startsWith("//")
            ) {
                val resolved = ThbWikiSiteConfig.resolveSiteUrl(dataUrl) ?: dataUrl
                return null to resolved
            }
            val barePage = decodeWikiPathToPage(dataUrl)
            if (!barePage.isNullOrBlank()) return barePage to null
        }

        if (anchor != null) {
            val target = ctx.extractWikiTarget(anchor)
            if (!target.isNullOrBlank()) return target to null
            val href = anchor.attr("href").trim()
            if (href.startsWith("http://", ignoreCase = true) ||
                href.startsWith("https://", ignoreCase = true) ||
                href.startsWith("//")
            ) {
                val resolved = ThbWikiSiteConfig.resolveSiteUrl(href) ?: href
                return null to resolved
            }
        }
        return null to null
    }

    private fun decodeWikiPathToPage(rawPath: String): String? {
        val trimmed = rawPath.trim()
        if (trimmed.isBlank()) return null
        val targetRef = cc.thbwiki.reader.data.model.WikiTargetRef.parseInternalPath(
            internalPath = if (trimmed.startsWith("/")) trimmed else "/$trimmed",
            excludeSpecialAndFilePathStyle = false
        ) ?: return null
        val decoded = targetRef.pageTitle
        if (decoded.isBlank() ||
            decoded.startsWith("特殊:") ||
            decoded.startsWith("Special:", ignoreCase = true) ||
            decoded.startsWith("文件:") ||
            decoded.startsWith("File:", ignoreCase = true)
        ) {
            return null
        }
        return targetRef.toRouteTarget()
    }

    private fun isSlideActiveOn(
        startRaw: String,
        endRaw: String,
        repeatRaw: String,
        todayYmd: Int
    ): Boolean {
        if (startRaw.isBlank() && endRaw.isBlank()) return true
        val isAnnualRepeat = repeatRaw.isNotBlank() &&
            !repeatRaw.equals("0", ignoreCase = true) &&
            !repeatRaw.equals("false", ignoreCase = true) &&
            !repeatRaw.equals("no", ignoreCase = true)

        if (isAnnualRepeat) {
            val todayMd = todayYmd % 10000
            val startMd = parseMonthDay(startRaw)
            val endMd = parseMonthDay(endRaw)
            return when {
                startMd != null && endMd != null -> {
                    if (startMd <= endMd) todayMd in startMd..endMd
                    else todayMd >= startMd || todayMd <= endMd
                }
                startMd != null -> todayMd >= startMd
                endMd != null -> todayMd <= endMd
                else -> true
            }
        }

        val startYmd = parseFullYmd(startRaw)
        val endYmd = parseFullYmd(endRaw)
        if (startYmd != null && todayYmd < startYmd) return false
        if (endYmd != null && todayYmd > endYmd) return false
        return true
    }

    private fun parseFullYmd(raw: String): Int? {
        if (raw.isBlank()) return null
        val m = fullDateRegex.find(raw) ?: return null
        val y = m.groupValues[1].toIntOrNull() ?: return null
        val mo = m.groupValues[2].toIntOrNull()?.takeIf { it in 1..12 } ?: return null
        val d = m.groupValues[3].toIntOrNull()?.takeIf { it in 1..31 } ?: return null
        return y * 10000 + mo * 100 + d
    }

    private fun parseMonthDay(raw: String): Int? {
        if (raw.isBlank()) return null
        parseFullYmd(raw)?.let { return it % 10000 }
        val m = monthDayRegex.find(raw) ?: return null
        val mo = m.groupValues[1].toIntOrNull()?.takeIf { it in 1..12 } ?: return null
        val d = m.groupValues[2].toIntOrNull()?.takeIf { it in 1..31 } ?: return null
        return mo * 100 + d
    }

    private fun currentLocalYmd(): Int {
        val cal = Calendar.getInstance()
        val year = cal.get(Calendar.YEAR)
        val month = cal.get(Calendar.MONTH) + 1
        val day = cal.get(Calendar.DAY_OF_MONTH)
        return year * 10000 + month * 100 + day
    }

    /** Handles both legacy bare `<h2>` and MediaWiki 1.43+ `<div class="mw-heading"><h2>` wrappers. */
    private fun findSectionBodyAfterHeading(header: Element?): Element? {
        if (header == null) return null
        val parent = header.parent()
        return if (parent != null && parent.hasClass("mw-heading")) {
            parent.nextElementSibling()
        } else {
            header.nextElementSibling()
        }
    }
}
