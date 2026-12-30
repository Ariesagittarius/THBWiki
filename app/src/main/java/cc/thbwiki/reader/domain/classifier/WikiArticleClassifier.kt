package cc.thbwiki.reader.domain.classifier

/**
 * Orthogonal semantic entity taxonomy for THBWiki pages.
 *
 * Strictly separates entity identity ("is-a") from relational attributes ("released-at",
 * "created-by", "featured-character") and technical maintenance/hidden categories.
 */
enum class WikiEntityCategory {
    // Structural / Non-main namespaces
    CATEGORY_INDEX,
    AUDIO_FILE,
    MEDIA_FILE,
    LYRICS,
    GAME_DIALOGUE,
    OMAKE_DOC,
    SITE_COMMUNITY,
    FLOW_DISCUSSION,
    TALK_PAGE,
    USER_PAGE,
    SITE_DOC_HELP,
    DISAMBIGUATION,

    // Main-space semantic entities
    CIRCLE,
    EVENT,
    OFFICIAL_GAME,
    DOUJIN_GAME,
    CHARACTER,
    REAL_PERSON,
    OFFICIAL_ALBUM,
    DOUJIN_ALBUM,
    MUSIC_TRACK,
    OFFICIAL_PUBLICATION,
    DOUJIN_PUBLICATION,
    SPELL_CARD,
    LOCATION,
    LORE_SETTING,

    // Conservative fallback when high-confidence identity signals are absent
    GENERAL_ARTICLE
}

enum class ClassificationSource {
    NAMESPACE,
    STRUCTURAL_FLAG,
    SMW_PRIMARY_KEY,
    EXACT_CATEGORY,
    PATTERN_CATEGORY,
    TITLE_SUBPAGE,
    DESCRIPTION_LEAD,
    FALLBACK
}

data class ArticleClassificationResult(
    val category: WikiEntityCategory,
    val source: ClassificationSource,
    val matchedSignal: String
)

/**
 * Pure, framework-agnostic input snapshot for classifying a THBWiki page.
 */
data class ArticleClassificationInput(
    val title: String,
    val displayTitle: String = title,
    val namespaceId: Int = 0,
    val categories: List<String> = emptyList(),
    val hiddenCategories: List<String> = emptyList(),
    val smwPropertyKeys: Set<String> = emptySet(),
    val smwProperties: Map<String, List<String>> = emptyMap(),
    val description: String = "",
    val isAudioFile: Boolean = false,
    val hasLyricsDoc: Boolean = false,
    val hasDialogueDoc: Boolean = false,
    val hasOmakeDoc: Boolean = false,
    val isSiteDiscussionBoard: Boolean = false,
    val isFlowDiscussion: Boolean = false,
    val isTalkPage: Boolean = false,
    val hasDisambiguationBlock: Boolean = false
)

/**
 * Single source of truth for THBWiki article & summary classification.
 *
 * Layered decision pipeline (zero Compose/Android dependencies):
 * 1. Namespace & structural hard routing (NS 6/14/506/508/512/2/4/12/Talk/Topic/Disambig)
 * 2. Exact SMW primary-key matching ("is-a" keys only; foreign keys like `发售展会名称` ignored)
 * 3. Exact normalized category matching (after stripping hidden/maintenance/relation tags)
 * 4. Guarded suffix/pattern category & subpage matching
 * 5. Conservative head-phrase description fallback (for sparse summaries without SMW)
 * 6. Safe `GENERAL_ARTICLE` fallback (never guesses strong semantic labels on weak signals)
 */
object WikiArticleClassifier {

