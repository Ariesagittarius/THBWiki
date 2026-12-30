package cc.thbwiki.reader.data.parser

import cc.thbwiki.reader.data.model.DialogueDocument
import cc.thbwiki.reader.data.model.DialogueEntry
import cc.thbwiki.reader.data.model.LyricLine
import cc.thbwiki.reader.data.model.LyricsDocument
import cc.thbwiki.reader.data.model.OmakeDocument
import cc.thbwiki.reader.data.model.OmakeSection

/**
 * Pure-native offline / fallback parsers for THBWiki's three plain-text DSL namespaces:
 * - NS 508: 游戏对话 (`__DIALOGUE__`) — line-state-machine syntax including `jaw`/`zhw`, `bgm`, `remark`
 * - NS 512: 歌词 (`__LYRICS__`)
 * - NS 506: 附带文档 (`__OMAKETXT__` / `__OMAKE__`)
 *
 * Strips all MediaWiki behavior switches (`__[A-Z]+__` such as `__NOTOC__`/`__TOC__`),
 * multi-line templates (`{{...}}`), `[[文件:...]]` / `[[File:...]]` embeds, and `<ref>` tags.
 */
object WikiDslParsers {

    private val BEHAVIOR_SWITCH_REGEX = Regex("""__[A-Z][A-Z0-9_]*__""")
    private val REF_TAG_REGEX = Regex("""<ref\b[^>]*>[\s\S]*?</ref>|<ref\b[^>]*/\s*>""", RegexOption.IGNORE_CASE)
    private val NOWIKI_TAG_REGEX = Regex("""</?nowiki\s*/?>""", RegexOption.IGNORE_CASE)
    private val STRUCTURAL_TEMPLATE_REGEX = Regex(
        """\{\{\s*(?:纯文本文档|游戏对话提示头部|附带文档提示头部|歌词信息|bottom|clear|toc|notoc|navbox|模板:)[^}]*\}\}""",
        RegexOption.IGNORE_CASE
    )
    private val FILE_OR_CAT_PREFIX_REGEX = Regex(
        """^(?:文件|File|Image|图像|图片|分类|Category)\s*:""",
        RegexOption.IGNORE_CASE
    )

    private val DIALOGUE_NS_PREFIX = Regex("""^(?:游戏对话|Dialogue)\s*:""", RegexOption.IGNORE_CASE)
    private val LYRICS_NS_PREFIX = Regex("""^(?:歌词|Lyrics)\s*:""", RegexOption.IGNORE_CASE)
    private val OMAKE_NS_PREFIX = Regex("""^(?:附带文档|OmakeTxt)\s*:""", RegexOption.IGNORE_CASE)
    private val STANDALONE_DIALOGUE_SWITCH = Regex("""(?m)^\s*__DIALOGUE__\s*$""")
    private val STANDALONE_LYRICS_SWITCH = Regex("""(?m)^\s*__LYRICS__\s*$""")
    private val STANDALONE_OMAKE_SWITCH = Regex("""(?m)^\s*__(?:OMAKETXT|OMAKE)__\s*$""")

    fun isDialogueDsl(raw: String): Boolean =
        raw.contains("__DIALOGUE__") || raw.contains("{{对话表")

    fun isLyricsDsl(raw: String): Boolean =
        raw.contains("__LYRICS__") || raw.contains("lyrics=")

    fun isOmakeDsl(raw: String): Boolean =
        raw.contains("__OMAKETXT__") || raw.contains("__OMAKE__")

    /**
     * Title/namespace-aware DSL detection for contexts (such as Editor Preview) that do not
     * carry a pre-resolved [cc.thbwiki.reader.data.model.WikiNamespace].
     *
     * Regular articles (e.g. character pages embedding `{{对话表...}}` or album pages containing
     * `lyrics=`) are never hijacked as full-page DSL documents unless they belong to the
     * corresponding DSL namespace or explicitly declare a standalone behavior switch on its own line.
     */
    fun isDialogueDslPage(title: String, raw: String): Boolean {
        val trimmedTitle = title.trim()
        if (DIALOGUE_NS_PREFIX.containsMatchIn(trimmedTitle)) {
            return isDialogueDsl(raw)
        }
        return STANDALONE_DIALOGUE_SWITCH.containsMatchIn(raw)
    }

