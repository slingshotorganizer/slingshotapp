/*
 * Slingshot Organizer
 * Copyright (C) 2021-2026 Slingshot Collective
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.slingshot.planner.shared.data

import com.slingshot.planner.shared.model.CalendarEvent
import com.slingshot.planner.shared.model.SimpleDate
import com.slingshot.planner.shared.platform.PlatformTime

/**
 * Multiplatform replacement for EventsUtil.java:
 * - Expands multi-day events into per-day items labeled `(Day X of Y)` without mutating
 *   the underlying event `summary` used when editing/saving.
 * - Groups and sorts events chronologically per `SimpleDate` for O(1) UI rendering.
 */
object EventsQueryEngine {

    val ReminderOptions: List<Pair<String, Int>> = listOf(
        "Never" to -1,
        "At time of event" to 0,
        "10 mins before" to 10,
        "30 mins before" to 30,
        "1 hour before" to 60,
        "2 hours before" to 120,
        "1 day before" to 1440
    )

    val RecurrenceOptions: List<Pair<String, String>> = listOf(
        "Does not repeat" to "NONE",
        "Daily" to "DAILY",
        "Weekly" to "WEEKLY",
        "Monthly" to "MONTHLY",
        "Yearly" to "YEARLY"
    )

    fun reminderLabelForMinutes(minutes: Int): String =
        ReminderOptions.firstOrNull { it.second == minutes }?.first ?: ReminderOptions.first().first

    fun recurrenceLabelForFreq(freq: String): String =
        RecurrenceOptions.firstOrNull { it.second.equals(freq, ignoreCase = true) }?.first
            ?: RecurrenceOptions.first().first

    /**
     * Calculates how many local calendar days `event` spans, matching `SlingshotEvent.spansHowManyDays()`.
     */
    fun calculateSpanDays(startEpochMs: Long, endEpochMs: Long, isAllDay: Boolean): Int {
        if (endEpochMs <= startEpochMs) return 1
        val startLocal = PlatformTime.epochMsToLocalDateTime(startEpochMs)
        val endLocal = PlatformTime.epochMsToLocalDateTime(endEpochMs)

        val startDay = startLocal.date.toEpochDays()
        var endDay = endLocal.date.toEpochDays()

        // If end time is exactly midnight (00:00:00) on a later day (e.g. Google all-day exclusive end date),
        // do not count that trailing midnight day as an extra day.
        if (endDay > startDay && endLocal.hour == 0 && endLocal.minute == 0 && endLocal.second == 0) {
            endDay -= 1L
        }

        return ((endDay - startDay).toInt() + 1).coerceIn(1, 366)
    }

    private val whitespaceRegex = Regex("\\s+")

    private val dayEventChronologicalComparator =
        compareBy<CalendarEvent> { if (it.isAllDay) 0 else 1 }
            .thenBy { it.startEpochMs }

    private val duplicatePreferenceComparator =
        compareBy<CalendarEvent> { if (it.canModify) 0 else 1 }
            .thenBy { if (!it.isAllDay) 0 else 1 }
            .thenBy { if (it.description.isNotBlank()) 0 else 1 }
            .thenBy { it.startEpochMs }

    /**
     * Expands multi-day events across each covered `SimpleDate` with `(Day X of Y)` display titles,
     * optionally de-duplicates same-named events on each day (case- and whitespace-insensitive),
     * and indexes all occurrences by `SimpleDate` sorted chronologically.
     */
    fun indexEventsByDate(
        rawEvents: List<CalendarEvent>,
        deduplicateSameName: Boolean = false
    ): Map<SimpleDate, List<CalendarEvent>> {
        val map = mutableMapOf<SimpleDate, MutableList<CalendarEvent>>()
        for (event in rawEvents) {
            if (event.occurrenceDate != null) {
                map.getOrPut(event.occurrenceDate) { mutableListOf() }.add(event)
                continue
            }
            val startDt = PlatformTime.epochMsToLocalDateTime(event.startEpochMs)
            val span = calculateSpanDays(event.startEpochMs, event.endEpochMs, event.isAllDay)
            if (span <= 1) {
                val single = event.copy(
                    displaySummary = event.summary,
                    occurrenceDate = startDt.date,
                    spanDays = 1
                )
                map.getOrPut(startDt.date) { mutableListOf() }.add(single)
            } else {
                for (offset in 0 until span) {
                    val dayDate = startDt.date.plusDays(offset)
                    val expanded = event.copy(
                        displaySummary = "${event.summary} (Day ${offset + 1} of $span)",
                        occurrenceDate = dayDate,
                        spanDays = if (offset == 0) span else 0
                    )
                    map.getOrPut(dayDate) { mutableListOf() }.add(expanded)
                }
            }
        }
        for ((date, dayList) in map) {
            if (deduplicateSameName && dayList.size > 1) {
                val bestByName = LinkedHashMap<String, CalendarEvent>()
                val unnamed = mutableListOf<CalendarEvent>()
                for (ev in dayList) {
                    val key = ev.displaySummary.trim().replace(whitespaceRegex, " ").lowercase()
                    if (key.isEmpty()) {
                        unnamed.add(ev)
                    } else {
                        val currentBest = bestByName[key]
                        if (currentBest == null || duplicatePreferenceComparator.compare(ev, currentBest) < 0) {
                            bestByName[key] = ev
                        }
                    }
                }
                val merged = ArrayList<CalendarEvent>(bestByName.size + unnamed.size)
                merged.addAll(bestByName.values)
                merged.addAll(unnamed)
                merged.sortWith(dayEventChronologicalComparator)
                map[date] = merged
            } else {
                dayList.sortWith(dayEventChronologicalComparator)
            }
        }
        return map
    }

    fun formatEventLine(event: CalendarEvent, is24Hour: Boolean): String {
        val timePrefix = if (event.isAllDay || event.spanDays == 0 && event.occurrenceDate != null &&
            PlatformTime.epochMsToLocalDateTime(event.startEpochMs).date != event.occurrenceDate
        ) {
            ""
        } else {
            PlatformTime.epochMsToLocalDateTime(event.startEpochMs).formatTime(is24Hour) + " "
        }
        return "\u25ba  $timePrefix${event.displaySummary}"
    }
}
