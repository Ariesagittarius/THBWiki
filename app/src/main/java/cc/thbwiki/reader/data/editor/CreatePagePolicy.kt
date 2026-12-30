package cc.thbwiki.reader.data.editor

import androidx.compose.runtime.Immutable
import cc.thbwiki.reader.data.auth.AuthUserSession
import cc.thbwiki.reader.data.model.WikiNamespaceMapper
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

enum class CreatePageTitleError(val message: String) {
    EMPTY("请输入要创建的页面标题"),
    EMPTY_AFTER_NAMESPACE("命名空间前缀后缺少页面名称"),
    ILLEGAL_CHAR("标题不能包含 MediaWiki 禁止字符（# < > [ ] | { }）"),
    CONTROL_CHAR("标题不能包含控制字符或换行"),
    RELATIVE_PATH_SEGMENT("标题不能包含相对路径片段（. 或 ..）"),
    SIGNATURE_TILDE("标题不能包含连续三个波浪号（~~~）"),
    TOO_LONG("页面标题超出 MediaWiki 长度上限（最多 255 字节）"),
    UNCREATABLE_NAMESPACE("该命名空间属于系统或话题空间，不支持直接创建普通页面")
}

@Immutable
data class CreatePageTitleValidation(
    val isValid: Boolean,
    val canonicalTitle: String = "",
    val namespaceId: Int = 0,
    val namespaceLabel: String = "词条",
    val pageNameWithoutNamespace: String = "",
    val error: CreatePageTitleError? = null
) {
    val errorMessage: String?
        get() = error?.message
}

@Immutable
data class CreatePageNamespaceOption(
    val id: Int,
    val label: String,
    val canonicalPrefix: String,
    val hint: String
)

@Immutable
data class CreatePageSkeleton(
    val id: String,
    val label: String,
    val description: String,
    val wikitext: String,
    val defaultSummary: String = "创建页面"
)

enum class CreatePageEligibilityStatus {
    CAN_CREATE,
    ALREADY_EXISTS,
    NOT_LOGGED_IN,
    USER_BLOCKED,
    MISSING_PERMISSION,
    CREATE_PROTECTED,
    TITLE_BLACKLISTED,
    INVALID_TITLE
}

@Immutable
data class CreatePagePreflightResult(
    val canonicalTitle: String,
    val namespaceId: Int,
    val namespaceLabel: String,
    val status: CreatePageEligibilityStatus,
    val headline: String,
    val detail: String,
    val isLoggedIn: Boolean = false,
    val username: String? = null,
    val createProtectionLevel: String? = null,
    val createProtectionExpiry: String? = null,
    val missingRights: List<String> = emptyList(),
    val isWebOnlySubmit: Boolean = false,
    val webEditUrl: String = "",
    val isFlowDefaultTalk: Boolean = false
) {
    val canLaunchEditor: Boolean
        get() = status == CreatePageEligibilityStatus.CAN_CREATE
}

/**
 * Pure, JVM-testable MediaWiki page-creation policy for THBWiki (`thwiki.cc`):
 * - Validates illegal characters, control characters, relative path segments, tilde signatures,
 *   UTF-8 byte length (<= 255), and canonical THBWiki namespaces.
 * - Provides lightweight namespace-matched starter skeletons (Article, Template, Lua Module,
 *   Lyrics, User/Sandbox, Category, Dialogue, Omake, Talk, plus blank).
 * - Builds and evaluates `action=query&prop=info&inprop=protection&meta=userinfo&uiprop=groups|rights|blockinfo`
 *   preflight checks against login state, blocks, `edit`/`createpage`/`createtalk` rights,
 *   creation protection (`create=sysop`, etc.), and title blacklist results.
 */
object CreatePagePolicy {

    const val DEFAULT_CREATE_SUMMARY: String = "创建页面"
    const val MAX_TITLE_UTF8_BYTES: Int = 255

    private val ILLEGAL_TITLE_CHARS: Set<Char> = setOf('#', '<', '>', '[', ']', '|', '{', '}')

    private data class KnownPrefixSpec(
        val namespaceId: Int,
        val canonicalPrefix: String,
        val creatable: Boolean
    )