    fun isLyricsDslPage(title: String, raw: String): Boolean {
        val trimmedTitle = title.trim()
        if (LYRICS_NS_PREFIX.containsMatchIn(trimmedTitle)) {
            return isLyricsDsl(raw)
        }
        return STANDALONE_LYRICS_SWITCH.containsMatchIn(raw)
    }

    fun isOmakeDslPage(title: String, raw: String): Boolean {
        val trimmedTitle = title.trim()
        if (OMAKE_NS_PREFIX.containsMatchIn(trimmedTitle)) {
            return isOmakeDsl(raw)
        }
        return STANDALONE_OMAKE_SWITCH.containsMatchIn(raw)
    }

    fun parseDialogue(title: String, rawWikitext: String): DialogueDocument {
        val entries = mutableListOf<DialogueEntry>()
        val preprocessed = preprocessDslText(rawWikitext)
        val lines = preprocessed.lines()

        var mode = "" // char, ja, zh, status, bgm, narrator, remark, remark_block, jaw, zhw, name, text
        var inBgmBlock = false
        var currentSpeaker = ""
        var isNarrator = false
        var jaBuf = StringBuilder()
        var zhBuf = StringBuilder()
        var remarkBuf = StringBuilder()
        var headerJaBuf = StringBuilder()
        var headerZhBuf = StringBuilder()
        var bgmJaBuf = StringBuilder()
        var bgmZhBuf = StringBuilder()

        fun flushBgm() {
            if (!inBgmBlock && bgmJaBuf.isEmpty() && bgmZhBuf.isEmpty()) return
            val zh = cleanWikiMarkup(bgmZhBuf.toString())
            val ja = cleanWikiMarkup(bgmJaBuf.toString())
            val text = zh.ifBlank { ja }
            if (text.isNotBlank()) {
                entries += DialogueEntry.Banner(type = "bgm", text = text)
            }
            bgmJaBuf = StringBuilder()
            bgmZhBuf = StringBuilder()
            inBgmBlock = false
        }

        fun flushHeader() {
            val ja = cleanWikiMarkup(headerJaBuf.toString())
            val zh = cleanWikiMarkup(headerZhBuf.toString())
            if (ja.isNotBlank() || zh.isNotBlank()) {
                val combined = when {
                    zh.isNotBlank() && ja.isNotBlank() && zh != ja -> "$zh · $ja"
                    zh.isNotBlank() -> zh
                    else -> ja
                }
                entries += DialogueEntry.Banner(type = "header", text = combined)
            }
            headerJaBuf = StringBuilder()
            headerZhBuf = StringBuilder()
        }

        fun flushSpeech() {
            flushBgm()
            flushHeader()
            val ja = cleanWikiMarkup(jaBuf.toString())
            val zh = cleanWikiMarkup(zhBuf.toString())
            if (ja.isNotBlank() || zh.isNotBlank()) {
                entries += DialogueEntry.Speech(
                    speaker = currentSpeaker.ifBlank { if (isNarrator) "旁白" else "对话" },
                    isNarrator = isNarrator,
                    jaText = ja,
                    zhText = zh,
                    remark = cleanWikiMarkup(remarkBuf.toString())
                )
            }
            jaBuf = StringBuilder()
            zhBuf = StringBuilder()
            remarkBuf = StringBuilder()
        }

        val standaloneTags = setOf(
            "char", "name", "narrator", "narration",
            "ja", "jp", "zh", "cn",
            "jaw", "zhw", "jah", "zhh",
            "status", "bgm", "remark", "note", "stage", "action", "text", "xx"
        )

        for (rawLine in lines) {
            val line = rawLine.trim()
            if (line.isBlank() || BEHAVIOR_SWITCH_REGEX.matches(line)) {
                continue
            }

            // Section heading ==Stage 1==
            if (line.startsWith("==") && line.endsWith("==")) {
                flushSpeech()
                mode = ""
                val heading = cleanWikiMarkup(line.trim('=').trim())
                if (heading.isNotBlank()) {
                    entries += DialogueEntry.Banner(type = "section", text = heading)
                }
                continue
            }

            // Header bullet notes at top of dialogue page (*本词条内容为...)
            if (line.startsWith("*") && mode.isBlank()) {
                val note = cleanWikiMarkup(line.removePrefix("*").trim())
                if (note.isNotBlank()) {
                    entries += DialogueEntry.Banner(type = "status", text = note)
                }
                continue
            }

            // 1. Standalone tag line (real THBWiki __DIALOGUE__ syntax!)
            val lower = line.lowercase()
            if (lower in standaloneTags) {
                when (lower) {
                    "char" -> {
                        flushSpeech()
                        currentSpeaker = ""
                        isNarrator = false
                        mode = "char"
                    }
                    "name" -> {
                        flushSpeech()
                        currentSpeaker = "登场角色"
                        isNarrator = true
                        mode = "name"
                    }
                    "narrator", "narration" -> {
                        flushSpeech()
                        currentSpeaker = "旁白"
                        isNarrator = true
                        mode = "narrator"
                    }
                    "ja", "jp" -> {
                        if (!inBgmBlock) flushHeader()
                        mode = "ja"
                    }
                    "zh", "cn" -> {
                        if (!inBgmBlock) flushHeader()
                        mode = "zh"
                    }
                    "jaw", "jah" -> {
                        flushBgm()
                        if (jaBuf.isNotEmpty() || zhBuf.isNotEmpty()) {
                            flushSpeech()
                        } else if (headerZhBuf.isNotEmpty() || headerJaBuf.isNotEmpty()) {
                            flushHeader()
                        }
                        currentSpeaker = ""
                        isNarrator = false
                        mode = "jaw"
                    }
                    "zhw", "zhh" -> {
                        flushBgm()
                        if (jaBuf.isNotEmpty() || zhBuf.isNotEmpty()) {
                            flushSpeech()
                        }
                        currentSpeaker = ""
                        isNarrator = false
                        mode = "zhw"
                    }
                    "status", "stage", "action", "text" -> {
                        flushSpeech()
                        mode = "status"
                    }
                    "bgm" -> {
                        flushSpeech()
                        inBgmBlock = true
                        mode = "bgm"
                    }
                    "remark", "note" -> {
                        if (jaBuf.isEmpty() && zhBuf.isEmpty() && currentSpeaker.isBlank()) {
                            flushBgm()
                            flushHeader()
                            currentSpeaker = "旁白"
                            isNarrator = true
                            mode = "remark_block"
                        } else {
                            mode = "remark"
                        }
                    }
                    "xx" -> {
                        flushSpeech()
                        currentSpeaker = ""
                        isNarrator = false
                        mode = ""
                    }
                }
                continue
            }

            // 2. Single-line `key: value` or `key=value` fallback
            val sepIdx = findKeySeparator(line)
            if (sepIdx in 1..12) {
                val k = line.substring(0, sepIdx).trim().lowercase()
                val v = line.substring(sepIdx + 1).trim()
                if (k == "bgm") {
                    val cleaned = cleanWikiMarkup(v)
                    if (inBgmBlock) {
                        if (cleaned.isNotBlank()) {
                            if (mode == "ja") {
                                if (bgmJaBuf.isNotEmpty()) bgmJaBuf.append("\n")
                                bgmJaBuf.append(cleaned)
                            } else {
                                if (bgmZhBuf.isNotEmpty()) bgmZhBuf.append("\n")
                                bgmZhBuf.append(cleaned)
                            }
                        }
                    } else {
                        flushSpeech()
                        if (cleaned.isNotBlank()) {
                            entries += DialogueEntry.Banner(type = "bgm", text = cleaned)
                        }
                        mode = ""
                    }
                    continue
                }
                if (k in standaloneTags) {
                    when (k) {
                        "char", "name" -> {
                            flushSpeech()
                            currentSpeaker = cleanWikiMarkup(v)
                            isNarrator = false
                            mode = ""
                        }
                        "narrator", "narration" -> {
                            flushSpeech()
                            currentSpeaker = "旁白"
                            isNarrator = true
                            if (v.isNotBlank()) zhBuf.append(v)
                            mode = "zh"
                        }
                        "status", "stage", "action", "text" -> {
                            flushSpeech()
                            val cleaned = cleanWikiMarkup(v)
                            if (cleaned.isNotBlank()) {
                                entries += DialogueEntry.Banner("status", cleaned)
                            }
                            mode = ""
                        }
                        "jaw", "jah" -> {
                            flushBgm()
                            if (jaBuf.isNotEmpty() || zhBuf.isNotEmpty()) flushSpeech()
                            else if (headerZhBuf.isNotEmpty() || headerJaBuf.isNotEmpty()) flushHeader()
                            if (v.isNotBlank()) {
                                if (headerJaBuf.isNotEmpty()) headerJaBuf.append("\n")
                                headerJaBuf.append(v)
                            }
                            mode = "jaw"
                        }
                        "zhw", "zhh" -> {
                            flushBgm()
                            if (jaBuf.isNotEmpty() || zhBuf.isNotEmpty()) flushSpeech()
                            if (v.isNotBlank()) {
                                if (headerZhBuf.isNotEmpty()) headerZhBuf.append("\n")
                                headerZhBuf.append(v)
                            }
                            mode = "zhw"
                        }
                        "ja", "jp" -> {
                            if (inBgmBlock) {
                                if (v.isNotBlank()) {
                                    if (bgmJaBuf.isNotEmpty()) bgmJaBuf.append("\n")
                                    bgmJaBuf.append(v)
                                }
                            } else {
                                flushHeader()
                                if (v.isNotBlank()) {
                                    if (jaBuf.isNotEmpty()) jaBuf.append("\n")
                                    jaBuf.append(v)
                                }
                            }
                            mode = "ja"
                        }
                        "zh", "cn" -> {
                            if (inBgmBlock) {
                                if (v.isNotBlank()) {
                                    if (bgmZhBuf.isNotEmpty()) bgmZhBuf.append("\n")
                                    bgmZhBuf.append(v)
                                }
                            } else {
                                flushHeader()
                                if (v.isNotBlank()) {
                                    if (zhBuf.isNotEmpty()) zhBuf.append("\n")
                                    zhBuf.append(v)
                                }
                            }
                            mode = "zh"
                        }
                        "remark", "note" -> {
                            if (v.isNotBlank()) {
                                if (remarkBuf.isNotEmpty()) remarkBuf.append("\n")
                                remarkBuf.append(v)
                            }
                            mode = "remark"
                        }
                        "xx" -> {
                            flushSpeech()
                            mode = ""
                        }
                    }
                    continue
                }
            }

            // 3. Accumulate content according to active state machine mode
            when (mode) {
                "char" -> {
                    val cleaned = cleanWikiMarkup(line)
                    if (cleaned.isNotBlank()) {
                        currentSpeaker = if (currentSpeaker.isBlank()) cleaned else "$currentSpeaker · $cleaned"
                    }
                }
                "status" -> {
                    val cleaned = cleanWikiMarkup(line)
                    if (cleaned.isNotBlank()) {
                        entries += DialogueEntry.Banner(type = "status", text = cleaned)
                    }
                }
                "bgm" -> {
                    val cleaned = cleanWikiMarkup(line)
                    if (cleaned.isNotBlank()) {
                        if (bgmZhBuf.isNotEmpty()) bgmZhBuf.append("\n")
                        bgmZhBuf.append(cleaned)
                    }
                }
                "jaw" -> {
                    if (headerJaBuf.isNotEmpty()) headerJaBuf.append("\n")
                    headerJaBuf.append(line)
                }
                "zhw" -> {
                    if (headerZhBuf.isNotEmpty()) headerZhBuf.append("\n")
                    headerZhBuf.append(line)
                }
                "ja" -> {
                    if (inBgmBlock) {
                        if (bgmJaBuf.isNotEmpty()) bgmJaBuf.append("\n")
                        bgmJaBuf.append(line)
                    } else if (line.startsWith("BGM", ignoreCase = true)) {
                        val cleaned = cleanWikiMarkup(line)
                        if (cleaned.isNotBlank()) {
                            entries += DialogueEntry.Banner(type = "bgm", text = cleaned)
                        }
                    } else {
                        if (jaBuf.isNotEmpty()) jaBuf.append("\n")
                        jaBuf.append(line)
                    }
                }
                "zh", "narrator", "remark_block", "name" -> {
                    if (inBgmBlock) {
                        if (bgmZhBuf.isNotEmpty()) bgmZhBuf.append("\n")
                        bgmZhBuf.append(line)
                    } else if (line.startsWith("BGM", ignoreCase = true)) {
                        val cleaned = cleanWikiMarkup(line)
                        if (cleaned.isNotBlank()) {
                            entries += DialogueEntry.Banner(type = "bgm", text = cleaned)
                        }
                    } else {
                        if (zhBuf.isNotEmpty()) zhBuf.append("\n")
                        zhBuf.append(line)
                    }
                }
                "remark" -> {
                    if (remarkBuf.isNotEmpty()) remarkBuf.append("\n")
                    remarkBuf.append(line)
                }
                else -> {
                    if (!line.startsWith("{{") && !line.startsWith("}}") && !line.startsWith("|")) {
                        val cleaned = cleanWikiMarkup(line)
                        if (cleaned.isNotBlank()) {
                            if (zhBuf.isNotEmpty()) zhBuf.append("\n")
                            zhBuf.append(cleaned)
                        }
                    }
                }
            }
        }
        flushSpeech()
        return DialogueDocument(title = title, entries = entries)
    }

