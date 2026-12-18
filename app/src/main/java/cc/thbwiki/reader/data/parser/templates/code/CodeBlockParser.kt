package cc.thbwiki.reader.data.parser.templates.code

import cc.thbwiki.reader.data.model.WikiBlock
import org.jsoup.nodes.Element

/**
 * Decoupled parser for MediaWiki SyntaxHighlight (`<div class="mw-highlight mw-highlight-lang-*">`).
 */
object CodeBlockParser {

    fun parse(el: Element): WikiBlock.CodeBlock? {
        val pre = el.selectFirst("pre") ?: return null
        val code = pre.wholeText().replace("\r\n", "\n").trim('\n')
        if (code.isBlank()) return null

        val langClass = el.classNames().firstOrNull { it.startsWith("mw-highlight-lang-") }
        val lang = langClass?.removePrefix("mw-highlight-lang-")?.uppercase().orEmpty()
            .let { if (it == "TEXT") "" else it }

        return WikiBlock.CodeBlock(
            language = lang,
            code = code
        )
    }
}