    private val KNOWN_NAMESPACE_PREFIXES: Map<String, KnownPrefixSpec> = mapOf(
        // Non-creatable system / virtual / Flow topic namespaces
        "特殊" to KnownPrefixSpec(-1, "特殊", false),
        "special" to KnownPrefixSpec(-1, "特殊", false),
        "媒体" to KnownPrefixSpec(-2, "媒体", false),
        "media" to KnownPrefixSpec(-2, "媒体", false),
        "topic" to KnownPrefixSpec(2600, "Topic", false),
        "话题" to KnownPrefixSpec(2600, "Topic", false),
        "話題" to KnownPrefixSpec(2600, "Topic", false),
        // Standard & THBWiki creatable namespaces
        "讨论" to KnownPrefixSpec(1, "讨论", true),
        "討論" to KnownPrefixSpec(1, "讨论", true),
        "talk" to KnownPrefixSpec(1, "讨论", true),
        "用户" to KnownPrefixSpec(2, "用户", true),
        "用戶" to KnownPrefixSpec(2, "用户", true),
        "使用者" to KnownPrefixSpec(2, "用户", true),
        "user" to KnownPrefixSpec(2, "用户", true),
        "用户讨论" to KnownPrefixSpec(3, "用户讨论", true),
        "用戶討論" to KnownPrefixSpec(3, "用户讨论", true),
        "使用者討論" to KnownPrefixSpec(3, "用户讨论", true),
        "user talk" to KnownPrefixSpec(3, "用户讨论", true),
        "thbwiki" to KnownPrefixSpec(4, "THBWiki", true),
        "project" to KnownPrefixSpec(4, "THBWiki", true),
        "东方维基" to KnownPrefixSpec(4, "THBWiki", true),
        "thbwiki讨论" to KnownPrefixSpec(5, "THBWiki讨论", true),
        "thbwiki討論" to KnownPrefixSpec(5, "THBWiki讨论", true),
        "project talk" to KnownPrefixSpec(5, "THBWiki讨论", true),
        "thbwiki talk" to KnownPrefixSpec(5, "THBWiki讨论", true),
        "文件" to KnownPrefixSpec(6, "文件", true),
        "檔案" to KnownPrefixSpec(6, "文件", true),
        "图像" to KnownPrefixSpec(6, "文件", true),
        "圖像" to KnownPrefixSpec(6, "文件", true),
        "file" to KnownPrefixSpec(6, "文件", true),
        "image" to KnownPrefixSpec(6, "文件", true),
        "文件讨论" to KnownPrefixSpec(7, "文件讨论", true),
        "文件討論" to KnownPrefixSpec(7, "文件讨论", true),
        "檔案討論" to KnownPrefixSpec(7, "文件讨论", true),
        "图像讨论" to KnownPrefixSpec(7, "文件讨论", true),
        "file talk" to KnownPrefixSpec(7, "文件讨论", true),
        "image talk" to KnownPrefixSpec(7, "文件讨论", true),
        "mediawiki" to KnownPrefixSpec(8, "MediaWiki", true),
        "mediawiki讨论" to KnownPrefixSpec(9, "MediaWiki讨论", true),
        "mediawiki討論" to KnownPrefixSpec(9, "MediaWiki讨论", true),
        "mediawiki talk" to KnownPrefixSpec(9, "MediaWiki讨论", true),
        "模板" to KnownPrefixSpec(10, "模板", true),
        "样板" to KnownPrefixSpec(10, "模板", true),
        "樣板" to KnownPrefixSpec(10, "模板", true),
        "template" to KnownPrefixSpec(10, "模板", true),
        "模板讨论" to KnownPrefixSpec(11, "模板讨论", true),
        "模板討論" to KnownPrefixSpec(11, "模板讨论", true),
        "样板讨论" to KnownPrefixSpec(11, "模板讨论", true),
        "template talk" to KnownPrefixSpec(11, "模板讨论", true),
        "帮助" to KnownPrefixSpec(12, "帮助", true),
        "幫助" to KnownPrefixSpec(12, "帮助", true),
        "使用說明" to KnownPrefixSpec(12, "帮助", true),
        "help" to KnownPrefixSpec(12, "帮助", true),
        "帮助讨论" to KnownPrefixSpec(13, "帮助讨论", true),
        "幫助討論" to KnownPrefixSpec(13, "帮助讨论", true),
        "help talk" to KnownPrefixSpec(13, "帮助讨论", true),
        "分类" to KnownPrefixSpec(14, "分类", true),
        "分類" to KnownPrefixSpec(14, "分类", true),
        "category" to KnownPrefixSpec(14, "分类", true),
        "分类讨论" to KnownPrefixSpec(15, "分类讨论", true),
        "分類討論" to KnownPrefixSpec(15, "分类讨论", true),
        "category talk" to KnownPrefixSpec(15, "分类讨论", true),
        "属性" to KnownPrefixSpec(102, "属性", true),
        "屬性" to KnownPrefixSpec(102, "属性", true),
        "property" to KnownPrefixSpec(102, "属性", true),
        "属性讨论" to KnownPrefixSpec(103, "属性讨论", true),
        "屬性討論" to KnownPrefixSpec(103, "属性讨论", true),
        "property talk" to KnownPrefixSpec(103, "属性讨论", true),
        "概念" to KnownPrefixSpec(108, "概念", true),
        "concept" to KnownPrefixSpec(108, "概念", true),
        "概念讨论" to KnownPrefixSpec(109, "概念讨论", true),
        "概念討論" to KnownPrefixSpec(109, "概念讨论", true),
        "concept talk" to KnownPrefixSpec(109, "概念讨论", true),
        "用户wiki" to KnownPrefixSpec(200, "用户Wiki", true),
        "userwiki" to KnownPrefixSpec(200, "用户Wiki", true),
        "用户wiki讨论" to KnownPrefixSpec(201, "用户Wiki讨论", true),
        "userwiki talk" to KnownPrefixSpec(201, "用户Wiki讨论", true),
        "用户资料" to KnownPrefixSpec(202, "用户资料", true),
        "user profile" to KnownPrefixSpec(202, "用户资料", true),
        "用户资料讨论" to KnownPrefixSpec(203, "用户资料讨论", true),
        "user profile talk" to KnownPrefixSpec(203, "用户资料讨论", true),
        "widget" to KnownPrefixSpec(274, "Widget", true),
        "widget talk" to KnownPrefixSpec(275, "Widget talk", true),
        "附带文档" to KnownPrefixSpec(506, "附带文档", true),
        "附帶文檔" to KnownPrefixSpec(506, "附带文档", true),
        "附带文档讨论" to KnownPrefixSpec(507, "附带文档讨论", true),
        "附帶文檔討論" to KnownPrefixSpec(507, "附带文档讨论", true),
        "游戏对话" to KnownPrefixSpec(508, "游戏对话", true),
        "遊戲對話" to KnownPrefixSpec(508, "游戏对话", true),
        "游戏对话讨论" to KnownPrefixSpec(509, "游戏对话讨论", true),
        "遊戲對話討論" to KnownPrefixSpec(509, "游戏对话讨论", true),
        "歌词" to KnownPrefixSpec(512, "歌词", true),
        "歌詞" to KnownPrefixSpec(512, "歌词", true),
        "歌词讨论" to KnownPrefixSpec(513, "歌词讨论", true),
        "歌詞討論" to KnownPrefixSpec(513, "歌词讨论", true),
        "模块" to KnownPrefixSpec(828, "模块", true),
        "模組" to KnownPrefixSpec(828, "模块", true),
        "module" to KnownPrefixSpec(828, "模块", true),
        "模块讨论" to KnownPrefixSpec(829, "模块讨论", true),
        "模組討論" to KnownPrefixSpec(829, "模块讨论", true),
        "module talk" to KnownPrefixSpec(829, "模块讨论", true)
    )