    fun parseLyrics(title: String, rawWikitext: String): LyricsDocument {
        val metadata = linkedMapOf<String, String>()
        val lines = mutableListOf<LyricLine>()

        val infoRegex = Regex("""\{\{歌词信息([\s\S]*?)\}\}""")
        infoRegex.find(rawWikitext)?.groupValues?.getOrNull(1)?.let { body ->
            body.split("|").forEach { pair ->
                val idx = pair.indexOf('=')
                if (idx > 0) {
                    val k = pair.substring(0, idx).trim()
                    val v = cleanWikiMarkup(pair.substring(idx + 1).trim())
                        .trimEnd('，', ',', '、', '；', ';')
                        .trim()
                    if (k.isNotBlank() && v.isNotBlank()) {
                        metadata[k] = v
                    }
                }
            }
        }

        val rawBodyText = if (rawWikitext.contains("lyrics=")) {
            rawWikitext.substringAfter("lyrics=")
        } else {
            rawWikitext.replace(infoRegex, "")
        }
        val bodyText = preprocessDslText(rawBodyText)

        val originalLangKeys = setOf("ja", "en", "ko", "fr", "de", "la", "ru", "es", "it", "text")
        val translationKeys = setOf("zh", "zh-hans", "zh-hant", "trans")
        val headerKeys = setOf("jaw", "zhw", "jah", "zhh")

        var curTime = ""
        val curOriginals = linkedMapOf<String, String>()
        var curZh = ""

        fun flushLine() {
            val cleanOrig = curOriginals.mapValues { cleanWikiMarkup(it.value) }.filterValues { it.isNotBlank() }
            val cleanZh = cleanWikiMarkup(curZh)
            if (cleanOrig.isNotEmpty() || cleanZh.isNotBlank()) {
                val origEntries = cleanOrig.entries.toList()
                val primary = origEntries.firstOrNull()
                val secondary = origEntries.getOrNull(1)
                if (primary != null) {
                    lines += LyricLine(
                        timestamp = curTime,
                        originalText = primary.value,
                        originalLang = primary.key,
                        translationText = cleanZh,
                        translationLang = if (cleanZh.isNotBlank()) "zh" else "",
                        secondaryOriginalText = secondary?.value.orEmpty(),
                        secondaryOriginalLang = secondary?.key.orEmpty(),
                        ja = cleanOrig["ja"].orEmpty(),
                        zh = cleanZh,
                        en = cleanOrig["en"].orEmpty()
                    )
                } else {
                    // Chinese-only original lyric line
                    lines += LyricLine(
                        timestamp = curTime,
                        originalText = cleanZh,
                        originalLang = "zh",
                        translationText = "",
                        translationLang = "",
                        zh = cleanZh
                    )
                }
            }
            curTime = ""
            curOriginals.clear()
            curZh = ""
        }

        val keyValueRegex = Regex("""^([a-zA-Z][a-zA-Z0-9-]*)\s*=(.*)$""")

        for (rawLine in bodyText.lines()) {
            val line = rawLine.trim()
            if (line.isBlank() || BEHAVIOR_SWITCH_REGEX.matches(line)) continue
            if (line.lowercase() in headerKeys || line.equals("xx", ignoreCase = true)) {
                flushLine()
                continue
            }

            val kv = keyValueRegex.matchEntire(line)
            if (kv != null) {
                val key = kv.groupValues[1].lowercase()
                val value = kv.groupValues[2].trim()
                when {
                    key == "sep" -> {
                        flushLine()
                        if (lines.lastOrNull()?.isSeparator != true) {
                            lines += LyricLine(isSeparator = true)
                        }
                    }
                    key == "time" -> {
                        if (curOriginals.isNotEmpty() || curZh.isNotBlank()) flushLine()
                        curTime = value
                    }
                    key in originalLangKeys -> {
                        if (curOriginals.containsKey(key)) flushLine()
                        if (value.isNotBlank()) curOriginals[key] = value
                    }
                    key in translationKeys -> {
                        if (value.isNotBlank()) curZh = value
                    }
                    key in headerKeys -> {
                        flushLine()
                        val cleaned = cleanWikiMarkup(value)
                        if (cleaned.isNotBlank()) {
                            lines += LyricLine(originalText = cleaned, originalLang = "other", zh = cleaned)
                        }
                    }
                }
            } else if (line == "---") {
                flushLine()
                if (lines.lastOrNull()?.isSeparator != true) {
                    lines += LyricLine(isSeparator = true)
                }
            } else if (!line.startsWith("{{") && !line.startsWith("}}") && !line.startsWith("|")) {
                flushLine()
                val cleaned = cleanWikiMarkup(line)
                if (cleaned.isNotBlank()) {
                    lines += LyricLine(originalText = cleaned, originalLang = "other", zh = cleaned)
                }
            }
        }
        flushLine()

        val metaLangs = metadata["语言"]
            ?.split(Regex("""[，,、/|]+"""))
            ?.map { it.trim() }
            ?.filter { it.isNotBlank() }
            .orEmpty()
        val detectedLangs = lines
            .filterNot { it.isSeparator }
            .flatMap { listOfNotNull(it.originalLang.takeIf(String::isNotBlank), it.secondaryOriginalLang.takeIf(String::isNotBlank)) }
            .distinct()
            .map { langCodeToLabel(it) }
        val finalLangs = metaLangs.ifEmpty { detectedLangs }

        return LyricsDocument(
            title = title,
            metadata = metadata,
            lines = lines,
            originalLanguages = finalLangs,
            hasTranslation = lines.any { !it.isSeparator && it.translationText.isNotBlank() },
            hasTimestamps = lines.any { !it.isSeparator && it.timestamp.isNotBlank() }
        )
    }

