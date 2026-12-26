package cc.thbwiki.reader.data.model

import androidx.compose.runtime.Immutable

/**
 * Bidirectional MediaWiki subject <-> talk mapping for THBWiki (`thwiki.cc`).
 *
 * Mirrors THBWiki's verified `meta=siteinfo&siprop=namespaces` configuration, including
 * all localized Chinese namespace prefixes, canonical English aliases, and whether the
 * talk namespace defaults to `Extension:Flow` (`defaultcontentmodel = flow-board`).
 */
@Immutable
data class WikiTalkPair(
    val subjectTitle: String,
    val talkTitle: String,
    val subjectNamespaceId: Int,
    val talkNamespaceId: Int,
    val isCurrentlyTalk: Boolean,
    val subjectLabel: String,
    val talkLabel: String,
    val isFlowDefaultTalk: Boolean
) {
    val peerTitle: String
        get() = if (isCurrentlyTalk) subjectTitle else talkTitle
}

object WikiNamespaceMapper {

    private data class NamespacePairSpec(
        val subjectId: Int,
        val talkId: Int,
        val canonicalSubjectPrefix: String, // empty for main NS 0
        val canonicalTalkPrefix: String,
        val subjectLabel: String,
        val talkLabel: String,
        val subjectAliases: List<String>,
        val talkAliases: List<String>,
        val isFlowDefaultTalk: Boolean
    )

