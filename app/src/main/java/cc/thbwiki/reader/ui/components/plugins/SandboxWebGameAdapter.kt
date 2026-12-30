package cc.thbwiki.reader.ui.components.plugins

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import cc.thbwiki.reader.data.model.WikiBlock
import cc.thbwiki.reader.data.parser.templates.BlockDispatchContext
import cc.thbwiki.reader.data.parser.templates.BlockDispatchOutcome
import cc.thbwiki.reader.data.parser.templates.BlockTemplateHandler
import cc.thbwiki.reader.ui.theme.LocalThbReduceMotion
import org.jsoup.nodes.Element

/**
 * 100% self-contained, removable special-page plugin for THBWiki `沙盒/网页游戏`.
 *
 * Deleting this file (and its 1-line registration in BlockTemplateRegistry / WikiBlockRenderer)
 * leaves zero residue on any generic model, table parser, or navigation component.
 */
object SandboxWebGamePlugin {

    const val PLUGIN_ID = "sandbox_web_game"
    private const val PAGE_SIGNATURE = "沙盒/网页游戏"
    private val COORD_TUPLE_REGEX = Regex("""^\(\s*-?\d+(?:\s*,\s*-?\d+){2,}\s*\)$""")

    enum class CellKind {
        EMPTY,
        PLAYER,
        ENEMY,
        ATTACK,
        EXPLOSION,
        OTHER
    }

    @Immutable
    data class Cell(
        val kind: CellKind,
        val glyph: String = "",
        val rawBgColor: String = ""
    )

    @Immutable
    data class Controls(
        val upTarget: String? = null,
        val downTarget: String? = null,
        val leftTarget: String? = null,
        val rightTarget: String? = null,
        val attackTarget: String? = null,
        val restartTarget: String? = null
    )

    @Immutable
    data class BoardState(
        val rows: List<List<Cell>>,
        val controls: Controls,
        val statusBanner: String? = null,
        val debugCoords: String? = null
    )

    val blockHandler: BlockTemplateHandler = object : BlockTemplateHandler {
        override val id: String = PLUGIN_ID
        override val priority: Int = 186

        override fun matches(el: Element, ctx: BlockDispatchContext): Boolean {
            val tag = el.tagName().lowercase()
            return when (tag) {
                "p" -> isControlParagraph(el) || isTrailingCoordsParagraph(el)
                "table" -> isGameBoardTable(el)
                else -> false
            }
        }

        override fun parse(el: Element, ctx: BlockDispatchContext): BlockDispatchOutcome {
            val tag = el.tagName().lowercase()
            if (tag == "p") {
                // Control paragraph and trailing `(ena,enb,enc,end,state)` paragraph are
                // merged into the board card when the 9x9 table is parsed.
                return BlockDispatchOutcome.Ignore
            }
            if (tag == "table" && isGameBoardTable(el)) {
                val state = parseBoardState(el, ctx) ?: return BlockDispatchOutcome.Pass
                return BlockDispatchOutcome.Handled(
                    listOf(
                        WikiBlock.PluginBlock(
                            pluginId = PLUGIN_ID,
                            searchSummary = "沙盒 网页游戏 棋盘",
                            payload = state
                        )
                    )
                )
            }
            return BlockDispatchOutcome.Pass
        }
    }

    private fun isControlParagraph(el: Element): Boolean {
        val next = el.nextElementSibling() ?: return false
        if (!isGameBoardTable(next)) return false
        val anchors = el.select("span.plainlinks a[href], a[href]")
        if (anchors.size < 4) return false
        val labels = anchors.map { it.text().trim() }.toSet()
        return ("↑" in labels && "↓" in labels) || ("攻击" in labels && "重新开始" in labels)
    }

    private fun isTrailingCoordsParagraph(el: Element): Boolean {
        val prev = el.previousElementSibling() ?: return false
        if (!isGameBoardTable(prev)) return false
        val text = el.text().trim()
        return COORD_TUPLE_REGEX.matches(text) || text.contains("超过最大运行循环数量")
    }

    private fun isGameBoardTable(el: Element): Boolean {
        if (!el.tagName().equals("table", ignoreCase = true)) return false
        val frame = el.attr("frame").lowercase()
        val rules = el.attr("rules").lowercase()
        if (frame != "border" || rules != "all") return false
        val trs = el.select("> tbody > tr, > tr")
        if (trs.size != 9) return false
        val firstRowCells = trs.firstOrNull()?.select("> td, > th")?.size ?: 0
        if (firstRowCells != 9) return false
        // Verify at least one cell carries a legacy `bgcolor` or direction arrow, or sibling has game controls
        val hasBgColor = el.select("td[bgcolor]").isNotEmpty()
        val prevHasGameLink = el.previousElementSibling()
            ?.select("a[href]")
            ?.any { it.attr("href").contains("%E6%B2%99%E7%9B%92") || it.attr("href").contains(PAGE_SIGNATURE) }
            ?: false
        return hasBgColor || prevHasGameLink
    }

