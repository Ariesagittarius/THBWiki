package cc.thbwiki.reader.data.model

import androidx.compose.runtime.Immutable
import cc.thbwiki.reader.data.network.ThbWikiSiteConfig
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import java.net.URLDecoder
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/**
 * Unfiltered banner slide parsed from THBWiki's `首页/轮播` (`.swiper-slide`), retaining raw
 * schedule metadata (`data-repeat`, `data-start`, `data-end`) for live Beijing-time filtering
 * across cache reads and midnight transitions.
 */
@Immutable
data class HomeScheduledBanner(
    val slide: HomeBannerSlide,
    val repeatDate: String = "",
    val startDate: String = slide.startDate,
    val endDate: String = slide.endDate
)

/**
 * Portal payload paired with raw scheduled banners so session/memory caches retain all
 * `.swiper-slide` time-window attributes and evaluate visibility in real time.
 */
@Immutable
data class HomePortalSnapshot(
    val portal: HomePortalData = HomePortalData(),
    val scheduledBanners: List<HomeScheduledBanner> = emptyList()
)

/**
 * Generic Beijing-time (`Asia/Shanghai` / `UTC+08:00`) banner window engine faithfully replicating
 * THBWiki frontend `window.initSwiper` rules with zero hardcoded dates or characters:
 * - `data-repeat` non-blank (e.g. `"03-18"`): active during `[YYYY-MM-DD 00:00+08:00, nextDay 00:00+08:00)`
 *   of the current Beijing calendar year.
 * - `data-start` / `data-end` non-blank: active in the half-open interval
 *   `[start 00:00+08:00, end 00:00+08:00)` (single-sided bounds supported).
 * - All three blank: permanently active.
 */
object HomeBannerScheduleEngine {

    val BEIJING_ZONE: ZoneId = ZoneId.of("Asia/Shanghai")

    private val FULL_DATE_TIME_REGEX = Regex(
        """^(\d{4})[-/.](\d{1,2})[-/.](\d{1,2})(?:[T\s]+(\d{1,2}):(\d{1,2})(?::(\d{1,2}))?)?$"""
    )
    private val MONTH_DAY_REGEX = Regex("""^(\d{1,2})[-/.](\d{1,2})$""")

    /**
     * Parses every `.swiper-slide` from `首页` / `首页/轮播` HTML without discarding scheduled
     * entries, trimming `data-url` whitespace and preserving `data-repeat` / `data-start` / `data-end`.
     */
    fun parseScheduledBanners(html: String): List<HomeScheduledBanner> {
        if (html.isBlank()) return emptyList()
        val doc = Jsoup.parseBodyFragment(html)
        val slides = doc.select(".swiper-slide")
        if (slides.isEmpty()) return emptyList()

        val out = mutableListOf<HomeScheduledBanner>()
        val seenKeys = hashSetOf<String>()

        for (slide in slides) {
            val repeatRaw = slide.attr("data-repeat").trim()
            val startRaw = slide.attr("data-start").trim()
            val endRaw = slide.attr("data-end").trim()

            val img = slide.selectFirst("img") ?: continue
            val rawImgUrl = extractSlideImageUrl(img) ?: continue
            val fullImageUrl = deriveFullImageUrl(rawImgUrl)

            val anchor = slide.selectFirst("a[href]")
            val trimmedDataUrl = slide.attr("data-url").trim()
            val (targetPage, externalUrl) = resolveSlideTarget(
                dataUrl = trimmedDataUrl,
                anchor = anchor
            )

            // Deduplicate only exact same image + schedule combination so time-slotted variants stay intact
            val dedupKey = "$fullImageUrl|$repeatRaw|$startRaw|$endRaw"
            if (!seenKeys.add(dedupKey)) continue

            val title = slide.attr("data-title").trim()
                .ifBlank { anchor?.attr("title")?.trim().orEmpty() }
                .ifBlank { img.attr("alt").trim() }
                .ifBlank { slide.text().trim() }
                .ifBlank { targetPage.orEmpty() }

            out += HomeScheduledBanner(
                slide = HomeBannerSlide(
                    imageUrl = fullImageUrl,
                    targetPage = targetPage,
                    externalUrl = externalUrl,
                    title = title,
                    startDate = startRaw,
                    endDate = endRaw
                ),
                repeatDate = repeatRaw,
                startDate = startRaw,
                endDate = endRaw
            )
        }
        return out
    }

