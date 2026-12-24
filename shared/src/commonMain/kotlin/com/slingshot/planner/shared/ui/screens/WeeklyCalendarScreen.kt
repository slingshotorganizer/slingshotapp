/*
 * Slingshot Organizer
 * Copyright (C) 2021-2026 Slingshot Collective
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.slingshot.planner.shared.ui.screens

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.ParagraphStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextIndent
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.slingshot.planner.shared.data.ArtworkCatalog
import com.slingshot.planner.shared.data.ColourPalette
import com.slingshot.planner.shared.data.EventsQueryEngine
import com.slingshot.planner.shared.data.MenstrualTrackerEngine
import com.slingshot.planner.shared.data.toComposeColor
import com.slingshot.planner.shared.generated.resources.Res
import com.slingshot.planner.shared.generated.resources.tooltip_event_item
import com.slingshot.planner.shared.generated.resources.tooltip_historical_events
import com.slingshot.planner.shared.generated.resources.tooltip_menstrual
import com.slingshot.planner.shared.generated.resources.tooltip_moon_phase
import com.slingshot.planner.shared.model.CalendarEvent
import com.slingshot.planner.shared.model.HistoricalEventItem
import com.slingshot.planner.shared.model.LunarEvent
import com.slingshot.planner.shared.model.MenstrualRecord
import com.slingshot.planner.shared.model.SimpleDate
import com.slingshot.planner.shared.model.SlingshotSettings
import com.slingshot.planner.shared.ui.components.RepeatingHorizontalVectorDivider
import com.slingshot.planner.shared.ui.components.SlingshotTooltipBox
import com.slingshot.planner.shared.ui.components.TintedVectorImage
import com.slingshot.planner.shared.ui.components.handCursor
import com.slingshot.planner.shared.ui.components.onSecondaryClick
import com.slingshot.planner.shared.ui.navigation.DayFocusableItem
import com.slingshot.planner.shared.ui.theme.LocalSlingshotColors
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource
import kotlinx.coroutines.flow.distinctUntilChanged
import org.jetbrains.compose.resources.stringResource

/**
 * Compose Multiplatform migration of `WeeklyFragment.java`, `WeeklyPagerAdapter.java`,
 * `WeekAdapter.java`, and `week_item.xml`.
 */
