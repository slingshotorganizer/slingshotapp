/*
 * Slingshot Organizer
 * Copyright (C) 2021-2026 Slingshot Collective
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.slingshot.planner.shared.data

import com.slingshot.planner.shared.generated.resources.Res
import com.slingshot.planner.shared.generated.resources.allDrawableResources
import com.slingshot.planner.shared.generated.resources.blood_drop
import com.slingshot.planner.shared.generated.resources.day_monday_1
import com.slingshot.planner.shared.generated.resources.divider_line_1
import com.slingshot.planner.shared.generated.resources.divider_stars
import com.slingshot.planner.shared.generated.resources.dot
import com.slingshot.planner.shared.generated.resources.flower
import com.slingshot.planner.shared.generated.resources.icon_day
import com.slingshot.planner.shared.generated.resources.icon_month
import com.slingshot.planner.shared.generated.resources.icon_today
import com.slingshot.planner.shared.generated.resources.icon_week
import com.slingshot.planner.shared.generated.resources.month_january_1
import com.slingshot.planner.shared.generated.resources.moon_firstquarter
import com.slingshot.planner.shared.generated.resources.moon_fullmoon
import com.slingshot.planner.shared.generated.resources.moon_lastquarter
import com.slingshot.planner.shared.generated.resources.moon_newmoon
import com.slingshot.planner.shared.generated.resources.number_1_1
import com.slingshot.planner.shared.model.LunarPhaseType
import com.slingshot.planner.shared.model.SimpleDate
import org.jetbrains.compose.resources.DrawableResource

/**
 * Multiplatform replacement for VectorUtils.java, ResourceHelper.java, and vector_resources.xml.
 *
 * Uses Compose Multiplatform's generated `Res.allDrawableResources` map so any new XML vector
 * drawables dropped into `shared/src/commonMain/composeResources/drawable/` (months, days,
 * years, numbers, dividers) are automatically discovered at compile time without editing code!
 *
 * Preserves ResourceHelper's session-stable randomization cache so each date keeps a consistent
 * hand-drawn day name, number, month header, and divider during a session.
 */
object ArtworkCatalog {

    private val allDrawables: Map<String, DrawableResource> by lazy {
        Res.allDrawableResources
    }

    private val dividers: List<Pair<String, DrawableResource>> by lazy {
        allDrawables.entries
            .filter { it.key.startsWith("divider_") }
            .sortedBy { it.key }
            .map { it.key to it.value }
    }

    private val verticalArt: List<Pair<String, DrawableResource>> by lazy {
        allDrawables.entries
            .filter { it.key.startsWith("vertical_") }
            .sortedBy { it.key }
            .map { it.key to it.value }
    }

    private val isolatedArt: List<Pair<String, DrawableResource>> by lazy {
        allDrawables.entries
            .filter { it.key.startsWith("art_") }
            .sortedBy { it.key }
            .map { it.key to it.value }
    }

    private val monthsByName: Map<String, List<DrawableResource>> by lazy {
        allDrawables.entries
            .filter { it.key.startsWith("month_") }
            .groupBy { entry ->
                // month_<monthname>_<variant>
                entry.key.removePrefix("month_").substringBeforeLast('_').lowercase()
            }
            .mapValues { (_, list) -> list.sortedBy { it.key }.map { it.value } }
    }

    private val daysByName: Map<String, List<DrawableResource>> by lazy {
        allDrawables.entries
            .filter { it.key.startsWith("day_") }
            .groupBy { entry ->
                // day_<weekday>_<variant>
                entry.key.removePrefix("day_").substringBeforeLast('_').lowercase()
            }
            .mapValues { (_, list) -> list.sortedBy { it.key }.map { it.value } }
    }

    private val numbersByDay: Map<Int, List<DrawableResource>> by lazy {
        allDrawables.entries
            .filter { it.key.startsWith("number_") }
            .mapNotNull { entry ->
                // number_<day>_<variant>
                val dayNum = entry.key
                    .removePrefix("number_")
                    .substringBefore('_')
                    .toIntOrNull()
                dayNum?.let { it to entry }
            }
            .groupBy({ it.first }, { it.second })
            .mapValues { (_, list) -> list.sortedBy { it.key }.map { it.value } }
    }

    /** Automatic support for future `year_<yyyy>_<variant>.xml` sheets! */
    private val yearsByYear: Map<Int, List<DrawableResource>> by lazy {
        allDrawables.entries
            .filter { it.key.startsWith("year_") }
            .mapNotNull { entry ->
                val yr = entry.key
                    .removePrefix("year_")
                    .substringBefore('_')
                    .toIntOrNull()
                yr?.let { it to entry }
            }
            .groupBy({ it.first }, { it.second })
            .mapValues { (_, list) -> list.sortedBy { it.key }.map { it.value } }
    }