    // Exact SMW primary-key sets (never substring-match across joined keys!)
    private val SMW_CIRCLE_KEYS = setOf(
        "社团名称", "社团名", "社团作品类别", "社团成立年份", "社团状态", "社团地区"
    )
    private val SMW_EVENT_KEYS = setOf(
        "活动名称", "活动译名", "展会名称", "展会名称模板", "展会LOGO", "展会总届数", "展会城市", "展会地区"
    )
    private val SMW_OFFICIAL_GAME_KEYS = setOf(
        "官方游戏正式版编号", "官方游戏体验版编号", "官方游戏编号"
    )
    private val SMW_CHARACTER_KEYS = setOf(
        "角色中文名", "角色日文名", "角色英文名", "角色初登场作品", "角色初登场", "角色登场作品数"
    )
    private val SMW_OFFICIAL_ALBUM_KEYS = setOf(
        "官方音乐编号"
    )
    private val SMW_DOUJIN_ALBUM_KEYS = setOf(
        "专辑名称", "专辑类型", "专辑音轨数", "专辑碟数", "专辑总时长", "专辑特定选材"
    )
    private val SMW_MUSIC_TRACK_KEYS = setOf(
        "原曲名称", "原曲译名", "原曲首发作品", "原曲首发日期", "曲目名称", "曲目原曲"
    )
    private val SMW_DOUJIN_PUB_KEYS = setOf(
        "同人志名称", "同人志类型"
    )

    // Exact visible category sets (verified against THBWiki live API)
    private val CAT_CIRCLE = setOf(
        "同人社团", "音乐社团", "游戏社团", "漫画社团", "官方社团",
        "社团", "视频社团", "软件社团", "周边社团", "综合社团",
        "画集社团", "小说社团", "作品信息不明的同人社团",
        "日本社团", "中国社团", "韩国社团", "欧美社团", "台湾社团", "英国社团"
    )
    private val CAT_EVENT = setOf(
        "活动", "展会类活动", "同人性质活动", "线下活动", "线上活动",
        "LIVE类活动", "拼盘LIVE类活动", "东方Only活动", "全类型活动",
        "持续举办的活动", "偶尔举办的活动", "附属LIVE",
        "日本活动", "中国活动", "地区Only活动", "混合类型活动",
        "有编号外活动的活动", "包含自定义首句地点说明的活动",
        "展会", "同人展会", "东方同人展会", "官方活动", "同人活动",
        "LIVE", "演唱会", "音乐会"
    )
    private val CAT_OFFICIAL_GAME = setOf(
        "官方游戏", "官方弹幕游戏", "官方格斗游戏"
    )
    private val CAT_DOUJIN_GAME = setOf(
        "同人游戏", "二次创作游戏", "授权商业二次创作游戏"
    )
    private val CAT_GAME_GENRE_HINTS = setOf(
        "弹幕射击游戏", "弹幕格斗游戏", "格斗游戏",
        "对战纵版卷轴弹幕射击游戏", "固定版面动作类游戏", "横版2D动作类游戏"
    )
    private val OFFICIAL_GAME_CIRCLE_HINTS = setOf(
        "上海爱丽丝幻乐团", "ZUNSoft", "黄昏边境"
    )
    private val CAT_CHARACTER = setOf(
        "官方角色", "登场人物", "旧作角色", "新作角色", "出版物角色", "角色", "同人角色"
    )
    private val CAT_REAL_PERSON = setOf(
        "相关人物", "现实人物"
    )
    private val CAT_OFFICIAL_ALBUM = setOf(
        "官方音乐CD", "ZUN's Music Collection", "幺乐团的历史"
    )
    private val CAT_DOUJIN_ALBUM = setOf(
        "同人专辑", "同人音乐CD", "音乐专辑", "专辑"
    )
    private val CAT_OFFICIAL_PUBLICATION = setOf(
        "官方出版物", "官方书籍", "官方漫画", "官方小说",
        "官方设定集", "官方画集", "官方杂志", "官方企划", "官方Fanbook"
    )
    private val CAT_DOUJIN_PUBLICATION = setOf(
        "同人志", "漫画同人志", "小说同人志", "乐谱同人志",
        "画集同人志", "设定同人志", "同人漫画", "同人小说", "同人书籍"
    )
    private val CAT_MUSIC_TRACK = setOf(
        "原曲", "ZUN作原曲", "官方音乐", "官方原曲",
        "曲目", "同人曲目", "Music Room", "有官方MIDI曲目", "无官方MIDI曲目"
    )
    private val CAT_SPELL_CARD = setOf(
        "符卡", "官方符卡"
    )
    private val CAT_LOCATION = setOf(
        "官方地点场景", "地点", "场景", "幻想乡地点", "场所"
    )
    private val CAT_LORE_SETTING = setOf(
        "种族", "基本词条", "概念", "世界观", "道具", "官方道具", "术语", "设定", "能力"
    )

