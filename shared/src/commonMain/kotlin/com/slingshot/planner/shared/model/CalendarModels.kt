/*
 * Slingshot Organizer
 * Copyright (C) 2021-2026 Slingshot Collective
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.slingshot.planner.shared.model

import kotlinx.serialization.Serializable

@Serializable
enum class CalendarTab(val prefValue: String, val label: String) {
    DAY("Day", "Day"),
    WEEK("Week", "Week"),
    MONTH("Month", "Month");

    companion object {
        fun fromPrefValue(value: String?): CalendarTab =
            entries.firstOrNull { it.prefValue.equals(value, ignoreCase = true) } ?: WEEK
    }
}

@Serializable
enum class TopBarHeight(val prefValue: String, val label: String) {
    LARGE("Large", "Large"),
    NORMAL("Normal", "Normal"),
    COMPACT("Compact", "Compact");

    companion object {
        fun fromPrefValue(value: String?): TopBarHeight =
            entries.firstOrNull { it.prefValue.equals(value, ignoreCase = true) } ?: NORMAL
    }
}

@Serializable
data class CalendarAccount(
    val name: String,
    val enabled: Boolean = true
)

@Serializable
data class CalendarEntry(
    val id: String,
    val accountName: String,
    val summary: String,
    val isPrimary: Boolean = false,
    val canWrite: Boolean = true,
    val selected: Boolean = true
) {
    val displayTitle: String
        get() = if (isPrimary || accountName == summary) "Primary calendar" else summary
}

@Serializable
data class CalendarEvent(
    val id: String = "",
    val recurringEventId: String? = null,
    val accountName: String = "",
    val calendarId: String = "",
    val summary: String = "",
    val displaySummary: String = summary,
    val description: String = "",
    val startEpochMs: Long = 0L,
    val endEpochMs: Long = 0L,
    val occurrenceDate: SimpleDate? = null,
    val isAllDay: Boolean = false,
    val colorId: String? = null,
    val recurrenceFreq: String = "NONE", // NONE, DAILY, WEEKLY, MONTHLY, YEARLY
    val reminderMinutes: Int = -1,       // -1 = Never, 0, 10, 30, 60, 120, 1440
    val canModify: Boolean = true,
    val spanDays: Int = 1                // 1 = single day, >1 = first day of multi-day, 0 = expanded virtual day
) {
    val isRecurring: Boolean
        get() = !recurringEventId.isNullOrBlank() || (recurrenceFreq != "NONE" && recurrenceFreq.isNotBlank())

    val isSynced: Boolean
        get() = id.isNotBlank()
}

@Serializable
data class HistoricalEventItem(
    val day: String,
    val month: String,
    val year: String,
    val event: String
) {
    val cleanEventText: String
        get() = event.replace("\\\"", "\"")

    fun formattedLine(): String =
        if (year.isNotBlank()) "$year $cleanEventText" else cleanEventText

    companion object {
        private val digitsRegex = Regex("(\\d+)")

        /**
         * Preserves the exact sorting semantics of legacy HistoricalEventComparator:
         * 1. Events without a year (sorted alphabetically)
         * 2. BCE years (sorted chronologically: 500 BCE before 100 BCE)
         * 3. CE years (sorted chronologically ascending)
         */
        val Comparator = Comparator<HistoricalEventItem> { a, b ->
            val y1 = a.year.trim()
            val y2 = b.year.trim()

            if (y1.isEmpty() && y2.isEmpty()) {
                return@Comparator a.cleanEventText.lowercase().compareTo(b.cleanEventText.lowercase())
            }
            if (y1.isEmpty()) return@Comparator -1
            if (y2.isEmpty()) return@Comparator 1

            val bce1 = y1.endsWith("BCE", ignoreCase = true) || y1.endsWith("BC", ignoreCase = true)
            val bce2 = y2.endsWith("BCE", ignoreCase = true) || y2.endsWith("BC", ignoreCase = true)
            if (bce1 && bce2) {
                val n1 = digitsRegex.find(y1)?.groupValues?.get(1)?.toIntOrNull() ?: 0
                val n2 = digitsRegex.find(y2)?.groupValues?.get(1)?.toIntOrNull() ?: 0
                return@Comparator n2.compareTo(n1) // larger BCE number is earlier
            }
            if (bce1) return@Comparator -1
            if (bce2) return@Comparator 1

            val n1 = y1.toIntOrNull()
                ?: digitsRegex.find(y1)?.groupValues?.get(1)?.toIntOrNull()
                ?: return@Comparator 1
            val n2 = y2.toIntOrNull()
                ?: digitsRegex.find(y2)?.groupValues?.get(1)?.toIntOrNull()
                ?: return@Comparator -1
            n1.compareTo(n2)
        }
    }
}

enum class LunarPhaseType {
    NEW_MOON,
    FIRST_QUARTER,
    FULL_MOON,
    LAST_QUARTER
}

data class LunarEvent(
    val date: SimpleDate,
    val epochMs: Long,
    val phase: LunarPhaseType,
    val description: String
)

enum class MenstrualStatus {
    NONE,
    FLOW,
    PREDICTED_FLOW,
    FERTILE,
    OVULATION
}

@Serializable
data class MenstrualRecord(
    val date: Long,
    val event: String = "flow"
)

data class MenstrualStats(
    val averagePeriodLength: Float,
    val averageCycleLength: Float
)

@Serializable
data class SlingshotSettings(
    val defaultTab: CalendarTab = CalendarTab.WEEK,
    val topBarHeight: TopBarHeight = TopBarHeight.NORMAL,
    val is24HourTime: Boolean = false,
    val deduplicateEvents: Boolean = true,
    val numHistoricalEvents: Int = 2,
    val mainColour: Int = DEFAULT_MAIN_COLOUR,
    val historicalColour: Int = DEFAULT_HISTORICAL_COLOUR,
    val backgroundColour: Int = DEFAULT_BACKGROUND_COLOUR,
    val menstrualEnabled: Boolean = false,
    val menstrualIcon: String = "blood_drop",
    val predictOvulation: Boolean = true,
    val predictFertility: Boolean = true,
    val ignoreIrregularFlows: Boolean = true,
    val cloudBackupEnabled: Boolean = true
) {
    companion object {
        const val DEFAULT_MAIN_COLOUR: Int = 0xFF6D0101.toInt()
        const val DEFAULT_HISTORICAL_COLOUR: Int = 0xFF888888.toInt()
        const val DEFAULT_BACKGROUND_COLOUR: Int = 0xFFEFEFEF.toInt()
    }
}
