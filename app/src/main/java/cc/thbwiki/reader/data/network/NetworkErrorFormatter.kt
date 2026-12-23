package cc.thbwiki.reader.data.network

import androidx.compose.runtime.Immutable
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.serialization.SerializationException
import java.io.IOException
import java.net.ConnectException
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException

@Immutable
data class FriendlyRequestError(
    val title: String,
    val reason: String,
    val hint: String
) {
    fun toCompactMessage(): String = "$title：$reason"
}

/**
 * Classifies network, HTTP, TLS, timeout, and MediaWiki API exceptions into clear,
 * user-actionable Chinese diagnostics instead of opaque raw exception messages.
 */
object NetworkErrorFormatter {

    private val httpCodeRegex = Regex("""\bHTTP\s+(\d{3})\b""", RegexOption.IGNORE_CASE)

    fun format(throwable: Throwable, targetLabel: String = "内容"): FriendlyRequestError {
        val root = unwrapCause(throwable)
        val rawMsg = (root.message ?: throwable.message).orEmpty().trim()
        val httpCode = httpCodeRegex.find(rawMsg)?.groupValues?.getOrNull(1)?.toIntOrNull()

        return when {
            root is SocketTimeoutException || root is TimeoutCancellationException ||
                rawMsg.contains("timeout", ignoreCase = true) ||
                rawMsg.contains("timed out", ignoreCase = true) -> FriendlyRequestError(
                title = "请求超时",
                reason = "拉取${targetLabel}时连接 THBWiki 服务器超时（可能是网络波动、节点拥堵或该章节体积较大）。",
                hint = "可稍后点击刷新重试，或检查当前网络与代理节点状态。"
            )

            root is UnknownHostException -> FriendlyRequestError(
                title = "无法解析服务器地址",
                reason = "找不到 ${ThbWikiSiteConfig.PRIMARY_HOST} 的域名解析结果，设备可能处于离线状态或 DNS 异常。",
                hint = "请检查 Wi-Fi / 移动网络或 DNS 设置后重试。"
            )

            root is ConnectException -> FriendlyRequestError(
                title = "无法连接到服务器",
                reason = "与 THBWiki 建立网络连接时被拒绝或中断。",
                hint = "请检查网络环境或代理配置后重新尝试。"
            )

            root is SSLException -> FriendlyRequestError(
                title = "安全连接握手失败",
                reason = "与服务器进行 HTTPS / TLS 加密握手时出现异常。",
                hint = "请检查系统时间是否准确，或网络代理的证书配置。"
            )

            root is MediaWikiApiException && root.code.equals("missingtitle", ignoreCase = true) -> FriendlyRequestError(
                title = "未找到对应${targetLabel}",
                reason = "服务器（${ThbWikiSiteConfig.PRIMARY_HOST}）返回页面不存在，可能已被移动或删除。",
                hint = "可尝试刷新页面或通过搜索确认最新词条名。"
            )

            root is MediaWikiApiException && root.code.equals("ratelimited", ignoreCase = true) -> FriendlyRequestError(
                title = "请求过于频繁",
                reason = "短时间内请求过多，触发了服务器（${ThbWikiSiteConfig.PRIMARY_HOST}）的限流保护。",
                hint = "请稍等 3～5 秒后再点击刷新。"
            )

            root is MediaWikiApiException && root.code.startsWith("internal_api_error", ignoreCase = true) -> FriendlyRequestError(
                title = "服务端扩展渲染异常",
                reason = "${ThbWikiSiteConfig.PRIMARY_HOST} 解析该词条时触发了服务端内部异常（${root.info.take(96)}）。",
                hint = "这通常是服务端 MediaWiki 或扩展（如 SRF 图表）兼容问题所致，可稍后重试。"
            )

            root is MediaWikiApiException -> FriendlyRequestError(
                title = "站点接口返回错误 (${root.code})",
                reason = root.info.take(120).ifBlank { "服务器拒绝了本次${targetLabel}请求。" },
                hint = "请稍后重试或通过搜索确认词条名称。"
            )

            httpCode == 403 -> FriendlyRequestError(
                title = "访问受限 (HTTP 403)",
                reason = "服务器或网关（${ThbWikiSiteConfig.PRIMARY_HOST}）拦截了本次${targetLabel}请求，可能触发了安全校验。",
                hint = "请稍后重试，或切换网络节点后再试。"
            )

            httpCode == 429 || rawMsg.contains("ratelimited", ignoreCase = true) -> FriendlyRequestError(
                title = "请求过于频繁 (HTTP 429)",
                reason = "短时间内请求过多，触发了 THBWiki 服务器的限流保护。",
                hint = "请稍等 3～5 秒后再点击刷新。"
            )

            httpCode == 404 || rawMsg.contains("missingtitle", ignoreCase = true) -> FriendlyRequestError(
                title = "未找到对应${targetLabel}",
                reason = "THBWiki 服务器返回页面或章节不存在，可能已被移动或删除。",
                hint = "可尝试刷新页面或通过搜索确认最新词条名。"
            )

            httpCode != null && httpCode in 500..599 -> FriendlyRequestError(
                title = "服务器暂时异常 (HTTP $httpCode)",
                reason = "THBWiki 服务端当前响应异常或正处于高负载/维护状态。",
                hint = "请稍候片刻后点击刷新重试。"
            )

            httpCode != null && httpCode in 400..499 -> FriendlyRequestError(
                title = "请求被拒绝 (HTTP $httpCode)",
                reason = "服务器拒绝了本次${targetLabel}请求${if (rawMsg.isNotBlank()) "（${rawMsg.take(80)}）" else ""}。",
                hint = "请稍后重试，若持续出现可切换网络环境。"
            )

            root is SocketException || root is IOException -> FriendlyRequestError(
                title = "网络传输中断",
                reason = "读取${targetLabel}数据时连接意外断开${if (rawMsg.isNotBlank()) "（${rawMsg.take(80)}）" else ""}。",
                hint = "请确认网络稳定后点击刷新重试。"
            )

            root is SerializationException -> FriendlyRequestError(
                title = "数据解析异常",
                reason = "服务器返回了非预期的响应格式，可能遇到了网关拦截页或临时故障。",
                hint = "请稍后点击刷新重新获取。"
            )

            else -> FriendlyRequestError(
                title = "${targetLabel}加载失败",
                reason = rawMsg.take(120).ifBlank { "发生了未预期的请求错误（${root.javaClass.simpleName}）。" },
                hint = "请点击下方按钮重新加载。"
            )
        }
    }

    private fun unwrapCause(t: Throwable): Throwable {
        var cur: Throwable = t
        var depth = 0
        while (cur.cause != null && cur.cause !== cur && depth < 6) {
            if (cur is SocketTimeoutException ||
                cur is UnknownHostException ||
                cur is ConnectException ||
                cur is SSLException ||
                cur is TimeoutCancellationException
            ) {
                return cur
            }
            cur = cur.cause!!
            depth++
        }
        return cur
    }
}
