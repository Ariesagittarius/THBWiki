package cc.thbwiki.reader.data.editor

import androidx.compose.runtime.Immutable
import cc.thbwiki.reader.data.template.InspectedTemplateParam
import cc.thbwiki.reader.data.template.TemplateInferenceConfidence
import cc.thbwiki.reader.data.template.TemplateInspectionReport
import cc.thbwiki.reader.data.template.TemplateParamNecessity
import cc.thbwiki.reader.data.template.WikitextAstNode
import cc.thbwiki.reader.data.template.WikitextAstParser
import cc.thbwiki.reader.data.template.WikitextTemplateAnalyzer

enum class WikitextLintSeverity {
    ERROR,
    WARNING,
    INFO
}

@Immutable
data class WikitextLintQuickfix(
    val title: String,
    val replaceStart: Int,
    val replaceEnd: Int,
    val replacement: String
)

@Immutable
data class WikitextLintIssue(
    val ruleId: String,
    val severity: WikitextLintSeverity,
    val startOffset: Int,
    val endOffset: Int,
    val briefMessage: String,
    val detailedMessage: String,
    val quickfix: WikitextLintQuickfix? = null
)

/**
 * Pure Kotlin offline MediaWiki / THBWiki linter inspired by WikiLint / CodeMirror-MediaWiki.
 *
 * Syntax rules:
 * - `unclosed-comment`, `unclosed-quote`, `unclosed-table`, `unmatched-tag`, `lonely-bracket`
 * - `h1`, `bold-header`, `unbalanced-header`
 * - `nested-link` (allowing links inside File/Image captions)
 * - `pipe-like` (fullwidth `｜` inside template/link/table)
 * - `void-ext` (empty `<ref></ref>` without `name`, `<nowiki></nowiki>`, `<poem></poem>`, etc.)
 * - `lonely-http` (`http:/...`, `https:/...`, `[[https://...]]`)
 *
 * Template static-analysis rules:
 * - `no-duplicate` (duplicate parameter keys, including canonical + alias duplicates)
 * - `missing-required` (missing confirmed required parameters from TemplateData / static analysis)
 * - `deprecated-param` (deprecated template parameters)
 */
object WikitextLocalLinter {

    private const val MAX_ISSUES = 160

    private val VOID_HTML_TAGS = setOf(
        "area", "base", "br", "col", "embed", "hr", "img", "input",
        "link", "meta", "param", "track", "wbr", "templatestyles", "references"
    )
    private val VERBATIM_TAGS = setOf("nowiki", "pre", "syntaxhighlight", "source", "math")
    private val VOID_EXT_CHECK_TAGS = setOf("ref", "nowiki", "poem", "gallery", "math", "syntaxhighlight", "source")
    private val CHECKED_PAIRED_TAGS = setOf(
        "ref", "nowiki", "pre", "poem", "gallery", "syntaxhighlight", "source", "math",
        "noinclude", "includeonly", "onlyinclude", "div", "span", "small", "big", "sub", "sup",
        "s", "del", "u", "code", "blockquote", "center", "ruby", "rt", "table", "tr", "td", "th",
        "tabber", "tabs", "spoiler"
    )
    private val FILE_PREFIXES = listOf("文件:", "File:", "Image:", "图像:")
    private val HEADING_LINE_REGEX = Regex("""^(={1,6})([^=\r\n].*?)(={1,6})\s*$""")
    private val BOLD_ONLY_HEADING_REGEX = Regex("""^\s*'''(.+?)'''\s*$""")
    private val LONELY_HTTP_REGEX = Regex("""(?<![A-Za-z0-9:/])https?:/(?!/)[^\s\]<>]*""", RegexOption.IGNORE_CASE)
    private val DOUBLE_BRACKET_URL_REGEX = Regex("""\[\[\s*(https?://[^\]\s]+)(?:\s+([^\]]+))?\s*]]""", RegexOption.IGNORE_CASE)
    private val REF_NAME_ATTR_REGEX = Regex("""\bname\s*=""", RegexOption.IGNORE_CASE)