    private val HIDDEN_OR_MAINTENANCE_CATS = setOf(
        "引用了翻译表的页面",
        "使用了翻译表的页面",
        "使用Tabber解析器标签的页面",
        "含有受损文件链接的页面",
        "待完成页面",
        "具有时效性的词条",
        "头部与内容不符的页面",
        "基本完成的同人软件词条",
        "包含人工智能辅助创作内容的同人作品"
    )

    private val SITE_DOC_NAMESPACES = setOf(4, 8, 10, 12, 102, 108, 274, 828)
    private val USER_NAMESPACES = setOf(2, 200, 202)

    private val DESC_OFFICIAL_SERIES_REGEX = Regex("""^系列第\s*\d+(?:\.\d+)?\s*作""")

    fun classify(input: ArticleClassificationInput): ArticleClassificationResult {
        val rawTitle = input.title.trim()
        val lowerTitle = rawTitle.lowercase()

        // ── Layer 0: Namespace & Structural Hard Routing ──────────────────────
        if (input.namespaceId == 14 ||
            rawTitle.startsWith("分类:") ||
            rawTitle.startsWith("分類:") ||
            lowerTitle.startsWith("category:")
        ) {
            return res(WikiEntityCategory.CATEGORY_INDEX, ClassificationSource.NAMESPACE, "ns=14")
        }

        if (input.namespaceId == 6 ||
            rawTitle.startsWith("文件:") ||
            rawTitle.startsWith("檔案:") ||
            rawTitle.startsWith("图像:") ||
            rawTitle.startsWith("圖像:") ||
            lowerTitle.startsWith("file:") ||
            lowerTitle.startsWith("image:")
        ) {
            val audio = input.isAudioFile || hasAudioExtension(rawTitle)
            return if (audio) {
                res(WikiEntityCategory.AUDIO_FILE, ClassificationSource.NAMESPACE, "ns=6(audio)")
            } else {
                res(WikiEntityCategory.MEDIA_FILE, ClassificationSource.NAMESPACE, "ns=6(media)")
            }
        }

        if (input.namespaceId == 512 ||
            input.hasLyricsDoc ||
            rawTitle.startsWith("歌词:") ||
            rawTitle.startsWith("歌詞:")
        ) {
            return res(WikiEntityCategory.LYRICS, ClassificationSource.NAMESPACE, "ns=512")
        }

        if (input.namespaceId == 508 ||
            input.hasDialogueDoc ||
            rawTitle.startsWith("游戏对话:") ||
            rawTitle.startsWith("遊戲對話:")
        ) {
            return res(WikiEntityCategory.GAME_DIALOGUE, ClassificationSource.NAMESPACE, "ns=508")
        }

        if (input.namespaceId == 506 ||
            input.hasOmakeDoc ||
            rawTitle.startsWith("附带文档:") ||
            rawTitle.startsWith("附帶文檔:")
        ) {
            return res(WikiEntityCategory.OMAKE_DOC, ClassificationSource.NAMESPACE, "ns=506")
        }

        if (input.isSiteDiscussionBoard) {
            return res(WikiEntityCategory.SITE_COMMUNITY, ClassificationSource.STRUCTURAL_FLAG, "siteDiscussionBoard")
        }

        if (input.namespaceId == 2600 ||
            input.isFlowDiscussion ||
            lowerTitle.startsWith("topic:") ||
            rawTitle.startsWith("话题:") ||
            rawTitle.startsWith("話題:")
        ) {
            return res(WikiEntityCategory.FLOW_DISCUSSION, ClassificationSource.NAMESPACE, "flow/topic")
        }

        if (input.isTalkPage ||
            (input.namespaceId > 0 && input.namespaceId % 2 == 1) ||
            hasTalkPrefix(rawTitle)
        ) {
            return res(WikiEntityCategory.TALK_PAGE, ClassificationSource.NAMESPACE, "talk")
        }

        if (input.namespaceId in USER_NAMESPACES || hasUserPrefix(rawTitle)) {
            return res(WikiEntityCategory.USER_PAGE, ClassificationSource.NAMESPACE, "user")
        }

        if (input.namespaceId in SITE_DOC_NAMESPACES || hasSiteDocPrefix(rawTitle)) {
            return res(WikiEntityCategory.SITE_DOC_HELP, ClassificationSource.NAMESPACE, "siteDoc/help")
        }

        val cleanCats = normalizeCategories(input.categories, input.hiddenCategories)
        if (input.hasDisambiguationBlock || cleanCats.any { it == "消歧义" || it == "消歧义页" || it == "消歧义页面" }) {
            return res(WikiEntityCategory.DISAMBIGUATION, ClassificationSource.STRUCTURAL_FLAG, "disambiguation")
        }

        // ── Layer 1: Exact SMW Entity Primary Keys ("is-a" only) ──────────────
        val smwKeys = buildSet {
            input.smwPropertyKeys.forEach { k ->
                val norm = k.trim().replace('_', ' ')
                if (norm.isNotEmpty()) add(norm)
            }
            input.smwProperties.keys.forEach { k ->
                val norm = k.trim().replace('_', ' ')
                if (norm.isNotEmpty()) add(norm)
            }
        }

        if (smwKeys.isNotEmpty()) {
            firstHit(smwKeys, SMW_CIRCLE_KEYS)?.let {
                return res(WikiEntityCategory.CIRCLE, ClassificationSource.SMW_PRIMARY_KEY, it)
            }
            firstHit(smwKeys, SMW_EVENT_KEYS)?.let {
                return res(WikiEntityCategory.EVENT, ClassificationSource.SMW_PRIMARY_KEY, it)
            }
            firstHit(smwKeys, SMW_OFFICIAL_GAME_KEYS)?.let {
                return res(WikiEntityCategory.OFFICIAL_GAME, ClassificationSource.SMW_PRIMARY_KEY, it)
            }
            firstHit(smwKeys, SMW_CHARACTER_KEYS)?.let {
                return res(WikiEntityCategory.CHARACTER, ClassificationSource.SMW_PRIMARY_KEY, it)
            }
            firstHit(smwKeys, SMW_OFFICIAL_ALBUM_KEYS)?.let {
                return res(WikiEntityCategory.OFFICIAL_ALBUM, ClassificationSource.SMW_PRIMARY_KEY, it)
            }
            firstHit(smwKeys, SMW_DOUJIN_ALBUM_KEYS)?.let {
                val category = if (
                    "官方音乐CD" in cleanCats ||
                    "ZUN's Music Collection" in cleanCats ||
                    "幺乐团的历史" in cleanCats
                ) {
                    WikiEntityCategory.OFFICIAL_ALBUM
                } else {
                    WikiEntityCategory.DOUJIN_ALBUM
                }
                return res(category, ClassificationSource.SMW_PRIMARY_KEY, it)
            }
            firstHit(smwKeys, SMW_MUSIC_TRACK_KEYS)?.let {
                return res(WikiEntityCategory.MUSIC_TRACK, ClassificationSource.SMW_PRIMARY_KEY, it)
            }
            firstHit(smwKeys, SMW_DOUJIN_PUB_KEYS)?.let {
                return res(WikiEntityCategory.DOUJIN_PUBLICATION, ClassificationSource.SMW_PRIMARY_KEY, it)
            }
            // Game work without `官方游戏*编号` (e.g. PC-98 `东方灵异传` or doujin games `东方夜雀食堂`)
            if ("游戏类型" in smwKeys) {
                val isOfficial = "官方游戏" in cleanCats ||
                    "旧作" in cleanCats ||
                    cleanCats.any { it in OFFICIAL_GAME_CIRCLE_HINTS }
                val cat = if (isOfficial && "同人游戏" !in cleanCats) {
                    WikiEntityCategory.OFFICIAL_GAME
                } else {
                    WikiEntityCategory.DOUJIN_GAME
                }
                return res(cat, ClassificationSource.SMW_PRIMARY_KEY, "游戏类型")
            }
            if ("软件名称" in smwKeys || "软件类型" in smwKeys) {
                val softwareTypes = input.smwProperties["软件类型"].orEmpty()
                val looksLikeGame = "同人游戏" in cleanCats ||
                    softwareTypes.any { it.contains("游戏") }
                if (looksLikeGame) {
                    return res(WikiEntityCategory.DOUJIN_GAME, ClassificationSource.SMW_PRIMARY_KEY, "软件类型/名称")
                }
            }
        }

        // ── Layer 2: Exact Visible Category Matching (contaminated tags filtered) ─
        val semanticCats = cleanCats.filterNot(::isContaminationOrRelationCategory)

        firstHit(semanticCats, CAT_CIRCLE)?.let {
            return res(WikiEntityCategory.CIRCLE, ClassificationSource.EXACT_CATEGORY, it)
        }
        firstHit(semanticCats, CAT_EVENT)?.let {
            return res(WikiEntityCategory.EVENT, ClassificationSource.EXACT_CATEGORY, it)
        }
        firstHit(semanticCats, CAT_OFFICIAL_GAME)?.let {
            return res(WikiEntityCategory.OFFICIAL_GAME, ClassificationSource.EXACT_CATEGORY, it)
        }
        firstHit(semanticCats, CAT_DOUJIN_GAME)?.let {
            return res(WikiEntityCategory.DOUJIN_GAME, ClassificationSource.EXACT_CATEGORY, it)
        }
        firstHit(semanticCats, CAT_CHARACTER)?.let {
            return res(WikiEntityCategory.CHARACTER, ClassificationSource.EXACT_CATEGORY, it)
        }
        firstHit(semanticCats, CAT_REAL_PERSON)?.let {
            return res(WikiEntityCategory.REAL_PERSON, ClassificationSource.EXACT_CATEGORY, it)
        }
        firstHit(semanticCats, CAT_OFFICIAL_ALBUM)?.let {
            return res(WikiEntityCategory.OFFICIAL_ALBUM, ClassificationSource.EXACT_CATEGORY, it)
        }
        firstHit(semanticCats, CAT_DOUJIN_ALBUM)?.let {
            return res(WikiEntityCategory.DOUJIN_ALBUM, ClassificationSource.EXACT_CATEGORY, it)
        }
        firstHit(semanticCats, CAT_OFFICIAL_PUBLICATION)?.let {
            return res(WikiEntityCategory.OFFICIAL_PUBLICATION, ClassificationSource.EXACT_CATEGORY, it)
        }
        firstHit(semanticCats, CAT_DOUJIN_PUBLICATION)?.let {
            return res(WikiEntityCategory.DOUJIN_PUBLICATION, ClassificationSource.EXACT_CATEGORY, it)
        }
        firstHit(semanticCats, CAT_MUSIC_TRACK)?.let {
            return res(WikiEntityCategory.MUSIC_TRACK, ClassificationSource.EXACT_CATEGORY, it)
        }
        firstHit(semanticCats, CAT_SPELL_CARD)?.let {
            return res(WikiEntityCategory.SPELL_CARD, ClassificationSource.EXACT_CATEGORY, it)
        }
        firstHit(semanticCats, CAT_LOCATION)?.let {
            return res(WikiEntityCategory.LOCATION, ClassificationSource.EXACT_CATEGORY, it)
        }
        firstHit(semanticCats, CAT_LORE_SETTING)?.let {
            return res(WikiEntityCategory.LORE_SETTING, ClassificationSource.EXACT_CATEGORY, it)
        }
        firstHit(semanticCats, CAT_GAME_GENRE_HINTS)?.let { hit ->
            val cat = if (cleanCats.any { it in OFFICIAL_GAME_CIRCLE_HINTS } || "旧作" in cleanCats) {
                WikiEntityCategory.OFFICIAL_GAME
            } else {
                WikiEntityCategory.DOUJIN_GAME
            }
            return res(cat, ClassificationSource.EXACT_CATEGORY, hit)
        }

        // ── Layer 3: Guarded Category Suffixes & Explicit Subpage Patterns ────
        semanticCats.firstOrNull { it.endsWith("社团") }?.let {
            return res(WikiEntityCategory.CIRCLE, ClassificationSource.PATTERN_CATEGORY, it)
        }
        semanticCats.firstOrNull { it.endsWith("活动") || it.endsWith("展会") }?.let {
            return res(WikiEntityCategory.EVENT, ClassificationSource.PATTERN_CATEGORY, it)
        }
        semanticCats.firstOrNull { it.endsWith("角色") }?.let {
            return res(WikiEntityCategory.CHARACTER, ClassificationSource.PATTERN_CATEGORY, it)
        }
        semanticCats.firstOrNull { it.endsWith("专辑") || it.endsWith("音乐CD") }?.let {
            val cat = if (it.startsWith("官方")) WikiEntityCategory.OFFICIAL_ALBUM else WikiEntityCategory.DOUJIN_ALBUM
            return res(cat, ClassificationSource.PATTERN_CATEGORY, it)
        }
        semanticCats.firstOrNull { it.endsWith("出版物") }?.let {
            return res(WikiEntityCategory.OFFICIAL_PUBLICATION, ClassificationSource.PATTERN_CATEGORY, it)
        }
        semanticCats.firstOrNull { it.endsWith("同人志") }?.let {
            return res(WikiEntityCategory.DOUJIN_PUBLICATION, ClassificationSource.PATTERN_CATEGORY, it)
        }
        semanticCats.firstOrNull { it.endsWith("游戏") || it == "同人软件" }?.let {
            val cat = if (it.startsWith("官方")) WikiEntityCategory.OFFICIAL_GAME else WikiEntityCategory.DOUJIN_GAME
            return res(cat, ClassificationSource.PATTERN_CATEGORY, it)
        }

        if (lowerTitle.endsWith("/music") || rawTitle.endsWith("/音乐")) {
            return res(WikiEntityCategory.MUSIC_TRACK, ClassificationSource.TITLE_SUBPAGE, "/Music")
        }

        // ── Layer 4: Conservative Description Lead-Phrase Fallback ────────────
        val desc = input.description.trim()
        if (desc.isNotEmpty()) {
            classifyByDescription(desc)?.let { return it }
        }

        // ── Layer 5: Safe Conservative Fallback ───────────────────────────────
        return res(WikiEntityCategory.GENERAL_ARTICLE, ClassificationSource.FALLBACK, "default")
    }