@Composable
fun WeeklyCalendarScreen(
    currentDate: SimpleDate,
    today: SimpleDate,
    settings: SlingshotSettings,
    eventsByDate: Map<SimpleDate, List<CalendarEvent>>,
    menstrualRecords: List<MenstrualRecord>,
    getSampledHistoricalEvents: (SimpleDate) -> List<HistoricalEventItem>,
    getLunarEvent: (SimpleDate) -> LunarEvent?,
    focusedItem: DayFocusableItem?,
    onWeekPageChanged: (SimpleDate) -> Unit,
    onSelectDay: (SimpleDate) -> Unit,
    onOpenDayView: (SimpleDate) -> Unit,
    onFocusItem: (DayFocusableItem) -> Unit,
    onEventClicked: (CalendarEvent) -> Unit,
    onHistoricalClicked: (SimpleDate) -> Unit,
    onLunarClicked: (LunarEvent) -> Unit,
    onToggleMenstrualFlow: (SimpleDate) -> Unit,
    onOpenMenstrualCalendar: (SimpleDate) -> Unit,
    fabScrollConnection: NestedScrollConnection,
    bottomInsetPadding: PaddingValues,
    reselectScrollTrigger: Int,
    modifier: Modifier = Modifier
) {
    val targetPage = remember(currentDate) { SimpleDate.weekIndexInRange(currentDate) }
    val pagerState = rememberPagerState(
        initialPage = targetPage,
        pageCount = { SimpleDate.TOTAL_WEEKS }
    )

    val latestCurrentDate by rememberUpdatedState(currentDate)
    val latestOnWeekPageChanged by rememberUpdatedState(onWeekPageChanged)

    LaunchedEffect(targetPage) {
        if (pagerState.settledPage != targetPage && !pagerState.isScrollInProgress) {
            pagerState.scrollToPage(targetPage)
        }
    }

    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.settledPage }
            .distinctUntilChanged()
            .collect { settled ->
                val pageWeekStart = SimpleDate.weekStartFromIndex(settled)
                val cur = latestCurrentDate
                val currentWeekStart = cur.startOfWeekMonday()
                if (pageWeekStart != currentWeekStart) {
                    // Keep the same day-of-week offset within the newly swiped week
                    latestOnWeekPageChanged(pageWeekStart.plusDays(cur.dayOfWeekMondayZero))
                }
            }
    }

    HorizontalPager(
        state = pagerState,
        beyondViewportPageCount = 1,
        modifier = modifier.fillMaxSize()
    ) { pageIndex ->
        val weekStart = remember(pageIndex) { SimpleDate.weekStartFromIndex(pageIndex) }
        val weekDays = remember(weekStart) { (0 until 7).map { weekStart.plusDays(it) } }
        val listState = rememberLazyListState(
            initialFirstVisibleItemIndex = if (pageIndex == targetPage) {
                currentDate.dayOfWeekMondayZero
            } else {
                0
            }
        )

        LaunchedEffect(reselectScrollTrigger) {
            if (reselectScrollTrigger > 0 && pageIndex == pagerState.currentPage) {
                listState.animateScrollToItem(currentDate.dayOfWeekMondayZero)
            }
        }

        // If keyboard item navigation moves to an uncomposed day on this week page, bring that day into composition
        LaunchedEffect(focusedItem, currentDate) {
            if (pageIndex == pagerState.currentPage && currentDate.startOfWeekMonday() == weekStart) {
                val targetDay = focusedItem?.date?.takeIf { it.startOfWeekMonday() == weekStart } ?: currentDate
                val dayIdx = targetDay.dayOfWeekMondayZero
                val visible = listState.layoutInfo.visibleItemsInfo
                if (visible.isNotEmpty() && visible.none { it.index == dayIdx }) {
                    listState.animateScrollToItem(dayIdx)
                }
            }
        }

        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(
                start = 12.dp,
                end = 12.dp,
                top = 8.dp,
                bottom = bottomInsetPadding.calculateBottomPadding() + 80.dp
            ),
            modifier = Modifier
                .fillMaxSize()
                .nestedScroll(fabScrollConnection)
        ) {
            items(
                items = weekDays,
                key = { it.toStorageKey() }
            ) { dayDate ->
                SlingshotDayEntryCard(
                    date = dayDate,
                    isToday = dayDate == today,
                    isSelectedDay = dayDate == currentDate,
                    showSelectedDayIndicator = true,
                    settings = settings,
                    events = eventsByDate[dayDate].orEmpty(),
                    menstrualRecords = menstrualRecords,
                    historicalEvents = getSampledHistoricalEvents(dayDate),
                    lunarEvent = getLunarEvent(dayDate),
                    focusedItem = focusedItem?.takeIf { it.date == dayDate },
                    eventFontSize = 15.sp,
                    centerHistoricalText = false,
                    onSelectDay = { onSelectDay(dayDate) },
                    onDoubleClickDay = { onOpenDayView(dayDate) },
                    onFocusItem = onFocusItem,
                    onEventClicked = onEventClicked,
                    onHistoricalClicked = { onHistoricalClicked(dayDate) },
                    onLunarClicked = onLunarClicked,
                    onToggleMenstrualFlow = { onToggleMenstrualFlow(dayDate) },
                    onOpenMenstrualCalendar = { onOpenMenstrualCalendar(dayDate) }
                )
            }
        }
    }
}