    fun lintSyntax(
        text: CharSequence,
        extensionTags: Set<String> = WikitextSiteInfo.BUILTIN_FALLBACK.extensionTags
    ): List<WikitextLintIssue> {
        if (text.isEmpty()) return emptyList()
        val issues = ArrayList<WikitextLintIssue>(16)
        val len = text.length

        // Track ignored ranges (comments & verbatim bodies) for line-based rules
        val ignoredRanges = ArrayList<IntRange>()

        // --- Pass 1: Comments, Verbatim, Tags, Tables, Brackets, Pipe-like, Void-ext ---
        data class OpenDelim(val token: String, val start: Int, val end: Int)
        data class OpenTag(val name: String, val start: Int, val end: Int, val attrs: String)

        val tableStack = ArrayDeque<OpenDelim>()
        val braceStack = ArrayDeque<OpenDelim>()
        val linkStack = ArrayDeque<OpenDelim>()
        val tagStack = ArrayDeque<OpenTag>()
        val pairedTagWhitelist = CHECKED_PAIRED_TAGS + extensionTags

        var i = 0
        while (i < len && issues.size < MAX_ISSUES) {
            val c = text[i]

            // 1. HTML comments `<!-- ... -->`
            if (c == '<' && startsWithAt(text, "<!--", i, len)) {
                val close = indexOfIgnoringCase(text, "-->", i + 4, len)
                if (close < 0) {
                    issues.add(
                        WikitextLintIssue(
                            ruleId = "unclosed-comment",
                            severity = WikitextLintSeverity.ERROR,
                            startOffset = i,
                            endOffset = (i + 4).coerceAtMost(len),
                            briefMessage = "未闭合的 HTML 注释",
                            detailedMessage = "检测到 `<!--` 但缺少对应的结束标记 `-->`，后续正文可能会被整段隐藏。",
                            quickfix = WikitextLintQuickfix("在末尾补全 -->", len, len, " -->")
                        )
                    )
                    ignoredRanges.add(i until len)
                    break
                } else {
                    ignoredRanges.add(i until (close + 3))
                    i = close + 3
                    continue
                }
            }

            // 2. HTML / Extension tags
            if (c == '<') {
                val tag = parseTag(text, i, len)
                if (tag != null) {
                    val lower = tag.name.lowercase()
                    if (!tag.isClosing && !tag.isSelfClosing && lower in VERBATIM_TAGS) {
                        val closeSpan = findClosingVerbatim(text, lower, tag.end, len)
                        if (closeSpan == null) {
                            issues.add(
                                WikitextLintIssue(
                                    ruleId = "unmatched-tag",
                                    severity = WikitextLintSeverity.ERROR,
                                    startOffset = i,
                                    endOffset = tag.end,
                                    briefMessage = "未闭合的 <$lower> 标签",
                                    detailedMessage = "原样块标签 `<$lower>` 缺少闭合标签 `</$lower>`。",
                                    quickfix = WikitextLintQuickfix("补全 </$lower>", len, len, "</$lower>")
                                )
                            )
                            ignoredRanges.add(i until len)
                            break
                        } else {
                            val inner = text.subSequence(tag.end, closeSpan.first)
                            if (lower in VOID_EXT_CHECK_TAGS && inner.isBlank()) {
                                issues.add(
                                    WikitextLintIssue(
                                        ruleId = "void-ext",
                                        severity = WikitextLintSeverity.WARNING,
                                        startOffset = i,
                                        endOffset = closeSpan.second,
                                        briefMessage = "空的 <$lower> 扩展标签",
                                        detailedMessage = "`<$lower></$lower>` 内容为空，请补充正文或删除多余标签。"
                                    )
                                )
                            }
                            ignoredRanges.add(i until closeSpan.second)
                            i = closeSpan.second
                            continue
                        }
                    }

                    if (!tag.isSelfClosing && lower !in VOID_HTML_TAGS && lower in pairedTagWhitelist) {
                        if (!tag.isClosing) {
                            tagStack.addLast(OpenTag(lower, i, tag.end, tag.attrs))
                        } else {
                            val matchIdx = tagStack.indexOfLast { it.name == lower }
                            if (matchIdx < 0) {
                                issues.add(
                                    WikitextLintIssue(
                                        ruleId = "unmatched-tag",
                                        severity = WikitextLintSeverity.ERROR,
                                        startOffset = i,
                                        endOffset = tag.end,
                                        briefMessage = "多余的闭合标签 </${tag.name}>",
                                        detailedMessage = "检测到 `</${tag.name}>`，但前文没有对应的 `<${tag.name}>` 开始标签。"
                                    )
                                )
                            } else {
                                // Any unclosed inner tags above matchIdx are flagged
                                while (tagStack.size - 1 > matchIdx) {
                                    val unclosed = tagStack.removeLast()
                                    issues.add(
                                        WikitextLintIssue(
                                            ruleId = "unmatched-tag",
                                            severity = WikitextLintSeverity.ERROR,
                                            startOffset = unclosed.start,
                                            endOffset = unclosed.end,
                                            briefMessage = "未闭合的 <${unclosed.name}> 标签",
                                            detailedMessage = "标签 `<${unclosed.name}>` 在外层 `</$lower>` 结束前尚未闭合。"
                                        )
                                    )
                                }
                                val matched = tagStack.removeLast()
                                if (lower in VOID_EXT_CHECK_TAGS) {
                                    val body = text.subSequence(matched.end, i)
                                    val isNamedRef = lower == "ref" && REF_NAME_ATTR_REGEX.containsMatchIn(matched.attrs)
                                    if (body.isBlank() && !isNamedRef) {
                                        issues.add(
                                            WikitextLintIssue(
                                                ruleId = "void-ext",
                                                severity = WikitextLintSeverity.WARNING,
                                                startOffset = matched.start,
                                                endOffset = tag.end,
                                                briefMessage = "空的 <$lower> 扩展标签",
                                                detailedMessage = "`<$lower></$lower>` 内容为空（若为复用命名参考，请保留 name 属性或改用自闭合 `<ref name=\"...\" />`）。"
                                            )
                                        )
                                    }
                                }
                            }
                        }
                    }
                    i = tag.end
                    continue
                }
            }

            // 3. Wiki tables `{|` and `|}`
            if (startsWithAt(text, "{|", i, len)) {
                tableStack.addLast(OpenDelim("{|", i, i + 2))
                i += 2
                continue
            }
            if (startsWithAt(text, "|}", i, len)) {
                // MediaWiki template/parameter closers like `{{{中文名|}}}` or `{{foo|}}` contain
                // `|}}` / `|}}}` and must NOT be misparsed as wiki table closers `|}`.
                // Similarly, language-converter closing tokens `|}-` are not table closers.
                val nextChar = if (i + 2 < len) text[i + 2] else '\u0000'
                val isAtLineStart = isOnlyHorizontalWhitespaceSinceLineStart(text, i)
                val isTemplateOrParamCloser = nextChar == '}' && (!isAtLineStart || tableStack.isEmpty())
                val isLangConverterCloser = nextChar == '-' && !isAtLineStart
                if (!isTemplateOrParamCloser && !isLangConverterCloser) {
                    if (tableStack.isNotEmpty()) {
                        tableStack.removeLast()
                    } else if (isAtLineStart) {
                        issues.add(
                            WikitextLintIssue(
                                ruleId = "unclosed-table",
                                severity = WikitextLintSeverity.ERROR,
                                startOffset = i,
                                endOffset = i + 2,
                                briefMessage = "多余的表格结束符 |}",
                                detailedMessage = "检测到 `|}` 但缺少对应的表格开始标记 `{|`。"
                            )
                        )
                    }
                    i += 2
                    continue
                }
                // Let `|` pass through so Rule 4 handles the trailing `}}` / `}}}` cleanly.
                i += 1
                continue
            }

            // 4. Braces `{{{`, `{{`, `}}}`, `}}`
            if (c == '{') {
                var run = 0
                while (i + run < len && text[i + run] == '{') run++
                var consumed = 0
                while (run - consumed >= 2) {
                    val rem = run - consumed
                    val take = when {
                        rem == 3 -> 3
                        rem == 2 -> 2
                        rem == 4 -> 2
                        rem == 5 -> 2
                        rem % 3 == 0 -> 3
                        else -> 2
                    }
                    braceStack.addLast(
                        OpenDelim(
                            token = if (take == 3) "{{{" else "{{",
                            start = i + consumed,
                            end = i + consumed + take
                        )
                    )
                    consumed += take
                }
                i += run
                continue
            }
            if (c == '}') {
                var run = 0
                while (i + run < len && text[i + run] == '}') run++
                var consumed = 0
                while (run - consumed >= 2) {
                    val rem = run - consumed
                    val top = braceStack.lastOrNull()
                    if (top != null && rem >= top.token.length) {
                        braceStack.removeLast()
                        consumed += top.token.length
                    } else if (top == null) {
                        val take = if (rem == 3) 3 else 2
                        val stray = "}".repeat(take)
                        issues.add(
                            WikitextLintIssue(
                                ruleId = "lonely-bracket",
                                severity = WikitextLintSeverity.ERROR,
                                startOffset = i + consumed,
                                endOffset = i + consumed + take,
                                briefMessage = "孤立的 $stray",
                                detailedMessage = "检测到多余的结束花括号 `$stray`，缺少对应的开括号。"
                            )
                        )
                        consumed += take
                    } else {
                        break
                    }
                }
                i += run
                continue
            }

            // 5. Internal links `[[` and `]]` + `nested-link`
            if (startsWithAt(text, "[[", i, len)) {
                if (linkStack.isNotEmpty()) {
                    val outer = linkStack.last()
                    val outerHead = text.subSequence(outer.end, i).toString().trim().trimStart(':')
                    val isOuterFileCaption = FILE_PREFIXES.any { outerHead.startsWith(it, ignoreCase = true) } &&
                        outerHead.contains('|')
                    if (!isOuterFileCaption) {
                        issues.add(
                            WikitextLintIssue(
                                ruleId = "nested-link",
                                severity = WikitextLintSeverity.WARNING,
                                startOffset = i,
                                endOffset = i + 2,
                                briefMessage = "嵌套的内部链接 [[",
                                detailedMessage = "普通内部链接内不允许直接嵌套另一个 `[[...]]`（仅文件/图像说明文字支持嵌套链接）。"
                            )
                        )
                    }
                }
                linkStack.addLast(OpenDelim("[[", i, i + 2))
                i += 2
                continue
            }
            if (startsWithAt(text, "]]", i, len)) {
                if (linkStack.isNotEmpty()) {
                    linkStack.removeLast()
                } else {
                    issues.add(
                        WikitextLintIssue(
                            ruleId = "lonely-bracket",
                            severity = WikitextLintSeverity.ERROR,
                            startOffset = i,
                            endOffset = i + 2,
                            briefMessage = "孤立的 ]]",
                            detailedMessage = "检测到多余的 `]]`，缺少对应的 `[[`。"
                        )
                    )
                }
                i += 2
                continue
            }

            // 6. Fullwidth pipe `｜` (U+FF5C) inside templates, links, or tables
            if (c == '｜' && (braceStack.isNotEmpty() || linkStack.isNotEmpty() || tableStack.isNotEmpty())) {
                issues.add(
                    WikitextLintIssue(
                        ruleId = "pipe-like",
                        severity = WikitextLintSeverity.WARNING,
                        startOffset = i,
                        endOffset = i + 1,
                        briefMessage = "疑似误用全角竖线「｜」",
                        detailedMessage = "模板、链接或表格中应使用半角 ASCII 竖线 `|` 作为分隔符，全角 `｜` 不会被 MediaWiki 解析。",
                        quickfix = WikitextLintQuickfix("替换为半角 |", i, i + 1, "|")
                    )
                )
            }

            i++
        }

        // Flush remaining unclosed tables, braces, links, tags
        for (unclosed in tableStack) {
            issues.add(
                WikitextLintIssue(
                    ruleId = "unclosed-table",
                    severity = WikitextLintSeverity.ERROR,
                    startOffset = unclosed.start,
                    endOffset = unclosed.end,
                    briefMessage = "未闭合的维基表格 {|",
                    detailedMessage = "表格开始标记 `{|` 缺少对应的结束标记 `|}`。",
                    quickfix = WikitextLintQuickfix("在末尾补全 |}", len, len, "\n|}")
                )
            )
        }
        for (unclosed in braceStack) {
            val expected = if (unclosed.token == "{{{") "}}}" else "}}"
            issues.add(
                WikitextLintIssue(
                    ruleId = "lonely-bracket",
                    severity = WikitextLintSeverity.ERROR,
                    startOffset = unclosed.start,
                    endOffset = unclosed.end,
                    briefMessage = "未闭合的 ${unclosed.token}",
                    detailedMessage = "检测到 `${unclosed.token}` 缺少对应的 `$expected`。"
                )
            )
        }
        for (unclosed in linkStack) {
            issues.add(
                WikitextLintIssue(
                    ruleId = "lonely-bracket",
                    severity = WikitextLintSeverity.ERROR,
                    startOffset = unclosed.start,
                    endOffset = unclosed.end,
                    briefMessage = "未闭合的内部链接 [[",
                    detailedMessage = "检测到 `[[` 缺少对应的 `]]`。"
                )
            )
        }
        for (unclosed in tagStack) {
            issues.add(
                WikitextLintIssue(
                    ruleId = "unmatched-tag",
                    severity = WikitextLintSeverity.ERROR,
                    startOffset = unclosed.start,
                    endOffset = unclosed.end,
                    briefMessage = "未闭合的 <${unclosed.name}> 标签",
                    detailedMessage = "开始标签 `<${unclosed.name}>` 缺少对应的 `</${unclosed.name}>`。"
                )
            )
        }

        // --- Pass 2: Line-scoped rules (h1, bold-header, unbalanced-header, unclosed-quote, lonely-http) ---
        fun isIgnoredOffset(offset: Int): Boolean = ignoredRanges.any { offset in it }

        var lineStart = 0
        while (lineStart < len && issues.size < MAX_ISSUES) {
            var lineEnd = lineStart
            while (lineEnd < len && text[lineEnd] != '\n') lineEnd++
            val rawEnd = if (lineEnd > lineStart && text[lineEnd - 1] == '\r') lineEnd - 1 else lineEnd
            if (rawEnd > lineStart && !isIgnoredOffset(lineStart)) {
                val lineStr = text.subSequence(lineStart, rawEnd).toString()

                // Heading rules
                HEADING_LINE_REGEX.matchEntire(lineStr)?.let { m ->
                    val leftEq = m.groupValues[1]
                    val title = m.groupValues[2]
                    val rightEq = m.groupValues[3]
                    if (leftEq.length != rightEq.length) {
                        val balanced = "=".repeat(leftEq.length.coerceAtLeast(2))
                        issues.add(
                            WikitextLintIssue(
                                ruleId = "unbalanced-header",
                                severity = WikitextLintSeverity.WARNING,
                                startOffset = lineStart,
                                endOffset = rawEnd,
                                briefMessage = "标题等号数量不对称（左 ${leftEq.length} / 右 ${rightEq.length}）",
                                detailedMessage = "章节标题两侧的 `=` 数量不一致，可能导致标题样式异常。",
                                quickfix = WikitextLintQuickfix(
                                    title = "对齐为 $balanced ... $balanced",
                                    replaceStart = lineStart,
                                    replaceEnd = rawEnd,
                                    replacement = "$balanced ${title.trim()} $balanced"
                                )
                            )
                        )
                    } else if (leftEq.length == 1) {
                        issues.add(
                            WikitextLintIssue(
                                ruleId = "h1",
                                severity = WikitextLintSeverity.WARNING,
                                startOffset = lineStart,
                                endOffset = rawEnd,
                                briefMessage = "应避免使用一级标题 (= ... =)",
                                detailedMessage = "MediaWiki 一级标题保留给页面主标题，正文章节请从二级标题 `== ... ==` 开始。",
                                quickfix = WikitextLintQuickfix(
                                    title = "改为二级标题 ==",
                                    replaceStart = lineStart,
                                    replaceEnd = rawEnd,
                                    replacement = "== ${title.trim()} =="
                                )
                            )
                        )
                    }
                    val boldMatch = BOLD_ONLY_HEADING_REGEX.matchEntire(title)
                    if (boldMatch != null && leftEq.length == rightEq.length) {
                        val cleanTitle = boldMatch.groupValues[1].trim()
                        issues.add(
                            WikitextLintIssue(
                                ruleId = "bold-header",
                                severity = WikitextLintSeverity.WARNING,
                                startOffset = lineStart,
                                endOffset = rawEnd,
                                briefMessage = "标题中无需额外加粗 (''')",
                                detailedMessage = "章节标题默认已加粗，内部的 `'''...'''` 属于冗余格式。",
                                quickfix = WikitextLintQuickfix(
                                    title = "移除多余加粗",
                                    replaceStart = lineStart,
                                    replaceEnd = rawEnd,
                                    replacement = "$leftEq $cleanTitle $rightEq"
                                )
                            )
                        )
                    }
                }

                // Unclosed bold/italic quote marks (`''`, `'''`, `'''''`) on this line
                checkUnclosedQuotesOnLine(lineStr, lineStart, ignoredRanges, issues)

                // `lonely-http`: malformed `http:/...` or double-bracketed `[[https://...]]`
                LONELY_HTTP_REGEX.findAll(lineStr).forEach { m ->
                    val absStart = lineStart + m.range.first
                    if (!isIgnoredOffset(absStart)) {
                        val absEnd = lineStart + m.range.last + 1
                        val fixed = m.value.replaceFirst(":/", "://")
                        issues.add(
                            WikitextLintIssue(
                                ruleId = "lonely-http",
                                severity = WikitextLintSeverity.WARNING,
                                startOffset = absStart,
                                endOffset = absEnd,
                                briefMessage = "异常的外部链接协议前缀",
                                detailedMessage = "URL 协议缺少双斜杠（应为 `http://` 或 `https://`）。",
                                quickfix = WikitextLintQuickfix("补全 //", absStart, absEnd, fixed)
                            )
                        )
                    }
                }
                DOUBLE_BRACKET_URL_REGEX.findAll(lineStr).forEach { m ->
                    val absStart = lineStart + m.range.first
                    if (!isIgnoredOffset(absStart)) {
                        val absEnd = lineStart + m.range.last + 1
                        val url = m.groupValues[1]
                        val label = m.groupValues[2].trim()
                        val replacement = if (label.isNotEmpty()) "[$url $label]" else "[$url]"
                        issues.add(
                            WikitextLintIssue(
                                ruleId = "lonely-http",
                                severity = WikitextLintSeverity.WARNING,
                                startOffset = absStart,
                                endOffset = absEnd,
                                briefMessage = "外链误用双括号 [[...]]",
                                detailedMessage = "外部 URL 应使用单方括号 `[https://... 显示文字]` 而非内部链接 `[[...]]`。",
                                quickfix = WikitextLintQuickfix("改为外链单括号", absStart, absEnd, replacement)
                            )
                        )
                    }
                }
            }
            lineStart = lineEnd + 1
        }

        return issues
            .distinctBy { Triple(it.ruleId, it.startOffset, it.endOffset) }
            .sortedBy { it.startOffset }
            .take(MAX_ISSUES)
    }

