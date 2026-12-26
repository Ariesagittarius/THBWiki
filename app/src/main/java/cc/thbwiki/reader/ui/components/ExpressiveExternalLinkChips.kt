package cc.thbwiki.reader.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.snap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Article
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.AlternateEmail
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Brush
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.ShoppingBag
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import cc.thbwiki.reader.data.model.InfoboxEndpoint
import cc.thbwiki.reader.data.model.InfoboxEndpointKind
import cc.thbwiki.reader.data.parser.templates.infobox.InfoboxSemanticRules
import cc.thbwiki.reader.ui.navigation.ThbWikiLinkRouter
import cc.thbwiki.reader.ui.theme.LocalThbReduceMotion

enum class ExternalLinkTone {
    PRIMARY,
    SECONDARY,
    TERTIARY
}

data class ParsedExternalLink(
    val url: String,
    val label: String,
    val icon: ImageVector,
    val tone: ExternalLinkTone,
    val internalWikiTarget: String? = null,
    val copyText: String = url,
    val isEmail: Boolean = false
)

data class ExternalLinkExtractionResult(
    val links: List<ParsedExternalLink>,
    val remainingText: String
) {
    val hasLinks: Boolean get() = links.isNotEmpty()
}

/**
 * Extracts and normalizes one or more URLs from SMW multi-value properties, Infobox fields,
 * or SocialProfile user fields into discrete, human-readable [ParsedExternalLink] items.
 */
object ExternalLinkExtractor {

    private val URL_REGEX = Regex(
        """https?://[^\s\u3000<>"'\[\]{}|\\^`，。；：、（）【】《》「」『』·]+""",
        RegexOption.IGNORE_CASE
    )
    private val TRAILING_PUNCT = charArrayOf('.', ',', ';', ':', '>', '，', '。', '；', '：', '）', '】', '、', '·', '」', '』', '》')

    fun extractFromValues(
        values: List<String>,
        fallbackUrl: String? = null
    ): ExternalLinkExtractionResult {
        val links = mutableListOf<ParsedExternalLink>()
        val seenUrls = LinkedHashSet<String>()
        val leftoverParts = mutableListOf<String>()

        for (rawEntry in values) {
            val entry = rawEntry.trim()
            if (entry.isEmpty()) continue
            val matches = URL_REGEX.findAll(entry).toList()
            if (matches.isEmpty()) {
                val standaloneEmail = InfoboxSemanticRules.extractEmail(entry)
                if (standaloneEmail != null) {
                    val mailtoKey = "mailto:${standaloneEmail.lowercase()}"
                    if (seenUrls.add(mailtoKey)) {
                        links += classifyEmail(standaloneEmail)
                    }
                } else {
                    leftoverParts += entry
                }
                continue
            }

            // Collect leading prose before the first URL if any
            val leading = cleanResidue(entry.substring(0, matches.first().range.first))
            if (leading.isNotEmpty() && !isNoiseSeparator(leading)) {
                leftoverParts += leading
            }

            for (i in matches.indices) {
                val match = matches[i]
                val cleanUrl = sanitizeUrl(match.value)
                val nextStart = if (i + 1 < matches.size) matches[i + 1].range.first else entry.length
                val afterText = cleanResidue(entry.substring(match.range.last + 1, nextStart))

                val note = if (afterText.isNotEmpty() && afterText.length <= 18 && !afterText.contains('\n')) {
                    afterText
                } else {
                    if (afterText.isNotEmpty()) leftoverParts += afterText
                    null
                }

                if (cleanUrl.isNotBlank() && seenUrls.add(cleanUrl)) {
                    links += classifyLink(cleanUrl, inlineNote = note)
                }
            }
        }

        val cleanFallback = fallbackUrl?.trim()?.let(::sanitizeUrl)
        if (!cleanFallback.isNullOrBlank()) {
            val fallbackEmail = InfoboxSemanticRules.extractEmail(cleanFallback)
            if (fallbackEmail != null) {
                val mailtoKey = "mailto:${fallbackEmail.lowercase()}"
                if (seenUrls.add(mailtoKey)) {
                    val fallbackNote = if (links.isEmpty() && leftoverParts.size == 1 && leftoverParts.first().length <= 18) {
                        leftoverParts.removeAt(0)
                    } else {
                        null
                    }
                    links += classifyEmail(fallbackEmail, preferredLabel = fallbackNote)
                }
            } else if ((cleanFallback.startsWith("http://", ignoreCase = true) || cleanFallback.startsWith("https://", ignoreCase = true)) &&
                seenUrls.add(cleanFallback)
            ) {
                val fallbackNote = if (links.isEmpty() && leftoverParts.size == 1 && leftoverParts.first().length <= 18) {
                    leftoverParts.removeAt(0)
                } else {
                    null
                }
                links += classifyLink(cleanFallback, inlineNote = fallbackNote)
            }
        }

        val remaining = leftoverParts
            .map(::cleanResidue)
            .filter { it.isNotBlank() && !isNoiseSeparator(it) }
            .joinToString(" · ")

        return ExternalLinkExtractionResult(
            links = links,
            remainingText = remaining
        )
    }

