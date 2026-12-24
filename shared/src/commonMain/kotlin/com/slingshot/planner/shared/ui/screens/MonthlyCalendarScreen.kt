/*
 * Slingshot Organizer
 * Copyright (C) 2021-2026 Slingshot Collective
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.slingshot.planner.shared.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import com.slingshot.planner.shared.data.ArtworkCatalog
import com.slingshot.planner.shared.data.ColourPalette
import com.slingshot.planner.shared.data.EventsQueryEngine
import com.slingshot.planner.shared.data.MenstrualTrackerEngine
import com.slingshot.planner.shared.data.toComposeColor
import com.slingshot.planner.shared.model.CalendarEvent
import com.slingshot.planner.shared.model.LunarEvent
import com.slingshot.planner.shared.model.MenstrualRecord
import com.slingshot.planner.shared.model.SimpleDate
import com.slingshot.planner.shared.model.SlingshotSettings
import com.slingshot.planner.shared.ui.components.SlingshotTooltipBox
import com.slingshot.planner.shared.ui.components.TintedVectorImage
import com.slingshot.planner.shared.ui.components.handCursor
import com.slingshot.planner.shared.ui.theme.LocalSlingshotColors
import kotlinx.coroutines.flow.distinctUntilChanged

private data class MonthGridCell(
    val date: SimpleDate,
    val isGreyedOut: Boolean,
    val events: List<CalendarEvent>,
    val lunarEvent: LunarEvent?
)

/**
 * Compose Multiplatform migration of `MonthlyFragment.java`, `MonthlyPagerAdapter.java`,
 * `MonthAdapter.java`, `month_day_header.xml`, and `month_item.xml`.
 */
