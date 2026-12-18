package cc.thbwiki.reader.data.parser.templates.media

import cc.thbwiki.reader.data.model.GalleryImage
import cc.thbwiki.reader.data.model.VideoLink
import cc.thbwiki.reader.data.model.WikiBlock
import cc.thbwiki.reader.data.parser.templates.TemplateParseContext
import org.jsoup.nodes.Element

/**
 * Decoupled parser for embedded media templates on THBWiki:
 * - Bilibili / YouTube video containers (`.bilibili-video-container`, `iframe`)
 * - Standalone `<audio>` tracks
 * - MediaWiki `<ul class="gallery">` image galleries
 * - `.thumb` / `<figure>` image figures
 */
object MediaEmbedParser {

    fun extractVideoLinks(el: Element): Pair<List<VideoLink>, String?> {
        val links = mutableListOf<VideoLink>()
        var thumb: String? = null

        el.select("iframe[src]").forEach { iframe ->
            val src = iframe.attr("src").trim()
            val ytMatch = Regex("(?:youtube\\.com|youtube-nocookie\\.com)/embed/([A-Za-z0-9_-]{6,})").find(src)
            if (ytMatch != null) {
                val id = ytMatch.groupValues[1]
                links += VideoLink(
                    platform = "YouTube",
                    label = "YouTube 原片",
                    watchUrl = "https://www.youtube.com/watch?v=$id",
                    videoId = id
                )
                if (thumb == null) {
                    thumb = "https://img.youtube.com/vi/$id/hqdefault.jpg"
                }
            }
            val biliIframe = Regex("player\\.bilibili\\.com/player\\.html\\?[^\"']*bvid=(BV[A-Za-z0-9]+)").find(src)
            if (biliIframe != null) {
                val bvid = biliIframe.groupValues[1]
                links += VideoLink(
                    platform = "哔哩哔哩",
                    label = "哔哩哔哩 · $bvid",
                    watchUrl = "https://www.bilibili.com/video/$bvid",
                    videoId = bvid
                )
            }
            // SoundCloud embed (模板:SoundCloud)
            if (src.contains("soundcloud.com/player", ignoreCase = true)) {
                val urlParam = Regex("[?&]url=([^&]+)").find(src)?.groupValues?.getOrNull(1)
                val decoded = urlParam?.let {
                    runCatching { java.net.URLDecoder.decode(it, "UTF-8") }.getOrDefault(it)
                }.orEmpty()
                val trackId = Regex("/tracks/(\\d+)").find(decoded)?.groupValues?.getOrNull(1).orEmpty()
                val watchUrl = when {
                    decoded.startsWith("http") && !decoded.contains("api.soundcloud.com") -> decoded
                    trackId.isNotBlank() -> "https://soundcloud.com/tracks/$trackId"
                    else -> src
                }
                links += VideoLink(
                    platform = "SoundCloud",
                    label = if (trackId.isNotBlank()) "SoundCloud 试听 · #$trackId" else "SoundCloud 试听",
                    watchUrl = watchUrl,
                    videoId = trackId.ifBlank { "soundcloud" }
                )
            }
            // Niconico embed (模板:Nico)
            val nicoMatch = Regex("embed\\.nicovideo\\.jp/watch/([a-z]{2}\\d+)", RegexOption.IGNORE_CASE).find(src)
            if (nicoMatch != null) {
                val id = nicoMatch.groupValues[1]
                links += VideoLink(
                    platform = "Niconico",
                    label = "Niconico · $id",
                    watchUrl = "https://www.nicovideo.jp/watch/$id",
                    videoId = id
                )
            }
            // NetEase Cloud Music embed (模板:Netease)
            if (src.contains("music.163.com/outchain/player", ignoreCase = true)) {
                val songId = Regex("[?&]id=(\\d+)").find(src)?.groupValues?.getOrNull(1).orEmpty()
                if (songId.isNotBlank()) {
                    links += VideoLink(
                        platform = "网易云音乐",
                        label = "网易云音乐试听",
                        watchUrl = "https://music.163.com/#/song?id=$songId",
                        videoId = songId
                    )
                }
            }
            // Vimeo embed (模板:Vimeo)
            val vimeoMatch = Regex("player\\.vimeo\\.com/video/(\\d+)").find(src)
            if (vimeoMatch != null) {
                val id = vimeoMatch.groupValues[1]
                links += VideoLink(
                    platform = "Vimeo",
                    label = "Vimeo 原片",
                    watchUrl = "https://vimeo.com/$id",
                    videoId = id
                )
            }
        }

        val biliTables = if (el.hasClass("bilibili-video-container")) listOf(el) else el.select(".bilibili-video-container")
        biliTables.forEach { tbl ->
            val rawId = tbl.attr("data-id").trim()
            if (rawId.isNotBlank()) {
                val page = tbl.attr("data-page").trim().toIntOrNull()?.coerceAtLeast(1) ?: 1
                val customTitle = tbl.attr("data-title").trim()
                val canonicalId = if (rawId.all { it.isDigit() }) "av$rawId" else rawId
                val pageSuffix = if (page > 1) "?p=$page" else ""
                links += VideoLink(
                    platform = "哔哩哔哩",
                    label = customTitle.ifBlank { "哔哩哔哩 · $canonicalId" },
                    watchUrl = "https://www.bilibili.com/video/$canonicalId$pageSuffix",
                    videoId = canonicalId
                )
            }
        }

        return links.distinctBy { it.watchUrl } to thumb
    }

