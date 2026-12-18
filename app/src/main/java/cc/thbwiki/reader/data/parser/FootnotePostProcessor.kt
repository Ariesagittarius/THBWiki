package cc.thbwiki.reader.data.parser

import cc.thbwiki.reader.data.model.WikiFootnote
import cc.thbwiki.reader.data.model.WikiInlineSpan
import org.jsoup.nodes.Element
import org.jsoup.nodes.Node

/**
 * Document-level post-processor for MediaWiki Cite footnotes across per-section parses.
 *
 * When MediaWiki parses a single section (`action=parse&section=N`), `<ref>` tags in body
 * sections trigger an auto-appended `ol.references` at the end of that section (with local
 * `cite_note-1` IDs that collide across sections), while the dedicated `注释` section parses
 * empty. This processor namespaces footnote IDs per section, rewrites local
 * `<sup class="reference">` links to match, and removes auto-appended reference lists from
 * non-footnote sections so the UI can aggregate them cleanly inside the `注释` section.
 */
object FootnotePostProcessor {

    private val dedicatedFootnoteTitles = setOf(
        "注释", "註釋", "脚注", "腳註", "参考资料", "參考資料", "参考文献", "參考文獻", "注释与参考", "参考"
    )

    fun isDedicatedFootnoteTitle(title: String): Boolean =
        title.trim() in dedicatedFootnoteTitles

    fun extractAndNormalize(
        root: Element,
        sectionKey: String,
        parseInline: ((List<Node>) -> List<WikiInlineSpan>)? = null
    ): Map<String, WikiFootnote> {
        val footnotes = LinkedHashMap<String, WikiFootnote>()
        val rawToScopedId = HashMap<String, String>()

        root.select("ol.references li[id]").forEachIndexed { idx, li ->
            val rawId = li.id().trim()
            val refEl = li.selectFirst(".reference-text")
            val refText = refEl?.text()?.trim()
                ?: li.text().removePrefix("↑").trim()
            val refSpans = if (parseInline != null && refEl != null) {
                parseInline(refEl.childNodes())
            } else {
                emptyList()
            }
            if (rawId.isNotBlank() && (refText.isNotBlank() || refSpans.isNotEmpty())) {
                val scopedId = if (sectionKey.isNotBlank()) "s${sectionKey}_$rawId" else rawId
                rawToScopedId[rawId] = scopedId
                footnotes[scopedId] = WikiFootnote(
                    id = scopedId,
                    label = "${idx + 1}",
                    text = refText,
                    spans = refSpans
                )
            }
        }

        if (rawToScopedId.isNotEmpty()) {
            root.select("sup.reference a[href]").forEach { a ->
                val rawHref = a.attr("href").removePrefix("#")
                val scoped = rawToScopedId[rawHref]
                if (scoped != null) {
                    a.attr("href", "#$scoped")
                }
            }
            if (sectionKey.isNotBlank()) {
                val headingText = root.selectFirst("h2 .mw-headline, h2, h3 .mw-headline, h3")
                    ?.text()?.trim().orEmpty()
                if (!isDedicatedFootnoteTitle(headingText)) {
                    root.select("div.mw-references-wrap, ol.references").remove()
                }
            }
        }

        return footnotes
    }
}
