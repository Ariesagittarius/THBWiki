package cc.thbwiki.reader.ui.navigation

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.InsertDriveFile
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import cc.thbwiki.reader.data.model.GalleryImage
import cc.thbwiki.reader.data.model.WikiRevisionFormatters
import cc.thbwiki.reader.data.network.NetworkErrorFormatter
import cc.thbwiki.reader.data.repository.WikiRepository
import cc.thbwiki.reader.data.special.ResolvedFilePathInfo
import cc.thbwiki.reader.data.special.SpecialRedirectResolver
import cc.thbwiki.reader.ui.components.RatedImageGate
import cc.thbwiki.reader.ui.components.shouldMaskRatedImage
import cc.thbwiki.reader.ui.screens.special.SpecialTonalBadge
import cc.thbwiki.reader.ui.screens.special.formatByteSize
import coil.compose.AsyncImage
import cc.thbwiki.reader.ui.theme.ThbCodeFontFamily

/**
 * Lightweight MD3E bottom sheet for `特殊:文件路径/<文件名>` (`Special:FilePath`).
 *
 * Resolves `imageinfo` + `pageprops["content-rating"]` in the background, guards previews with
 * [RatedImageGate], and lets the user jump directly to the native `文件:<name>` page, inspect
 * fullscreen artwork, or copy the direct media URL.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SpecialFilePathBottomSheet(
    initialFileName: String,
    widthPx: Int?,
    repository: WikiRepository,
    context: Context,
    onDismiss: () -> Unit,
    onOpenFileArticle: (String) -> Unit,
    onOpenUserProfile: (String) -> Unit,
    onOpenFullscreenImage: (GalleryImage) -> Unit
) {
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)
    )
    var inputName by remember(initialFileName) {
        mutableStateOf(SpecialRedirectResolver.normalizeFileName(initialFileName))
    }
    var activeName by remember(initialFileName) {
        mutableStateOf(SpecialRedirectResolver.normalizeFileName(initialFileName))
    }
    var lookupNonce by remember { mutableIntStateOf(0) }
    var isLoading by remember { mutableStateOf(activeName.isNotBlank()) }
    var resolvedInfo by remember { mutableStateOf<ResolvedFilePathInfo?>(null) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(activeName, widthPx, lookupNonce) {
        val target = activeName.trim()
        if (target.isEmpty()) {
            isLoading = false
            return@LaunchedEffect
        }
        isLoading = true
        errorMsg = null
        runCatching {
            repository.specialRedirect.resolveFilePath(
                rawFileName = target,
                thumbWidthPx = widthPx ?: 960
            )
        }.onSuccess { info ->
            resolvedInfo = info
            isLoading = false
        }.onFailure { err ->
            resolvedInfo = null
            errorMsg = NetworkErrorFormatter.format(err, "文件「$target」").toCompactMessage()
            isLoading = false
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                text = "文件路径解析",
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.ExtraBold),
                color = MaterialTheme.colorScheme.onSurface
            )

            // Allow inline file lookup when opened without a filename or when fixing a typo
            if (resolvedInfo == null && !isLoading) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = inputName,
                        onValueChange = { inputName = it },
                        singleLine = true,
                        shape = RoundedCornerShape(18.dp),
                        placeholder = { Text("输入文件名（如 Th095ex-4攻略1.jpg）") },
                        modifier = Modifier.weight(1f)
                    )
                    FilledTonalButton(
                        onClick = {
                            val clean = SpecialRedirectResolver.normalizeFileName(inputName)
                            if (clean.isNotEmpty()) {
                                activeName = clean
                                lookupNonce++
                            }
                        },
                        enabled = inputName.isNotBlank(),
                        shape = CircleShape,
                        modifier = Modifier.heightIn(min = 52.dp)
                    ) {
                        Text("解析", fontWeight = FontWeight.Bold)
                    }
                }
            }

            when {
                isLoading -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 22.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        LoadingIndicator(
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(28.dp)
                        )
                        Spacer(Modifier.width(12.dp))
                        Text(
                            text = "正在获取「$activeName」文件直链与元数据…",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                !errorMsg.isNullOrBlank() -> {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.48f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = errorMsg!!,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                            Text(
                                text = "请核对文件名大小写与后缀后重试。",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.8f)
                            )
                        }
                    }
                }

                resolvedInfo != null -> {
                    val info = resolvedInfo!!
                    val isMasked = shouldMaskRatedImage(info.canonicalTitle, info.contentRating)

                    if (info.isImage && info.previewUrl.isNotBlank()) {
                        RatedImageGate(
                            imageKey = info.canonicalTitle,
                            rating = info.contentRating,
                            shape = RoundedCornerShape(22.dp),
                            minHeight = 180.dp,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            AsyncImage(
                                model = info.previewUrl,
                                contentDescription = info.fileName,
                                contentScale = ContentScale.Fit,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 160.dp, max = 260.dp)
                                    .background(MaterialTheme.colorScheme.surfaceContainerLow)
                                    .clickable(enabled = !isMasked) {
                                        onOpenFullscreenImage(
                                            GalleryImage(
                                                thumbnailUrl = info.previewUrl,
                                                fullUrl = info.url.ifBlank { info.previewUrl },
                                                caption = info.fileName
                                            )
                                        )
                                    }
                            )
                        }
                    } else {
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Icon(
                                    imageVector = if (info.mime.startsWith("audio/", ignoreCase = true)) {
                                        Icons.Rounded.AudioFile
                                    } else {
                                        Icons.AutoMirrored.Rounded.InsertDriveFile
                                    },
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(32.dp)
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = info.fileName,
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (info.mime.isNotBlank()) {
                                        Text(
                                            text = info.mime,
                                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = ThbCodeFontFamily),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }

                    Text(
                        text = info.fileName,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (info.width != null && info.height != null) {
                            SpecialTonalBadge(text = "${info.width} × ${info.height}")
                        }
                        if (info.sizeBytes != null) {
                            SpecialTonalBadge(text = formatByteSize(info.sizeBytes))
                        }
                        if (info.mime.isNotBlank()) {
                            SpecialTonalBadge(text = info.mime)
                        }
                        if (info.contentRating.isRestricted) {
                            SpecialTonalBadge(
                                text = info.contentRating.badgeLabel,
                                containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                                contentColor = MaterialTheme.colorScheme.onTertiaryContainer
                            )
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (info.user.isNotBlank()) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .clickable { onOpenUserProfile(info.user) }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Person,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(13.dp)
                                    )
                                    Text(
                                        text = info.user,
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold)
                                    )
                                }
                            }
                        }
                        val timeText = remember(info.timestampIso) {
                            WikiRevisionFormatters.formatCstTime(info.timestampIso)
                        }
                        if (timeText.isNotBlank()) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Schedule,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(12.dp)
                                )
                                Text(
                                    text = timeText,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = { onOpenFileArticle(info.canonicalTitle) },
                            shape = CircleShape,
                            modifier = Modifier
                                .weight(1.25f)
                                .heightIn(min = 44.dp)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.MenuBook,
                                contentDescription = null,
                                modifier = Modifier.size(17.dp)
                            )
                            Spacer(Modifier.width(5.dp))
                            Text("打开文件词条", fontWeight = FontWeight.Bold)
                        }
                        if (info.isImage && info.url.isNotBlank() && !isMasked) {
                            FilledTonalButton(
                                onClick = {
                                    onOpenFullscreenImage(
                                        GalleryImage(
                                            thumbnailUrl = info.previewUrl,
                                            fullUrl = info.url,
                                            caption = info.fileName
                                        )
                                    )
                                },
                                shape = CircleShape,
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 44.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.ZoomIn,
                                    contentDescription = null,
                                    modifier = Modifier.size(17.dp)
                                )
                                Spacer(Modifier.width(4.dp))
                                Text("查看大图")
                            }
                        }
                    }

                    if (info.url.isNotBlank()) {
                        OutlinedButton(
                            onClick = {
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                cm?.setPrimaryClip(ClipData.newPlainText("THBWiki 文件直链", info.url))
                                Toast.makeText(context, "已复制文件直链", Toast.LENGTH_SHORT).show()
                            },
                            shape = CircleShape,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 42.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ContentCopy,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("复制媒体直链")
                        }
                    }
                }
            }
        }
    }
}
