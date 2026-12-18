package cc.thbwiki.reader.ui.components.templates

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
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
 * Material 3 Expressive category tree card for MediaWiki `<categorytree>` (`.CategoryTreeTag`).
 */
@Composable
fun CategoryTreeCard(
    tree: WikiBlock.CategoryTree,
    fontScale: Float,
    onWikiLinkClick: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = MaterialTheme.colorScheme.tertiaryContainer
                ) {
                    Text(
                        text = "分类树",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                    )
                }
                if (tree.nodes.isNotEmpty()) {
                    Text(
                        text = "${tree.nodes.size} 个分类节点",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (tree.nodes.isEmpty() && tree.notice.isNotBlank()) {
                Text(
                    text = tree.notice,
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = (13f * fontScale).sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                tree.nodes.forEach { node ->
                    val indentDp = (node.depth.coerceAtMost(4) * 16).dp
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = indentDp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(
                                if (node.depth == 0) MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.7f)
                                else MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.75f)
                            )
                            .clickable { onWikiLinkClick(node.targetPage) }
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(if (node.depth == 0) 7.dp else 5.dp)
                                .clip(CircleShape)
                                .background(
                                    if (node.depth == 0) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.tertiary.copy(alpha = 0.75f)
                                )
                        )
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
            }
        }
    }
}