    private fun langCodeToLabel(code: String): String = when (code.lowercase()) {
        "ja" -> "日文"
        "en" -> "英文"
        "zh", "zh-hans", "zh-hant" -> "中文"
        "ko" -> "韩文"
        "fr" -> "法文"
        "de" -> "德文"
        "la" -> "拉丁文"
        "ru" -> "俄文"
        else -> code.uppercase()
    }

    fun parseOmake(title: String, rawWikitext: String): OmakeDocument {
        val metadata = linkedMapOf<String, String>()
        val sections = mutableListOf<OmakeSection>()

        val infoRegex = Regex("""\{\{纯文本文档([\s\S]*?)\}\}""")
        infoRegex.find(rawWikitext)?.groupValues?.getOrNull(1)?.let { body ->
            body.split("|").forEach { pair ->
                val idx = pair.indexOf('=')
                if (idx > 0) {
                    val k = pair.substring(0, idx).trim()
                    val v = cleanWikiMarkup(pair.substring(idx + 1).trim())
                    if (k.isNotBlank() && v.isNotBlank()) {
                        metadata[k] = v
                    }
                }
            }
        }

        val cleaned = preprocessDslText(rawWikitext.replace(infoRegex, ""))

        var currentHeading = "正文"
        var currentLang = "zh" // ja, zh, jaw, zhw
        val jaList = mutableListOf<String>()
        val zhList = mutableListOf<String>()
        var pendingJaHeading = ""

        fun flushSection() {
            if (jaList.isNotEmpty() || zhList.isNotEmpty()) {
                sections += OmakeSection(
                    heading = currentHeading,
                    jaParagraphs = jaList.toList(),
                    zhParagraphs = zhList.toList()
                )
                jaList.clear()
                zhList.clear()
            }
        }

        for (rawLine in cleaned.lines()) {
            val line = rawLine.trim()
            if (line.isBlank() || BEHAVIOR_SWITCH_REGEX.matches(line)) continue
            val lower = line.lowercase()
            when {
                line.startsWith("==") && line.endsWith("==") -> {
                    flushSection()
                    pendingJaHeading = ""
                    currentHeading = cleanWikiMarkup(line.trim('=').trim()).ifBlank { "正文" }
                }
                lower == "xx" -> {
                    flushSection()
                }
                lower == "jaw" || lower.startsWith("jaw:") || lower.startsWith("jaw=") ||
                    lower == "jah" || lower.startsWith("jah:") || lower.startsWith("jah=") -> {
                    flushSection()
                    currentLang = "jaw"
                    val rest = cleanWikiMarkup(line.drop(3).removePrefix(":").removePrefix("=").trim())
                    if (rest.isNotBlank()) {
                        pendingJaHeading = rest
                        currentHeading = rest
                    }
                }
                lower == "zhw" || lower.startsWith("zhw:") || lower.startsWith("zhw=") ||
                    lower == "zhh" || lower.startsWith("zhh:") || lower.startsWith("zhh=") -> {
                    currentLang = "zhw"
                    val rest = cleanWikiMarkup(line.drop(3).removePrefix(":").removePrefix("=").trim())
                    if (rest.isNotBlank()) {
                        currentHeading = rest
                        pendingJaHeading = ""
                    }
                }
                lower == "ja" || lower.startsWith("ja:") || lower.startsWith("ja=") -> {
                    currentLang = "ja"
                    val rest = cleanWikiMarkup(line.drop(2).removePrefix(":").removePrefix("=").trim())
                    if (rest.isNotBlank()) jaList += rest
                }
                lower == "zh" || lower.startsWith("zh:") || lower.startsWith("zh=") -> {
                    currentLang = "zh"
                    val rest = cleanWikiMarkup(line.drop(2).removePrefix(":").removePrefix("=").trim())
                    if (rest.isNotBlank()) zhList += rest
                }
                else -> {
                    if (line.startsWith("{{") || line.startsWith("}}") || line.startsWith("|")) continue
                    val text = cleanWikiMarkup(line)
                    if (text.isNotBlank()) {
                        when (currentLang) {
                            "jaw" -> {
                                pendingJaHeading = if (pendingJaHeading.isBlank()) text else "$pendingJaHeading $text"
                                currentHeading = pendingJaHeading
                            }
                            "zhw" -> {
                                currentHeading = if (pendingJaHeading.isNotBlank() && currentHeading == pendingJaHeading) {
                                    text
                                } else if (currentHeading == "正文") {
                                    text
                                } else {
                                    "$currentHeading · $text"
                                }
                                pendingJaHeading = ""
                            }
                            "ja" -> jaList += text
                            else -> zhList += text
                        }
                    }
                }
            }
        }
        flushSection()
        return OmakeDocument(title = title, metadata = metadata, sections = sections)
    }

