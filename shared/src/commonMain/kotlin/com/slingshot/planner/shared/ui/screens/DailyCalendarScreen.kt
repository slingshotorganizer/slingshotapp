/*
 * Slingshot Organizer
 * Copyright (C) 2021-2026 Slingshot Collective
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.slingshot.planner.shared.ui.screens

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.slingshot.planner.shared.model.CalendarEvent
import com.slingshot.planner.shared.model.HistoricalEventItem
import com.slingshot.planner.shared.model.LunarEvent
import com.slingshot.planner.shared.model.MenstrualRecord
import com.slingshot.planner.shared.model.SimpleDate
import com.slingshot.planner.shared.model.SlingshotSettings
import com.slingshot.planner.shared.ui.navigation.DayFocusableItem
import kotlinx.coroutines.flow.distinctUntilChanged

/**
 * Compose Multiplatform migration of `DailyFragment.java`, `DailyPagerAdapter.java`,
 * `DayAdapter.java`, and `day_item.xml`.
 */
@Composable
fun DailyCalendarScreen(
    currentDate: SimpleDate,
    today: SimpleDate,
    settings: SlingshotSettings,
    eventsByDate: Map<SimpleDate, List<CalendarEvent>>,
    menstrualRecords: List<MenstrualRecord>,
    getSampledHistoricalEvents: (SimpleDate) -> List<HistoricalEventItem>,
    getLunarEvent: (SimpleDate) -> LunarEvent?,
    focusedItem: DayFocusableItem?,
    onDayPageChanged: (SimpleDate) -> Unit,
    onFocusItem: (DayFocusableItem) -> Unit,
    onEventClicked: (CalendarEvent) -> Unit,
    onHistoricalClicked: (SimpleDate) -> Unit,
    onLunarClicked: (LunarEvent) -> Unit,
    onToggleMenstrualFlow: (SimpleDate) -> Unit,
    onOpenMenstrualCalendar: (SimpleDate) -> Unit,
    fabScrollConnection: NestedScrollConnection,
    bottomInsetPadding: PaddingValues,
    modifier: Modifier = Modifier
) {
    val targetPage = remember(currentDate) { SimpleDate.dayIndexInRange(currentDate) }
    val pagerState = rememberPagerState(
        initialPage = targetPage,
        pageCount = { SimpleDate.TOTAL_DAYS }
    )

    val latestCurrentDate by rememberUpdatedState(currentDate)
    val latestOnDayPageChanged by rememberUpdatedState(onDayPageChanged)

    LaunchedEffect(targetPage) {
        if (pagerState.settledPage != targetPage && !pagerState.isScrollInProgress) {
            pagerState.scrollToPage(targetPage)
        }
    }

    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.settledPage }
            .distinctUntilChanged()
            .collect { settled ->
                val pageDate = SimpleDate.dateFromDayIndex(settled)
                if (pageDate != latestCurrentDate) {
                    latestOnDayPageChanged(pageDate)
                }
            }
    }

    HorizontalPager(
        state = pagerState,
        beyondViewportPageCount = 1,
        modifier = modifier.fillMaxSize()
    ) { pageIndex ->
        val dayDate = remember(pageIndex) { SimpleDate.dateFromDayIndex(pageIndex) }
        val listState = rememberLazyListState()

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
            item(key = dayDate.toStorageKey()) {
                SlingshotDayEntryCard(
                    date = dayDate,
                    isToday = dayDate == today,
                    isSelectedDay = dayDate == currentDate,
                    showSelectedDayIndicator = false,
                    settings = settings,
                    events = eventsByDate[dayDate].orEmpty(),
                    menstrualRecords = menstrualRecords,
                    historicalEvents = getSampledHistoricalEvents(dayDate),
                    lunarEvent = getLunarEvent(dayDate),
                    focusedItem = focusedItem?.takeIf { it.date == dayDate },
                    eventFontSize = 18.sp,
                    centerHistoricalText = true,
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
