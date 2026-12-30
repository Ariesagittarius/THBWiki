package cc.thbwiki.reader.data.json

/**
 * Pure Kotlin, Android-free RFC 8259 JSON lexer, recursive-descent parser, validator,
 * order-preserving visual tree model, and formatter for THBWiki JSON pages.
 */

enum class JsonTokenType {
    LBRACE,
    RBRACE,
    LBRACKET,
    RBRACKET,
    COLON,
    COMMA,
    KEY,
    STRING,
    NUMBER,
    BOOLEAN,
    NULL,
    ERROR
}

data class JsonToken(
    val type: JsonTokenType,
    val startOffset: Int,
    val endOffset: Int,
    val text: String
)

enum class JsonDiagnosticSeverity {
    ERROR,
    WARNING
}

data class JsonDiagnostic(
    val severity: JsonDiagnosticSeverity,
    val startOffset: Int,
    val endOffset: Int,
    val line: Int,
    val column: Int,
    val message: String
)

enum class JsonValueKind(val label: String, val badge: String) {
    STRING("文本", "Str"),
    NUMBER("数字", "Num"),
    BOOLEAN("布尔", "Bool"),
    NULL("空值", "Null"),
    OBJECT("对象", "{}"),
    ARRAY("数组", "[]")
}

sealed interface JsonTreeNode {
    val kind: JsonValueKind

    data class ObjectNode(val entries: List<JsonObjectEntry>) : JsonTreeNode {
        override val kind: JsonValueKind get() = JsonValueKind.OBJECT
    }

    data class ArrayNode(val items: List<JsonArrayItem>) : JsonTreeNode {
        override val kind: JsonValueKind get() = JsonValueKind.ARRAY
    }

    data class StringNode(val value: String) : JsonTreeNode {
        override val kind: JsonValueKind get() = JsonValueKind.STRING
    }

    data class NumberNode(val raw: String) : JsonTreeNode {
        override val kind: JsonValueKind get() = JsonValueKind.NUMBER
    }

    data class BoolNode(val value: Boolean) : JsonTreeNode {
        override val kind: JsonValueKind get() = JsonValueKind.BOOLEAN
    }

    data object NullNode : JsonTreeNode {
        override val kind: JsonValueKind get() = JsonValueKind.NULL
    }
}

data class JsonObjectEntry(
    val id: Long,
    val key: String,
    val value: JsonTreeNode
)

data class JsonArrayItem(
    val id: Long,
    val value: JsonTreeNode
)

sealed interface JsonPathSegment {
    data class ObjectKey(val index: Int, val key: String) : JsonPathSegment
    data class ArrayIndex(val index: Int) : JsonPathSegment
}

data class JsonIndentStyle(
    val unit: String = "\t",
    val minify: Boolean = false
)

data class JsonParseResult(
    val root: JsonTreeNode?,
    val diagnostics: List<JsonDiagnostic>,
    val detectedIndent: JsonIndentStyle
) {
    val isValid: Boolean get() = root != null && diagnostics.none { it.severity == JsonDiagnosticSeverity.ERROR }
    val firstError: JsonDiagnostic? get() = diagnostics.firstOrNull { it.severity == JsonDiagnosticSeverity.ERROR }
}

/**
 * Fast single-pass JSON tokenizer with object-key classification for syntax highlighting.
 */
object JsonLexer {

