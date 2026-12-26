package cc.thbwiki.reader.data.model

import java.net.URLDecoder
import java.net.URLEncoder

/**
 * Pure, zero-Android-dependency utilities for extracting, normalizing, encoding, and security-filtering
 * custom MediaWiki `#urlget` query parameters across internal links, deep links, and `api.php?action=parse`.
 */
object WikiQueryParams {

    const val MAX_PARAM_COUNT: Int = 24
    const val MAX_KEY_LENGTH: Int = 64
    const val MAX_VALUE_LENGTH: Int = 512
    const val MAX_TOTAL_QUERY_LENGTH: Int = 2048

    /**
     * MediaWiki page-control query parameters stripped when extracting custom `#urlget` parameters
     * from internal links (`/Page?k=v` or `index.php?title=Page&k=v`).
     */
    val PAGE_CONTROL_PARAMS: Set<String> = setOf(
        "title",
        "action",
        "oldid",
        "diff",
        "veaction",
        "redlink",
        "printable",
        "useskin",
        "uselang",
        "section",
        "direction",
        "curid",
        "variant",
        "mobileaction",
        "redirect",
        "safemode",
        "debug",
        "diffonly",
        "returnto",
        "returntoquery",
        "returntoanchor"
    )

    /**
     * MediaWiki Action API & `action=parse` reserved parameters that MUST NEVER be supplied via
     * arbitrary wiki links, preventing link-driven tampering with API behavior or auth assertions.
     */
    val API_PARSE_RESERVED_PARAMS: Set<String> = setOf(
        // Core API & format control
        "action",
        "format",
        "formatversion",
        "utf8",
        "ascii",
        "callback",
        "origin",
        "crossorigin",
        "maxlag",
        "requestid",
        "servedby",
        "curtimestamp",
        "responselanginfo",
        "uselang",
        "variant",
        "smaxage",
        "maxage",
        // Error & localization control
        "errorformat",
        "errorsuselocal",
        "errorlang",
        // Authentication / CSRF / assertion control
        "assert",
        "assertuser",
        "assertnameduser",
        "token",
        "centralauthtoken",
        // action=parse target & rendering overrides
        "page",
        "pageid",
        "oldid",
        "revid",
        "title",
        "text",
        "summary",
        "prop",
        "redirects",
        "section",
        "sectiontitle",
        "pst",
        "onlypst",
        "effectivelanglinks",
        "sectionpreview",
        "preview",
        "disablelimitreport",
        "disableeditsection",
        "disabletoc",
        "disabletidy",
        "mobileformat",
        "contentformat",
        "contentmodel",
        "wrapoutputclass",
        "parsoid",
        "skin",
        "useskin"
    )

    /**
     * Returns true when [rawQuery] structurally looks like a `key=value(&key2=value2)*` query string,
     * distinguishing dynamic targets (`展会同人志列表?e=C100`) from literal titles ending or containing `?`
     * (`Who Done It?`, `What? Really?`).
     */
    fun isLikelyQueryString(rawQuery: String): Boolean {
        val trimmed = rawQuery.trim()
        if (trimmed.isEmpty()) return false
        var hasValidPair = false
        for (segment in trimmed.split('&')) {
            if (segment.isEmpty()) continue
            val eqIdx = segment.indexOf('=')
            if (eqIdx <= 0) return false
            val rawKey = segment.substring(0, eqIdx)
            val decodedKey = decodeQueryComponent(rawKey)
            if (!isValidParamKey(decodedKey)) return false
            hasValidPair = true
        }
        return hasValidPair
    }

    /**
     * Extracts the raw (still percent-encoded) value of [key] from [rawQuery], matched case-insensitively.
     */
    fun extractRawQueryParam(rawQuery: String?, key: String): String? {
        if (rawQuery.isNullOrBlank()) return null
        for (pair in rawQuery.split('&')) {
            if (pair.isEmpty()) continue
            val eqIdx = pair.indexOf('=')
            if (eqIdx <= 0) continue
            val k = decodeQueryComponent(pair.substring(0, eqIdx))
            if (k.equals(key, ignoreCase = true)) {
                return pair.substring(eqIdx + 1)
            }
        }
        return null
    }

