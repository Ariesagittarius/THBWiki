package cc.thbwiki.reader.ui.components.templates

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import cc.thbwiki.reader.data.model.GalleryImage
import cc.thbwiki.reader.data.model.WikiBlock
import cc.thbwiki.reader.ui.components.WikiBlockView
import cc.thbwiki.reader.ui.components.wikiDirectionalContentTransform

data class ArticleTabberStateController(
    val activeTabs: Map<String, Int> = emptyMap(),
    val onSelectTab: (tabberKey: String, tabIndex: Int) -> Unit = { _, _ -> }
)

val LocalArticleTabberState = staticCompositionLocalOf { ArticleTabberStateController() }

/**
 * Decoupled Material 3 Expressive renderer for MediaWiki TabberNeue (`<div class="tabber">`).
 */
@Composable
fun TabberEditorialSection(
    tabber: WikiBlock.Tabber,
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
    val tabberController = LocalArticleTabberState.current
    val tabberKey = remember(tabber.tabs) {
        "tabber_" + tabber.tabs.joinToString("|") { it.title }
    }
    var localSelectedTab by rememberSaveable(tabberKey) {
        mutableIntStateOf(tabberController.activeTabs[tabberKey] ?: 0)
    }
    val selectedTab = tabberController.activeTabs[tabberKey] ?: localSelectedTab
    val safeIdx = selectedTab.coerceIn(0, (tabber.tabs.size - 1).coerceAtLeast(0))

    Column(modifier = modifier.fillMaxWidth()) {
        if (tabber.tabs.size <= 3) {
            PrimaryTabRow(
                selectedTabIndex = safeIdx,
                containerColor = MaterialTheme.colorScheme.background
            ) {
                tabber.tabs.forEachIndexed { idx, tab ->
                    Tab(
                        selected = idx == safeIdx,
                        onClick = {
                            localSelectedTab = idx
                            tabberController.onSelectTab(tabberKey, idx)
                        },
                        text = {
                            Text(
                                text = tab.title,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = if (idx == safeIdx) FontWeight.Bold else FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    )
                }
            }
        } else {
            PrimaryScrollableTabRow(
                selectedTabIndex = safeIdx,
                containerColor = MaterialTheme.colorScheme.background,
                edgePadding = 0.dp
            ) {
                tabber.tabs.forEachIndexed { idx, tab ->
                    Tab(
                        selected = idx == safeIdx,
                        onClick = {
                            localSelectedTab = idx
                            tabberController.onSelectTab(tabberKey, idx)
                        },
                        text = {
                            Text(
                                text = tab.title,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = if (idx == safeIdx) FontWeight.Bold else FontWeight.Medium
                            )
                        }
                    )
                }
            }
        }

        val forwardTransform = wikiDirectionalContentTransform(forward = true)
        val backwardTransform = wikiDirectionalContentTransform(forward = false)

        AnimatedContent(
            targetState = safeIdx,
            transitionSpec = {
                if (targetState >= initialState) forwardTransform else backwardTransform
            },
            label = "tabberContent"
        ) { current ->
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp, bottom = 4.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                tabber.tabs.getOrNull(current)?.blocks?.forEach { inner ->
                    WikiBlockView(
                        block = inner,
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
