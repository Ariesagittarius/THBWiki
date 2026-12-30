package cc.thbwiki.reader.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.North
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.carousel.HorizontalMultiBrowseCarousel
import androidx.compose.material3.carousel.rememberCarouselState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cc.thbwiki.reader.data.model.FlowPostItem
import cc.thbwiki.reader.data.model.FlowTopicItem
import cc.thbwiki.reader.data.model.FootnoteBacklink
import cc.thbwiki.reader.data.model.GalleryImage
import cc.thbwiki.reader.data.model.ListItemNode
import cc.thbwiki.reader.data.model.WikiBlock
import cc.thbwiki.reader.ui.components.templates.AlbumTracklistCard
import cc.thbwiki.reader.ui.components.templates.BilingualBannerBar
import cc.thbwiki.reader.ui.components.templates.BilingualSectionView
import cc.thbwiki.reader.ui.components.templates.BoothDirectoryCard
import cc.thbwiki.reader.ui.components.templates.CategoryTreeCard
import cc.thbwiki.reader.ui.components.templates.CharacterDirectoryBlock
import cc.thbwiki.reader.ui.components.templates.CodeBlockCard
import cc.thbwiki.reader.ui.components.templates.CollapsibleEditorialRow
import cc.thbwiki.reader.ui.components.templates.DataTableEditorialBlock
import cc.thbwiki.reader.ui.components.templates.DefinitionListView
import cc.thbwiki.reader.ui.components.templates.DialogueTurnRow
import cc.thbwiki.reader.ui.components.templates.DisambigHatnoteCard
import cc.thbwiki.reader.ui.components.templates.DisambiguationPageBlock
import cc.thbwiki.reader.ui.components.templates.ExpressiveVideoCard
import cc.thbwiki.reader.ui.components.templates.InfoboxEditorialBlock
import cc.thbwiki.reader.ui.components.templates.LyricsSheetCard
import cc.thbwiki.reader.ui.components.templates.LyricsTrackInfoCard
import cc.thbwiki.reader.ui.components.templates.MediaShowcaseCard
import cc.thbwiki.reader.ui.components.templates.MultiImageShowcaseCard
import cc.thbwiki.reader.ui.components.templates.MusicRoomCitationCard
import cc.thbwiki.reader.ui.components.templates.NavboxEditorialCard
import cc.thbwiki.reader.ui.components.templates.NovelSectionCard
import cc.thbwiki.reader.ui.components.templates.OmikujiEditorialCard
import cc.thbwiki.reader.ui.components.templates.PagePagerBar
import cc.thbwiki.reader.ui.components.templates.QuoteBlockEditorialCard
import cc.thbwiki.reader.ui.components.templates.ScrollableImageCard
import cc.thbwiki.reader.ui.components.templates.StaffListCard
import cc.thbwiki.reader.ui.components.templates.StageCueDivider
import cc.thbwiki.reader.ui.components.templates.StoreLinksCard
import cc.thbwiki.reader.ui.components.templates.SystemReqCard
import cc.thbwiki.reader.ui.components.templates.TabberEditorialSection
import cc.thbwiki.reader.ui.components.templates.TranslationTableCard
import cc.thbwiki.reader.ui.components.templates.VolumeInfoCatalogBlock
import cc.thbwiki.reader.ui.components.templates.WikiNoticeBannerCard
import cc.thbwiki.reader.ui.components.templates.WorkMediaRowCard
import coil.compose.AsyncImage
@Composable
fun WikiBlockView(
    block: WikiBlock,
    fontScale: Float,
    revealedHeimuIds: Set<String>,
    onToggleHeimu: (String) -> Unit,
    onWikiLinkClick: (String) -> Unit,
    onRedLinkClick: (String) -> Unit,
    onExternalLinkClick: (String) -> Unit,
    onFootnoteClick: (String) -> Unit,
    onImageClick: (GalleryImage) -> Unit,
    modifier: Modifier = Modifier,
    onUserProfileClick: ((username: String, userId: Int) -> Unit)? = null,
    onFlowReplyClick: ((topic: FlowTopicItem, replyToPost: FlowPostItem?) -> Unit)? = null,
    onFlowNewTopicClick: (() -> Unit)? = null,
    flowExtraTopics: List<FlowTopicItem> = emptyList(),
    flowHasMoreTopics: Boolean = false,
    flowIsLoadingMore: Boolean = false,
    flowLoadMoreError: String? = null,
    onFlowLoadMoreClick: (() -> Unit)? = null
) {
    when (block) {
        is WikiBlock.Heading -> {
            when {
                block.level <= 2 -> {
                    TouhouStarSectionHeader(
                        title = block.text,
                        titleSpans = block.titleSpans,
                        fontScale = fontScale,
                        revealedHeimuIds = revealedHeimuIds,
                        onToggleHeimu = onToggleHeimu,
                        onWikiLinkClick = onWikiLinkClick,
                        onRedLinkClick = onRedLinkClick,
                        onExternalLinkClick = onExternalLinkClick,
                        onFootnoteClick = onFootnoteClick,
                        modifier = modifier
                    )
                }
                block.level == 3 -> {
                    val h3Style = MaterialTheme.typography.titleLarge.copy(
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.1).sp,
                        color = MaterialTheme.colorScheme.secondary
                    )
                    if (block.titleSpans.isNotEmpty()) {
                        WikiRichText(
                            spans = block.titleSpans,
                            style = h3Style,
                            fontScale = fontScale,
                            revealedHeimuIds = revealedHeimuIds,
                            onToggleHeimu = onToggleHeimu,
                            onWikiLinkClick = onWikiLinkClick,
                            onRedLinkClick = onRedLinkClick,
                            onExternalLinkClick = onExternalLinkClick,
                            onFootnoteClick = onFootnoteClick,
                            modifier = modifier
                                .fillMaxWidth()
                                .padding(top = 20.dp, bottom = 4.dp)
                        )
                    } else {
                        Text(
                            text = block.text,
                            style = h3Style,
                            color = MaterialTheme.colorScheme.secondary,
                            modifier = modifier
                                .fillMaxWidth()
                                .padding(top = 20.dp, bottom = 4.dp)
                        )
                    }
                }
                else -> {
                    val h4Style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (block.titleSpans.isNotEmpty()) {
                        WikiRichText(
                            spans = block.titleSpans,
                            style = h4Style,
                            fontScale = fontScale,
                            revealedHeimuIds = revealedHeimuIds,
                            onToggleHeimu = onToggleHeimu,
                            onWikiLinkClick = onWikiLinkClick,
                            onRedLinkClick = onRedLinkClick,
                            onExternalLinkClick = onExternalLinkClick,
                            onFootnoteClick = onFootnoteClick,
                            modifier = modifier
                                .fillMaxWidth()
                                .padding(top = 14.dp, bottom = 2.dp)
                        )
                    } else {
                        Text(
                            text = block.text,
                            style = h4Style,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = modifier
                                .fillMaxWidth()
                                .padding(top = 14.dp, bottom = 2.dp)
                        )
                    }
                }
            }
        }

        is WikiBlock.Paragraph -> {
            WikiRichText(
                spans = block.spans,
                style = when {
                    block.alignCenter -> MaterialTheme.typography.bodyLarge.copy(textAlign = TextAlign.Center)
                    block.alignEnd -> MaterialTheme.typography.bodyLarge.copy(textAlign = TextAlign.End)
                    else -> MaterialTheme.typography.bodyLarge
                },
                fontScale = fontScale,
                revealedHeimuIds = revealedHeimuIds,
                onToggleHeimu = onToggleHeimu,
                onWikiLinkClick = onWikiLinkClick,
                onRedLinkClick = onRedLinkClick,
                onExternalLinkClick = onExternalLinkClick,
                onFootnoteClick = onFootnoteClick,
                modifier = modifier.fillMaxWidth()
            )
        }

        is WikiBlock.Infobox -> {
            InfoboxEditorialBlock(
                infobox = block,
                fontScale = fontScale,
                revealedHeimuIds = revealedHeimuIds,
                onToggleHeimu = onToggleHeimu,
                onWikiLinkClick = onWikiLinkClick,
                onRedLinkClick = onRedLinkClick,
                onExternalLinkClick = onExternalLinkClick,
                onFootnoteClick = onFootnoteClick,
                onImageClick = onImageClick,
                modifier = modifier
            )
        }

        is WikiBlock.VolumeInfoCatalog -> {
            VolumeInfoCatalogBlock(
                catalog = block,
                fontScale = fontScale,
                revealedHeimuIds = revealedHeimuIds,
                onToggleHeimu = onToggleHeimu,
                onWikiLinkClick = onWikiLinkClick,
                onRedLinkClick = onRedLinkClick,
                onExternalLinkClick = onExternalLinkClick,
                onFootnoteClick = onFootnoteClick,
                onImageClick = onImageClick,
                modifier = modifier
            )
        }

        is WikiBlock.DataTable -> {
            DataTableEditorialBlock(
                table = block,
                fontScale = fontScale,
                revealedHeimuIds = revealedHeimuIds,
                onToggleHeimu = onToggleHeimu,
                onWikiLinkClick = onWikiLinkClick,
                onRedLinkClick = onRedLinkClick,
                onExternalLinkClick = onExternalLinkClick,
                onFootnoteClick = onFootnoteClick,
                onImageClick = onImageClick,
                modifier = modifier
            )
        }

        is WikiBlock.AlbumTracklist -> {
            AlbumTracklistCard(
                tracklist = block,
                fontScale = fontScale,
                revealedHeimuIds = revealedHeimuIds,
                onToggleHeimu = onToggleHeimu,
                onWikiLinkClick = onWikiLinkClick,
                onRedLinkClick = onRedLinkClick,
                onExternalLinkClick = onExternalLinkClick,
                onFootnoteClick = onFootnoteClick,
                modifier = modifier
            )
        }

        is WikiBlock.LyricsTrackInfo -> {
            LyricsTrackInfoCard(
                info = block,
                fontScale = fontScale,
                revealedHeimuIds = revealedHeimuIds,
                onToggleHeimu = onToggleHeimu,
                onWikiLinkClick = onWikiLinkClick,
                onRedLinkClick = onRedLinkClick,
                onExternalLinkClick = onExternalLinkClick,
                onFootnoteClick = onFootnoteClick,
                onImageClick = onImageClick,
                modifier = modifier
            )
        }

        is WikiBlock.Collapsible -> {
            CollapsibleEditorialRow(
                collapsible = block,
                fontScale = fontScale,
                revealedHeimuIds = revealedHeimuIds,
                onToggleHeimu = onToggleHeimu,
                onWikiLinkClick = onWikiLinkClick,
                onRedLinkClick = onRedLinkClick,
                onExternalLinkClick = onExternalLinkClick,
                onFootnoteClick = onFootnoteClick,
                onImageClick = onImageClick,
                modifier = modifier
            )
        }

        is WikiBlock.Tabber -> {
            TabberEditorialSection(
                tabber = block,
                fontScale = fontScale,
                revealedHeimuIds = revealedHeimuIds,
                onToggleHeimu = onToggleHeimu,
                onWikiLinkClick = onWikiLinkClick,
                onRedLinkClick = onRedLinkClick,
                onExternalLinkClick = onExternalLinkClick,
                onFootnoteClick = onFootnoteClick,
                onImageClick = onImageClick,
                modifier = modifier
            )
        }

        is WikiBlock.Gallery -> {
            Column(
                modifier = modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (block.captionSpans.isNotEmpty()) {
                    WikiRichText(
                        spans = block.captionSpans,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        fontScale = fontScale,
                        revealedHeimuIds = revealedHeimuIds,
                        onToggleHeimu = onToggleHeimu,
                        onWikiLinkClick = onWikiLinkClick,
                        onRedLinkClick = onRedLinkClick,
                        onExternalLinkClick = onExternalLinkClick,
                        onFootnoteClick = onFootnoteClick,
                        modifier = Modifier.padding(top = 4.dp, start = 2.dp)
                    )
                }
                if (block.items.size >= 3) {
                    val carouselState = rememberCarouselState { block.items.size }
                    HorizontalMultiBrowseCarousel(
                        state = carouselState,
                        preferredItemWidth = 224.dp,
                        itemSpacing = 10.dp,
                        contentPadding = PaddingValues(vertical = 4.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(186.dp)
                    ) { index ->
                        val img = block.items[index]
                        val itemInteraction = remember(img.thumbnailUrl) { MutableInteractionSource() }
                        RatedImageGate(
                            imageKey = img.thumbnailUrl,
                            rating = img.contentRating,
                            shape = MaterialTheme.shapes.large,
                            minHeight = 178.dp,
                            compact = true,
                            modifier = Modifier
                                .fillMaxSize()
                                .maskClip(MaterialTheme.shapes.large)
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .expressivePressMotion(itemInteraction, pressedScale = 0.98f)
                                    .background(MaterialTheme.colorScheme.surfaceContainerLow)
                                    .clickable(
                                        interactionSource = itemInteraction,
                                        indication = androidx.compose.material3.ripple()
                                    ) { onImageClick(img) }
                            ) {
                                AsyncImage(
                                    model = img.thumbnailUrl,
                                    contentDescription = img.caption,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                                val cap = img.caption.takeUnless { isRawImageFilename(it) }.orEmpty()
                                if (cap.isNotBlank()) {
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.BottomCenter)
                                            .fillMaxWidth()
                                            .background(
                                                Brush.verticalGradient(
                                                    listOf(Color.Transparent, Color.Black.copy(alpha = 0.68f))
                                                )
                                            )
                                            .padding(horizontal = 12.dp, vertical = 9.dp)
                                    ) {
                                        Text(
                                            text = cap,
                                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                                            color = Color.White,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        block.items.forEach { img ->
                            val itemInteraction = remember(img.thumbnailUrl) { MutableInteractionSource() }
                            val masked = shouldMaskRatedImage(img.thumbnailUrl, img.contentRating)
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .expressivePressMotion(itemInteraction)
                                    .clip(MaterialTheme.shapes.medium)
                                    .then(
                                        if (masked) Modifier else Modifier.clickable(
                                            interactionSource = itemInteraction,
                                            indication = androidx.compose.material3.ripple()
                                        ) { onImageClick(img) }
                                    )
                            ) {
                                RatedImageGate(
                                    imageKey = img.thumbnailUrl,
                                    rating = img.contentRating,
                                    shape = MaterialTheme.shapes.medium,
                                    minHeight = 156.dp,
                                    compact = block.items.size > 1,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(156.dp)
                                ) {
                                    AsyncImage(
                                        model = img.thumbnailUrl,
                                        contentDescription = img.caption,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .clip(MaterialTheme.shapes.medium)
                                            .background(MaterialTheme.colorScheme.surfaceContainerLow)
                                    )
                                }
                                val cap = img.caption.takeUnless { isRawImageFilename(it) }.orEmpty()
                                if (cap.isNotBlank()) {
                                    Text(
                                        text = cap,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(top = 6.dp, start = 2.dp, end = 2.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        is WikiBlock.ImageFigure -> {
            val rawW = block.image.widthPx
            val rawH = block.image.heightPx
            val isCompactFigure = rawW != null && rawW in 1..200
            val isPixelArt = (rawW ?: 999) <= 64 && (rawH ?: 999) <= 64
            val sizeModifier = if (isCompactFigure) {
                val maxW = (rawW * 1.5f).coerceIn(64f, 240f).dp
                val maxH = if (rawH != null) (rawH * 1.5f).coerceIn(48f, 240f).dp else 240.dp
                Modifier.widthIn(max = maxW).heightIn(max = maxH)
            } else {
                Modifier.fillMaxWidth().heightIn(min = 96.dp, max = 240.dp)
            }
            val displayCaption = block.image.caption.takeUnless { isRawImageFilename(it) }.orEmpty()
            val figInteraction = remember(block.image.thumbnailUrl) { MutableInteractionSource() }
            val figShape = if (isCompactFigure) MaterialTheme.shapes.small else MaterialTheme.shapes.medium

            Column(
                modifier = modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                RatedImageGate(
                    imageKey = block.image.thumbnailUrl,
                    rating = block.image.contentRating,
                    shape = figShape,
                    minHeight = if (isCompactFigure) 116.dp else 148.dp,
                    compact = isCompactFigure,
                    modifier = if (isCompactFigure) {
                        Modifier.widthIn(min = 160.dp, max = 260.dp)
                    } else {
                        Modifier.fillMaxWidth()
                    }
                ) {
                    AsyncImage(
                        model = block.image.thumbnailUrl,
                        contentDescription = block.image.caption,
                        contentScale = ContentScale.Fit,
                        filterQuality = if (isPixelArt) FilterQuality.None else FilterQuality.Low,
                        modifier = sizeModifier
                            .align(Alignment.Center)
                            .expressivePressMotion(figInteraction)
                            .clip(figShape)
                            .background(MaterialTheme.colorScheme.surfaceContainerLow)
                            .clickable(
                                interactionSource = figInteraction,
                                indication = androidx.compose.material3.ripple()
                            ) { onImageClick(block.image) }
                            .padding(6.dp)
                    )
                }
                if (displayCaption.isNotBlank()) {
                    Text(
                        text = displayCaption,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(top = 6.dp, start = 12.dp, end = 12.dp)
                    )
                }
            }
        }

        is WikiBlock.ListBlock -> {
            NestedListView(
                items = block.items,
                ordered = block.ordered,
                depth = 0,
                fontScale = fontScale,
                revealedHeimuIds = revealedHeimuIds,
                onToggleHeimu = onToggleHeimu,
                onWikiLinkClick = onWikiLinkClick,
                onRedLinkClick = onRedLinkClick,
                onExternalLinkClick = onExternalLinkClick,
                onFootnoteClick = onFootnoteClick,
                modifier = modifier
            )
        }

        is WikiBlock.DefinitionList -> {
            DefinitionListView(
                list = block,
                fontScale = fontScale,
                revealedHeimuIds = revealedHeimuIds,
                onToggleHeimu = onToggleHeimu,
                onWikiLinkClick = onWikiLinkClick,
                onRedLinkClick = onRedLinkClick,
                onExternalLinkClick = onExternalLinkClick,
                onFootnoteClick = onFootnoteClick,
                onImageClick = onImageClick,
                modifier = modifier
            )
        }

        is WikiBlock.Quote -> {
            QuoteBlockEditorialCard(
                quote = block,
                fontScale = fontScale,
                revealedHeimuIds = revealedHeimuIds,
                onToggleHeimu = onToggleHeimu,
                onWikiLinkClick = onWikiLinkClick,
                onRedLinkClick = onRedLinkClick,
                onExternalLinkClick = onExternalLinkClick,
                onFootnoteClick = onFootnoteClick,
                modifier = modifier
            )
        }

        is WikiBlock.Poem -> {
            // MediaWiki <div class="poem"> & THBWiki .tt-zh/.tt-zhh preserve line breaks
            // without being blockquotes — render as clean editorial prose or bold sub-heading.
            WikiRichText(
                spans = block.spans,
                style = if (block.isHeading) {
                    MaterialTheme.typography.titleMedium.copy(
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                } else {
                    MaterialTheme.typography.bodyMedium.copy(
                        color = MaterialTheme.colorScheme.onSurface
                    )
                },
                fontScale = fontScale,
                revealedHeimuIds = revealedHeimuIds,
                onToggleHeimu = onToggleHeimu,
                onWikiLinkClick = onWikiLinkClick,
                onRedLinkClick = onRedLinkClick,
                onExternalLinkClick = onExternalLinkClick,
                onFootnoteClick = onFootnoteClick,
                modifier = modifier
                    .fillMaxWidth()
                    .padding(
                        top = if (block.isHeading) 6.dp else 1.dp,
                        bottom = 2.dp
                    )
            )
        }

        is WikiBlock.Omikuji -> {
            OmikujiEditorialCard(
                omikuji = block,
                fontScale = fontScale,
                revealedHeimuIds = revealedHeimuIds,
                onToggleHeimu = onToggleHeimu,
                onWikiLinkClick = onWikiLinkClick,
                onRedLinkClick = onRedLinkClick,
                onExternalLinkClick = onExternalLinkClick,
                onFootnoteClick = onFootnoteClick,
                onImageClick = onImageClick,
                modifier = modifier
            )
        }

        is WikiBlock.BilingualBanner -> {
            BilingualBannerBar(
                banner = block,
                fontScale = fontScale,
                revealedHeimuIds = revealedHeimuIds,
                onToggleHeimu = onToggleHeimu,
                onWikiLinkClick = onWikiLinkClick,
                onRedLinkClick = onRedLinkClick,
                onExternalLinkClick = onExternalLinkClick,
                onFootnoteClick = onFootnoteClick,
                modifier = modifier
            )
        }

        is WikiBlock.MediaShowcase -> {
            MediaShowcaseCard(
                showcase = block,
                fontScale = fontScale,
                revealedHeimuIds = revealedHeimuIds,
                onToggleHeimu = onToggleHeimu,
                onWikiLinkClick = onWikiLinkClick,
                onRedLinkClick = onRedLinkClick,
                onExternalLinkClick = onExternalLinkClick,
                onFootnoteClick = onFootnoteClick,
                onImageClick = onImageClick,
                modifier = modifier
            )
        }

        is WikiBlock.Callout -> {
            WikiNoticeBannerCard(
                callout = block,
                fontScale = fontScale,
                revealedHeimuIds = revealedHeimuIds,
                onToggleHeimu = onToggleHeimu,
                onWikiLinkClick = onWikiLinkClick,
                onRedLinkClick = onRedLinkClick,
                onExternalLinkClick = onExternalLinkClick,
                onFootnoteClick = onFootnoteClick,
                modifier = modifier
            )
        }

        is WikiBlock.StatChart -> {
            ExpressiveStatChartCard(
                chart = block,
                modifier = modifier
            )
        }

        is WikiBlock.BilingualSection -> {
            BilingualSectionView(
                entries = block.entries,
                fontScale = fontScale,
                onImageClick = onImageClick,
                modifier = modifier
            )
        }

        is WikiBlock.VideoCard -> {
            ExpressiveVideoCard(
                video = block,
                onOpenUrl = onExternalLinkClick,
                modifier = modifier
            )
        }

        is WikiBlock.WorkCard -> {
            WorkMediaRowCard(
                work = block,
                fontScale = fontScale,
                revealedHeimuIds = revealedHeimuIds,
                onToggleHeimu = onToggleHeimu,
                onWikiLinkClick = onWikiLinkClick,
                onRedLinkClick = onRedLinkClick,
                onExternalLinkClick = onExternalLinkClick,
                onFootnoteClick = onFootnoteClick,
                modifier = modifier
            )
        }

        is WikiBlock.CharacterDirectory -> {
            CharacterDirectoryBlock(
                directory = block,
                onWikiLinkClick = onWikiLinkClick,
                modifier = modifier
            )
        }

        is WikiBlock.NavboxCard -> {
            NavboxEditorialCard(
                group = block.group,
                fontScale = fontScale,
                revealedHeimuIds = revealedHeimuIds,
                onToggleHeimu = onToggleHeimu,
                onWikiLinkClick = onWikiLinkClick,
                onRedLinkClick = onRedLinkClick,
                onExternalLinkClick = onExternalLinkClick,
                onFootnoteClick = onFootnoteClick,
                modifier = modifier
            )
        }

        is WikiBlock.AudioTrack -> {
            InlineAudioPlayerBar(
                track = block,
                modifier = modifier
            )
        }

        is WikiBlock.MusicRoomSection -> {
            MusicRoomSectionBlock(
                section = block,
                fontScale = fontScale,
                revealedHeimuIds = revealedHeimuIds,
                onToggleHeimu = onToggleHeimu,
                onWikiLinkClick = onWikiLinkClick,
                onRedLinkClick = onRedLinkClick,
                onExternalLinkClick = onExternalLinkClick,
                onFootnoteClick = onFootnoteClick,
                modifier = modifier
            )
        }

        is WikiBlock.StageCue -> {
            StageCueDivider(
                cue = block,
                modifier = modifier
            )
        }

        is WikiBlock.DialogueTurn -> {
            DialogueTurnRow(
                turn = block,
                fontScale = fontScale,
                revealedHeimuIds = revealedHeimuIds,
                onToggleHeimu = onToggleHeimu,
                onWikiLinkClick = onWikiLinkClick,
                onRedLinkClick = onRedLinkClick,
                onExternalLinkClick = onExternalLinkClick,
                onFootnoteClick = onFootnoteClick,
                onImageClick = onImageClick,
                modifier = modifier
            )
        }

        is WikiBlock.PagePager -> {
            PagePagerBar(
                pager = block,
                onNavigate = onWikiLinkClick,
                modifier = modifier
            )
        }

        is WikiBlock.TranslationTable -> {
            TranslationTableCard(
                table = block,
                fontScale = fontScale,
                revealedHeimuIds = revealedHeimuIds,
                onToggleHeimu = onToggleHeimu,
                onWikiLinkClick = onWikiLinkClick,
                onRedLinkClick = onRedLinkClick,
                onExternalLinkClick = onExternalLinkClick,
                onFootnoteClick = onFootnoteClick,
                modifier = modifier
            )
        }

        is WikiBlock.DisambiguationPage -> {
            DisambiguationPageBlock(
                disambig = block,
                fontScale = fontScale,
                onWikiLinkClick = onWikiLinkClick,
                onRedLinkClick = onRedLinkClick,
                modifier = modifier
            )
        }

        is WikiBlock.LyricsSheet -> {
            LyricsSheetCard(
                sheet = block,
                fontScale = fontScale,
                revealedHeimuIds = revealedHeimuIds,
                onToggleHeimu = onToggleHeimu,
                onWikiLinkClick = onWikiLinkClick,
                onRedLinkClick = onRedLinkClick,
                onExternalLinkClick = onExternalLinkClick,
                onFootnoteClick = onFootnoteClick,
                modifier = modifier
            )
        }

        is WikiBlock.StaffList -> {
            StaffListCard(
                staffList = block,
                fontScale = fontScale,
                revealedHeimuIds = revealedHeimuIds,
                onToggleHeimu = onToggleHeimu,
                onWikiLinkClick = onWikiLinkClick,
                onRedLinkClick = onRedLinkClick,
                onExternalLinkClick = onExternalLinkClick,
                onFootnoteClick = onFootnoteClick,
                modifier = modifier
            )
        }

        is WikiBlock.MultiImageRow -> {
            MultiImageShowcaseCard(
                row = block,
                onImageClick = onImageClick,
                modifier = modifier
            )
        }

        is WikiBlock.NovelSection -> {
            NovelSectionCard(
                section = block,
                fontScale = fontScale,
                revealedHeimuIds = revealedHeimuIds,
                onToggleHeimu = onToggleHeimu,
                onWikiLinkClick = onWikiLinkClick,
                onRedLinkClick = onRedLinkClick,
                onExternalLinkClick = onExternalLinkClick,
                onFootnoteClick = onFootnoteClick,
                modifier = modifier
            )
        }

        is WikiBlock.MusicRoomCitation -> {
            MusicRoomCitationCard(
                citation = block,
                fontScale = fontScale,
                onWikiLinkClick = onWikiLinkClick,
                modifier = modifier
            )
        }

        is WikiBlock.CodeBlock -> {
            CodeBlockCard(
                codeBlock = block,
                fontScale = fontScale,
                modifier = modifier
            )
        }

        is WikiBlock.CategoryTree -> {
            CategoryTreeCard(
                tree = block,
                fontScale = fontScale,
                onWikiLinkClick = onWikiLinkClick,
                modifier = modifier
            )
        }

        is WikiBlock.StoreLinks -> {
            StoreLinksCard(
                storeLinks = block,
                fontScale = fontScale,
                revealedHeimuIds = revealedHeimuIds,
                onToggleHeimu = onToggleHeimu,
                onWikiLinkClick = onWikiLinkClick,
                onRedLinkClick = onRedLinkClick,
                onExternalLinkClick = onExternalLinkClick,
                onFootnoteClick = onFootnoteClick,
                modifier = modifier
            )
        }

        is WikiBlock.SystemRequirements -> {
            SystemReqCard(
                sysReq = block,
                fontScale = fontScale,
                revealedHeimuIds = revealedHeimuIds,
                onToggleHeimu = onToggleHeimu,
                onWikiLinkClick = onWikiLinkClick,
                onRedLinkClick = onRedLinkClick,
                onExternalLinkClick = onExternalLinkClick,
                onFootnoteClick = onFootnoteClick,
                modifier = modifier
            )
        }

        is WikiBlock.BoothDirectory -> {
            BoothDirectoryCard(
                directory = block,
                fontScale = fontScale,
                revealedHeimuIds = revealedHeimuIds,
                onToggleHeimu = onToggleHeimu,
                onWikiLinkClick = onWikiLinkClick,
                onRedLinkClick = onRedLinkClick,
                onExternalLinkClick = onExternalLinkClick,
                onFootnoteClick = onFootnoteClick,
                modifier = modifier
            )
        }

        is WikiBlock.Divider -> {
            Row(
                modifier = modifier
                    .fillMaxWidth()
                    .padding(vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(1.dp)
                        .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
                )
                Text(
                    text = "✦",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(1.dp)
                        .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
                )
            }
        }

        is WikiBlock.DisambigHatnote -> {
            DisambigHatnoteCard(
                hatnote = block,
                fontScale = fontScale,
                revealedHeimuIds = revealedHeimuIds,
                onToggleHeimu = onToggleHeimu,
                onWikiLinkClick = onWikiLinkClick,
                onRedLinkClick = onRedLinkClick,
                onExternalLinkClick = onExternalLinkClick,
                onFootnoteClick = onFootnoteClick,
                onImageClick = onImageClick,
                modifier = modifier
            )
        }

        is WikiBlock.ScrollableImage -> {
            ScrollableImageCard(
                scrollable = block,
                fontScale = fontScale,
                onImageClick = onImageClick,
                modifier = modifier
            )
        }

        is WikiBlock.GraphicalTimeline -> {
            WikiGraphicalTimelineBlock(
                timeline = block,
                fontScale = fontScale,
                revealedHeimuIds = revealedHeimuIds,
                onToggleHeimu = onToggleHeimu,
                onWikiLinkClick = onWikiLinkClick,
                onRedLinkClick = onRedLinkClick,
                onExternalLinkClick = onExternalLinkClick,
                onFootnoteClick = onFootnoteClick,
                modifier = modifier
            )
        }

        is WikiBlock.FlowDiscussion -> {
            WikiFlowDiscussionBlock(
                discussion = block,
                fontScale = fontScale,
                revealedHeimuIds = revealedHeimuIds,
                onToggleHeimu = onToggleHeimu,
                onWikiLinkClick = onWikiLinkClick,
                onRedLinkClick = onRedLinkClick,
                onExternalLinkClick = onExternalLinkClick,
                onFootnoteClick = onFootnoteClick,
                onImageClick = onImageClick,
                onUserProfileClick = onUserProfileClick,
                onFlowReplyClick = onFlowReplyClick,
                onFlowNewTopicClick = onFlowNewTopicClick,
                extraTopics = flowExtraTopics,
                hasMoreTopics = flowHasMoreTopics,
                isLoadingMoreTopics = flowIsLoadingMore,
                loadMoreError = flowLoadMoreError,
                onLoadMoreTopics = onFlowLoadMoreClick,
                modifier = modifier
            )
        }

        is WikiBlock.ThbCalendar -> {
            cc.thbwiki.reader.ui.components.templates.calendar.ThbCalendarCard(
                onWikiLinkClick = onWikiLinkClick,
                onExternalLinkClick = onExternalLinkClick,
                modifier = modifier
            )
        }

        is WikiBlock.Thd2HeroCard -> {
            cc.thbwiki.reader.ui.components.templates.thd2.Thd2HeroCardView(
                hero = block,
                onImageClick = onImageClick,
                modifier = modifier
            )
        }

        is WikiBlock.Thd2SkillCard -> {
            cc.thbwiki.reader.ui.components.templates.thd2.Thd2SkillCardView(
                skill = block,
                fontScale = fontScale,
                revealedHeimuIds = revealedHeimuIds,
                onToggleHeimu = onToggleHeimu,
                onWikiLinkClick = onWikiLinkClick,
                onRedLinkClick = onRedLinkClick,
                onExternalLinkClick = onExternalLinkClick,
                onFootnoteClick = onFootnoteClick,
                onImageClick = onImageClick,
                modifier = modifier
            )
        }

        is WikiBlock.Thd2TalentTree -> {
            cc.thbwiki.reader.ui.components.templates.thd2.Thd2TalentTreeCard(
                tree = block,
                fontScale = fontScale,
                revealedHeimuIds = revealedHeimuIds,
                onToggleHeimu = onToggleHeimu,
                onWikiLinkClick = onWikiLinkClick,
                onRedLinkClick = onRedLinkClick,
                onExternalLinkClick = onExternalLinkClick,
                onFootnoteClick = onFootnoteClick,
                modifier = modifier
            )
        }

        is WikiBlock.Thd2SkillBuild -> {
            cc.thbwiki.reader.ui.components.templates.thd2.Thd2SkillBuildCard(
                build = block,
                onImageClick = onImageClick,
                modifier = modifier
            )
        }

        is WikiBlock.ItemIconStrip -> {
            cc.thbwiki.reader.ui.components.templates.thd2.ItemIconStripView(
                strip = block,
                onWikiLinkClick = onWikiLinkClick,
                onImageClick = onImageClick,
                modifier = modifier
            )
        }

        is WikiBlock.PluginBlock -> {
            when (block.pluginId) {
                cc.thbwiki.reader.ui.components.plugins.SandboxWebGamePlugin.PLUGIN_ID -> {
                    cc.thbwiki.reader.ui.components.plugins.SandboxWebGamePlugin.Render(
                        payload = block.payload,
                        onWikiLinkClick = onWikiLinkClick,
                        modifier = modifier
                    )
                }

                cc.thbwiki.reader.data.directory.eventworks.EventWorksDirectoryPlugin.PLUGIN_ID -> {
                    val payload = block.payload as? cc.thbwiki.reader.data.directory.eventworks.EventWorksDirectoryPayload
                    if (payload != null) {
                        cc.thbwiki.reader.ui.components.templates.eventworks.EventWorksDirectoryView(
                            payload = payload,
                            onWikiLinkClick = onWikiLinkClick,
                            onExternalLinkClick = onExternalLinkClick,
                            modifier = modifier
                        )
                    }
                }

                cc.thbwiki.reader.data.parser.templates.filterdict.FilterDictionaryPlugin.PLUGIN_ID -> {
                    val dictData = block.payload as? cc.thbwiki.reader.data.parser.templates.filterdict.FilterDictionaryData
                    if (dictData != null) {
                        cc.thbwiki.reader.ui.components.templates.filterdict.FilterableDictionaryView(
                            data = dictData,
                            fontScale = fontScale,
                            revealedHeimuIds = revealedHeimuIds,
                            onToggleHeimu = onToggleHeimu,
                            onWikiLinkClick = onWikiLinkClick,
                            onRedLinkClick = onRedLinkClick,
                            onExternalLinkClick = onExternalLinkClick,
                            onFootnoteClick = onFootnoteClick,
                            onImageClick = onImageClick,
                            modifier = modifier
                        )
                    }
                }

                cc.thbwiki.reader.data.parser.templates.musictemplate.MusicTemplateCatalogPlugin.PLUGIN_ID -> {
                    val catalogData = block.payload as? cc.thbwiki.reader.data.parser.templates.musictemplate.MusicTemplateCatalogData
                    if (catalogData != null) {
                        cc.thbwiki.reader.ui.components.templates.musictemplate.MusicTemplateCatalogView(
                            initialData = catalogData,
                            onWikiLinkClick = onWikiLinkClick,
                            modifier = modifier
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun NestedListView(
    items: List<ListItemNode>,
    ordered: Boolean,
    depth: Int,
    fontScale: Float,
    revealedHeimuIds: Set<String>,
    onToggleHeimu: (String) -> Unit,
    onWikiLinkClick: (String) -> Unit,
    onRedLinkClick: (String) -> Unit,
    onExternalLinkClick: (String) -> Unit,
    onFootnoteClick: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = if (depth > 0) 18.dp else 0.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        items.forEachIndexed { idx, item ->
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (item.spans.isNotEmpty()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.Top
                    ) {
                        if (ordered) {
                            Text(
                                text = "${idx + 1}.",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier
                                    .width(24.dp)
                                    .padding(top = 2.dp)
                            )
                        } else {
                            Text(
                                text = "»",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = if (depth == 0) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)
                                },
                                modifier = Modifier
                                    .width(18.dp)
                                    .padding(top = 1.dp)
                            )
                        }
                        if (item.backlinks.size == 1) {
                            val singleBacklink = item.backlinks.first()
                            FootnoteBacklinkPill(
                                backlink = singleBacklink,
                                showLabel = false,
                                onClick = { onWikiLinkClick("#${singleBacklink.anchorId}") },
                                modifier = Modifier.padding(top = 1.dp, end = 6.dp)
                            )
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            WikiRichText(
                                spans = item.spans,
                                fontScale = fontScale,
                                revealedHeimuIds = revealedHeimuIds,
                                onToggleHeimu = onToggleHeimu,
                                onWikiLinkClick = onWikiLinkClick,
                                onRedLinkClick = onRedLinkClick,
                                onExternalLinkClick = onExternalLinkClick,
                                onFootnoteClick = onFootnoteClick,
                                modifier = Modifier.fillMaxWidth()
                            )
                            if (item.backlinks.size > 1) {
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    item.backlinks.forEach { backlink ->
                                        FootnoteBacklinkPill(
                                            backlink = backlink,
                                            showLabel = true,
                                            onClick = { onWikiLinkClick("#${backlink.anchorId}") }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                if (item.children.isNotEmpty()) {
                    NestedListView(
                        items = item.children,
                        ordered = item.childrenOrdered,
                        depth = depth + 1,
                        fontScale = fontScale,
                        revealedHeimuIds = revealedHeimuIds,
                        onToggleHeimu = onToggleHeimu,
                        onWikiLinkClick = onWikiLinkClick,
                        onRedLinkClick = onRedLinkClick,
                        onExternalLinkClick = onExternalLinkClick,
                        onFootnoteClick = onFootnoteClick
                    )
                }
            }
        }
    }
}

@Composable
private fun FootnoteBacklinkPill(
    backlink: FootnoteBacklink,
    showLabel: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.78f),
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(
                horizontal = if (showLabel) 6.dp else 5.dp,
                vertical = 3.dp
            ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.North,
                contentDescription = "返回原文",
                modifier = Modifier.size(13.dp)
            )
            if (showLabel && backlink.label.isNotBlank() && backlink.label != "↑") {
                Text(
                    text = backlink.label,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1
                )
            }
        }
    }
}

/**
 * Coordinates scrollable content inside Material 3 ModalBottomSheet so flinging or scrolling
 * to either the top or bottom boundary transitions smoothly into native stretch overscroll
 * without jolting/pausing the ModalBottomSheet anchor, while preserving direct
 * pull-down-to-dismiss when already at the top.
 *
 * Note: For `Column(... .verticalScroll(...))`, place `.nestedScroll(...)` BEFORE
 * `.verticalScroll(...)` so it sits between `ModalBottomSheet` and the scrollable child.
 */
@Composable
fun rememberSmoothBottomSheetNestedScroll(): NestedScrollConnection = remember {
    object : NestedScrollConnection {
        private var listScrolledDownwardInGesture = false

        override fun onPostScroll(
            consumed: Offset,
            available: Offset,
            source: NestedScrollSource
        ): Offset {
            if (consumed.y > 0f) {
                listScrolledDownwardInGesture = true
            } else if (consumed.y < 0f) {
                listScrolledDownwardInGesture = false
            }
            if (available.y > 0f && (source == NestedScrollSource.SideEffect || listScrolledDownwardInGesture)) {
                return Offset(0f, available.y)
            }
            if (available.y < 0f) {
                return Offset(0f, available.y)
            }
            return Offset.Zero
        }

        override suspend fun onPostFling(
            consumed: Velocity,
            available: Velocity
        ): Velocity {
            val absorbTop = available.y > 0f && (consumed.y > 0f || listScrolledDownwardInGesture)
            val absorbBottom = available.y < 0f
            listScrolledDownwardInGesture = false
            return if (absorbTop || absorbBottom) Velocity(0f, available.y) else Velocity.Zero
        }
    }
}

private val RAW_IMAGE_FILENAME_REGEX = Regex(
    """^[^\n]{1,120}\.(?:png|jpe?g|gif|webp|svg|bmp)$""",
    RegexOption.IGNORE_CASE
)

private fun isRawImageFilename(caption: String): Boolean {
    val trimmed = caption.trim()
    if (trimmed.isEmpty()) return false
    return RAW_IMAGE_FILENAME_REGEX.matches(trimmed)
}

