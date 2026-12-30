package cc.thbwiki.reader.ui.components.editor

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cc.thbwiki.reader.ui.theme.ThbCodeFontFamily

@Composable
fun EditorSearchReplaceBar(
    query: String,
    onQueryChange: (String) -> Unit,
    replacement: String,
    onReplacementChange: (String) -> Unit,
    showReplace: Boolean,
    onToggleShowReplace: () -> Unit,
    matchCase: Boolean,
    onToggleMatchCase: () -> Unit,
    useRegex: Boolean,
    onToggleUseRegex: () -> Unit,
    wholeWord: Boolean,
    onToggleWholeWord: () -> Unit,
    matchCount: Int,
    currentMatchIndex: Int,
    regexError: Boolean,
    canEdit: Boolean,
    focusTrigger: Int,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onReplaceCurrent: () -> Unit,
    onReplaceAll: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val searchFocusRequester = remember { FocusRequester() }

    LaunchedEffect(focusTrigger) {
        runCatching { searchFocusRequester.requestFocus() }
    }

    val cs = MaterialTheme.colorScheme
    val hasMatches = matchCount > 0 && !regexError

    Surface(
        color = cs.surfaceContainerLow,
        tonalElevation = 1.dp,
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            // Row 1: Find input + match counter + prev/next/close
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (canEdit) {
                    IconButton(
                        onClick = onToggleShowReplace,
                        modifier = Modifier.size(28.dp)
                    ) {
                        Icon(
                            imageVector = if (showReplace) {
                                Icons.Rounded.KeyboardArrowDown
                            } else {
                                Icons.Rounded.KeyboardArrowRight
                            },
                            contentDescription = if (showReplace) "收起替换" else "展开替换",
                            tint = cs.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                // Search text input box
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = cs.surfaceContainerHighest.copy(alpha = 0.72f),
                    border = BorderStroke(
                        width = 0.8.dp,
                        color = if (regexError) cs.error.copy(alpha = 0.8f) else cs.outlineVariant.copy(alpha = 0.6f)
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .height(34.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = null,
                            tint = cs.onSurfaceVariant.copy(alpha = 0.7f),
                            modifier = Modifier.size(15.dp)
                        )
                        Box(
                            modifier = Modifier.weight(1f),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            if (query.isEmpty()) {
                                Text(
                                    text = "查找",
                                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp),
                                    color = cs.onSurfaceVariant.copy(alpha = 0.6f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            BasicTextField(
                                value = query,
                                onValueChange = onQueryChange,
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodySmall.copy(
                                    fontSize = 13.sp,
                                    color = cs.onSurface
                                ),
                                cursorBrush = SolidColor(cs.primary),
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                keyboardActions = KeyboardActions(
                                    onSearch = { onNext() }
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .focusRequester(searchFocusRequester)
                            )
                        }

                        // Match count / status indicator
                        val statusText = when {
                            query.isEmpty() -> null
                            regexError -> "正则无效"
                            matchCount == 0 -> "无结果"
                            currentMatchIndex in 0 until matchCount -> "${currentMatchIndex + 1}/$matchCount"
                            else -> "$matchCount"
                        }
                        if (statusText != null) {
                            Text(
                                text = statusText,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 11.sp,
                                    fontFamily = ThbCodeFontFamily,
                                    fontWeight = FontWeight.Medium
                                ),
                                color = if (regexError || (query.isNotEmpty() && matchCount == 0)) {
                                    cs.error
                                } else {
                                    cs.onSurfaceVariant
                                },
                                maxLines = 1,
                                softWrap = false
                            )
                        }

                        if (query.isNotEmpty()) {
                            Box(
                                modifier = Modifier
                                    .size(20.dp)
                                    .clip(CircleShape)
                                    .clickable(
                                        role = Role.Button,
                                        onClickLabel = "清空",
                                        onClick = { onQueryChange("") }
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "清空",
                                    tint = cs.onSurfaceVariant,
                                    modifier = Modifier.size(13.dp)
                                )
                            }
                        }
                    }
                }

                IconButton(
                    onClick = onPrevious,
                    enabled = hasMatches,
                    modifier = Modifier.size(28.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.KeyboardArrowUp,
                        contentDescription = "上一个",
                        tint = if (hasMatches) cs.onSurface else cs.onSurfaceVariant.copy(alpha = 0.35f),
                        modifier = Modifier.size(20.dp)
                    )
                }

                IconButton(
                    onClick = onNext,
                    enabled = hasMatches,
                    modifier = Modifier.size(28.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.KeyboardArrowDown,
                        contentDescription = "下一个",
                        tint = if (hasMatches) cs.onSurface else cs.onSurfaceVariant.copy(alpha = 0.35f),
                        modifier = Modifier.size(20.dp)
                    )
                }

                IconButton(
                    onClick = onClose,
                    modifier = Modifier.size(28.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "关闭",
                        tint = cs.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            // Row 2: Compact search option toggles
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = if (canEdit) 32.dp else 0.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                SearchOptionChip(
                    label = "Aa",
                    selected = matchCase,
                    enabled = true,
                    monospace = true,
                    onClick = onToggleMatchCase
                )
                SearchOptionChip(
                    label = ".*",
                    selected = useRegex,
                    enabled = true,
                    monospace = true,
                    onClick = onToggleUseRegex
                )
                SearchOptionChip(
                    label = "全词",
                    selected = wholeWord && !useRegex,
                    enabled = !useRegex,
                    monospace = false,
                    onClick = onToggleWholeWord
                )
                Spacer(modifier = Modifier.weight(1f))
                if (canEdit) {
                    SearchOptionChip(
                        label = if (showReplace) "隐藏替换" else "替换",
                        selected = showReplace,
                        enabled = true,
                        monospace = false,
                        onClick = onToggleShowReplace
                    )
                }
            }

            // Row 3: Optional Replace row
            AnimatedVisibility(
                visible = canEdit && showReplace,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 32.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = cs.surfaceContainerHighest.copy(alpha = 0.72f),
                        border = BorderStroke(0.8.dp, cs.outlineVariant.copy(alpha = 0.6f)),
                        modifier = Modifier
                            .weight(1f)
                            .height(32.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            if (replacement.isEmpty()) {
                                Text(
                                    text = "替换为",
                                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp),
                                    color = cs.onSurfaceVariant.copy(alpha = 0.6f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            BasicTextField(
                                value = replacement,
                                onValueChange = onReplacementChange,
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodySmall.copy(
                                    fontSize = 13.sp,
                                    color = cs.onSurface
                                ),
                                cursorBrush = SolidColor(cs.primary),
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                                keyboardActions = KeyboardActions(
                                    onDone = {
                                        if (hasMatches) onReplaceCurrent()
                                    }
                                ),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }

                    SearchActionPill(
                        label = "替换",
                        enabled = hasMatches,
                        onClick = onReplaceCurrent
                    )
                    SearchActionPill(
                        label = "全部",
                        enabled = hasMatches,
                        onClick = onReplaceAll
                    )
                }
            }
        }
        HorizontalDivider(
            thickness = 0.6.dp,
            color = cs.outlineVariant.copy(alpha = 0.65f)
        )
    }
}

@Composable
private fun SearchOptionChip(
    label: String,
    selected: Boolean,
    enabled: Boolean,
    monospace: Boolean,
    onClick: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val bgColor = when {
        !enabled -> cs.surfaceContainerHigh.copy(alpha = 0.35f)
        selected -> cs.primaryContainer
        else -> cs.surfaceContainerHigh
    }
    val textColor = when {
        !enabled -> cs.onSurfaceVariant.copy(alpha = 0.38f)
        selected -> cs.onPrimaryContainer
        else -> cs.onSurfaceVariant
    }
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(7.dp))
            .background(bgColor)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 3.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 11.sp,
                lineHeight = 14.sp,
                fontFamily = if (monospace) ThbCodeFontFamily else FontFamily.Default,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
            ),
            color = textColor,
            maxLines = 1,
            softWrap = false
        )
    }
}

@Composable
private fun SearchActionPill(
    label: String,
    enabled: Boolean,
    onClick: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    Box(
        modifier = Modifier
            .height(32.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(
                if (enabled) cs.secondaryContainer
                else cs.surfaceContainerHigh.copy(alpha = 0.45f)
            )
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium
            ),
            color = if (enabled) cs.onSecondaryContainer else cs.onSurfaceVariant.copy(alpha = 0.38f),
            maxLines = 1,
            softWrap = false
        )
    }
}