    private val CANONICAL_PREFIX_BY_ID: Map<Int, String> = buildMap {
        put(0, "")
        for (spec in KNOWN_NAMESPACE_PREFIXES.values) {
            putIfAbsent(spec.namespaceId, spec.canonicalPrefix)
        }
    }

    val NAMESPACE_OPTIONS: List<CreatePageNamespaceOption> = listOf(
        CreatePageNamespaceOption(0, "词条", "", "百科正文主空间"),
        CreatePageNamespaceOption(10, "模板", "模板", "可复用 Wikitext 模板"),
        CreatePageNamespaceOption(828, "模块", "模块", "Scribunto Lua 脚本模块"),
        CreatePageNamespaceOption(512, "歌词", "歌词", "同人/官方乐曲歌词专页"),
        CreatePageNamespaceOption(2, "用户", "用户", "用户页与个人沙盒"),
        CreatePageNamespaceOption(14, "分类", "分类", "分类导航与说明页"),
        CreatePageNamespaceOption(508, "游戏对话", "游戏对话", "官方游戏剧情对话"),
        CreatePageNamespaceOption(506, "附带文档", "附带文档", "官方作品附带文档"),
        CreatePageNamespaceOption(1, "讨论", "讨论", "主空间词条讨论页"),
        CreatePageNamespaceOption(4, "THBWiki", "THBWiki", "站点项目与协作页")
    )

    fun canonicalPrefixForId(namespaceId: Int): String = CANONICAL_PREFIX_BY_ID[namespaceId].orEmpty()

