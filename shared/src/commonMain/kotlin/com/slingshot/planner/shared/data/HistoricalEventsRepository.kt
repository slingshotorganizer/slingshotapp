/*
 * Slingshot Organizer
 * Copyright (C) 2021-2026 Slingshot Collective
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.slingshot.planner.shared.data

import com.slingshot.planner.shared.generated.resources.Res
import com.slingshot.planner.shared.model.HistoricalEventItem
import com.slingshot.planner.shared.model.SimpleDate

/**
 * Multiplatform parser & cache for `composeResources/files/historicalevents.txt`,
 * faithfully replicating HistoricalEvent.java and EventsUtil.getHistoricalEventsByDate.
 */
object HistoricalEventsRepository {

    private var eventsByMonthDay: Map<Pair<String, String>, List<HistoricalEventItem>>? = null
    private val sessionSampleCache = mutableMapOf<String, List<HistoricalEventItem>>()

    private val leadingYearRegex = Regex("^(\\d{1,4})\\s+(.*)$")
    private val bcePrefixRegex = Regex("^(BCE)\\s+(.*)$", RegexOption.IGNORE_CASE)
    private val ancientEraPrefixRegex = Regex("^(BC|CE)\\s+(.*)$", RegexOption.IGNORE_CASE)
    private val validMonths = SimpleDate.MONTH_NAMES_LOWER.toSet()

    suspend fun ensureLoaded() {
        if (eventsByMonthDay != null) return
        val rawText = Res.readBytes("files/historicalevents.txt").decodeToString()
        eventsByMonthDay = parseHistoricalEventsText(rawText)
    }

    fun parseHistoricalEventsText(text: String): Map<Pair<String, String>, List<HistoricalEventItem>> {
        val table = mutableMapOf<Pair<String, String>, List<HistoricalEventItem>>()
        var currentMonth = "january"
        var currentDay = "1"
        var currentList: MutableList<HistoricalEventItem>? = null

        for (rawLine in text.lineSequence()) {
            val line = rawLine.trimEnd('\r')
            if (line.trim().length < 4) continue

            val splitUp = line.trim().split(Regex("\\s+"))
            if (splitUp.size == 2 && splitUp[0].lowercase() in validMonths && splitUp[1].all { it.isDigit() }) {
                currentList?.let { list ->
                    table[currentMonth to currentDay] = list.sortedWith(HistoricalEventItem.Comparator)
                }
                currentList = mutableListOf()
                currentMonth = splitUp[0].lowercase()
                currentDay = splitUp[1]
            } else {
                val list = currentList ?: mutableListOf<HistoricalEventItem>().also { currentList = it }
                val match = leadingYearRegex.matchEntire(line.trim())
                val (year, eventDesc) = if (match != null) {
                    var yr = match.groupValues[1].trim()
                    var ev = match.groupValues[2].trim()
                    val bceMatch = bcePrefixRegex.matchEntire(ev)
                    if (bceMatch != null) {
                        yr = "$yr BCE"
                        ev = bceMatch.groupValues[2].trim()
                    } else {
                        val yrNum = yr.toIntOrNull()
                        val eraMatch = if (yrNum != null && yrNum < 1500) {
                            ancientEraPrefixRegex.matchEntire(ev)
                        } else {
                            null
                        }
                        if (eraMatch != null) {
                            yr = "$yr ${eraMatch.groupValues[1].uppercase()}"
                            ev = eraMatch.groupValues[2].trim()
                        }
                    }
                    yr to ev
                } else {
                    "" to line.trim()
                }
                list.add(
                    HistoricalEventItem(
                        day = currentDay,
                        month = currentMonth,
                        year = year,
                        event = eventDesc
                    )
                )
            }
        }
        currentList?.let { list ->
            table[currentMonth to currentDay] = list.sortedWith(HistoricalEventItem.Comparator)
        }
        return table
    }

    fun getAllEventsForDate(date: SimpleDate): List<HistoricalEventItem> {
        val table = eventsByMonthDay ?: return emptyList()
        val staticEvents = table[date.monthNameLower to date.day.toString()].orEmpty()
        val movableEvents = MovableHolidaysEngine.getMovableEventsForDate(date)
        if (movableEvents.isEmpty()) return staticEvents
        if (staticEvents.isEmpty()) return movableEvents.sortedWith(HistoricalEventItem.Comparator)
        return (movableEvents + staticEvents).sortedWith(HistoricalEventItem.Comparator)
    }

    /**
     * Returns `count` randomly sampled historical events for `date` sorted chronologically,
     * cached per `(date, count)` so recompositions do not flicker the displayed quotes.
     */
    fun getSampledEventsForDate(date: SimpleDate, count: Int): List<HistoricalEventItem> {
        if (count == 0) return emptyList()
        val all = getAllEventsForDate(date)
        if (all.isEmpty()) return emptyList()
        if (count < 0 || count >= all.size) return all

        val cacheKey = "${date.toStorageKey()}_$count"
        return sessionSampleCache.getOrPut(cacheKey) {
            all.shuffled().take(count).sortedWith(HistoricalEventItem.Comparator)
        }
    }
}