    /**
     * Authoritative THBWiki namespace pair table (verified against `thwiki.cc/api.php?action=query&meta=siteinfo`).
     */
    private val PAIR_SPECS: List<NamespacePairSpec> = listOf(
        NamespacePairSpec(
            subjectId = 0,
            talkId = 1,
            canonicalSubjectPrefix = "",
            canonicalTalkPrefix = "讨论",
            subjectLabel = "词条",
            talkLabel = "讨论",
            subjectAliases = emptyList(),
            talkAliases = listOf("讨论", "討論", "Talk"),
            isFlowDefaultTalk = true
        ),
        NamespacePairSpec(
            subjectId = 2,
            talkId = 3,
            canonicalSubjectPrefix = "用户",
            canonicalTalkPrefix = "用户讨论",
            subjectLabel = "用户",
            talkLabel = "用户讨论",
            subjectAliases = listOf("用户", "用戶", "使用者", "User"),
            talkAliases = listOf("用户讨论", "用戶討論", "使用者討論", "User talk", "User_talk"),
            isFlowDefaultTalk = true
        ),
        NamespacePairSpec(
            subjectId = 4,
            talkId = 5,
            canonicalSubjectPrefix = "THBWiki",
            canonicalTalkPrefix = "THBWiki讨论",
            subjectLabel = "THBWiki",
            talkLabel = "THBWiki讨论",
            subjectAliases = listOf("THBWiki", "Project", "东方维基"),
            talkAliases = listOf("THBWiki讨论", "THBWiki討論", "Project talk", "Project_talk", "THBWiki talk"),
            isFlowDefaultTalk = true
        ),
        NamespacePairSpec(
            subjectId = 6,
            talkId = 7,
            canonicalSubjectPrefix = "文件",
            canonicalTalkPrefix = "文件讨论",
            subjectLabel = "文件",
            talkLabel = "文件讨论",
            subjectAliases = listOf("文件", "檔案", "图像", "圖像", "File", "Image"),
            talkAliases = listOf("文件讨论", "文件討論", "檔案討論", "图像讨论", "File talk", "File_talk", "Image talk", "Image_talk"),
            isFlowDefaultTalk = true
        ),
        NamespacePairSpec(
            subjectId = 8,
            talkId = 9,
            canonicalSubjectPrefix = "MediaWiki",
            canonicalTalkPrefix = "MediaWiki讨论",
            subjectLabel = "MediaWiki",
            talkLabel = "MediaWiki讨论",
            subjectAliases = listOf("MediaWiki"),
            talkAliases = listOf("MediaWiki讨论", "MediaWiki討論", "MediaWiki talk", "MediaWiki_talk"),
            isFlowDefaultTalk = true
        ),
        NamespacePairSpec(
            subjectId = 10,
            talkId = 11,
            canonicalSubjectPrefix = "模板",
            canonicalTalkPrefix = "模板讨论",
            subjectLabel = "模板",
            talkLabel = "模板讨论",
            subjectAliases = listOf("模板", "样板", "樣板", "Template"),
            talkAliases = listOf("模板讨论", "模板討論", "样板讨论", "Template talk", "Template_talk"),
            isFlowDefaultTalk = true
        ),
        NamespacePairSpec(
            subjectId = 12,
            talkId = 13,
            canonicalSubjectPrefix = "帮助",
            canonicalTalkPrefix = "帮助讨论",
            subjectLabel = "帮助",
            talkLabel = "帮助讨论",
            subjectAliases = listOf("帮助", "幫助", "使用說明", "Help"),
            talkAliases = listOf("帮助讨论", "幫助討論", "Help talk", "Help_talk"),
            isFlowDefaultTalk = true
        ),
        NamespacePairSpec(
            subjectId = 14,
            talkId = 15,
            canonicalSubjectPrefix = "分类",
            canonicalTalkPrefix = "分类讨论",
            subjectLabel = "分类",
            talkLabel = "分类讨论",
            subjectAliases = listOf("分类", "分類", "Category"),
            talkAliases = listOf("分类讨论", "分類討論", "Category talk", "Category_talk"),
            isFlowDefaultTalk = true
        ),
        NamespacePairSpec(
            subjectId = 102,
            talkId = 103,
            canonicalSubjectPrefix = "属性",
            canonicalTalkPrefix = "属性讨论",
            subjectLabel = "属性",
            talkLabel = "属性讨论",
            subjectAliases = listOf("属性", "屬性", "Property"),
            talkAliases = listOf("属性讨论", "屬性討論", "Property talk", "Property_talk"),
            isFlowDefaultTalk = true
        ),
        NamespacePairSpec(
            subjectId = 108,
            talkId = 109,
            canonicalSubjectPrefix = "概念",
            canonicalTalkPrefix = "概念讨论",
            subjectLabel = "概念",
            talkLabel = "概念讨论",
            subjectAliases = listOf("概念", "Concept"),
            talkAliases = listOf("概念讨论", "概念討論", "Concept talk", "Concept_talk"),
            isFlowDefaultTalk = true
        ),
        NamespacePairSpec(
            subjectId = 200,
            talkId = 201,
            canonicalSubjectPrefix = "用户Wiki",
            canonicalTalkPrefix = "用户Wiki讨论",
            subjectLabel = "用户Wiki",
            talkLabel = "用户Wiki讨论",
            subjectAliases = listOf("用户Wiki", "UserWiki"),
            talkAliases = listOf("用户Wiki讨论", "UserWiki talk", "UserWiki_talk"),
            isFlowDefaultTalk = false
        ),
        NamespacePairSpec(
            subjectId = 202,
            talkId = 203,
            canonicalSubjectPrefix = "用户资料",
            canonicalTalkPrefix = "用户资料讨论",
            subjectLabel = "用户资料",
            talkLabel = "用户资料讨论",
            subjectAliases = listOf("用户资料", "User profile", "User_profile"),
            talkAliases = listOf("用户资料讨论", "User profile talk", "User_profile_talk"),
            isFlowDefaultTalk = false
        ),
        NamespacePairSpec(
            subjectId = 274,
            talkId = 275,
            canonicalSubjectPrefix = "Widget",
            canonicalTalkPrefix = "Widget talk",
            subjectLabel = "Widget",
            talkLabel = "Widget讨论",
            subjectAliases = listOf("Widget"),
            talkAliases = listOf("Widget talk", "Widget_talk"),
            isFlowDefaultTalk = false
        ),
        NamespacePairSpec(
            subjectId = 506,
            talkId = 507,
            canonicalSubjectPrefix = "附带文档",
            canonicalTalkPrefix = "附带文档讨论",
            subjectLabel = "附带文档",
            talkLabel = "附带文档讨论",
            subjectAliases = listOf("附带文档", "附帶文檔"),
            talkAliases = listOf("附带文档讨论", "附帶文檔討論"),
            isFlowDefaultTalk = true
        ),
        NamespacePairSpec(
            subjectId = 508,
            talkId = 509,
            canonicalSubjectPrefix = "游戏对话",
            canonicalTalkPrefix = "游戏对话讨论",
            subjectLabel = "游戏对话",
            talkLabel = "游戏对话讨论",
            subjectAliases = listOf("游戏对话", "遊戲對話"),
            talkAliases = listOf("游戏对话讨论", "遊戲對話討論"),
            isFlowDefaultTalk = true
        ),
        NamespacePairSpec(
            subjectId = 512,
            talkId = 513,
            canonicalSubjectPrefix = "歌词",
            canonicalTalkPrefix = "歌词讨论",
            subjectLabel = "歌词",
            talkLabel = "歌词讨论",
            subjectAliases = listOf("歌词", "歌詞"),
            talkAliases = listOf("歌词讨论", "歌詞討論"),
            isFlowDefaultTalk = true
        ),
        NamespacePairSpec(
            subjectId = 828,
            talkId = 829,
            canonicalSubjectPrefix = "模块",
            canonicalTalkPrefix = "模块讨论",
            subjectLabel = "模块",
            talkLabel = "模块讨论",
            subjectAliases = listOf("模块", "模組", "Module"),
            talkAliases = listOf("模块讨论", "模組討論", "Module talk", "Module_talk"),
            isFlowDefaultTalk = true
        )
    )