    /**
     * Evaluates template call diagnostics across [text] using [WikitextAstParser] and optional
     * cached [TemplateInspectionReport]s (keyed by normalized bare template name):
     * - `no-duplicate`: duplicate parameter keys (works offline AND resolves aliases when report exists)
     * - `missing-required`: missing `CONFIRMED` required parameters
     * - `deprecated-param`: deprecated parameter usage
     */
    fun lintTemplates(
        text: CharSequence,
        reportsByTemplateName: Map<String, TemplateInspectionReport>
    ): List<WikitextLintIssue> {
        if (text.isEmpty()) return emptyList()
        val ast = WikitextAstParser.parse(text)
        val issues = ArrayList<WikitextLintIssue>(16)

        fun visit(nodes: List<WikitextAstNode>, depth: Int) {
            if (depth > 32 || issues.size >= MAX_ISSUES) return
            for (node in nodes) {
                when (node) {
                    is WikitextAstNode.TemplateCall -> {
                        if (WikitextAstParser.isPureLiteral(node.targetNodes, allowNowiki = false)) {
                            val rawName = WikitextAstParser.extractPlainText(node.targetNodes, includeNowiki = false).trim()
                            val bareName = WikitextTemplateAnalyzer.normalizeTemplateName(rawName)
                            if (bareName.isNotEmpty() && !bareName.startsWith("/")) {
                                val report = reportsByTemplateName[bareName]
                                lintSingleTemplateCall(text, node, bareName, report, issues)
                            }
                        }
                        visit(node.targetNodes, depth + 1)
                        node.arguments.entries.forEach { visit(it.rawNodes, depth + 1) }
                    }
                    is WikitextAstNode.ParserFunctionCall -> {
                        node.allArgs.forEach { visit(it, depth + 1) }
                    }
                    is WikitextAstNode.TemplateParamRef -> {
                        visit(node.nameNodes, depth + 1)
                        node.defaultNodes?.let { visit(it, depth + 1) }
                    }
                    is WikitextAstNode.WikiLink -> {
                        visit(node.targetNodes, depth + 1)
                        node.segments.forEach { visit(it.rawNodes, depth + 1) }
                    }
                    is WikitextAstNode.ExternalLink -> {
                        visit(node.urlNodes, depth + 1)
                        visit(node.labelNodes, depth + 1)
                    }
                    else -> Unit
                }
            }
        }

        visit(ast, 0)
        return issues
            .distinctBy { Triple(it.ruleId, it.startOffset, it.endOffset) }
            .sortedBy { it.startOffset }
            .take(MAX_ISSUES)
    }

