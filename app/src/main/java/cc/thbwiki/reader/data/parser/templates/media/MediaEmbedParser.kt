package cc.thbwiki.reader.data.parser.templates.media

import cc.thbwiki.reader.data.model.GalleryImage
import cc.thbwiki.reader.data.model.VideoLink
import cc.thbwiki.reader.data.model.WikiBlock
import cc.thbwiki.reader.data.network.ThbWikiSiteConfig
import cc.thbwiki.reader.data.parser.templates.TemplateContract
import cc.thbwiki.reader.data.parser.templates.TemplateParseContext
import cc.thbwiki.reader.data.settings.ThbContentRatingHtmlPreprocessor
import org.jsoup.nodes.Element

/**
 * Decoupled dual-channel parser for embedded media templates on THBWiki:
 * - **Pass 1 (Contract-first)**: `.template-embed` / `[data-thb-platform][data-thb-id]`,
 *   `.template-audio` + `.template-audio-title`
 * - **Pass 2 (Widget & iframe heuristics)**: `.bilibili-video-container`, `.thvideo-video-container`,
 *   YouTube / SoundCloud / Niconico (`embed.nicovideo.jp/watch/` & `ext.nicovideo.jp/thumb/`) /
 *   NetEase / Vimeo iframes, standalone `<audio>`, `<ul class="gallery">`, `.thumb` / `<figure>`.
 */
object MediaEmbedParser {

    private const val EMBED_DESCENDANT_SELECTOR =
        "iframe[src*=youtube], iframe[src*=soundcloud], iframe[src*=nicovideo], " +
            "iframe[src*=music.163.com], iframe[src*=vimeo], " +
            ".bilibili-video-container, .thvideo-video-container, " +
            ".template-embed, [data-thb-platform][data-thb-id]"

    fun isDirectEmbedElement(el: Element): Boolean =
        el.hasClass("bilibili-video-container") ||
            el.hasClass("thvideo-video-container") ||
            el.hasClass(TemplateContract.CLASS_EMBED) ||
            TemplateContract.blockType(el) == "embed" ||
            (el.hasAttr(TemplateContract.ATTR_PLATFORM) && el.hasAttr(TemplateContract.ATTR_ID))

    fun containsEmbedChild(el: Element): Boolean =
        el.selectFirst(EMBED_DESCENDANT_SELECTOR) != null