    /**
     * Validates and canonicalizes a user-supplied page title according to MediaWiki rules.
     *
     * If [rawInput] contains an explicit known namespace prefix (e.g. `Template:foo`, `模块:bar`,
     * `Special:Baz`), that prefix overrides [preferredNamespaceId] and is normalized to its
     * canonical THBWiki Chinese prefix. Otherwise [preferredNamespaceId] (if provided and > 0)
     * is applied cleanly without double-prefixing.
     */
    fun validateAndNormalizeTitle(
        rawInput: String,
        preferredNamespaceId: Int? = null
    ): CreatePageTitleValidation {
        if (rawInput.any { ch -> ch.code < 0x20 || ch.code == 0x7F || ch == '\uFFFD' }) {
            return CreatePageTitleValidation(isValid = false, error = CreatePageTitleError.CONTROL_CHAR)
        }

        val collapsed = rawInput
            .replace('_', ' ')
            .replace(Regex("[\\s\u00A0\u200B\uFEFF]+"), " ")
            .trim()
            .trimStart(':')
            .trim()

        if (collapsed.isEmpty()) {
            return CreatePageTitleValidation(isValid = false, error = CreatePageTitleError.EMPTY)
        }

        if (collapsed.any { it in ILLEGAL_TITLE_CHARS }) {
            return CreatePageTitleValidation(isValid = false, error = CreatePageTitleError.ILLEGAL_CHAR)
        }

        if (collapsed.contains("~~~")) {
            return CreatePageTitleValidation(isValid = false, error = CreatePageTitleError.SIGNATURE_TILDE)
        }

        var resolvedNsId = 0
        var resolvedPrefix = ""
        var titlePart = collapsed

        val colonIdx = collapsed.indexOf(':')
        if (colonIdx > 0) {
            val rawPrefixKey = collapsed.substring(0, colonIdx)
                .replace('_', ' ')
                .replace(Regex("\\s+"), " ")
                .trim()
                .lowercase()
            val matchedSpec = KNOWN_NAMESPACE_PREFIXES[rawPrefixKey]
            if (matchedSpec != null) {
                if (!matchedSpec.creatable) {
                    return CreatePageTitleValidation(
                        isValid = false,
                        namespaceId = matchedSpec.namespaceId,
                        namespaceLabel = WikiNamespaceMapper.labelForId(matchedSpec.namespaceId),
                        error = CreatePageTitleError.UNCREATABLE_NAMESPACE
                    )
                }
                resolvedNsId = matchedSpec.namespaceId
                resolvedPrefix = matchedSpec.canonicalPrefix
                titlePart = collapsed.substring(colonIdx + 1).trim()
                if (titlePart.isEmpty()) {
                    return CreatePageTitleValidation(
                        isValid = false,
                        namespaceId = resolvedNsId,
                        namespaceLabel = WikiNamespaceMapper.labelForId(resolvedNsId),
                        error = CreatePageTitleError.EMPTY_AFTER_NAMESPACE
                    )
                }
            }
        }

        if (resolvedNsId == 0 && preferredNamespaceId != null && preferredNamespaceId != 0) {
            if (preferredNamespaceId < 0 || preferredNamespaceId == 2600) {
                return CreatePageTitleValidation(
                    isValid = false,
                    namespaceId = preferredNamespaceId,
                    namespaceLabel = WikiNamespaceMapper.labelForId(preferredNamespaceId),
                    error = CreatePageTitleError.UNCREATABLE_NAMESPACE
                )
            }
            val prefPrefix = canonicalPrefixForId(preferredNamespaceId)
            if (prefPrefix.isNotEmpty()) {
                resolvedNsId = preferredNamespaceId
                resolvedPrefix = prefPrefix
            }
        }

        // MediaWiki rejects titles containing relative path segments (`.` or `..`)
        if (hasRelativePathSegment(titlePart)) {
            return CreatePageTitleValidation(
                isValid = false,
                namespaceId = resolvedNsId,
                namespaceLabel = WikiNamespaceMapper.labelForId(resolvedNsId),
                error = CreatePageTitleError.RELATIVE_PATH_SEGMENT
            )
        }

        // MediaWiki capitalizes the first ASCII letter of the title DB key (`$wgCapitalLinks = true`)
        val canonicalPageName = capitalizeFirstAsciiLetter(titlePart)

        if (canonicalPageName.toByteArray(Charsets.UTF_8).size > MAX_TITLE_UTF8_BYTES) {
            return CreatePageTitleValidation(
                isValid = false,
                namespaceId = resolvedNsId,
                namespaceLabel = WikiNamespaceMapper.labelForId(resolvedNsId),
                error = CreatePageTitleError.TOO_LONG
            )
        }

        val canonicalTitle = if (resolvedPrefix.isEmpty()) {
            canonicalPageName
        } else {
            "$resolvedPrefix:$canonicalPageName"
        }

        return CreatePageTitleValidation(
            isValid = true,
            canonicalTitle = canonicalTitle,
            namespaceId = resolvedNsId,
            namespaceLabel = WikiNamespaceMapper.labelForId(resolvedNsId),
            pageNameWithoutNamespace = canonicalPageName,
            error = null
        )
    }

    private fun hasRelativePathSegment(titlePart: String): Boolean {
        if (titlePart == "." || titlePart == "..") return true
        return titlePart.startsWith("./") ||
            titlePart.startsWith("../") ||
            titlePart.contains("/./") ||
            titlePart.contains("/../") ||
            titlePart.endsWith("/.") ||
            titlePart.endsWith("/..")
    }

    private fun capitalizeFirstAsciiLetter(text: String): String {
        if (text.isEmpty()) return text
        val first = text[0]
        return if (first in 'a'..'z') first.uppercaseChar() + text.substring(1) else text
    }