    private fun lintSingleTemplateCall(
        source: CharSequence,
        call: WikitextAstNode.TemplateCall,
        bareName: String,
        report: TemplateInspectionReport?,
        out: MutableList<WikitextLintIssue>
    ) {
        val aliasToCanonical = HashMap<String, String>()
        val paramByCanonical = HashMap<String, InspectedTemplateParam>()
        report?.params?.forEach { p ->
            paramByCanonical[p.name] = p
            aliasToCanonical[p.name] = p.name
            p.aliases.forEach { alias -> aliasToCanonical[alias] = p.name }
        }

        val seenCanonical = HashMap<String, String>() // canonical -> first raw key used
        var positionalIndex = 0

        for (entry in call.arguments.entries) {
            val rawKey: String
            val keyStart: Int
            val keyEnd: Int
            if (entry.isNamed) {
                val nameNodes = entry.nameNodes.orEmpty()
                if (!WikitextAstParser.isPureLiteral(nameNodes, allowNowiki = false)) continue
                rawKey = WikitextAstParser.extractPlainText(nameNodes, includeNowiki = false).trim()
                if (rawKey.isEmpty()) continue
                val firstText = nameNodes.firstOrNull { it is WikitextAstNode.Text && it.content.isNotBlank() }
                keyStart = firstText?.startOffset?.let { skipLeadingWs(source, it, entry.equalsOffset ?: entry.endOffset) }
                    ?: entry.startOffset
                keyEnd = (keyStart + rawKey.length).coerceAtMost(entry.equalsOffset ?: entry.endOffset)
            } else {
                positionalIndex++
                rawKey = positionalIndex.toString()
                keyStart = entry.startOffset
                keyEnd = entry.endOffset.coerceAtMost(entry.startOffset + 24)
            }

            val canonical = aliasToCanonical[rawKey] ?: rawKey
            val prevRaw = seenCanonical[canonical]
            if (prevRaw != null) {
                val detail = if (prevRaw == rawKey) {
                    "模板「$bareName」重复传入了参数 `$rawKey`，后出现的值会覆盖前者。"
                } else {
                    "模板「$bareName」同时传入了互为别名的参数 `$prevRaw` 与 `$rawKey`（均对应 `$canonical`）。"
                }
                out.add(
                    WikitextLintIssue(
                        ruleId = "no-duplicate",
                        severity = WikitextLintSeverity.WARNING,
                        startOffset = keyStart,
                        endOffset = keyEnd.coerceAtLeast(keyStart + 1),
                        briefMessage = "重复模板参数：$rawKey",
                        detailedMessage = detail
                    )
                )
            } else {
                seenCanonical[canonical] = rawKey
            }

            val meta = paramByCanonical[canonical]
            if (meta != null && (meta.isDeprecated || meta.necessity == TemplateParamNecessity.DEPRECATED)) {
                out.add(
                    WikitextLintIssue(
                        ruleId = "deprecated-param",
                        severity = WikitextLintSeverity.WARNING,
                        startOffset = keyStart,
                        endOffset = keyEnd.coerceAtLeast(keyStart + 1),
                        briefMessage = "已废弃参数：$rawKey",
                        detailedMessage = buildString {
                            append("模板「$bareName」的参数 `$rawKey` 已标记为废弃")
                            if (meta.description.isNotBlank()) {
                                append("：").append(meta.description)
                            } else {
                                append("，建议替换为新版参数或移除。")
                            }
                        }
                    )
                )
            }
        }

        // Check confirmed missing required params (conservative: only CONFIRMED necessity!)
        if (report != null && call.isClosed) {
            val missingRequired = report.params.filter { p ->
                p.necessity == TemplateParamNecessity.REQUIRED &&
                    p.necessityConfidence == TemplateInferenceConfidence.CONFIRMED &&
                    !p.isDeprecated &&
                    p.name !in seenCanonical
            }
            if (missingRequired.isNotEmpty()) {
                val nameStart = call.targetNodes.firstOrNull()?.startOffset
                    ?.let { skipLeadingWs(source, it, call.endOffset) }
                    ?: (call.startOffset + 2).coerceAtMost(call.endOffset)
                val nameEnd = (nameStart + bareName.length).coerceAtMost(call.endOffset)
                val missingList = missingRequired.joinToString("、") { it.name }
                val insertAt = (call.endOffset - 2).coerceAtLeast(call.startOffset)
                val isMultiline = source.subSequence(call.startOffset, call.endOffset).contains('\n')
                val firstMissing = missingRequired.first()
                val insertion = if (firstMissing.isPositional) {
                    "|"
                } else if (isMultiline) {
                    val prefix = if (insertAt > 0 && source[insertAt - 1] == '\n') "" else "\n"
                    "$prefix| ${firstMissing.name} = \n"
                } else {
                    "|${firstMissing.name}="
                }
                out.add(
                    WikitextLintIssue(
                        ruleId = "missing-required",
                        severity = WikitextLintSeverity.WARNING,
                        startOffset = nameStart,
                        endOffset = nameEnd.coerceAtLeast(nameStart + 1),
                        briefMessage = "缺少必填参数：$missingList",
                        detailedMessage = "模板「$bareName」缺少必填参数：$missingList。",
                        quickfix = WikitextLintQuickfix(
                            title = "补充参数 ${firstMissing.name}",
                            replaceStart = insertAt,
                            replaceEnd = insertAt,
                            replacement = insertion
                        )
                    )
                )
            }
        }
    }