    private fun findKeySeparator(line: String): Int {
        val colon = line.indexOf(':')
        val eq = line.indexOf('=')
        return when {
            colon in 1..12 && (eq !in 1..12 || colon < eq) -> colon
            eq in 1..12 -> eq
            else -> -1
        }
    }

    /**
     * Preprocesses raw MediaWiki DSL text before line-state-machine parsing:
     * 1. Strips all MediaWiki behavior switches (`__NOTOC__`, `__TOC__`, `__OMAKE__`, etc.)
     * 2. Strips balanced multi-line `{{...}}` template blocks (header boxes, navboxes, etc.)
     * 3. Strips balanced `[[文件:...]]` / `[[File:...]]` / `[[分类:...]]` embeds
     * 4. Strips `<ref>...</ref>` footnotes and unwraps `<nowiki>` tags
     */
    private fun preprocessDslText(raw: String): String {
        val noRefs = raw
            .replace("\r\n", "\n")
            .replace(REF_TAG_REGEX, "")
            .replace(NOWIKI_TAG_REGEX, "")
        val noMultilineTemplates = stripMultilineTemplates(noRefs)
        val noFilesOrCats = stripFileAndCategoryLinks(noMultilineTemplates)
        return noFilesOrCats
            .replace(BEHAVIOR_SWITCH_REGEX, "")
            .replace(STRUCTURAL_TEMPLATE_REGEX, "")
    }

