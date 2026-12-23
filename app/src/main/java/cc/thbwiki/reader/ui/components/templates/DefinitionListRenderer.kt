package cc.thbwiki.reader.ui.components.templates

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import cc.thbwiki.reader.data.model.GalleryImage
import cc.thbwiki.reader.data.model.WikiBlock
import cc.thbwiki.reader.ui.components.WikiBlockView
import cc.thbwiki.reader.ui.components.WikiRichText

/**
 * Material 3 Expressive native renderer for HTML `<dl><dt><dd>` definition & indented lists.
 * Keeps event histories (`活动演出参与信息`), plain document lists (`纯文本文档`), and `:`-indented
 * notes clean and structured without misrendering them as editorial quote boxes.
 */
@Composable
fun DefinitionListView(
    list: WikiBlock.DefinitionList,
    fontScale: Float,
    revealedHeimuIds: Set<String>,
    onToggleHeimu: (String) -> Unit,
    onWikiLinkClick: (String) -> Unit,
    onRedLinkClick: (String) -> Unit,
    onExternalLinkClick: (String) -> Unit,
    onFootnoteClick: (String) -> Unit,
    onImageClick: (GalleryImage) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        list.items.forEach { item ->
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (item.termSpans.isNotEmpty()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary)
                        )
                        WikiRichText(
                            spans = item.termSpans,
                            style = MaterialTheme.typography.titleSmall.copy(
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            ),
                            fontScale = fontScale,
                            revealedHeimuIds = revealedHeimuIds,
                            onToggleHeimu = onToggleHeimu,
                            onWikiLinkClick = onWikiLinkClick,
                            onRedLinkClick = onRedLinkClick,
                            onExternalLinkClick = onExternalLinkClick,
                            onFootnoteClick = onFootnoteClick,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                if (item.descriptionSpans.isNotEmpty()) {
                    WikiRichText(
                        spans = item.descriptionSpans,
                        style = MaterialTheme.typography.bodyMedium.copy(
                            color = MaterialTheme.colorScheme.onSurface
                        ),
                        fontScale = fontScale,
                        revealedHeimuIds = revealedHeimuIds,
                        onToggleHeimu = onToggleHeimu,
                        onWikiLinkClick = onWikiLinkClick,
                        onRedLinkClick = onRedLinkClick,
                        onExternalLinkClick = onExternalLinkClick,
                        onFootnoteClick = onFootnoteClick,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 16.dp)
                    )
                }
                if (item.descriptionBlocks.isNotEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        item.descriptionBlocks.forEach { block ->
                            WikiBlockView(
                                block = block,
                                fontScale = fontScale,
                                revealedHeimuIds = revealedHeimuIds,
                                onToggleHeimu = onToggleHeimu,
                                onWikiLinkClick = onWikiLinkClick,
                                onRedLinkClick = onRedLinkClick,
                                onExternalLinkClick = onExternalLinkClick,
                                onFootnoteClick = onFootnoteClick,
                                onImageClick = onImageClick
                            )
                        }
                    }
                }
            }
        }
    }
}