    /**
     * Evaluates whether a single banner schedule is active at [nowInstant] in Beijing time (`UTC+8`).
     */
    fun isSlideActiveAt(
        repeatRaw: String,
        startRaw: String,
        endRaw: String,
        nowInstant: Instant = Instant.now()
    ): Boolean {
        val repeat = repeatRaw.trim()
        val start = startRaw.trim()
        val end = endRaw.trim()

        if (repeat.isEmpty() && start.isEmpty() && end.isEmpty()) {
            return true
        }

        if (repeat.isNotEmpty()) {
            val md = parseMonthDay(repeat) ?: return false
            val beijingYear = nowInstant.atZone(BEIJING_ZONE).year
            val repeatDate = runCatching {
                LocalDate.of(beijingYear, md.first, md.second)
            }.getOrNull() ?: return false
            val windowStart = repeatDate.atStartOfDay(BEIJING_ZONE).toInstant()
            val windowEnd = windowStart.plus(1, ChronoUnit.DAYS)
            return !nowInstant.isBefore(windowStart) && nowInstant.isBefore(windowEnd)
        }

        val startInstant = if (start.isNotEmpty()) {
            parseBeijingInstant(start) ?: return false
        } else {
            null
        }
        val endInstant = if (end.isNotEmpty()) {
            parseBeijingInstant(end) ?: return false
        } else {
            null
        }

        return when {
            startInstant != null && endInstant != null ->
                !nowInstant.isBefore(startInstant) && nowInstant.isBefore(endInstant)
            startInstant != null ->
                !nowInstant.isBefore(startInstant)
            endInstant != null ->
                nowInstant.isBefore(endInstant)
            else -> false
        }
    }

    /**
     * Filters [scheduledBanners] in real time for [nowInstant] (Beijing time) and deduplicates
     * resulting banner images for carousel rendering.
     */
    fun filterActiveBanners(
        scheduledBanners: List<HomeScheduledBanner>,
        nowInstant: Instant = Instant.now(),
        maxItems: Int = 12
    ): List<HomeBannerSlide> {
        if (scheduledBanners.isEmpty()) return emptyList()
        val seenImages = hashSetOf<String>()
        val active = mutableListOf<HomeBannerSlide>()
        for (entry in scheduledBanners) {
            if (!isSlideActiveAt(entry.repeatDate, entry.startDate, entry.endDate, nowInstant)) {
                continue
            }
            if (seenImages.add(entry.slide.imageUrl)) {
                active += entry.slide
                if (active.size >= maxItems) break
            }
        }
        return active
    }

    private fun parseMonthDay(raw: String): Pair<Int, Int>? {
        val m = MONTH_DAY_REGEX.matchEntire(raw.trim())
        if (m != null) {
            val month = m.groupValues[1].toIntOrNull()?.takeIf { it in 1..12 } ?: return null
            val day = m.groupValues[2].toIntOrNull()?.takeIf { it in 1..31 } ?: return null
            return month to day
        }
        val full = FULL_DATE_TIME_REGEX.matchEntire(raw.trim())
        if (full != null) {
            val month = full.groupValues[2].toIntOrNull()?.takeIf { it in 1..12 } ?: return null
            val day = full.groupValues[3].toIntOrNull()?.takeIf { it in 1..31 } ?: return null
            return month to day
        }
        return null
    }

    private fun parseBeijingInstant(raw: String): Instant? {
        val m = FULL_DATE_TIME_REGEX.matchEntire(raw.trim()) ?: return null
        val year = m.groupValues[1].toIntOrNull() ?: return null
        val month = m.groupValues[2].toIntOrNull()?.takeIf { it in 1..12 } ?: return null
        val day = m.groupValues[3].toIntOrNull()?.takeIf { it in 1..31 } ?: return null
        val hour = m.groupValues[4].toIntOrNull()
        val minute = m.groupValues[5].toIntOrNull()
        val second = m.groupValues[6].toIntOrNull() ?: 0
        return runCatching {
            if (hour != null && minute != null) {
                LocalDateTime.of(year, month, day, hour, minute, second)
                    .atZone(BEIJING_ZONE)
                    .toInstant()
            } else {
                LocalDate.of(year, month, day)
                    .atStartOfDay(BEIJING_ZONE)
                    .toInstant()
            }
        }.getOrNull()
    }

