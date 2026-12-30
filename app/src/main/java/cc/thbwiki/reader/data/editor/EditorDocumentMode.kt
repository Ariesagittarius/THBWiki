package cc.thbwiki.reader.data.editor

/**
 * Document mode separating Wikitext, Scribunto Lua (`NS 828`), and JSON data pages.
 * Keeps language lexing, linting, accessory bars, and secondary panes strictly isolated.
 */
enum class EditorDocumentMode {
    WIKITEXT,
    SCRIBUNTO_LUA,
    JSON;

    companion object {
        private val MODULE_NS_PREFIX = Regex("""^(?:模块|Module)\s*:""", RegexOption.IGNORE_CASE)
        private val NON_LUA_SUBPAGE_SUFFIX = Regex(
            """(?:/(?:doc|说明|文档|sandbox/doc|testcases|测试|样式)|\.(?:css|json|js))$""",
            RegexOption.IGNORE_CASE
        )

        fun resolve(title: String, contentModel: String? = null): EditorDocumentMode {
            val normalizedModel = contentModel?.trim()
            if (!normalizedModel.isNullOrEmpty()) {
                return when {
                    normalizedModel.equals("Scribunto", ignoreCase = true) -> SCRIBUNTO_LUA
                    normalizedModel.equals("json", ignoreCase = true) ||
                        normalizedModel.contains("json", ignoreCase = true) -> JSON
                    else -> WIKITEXT
                }
            }
            val cleanTitle = title.trim()
            if (cleanTitle.endsWith(".json", ignoreCase = true)) {
                return JSON
            }
            if (MODULE_NS_PREFIX.containsMatchIn(cleanTitle) && !NON_LUA_SUBPAGE_SUFFIX.containsMatchIn(cleanTitle)) {
                return SCRIBUNTO_LUA
            }
            return WIKITEXT
        }
    }
}