    internal fun parseBoardState(tableEl: Element, ctx: BlockDispatchContext): BoardState? {
        val trs = tableEl.select("> tbody > tr, > tr")
        if (trs.size != 9) return null

        val grid = trs.map { tr ->
            tr.select("> td, > th").map { td ->
                val bg = td.attr("bgcolor").trim().lowercase()
                val glyph = td.text().replace("\u3000", "").trim()
                val kind = when {
                    bg == "blue" || bg == "#0000ff" -> CellKind.PLAYER
                    bg == "red" || bg == "#ff0000" -> CellKind.ENEMY
                    bg == "yellow" || bg == "#ffff00" -> CellKind.ATTACK
                    bg == "orange" || bg == "#ffa500" -> CellKind.EXPLOSION
                    bg.isNotEmpty() -> CellKind.OTHER
                    else -> CellKind.EMPTY
                }
                Cell(kind = kind, glyph = glyph, rawBgColor = bg)
            }
        }

        var up: String? = null
        var down: String? = null
        var left: String? = null
        var right: String? = null
        var attack: String? = null
        var restart: String? = null

        val prev = tableEl.previousElementSibling()
        prev?.select("a[href]")?.forEach { a ->
            val target = ctx.templateContext.extractWikiTarget(a) ?: return@forEach
            when (a.text().trim()) {
                "↑" -> up = target
                "↓" -> down = target
                "←" -> left = target
                "→" -> right = target
                "攻击" -> attack = target
                "重新开始" -> restart = target
            }
        }

        var coords: String? = null
        var statusBanner: String? = null
        val next = tableEl.nextElementSibling()
        if (next != null && next.tagName().equals("p", ignoreCase = true)) {
            val txt = next.text().trim()
            if (COORD_TUPLE_REGEX.matches(txt)) {
                coords = txt
            } else if (txt.contains("超过最大运行循环数量") || txt.contains("胜利") || txt.contains("失败") || txt.contains("游戏结束")) {
                statusBanner = txt
            }
        }
        // Check if control paragraph itself carries win/lose text
        val prevText = prev?.text()?.trim().orEmpty()
        if (statusBanner == null) {
            when {
                prevText.contains("胜利") || prevText.contains("通关") -> statusBanner = "恭喜胜利！所有敌机已被歼灭"
                prevText.contains("失败") || prevText.contains("阵亡") || prevText.contains("GAME OVER", ignoreCase = true) -> statusBanner = "游戏结束，点击重新开始再来一局"
            }
        }

        return BoardState(
            rows = grid,
            controls = Controls(
                upTarget = up,
                downTarget = down,
                leftTarget = left,
                rightTarget = right,
                attackTarget = attack,
                restartTarget = restart ?: PAGE_SIGNATURE
            ),
            statusBanner = statusBanner,
            debugCoords = coords
        )
    }

