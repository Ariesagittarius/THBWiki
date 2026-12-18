package cc.thbwiki.reader.ui.components.templates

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cc.thbwiki.reader.data.model.GalleryImage
import cc.thbwiki.reader.data.model.WikiBlock
import coil.compose.AsyncImage

/**
 * Material 3 Expressive scrollable panoramic (`模板:Panorama` / `Wide image`) and
 * tall-image (`模板:Tall image`) viewport card with fullscreen lightbox tap support.
 */
@Composable
fun ScrollableImageCard(
    scrollable: WikiBlock.ScrollableImage,
    fontScale: Float,
    onImageClick: (GalleryImage) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = MaterialTheme.colorScheme.primaryContainer
                ) {
                    Text(
                        text = if (scrollable.isPanoramic) "↔ 左右滑动查看全景" else "↕ 上下滑动查看长图",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                    )
                }
                Text(
                    text = "轻点全屏",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .clickable { onImageClick(scrollable.image) }
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                )
            }

            if (scrollable.isPanoramic) {
                val viewportHeightDp = 230.dp
                val imageWidthDp = (230f * scrollable.aspectRatio.coerceIn(1.8f, 10f)).dp
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(viewportHeightDp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                        .horizontalScroll(rememberScrollState())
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
                val viewportHeightDp = 320.dp
                val imageHeightDp = (300f / scrollable.aspectRatio.coerceIn(0.15f, 0.7f)).dp
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(viewportHeightDp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                        .verticalScroll(rememberScrollState())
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

            if (scrollable.image.caption.isNotBlank()) {
                Text(
                    text = scrollable.image.caption,
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontSize = (12.5f * fontScale).sp
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
            }
        }
    }
}
