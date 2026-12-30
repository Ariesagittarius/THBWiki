package cc.thbwiki.reader.ui.components.templates

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.snap
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.computedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cc.thbwiki.reader.data.model.GalleryImage
import cc.thbwiki.reader.data.model.WikiBlock
import cc.thbwiki.reader.ui.theme.LocalThbReduceMotion
import coil.compose.AsyncImage

/**
 * Material 3 Expressive scrollable panoramic (`模板:Panorama` / `Wide image`) and
 * tall-image (`模板:Tall image`) viewport stage with auto-fading scroll hint pill
 * and a dedicated floating fullscreen icon button.
 */
@Composable
fun ScrollableImageCard(
    scrollable: WikiBlock.ScrollableImage,
    fontScale: Float,
    onImageClick: (GalleryImage) -> Unit,
    modifier: Modifier = Modifier
) {
    val reduceMotion = LocalThbReduceMotion.current
    val scrollState = rememberScrollState()
    val showScrollHint by remember(scrollState) {
        computedStateOf { scrollState.value < 24 }
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            val viewportHeightDp = if (scrollable.isPanoramic) 236.dp else 320.dp

            cc.thbwiki.reader.ui.components.RatedImageGate(
                imageKey = scrollable.image.fullUrl,
                rating = scrollable.image.contentRating,
                shape = MaterialTheme.shapes.medium,
                minHeight = viewportHeightDp,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(viewportHeightDp)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(viewportHeightDp)
                        .clip(MaterialTheme.shapes.medium)
                        .background(MaterialTheme.colorScheme.surfaceContainerLow)
                ) {
                if (scrollable.isPanoramic) {
                    val imageWidthDp = (236f * scrollable.aspectRatio.coerceIn(1.8f, 10f)).dp
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(viewportHeightDp)
                            .horizontalScroll(scrollState)
                            .clickable { onImageClick(scrollable.image) }
                    ) {
                        AsyncImage(
                            model = scrollable.image.fullUrl,
                            contentDescription = scrollable.image.caption,
                            contentScale = ContentScale.FillHeight,
                            modifier = Modifier
                                .height(viewportHeightDp)
                                .width(imageWidthDp)
                        )
                    }
                } else {
                    val imageHeightDp = (300f / scrollable.aspectRatio.coerceIn(0.15f, 0.7f)).dp
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(viewportHeightDp)
                            .verticalScroll(scrollState)
                            .clickable { onImageClick(scrollable.image) }
                    ) {
                        AsyncImage(
                            model = scrollable.image.fullUrl,
                            contentDescription = scrollable.image.caption,
                            contentScale = ContentScale.FillWidth,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(imageHeightDp)
                        )
                    }
                }

                // Floating fullscreen button (proper 38dp+ M3 IconButton)
                FilledTonalIconButton(
                    onClick = { onImageClick(scrollable.image) },
                    shape = CircleShape,
                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = Color.Black.copy(alpha = 0.52f),
                        contentColor = Color.White
                    ),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(10.dp)
                        .size(38.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Fullscreen,
                        contentDescription = "全屏查看",
                        modifier = Modifier.size(20.dp)
                    )
                }

                // Subtle bottom-start hint pill that gently fades away once the user begins panning
                androidx.compose.animation.AnimatedVisibility(
                    visible = showScrollHint,
                    enter = fadeIn(if (reduceMotion) snap() else MaterialTheme.motionScheme.fastEffectsSpec()),
                    exit = fadeOut(if (reduceMotion) snap() else MaterialTheme.motionScheme.fastEffectsSpec()),
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(10.dp)
                ) {
                    Surface(
                        shape = CircleShape,
                        color = Color.Black.copy(alpha = 0.56f)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                imageVector = if (scrollable.isPanoramic) Icons.Rounded.SwapHoriz else Icons.Rounded.SwapVert,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = if (scrollable.isPanoramic) "左右滑动查看全景" else "上下滑动查看长图",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                                color = Color.White
                            )
                        }
                    }
                }
                }
            }

            if (scrollable.image.caption.isNotBlank()) {
                Text(
                    text = scrollable.image.caption,
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontSize = (12.5f * fontScale).sp
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                )
            }
        }
    }
}
