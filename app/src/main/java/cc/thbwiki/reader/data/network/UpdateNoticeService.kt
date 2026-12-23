package cc.thbwiki.reader.data.network

import cc.thbwiki.reader.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

@Serializable
data class AppUpdateNotice(
    val enabled: Boolean = false,
    val id: String = "",
    val versionName: String = "",
    val versionCode: Int = 0,
    val title: String = "",
    val message: String = "",
    val downloadUrl: String = "",
    val force: Boolean = false,
    val publishedAt: String = ""
)

object UpdateNoticeService {
    private const val ENDPOINT = "https://app.astrolib.cloud/thbwiki/update.json"

    private val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
    }

    private val client = OkHttpClient.Builder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(6, TimeUnit.SECONDS)
        .build()

    suspend fun fetchLatestNotice(): AppUpdateNotice? = withContext(Dispatchers.IO) {
        if (!BuildConfig.SELF_UPDATE_ENABLED) return@withContext null
        runCatching {
            val req = Request.Builder()
                .url(ENDPOINT)
                .header("Cache-Control", "no-cache")
                .header("User-Agent", ThbWikiSiteConfig.USER_AGENT)
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val body = resp.body?.string()?.trim().orEmpty()
                if (body.isBlank()) return@use null
                json.decodeFromString<AppUpdateNotice>(body)
            }
        }.getOrNull()
    }

    /**
     * Strict version gate before showing the in-app update sheet.
     * Ensures same-version, older-version, or versionless notices are never pushed
     * (even when `force = true`), so only genuinely newer builds trigger a prompt.
     */
    fun shouldShowUpdate(
        notice: AppUpdateNotice,
        currentVersionCode: Int,
        currentVersionName: String
    ): Boolean {
        if (!notice.enabled) return false
        if (notice.id.isBlank()) return false
        if (notice.title.isBlank() && notice.message.isBlank()) return false

        val remoteSemVer = parseSemVer(notice.versionName)
        val localSemVer = parseSemVer(currentVersionName)

        if (notice.versionCode > 0) {
            if (notice.versionCode <= currentVersionCode) return false
            if (remoteSemVer != null && localSemVer != null && compareSemVer(remoteSemVer, localSemVer) <= 0) {
                return false
            }
            return true
        }

        // Fallback when versionCode is omitted (<= 0): require a strictly newer semantic version.
        return remoteSemVer != null && localSemVer != null && compareSemVer(remoteSemVer, localSemVer) > 0
    }

    internal fun parseSemVer(raw: String): List<Int>? {
        val cleaned = raw.trim()
            .removePrefix("v")
            .removePrefix("V")
            .substringBefore("-")
            .substringBefore("+")
            .trim()
        if (cleaned.isBlank()) return null
        val parts = cleaned.split(".")
        if (parts.isEmpty()) return null
        val nums = parts.map { it.toIntOrNull() ?: return null }
        return if (nums.any { it < 0 }) null else nums
    }

    internal fun compareSemVer(remote: List<Int>, local: List<Int>): Int {
        val len = maxOf(remote.size, local.size)
        for (i in 0 until len) {
            val r = remote.getOrElse(i) { 0 }
            val l = local.getOrElse(i) { 0 }
            if (r != l) return r.compareTo(l)
        }
        return 0
    }
}