    fun tokenize(source: String): List<JsonToken> {
        val len = source.length
        if (len == 0) return emptyList()
        val raw = ArrayList<JsonToken>(64)
        var i = 0

        while (i < len) {
            val ch = source[i]
            when {
                ch == ' ' || ch == '\t' || ch == '\r' || ch == '\n' -> i++
                ch == '{' -> {
                    raw.add(JsonToken(JsonTokenType.LBRACE, i, i + 1, "{"))
                    i++
                }
                ch == '}' -> {
                    raw.add(JsonToken(JsonTokenType.RBRACE, i, i + 1, "}"))
                    i++
                }
                ch == '[' -> {
                    raw.add(JsonToken(JsonTokenType.LBRACKET, i, i + 1, "["))
                    i++
                }
                ch == ']' -> {
                    raw.add(JsonToken(JsonTokenType.RBRACKET, i, i + 1, "]"))
                    i++
                }
                ch == ':' -> {
                    raw.add(JsonToken(JsonTokenType.COLON, i, i + 1, ":"))
                    i++
                }
                ch == ',' -> {
                    raw.add(JsonToken(JsonTokenType.COMMA, i, i + 1, ","))
                    i++
                }
                ch == '"' -> {
                    val start = i
                    i++
                    var closed = false
                    while (i < len) {
                        val c = source[i]
                        if (c == '\\') {
                            i += if (i + 1 < len) 2 else 1
                        } else if (c == '"') {
                            i++
                            closed = true
                            break
                        } else if (c == '\n' || c == '\r') {
                            break
                        } else {
                            i++
                        }
                    }
                    raw.add(
                        JsonToken(
                            type = if (closed) JsonTokenType.STRING else JsonTokenType.ERROR,
                            startOffset = start,
                            endOffset = i,
                            text = source.substring(start, i)
                        )
                    )
                }
                ch == '-' || ch in '0'..'9' -> {
                    val start = i
                    if (ch == '-') i++
                    while (i < len && source[i] in '0'..'9') i++
                    if (i < len && source[i] == '.') {
                        i++
                        while (i < len && source[i] in '0'..'9') i++
                    }
                    if (i < len && (source[i] == 'e' || source[i] == 'E')) {
                        i++
                        if (i < len && (source[i] == '+' || source[i] == '-')) i++
                        while (i < len && source[i] in '0'..'9') i++
                    }
                    val tokText = source.substring(start, i)
                    val valid = JsonDocumentEngine.isValidJsonNumber(tokText)
                    raw.add(
                        JsonToken(
                            type = if (valid) JsonTokenType.NUMBER else JsonTokenType.ERROR,
                            startOffset = start,
                            endOffset = i,
                            text = tokText
                        )
                    )
                }
                ch in 'a'..'z' || ch in 'A'..'Z' -> {
                    val start = i
                    while (i < len && (source[i].isLetterOrDigit() || source[i] == '_')) i++
                    val word = source.substring(start, i)
                    val type = when (word) {
                        "true", "false" -> JsonTokenType.BOOLEAN
                        "null" -> JsonTokenType.NULL
                        else -> JsonTokenType.ERROR
                    }
                    raw.add(JsonToken(type, start, i, word))
                }
                else -> {
                    raw.add(JsonToken(JsonTokenType.ERROR, i, i + 1, ch.toString()))
                    i++
                }
            }
        }

        // Promote STRING tokens immediately followed by COLON to KEY for clear syntax highlighting.
        for (idx in 0 until raw.size - 1) {
            if (raw[idx].type == JsonTokenType.STRING && raw[idx + 1].type == JsonTokenType.COLON) {
                raw[idx] = raw[idx].copy(type = JsonTokenType.KEY)
            }
        }
        return raw
    }
}

object JsonDocumentEngine {

    private val NUMBER_REGEX = Regex("""^-?(?:0|[1-9]\d*)(?:\.\d+)?(?:[eE][+-]?\d+)?$""")

    fun isValidJsonNumber(raw: String): Boolean = NUMBER_REGEX.matches(raw.trim())

    fun detectIndentStyle(source: String): JsonIndentStyle {
        if (source.isBlank()) return JsonIndentStyle(unit = "\t", minify = false)
        val lines = source.lineSequence()
        var hasNewlines = false
        for (line in lines) {
            if (line.isEmpty()) continue
            if (line[0] == '\t') return JsonIndentStyle(unit = "\t", minify = false)
            if (line[0] == ' ') {
                var spaces = 0
                while (spaces < line.length && line[spaces] == ' ') spaces++
                if (spaces in 1..8) {
                    val unit = if (spaces >= 4) "    " else "  "
                    return JsonIndentStyle(unit = unit, minify = false)
                }
            }
        }
        if ('\n' in source) hasNewlines = true
        return if (hasNewlines) JsonIndentStyle(unit = "  ", minify = false) else JsonIndentStyle(unit = "  ", minify = false)
    }

    fun parse(source: String): JsonParseResult {
        val indent = detectIndentStyle(source)
        if (source.isBlank()) {
            return JsonParseResult(root = null, diagnostics = emptyList(), detectedIndent = indent)
        }
        val parser = RecursiveParser(source)
        val root = parser.parseDocument()
        return JsonParseResult(
            root = root,
            diagnostics = parser.diagnostics,
            detectedIndent = indent
        )
    }

    fun serialize(
        node: JsonTreeNode,
        indentStyle: JsonIndentStyle = JsonIndentStyle(unit = "\t", minify = false)
    ): String {
        val sb = StringBuilder(256)
        writeNode(sb, node, indentStyle, depth = 0)
        return sb.toString()
    }