    private fun sanitizeUrl(raw: String): String {
        var s = raw.trim()
        while (s.isNotEmpty()) {
            val last = s.last()
            when {
                last in TRAILING_PUNCT -> s = s.dropLast(1)
                last == ')' && s.count { it == ')' } > s.count { it == '(' } -> s = s.dropLast(1)
                last == ']' && s.count { it == ']' } > s.count { it == '[' } -> s = s.dropLast(1)
                last == '}' && s.count { it == '}' } > s.count { it == '{' } -> s = s.dropLast(1)
                else -> break
            }
        }
        return s
    }

    private fun cleanResidue(raw: String): String {
        return raw.trim()
            .trim('·', '•', '|', '/', '-', '—', ',', '，', '、', ';', '；', '(', ')', '（', '）')
            .removePrefix("和")
            .removeSuffix("和")
            .trim()
    }

    private fun isNoiseSeparator(text: String): Boolean {
        return text.isBlank() || text == "和" || text == "与" || text == "及" || text == "&"
    }

    /**
     * Classifies a structured [InfoboxEndpoint] (URL or Email) into a render-ready [ParsedExternalLink].
     */
    fun fromEndpoint(endpoint: InfoboxEndpoint): ParsedExternalLink {
        val preferred = endpoint.label.trim().takeIf { it.isNotEmpty() }
        return when (endpoint.kind) {
            InfoboxEndpointKind.EMAIL -> classifyEmail(endpoint.target, preferredLabel = preferred)
            InfoboxEndpointKind.URL -> classifyUrl(endpoint.target, preferredLabel = preferred)
        }
    }

    /**
     * Converts a list of structured [InfoboxEndpoint]s into deduplicated [ParsedExternalLink] chips.
     */
    fun fromEndpoints(endpoints: List<InfoboxEndpoint>): List<ParsedExternalLink> {
        if (endpoints.isEmpty()) return emptyList()
        val seen = LinkedHashSet<String>()
        val result = mutableListOf<ParsedExternalLink>()
        for (ep in endpoints) {
            val parsed = fromEndpoint(ep)
            val dedupeKey = if (parsed.isEmail) parsed.url.lowercase() else parsed.url
            if (seen.add(dedupeKey)) {
                result += parsed
            }
        }
        return result
    }

    /**
     * Classifies an email address (plain or `mailto:`-prefixed) into a `mailto:` launch chip
     * whose long-press copies the pure email address.
     */
    fun classifyEmail(
        email: String,
        preferredLabel: String? = null
    ): ParsedExternalLink {
        val cleanEmail = InfoboxSemanticRules.extractEmail(email)
            ?: email.trim().removePrefix("mailto:").removePrefix("MAILTO:").substringBefore('?').trim()
        val label = preferredLabel?.trim()?.takeIf { it.isNotBlank() } ?: cleanEmail
        return ParsedExternalLink(
            url = "mailto:$cleanEmail",
            label = label,
            icon = Icons.Rounded.Email,
            tone = ExternalLinkTone.SECONDARY,
            copyText = cleanEmail,
            isEmail = true
        )
    }

