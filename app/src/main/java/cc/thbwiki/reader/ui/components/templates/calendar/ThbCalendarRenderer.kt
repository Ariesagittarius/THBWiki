package cc.thbwiki.reader.ui.components.templates.calendar

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.EventAvailable
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Today
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import cc.thbwiki.reader.data.calendar.ThbCalendarCategory
import cc.thbwiki.reader.data.calendar.ThbCalendarEvent
import cc.thbwiki.reader.data.calendar.ThbCalendarRepository
import cc.thbwiki.reader.ui.theme.LocalThbReduceMotion
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter

private val WEEKDAY_LABELS = listOf("一", "二", "三", "四", "五", "六", "日")
private val AGENDA_DATE_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("M月d日")

/**
 * Native Material 3 Expressive calendar widget for THBWiki `{{日历}}` (`calendar.thwiki.cc`).
 * Fully decoupled from generic article/table renderers.
 */
@Composable
fun ThbCalendarCard(
    onWikiLinkClick: (String) -> Unit,
    onExternalLinkClick: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val today = remember { LocalDate.now() }
    val reduceMotion = LocalThbReduceMotion.current
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current

    var displayedYear by rememberSaveable { mutableIntStateOf(today.year) }
    var displayedMonth by rememberSaveable { mutableIntStateOf(today.monthValue) }
    var selectedDateIso by rememberSaveable { mutableStateOf(today.toString()) }
    var activeCategoryName by rememberSaveable { mutableStateOf<String?>(null) }
    var reloadNonce by remember { mutableIntStateOf(0) }

    val displayedYm = remember(displayedYear, displayedMonth) { YearMonth.of(displayedYear, displayedMonth) }
    val selectedDate = remember(selectedDateIso) {
        runCatching { LocalDate.parse(selectedDateIso) }.getOrDefault(today)
    }
    val activeCategory = remember(activeCategoryName) {
        activeCategoryName?.let { name -> ThbCalendarCategory.entries.firstOrNull { it.name == name } }
    }

    var events by remember { mutableStateOf<List<ThbCalendarEvent>>(ThbCalendarRepository.getCachedMonth(displayedYm).orEmpty()) }
    var isLoading by remember { mutableStateOf(ThbCalendarRepository.getCachedMonth(displayedYm) == null) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(displayedYm, reloadNonce) {
        val cached = if (reloadNonce == 0) ThbCalendarRepository.getCachedMonth(displayedYm) else null
        if (cached != null) {
            events = cached
            isLoading = false
            errorMessage = null
            return@LaunchedEffect
        }
        isLoading = true
        errorMessage = null
        ThbCalendarRepository.fetchMonth(displayedYm, forceRefresh = reloadNonce > 0)
            .onSuccess { list ->
                events = list
                isLoading = false
                errorMessage = null
            }
            .onFailure { err ->
                isLoading = false
                errorMessage = err.message ?: "网络请求失败"
            }
    }

    val filteredEvents = remember(events, activeCategory) {
        if (activeCategory == null) events else events.filter { it.category == activeCategory }
    }

    val eventsByDay = remember(filteredEvents, displayedYm) {
        val map = HashMap<LocalDate, MutableList<ThbCalendarEvent>>()
        val monthStart = displayedYm.atDay(1)
        val monthEnd = displayedYm.atEndOfMonth()
        for (ev in filteredEvents) {
            var cur = if (ev.startDate.isBefore(monthStart)) monthStart else ev.startDate
            val end = if (ev.endDate.isAfter(monthEnd)) monthEnd else ev.endDate
            while (!cur.isAfter(end)) {
                map.getOrPut(cur) { mutableListOf() }.add(ev)
                cur = cur.plusDays(1)
            }
        }
        map
    }

    val categoryCounts = remember(events) {
        events.groupingBy { it.category }.eachCount()
    }

    val selectedDayEvents = remember(eventsByDay, selectedDate) {
        eventsByDay[selectedDate].orEmpty()
    }

    fun navigateMonth(delta: Long) {
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        val next = displayedYm.plusMonths(delta)
        displayedYear = next.year
        displayedMonth = next.monthValue
        reloadNonce = 0
        val clampedDay = selectedDate.dayOfMonth.coerceAtMost(next.lengthOfMonth())
        selectedDateIso = next.atDay(clampedDay).toString()
    }

    fun jumpToToday() {
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        displayedYear = today.year
        displayedMonth = today.monthValue
        selectedDateIso = today.toString()
        reloadNonce = 0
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
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // 1. Expressive Month Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.primaryContainer
                    ) {
                        Box(
                            modifier = Modifier.padding(8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CalendarMonth,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                    Column {
                        Text(
                            text = "${displayedYm.year} 年 ${displayedYm.monthValue} 月",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = if (isLoading) "正在同步东方活动日程…" else "本月收录 ${events.size} 项活动",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (displayedYm != YearMonth.from(today) || selectedDate != today) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { jumpToToday() }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Today,
                                    contentDescription = "回到今天",
                                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = "今天",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer
                                )
                            }
                        }
                    }
                    FilledTonalIconButton(
                        onClick = { navigateMonth(-1) },
                        modifier = Modifier.size(34.dp),
                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                        )
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ChevronLeft,
                            contentDescription = "上个月",
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    FilledTonalIconButton(
                        onClick = { navigateMonth(1) },
                        modifier = Modifier.size(34.dp),
                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                        )
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ChevronRight,
                            contentDescription = "下个月",
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            // 2. Category Filter Chips
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                FilterChip(
                    selected = activeCategory == null,
                    onClick = { activeCategoryName = null },
                    label = {
                        Text(
                            text = "全部 (${events.size})",
                            style = MaterialTheme.typography.labelMedium
                        )
                    },
                    shape = RoundedCornerShape(12.dp)
                )
                listOf(
                    ThbCalendarCategory.EXHIBITION,
                    ThbCalendarCategory.MEETUP_LIVE,
                    ThbCalendarCategory.OFFICIAL
                ).forEach { cat ->
                    val count = categoryCounts[cat] ?: 0
                    val dotColor = categoryAccentColor(cat)
                    FilterChip(
                        selected = activeCategory == cat,
                        onClick = {
                            activeCategoryName = if (activeCategory == cat) null else cat.name
                        },
                        leadingIcon = {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(dotColor)
                            )
                        },
                        label = {
                            Text(
                                text = "${cat.displayName} ($count)",
                                style = MaterialTheme.typography.labelMedium
                            )
                        },
                        shape = RoundedCornerShape(12.dp),
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = dotColor.copy(alpha = 0.16f),
                            selectedLabelColor = MaterialTheme.colorScheme.onSurface
                        )
                    )
                }
            }

            // 3. Weekday Header + 7-Column Month Grid
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(modifier = Modifier.fillMaxWidth()) {
                        WEEKDAY_LABELS.forEachIndexed { idx, label ->
                            Text(
                                text = label,
                                modifier = Modifier.weight(1f),
                                textAlign = TextAlign.Center,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = if (idx >= 5) {
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.85f)
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                }
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(2.dp))

                    val cells = remember(displayedYm) { buildMonthGridCells(displayedYm) }
                    cells.chunked(7).forEach { week ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            week.forEach { date ->
                                if (date == null) {
                                    Spacer(
                                        modifier = Modifier
                                            .weight(1f)
                                            .aspectRatio(1f)
                                    )
                                } else {
                                    val dayEvents = eventsByDay[date].orEmpty()
                                    val isToday = date == today
                                    val isSelected = date == selectedDate
                                    CalendarDayCell(
                                        date = date,
                                        isToday = isToday,
                                        isSelected = isSelected,
                                        dayEvents = dayEvents,
                                        reduceMotion = reduceMotion,
                                        onClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            selectedDateIso = date.toString()
                                        },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 4. Selected Day Agenda / Loading / Error
            when {
                isLoading && events.isEmpty() -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 18.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.5.dp
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = "正在加载 ${displayedYm.monthValue} 月活动数据…",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                errorMessage != null && events.isEmpty() -> {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "日历数据加载失败（$errorMessage）",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FilledTonalButton(
                                    onClick = { reloadNonce++ },
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                                ) {
                                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("重试")
                                }
                                OutlinedButton(
                                    onClick = { onExternalLinkClick("https://thwiki.cc/%E6%97%A5%E5%8E%86") },
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                                ) {
                                    Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("浏览器打开")
                                }
                            }
                        }
                    }
                }

                else -> {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            val weekdayStr = weekdayLabel(selectedDate.dayOfWeek)
                            Text(
                                text = "${selectedDate.format(AGENDA_DATE_FMT)} · 周$weekdayStr",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = if (selectedDayEvents.isEmpty()) "无收录活动" else "${selectedDayEvents.size} 项活动",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        AnimatedContent(
                            targetState = selectedDate to selectedDayEvents,
                            transitionSpec = {
                                if (reduceMotion) {
                                    fadeIn(snap()) togetherWith fadeOut(snap())
                                } else {
                                    fadeIn(tween(180)) togetherWith fadeOut(tween(140))
                                }
                            },
                            label = "calendar_day_agenda"
                        ) { (_, dayList) ->
                            if (dayList.isEmpty()) {
                                val nearestEventDate = remember(eventsByDay, selectedDate) {
                                    eventsByDay.keys
                                        .sorted()
                                        .firstOrNull { !it.isBefore(selectedDate) }
                                        ?: eventsByDay.keys.minOrNull()
                                }
                                Surface(
                                    shape = RoundedCornerShape(16.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainer,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 14.dp, vertical = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = "当日暂无收录的东方活动",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        if (nearestEventDate != null && nearestEventDate != selectedDate) {
                                            TextButton(
                                                onClick = { selectedDateIso = nearestEventDate.toString() },
                                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                                            ) {
                                                Text(
                                                    text = "跳至 ${nearestEventDate.format(AGENDA_DATE_FMT)}",
                                                    style = MaterialTheme.typography.labelLarge
                                                )
                                            }
                                        }
                                    }
                                }
                            } else {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    dayList.forEach { ev ->
                                        CalendarEventAgendaCard(
                                            event = ev,
                                            onClick = {
                                                val target = ev.wikiTarget
                                                if (!target.isNullOrBlank()) {
                                                    onWikiLinkClick(target)
                                                } else if (ev.url.isNotBlank()) {
                                                    onExternalLinkClick(ev.url)
                                                }
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))

            // 5. Footer Utility Actions (Schedule article + ICS subscription copy)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilledTonalButton(
                    onClick = { onWikiLinkClick("日程表") },
                    shape = RoundedCornerShape(14.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.EventAvailable,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "完整日程表",
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                OutlinedButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        cm?.setPrimaryClip(
                            ClipData.newPlainText("THBWiki ICS", ThbCalendarRepository.CALENDAR_ICS_SUBSCRIBE_URL)
                        )
                        Toast.makeText(context, "已复制 ICS 日历订阅地址", Toast.LENGTH_SHORT).show()
                    },
                    shape = RoundedCornerShape(14.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    colors = ButtonDefaults.outlinedButtonColors(),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ContentCopy,
                        contentDescription = null,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "复制 ICS 订阅",
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun CalendarDayCell(
    date: LocalDate,
    isToday: Boolean,
    isSelected: Boolean,
    dayEvents: List<ThbCalendarEvent>,
    reduceMotion: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bgColor by animateColorAsState(
        targetValue = when {
            isSelected -> MaterialTheme.colorScheme.primaryContainer
            dayEvents.isNotEmpty() -> MaterialTheme.colorScheme.surfaceContainerLow
            else -> Color.Transparent
        },
        animationSpec = if (reduceMotion) snap() else spring(),
        label = "calendar_day_bg"
    )
    val textColor = when {
        isSelected -> MaterialTheme.colorScheme.onPrimaryContainer
        isToday -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.onSurface
    }
    val shape = RoundedCornerShape(14.dp)

    Box(
        modifier = modifier
            .aspectRatio(1f)
            .clip(shape)
            .background(bgColor)
            .then(
                if (isToday && !isSelected) {
                    Modifier.border(1.5.dp, MaterialTheme.colorScheme.primary, shape)
                } else {
                    Modifier
                }
            )
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = date.dayOfMonth.toString(),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (isSelected || isToday || dayEvents.isNotEmpty()) FontWeight.Bold else FontWeight.Normal,
                color = textColor
            )
            Spacer(modifier = Modifier.height(3.dp))
            if (dayEvents.isNotEmpty()) {
                val distinctCats = dayEvents.map { it.category }.distinct().take(3)
                Row(
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    distinctCats.forEach { cat ->
                        Box(
                            modifier = Modifier
                                .size(5.dp)
                                .clip(CircleShape)
                                .background(categoryAccentColor(cat))
                        )
                    }
                }
            } else {
                Spacer(modifier = Modifier.height(5.dp))
            }
        }
    }
}

@Composable
private fun CalendarEventAgendaCard(
    event: ThbCalendarEvent,
    onClick: () -> Unit
) {
    val accent = categoryAccentColor(event.category)
    val badgeBg = accent.copy(alpha = 0.14f)
    val primaryTag = event.rawTypes.firstOrNull() ?: event.category.displayName

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .width(4.dp)
                    .height(38.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(accent)
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = badgeBg
                    ) {
                        Text(
                            text = primaryTag,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = accent,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                        )
                    }
                    if (event.isMultiDay) {
                        Text(
                            text = "${event.startDate.format(AGENDA_DATE_FMT)}–${event.endDate.format(AGENDA_DATE_FMT)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Text(
                    text = event.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (event.description.isNotBlank() && event.description != event.title) {
                    Text(
                        text = event.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            if (!event.wikiTarget.isNullOrBlank() || event.url.isNotBlank()) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    contentDescription = "查看详情",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@Composable
private fun categoryAccentColor(category: ThbCalendarCategory): Color = when (category) {
    ThbCalendarCategory.EXHIBITION -> MaterialTheme.colorScheme.primary
    ThbCalendarCategory.MEETUP_LIVE -> MaterialTheme.colorScheme.secondary
    ThbCalendarCategory.OFFICIAL -> MaterialTheme.colorScheme.tertiary
    ThbCalendarCategory.OTHER -> MaterialTheme.colorScheme.outline
}

private fun buildMonthGridCells(yearMonth: YearMonth): List<LocalDate?> {
    val firstDay = yearMonth.atDay(1)
    val leadingBlanks = (firstDay.dayOfWeek.value - DayOfWeek.MONDAY.value + 7) % 7
    val totalDays = yearMonth.lengthOfMonth()
    val cells = ArrayList<LocalDate?>(42)
    repeat(leadingBlanks) { cells += null }
    for (d in 1..totalDays) {
        cells += yearMonth.atDay(d)
    }
    while (cells.size % 7 != 0) {
        cells += null
    }
    return cells
}

private fun weekdayLabel(dayOfWeek: DayOfWeek): String = when (dayOfWeek) {
    DayOfWeek.MONDAY -> "一"
    DayOfWeek.TUESDAY -> "二"
    DayOfWeek.WEDNESDAY -> "三"
    DayOfWeek.THURSDAY -> "四"
    DayOfWeek.FRIDAY -> "五"
    DayOfWeek.SATURDAY -> "六"
    DayOfWeek.SUNDAY -> "日"
}