    private fun stripMultilineTemplates(input: String): String {
        if (!input.contains("{{")) return input
        val sb = StringBuilder(input.length)
        var i = 0
        val n = input.length
        while (i < n) {
            if (i + 1 < n && input[i] == '{' && input[i + 1] == '{') {
                val start = i
                var depth = 0
                var j = i
                var hasNewline = false
                while (j < n) {
                    if (j + 1 < n && input[j] == '{' && input[j + 1] == '{') {
                        depth++
                        j += 2
                    } else if (j + 1 < n && input[j] == '}' && input[j + 1] == '}') {
                        depth--
                        j += 2
                        if (depth == 0) break
                    } else {
                        if (input[j] == '\n' || input[j] == '\r') hasNewline = true
                        j++
                    }
                }
                if (depth == 0 && hasNewline) {
                    i = j
                } else {
                    sb.append(input, start, j)
                    i = j
                }
            } else {
                sb.append(input[i])
                i++
            }
        }
        return sb.toString()
    }

    private fun stripFileAndCategoryLinks(input: String): String {
        if (!input.contains("[[")) return input
        val sb = StringBuilder(input.length)
        var i = 0
        val n = input.length
        while (i < n) {
            if (i + 1 < n && input[i] == '[' && input[i + 1] == '[') {
                val start = i
                var depth = 0
                var j = i
                while (j < n) {
                    if (j + 1 < n && input[j] == '[' && input[j + 1] == '[') {
                        depth++
                        j += 2
                    } else if (j + 1 < n && input[j] == ']' && input[j + 1] == ']') {
                        depth--
                        j += 2
                        if (depth == 0) break
                    } else {
                        j++
                    }
                }
                val content = input.substring(start + 2, (j - 2).coerceAtLeast(start + 2)).trimStart()
                if (depth == 0 && FILE_OR_CAT_PREFIX_REGEX.containsMatchIn(content)) {
                    i = j
                } else {
                    sb.append(input, start, j)
                    i = j
                }
            } else {
                sb.append(input[i])
                i++
            }
        }
        return sb.toString()
    }