    private val NON_PAIRABLE_PREFIXES: Map<String, Int> = mapOf(
        "特殊" to -1,
        "special" to -1,
        "媒体" to -2,
        "media" to -2,
        "topic" to 2600,
        "话题" to 2600,
        "話題" to 2600
    )

    private val LABEL_BY_ID: Map<Int, String> = buildMap {
        put(-2, "媒体")
        put(-1, "特殊")
        put(2600, "话题")
        PAIR_SPECS.forEach { spec ->
            put(spec.subjectId, spec.subjectLabel)
            put(spec.talkId, spec.talkLabel)
        }
    }

    private val FLOW_DEFAULT_TALK_IDS: Set<Int> = PAIR_SPECS
        .filter { it.isFlowDefaultTalk }
        .mapTo(HashSet()) { it.talkId }

    const val SITE_DISCUSSION_BOARD_TITLE: String = "讨论:讨论板"

    private fun normalizePrefixKey(raw: String): String =
        raw.trim().replace('_', ' ').replace(Regex("\\s+"), " ").lowercase()

    private data class PrefixMatch(
        val spec: NamespacePairSpec,
        val isTalk: Boolean,
        val remainder: String
    )

    private val PREFIX_LOOKUP: Map<String, Pair<NamespacePairSpec, Boolean>> = buildMap {
        for (spec in PAIR_SPECS) {
            for (alias in spec.subjectAliases) {
                put(normalizePrefixKey(alias), spec to false)
            }
            for (alias in spec.talkAliases) {
                put(normalizePrefixKey(alias), spec to true)
            }
        }
    }

    private fun matchKnownPrefix(cleanTitle: String): PrefixMatch? {
        val colonIdx = cleanTitle.indexOf(':')
        if (colonIdx <= 0) return null
        val prefix = cleanTitle.substring(0, colonIdx)
        val remainder = cleanTitle.substring(colonIdx + 1).trim()
        if (remainder.isBlank()) return null
        val hit = PREFIX_LOOKUP[normalizePrefixKey(prefix)] ?: return null
        return PrefixMatch(spec = hit.first, isTalk = hit.second, remainder = remainder)
    }

    private fun isNonPairable(cleanTitle: String): Boolean {
        val colonIdx = cleanTitle.indexOf(':')
        if (colonIdx <= 0) return false
        val key = normalizePrefixKey(cleanTitle.substring(0, colonIdx))
        return NON_PAIRABLE_PREFIXES.containsKey(key)
    }

    /**
     * Resolves the MediaWiki namespace ID for any THBWiki page title.
     */
    fun resolveNamespaceId(rawTitle: String): Int {
        val clean = WikiTargetRef.parse(rawTitle).pageTitle.replace('_', ' ').trim()
        if (clean.isBlank()) return 0
        val colonIdx = clean.indexOf(':')
        if (colonIdx > 0) {
            val prefixKey = normalizePrefixKey(clean.substring(0, colonIdx))
            NON_PAIRABLE_PREFIXES[prefixKey]?.let { return it }
            PREFIX_LOOKUP[prefixKey]?.let { (spec, isTalk) ->
                return if (isTalk) spec.talkId else spec.subjectId
            }
        }
        return 0
    }

