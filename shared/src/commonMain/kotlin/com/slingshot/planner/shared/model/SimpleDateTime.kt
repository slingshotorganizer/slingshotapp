/*
 * Slingshot Organizer
 * Copyright (C) 2021-2026 Slingshot Collective
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.slingshot.planner.shared.model

import kotlinx.serialization.Serializable

/**
 * Pure Kotlin Multiplatform civil date & time utilities supporting the full
 * 1900-2100 Slingshot range on Android, iOS, and Desktop without JVM-only APIs.
 */
@Serializable
data class SimpleDate(
    val year: Int,
    val month: Int, // 1..12
    val day: Int    // 1..31
) : Comparable<SimpleDate> {

    override fun compareTo(other: SimpleDate): Int {
        if (year != other.year) return year.compareTo(other.year)
        if (month != other.month) return month.compareTo(other.month)
        return day.compareTo(other.day)
    }

    /** Days since 1970-01-01 (proleptic Gregorian calendar, Howard Hinnant algorithm). */
    fun toEpochDays(): Long {
        val y = (if (month <= 2) year - 1 else year).toLong()
        val era = if (y >= 0) y / 400 else (y - 399) / 400
        val yoe = y - era * 400 // [0, 399]
        val m = month.toLong()
        val doy = (153 * (m + (if (m > 2) -3 else 9)) + 2) / 5 + day - 1 // [0, 365]
        val doe = yoe * 365 + yoe / 4 - yoe / 100 + doy // [0, 146096]
        return era * 146097 + doe - 719468
    }

    /** 0 = Monday .. 6 = Sunday (matching Slingshot's Monday-first weeks). */
    val dayOfWeekMondayZero: Int
        get() {
            // 1970-01-01 was a Thursday (index 3 in Mon=0..Sun=6)
            val mod = (toEpochDays() + 3L) % 7L
            return (if (mod < 0) mod + 7L else mod).toInt()
        }

    val dayNameLower: String
        get() = DAY_NAMES_LOWER[dayOfWeekMondayZero]

    val dayNameShort: String
        get() = DAY_NAMES_SHORT[dayOfWeekMondayZero]

    val monthNameLower: String
        get() = MONTH_NAMES_LOWER[(month - 1).coerceIn(0, 11)]

    val monthNameTitle: String
        get() = MONTH_NAMES_TITLE[(month - 1).coerceIn(0, 11)]

    val monthNameShort: String
        get() = MONTH_NAMES_SHORT[(month - 1).coerceIn(0, 11)]

    fun plusDays(days: Int): SimpleDate = fromEpochDays(toEpochDays() + days.toLong())

    fun plusWeeks(weeks: Int): SimpleDate = plusDays(weeks * 7)

    fun plusMonths(months: Int): SimpleDate {
        val totalMonths = (year * 12 + (month - 1)) + months
        var newYear = totalMonths / 12
        var newMonthZero = totalMonths % 12
        if (newMonthZero < 0) {
            newMonthZero += 12
            newYear -= 1
        }
        val newMonth = newMonthZero + 1
        val maxDay = daysInMonth(newYear, newMonth)
        return SimpleDate(newYear, newMonth, day.coerceAtMost(maxDay))
    }

    fun startOfWeekMonday(): SimpleDate = plusDays(-dayOfWeekMondayZero)

    fun firstOfMonth(): SimpleDate = SimpleDate(year, month, 1)

    fun daysInThisMonth(): Int = daysInMonth(year, month)

    fun formatShort(): String = "$dayNameShort, $day $monthNameShort $year"

    fun toStorageKey(): String = "$year-${month.toString().padStart(2, '0')}-${day.toString().padStart(2, '0')}"

    companion object {
        const val MIN_YEAR = 1900
        const val MAX_YEAR = 2100
        const val DAY_IN_MS = 86_400_000L

        /** Anchor Monday at start of 1900 range (1900-01-01 was a Monday!). */
        val RANGE_START = SimpleDate(MIN_YEAR, 1, 1)
        val RANGE_END = SimpleDate(MAX_YEAR, 1, 1)

        val TOTAL_DAYS: Int = (RANGE_END.toEpochDays() - RANGE_START.toEpochDays()).toInt()
        val TOTAL_WEEKS: Int = TOTAL_DAYS / 7
        val TOTAL_MONTHS: Int = (MAX_YEAR - MIN_YEAR) * 12

        val DAY_NAMES_LOWER = listOf(
            "monday", "tuesday", "wednesday", "thursday", "friday", "saturday", "sunday"
        )
        val DAY_NAMES_SHORT = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")

        val MONTH_NAMES_LOWER = listOf(
            "january", "february", "march", "april", "may", "june",
            "july", "august", "september", "october", "november", "december"
        )
        val MONTH_NAMES_TITLE = listOf(
            "January", "February", "March", "April", "May", "June",
            "July", "August", "September", "October", "November", "December"
        )
        val MONTH_NAMES_SHORT = listOf(
            "Jan", "Feb", "Mar", "Apr", "May", "Jun",
            "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"
        )

        fun isLeapYear(year: Int): Boolean =
            (year % 4 == 0 && year % 100 != 0) || (year % 400 == 0)

        fun daysInMonth(year: Int, month: Int): Int = when (month) {
            1, 3, 5, 7, 8, 10, 12 -> 31
            4, 6, 9, 11 -> 30
            2 -> if (isLeapYear(year)) 29 else 28
            else -> 30
        }

        fun fromEpochDays(epochDays: Long): SimpleDate {
            val z = epochDays + 719468L
            val era = if (z >= 0) z / 146097L else (z - 146096L) / 146097L
            val doe = z - era * 146097L // [0, 146096]
            val yoe = (doe - doe / 1460L + doe / 36524L - doe / 146096L) / 365L // [0, 399]
            val y = yoe + era * 400L
            val doy = doe - (365L * yoe + yoe / 4L - yoe / 100L) // [0, 365]
            val mp = (5L * doy + 2L) / 153L // [0, 11]
            val d = doy - (153L * mp + 2L) / 5L + 1L // [1, 31]
            val m = mp + (if (mp < 10L) 3L else -9L) // [1, 12]
            val finalYear = y + (if (m <= 2L) 1L else 0L)
            return SimpleDate(finalYear.toInt(), m.toInt(), d.toInt())
        }

        fun dayIndexInRange(date: SimpleDate): Int =
            (date.toEpochDays() - RANGE_START.toEpochDays()).toInt().coerceIn(0, TOTAL_DAYS - 1)

        fun dateFromDayIndex(index: Int): SimpleDate =
            RANGE_START.plusDays(index)

        fun weekIndexInRange(date: SimpleDate): Int =
            ((date.startOfWeekMonday().toEpochDays() - RANGE_START.toEpochDays()) / 7L)
                .toInt()
                .coerceIn(0, TOTAL_WEEKS - 1)

        fun weekStartFromIndex(index: Int): SimpleDate =
            RANGE_START.plusWeeks(index)

        fun monthIndexInRange(date: SimpleDate): Int =
            ((date.year - MIN_YEAR) * 12 + (date.month - 1)).coerceIn(0, TOTAL_MONTHS - 1)

        fun monthStartFromIndex(index: Int): SimpleDate =
            SimpleDate(MIN_YEAR + (index / 12), (index % 12) + 1, 1)
    }
}

@Serializable
data class SimpleDateTime(
    val date: SimpleDate,
    val hour: Int,   // 0..23
    val minute: Int, // 0..59
    val second: Int = 0
) {
    fun formatTime(is24Hour: Boolean): String {
        val minStr = minute.toString().padStart(2, '0')
        return if (is24Hour) {
            // Legacy app used SimpleDateFormat("kk':'mm"), or standard 00..23
            val hrStr = hour.toString().padStart(2, '0')
            "$hrStr:$minStr"
        } else {
            val amPm = if (hour < 12) "AM" else "PM"
            val h12 = when {
                hour == 0 -> 12
                hour > 12 -> hour - 12
                else -> hour
            }
            "$h12:$minStr $amPm"
        }
    }

    fun formatFull(tzShortName: String = ""): String {
        val timePart = formatTime(is24Hour = false)
        val suffix = if (tzShortName.isNotBlank()) " $tzShortName" else ""
        return "${date.day} ${date.monthNameShort} ${date.year} $timePart$suffix"
    }
}