    fun format(
        source: String,
        indentUnit: String = "  ",
        minify: Boolean = false,
        sortKeys: Boolean = false
    ): Result<String> {
        val parsed = parse(source)
        val root = parsed.root
        if (root == null || !parsed.isValid) {
            val err = parsed.firstError
            val msg = if (err != null) "第 ${err.line} 行第 ${err.column} 列：${err.message}" else "JSON 语法无效"
            return Result.failure(IllegalArgumentException(msg))
        }
        val finalRoot = if (sortKeys) sortKeysRecursively(root) else root
        return Result.success(serialize(finalRoot, JsonIndentStyle(unit = indentUnit, minify = minify)))
    }

    fun sortKeysRecursively(node: JsonTreeNode): JsonTreeNode = when (node) {
        is JsonTreeNode.ObjectNode -> JsonTreeNode.ObjectNode(
            node.entries
                .sortedBy { it.key }
                .map { it.copy(value = sortKeysRecursively(it.value)) }
        )
        is JsonTreeNode.ArrayNode -> JsonTreeNode.ArrayNode(
            node.items.map { it.copy(value = sortKeysRecursively(it.value)) }
        )
        else -> node
    }

    fun defaultNodeForKind(kind: JsonValueKind, current: JsonTreeNode? = null): JsonTreeNode = when (kind) {
        JsonValueKind.STRING -> when (current) {
            is JsonTreeNode.StringNode -> current
            is JsonTreeNode.NumberNode -> JsonTreeNode.StringNode(current.raw)
            is JsonTreeNode.BoolNode -> JsonTreeNode.StringNode(current.value.toString())
            else -> JsonTreeNode.StringNode("")
        }
        JsonValueKind.NUMBER -> when (current) {
            is JsonTreeNode.NumberNode -> current
            is JsonTreeNode.StringNode -> if (isValidJsonNumber(current.value)) JsonTreeNode.NumberNode(current.value.trim()) else JsonTreeNode.NumberNode("0")
            is JsonTreeNode.BoolNode -> JsonTreeNode.NumberNode(if (current.value) "1" else "0")
            else -> JsonTreeNode.NumberNode("0")
        }
        JsonValueKind.BOOLEAN -> when (current) {
            is JsonTreeNode.BoolNode -> current
            is JsonTreeNode.StringNode -> JsonTreeNode.BoolNode(current.value.equals("true", ignoreCase = true))
            is JsonTreeNode.NumberNode -> JsonTreeNode.BoolNode(current.raw != "0")
            else -> JsonTreeNode.BoolNode(false)
        }
        JsonValueKind.NULL -> JsonTreeNode.NullNode
        JsonValueKind.OBJECT -> (current as? JsonTreeNode.ObjectNode) ?: JsonTreeNode.ObjectNode(emptyList())
        JsonValueKind.ARRAY -> (current as? JsonTreeNode.ArrayNode) ?: JsonTreeNode.ArrayNode(emptyList())
    }

    fun resolveNodeAtPath(root: JsonTreeNode, path: List<JsonPathSegment>): JsonTreeNode? {
        var cur: JsonTreeNode = root
        for (seg in path) {
            cur = when (seg) {
                is JsonPathSegment.ObjectKey -> {
                    val obj = cur as? JsonTreeNode.ObjectNode ?: return null
                    obj.entries.getOrNull(seg.index)?.value
                        ?: obj.entries.firstOrNull { it.key == seg.key }?.value
                        ?: return null
                }
                is JsonPathSegment.ArrayIndex -> {
                    val arr = cur as? JsonTreeNode.ArrayNode ?: return null
                    arr.items.getOrNull(seg.index)?.value ?: return null
                }
            }
        }
        return cur
    }

    fun updateNodeAtPath(
        root: JsonTreeNode,
        path: List<JsonPathSegment>,
        transform: (JsonTreeNode) -> JsonTreeNode
    ): JsonTreeNode {
        if (path.isEmpty()) return transform(root)
        val head = path.first()
        val tail = path.drop(1)
        return when (head) {
            is JsonPathSegment.ObjectKey -> {
                val obj = root as? JsonTreeNode.ObjectNode ?: return root
                val idx = head.index.takeIf { it in obj.entries.indices } ?: return root
                val nextEntries = obj.entries.toMutableList()
                val old = nextEntries[idx]
                nextEntries[idx] = old.copy(value = updateNodeAtPath(old.value, tail, transform))
                JsonTreeNode.ObjectNode(nextEntries)
            }
            is JsonPathSegment.ArrayIndex -> {
                val arr = root as? JsonTreeNode.ArrayNode ?: return root
                val idx = head.index.takeIf { it in arr.items.indices } ?: return root
                val nextItems = arr.items.toMutableList()
                val old = nextItems[idx]
                nextItems[idx] = old.copy(value = updateNodeAtPath(old.value, tail, transform))
                JsonTreeNode.ArrayNode(nextItems)
            }
        }
    }

