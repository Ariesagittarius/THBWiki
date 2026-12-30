package cc.thbwiki.reader.data.special

import androidx.compose.runtime.Immutable
import java.util.Locale

/**
 * Functional taxonomy for `特殊:特殊页面` (`Special:SpecialPages`) native directory hub.
 */
enum class SpecialCatalogGroup(
    val title: String,
    val subtitle: String
) {
    BROWSE_INDEX("浏览与索引", "全站词条、前缀、分类体系与探索入口"),
    RECENT_LOGS("近期动态与日志", "新词条、编辑流、站务日志与历史修订"),
    MEDIA_FILES("媒体与文件", "图片、音频、文件直链与媒体维护"),
    RANKINGS_MAINTENANCE("榜单与维护", "热门排行、待撰页面、消歧义与重定向治理"),
    USER_PERSONAL("用户与个人", "个人主页、贡献记录、监视列表与偏好"),
    SITE_TECH("站点与技术信息", "站点统计、版本扩展、重定向解析与系统工具")
}

@Immutable
data class SpecialCatalogEntry(
    val id: String,
    val chineseName: String,
    val englishName: String,
    val canonicalTarget: String,
    val description: String,
    val group: SpecialCatalogGroup,
    val isNative: Boolean,
    val keywords: List<String> = emptyList(),
    val isSiteGadget: Boolean = false,
    val customCodeLabel: String? = null
)

/**
 * Single source of truth powering `特殊:特殊页面` (`Special:SpecialPages`).
 * Every [SpecialCatalogEntry.isNative] entry routes directly into an in-app native screen or
 * directed native action via `SpecialPageRouter`; long-tail web-only entries are clearly labeled.
 */
object SpecialPagesCatalog {

    const val GADGET_SITEWIDE_COMMENTS_TARGET = "gadget:sitewide-comments"
    const val GADGET_TEMPLATE_BROWSER_TARGET = "gadget:template-browser"