    // Session-stable caches mirroring ResourceHelper.java
    private val monthSessionCache = mutableMapOf<String, DrawableResource>()
    private val dayOfWeekSessionCache = mutableMapOf<String, DrawableResource>()
    private val dayNumberSessionCache = mutableMapOf<String, DrawableResource>()
    private val dividerSessionCache = mutableMapOf<String, DrawableResource>()
    private val yearSessionCache = mutableMapOf<Int, DrawableResource>()
    private val verticalArtSessionCache = mutableMapOf<String, DrawableResource>()
    private val isolatedArtSessionCache = mutableMapOf<String, DrawableResource>()

    val topHeaderDivider: DrawableResource by lazy {
        dividers
            .filter { it.first.contains("stars") }
            .randomOrNull()
            ?.second
            ?: Res.drawable.divider_stars
    }

    val iconToday: DrawableResource get() = Res.drawable.icon_today
    val iconMonth: DrawableResource get() = Res.drawable.icon_month
    val iconWeek: DrawableResource get() = Res.drawable.icon_week
    val iconDay: DrawableResource get() = Res.drawable.icon_day

    fun menstrualFlowIcon(iconPref: String): DrawableResource =
        if (iconPref == "flower") Res.drawable.flower else Res.drawable.blood_drop

    val menstrualDotIcon: DrawableResource get() = Res.drawable.dot

    fun moonIconForPhase(phase: LunarPhaseType): DrawableResource = when (phase) {
        LunarPhaseType.NEW_MOON -> Res.drawable.moon_newmoon
        LunarPhaseType.FIRST_QUARTER -> Res.drawable.moon_firstquarter
        LunarPhaseType.FULL_MOON -> Res.drawable.moon_fullmoon
        LunarPhaseType.LAST_QUARTER -> Res.drawable.moon_lastquarter
    }

    fun getMonthHeaderDrawable(monthLower: String): DrawableResource {
        val key = monthLower.lowercase()
        return monthSessionCache.getOrPut(key) {
            monthsByName[key]?.randomOrNull() ?: Res.drawable.month_january_1
        }
    }

    fun getYearHeaderDrawableOrNull(year: Int): DrawableResource? {
        val candidates = yearsByYear[year] ?: return null
        return yearSessionCache.getOrPut(year) {
            candidates.random()
        }
    }

    fun getDayOfWeekDrawable(date: SimpleDate): DrawableResource {
        val cacheKey = "weekday_${date.toStorageKey()}"
        return dayOfWeekSessionCache.getOrPut(cacheKey) {
            daysByName[date.dayNameLower]?.randomOrNull() ?: Res.drawable.day_monday_1
        }
    }

    /** Header day-of-week art for Monthly grid header (0=Monday..6=Sunday) for a given month. */
    fun getMonthHeaderWeekdayDrawable(monthStart: SimpleDate, weekdayIndex: Int): DrawableResource {
        val weekdayName = SimpleDate.DAY_NAMES_LOWER[weekdayIndex.coerceIn(0, 6)]
        val cacheKey = "monthheader_${monthStart.year}_${monthStart.month}_$weekdayIndex"
        return dayOfWeekSessionCache.getOrPut(cacheKey) {
            daysByName[weekdayName]?.randomOrNull() ?: Res.drawable.day_monday_1
        }
    }

    fun getDayNumberDrawable(date: SimpleDate): DrawableResource {
        val cacheKey = "daynumber_${date.toStorageKey()}"
        return dayNumberSessionCache.getOrPut(cacheKey) {
            numbersByDay[date.day]?.randomOrNull() ?: Res.drawable.number_1_1
        }
    }

    fun getDividerDrawable(date: SimpleDate): DrawableResource {
        val cacheKey = "divider_${date.toStorageKey()}"
        return dividerSessionCache.getOrPut(cacheKey) {
            dividers.randomOrNull()?.second ?: Res.drawable.divider_line_1
        }
    }

    /** All discovered `vertical_<name>.xml` border/margin artwork resources. */
    fun getAllVerticalArt(): List<Pair<String, DrawableResource>> = verticalArt

    /** All discovered `art_<name>.xml` standalone/isolated spot artwork resources. */
    fun getAllIsolatedArt(): List<Pair<String, DrawableResource>> = isolatedArt

    /** Session-stable vertical margin/border artwork lookup for a given date (or null if none present). */
    fun getVerticalArtDrawableOrNull(date: SimpleDate): DrawableResource? {
        if (verticalArt.isEmpty()) return null
        val cacheKey = "vertical_${date.toStorageKey()}"
        return verticalArtSessionCache.getOrPut(cacheKey) {
            verticalArt.random().second
        }
    }

    /** Session-stable isolated spot artwork lookup for a given date (or null if none present). */
    fun getIsolatedArtDrawableOrNull(date: SimpleDate): DrawableResource? {
        if (isolatedArt.isEmpty()) return null
        val cacheKey = "art_${date.toStorageKey()}"
        return isolatedArtSessionCache.getOrPut(cacheKey) {
            isolatedArt.random().second
        }
    }
}