    fun nextUniqueId(root: JsonTreeNode): Long {
        var maxId = 0L
        fun walk(node: JsonTreeNode) {
            when (node) {
                is JsonTreeNode.ObjectNode -> {
                    for (entry in node.entries) {
                        if (entry.id > maxId) maxId = entry.id
                        walk(entry.value)
                    }
                }
                is JsonTreeNode.ArrayNode -> {
                    for (item in node.items) {
                        if (item.id > maxId) maxId = item.id
                        walk(item.value)
                    }
                }
                else -> Unit
            }
        }
        walk(root)
        return maxId + 1L
    }

    fun escapeJsonString(value: String): String {
        val sb = StringBuilder(value.length + 8)
        sb.append('"')
        for (ch in value) {
            when (ch) {
                '"' -> sb.append("\\\"")
                '\\' -> sb.append("\\\\")
                '\b' -> sb.append("\\b")
                '\u000C' -> sb.append("\\f")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                else -> {
                    if (ch.code < 0x20) {
                        sb.append("\\u")
                        sb.append(ch.code.toString(16).padStart(4, '0'))
                    } else {
                        sb.append(ch)
                    }
                }
            }
        }
        sb.append('"')
        return sb.toString()
    }

    private fun writeNode(
        sb: StringBuilder,
        node: JsonTreeNode,
        style: JsonIndentStyle,
        depth: Int
    ) {
        when (node) {
            is JsonTreeNode.StringNode -> sb.append(escapeJsonString(node.value))
            is JsonTreeNode.NumberNode -> sb.append(node.raw)
            is JsonTreeNode.BoolNode -> sb.append(if (node.value) "true" else "false")
            JsonTreeNode.NullNode -> sb.append("null")
            is JsonTreeNode.ObjectNode -> {
                if (node.entries.isEmpty()) {
                    sb.append("{}")
                    return
                }
                sb.append('{')
                if (!style.minify) sb.append('\n')
                node.entries.forEachIndexed { idx, entry ->
                    if (!style.minify) repeat(depth + 1) { sb.append(style.unit) }
                    sb.append(escapeJsonString(entry.key))
                    sb.append(if (style.minify) ":" else ": ")
                    writeNode(sb, entry.value, style, depth + 1)
                    if (idx < node.entries.lastIndex) sb.append(',')
                    if (!style.minify) sb.append('\n')
                }
                if (!style.minify) repeat(depth) { sb.append(style.unit) }
                sb.append('}')
            }
            is JsonTreeNode.ArrayNode -> {
                if (node.items.isEmpty()) {
                    sb.append("[]")
                    return
                }
                sb.append('[')
                if (!style.minify) sb.append('\n')
                node.items.forEachIndexed { idx, item ->
                    if (!style.minify) repeat(depth + 1) { sb.append(style.unit) }
                    writeNode(sb, item.value, style, depth + 1)
                    if (idx < node.items.lastIndex) sb.append(',')
                    if (!style.minify) sb.append('\n')
                }
                if (!style.minify) repeat(depth) { sb.append(style.unit) }
                sb.append(']')
            }
        }
    }

    private class RecursiveParser(private val src: String) {
        private val len = src.length
        private var pos = 0
        private var idSeq = 1L
        val diagnostics = ArrayList<JsonDiagnostic>()

        private val lineStarts: IntArray by lazy {
            val list = ArrayList<Int>(64)
            list.add(0)
            for (idx in 0 until len) {
                if (src[idx] == '\n') list.add(idx + 1)
            }
            list.toIntArray()
        }

        private fun lineCol(offset: Int): Pair<Int, Int> {
            val clamped = offset.coerceIn(0, len)
            var lo = 0
            var hi = lineStarts.lastIndex
            while (lo <= hi) {
                val mid = (lo + hi) ushr 1
                if (lineStarts[mid] <= clamped) lo = mid + 1 else hi = mid - 1
            }
            val ln = hi.coerceAtLeast(0)
            return (ln + 1) to (clamped - lineStarts[ln] + 1)
        }

