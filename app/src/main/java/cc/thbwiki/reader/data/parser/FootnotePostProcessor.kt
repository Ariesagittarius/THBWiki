package cc.thbwiki.reader.data.parser

import cc.thbwiki.reader.data.model.WikiFootnote
import cc.thbwiki.reader.data.model.WikiInlineSpan
import cc.thbwiki.reader.data.model.WikiTargetRef
import org.jsoup.nodes.Element
import org.jsoup.nodes.Node

/**
 * Document-level post-processor for MediaWiki Cite footnotes on full-page HTML parses.
 *
 * With full-page `action=parse` (no `section` parameter), MediaWiki resolves all `<ref>` tags
 * across the entire article with globally consistent `cite_note-*` IDs and populates every
 * `<ol class="references">` list in place. This processor:
 *  1. Extracts all footnote definitions (across default and named ref groups) with rich inline spans.
 *  2. Canonicalizes percent-encoded / MediaWiki dot-hex-encoded footnote IDs so `<sup class="reference">`
 *     links and `ol.references li[id]` definitions always match reliably (including CJK `<ref name="...">`).
 *  3. Strips `.mw-cite-backlink` arrows while preserving `ol.references` in the DOM so dedicated
 *     `注释` / `参考资料` sections render natively alongside instant inline footnote preview sheets.
 */
object FootnotePostProcessor {

    private val dedicatedFootnoteTitles = setOf(
        "注释", "註釋", "脚注", "腳註", "参考资料", "參考資料", "参考文献", "參考文獻", "注释与参考", "参考"
    )

    fun isDedicatedFootnoteTitle(title: String): Boolean =
        title.trim() in dedicatedFootnoteTitles

    fun extractAndNormalize(
        root: Element,
        parseInline: ((List<Node>) -> List<WikiInlineSpan>)? = null
    ): Map<String, WikiFootnote> {
        val footnotes = LinkedHashMap<String, WikiFootnote>()
        val idLookup = HashMap<String, String>()
        val hrefToLabel = HashMap<String, String>()

        // 1. Collect display labels from inline `<sup class="reference">` tags (preserving group labels like "注 1")
        root.select("sup.reference a[href]").forEach { a ->
            val rawHref = a.attr("href").removePrefix("#").trim()
            if (rawHref.isBlank()) return@forEach
            val decodedHref = WikiTargetRef.decodeFragment(rawHref).ifBlank { rawHref }
            val rawLabel = a.text().ifBlank { a.parent()?.text().orEmpty() }
                .trim()
                .removePrefix("[")
                .removeSuffix("]")
                .trim()
            if (rawLabel.isNotBlank()) {
                hrefToLabel.putIfAbsent(decodedHref, rawLabel)
                hrefToLabel.putIfAbsent(rawHref, rawLabel)
            }
        }

        // 2. Extract all `ol.references` items across the full document (preserving per-group order)
        root.select("ol.references").forEach { ol ->
            val listItems = ol.select("> li[id]").ifEmpty { ol.select("li[id]") }
            listItems.forEachIndexed { idx, li ->
                val rawId = li.id().trim()
                if (rawId.isBlank()) return@forEachIndexed
                val canonicalId = WikiTargetRef.decodeFragment(rawId).ifBlank { rawId }
                val refEl = li.selectFirst(".reference-text")
                val refText = refEl?.text()?.trim()
                    ?: li.clone().apply { select(".mw-cite-backlink").remove() }
                        .text()
                        .removePrefix("↑")
                        .trim()
                val refSpans = if (parseInline != null && refEl != null) {
                    parseInline(refEl.childNodes())
                } else {
                    emptyList()
                }
                if (refText.isNotBlank() || refSpans.isNotEmpty()) {
                    val label = hrefToLabel[canonicalId]
                        ?: hrefToLabel[rawId]
                        ?: "${idx + 1}"
                    footnotes[canonicalId] = WikiFootnote(
                        id = canonicalId,
                        label = label,
                        text = refText,
                        spans = refSpans
                    )
                    idLookup[rawId] = canonicalId
                    idLookup[canonicalId] = canonicalId
                    idLookup[canonicalId.lowercase()] = canonicalId
                }
            }
        }

        // 3. Rewrite inline `<sup class="reference">` hrefs to canonical decoded IDs so lookup never misses
        root.select("sup.reference a[href]").forEach { a ->
            val rawHref = a.attr("href").removePrefix("#").trim()
            if (rawHref.isBlank()) return@forEach
            val decodedHref = WikiTargetRef.decodeFragment(rawHref).ifBlank { rawHref }
            val canonical = idLookup[rawHref]
                ?: idLookup[decodedHref]
                ?: idLookup[decodedHref.lowercase()]
                ?: decodedHref
            a.attr("href", "#$canonical")
        }

        // 4. Strip backlink arrows while keeping `ol.references` intact inside the document body
        root.select("ol.references .mw-cite-backlink").remove()

        return footnotes
    }
}