    private fun extractSlideImageUrl(img: Element): String? {
        val dataSrc = img.attr("data-src").trim()
            .takeIf { it.isNotBlank() && !it.startsWith("data:", ignoreCase = true) }
            ?.let { ThbWikiSiteConfig.resolveSiteUrl(it) }
        if (!dataSrc.isNullOrBlank()) return dataSrc

        val srcset = img.attr("srcset").trim()
        if (srcset.isNotBlank()) {
            val candidates = srcset.split(",").mapNotNull { part ->
                val url = part.trim().substringBefore(" ").trim()
                if (url.startsWith("data:", ignoreCase = true)) null
                else ThbWikiSiteConfig.resolveSiteUrl(url)
            }
            if (candidates.isNotEmpty()) return candidates.last()
        }

        val src = img.attr("src").trim()
            .takeIf { it.isNotBlank() && !it.startsWith("data:", ignoreCase = true) }
        return src?.let { ThbWikiSiteConfig.resolveSiteUrl(it) }
    }

    private fun deriveFullImageUrl(thumbUrl: String): String {
        if (thumbUrl.contains("/thumb/")) {
            val afterThumb = thumbUrl.substringAfter("/thumb/")
            val lastSlash = afterThumb.lastIndexOf('/')
            if (lastSlash > 0) {
                val origPath = afterThumb.substring(0, lastSlash)
                val lowerOrig = origPath.lowercase()
                if (!lowerOrig.endsWith(".svg") && !lowerOrig.endsWith(".tif") && !lowerOrig.endsWith(".tiff")) {
                    val base = thumbUrl.substringBefore("/thumb/")
                    return "$base/$origPath"
                }
            }
        }
        return thumbUrl
    }

    private fun resolveSlideTarget(
        dataUrl: String,
        anchor: Element?
    ): Pair<String?, String?> {
        val cleanedUrl = dataUrl.trim()
        if (cleanedUrl.isNotBlank() &&
            !cleanedUrl.startsWith("#") &&
            !cleanedUrl.startsWith("javascript:", ignoreCase = true)
        ) {
            val internalPath = ThbWikiSiteConfig.extractInternalWikiHref(cleanedUrl)
            if (internalPath != null) {
                val page = decodeWikiPathToPage(internalPath)
                if (!page.isNullOrBlank()) return page to null
            }
            if (cleanedUrl.startsWith("http://", ignoreCase = true) ||
                cleanedUrl.startsWith("https://", ignoreCase = true) ||
                cleanedUrl.startsWith("//")
            ) {
                val resolved = ThbWikiSiteConfig.resolveSiteUrl(cleanedUrl) ?: cleanedUrl
                return null to resolved
            }
            val barePage = decodeWikiPathToPage(cleanedUrl)
            if (!barePage.isNullOrBlank()) return barePage to null
        }

        if (anchor != null) {
            val href = anchor.attr("href").trim()
            if (href.isNotBlank() && !href.startsWith("#") && !href.startsWith("javascript:", ignoreCase = true)) {
                val internalPath = ThbWikiSiteConfig.extractInternalWikiHref(href)
                if (internalPath != null) {
                    val page = decodeWikiPathToPage(internalPath)
                    if (!page.isNullOrBlank()) return page to null
                }
                if (href.startsWith("http://", ignoreCase = true) ||
                    href.startsWith("https://", ignoreCase = true) ||
                    href.startsWith("//")
                ) {
                    val resolved = ThbWikiSiteConfig.resolveSiteUrl(href) ?: href
                    return null to resolved
                }
            }
        }
        return null to null
    }

    private fun decodeWikiPathToPage(rawPath: String): String? {
        val trimmed = rawPath.trim()
        if (trimmed.isBlank()) return null
        val rawTitle = when {
            trimmed.contains("title=") -> trimmed.substringAfter("title=").substringBefore("&").substringBefore("#")
            else -> trimmed.removePrefix("/").substringBefore("#").substringBefore("?")
        }
        if (rawTitle.isBlank()) return null
        val decoded = runCatching {
            URLDecoder.decode(rawTitle, "UTF-8").replace('_', ' ').trim()
        }.getOrElse { rawTitle.replace('_', ' ').trim() }
        if (decoded.isBlank() ||
            decoded.startsWith("特殊:") ||
            decoded.startsWith("Special:", ignoreCase = true) ||
            decoded.startsWith("文件:") ||
            decoded.startsWith("File:", ignoreCase = true)
        ) {
            return null
        }
        return decoded
    }
}