        private fun addError(start: Int, end: Int, message: String) {
            val s = start.coerceIn(0, len)
            val e = end.coerceIn(s, len).let { if (it == s && s < len) s + 1 else it }
            val (line, col) = lineCol(s)
            diagnostics.add(JsonDiagnostic(JsonDiagnosticSeverity.ERROR, s, e, line, col, message))
        }

        private fun addWarning(start: Int, end: Int, message: String) {
            val s = start.coerceIn(0, len)
            val e = end.coerceIn(s, len).let { if (it == s && s < len) s + 1 else it }
            val (line, col) = lineCol(s)
            diagnostics.add(JsonDiagnostic(JsonDiagnosticSeverity.WARNING, s, e, line, col, message))
        }

        private fun skipWs() {
            while (pos < len) {
                val c = src[pos]
                if (c == ' ' || c == '\t' || c == '\r' || c == '\n') pos++ else break
            }
        }

        fun parseDocument(): JsonTreeNode? {
            skipWs()
            if (pos >= len) return null
            val root = parseValue() ?: return null
            skipWs()
            if (pos < len) {
                addError(pos, (pos + 1).coerceAtMost(len), "根元素后存在多余内容")
                return null
            }
            return root
        }

        private fun parseValue(): JsonTreeNode? {
            skipWs()
            if (pos >= len) {
                addError(pos, pos, "意外到达文件末尾")
                return null
            }
            return when (val ch = src[pos]) {
                '{' -> parseObject()
                '[' -> parseArray()
                '"' -> parseString()?.let { JsonTreeNode.StringNode(it.first) }
                't' -> parseLiteral("true", JsonTreeNode.BoolNode(true))
                'f' -> parseLiteral("false", JsonTreeNode.BoolNode(false))
                'n' -> parseLiteral("null", JsonTreeNode.NullNode)
                '-', in '0'..'9' -> parseNumber()
                else -> {
                    addError(pos, pos + 1, "无效字符 '$ch'")
                    null
                }
            }
        }

        private fun parseObject(): JsonTreeNode.ObjectNode? {
            val openPos = pos
            pos++ // '{'
            skipWs()
            val entries = ArrayList<JsonObjectEntry>()
            val seenKeys = HashSet<String>()

            if (pos < len && src[pos] == '}') {
                pos++
                return JsonTreeNode.ObjectNode(entries)
            }

            while (pos < len) {
                skipWs()
                if (pos >= len) {
                    addError(openPos, openPos + 1, "对象缺少闭合 '}'")
                    return null
                }
                if (src[pos] == '}') {
                    addError(pos, pos + 1, "对象存在多余尾部逗号")
                    return null
                }
                if (src[pos] != '"') {
                    addError(pos, pos + 1, "对象键必须使用双引号")
                    return null
                }
                val keyStart = pos
                val parsedKey = parseString() ?: return null
                val (keyText, keyEnd) = parsedKey
                if (!seenKeys.add(keyText)) {
                    addWarning(keyStart, keyEnd, "重复键 \"$keyText\"")
                }
                skipWs()
                if (pos >= len || src[pos] != ':') {
                    addError(pos, (pos + 1).coerceAtMost(len), "键 \"$keyText\" 后缺少 ':'")
                    return null
                }
                pos++ // ':'
                val value = parseValue() ?: return null
                entries.add(JsonObjectEntry(id = idSeq++, key = keyText, value = value))
                skipWs()
                if (pos >= len) {
                    addError(openPos, openPos + 1, "对象缺少闭合 '}'")
                    return null
                }
                when (src[pos]) {
                    ',' -> {
                        val commaPos = pos
                        pos++
                        skipWs()
                        if (pos < len && src[pos] == '}') {
                            addError(commaPos, commaPos + 1, "对象末尾不允许有多余逗号")
                            return null
                        }
                    }
                    '}' -> {
                        pos++
                        return JsonTreeNode.ObjectNode(entries)
                    }
                    else -> {
                        addError(pos, pos + 1, "对象成员后缺少 ',' 或 '}'")
                        return null
                    }
                }
            }
            addError(openPos, openPos + 1, "对象缺少闭合 '}'")
            return null
        }

