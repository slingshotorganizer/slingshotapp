/*
 * Slingshot Organizer
 * Copyright (C) 2021-2026 Slingshot Collective
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.slingshot.planner.shared.data

import com.slingshot.planner.shared.generated.resources.Res
import com.slingshot.planner.shared.model.LunarEvent
import com.slingshot.planner.shared.model.LunarPhaseType
import com.slingshot.planner.shared.model.SimpleDate
import com.slingshot.planner.shared.platform.PlatformTime

/**
 * Pure multiplatform Moon Phase & Solar/Lunar Eclipse lookup engine (`1900`-`2100`),
 * reading `composeResources/files/moon_phases.tsv` (exported directly from `MoonDatabase.sql`)
 * and applying the exact GMT-to-local-timezone logic of legacy `MoonDatabase.java`.
 */
object MoonPhaseRepository {

    private data class RawMoonRow(
        val year: Int,
        val newMoon: String,
        val firstQuarter: String,
        val fullMoon: String,
        val lastQuarter: String
    )

    private val eclipseCodes = listOf(
        "Lun-tot" to "Total Lunar Eclipse",
        "Lun-par" to "Partial Lunar Eclipse",
        "Lun-pen" to "Penumbral Lunar Eclipse",
        "Sol-tot" to "Total Solar Eclipse",
        "Sol-par" to "Partial Solar Eclipse",
        "Sol-ann" to "Annular Solar Eclipse",
        "Sol-hyb" to "Hybrid Solar Eclipse"
    )

    private val shortMonths = mapOf(
        "jan" to 1, "feb" to 2, "mar" to 3, "apr" to 4,
        "may" to 5, "jun" to 6, "jul" to 7, "aug" to 8,
        "sep" to 9, "oct" to 10, "nov" to 11, "dec" to 12
    )

    private var rowsByYear: Map<Int, List<RawMoonRow>>? = null
    private val parsedYears = mutableSetOf<Int>()
    private val eventsByLocalDate = mutableMapOf<SimpleDate, LunarEvent>()

    suspend fun ensureLoaded() {
        if (rowsByYear != null) return
        val rawTsv = Res.readBytes("files/moon_phases.tsv").decodeToString()
        rowsByYear = parseTsv(rawTsv)
    }

    private fun parseTsv(tsv: String): Map<Int, List<RawMoonRow>> {
        val map = mutableMapOf<Int, MutableList<RawMoonRow>>()
        for (rawLine in tsv.lineSequence()) {
            val line = rawLine.trimEnd('\r')
            if (line.isBlank()) continue
            val cols = line.split('\t')
            val year = cols.getOrNull(0)?.trim()?.toIntOrNull() ?: continue
            map.getOrPut(year) { mutableListOf() }.add(
                RawMoonRow(
                    year = year,
                    newMoon = cols.getOrNull(1)?.trim().orEmpty(),
                    firstQuarter = cols.getOrNull(2)?.trim().orEmpty(),
                    fullMoon = cols.getOrNull(3)?.trim().orEmpty(),
                    lastQuarter = cols.getOrNull(4)?.trim().orEmpty()
                )
            )
        }
        return map
    }

    fun getLunarEvent(date: SimpleDate): LunarEvent? {
        if (date.year < SimpleDate.MIN_YEAR || date.year > SimpleDate.MAX_YEAR) return null
        // Parse adjacent years as well in case a Dec 31 / Jan 1 GMT event shifts across year boundary locally
        ensureYearHashed(date.year - 1)
        ensureYearHashed(date.year)
        ensureYearHashed(date.year + 1)
        return eventsByLocalDate[date]
    }

    private fun ensureYearHashed(year: Int) {
        if (year < SimpleDate.MIN_YEAR || year > SimpleDate.MAX_YEAR) return
        if (year in parsedYears) return
        val rows = rowsByYear?.get(year) ?: return
        parsedYears.add(year)

        for (row in rows) {
            parseCell(year, row.newMoon, LunarPhaseType.NEW_MOON, "New Moon")
            parseCell(year, row.firstQuarter, LunarPhaseType.FIRST_QUARTER, "First Quarter")
            parseCell(year, row.fullMoon, LunarPhaseType.FULL_MOON, "Full Moon")
            parseCell(year, row.lastQuarter, LunarPhaseType.LAST_QUARTER, "Last Quarter")
        }
    }

    private fun parseCell(year: Int, rawValue: String, phase: LunarPhaseType, phaseTitle: String) {
        if (rawValue.isBlank()) return
        var working = rawValue
        var eclipseTitle: String? = null
        for ((code, expanded) in eclipseCodes) {
            if (working.contains(code)) {
                eclipseTitle = expanded
                working = working.replace(code, "").trim()
                break
            }
        }

        val gmtParts = parseGmtComponents(year, working) ?: return
        val (epochMs, localDt) = PlatformTime.gmtToLocalDateTime(
            year = gmtParts[0],
            month = gmtParts[1],
            day = gmtParts[2],
            hour = gmtParts[3],
            minute = gmtParts[4],
            second = gmtParts[5]
        )
        val tzShort = PlatformTime.timezoneShortName(epochMs)
        val formattedDate = localDt.formatFull(tzShort)
        val label = "${eclipseTitle ?: phaseTitle}: $formattedDate"

        eventsByLocalDate[localDt.date] = LunarEvent(
            date = localDt.date,
            epochMs = epochMs,
            phase = phase,
            description = label
        )
    }

    /**
     * Parses either:
     * 1. Regular GMT timestamp: `MM/dd/yyyy HH:mm:ss` (e.g., `6/15/2026 2:54:00`)
     * 2. Eclipse GMT timestamp: `MMM dd HH:mm` with `rowYear` (e.g., `Aug 12 17:37`)
     */
    private fun parseGmtComponents(rowYear: Int, text: String): IntArray? {
        val trimmed = text.trim()
        if (trimmed.contains('/')) {
            val parts = trimmed.split(Regex("\\s+"))
            if (parts.size < 2) return null
            val dateSplit = parts[0].split('/')
            val timeSplit = parts[1].split(':')
            if (dateSplit.size != 3 || timeSplit.size < 2) return null
            val month = dateSplit[0].toIntOrNull() ?: return null
            val day = dateSplit[1].toIntOrNull() ?: return null
            val yr = dateSplit[2].toIntOrNull() ?: return null
            val hour = timeSplit[0].toIntOrNull() ?: return null
            val minute = timeSplit[1].toIntOrNull() ?: return null
            val second = timeSplit.getOrNull(2)?.toIntOrNull() ?: 0
            return intArrayOf(yr, month, day, hour, minute, second)
        } else {
            val parts = trimmed.split(Regex("\\s+"))
            if (parts.size < 3) return null
            val month = shortMonths[parts[0].take(3).lowercase()] ?: return null
            val day = parts[1].toIntOrNull() ?: return null
            val timeSplit = parts[2].split(':')
            if (timeSplit.size < 2) return null
            val hour = timeSplit[0].toIntOrNull() ?: return null
            val minute = timeSplit[1].toIntOrNull() ?: return null
            return intArrayOf(rowYear, month, day, hour, minute, 0)
        }
    }
}