    /**
     * Returns lightweight, namespace-matched starter skeletons (always including a blank option).
     */
    fun skeletonsFor(
        namespaceId: Int,
        canonicalTitle: String = ""
    ): List<CreatePageSkeleton> {
        val shortName = WikiNamespaceMapper.stripNamespacePrefix(canonicalTitle).ifBlank { "页面标题" }
        val blank = CreatePageSkeleton(
            id = "blank",
            label = "空白页面",
            description = "不填充预置内容，直接从空源码开始撰写",
            wikitext = "",
            defaultSummary = DEFAULT_CREATE_SUMMARY
        )

        return when {
            namespaceId == 10 && shortName.endsWith("/doc", ignoreCase = true) -> listOf(
                CreatePageSkeleton(
                    id = "template_doc",
                    label = "模板文档 (/doc)",
                    description = "包含文档头部、用法说明、参数表格与 TemplateData 区块",
                    wikitext = """
                        {{文档头部}}
                        本模板用于说明……

                        == 用法 ==
                        <pre>
                        {{${shortName.removeSuffix("/doc").removeSuffix("/DOC")}
                        |参数1 = 
                        }}
                        </pre>

                        == 参数说明 ==
                        <templatedata>
                        {
                        	"description": "",
                        	"params": {}
                        }
                        </templatedata>
                    """.trimIndent() + "\n",
                    defaultSummary = "创建模板文档"
                ),
                blank
            )

            namespaceId == 10 -> listOf(
                CreatePageSkeleton(
                    id = "template_standard",
                    label = "标准模板",
                    description = "预置 <includeonly> 主体与 <noinclude> 模板文档区块",
                    wikitext = """
                        <includeonly><!-- 在此编写模板主体，使用 {{{参数名|默认值}}} 引用参数 --></includeonly><noinclude>
                        {{模板文档}}
                        [[分类:模板]]
                        </noinclude>
                    """.trimIndent() + "\n",
                    defaultSummary = "创建模板"
                ),
                blank
            )

            namespaceId == 828 -> listOf(
                CreatePageSkeleton(
                    id = "module_lua",
                    label = "Lua 模块",
                    description = "标准 Scribunto `local p = {}` 模块导出入口",
                    wikitext = """
                        local p = {}

                        function p.main(frame)
                        	local args = frame:getParent().args
                        	return ''
                        end

                        return p
                    """.trimIndent() + "\n",
                    defaultSummary = "创建 Lua 模块"
                ),
                blank
            )

            namespaceId == 512 -> listOf(
                CreatePageSkeleton(
                    id = "lyrics_standard",
                    label = "歌词专页",
                    description = "包含 `__LYRICS__` 魔术字、歌词区块与注释模板",
                    wikitext = """
                        __LYRICS__
                        {{歌词头}}

                        == 歌词 ==
                        <!-- 在此按行填写原文与译文 -->

                        == 注释 ==
                        {{注释}}
                    """.trimIndent() + "\n",
                    defaultSummary = "创建歌词页面"
                ),
                blank
            )

            namespaceId == 2 && EditSubmissionPolicy.isSandboxTitle(canonicalTitle) -> listOf(
                CreatePageSkeleton(
                    id = "user_sandbox",
                    label = "用户沙盒",
                    description = "安全测试 Wikitext、模板与排版的个人实验页",
                    wikitext = """
                        {{用户沙盒}}
                        <!-- 在此自由测试 Wikitext 语法与模板预览 -->

                        == 测试区 ==
                    """.trimIndent() + "\n",
                    defaultSummary = "创建用户沙盒"
                ),
                blank
            )

            namespaceId == 2 -> listOf(
                CreatePageSkeleton(
                    id = "user_profile",
                    label = "用户主页",
                    description = "轻量个人简介与常用页面导航",
                    wikitext = """
                        == 关于我 ==
                        你好，欢迎来到我的 THBWiki 用户页。

                        == 常用链接 ==
                        * [[特殊:我的沙盒|个人沙盒]]
                    """.trimIndent() + "\n",
                    defaultSummary = "创建用户页"
                ),
                CreatePageSkeleton(
                    id = "user_sandbox",
                    label = "用户沙盒",
                    description = "适合用作个人 Wikitext 测试区",
                    wikitext = """
                        {{用户沙盒}}

                        == 测试区 ==
                    """.trimIndent() + "\n",
                    defaultSummary = "创建用户沙盒"
                ),
                blank
            )

            namespaceId == 14 -> listOf(
                CreatePageSkeleton(
                    id = "category_standard",
                    label = "分类说明",
                    description = "简要说明分类收录范围并挂接上级分类",
                    wikitext = """
                        本分类收录与「$shortName」相关的页面。

                        [[分类:]]
                    """.trimIndent() + "\n",
                    defaultSummary = "创建分类页面"
                ),
                blank
            )

            namespaceId == 508 -> listOf(
                CreatePageSkeleton(
                    id = "dialogue_standard",
                    label = "游戏对话",
                    description = "预置游戏对话页基础结构",
                    wikitext = """
                        __DIALOGUE__

                        == 对话内容 ==
                    """.trimIndent() + "\n",
                    defaultSummary = "创建游戏对话页面"
                ),
                blank
            )

            namespaceId == 506 -> listOf(
                CreatePageSkeleton(
                    id = "omake_standard",
                    label = "附带文档",
                    description = "预置官方附带文档基础结构",
                    wikitext = """
                        __OMAKETXT__

                        == 正文 ==
                    """.trimIndent() + "\n",
                    defaultSummary = "创建附带文档页面"
                ),
                blank
            )

            WikiNamespaceMapper.isTalkNamespace(namespaceId) -> listOf(
                CreatePageSkeleton(
                    id = "talk_topic",
                    label = "讨论话题",
                    description = "发起新讨论并附带标准四波浪号签名",
                    wikitext = """
                        == 讨论主题 ==
                        请在此说明讨论内容。~~~~
                    """.trimIndent() + "\n",
                    defaultSummary = "创建讨论页"
                ),
                blank
            )

            namespaceId == 0 -> listOf(
                CreatePageSkeleton(
                    id = "article_basic",
                    label = "标准词条",
                    description = "导语、简介、相关内容、注释与分类基础骨架",
                    wikitext = """
                        '''$shortName'''是……

                        == 简介 ==

                        == 注释 ==
                        {{注释}}

                        [[分类:]]
                    """.trimIndent() + "\n",
                    defaultSummary = DEFAULT_CREATE_SUMMARY
                ),
                CreatePageSkeleton(
                    id = "article_album",
                    label = "同人专辑",
                    description = "同人音乐专辑常用章节与曲目列表骨架",
                    wikitext = """
                        {{同人专辑信息
                        |封面 = 
                        |名称 = $shortName
                        |制作方 = 
                        |首发日期 = 
                        }}

                        == 曲目列表 ==

                        == 注释 ==
                        {{注释}}
                    """.trimIndent() + "\n",
                    defaultSummary = DEFAULT_CREATE_SUMMARY
                ),
                blank
            )

            else -> listOf(
                CreatePageSkeleton(
                    id = "generic_page",
                    label = "基础页面",
                    description = "概述与相关链接结构",
                    wikitext = """
                        == 概述 ==

                        == 相关页面 ==
                        * 
                    """.trimIndent() + "\n",
                    defaultSummary = DEFAULT_CREATE_SUMMARY
                ),
                blank
            )
        }
    }