        private fun parseArray(): JsonTreeNode.ArrayNode? {
            val openPos = pos
            pos++ // '['
            skipWs()
            val items = ArrayList<JsonArrayItem>()

            if (pos < len && src[pos] == ']') {
                pos++
                return JsonTreeNode.ArrayNode(items)
            }

            while (pos < len) {
                skipWs()
                if (pos >= len) {
                    addError(openPos, openPos + 1, "数组缺少闭合 ']'")
                    return null
                }
                if (src[pos] == ']') {
                    addError(pos, pos + 1, "数组存在多余尾部逗号")
                    return null
                }
                val value = parseValue() ?: return null
                items.add(JsonArrayItem(id = idSeq++, value = value))
                skipWs()
                if (pos >= len) {
                    addError(openPos, openPos + 1, "数组缺少闭合 ']'")
                    return null
                }
                when (src[pos]) {
                    ',' -> {
                        val commaPos = pos
                        pos++
                        skipWs()
                        if (pos < len && src[pos] == ']') {
                            addError(commaPos, commaPos + 1, "数组末尾不允许有多余逗号")
                            return null
                        }
                    }
                    ']' -> {
                        pos++
                        return JsonTreeNode.ArrayNode(items)
                    }
                    else -> {
                        addError(pos, pos + 1, "数组元素后缺少 ',' 或 ']'")
                        return null
                    }
                }
            }
            addError(openPos, openPos + 1, "数组缺少闭合 ']'")
            return null
        }

        private fun parseString(): Pair<String, Int>? {
            val start = pos
            pos++ // '"'
            val sb = StringBuilder()
            while (pos < len) {
                val c = src[pos]
                when {
                    c == '"' -> {
                        pos++
                        return sb.toString() to pos
                    }
                    c == '\\' -> {
                        pos++
                        if (pos >= len) {
                            addError(start, pos, "字符串转义未闭合")
                            return null
                        }
                        when (val esc = src[pos]) {
                            '"' -> { sb.append('"'); pos++ }
                            '\\' -> { sb.append('\\'); pos++ }
                            '/' -> { sb.append('/'); pos++ }
                            'b' -> { sb.append('\b'); pos++ }
                            'f' -> { sb.append('\u000C'); pos++ }
                            'n' -> { sb.append('\n'); pos++ }
                            'r' -> { sb.append('\r'); pos++ }
                            't' -> { sb.append('\t'); pos++ }
                            'u' -> {
                                if (pos + 4 >= len) {
                                    addError(pos - 1, len, "无效 Unicode 转义")
                                    return null
                                }
                                val hex = src.substring(pos + 1, pos + 5)
                                val code = hex.toIntOrNull(16)
                                if (code == null) {
                                    addError(pos - 1, pos + 5, "无效 Unicode 转义 \\u$hex")
                                    return null
                                }
                                sb.append(code.toChar())
                                pos += 5
                            }
                            else -> {
                                addError(pos - 1, pos + 1, "无效转义字符 \\$esc")
                                return null
                            }
                        }
                    }
                    c.code < 0x20 -> {
                        addError(pos, pos + 1, "字符串中存在未转义控制字符")
                        return null
                    }
                    else -> {
                        sb.append(c)
                        pos++
                    }
                }
            }
            addError(start, len, "字符串缺少闭合双引号")
            return null
        }

        private fun parseNumber(): JsonTreeNode.NumberNode? {
            val start = pos
            if (src[pos] == '-') pos++
            if (pos >= len || src[pos] !in '0'..'9') {
                addError(start, pos.coerceAtLeast(start + 1), "无效数字格式")
                return null
            }
            if (src[pos] == '0') {
                pos++
                if (pos < len && src[pos] in '0'..'9') {
                    addError(start, pos + 1, "数字不允许前导零")
                    return null
                }
            } else {
                while (pos < len && src[pos] in '0'..'9') pos++
            }
            if (pos < len && src[pos] == '.') {
                pos++
                if (pos >= len || src[pos] !in '0'..'9') {
                    addError(start, pos, "小数点后缺少数字")
                    return null
                }
                while (pos < len && src[pos] in '0'..'9') pos++
            }
            if (pos < len && (src[pos] == 'e' || src[pos] == 'E')) {
                pos++
                if (pos < len && (src[pos] == '+' || src[pos] == '-')) pos++
                if (pos >= len || src[pos] !in '0'..'9') {
                    addError(start, pos, "指数部分缺少数字")
                    return null
                }
                while (pos < len && src[pos] in '0'..'9') pos++
            }
            return JsonTreeNode.NumberNode(src.substring(start, pos))
        }

        private fun parseLiteral(expected: String, node: JsonTreeNode): JsonTreeNode? {
            if (src.startsWith(expected, pos)) {
                pos += expected.length
                return node
            }
            val end = (pos + expected.length).coerceAtMost(len)
            addError(pos, end, "无效字面量")
            return null
        }
    }
}
