package cc.thbwiki.reader.data.special

import androidx.compose.runtime.Immutable
import java.util.Locale

/**
 * Empirically verified THBWiki (`thwiki.cc`) MediaWiki log types from
 * `action=paraminfo&modules=query+logevents`.
 */
enum class WikiLogTypeFilter(val apiType: String, val label: String) {
    ALL("", "全部日志"),
    UPLOAD("upload", "上传"),
    CREATE("create", "创建"),
    DELETE("delete", "删除"),
    MOVE("move", "移动"),
    PROTECT("protect", "保护"),
    BLOCK("block", "封禁"),
    RIGHTS("rights", "权限"),
    NEWUSERS("newusers", "新用户"),
    PATROL("patrol", "巡查"),
    COMMENTS("comments", "评论管理"),
    ABUSEFILTER("abusefilter", "过滤器"),
    MAPTABLE("maptable", "映射表"),
    AVATAR("avatar", "头像"),
    PROFILE("profile", "个人资料"),
    MERGE("merge", "合并"),
    IMPORT("import", "导入"),
    SMW("smw", "语义维基");

    companion object {
        val ALL_KNOWN_API_TYPES: Set<String> = setOf(
            "upload", "create", "delete", "move", "protect", "block", "rights", "newusers",
            "patrol", "comments", "abusefilter", "abusefilterprivatedetails", "maptable",
            "avatar", "profile", "merge", "import", "smw", "contentmodel", "interwiki",
            "managetags", "mwoauthconsumer", "spamblacklist", "suppress", "tag", "titleblacklist"
        )

        private val LABEL_MAP: Map<String, String> = entries.associate { it.apiType to it.label } + mapOf(
            "contentmodel" to "内容模型",
            "interwiki" to "跨维基",
            "managetags" to "标签管理",
            "mwoauthconsumer" to "OAuth",
            "spamblacklist" to "垃圾黑名单",
            "suppress" to "监督",
            "tag" to "标签",
            "titleblacklist" to "标题黑名单",
            "abusefilterprivatedetails" to "过滤器隐私"
        )

        fun normalizeType(raw: String?): String {
            val cleaned = raw?.trim()?.lowercase(Locale.ROOT).orEmpty()
            return when (cleaned) {
                "", "all", "全部" -> ""
                "newuser", "newusers", "新用户" -> "newusers"
                "上传" -> "upload"
                "删除" -> "delete"
                "移动" -> "move"
                "保护" -> "protect"
                "封禁" -> "block"
                "权限", "用户权限" -> "rights"
                "创建" -> "create"
                "巡查" -> "patrol"
                else -> cleaned
            }
        }

        fun labelForType(apiType: String): String =
            LABEL_MAP[apiType.trim().lowercase(Locale.ROOT)] ?: apiType.ifBlank { "日志" }
    }
}

@Immutable
data class SpecialLogFilter(
    val type: String = "",
    val user: String = "",
    val title: String = "",
    val namespaceId: Int? = null
) {
    val activeFilterCount: Int
        get() = listOf(
            user.isNotBlank(),
            title.isNotBlank(),
            namespaceId != null
        ).count { it }
}

@Immutable
data class SpecialLogItem(
    val logId: Long,
    val type: String,
    val action: String,
    val namespace: Int,
    val title: String,
    val pageId: Int = 0,
    val user: String = "",
    val userId: Int = 0,
    val timestampIso: String = "",
    val comment: String = "",
    val actionSummary: String = "",
    val moveTargetTitle: String? = null,
    val isUserHidden: Boolean = false,
    val isCommentHidden: Boolean = false
)

@Immutable
data class SpecialLogPage(
    val items: List<SpecialLogItem> = emptyList(),
    val nextContinue: String? = null
)
