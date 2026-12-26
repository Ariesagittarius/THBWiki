package cc.thbwiki.reader.data.parser.templates.infobox

import cc.thbwiki.reader.data.model.InfoboxGroupTone
import cc.thbwiki.reader.data.model.WikiInlineSpan
import java.net.URI

/**
 * Decoupled regex and semantic rule table for THBWiki Infobox cell parsing & classification.
 *
 * Pure Kotlin / JVM with zero Android or Compose UI dependencies so template heuristics can
 * evolve independently and stay covered by fast JVM unit tests.
 */
object InfoboxSemanticRules {

    /** Active / current affiliation group titles (e.g. `当前`, `现役`, `在籍`, `现属`, `主要`, `目前`). */
    val ACTIVE_GROUP_REGEX: Regex = Regex("^(当前|现役|在籍|现属|主要|目前).*")

    /** Historical / former affiliation group titles (e.g. `过往`, `曾属`, `前任`, `历史`, `曾用`, `已解散`, `曾经`). */
    val HISTORICAL_GROUP_REGEX: Regex = Regex("^(过往|曾属|前任|历史|曾用|已解散|曾经).*")

    /** Strict standalone email address matcher. */
    val EMAIL_REGEX: Regex = Regex("^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$")

    /** Standalone HTTP(S) bare URL matcher. */
    val BARE_URL_REGEX: Regex = Regex("^https?://[^\\s\\u3000<>\"']+$", RegexOption.IGNORE_CASE)

    /** Matches non-zero left indentation CSS declarations on grouped `<div>` containers. */
    val INDENTED_STYLE_REGEX: Regex = Regex(
        """(?:margin|padding)-left\s*:\s*(?!0(?:\.0+)?(?:px|em|rem|%)?(?:\s*;|\s*$))[^;]+""",
        RegexOption.IGNORE_CASE
    )

    /** Matches explicit inline display styles so inline `<div>` wrappers are not broken onto new lines. */
    val INLINE_DISPLAY_STYLE_REGEX: Regex = Regex(
        """display\s*:\s*inline(?:-block)?\b""",
        RegexOption.IGNORE_CASE
    )

    /** CJK / Japanese / English entity delimiter characters used outside links & brackets. */
    private val ITEM_DELIMITER_CHARS: Set<Char> = setOf(
        '\n', '\r', '、', '，', ',', ';', '；', '/', '／', '·', '•', '・', '|'
    )

    /** Characters treated as pure noise/separators between external links in an endpoint cell. */
    private val ENDPOINT_NOISE_CHARS: Set<Char> = setOf(
        ' ', '\t', '\n', '\r', '\u00A0', '\u3000',
        '、', '，', ',', ';', '；', '/', '／', '·', '•', '・', '|', '-', '—', ':', '：'
    )

    private val ENDPOINT_NOISE_WORDS: Set<String> = setOf("和", "与", "及", "&")

    private val OPENING_BRACKETS: Set<Char> = setOf('(', '（', '[', '【', '「', '『', '《')
    private val CLOSING_BRACKETS: Set<Char> = setOf(')', '）', ']', '】', '」', '』', '》')

    const val GROUP_TITLE_MAX_LENGTH: Int = 24
    const val ENDPOINT_CELL_MAX_TRAILING_CHARS: Int = 24

    fun normalizeGroupTitle(rawTitle: String): String =
        rawTitle.trim().trimEnd(':', '：').trim()

    fun normalizeNestedKey(rawKey: String): String =
        rawKey.trim().trimEnd(':', '：').trim()

    fun classifyGroupTone(rawTitle: String): InfoboxGroupTone {
        val clean = normalizeGroupTitle(rawTitle)
        if (clean.isEmpty()) return InfoboxGroupTone.NEUTRAL
        return when {
            ACTIVE_GROUP_REGEX.matches(clean) -> InfoboxGroupTone.ACTIVE
            HISTORICAL_GROUP_REGEX.matches(clean) -> InfoboxGroupTone.HISTORICAL
            else -> InfoboxGroupTone.NEUTRAL
        }
    }