    private fun checkUnclosedQuotesOnLine(
        line: String,
        lineStart: Int,
        ignoredRanges: List<IntRange>,
        issues: MutableList<WikitextLintIssue>
    ) {
        var boldOpenAt = -1
        var italicOpenAt = -1
        var i = 0
        val n = line.length
        while (i < n) {
            val abs = lineStart + i
            if (ignoredRanges.any { abs in it }) {
                i++
                continue
            }
            if (line[i] == '\'') {
                var run = 0
                while (i + run < n && line[i + run] == '\'') run++
                when (run) {
                    2 -> italicOpenAt = if (italicOpenAt < 0) abs else -1
                    3 -> boldOpenAt = if (boldOpenAt < 0) abs else -1
                    5 -> {
                        boldOpenAt = if (boldOpenAt < 0) abs else -1
                        italicOpenAt = if (italicOpenAt < 0) abs else -1
                    }
                }
                i += run
            } else {
                i++
            }
        }
        if (boldOpenAt >= 0) {
            issues.add(
                WikitextLintIssue(
                    ruleId = "unclosed-quote",
                    severity = WikitextLintSeverity.WARNING,
                    startOffset = boldOpenAt,
                    endOffset = (boldOpenAt + 3).coerceAtMost(lineStart + n),
                    briefMessage = "未闭合的粗体引号 '''",
                    detailedMessage = "本行检测到不成对的粗体标记 `'''`，请确认是否忘记闭合。"
                )
            )
        }
        if (italicOpenAt >= 0) {
            issues.add(
                WikitextLintIssue(
                    ruleId = "unclosed-quote",
                    severity = WikitextLintSeverity.WARNING,
                    startOffset = italicOpenAt,
                    endOffset = (italicOpenAt + 2).coerceAtMost(lineStart + n),
                    briefMessage = "未闭合的斜体引号 ''",
                    detailedMessage = "本行检测到不成对的斜体标记 `''`，请确认是否忘记闭合。"
                )
            )
        }
    }

