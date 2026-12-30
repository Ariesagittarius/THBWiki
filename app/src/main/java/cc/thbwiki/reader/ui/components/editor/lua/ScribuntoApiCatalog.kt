package cc.thbwiki.reader.ui.components.editor.lua

import androidx.compose.runtime.Immutable

@Immutable
data class ScribuntoApiEntry(
    val symbol: String,
    val signature: String,
    val summary: String,
    val insertText: String,
    val kind: String // "mw" | "frame" | "lua" | "local" | "export"
)

/**
 * Built-in MediaWiki Scribunto & THBWiki Lua API completion & signature catalog.
 * Concise Google-translated style descriptions.
 */
object ScribuntoApiCatalog {

    val entries: List<ScribuntoApiEntry> = listOf(
        // mw core
        ScribuntoApiEntry("mw.getCurrentFrame", "mw.getCurrentFrame()", "获取当前调用帧", "mw.getCurrentFrame()", "mw"),
        ScribuntoApiEntry("mw.loadData", "mw.loadData(module)", "只读加载数据模块（带缓存）", "mw.loadData('Module:')", "mw"),
        ScribuntoApiEntry("mw.log", "mw.log(...)", "向调试台输出日志", "mw.log()", "mw"),
        ScribuntoApiEntry("mw.logObject", "mw.logObject(obj, prefix)", "格式化输出表结构到调试台", "mw.logObject()", "mw"),
        ScribuntoApiEntry("mw.dumpObject", "mw.dumpObject(obj)", "返回对象的字符串表示", "mw.dumpObject()", "mw"),
        ScribuntoApiEntry("mw.clone", "mw.clone(value)", "深拷贝表或值", "mw.clone()", "mw"),
        ScribuntoApiEntry("mw.isSubsting", "mw.isSubsting()", "检查是否正在替换引用", "mw.isSubsting()", "mw"),
        // mw.html
        ScribuntoApiEntry("mw.html.create", "mw.html.create(tagName, args)", "创建 HTML 节点构建器", "mw.html.create('div')", "mw"),
        // mw.title
        ScribuntoApiEntry("mw.title.getCurrentTitle", "mw.title.getCurrentTitle()", "获取当前页面标题对象", "mw.title.getCurrentTitle()", "mw"),
        ScribuntoApiEntry("mw.title.new", "mw.title.new(text, namespace)", "按标题创建页面对象（高开销）", "mw.title.new('')", "mw"),
        // mw.text
        ScribuntoApiEntry("mw.text.trim", "mw.text.trim(s, charset)", "去除首尾空白字符", "mw.text.trim()", "mw"),
        ScribuntoApiEntry("mw.text.split", "mw.text.split(s, pattern, plain)", "按分隔符拆分字符串", "mw.text.split(, ',')", "mw"),
        ScribuntoApiEntry("mw.text.jsonDecode", "mw.text.jsonDecode(s, flags)", "将 JSON 字符串解析为表", "mw.text.jsonDecode()", "mw"),
        ScribuntoApiEntry("mw.text.jsonEncode", "mw.text.jsonEncode(value, flags)", "将值编码为 JSON 字符串", "mw.text.jsonEncode()", "mw"),
        ScribuntoApiEntry("mw.text.encode", "mw.text.encode(s)", "转义 HTML 实体", "mw.text.encode()", "mw"),
        ScribuntoApiEntry("mw.text.nowiki", "mw.text.nowiki(s)", "转义 Wikitext 特殊字符", "mw.text.nowiki()", "mw"),
        // mw.ustring
        ScribuntoApiEntry("mw.ustring.gsub", "mw.ustring.gsub(s, pattern, repl, n)", "UTF-8 模式替换", "mw.ustring.gsub(, '', '')", "mw"),
        ScribuntoApiEntry("mw.ustring.match", "mw.ustring.match(s, pattern, init)", "UTF-8 模式匹配", "mw.ustring.match(, '')", "mw"),
        ScribuntoApiEntry("mw.ustring.find", "mw.ustring.find(s, pattern, init, plain)", "UTF-8 查找位置", "mw.ustring.find(, '')", "mw"),
        ScribuntoApiEntry("mw.ustring.len", "mw.ustring.len(s)", "获取 UTF-8 字符长度", "mw.ustring.len()", "mw"),
        ScribuntoApiEntry("mw.ustring.sub", "mw.ustring.sub(s, i, j)", "截取 UTF-8 子串", "mw.ustring.sub(, 1)", "mw"),
        // mw.uri
        ScribuntoApiEntry("mw.uri.encode", "mw.uri.encode(s, enctype)", "URL 编码字符串", "mw.uri.encode()", "mw"),
        ScribuntoApiEntry("mw.uri.fullUrl", "mw.uri.fullUrl(page, query)", "生成完整页面链接", "mw.uri.fullUrl('')", "mw"),
        // THBWiki extensions (SMW / VariablesLua)
        ScribuntoApiEntry("mw.smw.ask", "mw.smw.ask(query)", "执行 SMW 语义查询", "mw.smw.ask()", "mw"),
        ScribuntoApiEntry("mw.smw.getQueryResult", "mw.smw.getQueryResult(query)", "获取完整 SMW 查询结果", "mw.smw.getQueryResult()", "mw"),
        ScribuntoApiEntry("mw.ext.VariablesLua.var", "mw.ext.VariablesLua.var(name, default)", "读取页面变量", "mw.ext.VariablesLua.var('')", "mw"),
        ScribuntoApiEntry("mw.ext.VariablesLua.vardefine", "mw.ext.VariablesLua.vardefine(name, value)", "设置页面变量", "mw.ext.VariablesLua.vardefine('', '')", "mw"),
        // frame methods
        ScribuntoApiEntry("frame.args", "frame.args[key]", "读取当前调用参数", "frame.args['']", "frame"),
        ScribuntoApiEntry("frame:getParent", "frame:getParent()", "获取父模板调用帧", "frame:getParent()", "frame"),
        ScribuntoApiEntry("frame:getTitle", "frame:getTitle()", "获取当前模板/模块标题", "frame:getTitle()", "frame"),
        ScribuntoApiEntry("frame:expandTemplate", "frame:expandTemplate{ title = ..., args = ... }", "展开指定模板", "frame:expandTemplate{ title = '', args = {} }", "frame"),
        ScribuntoApiEntry("frame:callParserFunction", "frame:callParserFunction(name, args)", "调用解析函数", "frame:callParserFunction('', {})", "frame"),
        ScribuntoApiEntry("frame:preprocess", "frame:preprocess(text)", "预处理 Wikitext", "frame:preprocess('')", "frame"),
        ScribuntoApiEntry("frame:extensionTag", "frame:extensionTag(name, content, args)", "渲染扩展标签", "frame:extensionTag('', '')", "frame"),
        ScribuntoApiEntry("frame:newChild", "frame:newChild{ title = ..., args = ... }", "创建模拟子帧", "frame:newChild{ title = '', args = {} }", "frame"),
        // Lua 5.1 stdlib
        ScribuntoApiEntry("require", "require('Module:Name')", "加载其他 Lua 模块", "require('Module:')", "lua"),
        ScribuntoApiEntry("table.insert", "table.insert(list, [pos,] value)", "向表插入元素", "table.insert(, )", "lua"),
        ScribuntoApiEntry("table.concat", "table.concat(list, sep, i, j)", "拼接表内字符串", "table.concat(, '')", "lua"),
        ScribuntoApiEntry("table.sort", "table.sort(list, comp)", "对表排序", "table.sort()", "lua"),
        ScribuntoApiEntry("string.format", "string.format(fmt, ...)", "格式化字符串", "string.format('', )", "lua"),
        ScribuntoApiEntry("pairs", "pairs(t)", "遍历表全部键值", "pairs()", "lua"),
        ScribuntoApiEntry("ipairs", "ipairs(t)", "按序遍历数组部分", "ipairs()", "lua"),
        ScribuntoApiEntry("tonumber", "tonumber(e, base)", "转换为数字", "tonumber()", "lua"),
        ScribuntoApiEntry("tostring", "tostring(e)", "转换为字符串", "tostring()", "lua"),
        ScribuntoApiEntry("pcall", "pcall(f, ...)", "受保护调用并捕获异常", "pcall()", "lua")
    )

