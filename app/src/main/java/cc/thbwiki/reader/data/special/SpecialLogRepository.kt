package cc.thbwiki.reader.data.special

import cc.thbwiki.reader.data.model.WikiRevisionFormatters
import cc.thbwiki.reader.data.model.WikiUserGroupCatalog
import cc.thbwiki.reader.data.model.WikiUserIdentity
import cc.thbwiki.reader.data.network.MediaWikiApiException
import cc.thbwiki.reader.data.network.ThbWikiApiClient
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import java.util.Locale

/**
 * Domain repository & pure formatter for `特殊:日志` (`action=query&list=logevents`).
 */
class SpecialLogRepository(
    private val apiClient: ThbWikiApiClient
) {

    suspend fun fetchLogs(
        filter: SpecialLogFilter = SpecialLogFilter(),
        continueToken: String? = null,
        limit: Int = 40
    ): SpecialLogPage {
        val params = buildLogEventsParams(
            filter = filter,
            continueToken = continueToken,
            limit = limit
        )
        val root = apiClient.getJson(params = params, bypassCache = true)
        val err = root["error"]?.jsonObject
        if (err != null) {
            val code = err["code"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val info = err["info"]?.jsonPrimitive?.contentOrNull.orEmpty()
            throw MediaWikiApiException(
                code = code.ifBlank { "api_error" },
                info = info.ifBlank { "获取站点日志失败" }
            )
        }
        return parseLogEventsJson(root)
    }

    companion object {

        fun buildLogEventsParams(
            filter: SpecialLogFilter,
            continueToken: String? = null,
            limit: Int = 40
        ): Map<String, String> = buildMap {
            put("action", "query")
            put("list", "logevents")
            put("leprop", "ids|title|type|user|userid|timestamp|comment|parsedcomment|details")
            put("lelimit", limit.coerceIn(1, 100).toString())

            val normType = WikiLogTypeFilter.normalizeType(filter.type)
            if (normType.isNotEmpty()) {
                put("letype", normType)
            }
            val cleanUser = WikiUserIdentity.normalizeUsername(filter.user)
            if (cleanUser.isNotEmpty()) {
                put("leuser", cleanUser)
            }
            val cleanTitle = filter.title.trim()
            if (cleanTitle.isNotEmpty()) {
                put("letitle", cleanTitle)
            }
            if (filter.namespaceId != null && filter.namespaceId >= 0) {
                put("lenamespace", filter.namespaceId.toString())
            }
            if (!continueToken.isNullOrBlank()) {
                put("lecontinue", continueToken)
            }
        }

        /**
         * Pure JVM-testable parser for `action=query&list=logevents` JSON (`formatversion=2`).
         */
        fun parseLogEventsJson(root: JsonObject): SpecialLogPage {
            val arr = root["query"]?.jsonObject?.get("logevents") as? JsonArray
                ?: return SpecialLogPage()
            val items = arr.mapNotNull { elem ->
                val obj = elem as? JsonObject ?: return@mapNotNull null
                val logId = obj["logid"]?.jsonPrimitive?.longOrNull ?: return@mapNotNull null
                val type = obj["type"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                val action = obj["action"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                val ns = obj["ns"]?.jsonPrimitive?.intOrNull ?: 0
                val title = obj["title"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                val pageId = obj["pageid"]?.jsonPrimitive?.intOrNull ?: 0
                val userHidden = obj["userhidden"]?.jsonPrimitive?.booleanOrNull == true
                val commentHidden = obj["commenthidden"]?.jsonPrimitive?.booleanOrNull == true
                val user = if (userHidden) "" else obj["user"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                val userId = obj["userid"]?.jsonPrimitive?.intOrNull ?: 0
                val timestampIso = obj["timestamp"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                val rawComment = if (commentHidden) "" else obj["comment"]?.jsonPrimitive?.contentOrNull.orEmpty()
                val parsedComment = if (commentHidden) "" else obj["parsedcomment"]?.jsonPrimitive?.contentOrNull.orEmpty()
                val effectiveComment = rawComment.ifBlank {
                    WikiRevisionFormatters.extractPlainSummary(parsedComment)
                }
                val paramsObj = obj["params"] as? JsonObject
                val moveTarget = if (type.equals("move", ignoreCase = true)) {
                    paramsObj?.get("target_title")?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
                } else {
                    null
                }
                val summary = formatActionSummary(
                    type = type,
                    action = action,
                    params = paramsObj
                )

                SpecialLogItem(
                    logId = logId,
                    type = type,
                    action = action,
                    namespace = ns,
                    title = title,
                    pageId = pageId,
                    user = user,
                    userId = userId,
                    timestampIso = timestampIso,
                    comment = effectiveComment,
                    actionSummary = summary,
                    moveTargetTitle = moveTarget,
                    isUserHidden = userHidden,
                    isCommentHidden = commentHidden
                )
            }
            val next = root["continue"]?.jsonObject
                ?.get("lecontinue")?.jsonPrimitive?.contentOrNull
                ?.takeIf { it.isNotBlank() }
            return SpecialLogPage(items = items, nextContinue = next)
        }

        /**
         * Translates raw MediaWiki log `type`, `action`, and `params` into a concise Chinese sentence.
         */
        fun formatActionSummary(
            type: String,
            action: String,
            params: JsonObject?
        ): String {
            val t = type.trim().lowercase(Locale.ROOT)
            val a = action.trim().lowercase(Locale.ROOT)
            return when (t) {
                "upload" -> when (a) {
                    "overwrite" -> "覆盖上传了文件的新版本"
                    "revert" -> "回退了文件至历史版本"
                    else -> "上传了新文件"
                }

                "create" -> "创建了新页面"

                "delete" -> when (a) {
                    "restore" -> "还原了已删除的页面"
                    "revision" -> "变更了修订版本的可见性"
                    "event" -> "变更了日志条目的可见性"
                    else -> "删除了页面"
                }

                "move" -> {
                    val target = params?.get("target_title")?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                    val suppressRedirect = params?.get("suppressredirect")?.jsonPrimitive?.booleanOrNull == true
                    val base = if (target.isNotEmpty()) {
                        "移动页面至「$target」"
                    } else {
                        "移动了页面"
                    }
                    if (suppressRedirect) "$base（不留重定向）" else base
                }

                "protect" -> when (a) {
                    "unprotect" -> "解除了页面保护"
                    "move_prot" -> "同步移动了保护设置"
                    else -> {
                        val verb = if (a == "modify") "修改了保护级别" else "保护了页面"
                        val details = formatProtectDetails(params)
                        if (details.isNotBlank()) "$verb：$details" else verb
                    }
                }

                "block" -> when (a) {
                    "unblock" -> "解除了用户封禁"
                    else -> {
                        val verb = if (a == "reblock") "调整了封禁参数" else "封禁了用户"
                        val duration = formatBlockDuration(params?.get("duration")?.jsonPrimitive?.contentOrNull)
                        val flags = (params?.get("flags") as? JsonArray)
                            ?.mapNotNull { it.jsonPrimitive.contentOrNull?.let(::localizeBlockFlag) }
                            .orEmpty()
                        buildString {
                            append(verb)
                            if (duration.isNotBlank()) append("（$duration")
                            if (flags.isNotEmpty()) {
                                if (duration.isNotBlank()) append(" · ") else append("（")
                                append(flags.joinToString("、"))
                            }
                            if (duration.isNotBlank() || flags.isNotEmpty()) append("）")
                        }
                    }
                }

                "rights" -> {
                    val oldGroups = extractGroupLabels(params?.get("oldgroups") as? JsonArray)
                    val newGroups = extractGroupLabels(params?.get("newgroups") as? JsonArray)
                    val fromText = if (oldGroups.isEmpty()) "（无）" else oldGroups.joinToString("、")
                    val toText = if (newGroups.isEmpty()) "（无）" else newGroups.joinToString("、")
                    "变更用户组：$fromText → $toText"
                }

                "newusers" -> when (a) {
                    "create2" -> "代为创建了新用户账号"
                    "autocreate" -> "自动创建了用户账号"
                    "byemail" -> "通过邮件创建了新账号"
                    else -> "注册了新账号"
                }

                "patrol" -> if (a == "autopatrol") "自动巡查了修订" else "标记修订为已巡查"

                "comments" -> when (a) {
                    "delete" -> "删除了一条页面评论"
                    else -> "执行了评论管理操作（$a）"
                }

                "avatar" -> "更新了用户头像"
                "profile" -> "更新了个人资料"
                "maptable" -> "更新了表格映射方案"
                "merge" -> "合并了页面修订历史"
                "import" -> "导入了页面数据"
                "smw" -> "更新了语义维基数据"
                "abusefilter" -> "修改了防滥用过滤器规则"
                else -> {
                    val typeLabel = WikiLogTypeFilter.labelForType(t)
                    if (a.isNotBlank() && a != t) "$typeLabel · $a" else typeLabel
                }
            }
        }

        private fun formatProtectDetails(params: JsonObject?): String {
            if (params == null) return ""
            val detailsArr = params["details"] as? JsonArray
            if (detailsArr != null && detailsArr.isNotEmpty()) {
                return detailsArr.mapNotNull { elem ->
                    val d = elem as? JsonObject ?: return@mapNotNull null
                    val pType = when (d["type"]?.jsonPrimitive?.contentOrNull?.lowercase(Locale.ROOT)) {
                        "edit" -> "编辑"
                        "move" -> "移动"
                        "create" -> "创建"
                        "upload" -> "上传"
                        else -> d["type"]?.jsonPrimitive?.contentOrNull.orEmpty()
                    }
                    val level = when (d["level"]?.jsonPrimitive?.contentOrNull?.lowercase(Locale.ROOT)) {
                        "sysop" -> "仅管理姬"
                        "autoconfirmed", "confirmed" -> "确认用户"
                        "textop" -> "词条管理姬"
                        else -> d["level"]?.jsonPrimitive?.contentOrNull.orEmpty()
                    }
                    if (pType.isNotBlank() && level.isNotBlank()) "$pType=$level" else null
                }.joinToString(" · ")
            }
            return params["description"]?.jsonPrimitive?.contentOrNull
                ?.replace('\u200E', ' ')
                ?.trim()
                ?.take(80)
                .orEmpty()
        }

        private fun formatBlockDuration(raw: String?): String {
            val d = raw?.trim().orEmpty()
            return when (d.lowercase(Locale.ROOT)) {
                "", "indefinite", "infinity", "infinite" -> if (d.isEmpty()) "" else "无限期"
                else -> d
            }
        }

        private fun localizeBlockFlag(flag: String): String = when (flag.trim().lowercase(Locale.ROOT)) {
            "nocreate" -> "禁注册"
            "noemail" -> "禁邮件"
            "nousertalk" -> "禁讨论页"
            "anononly" -> "仅匿名"
            "autoblock" -> "自动封禁"
            else -> flag
        }

        private fun extractGroupLabels(arr: JsonArray?): List<String> {
            if (arr == null) return emptyList()
            return arr.mapNotNull { elem ->
                val raw = elem.jsonPrimitive.contentOrNull?.trim().orEmpty()
                if (raw.isEmpty()) null else WikiUserGroupCatalog.resolveGroupMeta(raw).first
            }
        }
    }
}