    private data class ParsedTag(
        val name: String,
        val attrs: String,
        val isClosing: Boolean,
        val isSelfClosing: Boolean,
        val end: Int
    )

    private fun parseTag(text: CharSequence, start: Int, len: Int): ParsedTag? {
        if (start + 2 >= len || text[start] != '<') return null
        var cur = start + 1
        val isClosing = text[cur] == '/'
        if (isClosing) cur++
        if (cur >= len || !text[cur].isLetter()) return null
        val nameStart = cur
        while (cur < len && (text[cur].isLetterOrDigit() || text[cur] == '-' || text[cur] == '_')) cur++
        val name = text.subSequence(nameStart, cur).toString()
        if (cur < len && !text[cur].isWhitespace() && text[cur] != '>' && text[cur] != '/') return null
        val attrStart = cur
        var quote: Char? = null
        while (cur < len) {
            val ch = text[cur]
            if (quote != null) {
                if (ch == quote) quote = null
            } else {
                if (ch == '"' || ch == '\'') quote = ch
                else if (ch == '>') {
                    val selfClose = !isClosing && cur > attrStart && text[cur - 1] == '/'
                    val attrEnd = if (selfClose) cur - 1 else cur
                    val attrs = if (attrEnd > attrStart) text.subSequence(attrStart, attrEnd).toString() else ""
                    return ParsedTag(name, attrs, isClosing, selfClose, cur + 1)
                } else if (ch == '<') return null
            }
            cur++
        }
        return null
    }

    private fun findClosingVerbatim(text: CharSequence, lowerTag: String, start: Int, len: Int): Pair<Int, Int>? {
        val needle = "</$lowerTag"
        var scan = start
        while (scan < len) {
            val found = indexOfIgnoringCase(text, needle, scan, len)
            if (found < 0) return null
            var cur = found + needle.length
            while (cur < len && text[cur].isWhitespace()) cur++
            if (cur < len && text[cur] == '>') return found to (cur + 1)
            scan = found + needle.length
        }
        return null
    }

    private fun skipLeadingWs(text: CharSequence, start: Int, limit: Int): Int {
        var i = start.coerceIn(0, limit)
        while (i < limit && text[i].isWhitespace()) i++
        return i
    }

    private fun isOnlyHorizontalWhitespaceSinceLineStart(text: CharSequence, offset: Int): Boolean {
        var idx = offset - 1
        while (idx >= 0) {
            val ch = text[idx]
            if (ch == '\n' || ch == '\r') return true
            if (ch != ' ' && ch != '\t') return false
            idx--
        }
        return true
    }
}