    val ALL_ENTRIES: List<SpecialCatalogEntry> = listOf(
        // --- 浏览与索引 ---
        SpecialCatalogEntry(
            id = "allpages",
            chineseName = "所有页面",
            englishName = "AllPages",
            canonicalTarget = "特殊:所有页面",
            description = "按命名空间与起始标题浏览全站词条目录",
            group = SpecialCatalogGroup.BROWSE_INDEX,
            isNative = true,
            keywords = listOf("索引", "目录", "词条列表", "全部页面")
        ),
        SpecialCatalogEntry(
            id = "prefixindex",
            chineseName = "前缀索引",
            englishName = "PrefixIndex",
            canonicalTarget = "特殊:前缀索引",
            description = "按前缀实时检索子页面、系列词条与命名空间条目",
            group = SpecialCatalogGroup.BROWSE_INDEX,
            isNative = true,
            keywords = listOf("前缀", "子页面", "开头")
        ),
        SpecialCatalogEntry(
            id = "categories",
            chineseName = "全站分类",
            englishName = "Categories",
            canonicalTarget = "特殊:分类",
            description = "浏览站点全部分类及其词条、子分类与文件统计",
            group = SpecialCatalogGroup.BROWSE_INDEX,
            isNative = true,
            keywords = listOf("页面分类", "分类列表", "归类")
        ),
        SpecialCatalogEntry(
            id = "categorytree",
            chineseName = "分类树",
            englishName = "CategoryTree",
            canonicalTarget = "特殊:分类树",
            description = "按层级懒加载展开东方百科官方与同人知识树",
            group = SpecialCatalogGroup.BROWSE_INDEX,
            isNative = true,
            keywords = listOf("层级", "树状", "知识树", "子分类")
        ),
        SpecialCatalogEntry(
            id = "search",
            chineseName = "站内搜索",
            englishName = "Search",
            canonicalTarget = "特殊:搜索",
            description = "全文检索词条标题、正文、歌词与游戏对话",
            group = SpecialCatalogGroup.BROWSE_INDEX,
            isNative = true,
            keywords = listOf("查找", "全文搜索", "检索")
        ),
        SpecialCatalogEntry(
            id = "ask",
            chineseName = "语义询问",
            englishName = "Ask",
            canonicalTarget = "特殊:询问",
            description = "通过 Semantic MediaWiki 属性组合条件筛选同类作品与角色",
            group = SpecialCatalogGroup.BROWSE_INDEX,
            isNative = true,
            keywords = listOf("smw", "属性搜索", "高级搜索", "语义")
        ),
        SpecialCatalogEntry(
            id = "random",
            chineseName = "随机页面",
            englishName = "Random",
            canonicalTarget = "特殊:随机页面",
            description = "随机漫游至东方百科中的一篇词条",
            group = SpecialCatalogGroup.BROWSE_INDEX,
            isNative = true,
            keywords = listOf("手气不错", "漫游", "randompage")
        ),

        // --- 近期动态与日志 ---
        SpecialCatalogEntry(
            id = "recentchanges",
            chineseName = "最近更改",
            englishName = "RecentChanges",
            canonicalTarget = "特殊:最近更改",
            description = "实时追踪全站词条编辑、新建与修订差异",
            group = SpecialCatalogGroup.RECENT_LOGS,
            isNative = true,
            keywords = listOf("最近更新", "动态", "编辑流")
        ),
        SpecialCatalogEntry(
            id = "sitewide_comments",
            chineseName = "全站实时评论",
            englishName = "FlowThreadLive",
            canonicalTarget = GADGET_SITEWIDE_COMMENTS_TARGET,
            description = "实时拉取全站词条最新评论与回复动态",
            group = SpecialCatalogGroup.RECENT_LOGS,
            isNative = true,
            keywords = listOf("评论", "实时评论", "全站评论", "flowthread", "留言", "讨论", "小工具"),
            isSiteGadget = true,
            customCodeLabel = "FlowThread · 实时评论流"
        ),
        SpecialCatalogEntry(
            id = "recentchangeslinked",
            chineseName = "链出更改",
            englishName = "RecentChangesLinked",
            canonicalTarget = "特殊:链出更改",
            description = "追踪关联词条的近期编辑",
            group = SpecialCatalogGroup.RECENT_LOGS,
            isNative = true,
            keywords = listOf("相关更改", "链入更改", "relatedchanges", "关联动态")
        ),
        SpecialCatalogEntry(
            id = "newpages",
            chineseName = "最新页面",
            englishName = "NewPages",
            canonicalTarget = "特殊:最新页面",
            description = "按命名空间与创建者浏览社区刚刚诞生的新词条",
            group = SpecialCatalogGroup.RECENT_LOGS,
            isNative = true,
            keywords = listOf("新建页面", "新词条", "最新创建")
        ),
        SpecialCatalogEntry(
            id = "log",
            chineseName = "全站日志",
            englishName = "Log",
            canonicalTarget = "特殊:日志",
            description = "按上传、移动、保护、删除、权限等类型查看站务日志",
            group = SpecialCatalogGroup.RECENT_LOGS,
            isNative = true,
            keywords = listOf("logs", "站务", "操作记录")
        ),
        SpecialCatalogEntry(
            id = "diff",
            chineseName = "修订差异",
            englishName = "Diff",
            canonicalTarget = "特殊:差异",
            description = "对比任意两个修订版本之间的源码行级改动",
            group = SpecialCatalogGroup.RECENT_LOGS,
            isNative = true,
            keywords = listOf("对比", "编辑差异", "oldid")
        ),
        SpecialCatalogEntry(
            id = "permalink",
            chineseName = "固定链接",
            englishName = "PermanentLink",
            canonicalTarget = "特殊:固定链接",
            description = "通过修订号直达指定历史时间点的词条快照视图",
            group = SpecialCatalogGroup.RECENT_LOGS,
            isNative = true,
            keywords = listOf("永久链接", "revid", "快照")
        ),
        SpecialCatalogEntry(
            id = "pagehistory",
            chineseName = "页面历史",
            englishName = "PageHistory",
            canonicalTarget = "特殊:页面历史",
            description = "查询任意指定词条的完整修订历史与版本差异",
            group = SpecialCatalogGroup.RECENT_LOGS,
            isNative = true,
            keywords = listOf("history", "修订历史", "版本记录")
        ),

        // --- 媒体与文件 ---
        SpecialCatalogEntry(
            id = "listfiles",
            chineseName = "文件列表",
            englishName = "ListFiles",
            canonicalTarget = "特殊:文件列表",
            description = "全站媒体相册库，支持最新上传、名称前缀、上传者与类型筛选",
            group = SpecialCatalogGroup.MEDIA_FILES,
            isNative = true,
            keywords = listOf("图片", "相册", "媒体", "filelist", "imagelist")
        ),
        SpecialCatalogEntry(
            id = "newfiles",
            chineseName = "新建文件",
            englishName = "NewFiles",
            canonicalTarget = "特殊:新建文件",
            description = "按最新上传时间浏览社区近期新增的封面、立绘与音频",
            group = SpecialCatalogGroup.MEDIA_FILES,
            isNative = true,
            keywords = listOf("最新文件", "newimages", "新上传")
        ),
        SpecialCatalogEntry(
            id = "filepath",
            chineseName = "文件路径",
            englishName = "FilePath",
            canonicalTarget = "特殊:文件路径",
            description = "通过文件名快速解析真实媒体直链、预览图与文件详情页",
            group = SpecialCatalogGroup.MEDIA_FILES,
            isNative = true,
            keywords = listOf("文件直链", "媒体路径", "原图")
        ),
        SpecialCatalogEntry(
            id = "mostimages",
            chineseName = "最多链接文件",
            englishName = "MostImages",
            canonicalTarget = "特殊:最多链接文件",
            description = "查看全站被词条引用次数最多的热门媒体文件",
            group = SpecialCatalogGroup.MEDIA_FILES,
            isNative = true,
            keywords = listOf("热门文件", "高频图片", "mostlinkedfiles")
        ),
        SpecialCatalogEntry(
            id = "upload",
            chineseName = "上传文件",
            englishName = "Upload",
            canonicalTarget = "特殊:上传文件",
            description = "向 THBWiki 上传图片或音频素材（网页版表单）",
            group = SpecialCatalogGroup.MEDIA_FILES,
            isNative = false,
            keywords = listOf("上传图片", "上载", "提交文件")
        ),

        // --- 榜单与维护 ---
        SpecialCatalogEntry(
            id = "topusers",
            chineseName = "用户排行榜",
            englishName = "TopUsers",
            canonicalTarget = "特殊:用户排行榜",
            description = "社区总榜、周榜与月榜积分",
            group = SpecialCatalogGroup.RANKINGS_MAINTENANCE,
            isNative = true,
            keywords = listOf("积分榜", "新近用户排行榜", "topusersrecent", "粉丝排行", "社区排行")
        ),
        SpecialCatalogEntry(
            id = "contributionscores",
            chineseName = "贡献得分",
            englishName = "ContributionScores",
            canonicalTarget = "特殊:贡献得分",
            description = "按编辑广度与次数统计贡献",
            group = SpecialCatalogGroup.RANKINGS_MAINTENANCE,
            isNative = true,
            keywords = listOf("贡献分数", "编者排行", "积分", "编辑量")
        ),
        SpecialCatalogEntry(
            id = "mostlinked",
            chineseName = "最多链接页面",
            englishName = "MostLinked",
            canonicalTarget = "特殊:最多链接页面",
            description = "被站内其他词条引用次数最多的核心词条榜单",
            group = SpecialCatalogGroup.RANKINGS_MAINTENANCE,
            isNative = true,
            keywords = listOf("热门词条", "被链入最多", "mostlinkedpages")
        ),
        SpecialCatalogEntry(
            id = "longpages",
            chineseName = "最长页面",
            englishName = "LongPages",
            canonicalTarget = "特殊:最长页面",
            description = "按正文字节体积排行的全站超长深度词条",
            group = SpecialCatalogGroup.RANKINGS_MAINTENANCE,
            isNative = true,
            keywords = listOf("长页面", "字数最多", "长文")
        ),
        SpecialCatalogEntry(
            id = "mostrevisions",
            chineseName = "最多修订页面",
            englishName = "MostRevisions",
            canonicalTarget = "特殊:最多修订页面",
            description = "历史上累计编辑修订次数最频繁的活跃页面",
            group = SpecialCatalogGroup.RANKINGS_MAINTENANCE,
            isNative = true,
            keywords = listOf("编辑最多", "高频编辑")
        ),
        SpecialCatalogEntry(
            id = "wantedpages",
            chineseName = "需要的页面",
            englishName = "WantedPages",
            canonicalTarget = "特殊:需要的页面",
            description = "站内红链引用最多、亟待创建的待撰页面榜单",
            group = SpecialCatalogGroup.RANKINGS_MAINTENANCE,
            isNative = true,
            keywords = listOf("待撰页面", "红链", "brokenlinks")
        ),
        SpecialCatalogEntry(
            id = "disambiguationpages",
            chineseName = "消歧义页面",
            englishName = "DisambiguationPages",
            canonicalTarget = "特殊:消歧义页面",
            description = "汇总全站用于区分同名条目的消歧义页面",
            group = SpecialCatalogGroup.RANKINGS_MAINTENANCE,
            isNative = true,
            keywords = listOf("同名", "歧义")
        ),
        SpecialCatalogEntry(
            id = "listredirects",
            chineseName = "重定向页列表",
            englishName = "ListRedirects",
            canonicalTarget = "特殊:重定向页列表",
            description = "查看全站所有重定向页及其指向目标词条",
            group = SpecialCatalogGroup.RANKINGS_MAINTENANCE,
            isNative = true,
            keywords = listOf("重定向列表", "别名")
        ),
        SpecialCatalogEntry(
            id = "shortpages",
            chineseName = "最短页面",
            englishName = "ShortPages",
            canonicalTarget = "特殊:最短页面",
            description = "正文字节最短、适合小作品扩充维护的页面",
            group = SpecialCatalogGroup.RANKINGS_MAINTENANCE,
            isNative = true,
            keywords = listOf("短页面", "小作品")
        ),
        SpecialCatalogEntry(
            id = "lonelypages",
            chineseName = "孤立页面",
            englishName = "LonelyPages",
            canonicalTarget = "特殊:孤立页面",
            description = "没有被任何其他词条链入的孤立页面清单",
            group = SpecialCatalogGroup.RANKINGS_MAINTENANCE,
            isNative = true,
            keywords = listOf("orphanedpages", "无链入")
        ),
        SpecialCatalogEntry(
            id = "whatlinkshere",
            chineseName = "链入页面",
            englishName = "WhatLinksHere",
            canonicalTarget = "特殊:链入页面",
            description = "查询哪些词条链接、嵌入或使用了指定目标页",
            group = SpecialCatalogGroup.RANKINGS_MAINTENANCE,
            isNative = true,
            keywords = listOf("反链", "引用", "嵌入")
        ),
        SpecialCatalogEntry(
            id = "mostcategories",
            chineseName = "最多分类页面",
            englishName = "MostCategories",
            canonicalTarget = "特殊:最多分类页面",
            description = "归属分类标签数量最多的词条榜单",
            group = SpecialCatalogGroup.RANKINGS_MAINTENANCE,
            isNative = true,
            keywords = listOf("分类最多")
        ),
        SpecialCatalogEntry(
            id = "mostlinkedcategories",
            chineseName = "最多链接分类",
            englishName = "MostLinkedCategories",
            canonicalTarget = "特殊:最多链接分类",
            description = "收录页面与文件规模最大的热门分类榜单",
            group = SpecialCatalogGroup.RANKINGS_MAINTENANCE,
            isNative = true,
            keywords = listOf("热门分类", "最大分类")
        ),
        SpecialCatalogEntry(
            id = "ancientpages",
            chineseName = "最早页面",
            englishName = "AncientPages",
            canonicalTarget = "特殊:最早页面",
            description = "距今最久未被修订过的历史词条",
            group = SpecialCatalogGroup.RANKINGS_MAINTENANCE,
            isNative = true,
            keywords = listOf("最老页面", "历史久远")
        ),
        SpecialCatalogEntry(
            id = "brokenredirects",
            chineseName = "受损重定向",
            englishName = "BrokenRedirects",
            canonicalTarget = "特殊:受损重定向",
            description = "指向缺失目标页面的受损重定向维护列表",
            group = SpecialCatalogGroup.RANKINGS_MAINTENANCE,
            isNative = true,
            keywords = listOf("损坏重定向", "维护")
        ),
        SpecialCatalogEntry(
            id = "doubleredirects",
            chineseName = "双重重定向",
            englishName = "DoubleRedirects",
            canonicalTarget = "特殊:双重重定向",
            description = "多级嵌套跳转的双重重定向维护列表",
            group = SpecialCatalogGroup.RANKINGS_MAINTENANCE,
            isNative = true,
            keywords = listOf("两次重定向", "维护")
        ),

        // --- 用户与个人 ---
        SpecialCatalogEntry(
            id = "mypage",
            chineseName = "我的用户页",
            englishName = "MyPage",
            canonicalTarget = "特殊:我的用户页",
            description = "直达当前登录账号的原生个人主页",
            group = SpecialCatalogGroup.USER_PERSONAL,
            isNative = true,
            keywords = listOf("个人主页", "自己")
        ),
        SpecialCatalogEntry(
            id = "mytalk",
            chineseName = "我的讨论页",
            englishName = "MyTalk",
            canonicalTarget = "特殊:我的讨论页",
            description = "直达当前登录账号的用户讨论页",
            group = SpecialCatalogGroup.USER_PERSONAL,
            isNative = true,
            keywords = listOf("我的对话页", "留言")
        ),
        SpecialCatalogEntry(
            id = "mycontributions",
            chineseName = "我的贡献",
            englishName = "MyContributions",
            canonicalTarget = "特殊:我的贡献",
            description = "直达当前登录账号的近期编辑与贡献记录",
            group = SpecialCatalogGroup.USER_PERSONAL,
            isNative = true,
            keywords = listOf("mycontribs", "编辑记录")
        ),
        SpecialCatalogEntry(
            id = "watchlist",
            chineseName = "监视列表",
            englishName = "Watchlist",
            canonicalTarget = "特殊:监视列表",
            description = "追踪你所关注词条的最新变动动态",
            group = SpecialCatalogGroup.USER_PERSONAL,
            isNative = true,
            keywords = listOf("关注列表", "追踪")
        ),
        SpecialCatalogEntry(
            id = "notifications",
            chineseName = "通知中心",
            englishName = "Notifications",
            canonicalTarget = "特殊:通知",
            description = "查看提及、讨论回复、致谢与站内提醒",
            group = SpecialCatalogGroup.USER_PERSONAL,
            isNative = true,
            keywords = listOf("提醒", "消息", "echo")
        ),
        SpecialCatalogEntry(
            id = "listusers",
            chineseName = "用户列表",
            englishName = "ListUsers",
            canonicalTarget = "特殊:用户列表",
            description = "浏览维基成员名录、活跃编者与管理姬列表",
            group = SpecialCatalogGroup.USER_PERSONAL,
            isNative = true,
            keywords = listOf("活跃用户", "维基成员", "activeusers")
        ),
        SpecialCatalogEntry(
            id = "preferences",
            chineseName = "参数设置",
            englishName = "Preferences",
            canonicalTarget = "特殊:参数设置",
            description = "管理账号偏好、外观、内容分级与编辑器选项",
            group = SpecialCatalogGroup.USER_PERSONAL,
            isNative = true,
            keywords = listOf("设置", "偏好")
        ),

        // --- 站点与技术信息 ---
        SpecialCatalogEntry(
            id = "template_browser",
            chineseName = "模板浏览器",
            englishName = "TemplateBrowser",
            canonicalTarget = GADGET_TEMPLATE_BROWSER_TARGET,
            description = "浏览全站模板并静态分析参数、文档与 Lua 结构",
            group = SpecialCatalogGroup.SITE_TECH,
            isNative = true,
            keywords = listOf("模板", "template", "参数", "templatedata", "lua", "文档", "检查器", "小工具"),
            isSiteGadget = true,
            customCodeLabel = "NS 10 · 模板与参数检查"
        ),
        SpecialCatalogEntry(
            id = "pageinfo",
            chineseName = "页面信息",
            englishName = "PageInfo",
            canonicalTarget = "特殊:页面信息",
            description = "词条档案、保护与技术属性",
            group = SpecialCatalogGroup.SITE_TECH,
            isNative = true,
            keywords = listOf("info", "词条信息", "保护状态", "监视人数", "页面属性")
        ),
        SpecialCatalogEntry(
            id = "citethispage",
            chineseName = "引用此页面",
            englishName = "CiteThisPage",
            canonicalTarget = "特殊:引用此页面",
            description = "生成学术与维基规范引文",
            group = SpecialCatalogGroup.SITE_TECH,
            isNative = true,
            keywords = listOf("cite", "参考文献", "bibtex", "gb7714", "apa", "mla", "学术引用")
        ),
        SpecialCatalogEntry(
            id = "statistics",
            chineseName = "站点统计",
            englishName = "Statistics",
            canonicalTarget = "特殊:统计",
            description = "查看全站词条规模、累计编辑、活跃人数与用户组分布",
            group = SpecialCatalogGroup.SITE_TECH,
            isNative = true,
            keywords = listOf("统计信息", "数据", "stats")
        ),
        SpecialCatalogEntry(
            id = "version",
            chineseName = "站点版本与扩展",
            englishName = "Version",
            canonicalTarget = "特殊:版本",
            description = "查看 MediaWiki 内核版本、皮肤与全部已安装扩展",
            group = SpecialCatalogGroup.SITE_TECH,
            isNative = true,
            keywords = listOf("版本信息", "扩展", "php", "smw")
        ),
        SpecialCatalogEntry(
            id = "redirect",
            chineseName = "ID 定向解析",
            englishName = "Redirect",
            canonicalTarget = "特殊:重定向",
            description = "按页面 ID、修订号、用户 ID 或文件名定向跳转至目标页",
            group = SpecialCatalogGroup.SITE_TECH,
            isNative = true,
            keywords = listOf("pageid", "revid", "userid", "重定向解析")
        ),
        SpecialCatalogEntry(
            id = "export",
            chineseName = "导出页面",
            englishName = "Export",
            canonicalTarget = "特殊:导出页面",
            description = "将词条历史源码导出为 MediaWiki XML 文件（网页版）",
            group = SpecialCatalogGroup.SITE_TECH,
            isNative = false,
            keywords = listOf("xml", "备份", "导出")
        ),
        SpecialCatalogEntry(
            id = "abuselog",
            chineseName = "滥用过滤日志",
            englishName = "AbuseLog",
            canonicalTarget = "特殊:滥用日志",
            description = "查看防滥用过滤器触发记录（网页版）",
            group = SpecialCatalogGroup.SITE_TECH,
            isNative = false,
            keywords = listOf("过滤日志", "防滥用")
        ),
        SpecialCatalogEntry(
            id = "apisandbox",
            chineseName = "API 沙盒",
            englishName = "ApiSandbox",
            canonicalTarget = "特殊:Api沙盒",
            description = "在线构造与调试 MediaWiki Action API 请求（网页版）",
            group = SpecialCatalogGroup.SITE_TECH,
            isNative = false,
            keywords = listOf("调试", "开发者", "接口")
        )
    )

    val NATIVE_COUNT: Int = ALL_ENTRIES.count { it.isNative }
    val WEB_FALLBACK_COUNT: Int = ALL_ENTRIES.count { !it.isNative }

    fun filterEntries(
        query: String,
        group: SpecialCatalogGroup? = null,
        nativeOnly: Boolean = false
    ): List<SpecialCatalogEntry> {
        val q = query.trim().lowercase(Locale.ROOT)
        return ALL_ENTRIES.filter { entry ->
            if (group != null && entry.group != group) return@filter false
            if (nativeOnly && !entry.isNative) return@filter false
            if (q.isEmpty()) return@filter true
            entry.chineseName.lowercase(Locale.ROOT).contains(q) ||
                entry.englishName.lowercase(Locale.ROOT).contains(q) ||
                entry.canonicalTarget.lowercase(Locale.ROOT).contains(q) ||
                entry.description.lowercase(Locale.ROOT).contains(q) ||
                entry.keywords.any { it.lowercase(Locale.ROOT).contains(q) }
        }
    }
}