    /**
     * Classifies a URL (or `mailto:` / email string) with an optional explicit [preferredLabel]
     * (e.g. left-column label from a nested Infobox table or anchor display text).
     * Explicit labels take display priority while still matching platform icon & tonal palette.
     */
    fun classifyUrl(
        url: String,
        preferredLabel: String? = null,
        inlineNote: String? = null
    ): ParsedExternalLink {
        val cleanTarget = sanitizeUrl(url)
        val detectedEmail = InfoboxSemanticRules.extractEmail(cleanTarget)
        if (detectedEmail != null) {
            return classifyEmail(detectedEmail, preferredLabel = preferredLabel)
        }
        return classifyLink(
            url = cleanTarget,
            inlineNote = inlineNote,
            preferredLabel = preferredLabel
        )
    }

    private fun classifyLink(
        url: String,
        inlineNote: String?,
        preferredLabel: String? = null
    ): ParsedExternalLink {
        val host = InfoboxSemanticRules.extractReadableHost(url)
        val segments = InfoboxSemanticRules.extractPathSegments(url)
        val explicitLabel = preferredLabel?.trim()?.takeIf {
            it.isNotBlank() && !InfoboxSemanticRules.isExternalUrlLabelRedundant(it, url)
        }

        // Check internal THBWiki route first
        val internalTarget = ThbWikiLinkRouter.extractTitleFromUrl(url)
            ?.takeIf { !ThbWikiLinkRouter.isSpecialPageTitle(it) }
        if (!internalTarget.isNullOrBlank()) {
            val label = explicitLabel
                ?: inlineNote?.takeIf { !it.equals("thbwiki", ignoreCase = true) }
                ?: internalTarget.substringAfterLast('/').ifBlank { internalTarget }
            return ParsedExternalLink(
                url = url,
                label = label,
                icon = Icons.Rounded.AutoAwesome,
                tone = ExternalLinkTone.PRIMARY,
                internalWikiTarget = internalTarget
            )
        }

        val (platformName, detail, icon, tone, redundantNotes) = when {
            host == "x.com" || host == "twitter.com" || host.endsWith(".twitter.com") -> {
                val handle = segments.firstOrNull()
                    ?.takeIf { it.isNotBlank() && it.lowercase() !in setOf("i", "intent", "search", "hashtag", "home", "explore", "share") }
                val sub = when {
                    handle != null && handle.length <= 20 -> "@$handle"
                    segments.any { it == "status" } -> "推文"
                    else -> null
                }
                PlatformSpec("X", sub, Icons.Rounded.AlternateEmail, ExternalLinkTone.SECONDARY, setOf("x", "twitter", "推特", "官推"))
            }

            host == "pixiv.net" || host.endsWith(".pixiv.net") -> {
                val sub = when {
                    segments.any { it == "artworks" } -> "作品"
                    segments.any { it == "users" } -> "画师"
                    segments.any { it == "novel" } -> "小说"
                    else -> null
                }
                PlatformSpec("Pixiv", sub, Icons.Rounded.Brush, ExternalLinkTone.SECONDARY, setOf("pixiv", "p站"))
            }

            host == "bilibili.com" || host.endsWith(".bilibili.com") || host == "b23.tv" -> {
                val sub = when {
                    host.startsWith("space.") -> "空间"
                    segments.any { it == "video" } -> "视频"
                    host.startsWith("live.") -> "直播"
                    else -> null
                }
                PlatformSpec("Bilibili", sub, Icons.Rounded.PlayCircle, ExternalLinkTone.SECONDARY, setOf("bilibili", "b站", "哔哩哔哩"))
            }

            host == "youtube.com" || host == "youtu.be" || host.endsWith(".youtube.com") -> {
                PlatformSpec("YouTube", null, Icons.Rounded.PlayCircle, ExternalLinkTone.SECONDARY, setOf("youtube", "油管", "yt"))
            }

            host == "nicovideo.jp" || host == "nico.ms" || host.endsWith(".nicovideo.jp") -> {
                PlatformSpec("Niconico", null, Icons.Rounded.PlayCircle, ExternalLinkTone.SECONDARY, setOf("niconico", "nico", "n站"))
            }

            host == "booth.pm" || host.endsWith(".booth.pm") -> {
                PlatformSpec("BOOTH", null, Icons.Rounded.ShoppingBag, ExternalLinkTone.TERTIARY, setOf("booth"))
            }

            host == "melonbooks.co.jp" || host.endsWith(".melonbooks.co.jp") || host == "melonbooks.com" -> {
                PlatformSpec("Melonbooks", null, Icons.Rounded.ShoppingBag, ExternalLinkTone.TERTIARY, setOf("melonbooks", "蜜瓜", "melon"))
            }

            host == "toranoana.jp" || host.endsWith(".toranoana.jp") -> {
                PlatformSpec("虎之穴", null, Icons.Rounded.ShoppingBag, ExternalLinkTone.TERTIARY, setOf("toranoana", "虎之穴", "虎穴"))
            }

            host == "dlsite.com" || host.endsWith(".dlsite.com") -> {
                PlatformSpec("DLsite", null, Icons.Rounded.ShoppingBag, ExternalLinkTone.TERTIARY, setOf("dlsite"))
            }

            host == "store.steampowered.com" || host == "steamcommunity.com" -> {
                PlatformSpec("Steam", null, Icons.Rounded.ShoppingBag, ExternalLinkTone.TERTIARY, setOf("steam"))
            }

            host == "fanbox.cc" || host.endsWith(".fanbox.cc") -> {
                PlatformSpec("FANBOX", null, Icons.Rounded.ShoppingBag, ExternalLinkTone.TERTIARY, setOf("fanbox"))
            }

            host == "alice-books.com" || host == "diverse.direct" || host == "akbh.jp" ||
                host == "akibaoo.com" || host == "grep-shop.com" -> {
                val cleanDomain = host.ifBlank { url.removePrefix("https://").removePrefix("http://").substringBefore('/') }
                PlatformSpec(cleanDomain, null, Icons.Rounded.ShoppingBag, ExternalLinkTone.TERTIARY, emptySet())
            }

            host == "bandcamp.com" || host.endsWith(".bandcamp.com") -> {
                PlatformSpec("Bandcamp", null, Icons.Rounded.MusicNote, ExternalLinkTone.TERTIARY, setOf("bandcamp"))
            }

            host == "soundcloud.com" || host.endsWith(".soundcloud.com") -> {
                PlatformSpec("SoundCloud", null, Icons.Rounded.MusicNote, ExternalLinkTone.TERTIARY, setOf("soundcloud"))
            }

            host == "spotify.com" || host.endsWith(".spotify.com") -> {
                PlatformSpec("Spotify", null, Icons.Rounded.MusicNote, ExternalLinkTone.TERTIARY, setOf("spotify"))
            }

            host == "music.apple.com" -> {
                PlatformSpec("Apple Music", null, Icons.Rounded.MusicNote, ExternalLinkTone.TERTIARY, setOf("apple music"))
            }

            host == "music.163.com" -> {
                PlatformSpec("网易云音乐", null, Icons.Rounded.MusicNote, ExternalLinkTone.TERTIARY, setOf("网易云", "网易云音乐"))
            }

            host == "github.com" || host.endsWith(".github.io") -> {
                val repoOrUser = if (host == "github.com") segments.firstOrNull()?.takeIf { it.length <= 18 } else null
                PlatformSpec("GitHub", repoOrUser, Icons.Rounded.Code, ExternalLinkTone.SECONDARY, setOf("github"))
            }

            host == "weibo.com" || host == "weibo.cn" -> {
                PlatformSpec("微博", null, Icons.Rounded.AlternateEmail, ExternalLinkTone.SECONDARY, setOf("weibo", "微博"))
            }

            host == "bsky.app" -> {
                PlatformSpec("Bluesky", null, Icons.Rounded.AlternateEmail, ExternalLinkTone.SECONDARY, setOf("bluesky", "bsky"))
            }

            host == "skeb.jp" -> {
                PlatformSpec("Skeb", null, Icons.Rounded.Brush, ExternalLinkTone.SECONDARY, setOf("skeb"))
            }

            host == "afdian.com" || host == "afdian.net" -> {
                PlatformSpec("爱发电", null, Icons.Rounded.ShoppingBag, ExternalLinkTone.TERTIARY, setOf("爱发电", "afdian"))
            }

            host.endsWith(".shinobi.jp") || host.endsWith(".fc2.com") || host.endsWith(".hatenablog.com") ||
                host.endsWith(".hatena.ne.jp") || host == "ameblo.jp" || host == "note.com" ||
                host.endsWith(".tumblr.com") || host.startsWith("blog.") -> {
                val cleanDomain = host.ifBlank {
                    url.removePrefix("https://").removePrefix("http://").substringBefore('/')
                }
                PlatformSpec(cleanDomain, null, Icons.AutoMirrored.Rounded.Article, ExternalLinkTone.PRIMARY, emptySet())
            }

            else -> {
                val cleanDomain = host.ifBlank {
                    url.removePrefix("https://").removePrefix("http://").substringBefore('/')
                }
                PlatformSpec(cleanDomain, null, Icons.Rounded.Public, ExternalLinkTone.PRIMARY, emptySet())
            }
        }

        val cleanedNote = inlineNote?.trim()?.takeIf { n ->
            n.isNotBlank() &&
                n.lowercase() !in redundantNotes &&
                !n.equals(platformName, ignoreCase = true)
        }

        val finalLabel = when {
            explicitLabel != null ->
                explicitLabel
            cleanedNote != null && tone == ExternalLinkTone.PRIMARY && !platformName.equals("THBWiki", ignoreCase = true) ->
                cleanedNote
            cleanedNote != null ->
                "$platformName · $cleanedNote"
            detail != null ->
                "$platformName · $detail"
            else ->
                platformName
        }

        return ParsedExternalLink(
            url = url,
            label = finalLabel,
            icon = icon,
            tone = tone
        )
    }