    fun extractVideoLinks(el: Element): Pair<List<VideoLink>, String?> {
        val links = mutableListOf<VideoLink>()
        var thumb: String? = null

        // Pass 1: Explicit semantic contract elements (`.template-embed` / `[data-thb-platform][data-thb-id]`)
        val contractEls = buildList {
            if (el.hasAttr(TemplateContract.ATTR_PLATFORM) && el.hasAttr(TemplateContract.ATTR_ID)) {
                add(el)
            }
            addAll(el.select("[${TemplateContract.ATTR_PLATFORM}][${TemplateContract.ATTR_ID}]"))
        }.distinct()

        contractEls.forEach { node ->
            val platform = node.attr(TemplateContract.ATTR_PLATFORM).trim().lowercase()
            val rawId = node.attr(TemplateContract.ATTR_ID).trim()
            val type = node.attr(TemplateContract.ATTR_TYPE).trim().lowercase()
            val customLabel = node.attr(TemplateContract.ATTR_LABEL).trim()
                .ifBlank { node.attr("data-title").trim() }
            if (platform.isBlank() || rawId.isBlank()) return@forEach

            val (link, derivedThumb) = buildContractEmbedLink(platform, rawId, type, customLabel)
            if (link != null) links += link
            if (thumb == null && derivedThumb != null) thumb = derivedThumb
        }

        // Pass 2a: Embedded iframes (YouTube, Bilibili, SoundCloud, Niconico, NetEase, Vimeo)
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
            // Niconico embed (模板:Nico — supports both embed.nicovideo.jp/watch/ and Widget:nico ext.nicovideo.jp/thumb/)
            val nicoMatch = Regex(
                "(?:embed\\.nicovideo\\.jp/watch|ext\\.nicovideo\\.jp/thumb)/([a-z]{2}\\d+)",
                RegexOption.IGNORE_CASE
            ).find(src)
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

        // Pass 2b: Bilibili widget tables (`.bilibili-video-container`)
        val biliTables = if (el.hasClass("bilibili-video-container")) listOf(el) else el.select(".bilibili-video-container")
        biliTables.forEach { tbl ->
            val rawId = tbl.attr("data-id").trim().ifBlank { tbl.attr("data-bvid").trim() }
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

        // Pass 2c: THVideo widget tables (`Widget:thvideo` / `.thvideo-video-container`)
        val thvTables = if (el.hasClass("thvideo-video-container")) listOf(el) else el.select(".thvideo-video-container")
        thvTables.forEach { tbl ->
            val rawVid = tbl.attr("data-vid").trim()
            val titleAnchor = tbl.selectFirst("a.thvideo-title[href], a[href*=thvideo.tv]")
            val anchorHref = titleAnchor?.attr("href")?.trim().orEmpty()
            val resolvedHref = anchorHref.takeIf { it.isNotBlank() }?.let { ThbWikiSiteConfig.resolveSiteUrl(it) }
            val customTitle = tbl.attr("data-title").trim()
                .ifBlank { titleAnchor?.text()?.trim().orEmpty() }
                .takeUnless { it.equals("TouhouVideo", ignoreCase = true) }
                .orEmpty()
            val page = tbl.attr("data-page").trim().toIntOrNull()?.coerceAtLeast(1) ?: 1

            val canonicalVid = when {
                rawVid.isBlank() -> ""
                rawVid.startsWith("th", ignoreCase = true) -> rawVid
                else -> "th$rawVid"
            }
            val watchUrl = resolvedHref ?: if (canonicalVid.isNotBlank()) {
                val pageFrag = if (page > 1) "#$page" else ""
                "https://thvideo.tv/v/$canonicalVid$pageFrag"
            } else ""

            if (watchUrl.isNotBlank()) {
                links += VideoLink(
                    platform = "东方视频站",
                    label = customTitle.ifBlank { "东方视频站 · ${canonicalVid.ifBlank { "视频" }}" },
                    watchUrl = watchUrl,
                    videoId = canonicalVid.ifBlank { rawVid.ifBlank { "thvideo" } }
                )
            }
        }

        return links.distinctBy { it.watchUrl } to thumb
    }

    private fun buildContractEmbedLink(
        platform: String,
        rawId: String,
        type: String,
        customLabel: String
    ): Pair<VideoLink?, String?> = when (platform) {
        "youtube", "yt" -> {
            val link = VideoLink(
                platform = "YouTube",
                label = customLabel.ifBlank { "YouTube 原片" },
                watchUrl = "https://www.youtube.com/watch?v=$rawId",
                videoId = rawId
            )
            link to "https://img.youtube.com/vi/$rawId/hqdefault.jpg"
        }
        "bilibili", "bili" -> {
            val canonical = if (rawId.all { it.isDigit() }) "av$rawId" else rawId
            VideoLink(
                platform = "哔哩哔哩",
                label = customLabel.ifBlank { "哔哩哔哩 · $canonical" },
                watchUrl = "https://www.bilibili.com/video/$canonical",
                videoId = canonical
            ) to null
        }
        "niconico", "nico" -> {
            VideoLink(
                platform = "Niconico",
                label = customLabel.ifBlank { "Niconico · $rawId" },
                watchUrl = "https://www.nicovideo.jp/watch/$rawId",
                videoId = rawId
            ) to null
        }
        "soundcloud" -> {
            val watchUrl = when {
                rawId.startsWith("http://", true) || rawId.startsWith("https://", true) -> rawId
                type == "playlist" || type == "playlists" -> "https://soundcloud.com/playlists/$rawId"
                else -> "https://soundcloud.com/tracks/$rawId"
            }
            VideoLink(
                platform = "SoundCloud",
                label = customLabel.ifBlank { "SoundCloud 试听 · #$rawId" },
                watchUrl = watchUrl,
                videoId = rawId
            ) to null
        }
        "netease" -> {
            val kind = when (type) {
                "playlist", "playlists" -> "playlist"
                "album" -> "album"
                else -> "song"
            }
            VideoLink(
                platform = "网易云音乐",
                label = customLabel.ifBlank { "网易云音乐试听" },
                watchUrl = "https://music.163.com/#/$kind?id=$rawId",
                videoId = rawId
            ) to null
        }
        "vimeo" -> {
            VideoLink(
                platform = "Vimeo",
                label = customLabel.ifBlank { "Vimeo 原片" },
                watchUrl = "https://vimeo.com/$rawId",
                videoId = rawId
            ) to null
        }
        "thvideo", "thv" -> {
            val canonical = if (rawId.startsWith("th", ignoreCase = true)) rawId else "th$rawId"
            VideoLink(
                platform = "东方视频站",
                label = customLabel.ifBlank { "东方视频站 · $canonical" },
                watchUrl = "https://thvideo.tv/v/$canonical",
                videoId = canonical
            ) to null
        }
        "bandlab" -> {
            val watchUrl = if (rawId.startsWith("http", true)) rawId else "https://www.bandlab.com/revisions/$rawId"
            VideoLink(
                platform = "BandLab",
                label = customLabel.ifBlank { "BandLab 试听" },
                watchUrl = watchUrl,
                videoId = rawId
            ) to null
        }
        "steam" -> {
            val watchUrl = if (rawId.startsWith("http", true)) rawId else "https://store.steampowered.com/app/$rawId/"
            VideoLink(
                platform = "Steam",
                label = customLabel.ifBlank { "Steam 商店页面" },
                watchUrl = watchUrl,
                videoId = rawId
            ) to null
        }
        else -> null to null
    }

    fun extractAudioTrack(audioEl: Element, container: Element?): WikiBlock.AudioTrack? {
        val rawSrc = audioEl.attr("src").trim().ifBlank {
            audioEl.selectFirst("source")?.attr("src")?.trim().orEmpty()
        }.ifBlank {
            container?.attr(TemplateContract.ATTR_AUDIO_URL)?.trim().orEmpty()
        }
        if (rawSrc.isBlank()) return null
        val fullUrl = ThbWikiSiteConfig.resolveRelativeOrMediaUrl(rawSrc)
        val fileName = rawSrc.substringAfterLast("/").substringBefore("?")
        val title = container?.selectFirst(".${TemplateContract.CLASS_AUDIO_TITLE}")?.text()?.trim().orEmpty()
            .ifBlank { container?.selectFirst("big")?.text()?.trim().orEmpty() }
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
            GalleryImage(
                thumbnailUrl = thumbUrl,
                fullUrl = fullUrl,
                caption = caption,
                contentRating = ThbContentRatingHtmlPreprocessor.extractContentRating(img)
            )
        }
        return if (items.isNotEmpty()) {
            WikiBlock.Gallery(items = items, captionSpans = captionSpans)
        } else null
    }