    fun isEmailAddress(raw: String): Boolean = EMAIL_REGEX.matches(raw.trim())

    /**
     * Extracts and validates a clean email address from either plain text (`info@rd-sounds.com`)
     * or a `mailto:` URI (`mailto:info@rd-sounds.com?subject=...`).
     */
    fun extractEmail(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        val candidate = if (trimmed.startsWith("mailto:", ignoreCase = true)) {
            trimmed.substring(7).substringBefore('?').trim()
        } else {
            trimmed
        }
        return candidate.takeIf { EMAIL_REGEX.matches(it) }
    }

    fun isBareHttpUrl(raw: String): Boolean = BARE_URL_REGEX.matches(raw.trim())

    /**
     * Returns true when [label] is blank or simply repeats a raw URL/domain form of [targetUrl]
     * (e.g. MediaWiki `a.external.free` whose text is `http://rdsounds.blog.shinobi.jp`),
     * meaning a caller should prefer a structured key or auto-generated platform/host label.
     */
    fun isExternalUrlLabelRedundant(label: String, targetUrl: String): Boolean {
        val cleanLabel = label.trim()
        if (cleanLabel.isEmpty()) return true
        if (cleanLabel.startsWith("http://", ignoreCase = true) ||
            cleanLabel.startsWith("https://", ignoreCase = true) ||
            cleanLabel.startsWith("//") ||
            cleanLabel.startsWith("www.", ignoreCase = true)
        ) {
            return true
        }
        val normLabel = normalizeComparableUrl(cleanLabel)
        val normTarget = normalizeComparableUrl(targetUrl)
        if (normLabel.isNotEmpty() && normLabel == normTarget) return true
        val host = extractReadableHost(targetUrl)
        if (host.isNotEmpty() && normLabel == host) return true
        return false
    }

    /**
     * Pure-JVM host extraction (strips leading `www.` / `m.`) that works identically on Android
     * and in JVM unit tests without touching `android.net.Uri`.
     */
    fun extractReadableHost(url: String): String {
        val trimmed = url.trim()
        val parsedHost = runCatching { URI(trimmed).host }.getOrNull()
        val rawHost = parsedHost?.takeIf { it.isNotBlank() }
            ?: Regex("""^(?:https?:)?//([^/?#:]+)""", RegexOption.IGNORE_CASE)
                .find(trimmed)?.groupValues?.getOrNull(1).orEmpty()
        return rawHost.lowercase().removePrefix("www.").removePrefix("m.")
    }

    /**
     * Pure-JVM path segment extraction matching `extractReadableHost`.
     */
    fun extractPathSegments(url: String): List<String> {
        val trimmed = url.trim()
        val rawPath = runCatching { URI(trimmed).path }.getOrNull()
            ?: trimmed.substringAfter("://", "")
                .substringAfter('/', "")
                .substringBefore('?')
                .substringBefore('#')
        return rawPath.split('/').filter { it.isNotBlank() }
    }

    fun isPureEndpointSeparator(raw: String): Boolean {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return true
        if (trimmed in ENDPOINT_NOISE_WORDS) return true
        return trimmed.all { it in ENDPOINT_NOISE_CHARS }
    }

    fun hasIndentedStyle(styleAttr: String): Boolean =
        styleAttr.isNotBlank() && INDENTED_STYLE_REGEX.containsMatchIn(styleAttr)

    fun hasInlineDisplayStyle(styleAttr: String): Boolean =
        styleAttr.isNotBlank() && INLINE_DISPLAY_STYLE_REGEX.containsMatchIn(styleAttr)