    private data class PlatformSpec(
        val name: String,
        val detail: String?,
        val icon: ImageVector,
        val tone: ExternalLinkTone,
        val redundantNotes: Set<String>
    )
}

/**
 * Material 3 Expressive discrete link-chip group for SMW properties, Infobox links, and UserProfile fields.
 *
 * - Each link is an independently tappable MD3E pill (fixes multi-URL rows always opening the first link).
 * - Long-pressing any chip copies the full original URL with haptic feedback + toast.
 * - Automatically collapses behind a spring-animated `+N 更多` pill when exceeding [maxCollapsedCount].
 */
@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
fun ExpressiveExternalLinkChipGroup(
    links: List<ParsedExternalLink>,
    onExternalLinkClick: (String) -> Unit,
    onWikiLinkClick: ((String) -> Unit)? = null,
    maxCollapsedCount: Int = 4,
    modifier: Modifier = Modifier
) {
    if (links.isEmpty()) return
    val reduceMotion = LocalThbReduceMotion.current
    var expanded by rememberSaveable(links.size) { mutableStateOf(false) }

    val canCollapse = links.size > maxCollapsedCount
    val visibleLinks = if (!canCollapse || expanded) links else links.take(maxCollapsedCount - 1)
    val hiddenCount = (links.size - visibleLinks.size).coerceAtLeast(0)

    FlowRow(
        modifier = modifier.animateContentSize(
            animationSpec = if (reduceMotion) snap() else MaterialTheme.motionScheme.fastSpatialSpec()
        ),
        horizontalArrangement = Arrangement.spacedBy(7.dp),
        verticalArrangement = Arrangement.spacedBy(7.dp),
        itemVerticalAlignment = Alignment.CenterVertically
    ) {
        visibleLinks.forEach { link ->
            ExpressiveExternalLinkChip(
                link = link,
                onExternalLinkClick = onExternalLinkClick,
                onWikiLinkClick = onWikiLinkClick
            )
        }

        if (canCollapse) {
            val toggleInteraction = remember { MutableInteractionSource() }
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHighest,
                border = BorderStroke(
                    0.75.dp,
                    MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
                ),
                modifier = Modifier
                    .expressivePressMotion(toggleInteraction, pressedScale = 0.95f)
                    .clip(RoundedCornerShape(12.dp))
                    .combinedClickable(
                        interactionSource = toggleInteraction,
                        indication = ripple(bounded = true),
                        role = Role.Button,
                        onClick = { expanded = !expanded }
                    )
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Text(
                        text = if (expanded) "收起" else "+$hiddenCount 更多",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Icon(
                        imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ExpressiveExternalLinkChip(
    link: ParsedExternalLink,
    onExternalLinkClick: (String) -> Unit,
    onWikiLinkClick: ((String) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    ExpressiveExternalLinkChip(
        link = link,
        onClick = {
            val internal = link.internalWikiTarget
            if (!internal.isNullOrBlank() && onWikiLinkClick != null) {
                onWikiLinkClick(internal)
            } else {
                onExternalLinkClick(link.url)
            }
        },
        onLongClick = {
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            cm?.setPrimaryClip(ClipData.newPlainText(link.label, link.copyText))
            val toastText = if (link.isEmail) {
                "已复制邮箱：${link.copyText}"
            } else {
                "已复制链接：${link.label}"
            }
            Toast.makeText(context, toastText, Toast.LENGTH_SHORT).show()
        },
        modifier = modifier
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ExpressiveExternalLinkChip(
    link: ParsedExternalLink,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interaction = remember(link.url, link.label) { MutableInteractionSource() }
    val (containerColor, contentColor, borderColor) = linkToneColors(link.tone)

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = containerColor,
        border = BorderStroke(0.75.dp, borderColor),
        modifier = modifier
            .expressivePressMotion(interaction, pressedScale = 0.95f)
            .clip(RoundedCornerShape(12.dp))
            .combinedClickable(
                interactionSource = interaction,
                indication = ripple(bounded = true),
                role = Role.Button,
                onClickLabel = if (link.isEmail) "发送邮件至 ${link.copyText}" else "打开 ${link.label}",
                onLongClickLabel = if (link.isEmail) "复制邮箱" else "复制链接",
                onClick = onClick,
                onLongClick = onLongClick
            )
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(
                imageVector = link.icon,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(14.dp)
            )
            Text(
                text = link.label,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = contentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (link.internalWikiTarget.isNullOrBlank() && !link.isEmail) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                    contentDescription = null,
                    tint = contentColor.copy(alpha = 0.68f),
                    modifier = Modifier.size(11.dp)
                )
            }
        }
    }
}

@Composable
private fun linkToneColors(tone: ExternalLinkTone): Triple<Color, Color, Color> {
    val cs = MaterialTheme.colorScheme
    return when (tone) {
        ExternalLinkTone.PRIMARY -> Triple(
            cs.primaryContainer.copy(alpha = 0.72f),
            cs.onPrimaryContainer,
            cs.primary.copy(alpha = 0.22f)
        )
        ExternalLinkTone.SECONDARY -> Triple(
            cs.secondaryContainer.copy(alpha = 0.72f),
            cs.onSecondaryContainer,
            cs.secondary.copy(alpha = 0.22f)
        )
        ExternalLinkTone.TERTIARY -> Triple(
            cs.tertiaryContainer.copy(alpha = 0.72f),
            cs.onTertiaryContainer,
            cs.tertiary.copy(alpha = 0.22f)
        )
    }
}