    /**
     * Parses a URL query string into ordered key-value pairs, optionally stripping MediaWiki
     * [PAGE_CONTROL_PARAMS] and enforcing key/value/count length limits.
     */
    fun parseRawQuery(
        rawQuery: String?,
        stripPageControlParams: Boolean = true
    ): Map<String, String> {
        if (rawQuery.isNullOrBlank()) return emptyMap()
        val result = LinkedHashMap<String, String>()
        var totalChars = 0
        for (pair in rawQuery.split('&')) {
            if (pair.isEmpty()) continue
            val eqIdx = pair.indexOf('=')
            if (eqIdx <= 0) continue
            val key = decodeQueryComponent(pair.substring(0, eqIdx))
            if (!isValidParamKey(key)) continue
            if (stripPageControlParams && key.lowercase() in PAGE_CONTROL_PARAMS) continue
            val value = sanitizeValue(decodeQueryComponent(pair.substring(eqIdx + 1))) ?: continue
            val isNewKey = !result.containsKey(key)
            if (isNewKey && result.size >= MAX_PARAM_COUNT) break
            val addedCost = key.length + value.length + 2
            if (isNewKey && totalChars + addedCost > MAX_TOTAL_QUERY_LENGTH) break
            result[key] = value
            if (isNewKey) totalChars += addedCost
        }
        return result
    }

    /**
     * Pure security filter applied before appending custom query parameters onto
     * `GET api.php?action=parse`. Strictly removes all MediaWiki API reserved keys
     * ([API_PARSE_RESERVED_PARAMS]), rejects malformed/control-character keys or values,
     * and enforces count + length caps to prevent oversized/malicious URLs.
     */
    fun sanitizeApiParseExtraParams(params: Map<String, String>): Map<String, String> {
        if (params.isEmpty()) return emptyMap()
        val filtered = LinkedHashMap<String, String>()
        val seenLowerKeys = HashSet<String>()
        var totalChars = 0
        for ((rawKey, rawValue) in params) {
            if (filtered.size >= MAX_PARAM_COUNT) break
            if (!isValidParamKey(rawKey)) continue
            val key = rawKey
            val lowerKey = key.lowercase()
            if (lowerKey in API_PARSE_RESERVED_PARAMS) continue
            if (!seenLowerKeys.add(lowerKey)) continue
            val value = sanitizeValue(rawValue) ?: continue
            val pairCost = key.length + value.length + 2
            if (totalChars + pairCost > MAX_TOTAL_QUERY_LENGTH) break
            filtered[key] = value
            totalChars += pairCost
        }
        return filtered
    }

    /**
     * Encodes [params] into a deterministic percent-encoded query string (`k1=v1&k2=v2`).
     */
    fun encodeQueryString(params: Map<String, String>): String {
        if (params.isEmpty()) return ""
        return params.entries.joinToString("&") { (k, v) ->
            "${encodeQueryComponent(k)}=${encodeQueryComponent(v)}"
        }
    }

    /**
     * Canonical comparison key (sorted by key) so `{a=1, b=2}` and `{b=2, a=1}` compare equal.
     */
    fun canonicalQueryKey(params: Map<String, String>): String {
        if (params.isEmpty()) return ""
        return params.entries
            .sortedBy { it.key }
            .joinToString("&") { (k, v) ->
                "${encodeQueryComponent(k)}=${encodeQueryComponent(v)}"
            }
    }

    fun decodeQueryComponent(raw: String): String =
        runCatching { URLDecoder.decode(raw, "UTF-8") }.getOrDefault(raw)

    fun encodeQueryComponent(value: String): String =
        runCatching { URLEncoder.encode(value, "UTF-8").replace("+", "%20") }.getOrDefault(value)

    private fun isValidParamKey(key: String): Boolean {
        if (key.isEmpty() || key.length > MAX_KEY_LENGTH) return false
        for (ch in key) {
            if (ch.isISOControl() || ch.isWhitespace()) return false
            if (ch == '?' || ch == '#' || ch == '&' || ch == '=') return false
        }
        return true
    }

    private fun sanitizeValue(value: String): String? {
        if (value.length > MAX_VALUE_LENGTH) return null
        for (ch in value) {
            if (ch == '\u0000' || ch == '\r' || ch == '\n') return null
        }
        return value
    }
}
