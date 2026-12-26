package cc.thbwiki.reader.ui.components.templates

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import cc.thbwiki.reader.data.model.WikiBlock
import cc.thbwiki.reader.ui.components.expressivePressMotion
import cc.thbwiki.reader.ui.theme.LocalThbReduceMotion

/**
 * Decoupled Material 3 Expressive Prev/Next Chapter Pager bar with directional arrow spring nudge
 * and tactile press physics. Supports both single-route navigation and multi-branch routes
 * (e.g. `东方永夜抄/Stage 5` linking to both `Stage 4A` / `Stage 4B` and `Stage 6A` / `Stage 6B`).
 */
@Composable
fun PagePagerBar(
    pager: WikiBlock.PagePager,
    onNavigate: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val prevLinks = pager.resolvedPrevLinks
    val nextLinks = pager.resolvedNextLinks
    val reduceMotion = LocalThbReduceMotion.current

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (prevLinks.isNotEmpty()) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    prevLinks.forEach { link ->
                        val interaction = remember(link.targetPage) { MutableInteractionSource() }
                        val pressed by interaction.collectIsPressedAsState()
                        val arrowShift by animateDpAsState(
                            targetValue = if (pressed && !reduceMotion) (-3).dp else 0.dp,
                            animationSpec = if (reduceMotion) snap() else MaterialTheme.motionScheme.fastSpatialSpec(),
                            label = "pagerPrevNudge"
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .expressivePressMotion(interaction)
                                .clip(MaterialTheme.shapes.small)
                                .clickable(
                                    interactionSource = interaction,
                                    indication = androidx.compose.material3.ripple(),
                                    role = Role.Button
                                ) { onNavigate(link.targetPage) }
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier
                                    .size(18.dp)
                                    .offset(x = arrowShift)
                            )
                            Spacer(Modifier.width(2.dp))
                            Text(
                                text = link.title,
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            } else {
                Spacer(Modifier.weight(1f))
            }

            if (!pager.centerTitle.isNullOrBlank()) {
                val centerNavigable = !pager.centerTarget.isNullOrBlank()
                val centerInteraction = remember(pager.centerTarget) { MutableInteractionSource() }
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f),
                    modifier = Modifier
                        .padding(horizontal = 4.dp)
                        .then(
                            if (centerNavigable) Modifier.expressivePressMotion(centerInteraction)
                            else Modifier
                        )
                        .clip(CircleShape)
                        .clickable(
                            enabled = centerNavigable,
                            interactionSource = centerInteraction,
                            indication = androidx.compose.material3.ripple(),
                            role = Role.Button
                        ) {
                            pager.centerTarget?.let(onNavigate)
                        }
                ) {
                    Text(
                        text = pager.centerTitle,
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
            }

            if (nextLinks.isNotEmpty()) {
                Column(
                    modifier = Modifier.weight(1f),
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    nextLinks.forEach { link ->
                        val interaction = remember(link.targetPage) { MutableInteractionSource() }
                        val pressed by interaction.collectIsPressedAsState()
                        val arrowShift by animateDpAsState(
                            targetValue = if (pressed && !reduceMotion) 3.dp else 0.dp,
                            animationSpec = if (reduceMotion) snap() else MaterialTheme.motionScheme.fastSpatialSpec(),
                            label = "pagerNextNudge"
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .expressivePressMotion(interaction)
                                .clip(MaterialTheme.shapes.small)
                                .clickable(
                                    interactionSource = interaction,
                                    indication = androidx.compose.material3.ripple(),
                                    role = Role.Button
                                ) { onNavigate(link.targetPage) }
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.End,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = link.title,
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(Modifier.width(2.dp))
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier
                                    .size(18.dp)
                                    .offset(x = arrowShift)
                            )
                        }
                    }
                }
            } else {
                Spacer(Modifier.weight(1f))
            }
        }
    }
}