    private fun cleanWikiMarkup(raw: String): String {
        return stripFileAndCategoryLinks(raw)
            .replace(BEHAVIOR_SWITCH_REGEX, "")
            .replace(REF_TAG_REGEX, "")
            .replace(NOWIKI_TAG_REGEX, "")
            .replace(STRUCTURAL_TEMPLATE_REGEX, "")
            .replace(Regex("""\{\{ruby(?:-[a-z]+)?\|([^|{}]+)\|([^|{}]+)\}\}""", RegexOption.IGNORE_CASE), "$1（$2）")
            .replace(Regex("""\{\{lang\|[^|{}]+\|([^{}]+)\}\}""", RegexOption.IGNORE_CASE), "$1")
            .replace(Regex("""\[https?://\S+\s+([^\]]+)\]"""), "$1")
            .replace(Regex("""\[\[(?:[^|\]]*\|)?([^\]]+)\]\]"""), "$1")
            .replace(Regex("""\{\{[^|{}]+\|(?:[^{}|]*\|)*([^{}|]+)\}\}"""), "$1")
            .replace(Regex("""\{\{[^{}]+\}\}"""), "")
            .replace(Regex("""'''?"""), "")
            .replace(Regex("""<br\s*/?>""", RegexOption.IGNORE_CASE), "\n")
            .replace(Regex("""<[^>]+>"""), "")
            .replace("&#45;", "-")
            .replace("&#61;", "=")
            .replace("&nbsp;", " ")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .trim()
    }
}
