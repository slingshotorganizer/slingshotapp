/*
 * Slingshot Organizer
 * Copyright (C) 2021-2026 Slingshot Collective
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.slingshot.planner.shared.data

import com.slingshot.planner.shared.model.MenstrualRecord
import com.slingshot.planner.shared.model.MenstrualStats
import com.slingshot.planner.shared.model.MenstrualStatus
import com.slingshot.planner.shared.model.SimpleDate
import com.slingshot.planner.shared.model.SimpleDateTime
import com.slingshot.planner.shared.platform.PlatformTime
import kotlin.math.abs
import kotlin.math.roundToLong

/**
 * Multiplatform port of MenstrualEventHelper.java and MenstrualCalendarDialog.java.
 *
 * Maintains 100% functional parity with legacy flow toggling, period/cycle averages,
 * irregular cycle filtering, ovulation (14 days before next period), fertile window
 * (19..15 days before next period), predicted flow, and the 14-row x 29-column
 * (month label + 28 days) Menstrual Calendar matrix.
 */
object MenstrualTrackerEngine {

    private const val FLOW_TAG = "flow"

    fun normalizeToLocalMidnightMs(date: SimpleDate): Long =
        PlatformTime.localDateTimeToEpochMs(SimpleDateTime(date, 0, 0, 0))

    fun recordDate(record: MenstrualRecord): SimpleDate =
        PlatformTime.epochMsToLocalDateTime(record.date).date

    /**
     * Toggles flow on `date`, matching legacy `MenstrualEventHelper.clickEvent(date)`.
     */
    fun toggleFlowForDate(
        existing: List<MenstrualRecord>,
        date: SimpleDate
    ): List<MenstrualRecord> {
        val targetDate = date
        val mutable = existing.toMutableList()
        val index = mutable.indexOfFirst { recordDate(it) == targetDate }
        if (index >= 0) {
            if (mutable[index].event == FLOW_TAG) {
                mutable.removeAt(index)
            } else {
                mutable[index] = mutable[index].copy(event = FLOW_TAG)
            }
        } else {
            mutable.add(MenstrualRecord(date = normalizeToLocalMidnightMs(targetDate), event = FLOW_TAG))
        }
        return mutable.sortedBy { it.date }
    }

    fun hasRecordedFlow(records: List<MenstrualRecord>, date: SimpleDate): Boolean =
        records.any { it.event == FLOW_TAG && recordDate(it) == date }

    /**
     * Exact multiplatform port of `MenstrualEventHelper.calculateAverages()`.
     */
    fun calculateAverages(
        records: List<MenstrualRecord>,
        ignoreIrregular: Boolean
    ): MenstrualStats? {
        val flowDays = records
            .filter { it.event == FLOW_TAG }
            .map { recordDate(it).toEpochDays() }
            .distinct()
            .sorted()

        if (flowDays.isEmpty()) return null

        val periods = mutableListOf<Int>()
        val cycles = mutableListOf<Int>()

        var currentPeriodLength = 0
        var startOfThisPeriod: Long? = null
        var startOfLastPeriod: Long? = null
        var lastDay = flowDays.first()

        for (day in flowDays) {
            if (day - lastDay <= 1L) {
                if (startOfThisPeriod == null) {
                    startOfThisPeriod = day
                }
                currentPeriodLength++
            } else {
                if (currentPeriodLength != 0 && startOfThisPeriod != null) {
                    periods.add(currentPeriodLength)
                    val prevStart = startOfLastPeriod
                    if (prevStart != null && (!ignoreIrregular || currentPeriodLength >= 2)) {
                        cycles.add((startOfThisPeriod - prevStart).toInt())
                    }
                    startOfLastPeriod = startOfThisPeriod
                }
                startOfThisPeriod = day
                currentPeriodLength = 1
            }
            lastDay = day
        }

        if (currentPeriodLength != 0 && startOfThisPeriod != null) {
            periods.add(currentPeriodLength)
            val prevStart = startOfLastPeriod
            if (prevStart != null && (!ignoreIrregular || currentPeriodLength >= 2)) {
                cycles.add((startOfThisPeriod - prevStart).toInt())
            }
        }

        var avgPeriod = 5f
        val validPeriods = if (ignoreIrregular) {
            periods.filter { it in 2..9 }
        } else {
            periods
        }
        if (validPeriods.isNotEmpty()) {
            avgPeriod = validPeriods.sum().toFloat() / validPeriods.size.toFloat()
        }

        var avgCycle = 28f
        if (cycles.isNotEmpty()) {
            val validCycles = if (ignoreIrregular) {
                cycles.filter { it in 19..36 }
            } else {
                cycles
            }
            avgCycle = if (validCycles.isNotEmpty()) {
                validCycles.sum().toFloat() / validCycles.size.toFloat()
            } else {
                // Match legacy behaviour when all recorded cycles were filtered out (0f -> fallback 28)
                28f
            }
        }

        return MenstrualStats(
            averagePeriodLength = avgPeriod,
            averageCycleLength = if (avgCycle <= 0f) 28f else avgCycle
        )
    }

