package cc.thbwiki.reader.data.editor

import androidx.compose.runtime.Immutable
import kotlinx.serialization.Serializable

@Immutable
@Serializable
data class ParserFunctionDocExample(
    val code: String,
    val description: String = ""
)

@Immutable
@Serializable
data class ParserFunctionDocEntry(
    val canonicalName: String,
    val hasHashPrefix: Boolean = true,
    val extension: String = "",
    val summary: String = "",
    val syntax: String = "",
    val paramLabels: List<String> = emptyList(),
    val notes: List<String> = emptyList(),
    val examples: List<ParserFunctionDocExample> = emptyList(),
    val docTitle: String = DEFAULT_DOC_TITLE,
    val anchor: String = canonicalName,
    val aliases: List<String> = emptyList(),
    val sectionHtml: String = ""
) {
    val displayName: String
        get() = if (hasHashPrefix) "#$canonicalName" else canonicalName

    val fullHelpTarget: String
        get() = if (anchor.isNotBlank()) "$docTitle#$anchor" else docTitle

    companion object {
        const val DEFAULT_DOC_TITLE = "帮助:解析函数"
    }
}

@Immutable
@Serializable
data class CachedParserFunctionDocBundle(
    val schemaVersion: Int = CURRENT_SCHEMA_VERSION,
    val sourceTitle: String = ParserFunctionDocEntry.DEFAULT_DOC_TITLE,
    val revId: Long = 0L,
    val revTimestamp: String = "",
    val subPageRevIds: Map<String, Long> = emptyMap(),
    val fetchedAtMs: Long = 0L,
    val entries: List<ParserFunctionDocEntry> = emptyList()
) {
    companion object {
        const val CURRENT_SCHEMA_VERSION = 2
    }
}

@Immutable
data class ParserFunctionDocStatus(
    val isLoading: Boolean = false,
    val isCheckingUpdate: Boolean = false,
    val cachedBundle: CachedParserFunctionDocBundle? = null,
    val remoteRevId: Long? = null,
    val remoteRevTimestamp: String? = null,
    val updateAvailable: Boolean = false,
    val lastCheckMs: Long = 0L,
    val errorMessage: String? = null
) {
    val isCached: Boolean get() = cachedBundle != null && cachedBundle.entries.isNotEmpty()
    val entryCount: Int get() = cachedBundle?.entries?.size ?: 0
}

@Immutable
data class ActiveParserFunctionContext(
    val rawName: String,
    val normalizedName: String,
    val hasHashPrefix: Boolean,
    val activeArgIndex: Int,
    val openOffset: Int,
    val closeOffset: Int,
    val docEntry: ParserFunctionDocEntry? = null
) {
    val displayName: String
        get() = if (hasHashPrefix && !rawName.startsWith("#")) "#$rawName" else rawName
}