    private fun classifyByDescription(desc: String): ArticleClassificationResult? {
        // Guard against sentence pollution ("主要制作 同人音乐，同人游戏 的日本同人社团",
        // "于 博丽神社例大祭10 发布的单曲同人专辑", "于 ... 发布的漫画同人志 ... 登场人物有 ...").
        return when {
            desc.contains("同人社团") || desc.contains("音乐社团") || desc.contains("游戏社团") ->
                res(WikiEntityCategory.CIRCLE, ClassificationSource.DESCRIPTION_LEAD, "desc:社团")

            desc.contains("同人展会活动") || desc.contains("东方同人展会") ||
                desc.contains("LIVE活动") || desc.contains("展会活动") ->
                res(WikiEntityCategory.EVENT, ClassificationSource.DESCRIPTION_LEAD, "desc:展会活动")

            DESC_OFFICIAL_SERIES_REGEX.containsMatchIn(desc) || desc.contains("官方游戏") ->
                res(WikiEntityCategory.OFFICIAL_GAME, ClassificationSource.DESCRIPTION_LEAD, "desc:官方游戏")

            desc.contains("发布的") && desc.contains("同人专辑") ->
                res(WikiEntityCategory.DOUJIN_ALBUM, ClassificationSource.DESCRIPTION_LEAD, "desc:同人专辑")

            desc.contains("发布的") && desc.contains("同人志") ->
                res(WikiEntityCategory.DOUJIN_PUBLICATION, ClassificationSource.DESCRIPTION_LEAD, "desc:同人志")

            desc.contains("发布的") && desc.contains("同人游戏") ->
                res(WikiEntityCategory.DOUJIN_GAME, ClassificationSource.DESCRIPTION_LEAD, "desc:同人游戏")

            desc == "官方专辑" || desc.startsWith("官方专辑") || desc.contains("官方音乐CD") ->
                res(WikiEntityCategory.OFFICIAL_ALBUM, ClassificationSource.DESCRIPTION_LEAD, "desc:官方专辑")

            desc.contains("同人专辑") || desc.contains("音乐专辑") ->
                res(WikiEntityCategory.DOUJIN_ALBUM, ClassificationSource.DESCRIPTION_LEAD, "desc:专辑")

            desc.contains("同人游戏") ->
                res(WikiEntityCategory.DOUJIN_GAME, ClassificationSource.DESCRIPTION_LEAD, "desc:同人游戏")

            desc.contains("官方曲目") || desc.contains("官方原曲") || desc.startsWith("Music Room") ->
                res(WikiEntityCategory.MUSIC_TRACK, ClassificationSource.DESCRIPTION_LEAD, "desc:曲目")

            desc.contains("官方设定集") || desc.contains("官方漫画") || desc.contains("官方小说") ||
                desc.contains("官方出版物") || desc.contains("官方Fanbook") ||
                desc.contains("官方系列企划") || desc.contains("官方文学") ->
                res(WikiEntityCategory.OFFICIAL_PUBLICATION, ClassificationSource.DESCRIPTION_LEAD, "desc:官方出版物")

            desc.startsWith("新作角色") || desc.startsWith("旧作角色") ||
                desc.startsWith("新作官方角色") || desc.startsWith("旧作官方角色") ||
                desc == "官方角色" ->
                res(WikiEntityCategory.CHARACTER, ClassificationSource.DESCRIPTION_LEAD, "desc:角色")

            desc == "官方符卡" || desc.startsWith("官方符卡") ->
                res(WikiEntityCategory.SPELL_CARD, ClassificationSource.DESCRIPTION_LEAD, "desc:官方符卡")

            desc == "官方场景" || desc.startsWith("官方场景") ->
                res(WikiEntityCategory.LOCATION, ClassificationSource.DESCRIPTION_LEAD, "desc:官方场景")

            desc == "官方作品中的种族" ->
                res(WikiEntityCategory.LORE_SETTING, ClassificationSource.DESCRIPTION_LEAD, "desc:种族")

            else -> null
        }
    }