    /**
     * Exact multiplatform port of `MenstrualEventHelper.getEventForDate(date, calculations)`.
     */
    fun getStatusForDate(
        records: List<MenstrualRecord>,
        date: SimpleDate,
        stats: MenstrualStats?,
        showOvulation: Boolean,
        showFertility: Boolean
    ): MenstrualStatus {
        if (hasRecordedFlow(records, date)) return MenstrualStatus.FLOW
        if (stats == null) return MenstrualStatus.NONE

        val flowDays = records
            .filter { it.event == FLOW_TAG }
            .map { recordDate(it).toEpochDays() }
            .distinct()
            .sorted()
        if (flowDays.isEmpty()) return MenstrualStatus.NONE

        // Identify all period start days (first flow day or >1 day gap from previous flow day)
        val periodStartDays = mutableListOf<Long>()
        var prev: Long? = null
        for (d in flowDays) {
            if (prev == null || (d - prev) > 1L) {
                periodStartDays.add(d)
            }
            prev = d
        }
        if (periodStartDays.isEmpty()) return MenstrualStatus.NONE

        val targetDay = date.toEpochDays()
        val closestStart = periodStartDays.minBy { abs(it - targetDay) }

        val cycleDays = stats.averageCycleLength.roundToLong().coerceAtLeast(1L)
        val periodDays = stats.averagePeriodLength.roundToLong().coerceAtLeast(1L)
        val daysBeforeStart = closestStart - targetDay

        return if (daysBeforeStart >= 0L) {
            val singleCycleBefore = daysBeforeStart % cycleDays
            when {
                showFertility && singleCycleBefore in 15L..19L -> MenstrualStatus.FERTILE
                showOvulation && singleCycleBefore == 14L -> MenstrualStatus.OVULATION
                singleCycleBefore == 0L || singleCycleBefore >= (cycleDays - periodDays + 1L) ->
                    MenstrualStatus.PREDICTED_FLOW
                else -> MenstrualStatus.NONE
            }
        } else {
            val daysAfterStart = abs(daysBeforeStart)
            val singleCycleAfter = daysAfterStart % cycleDays
            val singleCycleBeforeNext = cycleDays - singleCycleAfter
            when {
                singleCycleAfter in 0L until periodDays -> MenstrualStatus.PREDICTED_FLOW
                showFertility && singleCycleBeforeNext in 15L..19L -> MenstrualStatus.FERTILE
                showOvulation && singleCycleBeforeNext == 14L -> MenstrualStatus.OVULATION
                else -> MenstrualStatus.NONE
            }
        }
    }

    data class MenstrualGridCell(
        val text: String,
        val isDayHeader: Boolean = false,
        val isMonthHeader: Boolean = false,
        val date: SimpleDate? = null,
        val status: MenstrualStatus = MenstrualStatus.NONE
    )

    /**
     * Builds the exact 14 rows x 29 columns (1 month column + 28 days per row) matrix
     * centered around `pivotDate` (starting 9 months prior on the 1st of the month),
     * matching `MenstrualCalendarDialog.CreateMenstrualItemList()`.
     */
    fun buildMenstrualCalendarMatrix(
        pivotDate: SimpleDate,
        records: List<MenstrualRecord>,
        stats: MenstrualStats?,
        showOvulation: Boolean,
        showFertility: Boolean
    ): List<MenstrualGridCell> {
        val numRows = 14
        val daysInRow = 28
        val colsInRow = daysInRow + 1 // 29

        val startDate = pivotDate.plusMonths(-9).firstOfMonth()
        var currentDate = startDate
        var headerDate = startDate
        val cells = ArrayList<MenstrualGridCell>(numRows * colsInRow)

        for (row in 0 until numRows) {
            for (col in 0 until colsInRow) {
                if (row == 0) {
                    if (col == 0) {
                        cells.add(MenstrualGridCell(text = "", isDayHeader = true))
                    } else {
                        cells.add(
                            MenstrualGridCell(
                                text = headerDate.dayNameShort,
                                isDayHeader = true
                            )
                        )
                        headerDate = headerDate.plusDays(1)
                    }
                } else if (col == 0) {
                    cells.add(
                        MenstrualGridCell(
                            text = currentDate.monthNameShort,
                            isMonthHeader = true
                        )
                    )
                } else {
                    val status = getStatusForDate(
                        records = records,
                        date = currentDate,
                        stats = stats,
                        showOvulation = showOvulation,
                        showFertility = showFertility
                    )
                    cells.add(
                        MenstrualGridCell(
                            text = currentDate.day.toString(),
                            date = currentDate,
                            status = status
                        )
                    )
                    currentDate = currentDate.plusDays(1)
                }
            }
        }
        return cells
    }
}