/**
 * Shared day planner card used by both Weekly (`week_item.xml`) and Daily (`day_item.xml`) views,
 * preserving every layout detail, vector tint, hanging indent, click/long-press/right-click gesture,
 * hover tooltip, and keyboard focus highlight.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SlingshotDayEntryCard(
    date: SimpleDate,
    isToday: Boolean,
    settings: SlingshotSettings,
    events: List<CalendarEvent>,
    menstrualRecords: List<MenstrualRecord>,
    historicalEvents: List<HistoricalEventItem>,
    lunarEvent: LunarEvent?,
    eventFontSize: TextUnit,
    centerHistoricalText: Boolean,
    onEventClicked: (CalendarEvent) -> Unit,
    onHistoricalClicked: () -> Unit,
    onLunarClicked: (LunarEvent) -> Unit,
    onToggleMenstrualFlow: () -> Unit,
    onOpenMenstrualCalendar: () -> Unit,
    isSelectedDay: Boolean = false,
    showSelectedDayIndicator: Boolean = false,
    focusedItem: DayFocusableItem? = null,
    onSelectDay: (() -> Unit)? = null,
    onDoubleClickDay: (() -> Unit)? = null,
    onFocusItem: ((DayFocusableItem) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val colors = LocalSlingshotColors.current
    val showDayAccent = showSelectedDayIndicator && isSelectedDay
    val bgColor = when {
        isToday -> colors.todayHighlightColor
        showDayAccent -> colors.mainColor.copy(alpha = if (colors.isDarkBackground) 0.12f else 0.045f)
        else -> Color.Transparent
    }

    val focusShape = remember { RoundedCornerShape(4.dp) }
    val focusFillColor = colors.mainColor.copy(alpha = if (colors.isDarkBackground) 0.22f else 0.10f)

    val weekdayVector = remember(date) { ArtworkCatalog.getDayOfWeekDrawable(date) }
    val dayNumberVector = remember(date) { ArtworkCatalog.getDayNumberDrawable(date) }
    val dividerVector = remember(date) { ArtworkCatalog.getDividerDrawable(date) }

    val hasFlow = remember(menstrualRecords, date) {
        MenstrualTrackerEngine.hasRecordedFlow(menstrualRecords, date)
    }

    val isHeaderFocused = focusedItem is DayFocusableItem.DayHeaderOnly && focusedItem.date == date
    val headerBringIntoView = remember { BringIntoViewRequester() }
    LaunchedEffect(isHeaderFocused) {
        if (isHeaderFocused) {
            headerBringIntoView.bringIntoView()
        }
    }

    var lastHeaderClickMark by remember(date) { mutableStateOf<TimeMark?>(null) }

    val headerTooltip = remember(date, isToday, settings.menstrualEnabled, onSelectDay, onDoubleClickDay) {
        buildString {
            append(date.formatShort())
            if (isToday) append(" (Today)")
            if (settings.menstrualEnabled) {
                append(" • Space toggles flow")
            }
            if (onSelectDay != null && onDoubleClickDay != null) {
                append(" • Click to select, double-click for Day View")
            }
        }
    }

    val eventTooltipSuffix = stringResource(Res.string.tooltip_event_item)
    val moonTooltipSuffix = stringResource(Res.string.tooltip_moon_phase)
    val historicalTooltipBase = stringResource(Res.string.tooltip_historical_events)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(bgColor)
            .padding(horizontal = 4.dp, vertical = 2.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .let { base ->
                    if (showDayAccent) {
                        val accentColor = colors.mainColor
                        base
                            .drawBehind {
                                val strokePx = 3.dp.toPx()
                                drawRect(
                                    color = accentColor,
                                    topLeft = Offset.Zero,
                                    size = Size(strokePx, size.height)
                                )
                            }
                            .padding(start = 6.dp)
                    } else {
                        base
                    }
                }
        ) {
            // Header Row (height = 75dp): Weekday + Day number paired on the left, Menstrual icon on the right
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(75.dp)
                    .bringIntoViewRequester(headerBringIntoView)
                    .let { base ->
                        if (isHeaderFocused) {
                            base
                                .background(focusFillColor, focusShape)
                                .border(2.dp, colors.mainColor, focusShape)
                                .padding(horizontal = 4.dp)
                        } else {
                            base
                        }
                    }
            ) {
                SlingshotTooltipBox(tooltip = headerTooltip) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .widthIn(max = 220.dp)
                            .fillMaxWidth(0.5f)
                            .let { base ->
                                if (onSelectDay != null) {
                                    base
                                        .handCursor()
                                        .clickable {
                                            val now = TimeSource.Monotonic.markNow()
                                            val prev = lastHeaderClickMark
                                            lastHeaderClickMark = now
                                            onSelectDay()
                                            if (onDoubleClickDay != null && prev != null && prev.elapsedNow() < 360.milliseconds) {
                                                lastHeaderClickMark = null
                                                onDoubleClickDay()
                                            }
                                        }
                                } else {
                                    base
                                }
                            }
                    ) {
                        TintedVectorImage(
                            resource = weekdayVector,
                            tint = colors.mainColor,
                            contentDescription = date.dayNameLower,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.weight(1f).heightIn(max = 68.dp)
                        )
                        TintedVectorImage(
                            resource = dayNumberVector,
                            tint = colors.mainColor,
                            contentDescription = date.day.toString(),
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.weight(1f).heightIn(max = 68.dp)
                        )
                    }
                }

                Spacer(
                    modifier = Modifier
                        .weight(1f)
                        .height(75.dp)
                        .let { base ->
                            if (onSelectDay != null) {
                                base.clickable { onSelectDay() }
                            } else {
                                base
                            }
                        }
                )

                if (settings.menstrualEnabled) {
                    val menstrualRes = if (hasFlow) {
                        ArtworkCatalog.menstrualFlowIcon(settings.menstrualIcon)
                    } else {
                        ArtworkCatalog.menstrualDotIcon
                    }
                    val tooltipText = stringResource(Res.string.tooltip_menstrual)
                    SlingshotTooltipBox(tooltip = tooltipText) {
                        Box(
                            contentAlignment = Alignment.TopEnd,
                            modifier = Modifier
                                .width(32.dp)
                                .handCursor()
                                .onSecondaryClick(onClick = onOpenMenstrualCalendar)
                                .combinedClickable(
                                    onClick = onToggleMenstrualFlow,
                                    onLongClick = onOpenMenstrualCalendar
                                )
                                .padding(top = 5.dp, end = 5.dp)
                        ) {
                            TintedVectorImage(
                                resource = menstrualRes,
                                tint = colors.mainColor,
                                contentDescription = tooltipText,
                                modifier = Modifier.width(24.dp).heightIn(max = 28.dp)
                            )
                        }
                    }
                }
            }

            // Content Body (minHeight = 120dp): Official events & moon phase at top, historical dates tight at bottom
            val historicalFontSize = (eventFontSize.value - 2f).coerceAtLeast(11f).sp
            val historicalLineHeight = (historicalFontSize.value * 1.2f).sp
            val eventLineHeight = (eventFontSize.value * 1.25f).sp

            Column(
                verticalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 120.dp)
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    if (events.isNotEmpty()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(2.dp)
                        ) {
                            events.forEachIndexed { index, event ->
                                val lineText = EventsQueryEngine.formatEventLine(event, settings.is24HourTime)
                                val eventColor = ColourPalette.eventColorForId(
                                    event.colorId,
                                    colors.mainColorArgb
                                ).toComposeColor()

                                val itemModel = remember(date, index, event.id, event.calendarId, event) {
                                    DayFocusableItem.Event(
                                        date = date,
                                        eventIndex = index,
                                        eventId = event.id,
                                        calendarId = event.calendarId,
                                        event = event
                                    )
                                }
                                val isEventFocused = itemModel.sameTarget(focusedItem)
                                val eventBringIntoView = remember { BringIntoViewRequester() }
                                LaunchedEffect(isEventFocused) {
                                    if (isEventFocused) {
                                        eventBringIntoView.bringIntoView()
                                    }
                                }

                                val annotated = remember(lineText) {
                                    buildAnnotatedString {
                                        withStyle(
                                            ParagraphStyle(
                                                textIndent = TextIndent(firstLine = 6.sp, restLine = 24.sp)
                                            )
                                        ) {
                                            append(lineText)
                                        }
                                    }
                                }

                                val evTooltip = remember(event.displaySummary, eventTooltipSuffix) {
                                    val title = event.displaySummary.ifBlank { "(No title)" }
                                    "$title — $eventTooltipSuffix"
                                }

                                SlingshotTooltipBox(tooltip = evTooltip) {
                                    Text(
                                        text = annotated,
                                        color = eventColor,
                                        fontSize = eventFontSize,
                                        lineHeight = eventLineHeight,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .bringIntoViewRequester(eventBringIntoView)
                                            .let { base ->
                                                if (isEventFocused) {
                                                    base
                                                        .background(focusFillColor, focusShape)
                                                        .border(2.dp, colors.mainColor, focusShape)
                                                } else {
                                                    base
                                                }
                                            }
                                            .handCursor()
                                            .clickable {
                                                onFocusItem?.invoke(itemModel)
                                                onEventClicked(event)
                                            }
                                            .padding(bottom = 4.dp, top = 2.dp, start = 2.dp, end = 4.dp)
                                    )
                                }
                            }
                        }
                    }

                    if (lunarEvent != null) {
                        val lunarModel = remember(date, lunarEvent) {
                            DayFocusableItem.Lunar(date = date, lunarEvent = lunarEvent)
                        }
                        val isLunarFocused = lunarModel.sameTarget(focusedItem)
                        val lunarBringIntoView = remember { BringIntoViewRequester() }
                        LaunchedEffect(isLunarFocused) {
                            if (isLunarFocused) {
                                lunarBringIntoView.bringIntoView()
                            }
                        }
                        val moonTooltip = "${lunarEvent.description} — $moonTooltipSuffix"

                        Box(
                            contentAlignment = Alignment.CenterEnd,
                            modifier = Modifier
                                .fillMaxWidth()
                                .bringIntoViewRequester(lunarBringIntoView)
                        ) {
                            SlingshotTooltipBox(tooltip = moonTooltip) {
                                Box(
                                    modifier = Modifier
                                        .padding(end = 3.dp)
                                        .let { base ->
                                            if (isLunarFocused) {
                                                base
                                                    .background(focusFillColor, focusShape)
                                                    .border(2.dp, colors.mainColor, focusShape)
                                            } else {
                                                base
                                            }
                                        }
                                        .handCursor()
                                        .clickable {
                                            onFocusItem?.invoke(lunarModel)
                                            onLunarClicked(lunarEvent)
                                        }
                                        .padding(horizontal = 4.dp, vertical = 2.dp)
                                ) {
                                    TintedVectorImage(
                                        resource = ArtworkCatalog.moonIconForPhase(lunarEvent.phase),
                                        tint = colors.mainColor,
                                        contentDescription = lunarEvent.description,
                                        modifier = Modifier.height(22.dp)
                                    )
                                }
                            }
                        }
                    }

                    if ((events.isNotEmpty() || lunarEvent != null) && historicalEvents.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(6.dp))
                    }
                }

                if (historicalEvents.isNotEmpty()) {
                    val histModel = remember(date) { DayFocusableItem.HistoricalBlock(date) }
                    val isHistoricalFocused = histModel.sameTarget(focusedItem)
                    val histBringIntoView = remember { BringIntoViewRequester() }
                    LaunchedEffect(isHistoricalFocused) {
                        if (isHistoricalFocused) {
                            histBringIntoView.bringIntoView()
                        }
                    }
                    val histTooltip = "${date.monthNameTitle} ${date.day} — $historicalTooltipBase"

                    SlingshotTooltipBox(tooltip = histTooltip) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(0.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .bringIntoViewRequester(histBringIntoView)
                                .let { base ->
                                    if (isHistoricalFocused) {
                                        base
                                            .background(focusFillColor, focusShape)
                                            .border(2.dp, colors.mainColor, focusShape)
                                    } else {
                                        base
                                    }
                                }
                                .handCursor()
                                .clickable {
                                    onFocusItem?.invoke(histModel)
                                    onHistoricalClicked()
                                }
                                .padding(top = 2.dp, bottom = 2.dp, start = 4.dp, end = 4.dp)
                        ) {
                            historicalEvents.forEach { item ->
                                val line = item.formattedLine()
                                val itemAnnotated = remember(line, centerHistoricalText) {
                                    buildAnnotatedString {
                                        withStyle(
                                            ParagraphStyle(
                                                textAlign = if (centerHistoricalText) TextAlign.Center else TextAlign.Start,
                                                textIndent = if (centerHistoricalText) {
                                                    TextIndent.None
                                                } else {
                                                    TextIndent(firstLine = 0.sp, restLine = 16.sp)
                                                }
                                            )
                                        ) {
                                            append(line)
                                        }
                                    }
                                }

                                Text(
                                    text = itemAnnotated,
                                    color = colors.historicalColor,
                                    fontSize = historicalFontSize,
                                    lineHeight = historicalLineHeight,
                                    textAlign = if (centerHistoricalText) TextAlign.Center else TextAlign.Start,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }
                }
            }
        }

        // Hand-drawn random bottom divider — capped height, tiled horizontally across full width
        RepeatingHorizontalVectorDivider(
            resource = dividerVector,
            tint = colors.mainColor,
            minHeight = 10.dp,
            maxHeight = 24.dp,
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 6.dp)
        )
    }
}
