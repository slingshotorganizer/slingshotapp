/*
 * Slingshot Organizer
 * Copyright (C) 2021-2026 Slingshot Collective
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.slingshot.planner.shared

import com.slingshot.planner.shared.data.ColourPalette
import com.slingshot.planner.shared.data.EventsQueryEngine
import com.slingshot.planner.shared.data.HistoricalEventsRepository
import com.slingshot.planner.shared.data.ICalendarCalDavCodec
import com.slingshot.planner.shared.data.LegacyV1MigrationParser
import com.slingshot.planner.shared.data.MenstrualTrackerEngine
import com.slingshot.planner.shared.data.MovableHolidaysEngine
import com.slingshot.planner.shared.model.CalendarEvent
import com.slingshot.planner.shared.model.LunarEvent
import com.slingshot.planner.shared.model.LunarPhaseType
import com.slingshot.planner.shared.model.MenstrualRecord
import com.slingshot.planner.shared.model.MenstrualStatus
import com.slingshot.planner.shared.model.SimpleDate
import com.slingshot.planner.shared.model.SimpleDateTime
import com.slingshot.planner.shared.model.SlingshotSettings
import com.slingshot.planner.shared.platform.PlatformTime
import com.slingshot.planner.shared.ui.navigation.CalendarKeyboardNavigator
import com.slingshot.planner.shared.ui.navigation.DayFocusableItem
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SlingshotCoreTest {

    @Test
    fun simpleDateEpochRoundTripAndRangeIndices() {
        // 1900-01-01 was a Monday (dayOfWeekMondayZero == 0)
        assertEquals(0, SimpleDate.RANGE_START.dayOfWeekMondayZero)

        val sampleDates = listOf(
            SimpleDate(1900, 1, 1),
            SimpleDate(1970, 1, 1),
            SimpleDate(2000, 2, 29), // leap year 2000
            SimpleDate(2026, 12, 15),
            SimpleDate(2099, 12, 31)
        )

        for (d in sampleDates) {
            val epochDays = d.toEpochDays()
            assertEquals(d, SimpleDate.fromEpochDays(epochDays))

            val dayIdx = SimpleDate.dayIndexInRange(d)
            assertEquals(d, SimpleDate.dateFromDayIndex(dayIdx))

            val monthIdx = SimpleDate.monthIndexInRange(d)
            val monthStart = SimpleDate.monthStartFromIndex(monthIdx)
            assertEquals(d.year, monthStart.year)
            assertEquals(d.month, monthStart.month)
            assertEquals(1, monthStart.day)
        }
    }

    @Test
    fun historicalEventsParserAndChronologicalComparator() {
        val sampleText = """
            January 1
            1994 EZLN launches uprising in Chiapas
            New Year's Day
            49 BCE Caesar crosses Rubicon
            411 BC Athenian oligarchy
            43 CE Roman writer Cicero beheaded
            450 BCE Early assembly
            1804 Enslaved Haitians declare independence
            1996 BC Judge issues warrant

            January 6
            12th Night – first King Cake party of Mardi Gras season

            April 20
            4:20 Safety Break—Light one up!
        """.trimIndent()

        val parsed = HistoricalEventsRepository.parseHistoricalEventsText(sampleText)
        val jan1 = parsed["january" to "1"]
        assertNotNull(jan1)
        assertEquals(8, jan1.size)

        // Expected order: no-year -> 450 BCE -> 411 BC -> 49 BCE -> 43 CE -> 1804 -> 1994 -> 1996
        assertEquals("", jan1[0].year)
        assertEquals("450 BCE", jan1[1].year)
        assertEquals("411 BC", jan1[2].year)
        assertEquals("49 BCE", jan1[3].year)
        assertEquals("43 CE", jan1[4].year)
        assertEquals("1804", jan1[5].year)
        assertEquals("1994", jan1[6].year)
        assertEquals("1996", jan1[7].year)
        assertEquals("BC Judge issues warrant", jan1[7].event)

        // Leading digits not followed by whitespace ("12th", "4:20") must stay yearless
        val jan6 = parsed["january" to "6"]?.single()
        assertNotNull(jan6)
        assertEquals("", jan6.year)
        assertTrue(jan6.event.startsWith("12th Night"))

        val apr20 = parsed["april" to "20"]?.single()
        assertNotNull(apr20)
        assertEquals("", apr20.year)
        assertTrue(apr20.event.startsWith("4:20 Safety Break"))
    }

    @Test
    fun movableHolidaysShiftAccuratelyYearToYear() {
        fun eventsOn(y: Int, m: Int, d: Int): List<String> =
            MovableHolidaysEngine.getMovableEventsForDate(SimpleDate(y, m, d)).map { it.event }

        // MLK Day: Jan 19 in 2026 vs Jan 18 in 2027
        assertTrue(eventsOn(2026, 1, 19).any { it.contains("Martin Luther King") })
        assertTrue(eventsOn(2027, 1, 18).any { it.contains("Martin Luther King") })

        // Easter cycle: Easter Apr 5, 2026 vs Mar 28, 2027
        assertTrue(eventsOn(2026, 3, 29).contains("Palm Sunday (Christian)"))
        assertTrue(eventsOn(2026, 4, 3).contains("Good Friday (Christian)"))
        assertTrue(eventsOn(2026, 4, 5).contains("Easter Sunday (Christian)"))

        assertTrue(eventsOn(2027, 2, 9).contains("Mardi Gras"))
        assertTrue(eventsOn(2027, 2, 10).contains("Ash Wednesday (Christian)"))
        assertTrue(eventsOn(2027, 3, 21).contains("Palm Sunday (Christian)"))
        assertTrue(eventsOn(2027, 3, 26).contains("Good Friday (Christian)"))
        assertTrue(eventsOn(2027, 3, 28).contains("Easter Sunday (Christian)"))

        // Lunar New Year: 2026 Feb 17 (Horse - 4724) vs 2027 Feb 6 (Goat - 4725)
        assertTrue(eventsOn(2026, 2, 17).contains("Lunar New Year (Year of the Horse – 4724)"))
        assertTrue(eventsOn(2027, 2, 6).contains("Lunar New Year (Year of the Goat – 4725)"))

        // Hebrew / Jewish holidays (2027)
        assertTrue(eventsOn(2027, 3, 22).contains("Purim starts at sundown (Jewish)"))
        assertTrue(eventsOn(2027, 4, 21).contains("Passover begins at sundown (Jewish)"))
        assertTrue(eventsOn(2027, 10, 1).contains("Rosh Hashanah begins at sundown (Jewish New Year 5788)"))
        assertTrue(eventsOn(2027, 10, 10).contains("Yom Kippur begins at sundown (Jewish)"))
        assertTrue(eventsOn(2027, 12, 24).contains("Chanukah begins at sundown (Jewish)"))

        // Islamic Umm al-Qura holidays (2027)
        assertTrue(eventsOn(2027, 2, 8).contains("Ramadan begins at sunset (Muslim)"))
        assertTrue(eventsOn(2027, 3, 9).contains("Eid al-Fitr begins at sundown (Muslim)"))
        assertTrue(eventsOn(2027, 5, 16).contains("Eid al Adha begins at sunset (Muslim)"))
        assertTrue(eventsOn(2027, 8, 14).contains("Mawlid al-Nabi begins at sundown (Muslim)"))

        // Hindu & Jain holidays (2027)
        assertTrue(eventsOn(2027, 4, 19).contains("Mahavir Jayanti (Jain)"))
        assertTrue(eventsOn(2027, 8, 25).contains("Krishna Janmashtami (Hindu)"))
        assertTrue(eventsOn(2027, 8, 27).contains("Paryushan begins (Jain)"))
        assertTrue(eventsOn(2027, 10, 9).contains("Dasera (Hindu)"))
        assertTrue(eventsOn(2027, 10, 29).contains("Diwali (Hindu, Jain, Sikh)"))

        // Observed bank holidays, Denim Day, Arbor Day, Thanksgiving, Buy Nothing Day (2027)
        assertTrue(eventsOn(2027, 4, 28).any { it.startsWith("Denim Day") })
        assertTrue(eventsOn(2027, 4, 30).contains("Arbor Day, US"))
        assertTrue(eventsOn(2027, 6, 18).contains("Juneteenth (bank holiday)"))
        assertTrue(eventsOn(2027, 11, 25).contains("Thanksgiving (United States)"))
        assertTrue(eventsOn(2027, 11, 26).contains("Buy Nothing Day"))
    }

    @Test
    fun menstrualTrackerAveragesPredictionsAndMatrix() {
        val start1 = SimpleDate(2026, 10, 1)
        val start2 = start1.plusDays(28)

        var records = emptyList<MenstrualRecord>()
        for (i in 0 until 5) {
            records = MenstrualTrackerEngine.toggleFlowForDate(records, start1.plusDays(i))
            records = MenstrualTrackerEngine.toggleFlowForDate(records, start2.plusDays(i))
        }
        assertEquals(10, records.size)

        val stats = MenstrualTrackerEngine.calculateAverages(records, ignoreIrregular = true)
        assertNotNull(stats)
        assertEquals(5f, stats.averagePeriodLength)
        assertEquals(28f, stats.averageCycleLength)

        // Next predicted period starts 28 days after start2
        val nextPredictedStart = start2.plusDays(28)
        assertEquals(
            MenstrualStatus.PREDICTED_FLOW,
            MenstrualTrackerEngine.getStatusForDate(records, nextPredictedStart, stats, true, true)
        )
        // Ovulation is 14 days before nextPredictedStart
        assertEquals(
            MenstrualStatus.OVULATION,
            MenstrualTrackerEngine.getStatusForDate(records, nextPredictedStart.plusDays(-14), stats, true, true)
        )
        // Fertile window is 19..15 days before nextPredictedStart
        assertEquals(
            MenstrualStatus.FERTILE,
            MenstrualTrackerEngine.getStatusForDate(records, nextPredictedStart.plusDays(-17), stats, true, true)
        )

        val matrix = MenstrualTrackerEngine.buildMenstrualCalendarMatrix(
            pivotDate = start2,
            records = records,
            stats = stats,
            showOvulation = true,
            showFertility = true
        )
        assertEquals(14 * 29, matrix.size)
    }

    @Test
    fun eventMultiDayExpansionPreservesOriginalSummary() {
        val d1 = SimpleDate(2026, 12, 15)
        val d3 = SimpleDate(2026, 12, 17)
        val startMs = PlatformTime.localDateTimeToEpochMs(SimpleDateTime(d1, 10, 0))
        val endMs = PlatformTime.localDateTimeToEpochMs(SimpleDateTime(d3, 16, 0))

        val multiDay = CalendarEvent(
            id = "ev1",
            summary = "Bookfair",
            startEpochMs = startMs,
            endEpochMs = endMs
        )
        val indexed = EventsQueryEngine.indexEventsByDate(listOf(multiDay))
        assertEquals("Bookfair (Day 1 of 3)", indexed[d1]?.single()?.displaySummary)
        assertEquals("Bookfair", indexed[d1]?.single()?.summary)
        assertEquals("Bookfair (Day 2 of 3)", indexed[d1.plusDays(1)]?.single()?.displaySummary)
        assertEquals("Bookfair (Day 3 of 3)", indexed[d3]?.single()?.displaySummary)
    }

    @Test
    fun eventColorPaletteRoundTripAndHighlight() {
        for (idx in ColourPalette.CalendarEventColors.indices) {
            val argb = ColourPalette.CalendarEventColors[idx]
            assertEquals(idx.toString(), ColourPalette.colorIdForEventColor(argb))
            assertEquals(argb, ColourPalette.eventColorForIdStrict(idx.toString()))
        }
        val highlight = ColourPalette.getTodayHighlightArgb(
            ColourPalette.DEEP_RED_ARGB,
            ColourPalette.LIGHT_GREY_ARGB
        )
        assertTrue((highlight ushr 24) == 0xFF)
    }

    @Test
    fun deduplicatesSameNamedEventsAcrossMultipleCalendarsWhenEnabled() {
        assertTrue(SlingshotSettings().deduplicateEvents)

        val dec24 = SimpleDate(2026, 12, 24)
        val allDayStart = PlatformTime.localDateTimeToEpochMs(SimpleDateTime(dec24, 0, 0, 0))
        val allDayEnd = PlatformTime.localDateTimeToEpochMs(SimpleDateTime(dec24, 23, 59, 59))
        val dinnerStart = PlatformTime.localDateTimeToEpochMs(SimpleDateTime(dec24, 19, 0, 0))
        val dinnerEnd = PlatformTime.localDateTimeToEpochMs(SimpleDateTime(dec24, 21, 0, 0))

        val duplicates = listOf(
            CalendarEvent(id = "h1", calendarId = "us_holidays", summary = "Christmas Eve", startEpochMs = allDayStart, endEpochMs = allDayEnd, isAllDay = true, canModify = false),
            CalendarEvent(id = "h2", calendarId = "fr_holidays", summary = "Christmas eve", startEpochMs = allDayStart, endEpochMs = allDayEnd, isAllDay = true, canModify = false),
            CalendarEvent(id = "h3", calendarId = "uk_holidays", summary = " Christmas  Eve ", startEpochMs = allDayStart, endEpochMs = allDayEnd, isAllDay = true, canModify = false),
            CalendarEvent(id = "own", calendarId = "family", summary = "Christmas Eve", description = "Family dinner", startEpochMs = allDayStart, endEpochMs = allDayEnd, isAllDay = true, canModify = true),
            CalendarEvent(id = "other", calendarId = "primary", summary = "Morning Bake", startEpochMs = dinnerStart, endEpochMs = dinnerEnd, isAllDay = false, canModify = true)
        )

        val deduped = EventsQueryEngine.indexEventsByDate(duplicates, deduplicateSameName = true)[dec24].orEmpty()
        assertEquals(2, deduped.size)
        // Writable personal/family entry wins over read-only holiday duplicates
        assertEquals("own", deduped.first { it.summary.contains("Christmas", ignoreCase = true) }.id)

        val nonDeduped = EventsQueryEngine.indexEventsByDate(duplicates, deduplicateSameName = false)[dec24].orEmpty()
        assertEquals(5, nonDeduped.size)
    }

    @Test
    fun legacyV1MenstrualRecordsAndAccountsAndUnsyncedEventsMigrateCleanly() {
        // 1. Exact legacy ArrayList<MenstrualEvent>.toString() format (including non-midnight dialog timestamps)
        val oct1Midnight = PlatformTime.localDateTimeToEpochMs(SimpleDateTime(SimpleDate(2026, 10, 1), 0, 0, 0))
        val oct2Afternoon = PlatformTime.localDateTimeToEpochMs(SimpleDateTime(SimpleDate(2026, 10, 2), 15, 42, 19))
        val legacyMenstrualJson = """[{"date":"$oct1Midnight","event":"flow"}, {"date":"$oct2Afternoon","event":"flow"}]"""

        val parsedMenstrual = LegacyV1MigrationParser.parseMenstrualRecordsJson(legacyMenstrualJson)
        assertEquals(2, parsedMenstrual.size)
        assertTrue(MenstrualTrackerEngine.hasRecordedFlow(parsedMenstrual, SimpleDate(2026, 10, 1)))
        assertTrue(MenstrualTrackerEngine.hasRecordedFlow(parsedMenstrual, SimpleDate(2026, 10, 2)))

        // 2. Legacy 1.x timed all-day detection (00:00:00 .. 23:59:59.999)
        val may10AllDayStart = PlatformTime.localDateTimeToEpochMs(SimpleDateTime(SimpleDate(2026, 5, 10), 0, 0, 0))
        val may10AllDayEnd = PlatformTime.localDateTimeToEpochMs(SimpleDateTime(SimpleDate(2026, 5, 10), 23, 59, 59)) + 999L
        val may10NormalEnd = PlatformTime.localDateTimeToEpochMs(SimpleDateTime(SimpleDate(2026, 5, 10), 23, 59, 0))
        assertTrue(LegacyV1MigrationParser.isLegacy1xTimedAllDay(may10AllDayStart, may10AllDayEnd))
        assertFalse(LegacyV1MigrationParser.isLegacy1xTimedAllDay(may10AllDayStart, may10NormalEnd))

        // 3. Legacy 1.x SharedPreferences snapshot: accounts, calendar lists, synced vs unsynced events,
        //    plus OPERATION_QUEUE containing 1.x's `}"span":1}` serialization quirk.
        val calendarListJson = """
            {"items":[
                {"id":"alice@example.org","summary":"alice@example.org"},
                {"id":"collective123@group.calendar.google.com","summary":"Collective Shifts"}
            ]}
        """.trimIndent()

        val cachedCollectiveEventsJson = """
            {"items":[
                {
                    "id":"google_synced_id_999",
                    "summary":"Already Synced Meeting",
                    "start":{"dateTime":"2026-05-09T14:00:00.000Z","timeZone":"UTC"},
                    "end":{"dateTime":"2026-05-09T15:00:00.000Z","timeZone":"UTC"}
                },
                {
                    "summary":"Offline Bookfair Shift",
                    "description":"Table setup",
                    "colorId":"0",
                    "start":{"dateTime":"2026-05-10T16:00:00.000+02:00","timeZone":"Europe/Rome"},
                    "end":{"dateTime":"2026-05-10T18:00:00.000+02:00","timeZone":"Europe/Rome"},
                    "recurrence":["RRULE:FREQ=WEEKLY"],
                    "reminders":{"useDefault":false,"overrides":[{"method":"popup","minutes":30}]}
                }
            ]}
        """.trimIndent()

        // Exact 1.x CalendarOperation.toString() + SlingshotEvent.toString() (`"\"event\":" + event.toString() + "}" + "\"span\":"`)
        val legacyOperationQueueJson =
            """[{"operation_type":"2","slingshot_event":{"account_name":"alice@example.org","calendar_id":"alice@example.org","event":{"summary":"Queued Offline Dentist","colorId":"4","start":{"dateTime":"2026-05-12T09:30:00.000Z"},"end":{"dateTime":"2026-05-12T10:30:00.000Z"}}}"span":1},"flag":false}]"""

        val simulatedV1Prefs: Map<String, Any?> = mapOf(
            "settings_account_name" to "placeholder",
            "settings_account_enabled_unused" to true,
            "settings_account_alice@example.org" to true,
            "settings_account_bob@example.org" to false,
            "alice@example.org_CALENDAR_LIST" to calendarListJson,
            "collective123@group.calendar.google.com" to cachedCollectiveEventsJson,
            "OPERATION_QUEUE" to legacyOperationQueueJson
        )

        val accounts = LegacyV1MigrationParser.discoverLegacyAccountNames(simulatedV1Prefs)
        assertEquals(listOf("alice@example.org", "bob@example.org"), accounts)

        val calList = LegacyV1MigrationParser.parseLegacyCalendarListEntries(calendarListJson)
        assertEquals(2, calList.size)
        assertEquals("collective123@group.calendar.google.com" to "Collective Shifts", calList[1])

        val unsynced = LegacyV1MigrationParser.extractUnsyncedV1Events(simulatedV1Prefs)
        // Synced event ("google_synced_id_999") is skipped; both unsynced local events are recovered
        assertEquals(2, unsynced.size)

        val shift = unsynced.first { it.summary == "Offline Bookfair Shift" }
        assertEquals("alice@example.org", shift.accountName)
        assertEquals("collective123@group.calendar.google.com", shift.calendarId)
        assertEquals("Table setup", shift.description)
        assertNull(shift.colorId) // "0" normalized to null (default main colour)
        assertEquals("WEEKLY", shift.recurrenceFreq)
        assertEquals(30, shift.reminderMinutes)
        // 2026-05-10T16:00:00+02:00 == 2026-05-10T14:00:00Z
        assertEquals(LegacyV1MigrationParser.parseRfc3339ToEpochMs("2026-05-10T14:00:00.000Z"), shift.startEpochMs)

        val dentist = unsynced.first { it.summary == "Queued Offline Dentist" }
        assertEquals("alice@example.org", dentist.accountName)
        assertEquals("alice@example.org", dentist.calendarId)
        assertEquals("4", dentist.colorId)
    }

    @Test
    fun keyboardNavigatorCyclesEventsAndTreatsHistoricalBlockAsSingleItem() {
        val mon = SimpleDate(2026, 12, 21)
        val tue = SimpleDate(2026, 12, 22)
        val wed = SimpleDate(2026, 12, 23) // completely empty day (0 events, no moon, 0 historical)

        val ev1 = CalendarEvent(id = "e1", calendarId = "cal1", summary = "Morning Meeting")
        val ev2 = CalendarEvent(id = "e2", calendarId = "cal1", summary = "Evening Potluck")
        val lunarTue = LunarEvent(
            date = tue,
            epochMs = 0L,
            phase = LunarPhaseType.FULL_MOON,
            description = "Full Moon"
        )

        val eventsByDate = mapOf(
            mon to listOf(ev1, ev2)
        )

        val items = CalendarKeyboardNavigator.buildFocusableItemsForDates(
            dates = listOf(mon, tue, wed),
            eventsByDate = eventsByDate,
            getLunarEvent = { d -> if (d == tue) lunarTue else null },
            // Even when multiple historical events exist on Mon and Tue, each day gets only ONE HistoricalBlock item
            hasHistoricalEvents = { d -> d == mon || d == tue }
        )

        // Expected 6 items total:
        // Mon: Event(e1), Event(e2), HistoricalBlock(mon)
        // Tue: Lunar(tue), HistoricalBlock(tue)
        // Wed: DayHeaderOnly(wed)
        assertEquals(6, items.size)
        assertIs<DayFocusableItem.Event>(items[0])
        assertIs<DayFocusableItem.Event>(items[1])
        assertIs<DayFocusableItem.HistoricalBlock>(items[2])
        assertIs<DayFocusableItem.Lunar>(items[3])
        assertIs<DayFocusableItem.HistoricalBlock>(items[4])
        assertIs<DayFocusableItem.DayHeaderOnly>(items[5])

        // Initial forward press when currentDate == tue starts on Tuesday's first item (Lunar)
        var focused = CalendarKeyboardNavigator.stepFocusedItem(items, null, currentDate = tue, forward = true)
        assertEquals(items[3], focused)

        // Next forward press selects Tuesday's single HistoricalBlock
        focused = CalendarKeyboardNavigator.stepFocusedItem(items, focused, currentDate = tue, forward = true)
        assertEquals(items[4], focused)

        // Next forward press selects empty Wednesday's DayHeaderOnly
        focused = CalendarKeyboardNavigator.stepFocusedItem(items, focused, currentDate = tue, forward = true)
        assertEquals(items[5], focused)

        // Next forward press wraps cleanly to Monday's first event
        focused = CalendarKeyboardNavigator.stepFocusedItem(items, focused, currentDate = wed, forward = true)
        assertEquals(items[0], focused)

        // Backward press wraps back to Wednesday
        focused = CalendarKeyboardNavigator.stepFocusedItem(items, focused, currentDate = mon, forward = false)
        assertEquals(items[5], focused)
    }

    @Test
    fun monthGridDayAndEventNavigationCrossesMonthBoundariesCleanly() {
        val dec1 = SimpleDate(2026, 12, 1)
        val dec31 = SimpleDate(2026, 12, 31)

        // Left from Dec 1 -> Nov 30 (previous month)
        assertEquals(SimpleDate(2026, 11, 30), CalendarKeyboardNavigator.stepMonthGridDay(dec1, -1))
        // Up from Dec 3 -> Nov 26 (previous month)
        assertEquals(SimpleDate(2026, 11, 26), CalendarKeyboardNavigator.stepMonthGridDay(SimpleDate(2026, 12, 3), -7))
        // Right from Dec 31 -> Jan 1 of next year
        assertEquals(SimpleDate(2027, 1, 1), CalendarKeyboardNavigator.stepMonthGridDay(dec31, +1))
        // Down from Dec 28 -> Jan 4 of next year
        assertEquals(SimpleDate(2027, 1, 4), CalendarKeyboardNavigator.stepMonthGridDay(SimpleDate(2026, 12, 28), +7))

        // Tab through event days in December
        val dec5 = SimpleDate(2026, 12, 5)
        val dec24 = SimpleDate(2026, 12, 24)
        val events = mapOf(
            dec5 to listOf(CalendarEvent(id = "a", summary = "Event A")),
            dec24 to listOf(CalendarEvent(id = "b", summary = "Event B"))
        )
        assertEquals(dec5, CalendarKeyboardNavigator.stepMonthEventDay(dec1, events, { null }, forward = true))
        assertEquals(dec24, CalendarKeyboardNavigator.stepMonthEventDay(dec5, events, { null }, forward = true))
        // Wraps back to first event day in month
        assertEquals(dec5, CalendarKeyboardNavigator.stepMonthEventDay(dec24, events, { null }, forward = true))
        assertEquals(dec24, CalendarKeyboardNavigator.stepMonthEventDay(dec5, events, { null }, forward = false))
    }

    @Test
    fun iCalendarRfc5545ParserSerializerRecurrenceAndExDateRoundTrip() {
        val sampleIcs = """
            BEGIN:VCALENDAR
            VERSION:2.0
            X-WR-CALNAME:Long Haul Infoshop
            X-APPLE-CALENDAR-COLOR:#51B749FF
            BEGIN:VTIMEZONE
            TZID:Custom/Berkeley
            BEGIN:STANDARD
            TZOFFSETTO:-0800
            END:STANDARD
            END:VTIMEZONE
            BEGIN:VEVENT
            UID:allday-bookfair-2026
            DTSTART;VALUE=DATE:20261224
            DTEND;VALUE=DATE:20261225
            SUMMARY:Anarchist Bookfair\, Winter
            DESCRIPTION:Bring zines\nand tables
            LOCATION:3124 Shattuck Ave
            END:VEVENT
            BEGIN:VEVENT
            UID:weekly-shift-2026
            DTSTART;TZID="Custom/Berkeley":20261201T100000
            DTEND;TZID="Custom/Berkeley":20261201T120000
            RRULE:FREQ=WEEKLY;COUNT=4
            EXDATE;TZID="Custom/Berkeley":20261208T100000
            SUMMARY:Collective Shift
            BEGIN:VALARM
            ACTION:DISPLAY
            TRIGGER:-PT30M
            END:VALARM
            END:VEVENT
            BEGIN:VEVENT
            UID:weekly-shift-2026
            RECURRENCE-ID;TZID="Custom/Berkeley":20261215T100000
            DTSTART;TZID="Custom/Berkeley":20261215T140000
            DTEND;TZID="Custom/Berkeley":20261215T160000
            SUMMARY:Collective Shift (Moved to Afternoon)
            END:VEVENT
            END:VCALENDAR
        """.trimIndent()

        val parsed = ICalendarCalDavCodec.parseIcsCalendar(
            icsText = sampleIcs,
            accountName = "Infoshop",
            calendarId = "cal1",
            windowStartDate = SimpleDate(2026, 1, 1),
            windowEndDate = SimpleDate(2027, 1, 31)
        )

        assertEquals("Long Haul Infoshop", parsed.calendarName)
        assertEquals("10", parsed.calendarColorId) // #51B749 matches swatch 10

        // 1 all-day event + (4 weekly occurrences - 1 EXDATE) = 4 total events
        assertEquals(4, parsed.events.size)

        val allday = parsed.events.first { it.id == "allday-bookfair-2026" }
        assertTrue(allday.isAllDay)
        assertEquals("Anarchist Bookfair, Winter", allday.summary)
        assertTrue(allday.description.contains("Bring zines\nand tables"))
        assertTrue(allday.description.contains("3124 Shattuck Ave"))
        // Exclusive DTEND 20261225 must span 1 day (2026-12-24), not 2
        assertEquals(1, EventsQueryEngine.calculateSpanDays(allday.startEpochMs, allday.endEpochMs, isAllDay = true))

        val shifts = parsed.events.filter { it.recurringEventId == "weekly-shift-2026" }
        assertEquals(3, shifts.size)
        assertEquals(30, shifts.first().reminderMinutes)
        assertTrue(shifts.any { it.summary == "Collective Shift (Moved to Afternoon)" })

        // Test single-occurrence EXDATE injection + serialization round-trip
        val masterShift = shifts.first()
        val serializedMaster = ICalendarCalDavCodec.serializeSingleEventToIcs(masterShift, uid = "series-99")
        val thirdOccurrenceStart = shifts.last().startEpochMs
        val withExDate = ICalendarCalDavCodec.appendExDateToIcs(
            existingRawIcs = serializedMaster,
            masterEvent = masterShift,
            uid = "series-99",
            excludedOccurrenceStartMs = thirdOccurrenceStart
        )
        assertTrue(withExDate.contains("EXDATE"))

        // Normalize webcal:// URL
        assertEquals(
            "https://example.org/cal.ics",
            ICalendarCalDavCodec.normalizeIcsSubscriptionUrl("webcal://example.org/cal.ics")
        )
    }

    @Test
    fun calDavMultistatusXmlParsesCalendarsPrivilegesAndCalendarData() {
        val calendarListXml = """
            <?xml version="1.0" encoding="utf-8"?>
            <d:multistatus xmlns:d="DAV:" xmlns:cal="urn:ietf:params:xml:ns:caldav" xmlns:ic="http://apple.com/ns/ical/">
              <d:response>
                <d:href>/remote.php/dav/calendars/alice/personal/</d:href>
                <d:propstat>
                  <d:prop>
                    <d:displayname>Alice &amp; Co.</d:displayname>
                    <d:resourcetype><d:collection/><cal:calendar/></d:resourcetype>
                    <cal:supported-calendar-component-set>
                      <cal:comp name="VEVENT"/>
                    </cal:supported-calendar-component-set>
                    <d:current-user-privilege-set>
                      <d:privilege><d:read/></d:privilege>
                      <d:privilege><d:write/></d:privilege>
                    </d:current-user-privilege-set>
                    <ic:calendar-color>#DC2127FF</ic:calendar-color>
                  </d:prop>
                  <d:status>HTTP/1.1 200 OK</d:status>
                </d:propstat>
              </d:response>
              <d:response>
                <d:href>/remote.php/dav/calendars/alice/holidays/</d:href>
                <d:propstat>
                  <d:prop>
                    <d:displayname>Read-Only Holidays</d:displayname>
                    <d:resourcetype><d:collection/><cal:calendar/></d:resourcetype>
                    <d:current-user-privilege-set>
                      <d:privilege><d:read/></d:privilege>
                    </d:current-user-privilege-set>
                  </d:prop>
                  <d:status>HTTP/1.1 200 OK</d:status>
                </d:propstat>
              </d:response>
              <d:response>
                <d:href>/remote.php/dav/calendars/alice/inbox/</d:href>
                <d:propstat>
                  <d:prop>
                    <d:resourcetype><d:collection/><cal:schedule-inbox/></d:resourcetype>
                  </d:prop>
                  <d:status>HTTP/1.1 200 OK</d:status>
                </d:propstat>
              </d:response>
            </d:multistatus>
        """.trimIndent()

        val parsed = ICalendarCalDavCodec.parseMultistatusXml(calendarListXml)
        assertEquals(3, parsed.size)

        val personal = parsed[0]
        assertTrue(personal.isCalendar)
        assertFalse(personal.isScheduleBoxOrProxy)
        assertTrue(personal.supportsVEvent)
        assertTrue(personal.canWrite)
        assertEquals("Alice & Co.", personal.displayName)
        assertEquals("#DC2127FF", personal.calendarColorHex)
        assertEquals(
            "https://cloud.example.org/remote.php/dav/calendars/alice/personal/",
            ICalendarCalDavCodec.resolveHref("https://cloud.example.org/remote.php/dav/", personal.href)
        )

        val holidays = parsed[1]
        assertTrue(holidays.isCalendar)
        assertFalse(holidays.canWrite)

        val inbox = parsed[2]
        assertFalse(inbox.isCalendar)
        assertTrue(inbox.isScheduleBoxOrProxy)
    }
}