    fun parseThumb(el: Element, ctx: TemplateParseContext): WikiBlock? {
        val isPanoramic = el.selectFirst(".overflowbugx") != null
        val isTall = el.selectFirst(".overflowbugy") != null
        if (isPanoramic || isTall) {
            val img = el.selectFirst("img") ?: return null
            val galleryImg = buildThumbGalleryImage(
                img = img,
                caption = el.selectFirst(".thumbcaption, figcaption")?.text()?.trim().orEmpty(),
                ctx = ctx
            ) ?: return null
            val w = galleryImg.widthPx?.toFloat() ?: if (isPanoramic) 1600f else 300f
            val h = galleryImg.heightPx?.toFloat() ?: if (isPanoramic) 400f else 1200f
            val aspect = if (h > 0f) (w / h).coerceIn(0.12f, 12f) else 1f
            return WikiBlock.ScrollableImage(
                image = galleryImg,
                isPanoramic = isPanoramic,
                aspectRatio = aspect
            )
        }

        // Multi-image vertical thumb containers such as `模板:循环纵列图像`
        // (`<div class="thumb infobox noclear"><div class="thumbinner"><div class="thumbimage"><img/></div><div class="thumbcaption">P1</div>...</div></div>`)
        // or Pass 1 `.template-vertical-gallery`: collect EVERY image + paired caption instead of dropping images 2..N.
        val thumbImageNodes = el.select(".thumbimage")
        val isExplicitMultiThumb = el.hasClass(TemplateContract.CLASS_VERTICAL_GALLERY) || thumbImageNodes.size >= 2
        if (isExplicitMultiThumb && thumbImageNodes.isNotEmpty()) {
            val items = mutableListOf<GalleryImage>()
            val seenUrls = hashSetOf<String>()
            for (node in thumbImageNodes) {
                val img = if (node.tagName().equals("img", ignoreCase = true)) node else node.selectFirst("img")
                if (img == null) continue
                val pairedCaption = findPairedThumbCaption(node)
                    .ifBlank { img.attr("alt").trim() }
                val built = buildThumbGalleryImage(img, pairedCaption, ctx) ?: continue
                if (seenUrls.add(built.thumbnailUrl)) {
                    items += built
                }
            }
            if (items.size >= 2) return WikiBlock.Gallery(items)
            if (items.size == 1) return WikiBlock.ImageFigure(items.first())
        }

        val allImgs = el.select("img").filterNot {
            cc.thbwiki.reader.data.parser.templates.quote.QuoteTemplateParser.isDecorativeQuoteImage(it)
        }
        if (allImgs.size >= 2) {
            val captions = el.select(".thumbcaption, figcaption")
            val items = mutableListOf<GalleryImage>()
            val seenUrls = hashSetOf<String>()
            allImgs.forEachIndexed { idx, img ->
                val cap = captions.getOrNull(idx)?.text()?.trim().orEmpty()
                    .ifBlank { img.attr("alt").trim() }
                val built = buildThumbGalleryImage(img, cap, ctx)
                if (built != null && seenUrls.add(built.thumbnailUrl)) {
                    items += built
                }
            }
            if (items.size >= 2) return WikiBlock.Gallery(items)
            if (items.size == 1) return WikiBlock.ImageFigure(items.first())
        }

        val img = allImgs.firstOrNull() ?: el.selectFirst("img") ?: return null
        val caption = el.selectFirst(".thumbcaption, figcaption")?.text()?.trim().orEmpty()
        val galleryImg = buildThumbGalleryImage(img, caption, ctx) ?: return null
        return WikiBlock.ImageFigure(galleryImg)
    }

