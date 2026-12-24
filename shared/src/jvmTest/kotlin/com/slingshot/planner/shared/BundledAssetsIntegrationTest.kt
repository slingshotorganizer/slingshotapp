/*
 * Slingshot Organizer
 * Copyright (C) 2021-2026 Slingshot Collective
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.slingshot.planner.shared

import com.slingshot.planner.shared.data.ArtworkCatalog
import com.slingshot.planner.shared.data.HistoricalEventsRepository
import com.slingshot.planner.shared.data.MoonPhaseRepository
import com.slingshot.planner.shared.model.SimpleDate
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class BundledAssetsIntegrationTest {

    @Test
    fun bundledHistoricalEventsAndMoonDatabaseLoadAcrossFullYear() = runBlocking {
        HistoricalEventsRepository.ensureLoaded()
        MoonPhaseRepository.ensureLoaded()

        val jan1Events = HistoricalEventsRepository.getAllEventsForDate(SimpleDate(2026, 1, 1))
        assertTrue(jan1Events.size >= 10, "Expected rich January 1 historical events, got ${jan1Events.size}")
        assertTrue(jan1Events.any { it.year.isEmpty() && it.cleanEventText.contains("New Year", ignoreCase = true) })
        assertTrue(jan1Events.any { it.cleanEventText.contains("Enslaved Haitians", ignoreCase = true) })
        assertTrue(jan1Events.none { it.cleanEventText.contains("Full Moon", ignoreCase = true) })

        val may1Events = HistoricalEventsRepository.getAllEventsForDate(SimpleDate(2026, 5, 1))
        assertTrue(may1Events.any { it.year.isEmpty() && it.cleanEventText.contains("May Day") })

        // Verify updated dates added and struck-through entries removed
        val dec4Events = HistoricalEventsRepository.getAllEventsForDate(SimpleDate(2026, 12, 4))
        assertTrue(dec4Events.any { it.year == "2024" && it.cleanEventText.contains("Luigi Mangione") })

        val mar31Events = HistoricalEventsRepository.getAllEventsForDate(SimpleDate(2026, 3, 31))
        assertTrue(mar31Events.any { it.year.isEmpty() && it.cleanEventText == "Farmworkers Day" })
        assertTrue(mar31Events.none { it.cleanEventText.contains("Cesar Chavez") })

        // Verify all 366 calendar days (using leap year 2028) load cleanly with no leftover ~/2027/2018-holiday artifacts
        var dayCursor = SimpleDate(2028, 1, 1)
        var checkedDays = 0
        while (dayCursor.year == 2028) {
            val events = HistoricalEventsRepository.getAllEventsForDate(dayCursor)
            assertTrue(events.size >= 6, "Expected >= 6 events on $dayCursor, got ${events.size}")
            for (ev in events) {
                assertTrue(!ev.cleanEventText.contains("~"), "Leftover tilde on $dayCursor: ${ev.formattedLine()}")
                assertTrue(ev.year != "2027", "Leftover 2027 year prefix on $dayCursor: ${ev.formattedLine()}")
                assertTrue(ev.year != "12" && ev.year != "4", "Mis-parsed leading number on $dayCursor: ${ev.formattedLine()}")
            }
            checkedDays++
            dayCursor = dayCursor.plusDays(1)
        }
        kotlin.test.assertEquals(366, checkedDays)

        // Verify movable dates integrate dynamically through HistoricalEventsRepository
        val easter2026 = HistoricalEventsRepository.getAllEventsForDate(SimpleDate(2026, 4, 5))
        assertTrue(easter2026.any { it.year.isEmpty() && it.cleanEventText == "Easter Sunday (Christian)" })
        val easter2027 = HistoricalEventsRepository.getAllEventsForDate(SimpleDate(2027, 3, 28))
        assertTrue(easter2027.any { it.year.isEmpty() && it.cleanEventText == "Easter Sunday (Christian)" })

        // Count lunar events across 2026 (~48-50 moon phases/eclipses per year)
        var lunarCount2026 = 0
        var eclipseCount2026 = 0
        var cursor = SimpleDate(2026, 1, 1)
        while (cursor.year == 2026) {
            val lunar = MoonPhaseRepository.getLunarEvent(cursor)
            if (lunar != null) {
                lunarCount2026++
                if (lunar.description.contains("Eclipse", ignoreCase = true)) {
                    eclipseCount2026++
                }
            }
            cursor = cursor.plusDays(1)
        }
        assertTrue(lunarCount2026 in 46..53, "Expected ~49 lunar phase dates in 2026, got $lunarCount2026")
        assertTrue(eclipseCount2026 >= 2, "Expected solar/lunar eclipses in 2026, got $eclipseCount2026")
    }

    @Test
    fun artworkCatalogDiscoversAllBuildingBlockCategories() {
        val sampleDate = SimpleDate(2026, 8, 17)
        assertNotNull(ArtworkCatalog.getMonthHeaderDrawable("august"))
        assertNotNull(ArtworkCatalog.getDayOfWeekDrawable(sampleDate))
        assertNotNull(ArtworkCatalog.getDayNumberDrawable(sampleDate))
        assertNotNull(ArtworkCatalog.getDividerDrawable(sampleDate))

        val vertical = ArtworkCatalog.getAllVerticalArt()
        val isolated = ArtworkCatalog.getAllIsolatedArt()
        assertTrue(vertical.size >= 8, "Expected extracted vertical_* artwork, got ${vertical.size}")
        assertTrue(isolated.size >= 80, "Expected extracted art_* artwork, got ${isolated.size}")
        assertNotNull(ArtworkCatalog.getVerticalArtDrawableOrNull(sampleDate))
        assertNotNull(ArtworkCatalog.getIsolatedArtDrawableOrNull(sampleDate))
    }
}