    private fun normalizeCategories(
        visible: List<String>,
        hidden: List<String>
    ): Set<String> {
        val hiddenSet = hidden.map(::stripCatPrefix).filter { it.isNotEmpty() }.toSet()
        return visible
            .map(::stripCatPrefix)
            .filter { cat ->
                cat.isNotEmpty() &&
                    cat !in hiddenSet &&
                    cat !in HIDDEN_OR_MAINTENANCE_CATS &&
                    !cat.startsWith("使用") &&
                    !cat.startsWith("引用了") &&
                    !cat.endsWith("的页面")
            }
            .toSet()
    }

    private fun stripCatPrefix(raw: String): String =
        raw.trim()
            .removePrefix("分类:")
            .removePrefix("分類:")
            .removePrefix("Category:")
            .removePrefix("category:")
            .replace('_', ' ')
            .trim()

    /**
     * Filters out relational / attribute / maintenance categories that cause cross-entity
     * contamination (e.g., `有首发展会的同人作品`, `纯东方的同人曲目`, `活动曲目列表`,
     * `在Steam上发售的同人作品`, `有封面角色的同人作品`).
     */
    private fun isContaminationOrRelationCategory(cat: String): Boolean {
        if (cat.endsWith("的同人作品") || cat == "一般向同人作品" || cat == "同人作品") return true
        if (cat == "纯东方的同人曲目") return true
        if (cat.endsWith("曲目列表") || cat.endsWith("列表") || cat.endsWith("导航")) return true
        if (cat.endsWith("发售") || cat.endsWith("首发") || cat.endsWith("相关") ||
            cat.endsWith("登场") || cat.endsWith("出场")
        ) {
            return true
        }
        // e.g. "Comic Market 102作品", "例大祭作品" (keep only "官方作品" if ever needed)
        if (cat.endsWith("作品") && cat != "官方作品") return true
        return false
    }