    private fun buildThumbGalleryImage(
        img: Element,
        caption: String,
        ctx: TemplateParseContext
    ): GalleryImage? {
        val thumbUrl = ctx.extractBestImageUrl(img) ?: return null
        val wPx = img.attr("width").toIntOrNull()?.takeIf { it > 0 }
            ?: img.attr("data-file-width").toIntOrNull()?.takeIf { it > 0 }
        val hPx = img.attr("height").toIntOrNull()?.takeIf { it > 0 }
            ?: img.attr("data-file-height").toIntOrNull()?.takeIf { it > 0 }
        return GalleryImage(
            thumbnailUrl = thumbUrl,
            fullUrl = ctx.deriveFullImageUrl(thumbUrl),
            caption = caption,
            widthPx = wPx,
            heightPx = hPx,
            contentRating = ThbContentRatingHtmlPreprocessor.extractContentRating(img)
        )
    }

    private fun findPairedThumbCaption(thumbImageNode: Element): String {
        val next = thumbImageNode.nextElementSibling()
        if (next != null && next.hasClass("thumbcaption")) {
            return next.text().trim()
        }
        val parentNext = thumbImageNode.parent()?.nextElementSibling()
        if (parentNext != null && parentNext.hasClass("thumbcaption")) {
            return parentNext.text().trim()
        }
        return ""
    }
}