    @Composable
    fun Render(
        payload: Any,
        onWikiLinkClick: (String) -> Unit,
        modifier: Modifier = Modifier
    ) {
        val state = payload as? BoardState ?: return
        val haptic = LocalHapticFeedback.current
        val reduceMotion = LocalThbReduceMotion.current

        val enemyCount = state.rows.sumOf { row -> row.count { it.kind == CellKind.ENEMY } }
        val hasPlayer = state.rows.any { row -> row.any { it.kind == CellKind.PLAYER } }

        fun fireAction(target: String?) {
            if (target.isNullOrBlank()) return
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onWikiLinkClick(target)
        }

        Surface(
            modifier = modifier.fillMaxWidth(),
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Header status bar
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.primaryContainer
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.SportsEsports,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier
                                    .padding(6.dp)
                                    .size(18.dp)
                            )
                        }
                        Text(
                            text = "沙盒 · 9×9 棋盘",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }

                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (enemyCount == 0 && hasPlayer) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f)
                        }
                    ) {
                        Text(
                            text = when {
                                !hasPlayer -> "自机被击毁"
                                enemyCount == 0 -> "全歼胜利！"
                                else -> "剩余敌机 $enemyCount"
                            },
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = if (enemyCount == 0 && hasPlayer) {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            } else {
                                MaterialTheme.colorScheme.onErrorContainer
                            },
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }

                // Optional status / BUG banner
                if (!state.statusBanner.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.tertiaryContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = state.statusBanner,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp)
                        )
                    }
                }

                // 9x9 Expressive Square Grid
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .fillMaxWidth(0.92f)
                        .aspectRatio(1f)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(6.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        state.rows.forEach { row ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f),
                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                row.forEach { cell ->
                                    GameBoardCell(
                                        cell = cell,
                                        reduceMotion = reduceMotion,
                                        modifier = Modifier
                                            .weight(1f)
                                            .fillMaxSize()
                                    )
                                }
                            }
                        }
                    }
                }

                // Handheld-style MD3E Controller (D-Pad left, Attack + Restart right)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    // D-Pad
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        FilledTonalIconButton(
                            onClick = { fireAction(state.controls.upTarget) },
                            enabled = state.controls.upTarget != null,
                            modifier = Modifier.size(46.dp),
                            shape = RoundedCornerShape(14.dp),
                            colors = IconButtonDefaults.filledTonalIconButtonColors(
                                containerColor = MaterialTheme.colorScheme.secondaryContainer
                            )
                        ) {
                            Icon(Icons.Rounded.KeyboardArrowUp, contentDescription = "向上移动")
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            FilledTonalIconButton(
                                onClick = { fireAction(state.controls.leftTarget) },
                                enabled = state.controls.leftTarget != null,
                                modifier = Modifier.size(46.dp),
                                shape = RoundedCornerShape(14.dp),
                                colors = IconButtonDefaults.filledTonalIconButtonColors(
                                    containerColor = MaterialTheme.colorScheme.secondaryContainer
                                )
                            ) {
                                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, contentDescription = "向左移动")
                            }
                            Spacer(modifier = Modifier.size(46.dp))
                            FilledTonalIconButton(
                                onClick = { fireAction(state.controls.rightTarget) },
                                enabled = state.controls.rightTarget != null,
                                modifier = Modifier.size(46.dp),
                                shape = RoundedCornerShape(14.dp),
                                colors = IconButtonDefaults.filledTonalIconButtonColors(
                                    containerColor = MaterialTheme.colorScheme.secondaryContainer
                                )
                            ) {
                                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = "向右移动")
                            }
                        }
                        FilledTonalIconButton(
                            onClick = { fireAction(state.controls.downTarget) },
                            enabled = state.controls.downTarget != null,
                            modifier = Modifier.size(46.dp),
                            shape = RoundedCornerShape(14.dp),
                            colors = IconButtonDefaults.filledTonalIconButtonColors(
                                containerColor = MaterialTheme.colorScheme.secondaryContainer
                            )
                        ) {
                            Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "向下移动")
                        }
                    }

                    // Action Buttons (Attack & Restart)
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(start = 18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        horizontalAlignment = Alignment.End
                    ) {
                        Button(
                            onClick = { fireAction(state.controls.attackTarget) },
                            enabled = state.controls.attackTarget != null,
                            shape = RoundedCornerShape(18.dp),
                            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Rounded.Bolt, contentDescription = null, modifier = Modifier.size(20.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "攻击",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        OutlinedButton(
                            onClick = { fireAction(state.controls.restartTarget) },
                            shape = RoundedCornerShape(16.dp),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "重新开始",
                                style = MaterialTheme.typography.labelLarge
                            )
                        }

                        if (!state.debugCoords.isNullOrBlank()) {
                            Text(
                                text = "状态码 ${state.debugCoords}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f)
                            )
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun GameBoardCell(
        cell: Cell,
        reduceMotion: Boolean,
        modifier: Modifier = Modifier
    ) {
        val targetColor = when (cell.kind) {
            CellKind.PLAYER -> Color(0xFF2962FF)
            CellKind.ENEMY -> Color(0xFFD93025)
            CellKind.ATTACK -> Color(0xFFFFCA28)
            CellKind.EXPLOSION -> Color(0xFFFF7043)
            CellKind.OTHER -> MaterialTheme.colorScheme.tertiary
            CellKind.EMPTY -> MaterialTheme.colorScheme.surfaceContainerLowest
        }
        val animatedBg by animateColorAsState(
            targetValue = targetColor,
            animationSpec = if (reduceMotion) snap() else spring(),
            label = "sandbox_cell_bg"
        )
        val shape = RoundedCornerShape(6.dp)
        Box(
            modifier = modifier
                .clip(shape)
                .background(animatedBg)
                .border(
                    width = 0.75.dp,
                    color = if (cell.kind == CellKind.EMPTY) {
                        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                    } else {
                        Color.Transparent
                    },
                    shape = shape
                ),
            contentAlignment = Alignment.Center
        ) {
            if (cell.glyph.isNotEmpty()) {
                Text(
                    text = cell.glyph,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Black,
                    color = if (cell.kind == CellKind.ATTACK) Color(0xFF1F1F1F) else Color.White,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}