    fun isTalkNamespace(namespaceId: Int): Boolean =
        namespaceId > 0 && namespaceId != 2600 && namespaceId % 2 == 1

    fun isTalkTitle(rawTitle: String): Boolean =
        isTalkNamespace(resolveNamespaceId(rawTitle))

    fun isFlowDefaultTalkNamespace(namespaceId: Int): Boolean =
        namespaceId in FLOW_DEFAULT_TALK_IDS

    fun isFlowDefaultTalkTitle(rawTitle: String): Boolean =
        isFlowDefaultTalkNamespace(resolveNamespaceId(rawTitle))

    fun isSiteDiscussionBoard(rawTitle: String): Boolean {
        val clean = WikiTargetRef.parse(rawTitle).pageTitle.replace('_', ' ').trim()
        return clean == SITE_DISCUSSION_BOARD_TITLE ||
            clean.equals("Talk:讨论板", ignoreCase = true)
    }

    fun labelForId(namespaceId: Int): String =
        LABEL_BY_ID[namespaceId] ?: if (isTalkNamespace(namespaceId)) "讨论" else "页面"

    /**
     * Strips the namespace prefix from a Talk title (e.g. `讨论:博丽灵梦` -> `博丽灵梦`,
     * `分类讨论:官方角色` -> `官方角色`) while keeping subpage paths intact.
     */
    fun stripNamespacePrefix(rawTitle: String): String {
        val clean = WikiTargetRef.parse(rawTitle).pageTitle.replace('_', ' ').trim()
        val match = matchKnownPrefix(clean)
        return match?.remainder ?: clean
    }

    /**
     * Resolves the bidirectional [WikiTalkPair] for any pairable THBWiki page title.
     * Returns `null` for blank titles, `特殊:`/`Special:`, `媒体:`/`Media:`, or `Topic:`/`话题:` pages.
     */
    fun resolvePair(rawTitle: String): WikiTalkPair? {
        val clean = WikiTargetRef.parse(rawTitle).pageTitle.replace('_', ' ').trim()
        if (clean.isBlank() || isNonPairable(clean)) return null

        val match = matchKnownPrefix(clean)
        return if (match != null) {
            val spec = match.spec
            val subjectTitle = if (spec.canonicalSubjectPrefix.isEmpty()) {
                match.remainder
            } else {
                "${spec.canonicalSubjectPrefix}:${match.remainder}"
            }
            val talkTitle = "${spec.canonicalTalkPrefix}:${match.remainder}"
            WikiTalkPair(
                subjectTitle = subjectTitle,
                talkTitle = talkTitle,
                subjectNamespaceId = spec.subjectId,
                talkNamespaceId = spec.talkId,
                isCurrentlyTalk = match.isTalk,
                subjectLabel = spec.subjectLabel,
                talkLabel = spec.talkLabel,
                isFlowDefaultTalk = spec.isFlowDefaultTalk
            )
        } else {
            // Unprefixed (or title containing a literal colon like `东方红魔乡：新典` / `Touhou:Foo`) -> Main NS 0 <-> Talk NS 1
            val mainSpec = PAIR_SPECS.first()
            WikiTalkPair(
                subjectTitle = clean,
                talkTitle = "${mainSpec.canonicalTalkPrefix}:$clean",
                subjectNamespaceId = mainSpec.subjectId,
                talkNamespaceId = mainSpec.talkId,
                isCurrentlyTalk = false,
                subjectLabel = mainSpec.subjectLabel,
                talkLabel = mainSpec.talkLabel,
                isFlowDefaultTalk = mainSpec.isFlowDefaultTalk
            )
        }
    }

    fun toTalkTitle(rawTitle: String): String? = resolvePair(rawTitle)?.talkTitle

    fun toSubjectTitle(rawTitle: String): String? = resolvePair(rawTitle)?.subjectTitle
}