    /**
     * Safely splits a group body's [WikiInlineSpan] sequence into discrete entity items.
     *
     * Rules:
     * 1. [WikiInlineSpan.Link] (and all non-text atomic spans like Ruby/Heimu/FootnoteRef) are
     *    NEVER split internally, preserving entity names containing commas, ampersands, or slashes
     *    (e.g. `Color&Color+`, `A, B`, `Foo/Bar`).
     * 2. Only [WikiInlineSpan.Text] spans outside matching brackets/parentheses are split along
     *    CJK/Japanese/English separators (`、`, `，`, `,`, `;`, `；`, `/`, `·`, `\n`, etc.), so
     *    parenthetical annotations like `凋叶棕（主催、编曲）` stay attached to their entity.
     * 3. Two adjacent [WikiInlineSpan.Link] spans separated purely by whitespace also split into
     *    distinct items, while ordinary spaces inside plain text (e.g. `Sound Horizon`) do not.
     */
    fun splitGroupItems(spans: List<WikiInlineSpan>): List<List<WikiInlineSpan>> {
        if (spans.isEmpty()) return emptyList()

        val items = mutableListOf<List<WikiInlineSpan>>()
        val current = mutableListOf<WikiInlineSpan>()
        var bracketDepth = 0

        fun flushCurrent() {
            val trimmed = trimBoundaryWhitespace(current)
            if (trimmed.isNotEmpty()) {
                items += trimmed
            }
            current.clear()
        }

        for (i in spans.indices) {
            val span = spans[i]
            if (span !is WikiInlineSpan.Text) {
                if (span is WikiInlineSpan.Link &&
                    bracketDepth == 0 &&
                    current.isNotEmpty() &&
                    current.last() is WikiInlineSpan.Link
                ) {
                    flushCurrent()
                }
                current += span
                continue
            }

            val text = span.text
            if (text.isEmpty()) continue

            // Whitespace-only gap sitting directly between two top-level links splits them
            if (bracketDepth == 0 &&
                text.isBlank() &&
                !text.contains('\n') &&
                !text.contains('\r')
            ) {
                val prevNonBlankIsLink = current.lastOrNull() is WikiInlineSpan.Link
                val nextIsLink = spans.getOrNull(i + 1) is WikiInlineSpan.Link
                if (prevNonBlankIsLink && nextIsLink) {
                    flushCurrent()
                    continue
                }
            }

            val chunk = StringBuilder()
            fun emitChunk() {
                if (chunk.isNotEmpty()) {
                    current += span.copy(text = chunk.toString())
                    chunk.setLength(0)
                }
            }

            for (ch in text) {
                when {
                    ch in OPENING_BRACKETS -> {
                        bracketDepth++
                        chunk.append(ch)
                    }
                    ch in CLOSING_BRACKETS -> {
                        if (bracketDepth > 0) bracketDepth--
                        chunk.append(ch)
                    }
                    bracketDepth == 0 && ch in ITEM_DELIMITER_CHARS -> {
                        emitChunk()
                        flushCurrent()
                    }
                    else -> chunk.append(ch)
                }
            }
            emitChunk()
        }

        flushCurrent()
        return items
    }

    private fun trimBoundaryWhitespace(spans: List<WikiInlineSpan>): List<WikiInlineSpan> {
        if (spans.isEmpty()) return emptyList()
        val list = spans.toMutableList()
        while (list.isNotEmpty()) {
            val first = list.first()
            if (first is WikiInlineSpan.Text) {
                val trimmed = first.text.trimStart()
                if (trimmed.isEmpty()) {
                    list.removeAt(0)
                } else {
                    if (trimmed != first.text) list[0] = first.copy(text = trimmed)
                    break
                }
            } else {
                break
            }
        }
        while (list.isNotEmpty()) {
            val last = list.last()
            if (last is WikiInlineSpan.Text) {
                val trimmed = last.text.trimEnd()
                if (trimmed.isEmpty()) {
                    list.removeAt(list.lastIndex)
                } else {
                    if (trimmed != last.text) list[list.lastIndex] = last.copy(text = trimmed)
                    break
                }
            } else {
                break
            }
        }
        return list
    }

    private fun normalizeComparableUrl(raw: String): String =
        raw.trim()
            .lowercase()
            .removePrefix("https://")
            .removePrefix("http://")
            .removePrefix("//")
            .removePrefix("www.")
            .trimEnd('/')
}
