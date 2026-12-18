package cc.thbwiki.reader.data.parser.templates.musicroom

import cc.thbwiki.reader.data.model.WikiBlock
import cc.thbwiki.reader.data.parser.templates.TemplateParseContext
import cc.thbwiki.reader.data.parser.templates.media.MediaEmbedParser
import org.jsoup.nodes.Element

/**
 * Decoupled parser for THBWiki `模板:音乐室引用` (`<div class="musicroom-citation">`),
 * used across official character articles to embed a track's title, composer, audio sample,
 * and ZUN's Music Room commentary.
 */
object MusicRoomCitationParser {

    fun parse(el: Element, ctx: TemplateParseContext): WikiBlock.MusicRoomCitation? {
        val category = el.selectFirst(".tt-category")?.text()?.trim().orEmpty()
        val titleZhEl = el.selectFirst(".tt-titlezh")
        val titleZhAnchor = titleZhEl?.selectFirst("a[href]")
        val titleZh = titleZhEl?.text()?.trim().orEmpty()
        val titleTarget = titleZhAnchor?.let { ctx.extractWikiTarget(it) }
        val titleJa = el.selectFirst(".tt-titleja")?.text()?.trim().orEmpty()
        val composer = el.selectFirst(".tt-composer")?.text()?.trim().orEmpty()
            .removePrefix("♪").trim()

        val audioEl = el.selectFirst("audio[src], audio source[src]")
        val audioTrack = audioEl?.let { MediaEmbedParser.extractAudioTrack(it, el) }

        val commentJa = el.selectFirst(".tt-ja")?.let {
            ctx.cleanMusicRoomComment(ctx.extractLinePreservingText(it))
        }.orEmpty()
        val commentZh = el.selectFirst(".tt-zh")?.let {
            ctx.cleanMusicRoomComment(ctx.extractLinePreservingText(it))
        }.orEmpty()

        if (titleZh.isBlank() && titleJa.isBlank() && commentZh.isBlank() && commentJa.isBlank()) {
            return null
        }

        return WikiBlock.MusicRoomCitation(
            category = category,
            titleZh = titleZh,
            titleJa = titleJa,
            titleTargetPage = titleTarget,
            composer = composer,
            audioUrl = audioTrack?.audioUrl,
            audioFileName = audioTrack?.fileName.orEmpty(),
            commentJa = commentJa,
            commentZh = commentZh
        )
    }
}