@Composable
fun MonthlyCalendarScreen(
    currentDate: SimpleDate,
    today: SimpleDate,
    settings: SlingshotSettings,
    eventsByDate: Map<SimpleDate, List<CalendarEvent>>,
    menstrualRecords: List<MenstrualRecord>,
    getLunarEvent: (SimpleDate) -> LunarEvent?,
    onMonthPageChanged: (SimpleDate) -> Unit,
    onDayClicked: (SimpleDate) -> Unit,
    fabScrollConnection: NestedScrollConnection,
    bottomInsetPadding: PaddingValues,
    modifier: Modifier = Modifier
) {
    val targetPage = remember(currentDate.year, currentDate.month) {
        SimpleDate.monthIndexInRange(currentDate)
    }
    val pagerState = rememberPagerState(
        initialPage = targetPage,
        pageCount = { SimpleDate.TOTAL_MONTHS }
    )

    val latestCurrentDate by rememberUpdatedState(currentDate)
    val latestOnMonthPageChanged by rememberUpdatedState(onMonthPageChanged)

    // Programmatic jump (e.g. Today button or keyboard shortcut) -> update pager
    LaunchedEffect(targetPage) {
        if (pagerState.settledPage != targetPage && !pagerState.isScrollInProgress) {
            pagerState.scrollToPage(targetPage)
        }
    }

    // User swipe -> update currentDate
    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.settledPage }
            .distinctUntilChanged()
            .collect { settled ->
                val pageMonth = SimpleDate.monthStartFromIndex(settled)
                val cur = latestCurrentDate
                if (pageMonth.year != cur.year || pageMonth.month != cur.month) {
                    val clampedDay = cur.day.coerceAtMost(pageMonth.daysInThisMonth())
                    latestOnMonthPageChanged(SimpleDate(pageMonth.year, pageMonth.month, clampedDay))
                }
            }
    }

    HorizontalPager(
        state = pagerState,
        beyondViewportPageCount = 1,
        modifier = modifier.fillMaxSize()
    ) { pageIndex ->
        val monthStart = remember(pageIndex) { SimpleDate.monthStartFromIndex(pageIndex) }
        MonthPageGrid(
            monthStart = monthStart,
            currentDate = currentDate,
            today = today,
            settings = settings,
            eventsByDate = eventsByDate,
            menstrualRecords = menstrualRecords,
            getLunarEvent = getLunarEvent,
            onDayClicked = onDayClicked,
            fabScrollConnection = fabScrollConnection,
            bottomInsetPadding = bottomInsetPadding
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MonthPageGrid(
    monthStart: SimpleDate,
    currentDate: SimpleDate,
    today: SimpleDate,
    settings: SlingshotSettings,
    eventsByDate: Map<SimpleDate, List<CalendarEvent>>,
    menstrualRecords: List<MenstrualRecord>,
    getLunarEvent: (SimpleDate) -> LunarEvent?,
    onDayClicked: (SimpleDate) -> Unit,
    fabScrollConnection: NestedScrollConnection,
    bottomInsetPadding: PaddingValues
) {
    val colors = LocalSlingshotColors.current
    val gridState = rememberLazyGridState()

    val cells by remember(monthStart, eventsByDate) {
        derivedStateOf {
            buildMonthCells(monthStart, eventsByDate, getLunarEvent)
        }
    }

    // Keep keyboard-selected day visible inside viewport on compact/landscape heights
    LaunchedEffect(currentDate, monthStart) {
        if (currentDate.year == monthStart.year && currentDate.month == monthStart.month) {
            val targetGridIdx = 7 + monthStart.dayOfWeekMondayZero + (currentDate.day - 1)
            val layoutInfo = gridState.layoutInfo
            val visible = layoutInfo.visibleItemsInfo
            if (visible.isNotEmpty()) {
                val itemInfo = visible.firstOrNull { it.index == targetGridIdx }
                val fullyVisible = itemInfo != null &&
                    itemInfo.offset.y >= layoutInfo.viewportStartOffset &&
                    (itemInfo.offset.y + itemInfo.size.height) <= layoutInfo.viewportEndOffset
                if (!fullyVisible) {
                    gridState.animateScrollToItem(targetGridIdx)
                }
            }
        }
    }

    LazyVerticalGrid(
        columns = GridCells.Fixed(7),
        state = gridState,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
        contentPadding = PaddingValues(
            start = 6.dp,
            end = 6.dp,
            top = 4.dp,
            bottom = bottomInsetPadding.calculateBottomPadding() + 80.dp
        ),
        modifier = Modifier
            .fillMaxSize()
            .nestedScroll(fabScrollConnection)
    ) {
        // Row 0: 7 Day-of-Week hand-drawn header cells (Monday .. Sunday)
        items(count = 7, key = { "header_${monthStart.year}_${monthStart.month}_$it" }) { weekdayIdx ->
            val headerRes = remember(monthStart, weekdayIdx) {
                ArtworkCatalog.getMonthHeaderWeekdayDrawable(monthStart, weekdayIdx)
            }
            val weekdayLabel = remember(weekdayIdx) {
                SimpleDate.DAY_NAMES_LOWER[weekdayIdx].replaceFirstChar { it.uppercase() }
            }
            SlingshotTooltipBox(tooltip = weekdayLabel) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(40.dp)
                        .border(1.dp, colors.mainColor)
                        .padding(2.dp)
                ) {
                    TintedVectorImage(
                        resource = headerRes,
                        tint = colors.mainColor,
                        contentDescription = weekdayLabel,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }

        // Day cells (leading previous month, current month, trailing next month)
        itemsIndexed(
            items = cells,
            key = { _, cell -> cell.date.toStorageKey() }
        ) { _, cell ->
            val alpha = if (cell.isGreyedOut) ColourPalette.GREYED_OUT_ALPHA else 1f
            val isToday = cell.date == today
            val isSelected = !cell.isGreyedOut && cell.date == currentDate
            val cellBg = when {
                isToday -> colors.todayHighlightColor
                isSelected -> colors.mainColor.copy(alpha = if (colors.isDarkBackground) 0.18f else 0.08f)
                else -> Color.Transparent
            }
            val borderWidth = if (isSelected) 2.5.dp else 1.dp
            val borderColor = if (isSelected) {
                colors.mainColor
            } else {
                colors.onBackgroundColor.copy(alpha = if (cell.isGreyedOut) 0.2f else 0.45f)
            }

            val hasFlow = remember(settings.menstrualEnabled, menstrualRecords, cell.date) {
                settings.menstrualEnabled && MenstrualTrackerEngine.hasRecordedFlow(menstrualRecords, cell.date)
            }

            val dayTooltip = remember(
                cell.date,
                cell.events,
                cell.lunarEvent,
                isToday,
                isSelected,
                hasFlow,
                settings.menstrualEnabled,
                settings.is24HourTime
            ) {
                buildMonthCellTooltip(
                    cell = cell,
                    isToday = isToday,
                    isSelected = isSelected,
                    menstrualEnabled = settings.menstrualEnabled,
                    hasFlow = hasFlow,
                    is24HourTime = settings.is24HourTime
                )
            }

            val dayNumRes = remember(cell.date) { ArtworkCatalog.getDayNumberDrawable(cell.date) }

            SlingshotTooltipBox(tooltip = dayTooltip) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 58.dp)
                        .background(cellBg)
                        .border(borderWidth, borderColor)
                        .handCursor()
                        .clickable { onDayClicked(cell.date) }
                        .padding(3.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.Top,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        // Left column (weight 1): Day number vector + Moon phase vector + optional menstrual flow icon
                        Column(
                            horizontalAlignment = Alignment.Start,
                            modifier = Modifier.weight(1f)
                        ) {
                            TintedVectorImage(
                                resource = dayNumRes,
                                tint = colors.mainColor,
                                alpha = alpha,
                                contentDescription = cell.date.day.toString(),
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.fillMaxWidth().heightIn(max = 26.dp)
                            )
                            if (cell.lunarEvent != null || hasFlow) {
                                Spacer(Modifier.height(3.dp))
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    if (cell.lunarEvent != null) {
                                        TintedVectorImage(
                                            resource = ArtworkCatalog.moonIconForPhase(cell.lunarEvent.phase),
                                            tint = colors.mainColor,
                                            alpha = alpha,
                                            contentDescription = cell.lunarEvent.description,
                                            contentScale = ContentScale.Fit,
                                            modifier = Modifier
                                                .padding(1.dp)
                                                .size(15.dp)
                                        )
                                    }
                                    if (hasFlow) {
                                        TintedVectorImage(
                                            resource = ArtworkCatalog.menstrualFlowIcon(settings.menstrualIcon),
                                            tint = colors.mainColor,
                                            alpha = alpha,
                                            contentDescription = "Recorded flow",
                                            contentScale = ContentScale.Fit,
                                            modifier = Modifier.size(13.dp)
                                        )
                                    }
                                }
                            }
                        }

                        // Right column (weight 2): 2-column grid of colored event squares
                        Box(
                            contentAlignment = Alignment.TopEnd,
                            modifier = Modifier.weight(2f).padding(start = 2.dp)
                        ) {
                            if (cell.events.isNotEmpty()) {
                                FlowRow(
                                    maxItemsInEachRow = 2,
                                    horizontalArrangement = Arrangement.spacedBy(3.dp, Alignment.End),
                                    verticalArrangement = Arrangement.spacedBy(3.dp),
                                    modifier = Modifier.alpha(alpha)
                                ) {
                                    cell.events.forEach { ev ->
                                        val sqColor = ColourPalette.eventColorForId(
                                            ev.colorId,
                                            colors.mainColorArgb
                                        ).toComposeColor()
                                        Box(
                                            modifier = Modifier
                                                .size(6.dp)
                                                .background(sqColor)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun buildMonthCellTooltip(
    cell: MonthGridCell,
    isToday: Boolean,
    isSelected: Boolean,
    menstrualEnabled: Boolean,
    hasFlow: Boolean,
    is24HourTime: Boolean
): String = buildString {
    append(cell.date.formatShort())
    if (isToday) append(" (Today)")
    cell.lunarEvent?.let { lunar ->
        append("\n• ")
        append(lunar.description)
    }
    val previewCount = 3
    cell.events.take(previewCount).forEach { ev ->
        append("\n• ")
        append(EventsQueryEngine.formatEventLine(ev, is24HourTime))
    }
    if (cell.events.size > previewCount) {
        append("\n• +")
        append(cell.events.size - previewCount)
        append(" more…")
    }
    if (menstrualEnabled) {
        if (hasFlow) {
            append("\n• Flow recorded (Space to toggle)")
        } else if (isSelected) {
            append("\n• Press Space to toggle flow")
        }
    }
    if (isSelected) {
        append("\n• Enter to open Week View")
    }
}

private fun buildMonthCells(
    monthStart: SimpleDate,
    eventsByDate: Map<SimpleDate, List<CalendarEvent>>,
    getLunarEvent: (SimpleDate) -> LunarEvent?
): List<MonthGridCell> {
    val leadingEmptyDays = monthStart.dayOfWeekMondayZero // 0 for Monday .. 6 for Sunday
    val daysInMonth = monthStart.daysInThisMonth()
    val lastDay = SimpleDate(monthStart.year, monthStart.month, daysInMonth)
    val trailingEmptyDays = (6 - lastDay.dayOfWeekMondayZero) + 7 // Matches MonthlyPagerAdapter (+ 7 extra days)

    val total = leadingEmptyDays + daysInMonth + trailingEmptyDays
    val startCursor = monthStart.plusDays(-leadingEmptyDays)
    val out = ArrayList<MonthGridCell>(total)

    for (i in 0 until total) {
        val date = startCursor.plusDays(i)
        val inCurrentMonth = date.year == monthStart.year && date.month == monthStart.month
        out.add(
            MonthGridCell(
                date = date,
                isGreyedOut = !inCurrentMonth,
                events = eventsByDate[date].orEmpty(),
                lunarEvent = getLunarEvent(date)
            )
        )
    }
    return out
}