    private fun firstHit(candidates: Collection<String>, reference: Set<String>): String? =
        candidates.firstOrNull { it in reference }

    private fun res(
        category: WikiEntityCategory,
        source: ClassificationSource,
        signal: String
    ) = ArticleClassificationResult(category = category, source = source, matchedSignal = signal)

    private fun hasAudioExtension(text: String): Boolean {
        val lower = text.substringBefore('?').trim().lowercase()
        return lower.endsWith(".mp3") ||
            lower.endsWith(".ogg") ||
            lower.endsWith(".wav") ||
            lower.endsWith(".m4a") ||
            lower.endsWith(".flac") ||
            lower.endsWith(".aac") ||
            lower.endsWith(".opus") ||
            lower.endsWith(".mid") ||
            lower.endsWith(".midi")
    }

    private fun hasTalkPrefix(title: String): Boolean {
        val colonIdx = title.indexOf(':')
        if (colonIdx <= 0) return false
        val prefix = title.substring(0, colonIdx).trim().lowercase().replace('_', ' ')
        return prefix == "talk" ||
            prefix == "讨论" ||
            prefix == "討論" ||
            prefix.endsWith(" talk") ||
            prefix.endsWith("讨论") ||
            prefix.endsWith("討論")
    }

    private fun hasUserPrefix(title: String): Boolean {
        val colonIdx = title.indexOf(':')
        if (colonIdx <= 0) return false
        val prefix = title.substring(0, colonIdx).trim().lowercase().replace('_', ' ')
        return prefix in setOf("用户", "用戶", "使用者", "user", "用户wiki", "userwiki", "用户资料", "user profile")
    }

    private fun hasSiteDocPrefix(title: String): Boolean {
        val colonIdx = title.indexOf(':')
        if (colonIdx <= 0) return false
        val prefix = title.substring(0, colonIdx).trim().lowercase().replace('_', ' ')
        return prefix in setOf(
            "thbwiki", "project", "东方维基",
            "帮助", "幫助", "使用說明", "help",
            "模板", "样板", "樣板", "template",
            "属性", "屬性", "property",
            "概念", "concept",
            "模块", "模組", "module",
            "mediawiki", "widget"
        )
    }
}