    /**
     * Extracts the active Lua identifier/member prefix right before [cursorOffset]
     * (e.g., `mw.te`, `frame:exp`, `loc`) and returns matching Scribunto API + AST symbols.
     */
    fun suggestForCursor(
        source: String,
        cursorOffset: Int,
        localSymbols: List<String>,
        exportedFunctions: List<String>,
        exportTableName: String?
    ): Pair<Int, List<ScribuntoApiEntry>> {
        val safeCursor = cursorOffset.coerceIn(0, source.length)
        var start = safeCursor
        while (start > 0) {
            val ch = source[start - 1]
            if (ch.isLetterOrDigit() || ch == '_' || ch == '.' || ch == ':') {
                start--
            } else {
                break
            }
        }
        val prefix = source.substring(start, safeCursor)
        if (prefix.length < 2) return start to emptyList()
        val lower = prefix.lowercase()

        val dynamicEntries = buildList {
            val tbl = exportTableName ?: "p"
            for (fn in exportedFunctions) {
                add(
                    ScribuntoApiEntry(
                        symbol = "$tbl.$fn",
                        signature = "$tbl.$fn(frame)",
                        summary = "模块导出函数",
                        insertText = "$tbl.$fn(",
                        kind = "export"
                    )
                )
            }
            for (sym in localSymbols) {
                add(
                    ScribuntoApiEntry(
                        symbol = sym,
                        signature = "local $sym",
                        summary = "局部变量",
                        insertText = sym,
                        kind = "local"
                    )
                )
            }
        }

        val matches = (dynamicEntries + entries)
            .filter { it.symbol.lowercase().startsWith(lower) || it.symbol.lowercase().contains(lower) }
            .sortedByDescending { it.symbol.lowercase().startsWith(lower) }
            .distinctBy { it.symbol }
            .take(8)

        return start to matches
    }
}