    fun extractAudioTrack(audioEl: Element, container: Element?): WikiBlock.AudioTrack? {
        val rawSrc = audioEl.attr("src").trim().ifBlank {
            audioEl.selectFirst("source")?.attr("src")?.trim().orEmpty()
        }
        if (rawSrc.isBlank()) return null
        val fullUrl = when {
            rawSrc.startsWith("http://") || rawSrc.startsWith("https://") -> rawSrc
            rawSrc.startsWith("//") -> "https:$rawSrc"
            rawSrc.startsWith("/") -> "https://thwiki.cc$rawSrc"
            else -> "https://thwiki.cc/$rawSrc"
        }
        val fileName = rawSrc.substringAfterLast("/").substringBefore("?")
        val title = container?.selectFirst("big")?.text()?.trim().orEmpty()
            .ifBlank { container?.selectFirst("b, strong")?.text()?.trim().orEmpty() }
        val subtitle = container?.selectFirst("i, em")?.text()?.trim().orEmpty()
        return WikiBlock.AudioTrack(
            title = title,
            subtitle = subtitle,
            fileName = fileName,
            audioUrl = fullUrl
        )
    }

    fun parseGallery(galleryEl: Element, ctx: TemplateParseContext): WikiBlock.Gallery? {
        val captionEl = galleryEl.selectFirst("> li.gallerycaption, .gallerycaption")
        val captionSpans = captionEl?.let {
            ctx.trimLeadingTrailingBlankLines(ctx.parseInlineNodes(it.childNodes()))
        }.orEmpty()
        val items = galleryEl.select(".gallerybox").mapNotNull { box ->
            val img = box.selectFirst("img") ?: return@mapNotNull null
            val thumbUrl = ctx.extractBestImageUrl(img) ?: return@mapNotNull null
            val fullUrl = ctx.deriveFullImageUrl(thumbUrl)
            val caption = box.selectFirst(".gallerytext")?.text()?.trim().orEmpty()
            GalleryImage(thumbnailUrl = thumbUrl, fullUrl = fullUrl, caption = caption)
        }
        return if (items.isNotEmpty()) {
            WikiBlock.Gallery(items = items, captionSpans = captionSpans)
        } else null
    }

    fun parseThumb(el: Element, ctx: TemplateParseContext): WikiBlock? {
        val img = el.selectFirst("img") ?: return null
        val thumbUrl = ctx.extractBestImageUrl(img) ?: return null
        val caption = el.selectFirst(".thumbcaption, figcaption")?.text()?.trim().orEmpty()
        val galleryImg = GalleryImage(
            thumbnailUrl = thumbUrl,
            fullUrl = ctx.deriveFullImageUrl(thumbUrl),
            caption = caption
        )

        val isPanoramic = el.selectFirst(".overflowbugx") != null
        val isTall = el.selectFirst(".overflowbugy") != null
        if (isPanoramic || isTall) {
            val w = img.attr("width").toFloatOrNull()
                ?: img.attr("data-file-width").toFloatOrNull()
                ?: if (isPanoramic) 1600f else 300f
            val h = img.attr("height").toFloatOrNull()
                ?: img.attr("data-file-height").toFloatOrNull()
                ?: if (isPanoramic) 400f else 1200f
            val aspect = if (h > 0f) (w / h).coerceIn(0.12f, 12f) else 1f
            return WikiBlock.ScrollableImage(
                image = galleryImg,
                isPanoramic = isPanoramic,
                aspectRatio = aspect
            )
        }

        return WikiBlock.ImageFigure(galleryImg)
    }
}
