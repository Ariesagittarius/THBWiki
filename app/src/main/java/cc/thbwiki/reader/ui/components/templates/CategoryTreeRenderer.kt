package cc.thbwiki.reader.ui.components.templates

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cc.thbwiki.reader.data.model.WikiBlock

/**
 * Material 3 Expressive segmented category tree for MediaWiki `<categorytree>` (`.CategoryTreeTag`).
 */
@Composable
fun CategoryTreeCard(
    tree: WikiBlock.CategoryTree,
    fontScale: Float,
    onWikiLinkClick: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.AccountTree,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.tertiary,
                    modifier = Modifier.size(17.dp)
                )
                Text(
                    text = "分类树",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            if (tree.nodes.isNotEmpty()) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.72f)
                ) {
                    Text(
                        text = "${tree.nodes.size} 个分类",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                    )
                }
            }
        }

        if (tree.nodes.isEmpty() && tree.notice.isNotBlank()) {
            Text(
                text = tree.notice,
                style = MaterialTheme.typography.bodySmall.copy(fontSize = (13f * fontScale).sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp)
            )
        } else {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)
            ) {
                tree.nodes.forEachIndexed { index, node ->
                    val indentDp = (node.depth.coerceAtMost(4) * 14).dp
                    SegmentedListItem(
                        onClick = { onWikiLinkClick(node.targetPage) },
                        shapes = ListItemDefaults.segmentedShapes(
                            index = index,
                            count = tree.nodes.size
                        ),
                        colors = ListItemDefaults.segmentedColors(
                            containerColor = if (node.depth == 0) {
                                MaterialTheme.colorScheme.surfaceContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerLow
                            }
                        ),
                        trailingContent = {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        },
                        content = {
                            Row(
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (indentDp > 0.dp) {
                                    Spacer(Modifier.width(indentDp))
                                }
                                Box(
                                    modifier = Modifier
                                        .size(if (node.depth == 0) 7.dp else 5.dp)
                                        .clip(CircleShape)
                                        .background(
                                            if (node.depth == 0) MaterialTheme.colorScheme.primary
                                            else MaterialTheme.colorScheme.tertiary.copy(alpha = 0.75f)
                                        )
                                )
                                Spacer(Modifier.width(9.dp))
                                Text(
                                    text = node.title,
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        fontSize = (13.5f * fontScale).sp,
                                        fontWeight = if (node.depth == 0) FontWeight.SemiBold else FontWeight.Medium
                                    ),
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    )
                }
            }
        }
    }
}
