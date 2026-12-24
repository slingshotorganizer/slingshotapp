/*
 * Slingshot Organizer
 * Copyright (C) 2021-2026 Slingshot Collective
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.slingshot.planner.shared.ui.navigation

import com.slingshot.planner.shared.model.CalendarEvent
import com.slingshot.planner.shared.model.LunarEvent
import com.slingshot.planner.shared.model.SimpleDate

/**
 * Represents a keyboard-focusable item within Week or Day calendar views.
 *
 * Per Slingshot keyboard navigation design:
 * - Each [CalendarEvent] on a day is individually focusable ([Event]).
 * - A day's [LunarEvent], if present, is focusable ([Lunar]).
 * - All sampled historical events on a day are treated together as one single item ([HistoricalBlock]).
 * - If a day has zero events, no lunar phase, and zero historical events, [DayHeaderOnly] keeps
 *   that day reachable via Tab / Up / Down so it can still be selected (e.g. for Spacebar menstrual toggle).
 */
sealed interface DayFocusableItem {
    val date: SimpleDate

    data class Event(
        override val date: SimpleDate,
        val eventIndex: Int,
        val eventId: String,
        val calendarId: String,
        val event: CalendarEvent
    ) : DayFocusableItem

    data class Lunar(
        override val date: SimpleDate,
        val lunarEvent: LunarEvent
    ) : DayFocusableItem

    data class HistoricalBlock(
        override val date: SimpleDate
    ) : DayFocusableItem

    data class DayHeaderOnly(
        override val date: SimpleDate
    ) : DayFocusableItem

    fun sameTarget(other: DayFocusableItem?): Boolean {
        if (other == null || this.date != other.date) return false
        return when (this) {
            is Event -> other is Event && (
                (eventId.isNotBlank() && eventId == other.eventId && calendarId == other.calendarId && eventIndex == other.eventIndex) ||
                    (eventIndex == other.eventIndex && eventId == other.eventId)
                )
            is Lunar -> other is Lunar
            is HistoricalBlock -> other is HistoricalBlock
            is DayHeaderOnly -> other is DayHeaderOnly
        }
    }
}

object CalendarKeyboardNavigator {

    /**
     * Builds the ordered list of focusable items across [dates] (e.g. 7 days in Week view, 1 day in Day view).
     */
    fun buildFocusableItemsForDates(
        dates: List<SimpleDate>,
        eventsByDate: Map<SimpleDate, List<CalendarEvent>>,
        getLunarEvent: (SimpleDate) -> LunarEvent?,
        hasHistoricalEvents: (SimpleDate) -> Boolean
    ): List<DayFocusableItem> {
        val result = ArrayList<DayFocusableItem>(dates.size * 3)
        for (date in dates) {
            val dayEvents = eventsByDate[date].orEmpty()
            val lunar = getLunarEvent(date)
            val hasHistorical = hasHistoricalEvents(date)

            dayEvents.forEachIndexed { index, ev ->
                result.add(
                    DayFocusableItem.Event(
                        date = date,
                        eventIndex = index,
                        eventId = ev.id,
                        calendarId = ev.calendarId,
                        event = ev
                    )
                )
            }
            if (lunar != null) {
                result.add(DayFocusableItem.Lunar(date = date, lunarEvent = lunar))
            }
            if (hasHistorical) {
                result.add(DayFocusableItem.HistoricalBlock(date = date))
            }
            if (dayEvents.isEmpty() && lunar == null && !hasHistorical) {
                result.add(DayFocusableItem.DayHeaderOnly(date = date))
            }
        }
        return result
    }

    /**
     * Resolves the up-to-date [DayFocusableItem] in [items] matching [currentFocused], or `null` if no longer present.
     */
    fun resolveFocusedItem(
        items: List<DayFocusableItem>,
        currentFocused: DayFocusableItem?
    ): DayFocusableItem? {
        if (currentFocused == null) return null
        return items.firstOrNull { it.sameTarget(currentFocused) }
    }

    /**
     * Advances keyboard item focus forward (`Tab` / `Down`) or backward (`Shift+Tab` / `Up`).
     * When no item is focused yet, starts on [currentDate]'s first item (when moving forward)
     * or last item (when moving backward).
     */
    fun stepFocusedItem(
        items: List<DayFocusableItem>,
        currentFocused: DayFocusableItem?,
        currentDate: SimpleDate,
        forward: Boolean
    ): DayFocusableItem? {
        if (items.isEmpty()) return null

        val currentIdx = if (currentFocused != null) {
            items.indexOfFirst { it.sameTarget(currentFocused) }
        } else {
            -1
        }

        if (currentIdx >= 0) {
            val nextIdx = if (forward) {
                (currentIdx + 1) % items.size
            } else {
                (currentIdx - 1 + items.size) % items.size
            }
            return items[nextIdx]
        }

        return if (forward) {
            items.firstOrNull { it.date == currentDate }
                ?: items.firstOrNull { it.date >= currentDate }
                ?: items.first()
        } else {
            items.lastOrNull { it.date == currentDate }
                ?: items.lastOrNull { it.date <= currentDate }
                ?: items.last()
        }
    }

    /**
     * Moves between days in Month view (`Left` = -1, `Right` = +1, `Up` = -7, `Down` = +7).
     * Crossing before day 1 or after `daysInThisMonth` naturally transitions into the
     * previous or next month.
     */
    fun stepMonthGridDay(currentDate: SimpleDate, deltaDays: Int): SimpleDate =
        currentDate.plusDays(deltaDays)

    /**
     * Moves between days with events (or lunar events) within the displayed month on `Tab` / `Shift+Tab`,
     * falling back to stepping +/- 1 day if the displayed month has no events.
     */
    fun stepMonthEventDay(
        currentDate: SimpleDate,
        eventsByDate: Map<SimpleDate, List<CalendarEvent>>,
        getLunarEvent: (SimpleDate) -> LunarEvent?,
        forward: Boolean
    ): SimpleDate {
        val daysInMonth = currentDate.daysInThisMonth()
        val monthDates = (1..daysInMonth).map { day ->
            SimpleDate(currentDate.year, currentDate.month, day)
        }
        val calendarEventDays = monthDates.filter { eventsByDate[it]?.isNotEmpty() == true }
        val targetDays = calendarEventDays.ifEmpty {
            monthDates.filter { getLunarEvent(it) != null }
        }

        if (targetDays.isEmpty()) {
            return currentDate.plusDays(if (forward) 1 else -1)
        }

        return if (forward) {
            targetDays.firstOrNull { it > currentDate } ?: targetDays.first()
        } else {
            targetDays.lastOrNull { it < currentDate } ?: targetDays.last()
        }
    }
}
