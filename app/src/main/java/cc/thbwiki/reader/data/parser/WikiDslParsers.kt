package cc.thbwiki.reader.data.parser

import cc.thbwiki.reader.data.model.DialogueDocument
import cc.thbwiki.reader.data.model.DialogueEntry
import cc.thbwiki.reader.data.model.LyricLine
import cc.thbwiki.reader.data.model.LyricsDocument
import cc.thbwiki.reader.data.model.OmakeDocument
import cc.thbwiki.reader.data.model.OmakeSection

/**
 * Pure-native parsers for THBWiki's three plain-text DSL namespaces:
 * - NS 508: 游戏对话 (__DIALOGUE__) — real THBWiki line-state-machine syntax!
 * - NS 512: 歌词 (__LYRICS__)
 * - NS 506: 附带文档 (__OMAKETXT__)
 */
object WikiDslParsers {

    fun isDialogueDsl(raw: String): Boolean =
        raw.contains("__DIALOGUE__") || raw.contains("{{对话表")

    fun isLyricsDsl(raw: String): Boolean =
        raw.contains("__LYRICS__") || raw.contains("lyrics=")

    fun isOmakeDsl(raw: String): Boolean =
        raw.contains("__OMAKETXT__")

    fun parseDialogue(title: String, rawWikitext: String): DialogueDocument {
        val entries = mutableListOf<DialogueEntry>()
        val lines = rawWikitext.lines()

        var mode = "" // char, ja, zh, status, bgm, narrator, remark
        var currentSpeaker = ""
        var isNarrator = false
        var jaBuf = StringBuilder()
        var zhBuf = StringBuilder()
        var remarkBuf = StringBuilder()

        fun flushSpeech() {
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

        val standaloneTags = setOf("char", "name", "narrator", "narration", "ja", "jp", "zh", "cn", "status", "bgm", "remark", "note", "stage", "action")

        for (rawLine in lines) {
            val line = rawLine.trim()
            if (line.isBlank() || line == "__DIALOGUE__" || line.startsWith("[[分类:") || line.startsWith("[[Category:")) {
                continue
            }

            // Section heading ==Stage 1==
            if (line.startsWith("==") && line.endsWith("==")) {
                flushSpeech()
                mode = ""
                entries += DialogueEntry.Banner(type = "section", text = line.trim('=').trim())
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
                    "char", "name" -> {
                        flushSpeech()
                        currentSpeaker = ""
                        isNarrator = false
                        mode = "char"
                    }
                    "narrator", "narration" -> {
                        flushSpeech()
                        currentSpeaker = "旁白"
                        isNarrator = true
                        mode = "narrator"
                    }
                    "ja", "jp" -> mode = "ja"
                    "zh", "cn" -> mode = "zh"
                    "status", "stage", "action" -> {
                        flushSpeech()
                        mode = "status"
                    }
                    "bgm" -> {
                        flushSpeech()
                        mode = "bgm"
                    }
                    "remark", "note" -> mode = "remark"
                }
                continue
            }

            // 2. Single-line `key: value` or `key=value` fallback
            val colonIdx = line.indexOf(':')
            if (colonIdx in 1..12) {
                val k = line.substring(0, colonIdx).trim().lowercase()
                val v = line.substring(colonIdx + 1).trim()
                if (k == "bgm") {
                    flushSpeech()
                    entries += DialogueEntry.Banner(type = "bgm", text = cleanWikiMarkup(v))
                    continue
                }
                if (k in standaloneTags) {
                    when (k) {
                        "char", "name" -> { flushSpeech(); currentSpeaker = cleanWikiMarkup(v); isNarrator = false; mode = "" }
                        "narrator" -> { flushSpeech(); currentSpeaker = "旁白"; isNarrator = true; if (v.isNotBlank()) zhBuf.append(v); mode = "zh" }
                        "status", "stage" -> { flushSpeech(); entries += DialogueEntry.Banner("status", cleanWikiMarkup(v)); mode = "" }
                        "ja", "jp" -> { if (jaBuf.isNotEmpty()) jaBuf.append("\n"); jaBuf.append(v); mode = "ja" }
                        "zh", "cn" -> { if (zhBuf.isNotEmpty()) zhBuf.append("\n"); zhBuf.append(v); mode = "zh" }
                        "remark", "note" -> { if (remarkBuf.isNotEmpty()) remarkBuf.append("\n"); remarkBuf.append(v); mode = "remark" }
                    }
                    continue
                }
            }

            // 3. Accumulate content according to active state machine mode
            when (mode) {
                "char" -> {
                    currentSpeaker = if (currentSpeaker.isBlank()) cleanWikiMarkup(line) else "$currentSpeaker · ${cleanWikiMarkup(line)}"
                }
                "status" -> {
                    entries += DialogueEntry.Banner(type = "status", text = cleanWikiMarkup(line))
                }
                "bgm" -> {
                    entries += DialogueEntry.Banner(type = "bgm", text = cleanWikiMarkup(line))
                }
                "ja" -> {
                    if (line.startsWith("BGM", ignoreCase = true)) {
                        entries += DialogueEntry.Banner(type = "bgm", text = cleanWikiMarkup(line))
                    } else {
                        if (jaBuf.isNotEmpty()) jaBuf.append("\n")
                        jaBuf.append(line)
                    }
                }
                "zh", "narrator" -> {
                    if (line.startsWith("BGM", ignoreCase = true)) {
                        entries += DialogueEntry.Banner(type = "bgm", text = cleanWikiMarkup(line))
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
                    if (!line.startsWith("{{") && !line.startsWith("}}")) {
                        if (zhBuf.isNotEmpty()) zhBuf.append("\n")
                        zhBuf.append(line)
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

        val bodyText = if (rawWikitext.contains("lyrics=")) {
            rawWikitext.substringAfter("lyrics=")
        } else {
            rawWikitext.replace(infoRegex, "")
        }

        val originalLangKeys = setOf("ja", "en", "ko", "fr", "de", "la", "ru", "es", "it", "text")
        val translationKeys = setOf("zh", "zh-hans", "zh-hant", "trans")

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
            if (line.isBlank() || line == "__LYRICS__" || line.startsWith("[[分类:")) continue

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
                }
            } else if (line == "---") {
                flushLine()
                if (lines.lastOrNull()?.isSeparator != true) {
                    lines += LyricLine(isSeparator = true)
                }
            } else if (!line.startsWith("{{") && !line.startsWith("}}")) {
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

        val cleaned = rawWikitext
            .replace("__OMAKETXT__", "")
            .replace(infoRegex, "")
            .replace(Regex("""\[\[分类:[^\]]+\]\]"""), "")

        var currentHeading = "正文"
        var currentLang = "zh"
        val jaList = mutableListOf<String>()
        val zhList = mutableListOf<String>()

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
            if (line.isBlank()) continue
            when {
                line.startsWith("==") && line.endsWith("==") -> {
                    flushSection()
                    currentHeading = line.trim('=').trim()
                }
                line.equals("ja", ignoreCase = true) || line.startsWith("ja:", ignoreCase = true) || line.startsWith("ja=", ignoreCase = true) -> {
                    currentLang = "ja"
                    val rest = line.drop(2).removePrefix(":").removePrefix("=").trim()
                    if (rest.isNotBlank()) jaList += cleanWikiMarkup(rest)
                }
                line.equals("zh", ignoreCase = true) || line.startsWith("zh:", ignoreCase = true) || line.startsWith("zh=", ignoreCase = true) -> {
                    currentLang = "zh"
                    val rest = line.drop(2).removePrefix(":").removePrefix("=").trim()
                    if (rest.isNotBlank()) zhList += cleanWikiMarkup(rest)
                }
                else -> {
                    val text = cleanWikiMarkup(line)
                    if (text.isNotBlank()) {
                        if (currentLang == "ja") jaList += text else zhList += text
                    }
                }
            }
        }
        flushSection()
        return OmakeDocument(title = title, metadata = metadata, sections = sections)
    }

    private fun cleanWikiMarkup(raw: String): String {
        return raw
            .replace(Regex("""\{\{ruby\|([^|{}]+)\|([^|{}]+)\}\}""", RegexOption.IGNORE_CASE), "$1（$2）")
            .replace(Regex("""\{\{lang\|[^|{}]+\|([^{}]+)\}\}""", RegexOption.IGNORE_CASE), "$1")
            .replace(Regex("""\[https?://\S+\s+([^\]]+)\]"""), "$1")
            .replace(Regex("""\[\[(?:[^|\]]*\|)?([^\]]+)\]\]"""), "$1")
            .replace(Regex("""\{\{[^|{}]+\|(?:[^{}|]*\|)*([^{}|]+)\}\}"""), "$1")
            .replace(Regex("""\{\{[^{}]+\}\}"""), "")
            .replace(Regex("""'''?"""), "")
            .replace(Regex("""<br\s*/?>""", RegexOption.IGNORE_CASE), "\n")
            .replace(Regex("""<[^>]+>"""), "")
            .trim()
    }
}
