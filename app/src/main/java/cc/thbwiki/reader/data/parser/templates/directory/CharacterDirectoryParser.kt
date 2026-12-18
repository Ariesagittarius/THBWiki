package cc.thbwiki.reader.data.parser.templates.directory

import cc.thbwiki.reader.data.model.CharacterDirectoryEntry
import cc.thbwiki.reader.data.model.WikiBlock
import cc.thbwiki.reader.data.parser.templates.TemplateParseContext
import org.jsoup.nodes.Element
import java.net.URLDecoder

/**
 * Decoupled parser for THBWiki Official Character Directory (`.chara-item.chara-sub`, e.g. 官方角色列表).
 */
object CharacterDirectoryParser {

    fun parse(root: Element, ctx: TemplateParseContext): WikiBlock.CharacterDirectory? {
        val items = root.select(".chara-item.chara-sub")
        if (items.isEmpty()) return null
        val dirTitle = root.selectFirst(".chara-title .title")?.text()?.trim().orEmpty()
            .ifBlank { "官方角色列表" }
        val entries = mutableListOf<CharacterDirectoryEntry>()
        for (item in items) {
            val cnLink = item.selectFirst(".chara-cnname") ?: item.selectFirst(".chara-linkbox a")
            val name = cnLink?.text()?.trim().orEmpty()
                .ifBlank { item.attr("data-chara").trim() }
            if (name.isBlank()) continue
            val targetPage = cnLink?.let { a ->
                val attrTitle = a.attr("title").lineSequence().firstOrNull()?.trim().orEmpty()
                val href = a.attr("href").trim()
                when {
                    href.startsWith("/") && !href.startsWith("/index.php") -> decodeTitle(href.removePrefix("/"))
                    attrTitle.isNotBlank() -> attrTitle
                    else -> name
                }
            } ?: name
            val jpName = item.selectFirst(".chara-jpname")?.text()?.replace('\u3000', ' ')?.trim().orEmpty()
            val enName = item.selectFirst(".chara-enname")?.text()?.trim().orEmpty()
            val nicknames = item.selectFirst(".chara-nickname")?.text()?.trim().orEmpty()
                .ifBlank { item.attr("data-nickname").trim() }
            val debutLink = item.selectFirst(".chara-first a")
            val debutWork = debutLink?.text()?.trim().orEmpty()
                .ifBlank { item.selectFirst(".chara-first")?.text()?.trim().orEmpty() }
            val debutTarget = debutLink?.let { a ->
                val href = a.attr("href").trim()
                if (href.startsWith("/") && !href.startsWith("/index.php")) {
                    decodeTitle(href.removePrefix("/"))
                } else {
                    a.attr("title").trim().ifBlank { debutWork }
                }
            } ?: debutWork
            val desc = item.selectFirst(".chara-desc")?.text()?.trim().orEmpty()
            val tag = item.attr("data-tag").trim()
            val showCount = item.attr("data-showcount").trim().toIntOrNull()
                ?: item.selectFirst(".chara-showcount")?.text()?.trim()?.toIntOrNull()
                ?: 0
            val imgEl = item.selectFirst(".chara-imagebox img")
            val rawLazy = imgEl?.attr("v-lazy")?.trim()?.trim('\'', '"', ' ')
            val avatarUrl = when {
                !rawLazy.isNullOrBlank() -> ctx.normalizeUrl(rawLazy).ifBlank { null }
                imgEl != null -> ctx.extractBestImageUrl(imgEl)
                else -> null
            }
            entries += CharacterDirectoryEntry(
                name = name,
                targetPage = targetPage,
                jpName = jpName,
                enName = enName,
                nicknames = nicknames,
                debutWork = debutWork,
                debutTargetPage = debutTarget,
                description = desc,
                tag = tag,
                showCount = showCount,
                avatarUrl = avatarUrl
            )
        }
        return if (entries.isNotEmpty()) WikiBlock.CharacterDirectory(dirTitle, entries) else null
    }

    private fun decodeTitle(raw: String): String = runCatching {
        URLDecoder.decode(raw, "UTF-8").replace('_', ' ').substringBefore('#')
    }.getOrDefault(raw.replace('_', ' ').substringBefore('#'))
}