    /**
     * Single-RTT preflight query verifying page non-existence, creation protection rules,
     * and the active user's login status, groups, rights (`edit`, `createpage`, `createtalk`),
     * and block state.
     */
    fun buildPreflightParams(title: String): Map<String, String> {
        val clean = title.trim()
        require(clean.isNotEmpty()) { "页面标题不能为空" }
        return mapOf(
            "action" to "query",
            "titles" to clean,
            "prop" to "info",
            "inprop" to "protection",
            "meta" to "userinfo",
            "uiprop" to "groups|rights|blockinfo"
        )
    }

    /**
     * Parses MediaWiki `action=query&prop=info&inprop=protection&meta=userinfo` JSON and evaluates
     * whether the user may create the requested page.
     */
    fun parseAndEvaluatePreflight(
        root: JsonObject,
        requestedTitle: String,
        fallbackUser: AuthUserSession? = null,
        titleBlacklist: TitleBlacklistCheckResult? = null
    ): CreatePagePreflightResult {
        val localValidation = validateAndNormalizeTitle(requestedTitle)
        val queryObj = root["query"]?.jsonObject
        val pageObj = (queryObj?.get("pages") as? JsonArray)?.firstOrNull()?.jsonObject

        val serverInvalid = pageObj?.get("invalid")?.jsonPrimitive?.booleanOrNull == true ||
            pageObj?.get("invalid")?.jsonPrimitive?.contentOrNull.equals("true", ignoreCase = true)
        val serverInvalidReason = pageObj?.get("invalidreason")?.jsonPrimitive?.contentOrNull?.trim().orEmpty()

        val canonicalTitle = pageObj?.get("title")?.jsonPrimitive?.contentOrNull?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?: localValidation.canonicalTitle.ifBlank { requestedTitle.trim() }
        val nsId = pageObj?.get("ns")?.jsonPrimitive?.intOrNull
            ?: if (localValidation.isValid) localValidation.namespaceId else WikiNamespaceMapper.resolveNamespaceId(canonicalTitle)
        val nsLabel = WikiNamespaceMapper.labelForId(nsId)
        val isFlowDefaultTalk = WikiNamespaceMapper.isFlowDefaultTalkNamespace(nsId)
        val webEditUrl = EditSubmissionPolicy.buildWebEditUrl(canonicalTitle)

        // Parse live userinfo (falling back to cached AuthUserSession if response omitted userinfo)
        val userInfoObj = queryObj?.get("userinfo")?.jsonObject
        val isLoggedIn: Boolean
        val username: String?
        val groups: List<String>
        val rights: List<String>
        val isBlocked: Boolean
        val blockReason: String

        if (userInfoObj != null) {
            val isAnon = userInfoObj["anon"]?.jsonPrimitive?.booleanOrNull == true ||
                userInfoObj["anon"]?.jsonPrimitive?.contentOrNull.equals("true", ignoreCase = true)
            val uid = userInfoObj["id"]?.jsonPrimitive?.intOrNull ?: 0
            val uname = userInfoObj["name"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            isLoggedIn = !isAnon && uid > 0 && uname.isNotEmpty()
            username = if (isLoggedIn) uname else null
            groups = (userInfoObj["groups"] as? JsonArray)
                ?.mapNotNull { it.jsonPrimitive.contentOrNull?.trim()?.takeIf { g -> g.isNotEmpty() } }
                .orEmpty()
            rights = (userInfoObj["rights"] as? JsonArray)
                ?.mapNotNull { it.jsonPrimitive.contentOrNull?.trim()?.takeIf { r -> r.isNotEmpty() } }
                .orEmpty()
            isBlocked = userInfoObj.containsKey("blockid")
            blockReason = userInfoObj["blockreason"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        } else {
            isLoggedIn = fallbackUser != null
            username = fallbackUser?.username
            groups = fallbackUser?.groups.orEmpty()
            rights = fallbackUser?.rights.orEmpty()
            isBlocked = fallbackUser?.isBlocked == true
            blockReason = ""
        }

        val effectiveSession = if (isLoggedIn && !username.isNullOrBlank()) {
            AuthUserSession(
                userId = fallbackUser?.userId ?: 1,
                username = username,
                groups = groups,
                rights = rights,
                isBlocked = isBlocked
            )
        } else {
            null
        }
        val submitDecision = EditSubmissionPolicy.evaluate(
            title = canonicalTitle,
            user = effectiveSession
        )
        val isWebOnlySubmit = submitDecision is EditSubmissionDecision.WebOnlyRestricted

        // 1. Invalid title or non-creatable namespace
        if (serverInvalid || !localValidation.isValid || nsId < 0 || nsId == 2600) {
            return CreatePagePreflightResult(
                canonicalTitle = canonicalTitle,
                namespaceId = nsId,
                namespaceLabel = nsLabel,
                status = CreatePageEligibilityStatus.INVALID_TITLE,
                headline = "页面标题不可创建",
                detail = serverInvalidReason.ifBlank {
                    localValidation.errorMessage ?: CreatePageTitleError.UNCREATABLE_NAMESPACE.message
                },
                isLoggedIn = isLoggedIn,
                username = username,
                isWebOnlySubmit = isWebOnlySubmit,
                webEditUrl = webEditUrl,
                isFlowDefaultTalk = isFlowDefaultTalk
            )
        }

        // 2. Confirm page is actually missing on server
        val isMissing = pageObj == null ||
            pageObj["missing"]?.jsonPrimitive?.booleanOrNull == true ||
            pageObj["missing"]?.jsonPrimitive?.contentOrNull.equals("true", ignoreCase = true)
        if (!isMissing) {
            return CreatePagePreflightResult(
                canonicalTitle = canonicalTitle,
                namespaceId = nsId,
                namespaceLabel = nsLabel,
                status = CreatePageEligibilityStatus.ALREADY_EXISTS,
                headline = "该页面已存在",
                detail = "「$canonicalTitle」已有现存内容，无需重复创建；你可以直接打开阅读或编辑。",
                isLoggedIn = isLoggedIn,
                username = username,
                isWebOnlySubmit = isWebOnlySubmit,
                webEditUrl = webEditUrl,
                isFlowDefaultTalk = isFlowDefaultTalk
            )
        }

        // Parse creation protection rule (type == "create")
        val protections = (pageObj?.get("protection") as? JsonArray)
            ?.mapNotNull { elem ->
                val obj = elem as? JsonObject ?: return@mapNotNull null
                val type = obj["type"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                val level = obj["level"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                val expiry = obj["expiry"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                if (type.isNotEmpty() && level.isNotEmpty()) Triple(type, level, expiry) else null
            }
            .orEmpty()
        val createProtection = protections.firstOrNull { it.first.equals("create", ignoreCase = true) }
        val createProtLevel = createProtection?.second?.takeIf { it.isNotBlank() }
        val createProtExpiry = createProtection?.third?.takeIf { it.isNotBlank() }

        // 3. Login requirement
        if (!isLoggedIn) {
            val extraProtNote = if (createProtLevel != null) {
                "此外，该标题当前处于「${describeProtectionLevel(createProtLevel)}」创建保护状态。"
            } else {
                ""
            }
            return CreatePagePreflightResult(
                canonicalTitle = canonicalTitle,
                namespaceId = nsId,
                namespaceLabel = nsLabel,
                status = CreatePageEligibilityStatus.NOT_LOGGED_IN,
                headline = "登录后即可创建页面",
                detail = "THBWiki 要求登录账号以核验创建权限（edit / ${if (WikiNamespaceMapper.isTalkNamespace(nsId)) "createtalk" else "createpage"}）并记录贡献历史。$extraProtNote",
                isLoggedIn = false,
                username = null,
                createProtectionLevel = createProtLevel,
                createProtectionExpiry = createProtExpiry,
                isWebOnlySubmit = isWebOnlySubmit,
                webEditUrl = webEditUrl,
                isFlowDefaultTalk = isFlowDefaultTalk
            )
        }

        // 4. User block check
        if (isBlocked) {
            return CreatePagePreflightResult(
                canonicalTitle = canonicalTitle,
                namespaceId = nsId,
                namespaceLabel = nsLabel,
                status = CreatePageEligibilityStatus.USER_BLOCKED,
                headline = "当前账号处于封禁状态",
                detail = if (blockReason.isNotBlank()) {
                    "账号「$username」当前已被封禁，暂无法创建页面。封禁原因：$blockReason"
                } else {
                    "账号「$username」当前处于封禁状态，暂无法创建或编辑页面。"
                },
                isLoggedIn = true,
                username = username,
                createProtectionLevel = createProtLevel,
                createProtectionExpiry = createProtExpiry,
                isWebOnlySubmit = isWebOnlySubmit,
                webEditUrl = webEditUrl,
                isFlowDefaultTalk = isFlowDefaultTalk
            )
        }

        // 5. Required MediaWiki creation rights (`edit`, `createpage` or `createtalk`, plus `editinterface` for NS 8)
        val normalizedRights = rights.mapTo(HashSet()) { it.lowercase() }
        val normalizedGroups = groups.mapTo(HashSet()) { it.lowercase() }
        if (normalizedRights.isNotEmpty()) {
            val isTalk = WikiNamespaceMapper.isTalkNamespace(nsId)
            val missing = mutableListOf<String>()
            if ("edit" !in normalizedRights) missing += "edit"
            val createRight = if (isTalk) "createtalk" else "createpage"
            if (createRight !in normalizedRights) missing += createRight
            if (nsId == 8 && "editinterface" !in normalizedRights) missing += "editinterface"

            if (missing.isNotEmpty()) {
                return CreatePagePreflightResult(
                    canonicalTitle = canonicalTitle,
                    namespaceId = nsId,
                    namespaceLabel = nsLabel,
                    status = CreatePageEligibilityStatus.MISSING_PERMISSION,
                    headline = "当前账号缺少创建权限",
                    detail = "账号「$username」缺少创建此${nsLabel}页面所需的 MediaWiki 权限：${missing.joinToString("、")}。",
                    isLoggedIn = true,
                    username = username,
                    createProtectionLevel = createProtLevel,
                    createProtectionExpiry = createProtExpiry,
                    missingRights = missing,
                    isWebOnlySubmit = isWebOnlySubmit,
                    webEditUrl = webEditUrl,
                    isFlowDefaultTalk = isFlowDefaultTalk
                )
            }
        }

        // 6. Creation protection check (`create=sysop`, `create=autoconfirmed`, etc.)
        if (createProtLevel != null && !satisfiesProtectionLevel(createProtLevel, normalizedGroups, normalizedRights)) {
            val expiryNote = formatExpiryNote(createProtExpiry)
            return CreatePagePreflightResult(
                canonicalTitle = canonicalTitle,
                namespaceId = nsId,
                namespaceLabel = nsLabel,
                status = CreatePageEligibilityStatus.CREATE_PROTECTED,
                headline = "此标题已被创建保护",
                detail = "「$canonicalTitle」已开启「${describeProtectionLevel(createProtLevel)}」创建保护（create=$createProtLevel$expiryNote），当前账号暂无权创建。",
                isLoggedIn = true,
                username = username,
                createProtectionLevel = createProtLevel,
                createProtectionExpiry = createProtExpiry,
                isWebOnlySubmit = isWebOnlySubmit,
                webEditUrl = webEditUrl,
                isFlowDefaultTalk = isFlowDefaultTalk
            )
        }

        // 7. Title blacklist check (optional)
        if (titleBlacklist?.isBlacklisted == true) {
            return CreatePagePreflightResult(
                canonicalTitle = canonicalTitle,
                namespaceId = nsId,
                namespaceLabel = nsLabel,
                status = CreatePageEligibilityStatus.TITLE_BLACKLISTED,
                headline = "标题受站点黑名单限制",
                detail = titleBlacklist.reason.ifBlank {
                    "「$canonicalTitle」命中站点标题黑名单规则${titleBlacklist.matchedRule.takeIf { it.isNotBlank() }?.let { "（$it）" }.orEmpty()}，当前无法创建。"
                },
                isLoggedIn = true,
                username = username,
                createProtectionLevel = createProtLevel,
                createProtectionExpiry = createProtExpiry,
                isWebOnlySubmit = isWebOnlySubmit,
                webEditUrl = webEditUrl,
                isFlowDefaultTalk = isFlowDefaultTalk
            )
        }

        // 8. Eligible to create!
        val detail = if (isWebOnlySubmit) {
            "页面尚未存在，权限校验通过。可在客户端起草源码、实时预览并保留本地草稿，最终发布时一键跳转网页版提交。"
        } else {
            "页面尚未存在，权限与保护状态校验通过，可直接新建并采用 createonly 防覆盖提交。"
        }

        return CreatePagePreflightResult(
            canonicalTitle = canonicalTitle,
            namespaceId = nsId,
            namespaceLabel = nsLabel,
            status = CreatePageEligibilityStatus.CAN_CREATE,
            headline = "可以创建此页面",
            detail = detail,
            isLoggedIn = true,
            username = username,
            createProtectionLevel = createProtLevel,
            createProtectionExpiry = createProtExpiry,
            isWebOnlySubmit = isWebOnlySubmit,
            webEditUrl = webEditUrl,
            isFlowDefaultTalk = isFlowDefaultTalk
        )
    }

    private fun satisfiesProtectionLevel(
        level: String,
        groups: Set<String>,
        rights: Set<String>
    ): Boolean {
        val norm = level.trim().lowercase()
        val isSysop = "sysop" in groups || "bureaucrat" in groups || "administrator" in groups || "protect" in rights
        return when (norm) {
            "", "all" -> true
            "autoconfirmed", "editsemiprotected" ->
                isSysop || "autoconfirmed" in groups || "confirmed" in groups ||
                    "autoconfirmed" in rights || "editsemiprotected" in rights
            "extendedconfirmed" ->
                isSysop || "extendedconfirmed" in groups || "extendedconfirmed" in rights
            "sysop", "editprotected" ->
                isSysop || "editprotected" in rights
            "interface-admin", "editinterface" ->
                "interface-admin" in groups || "editinterface" in rights || isSysop
            else -> isSysop || norm in groups || norm in rights
        }
    }

    internal fun describeProtectionLevel(level: String): String = when (level.trim().lowercase()) {
        "sysop", "editprotected" -> "管理员保护"
        "autoconfirmed", "editsemiprotected" -> "自动确认用户保护"
        "extendedconfirmed" -> "延伸确认保护"
        "interface-admin", "editinterface" -> "界面管理员保护"
        else -> "受限保护（$level）"
    }

    private fun formatExpiryNote(expiry: String?): String {
        val clean = expiry?.trim().orEmpty()
        if (clean.isEmpty() || clean.equals("infinity", ignoreCase = true) || clean.equals("indefinite", ignoreCase = true)) {
            return "，永久"
        }
        return "，到期时间 $clean"
    }
}
