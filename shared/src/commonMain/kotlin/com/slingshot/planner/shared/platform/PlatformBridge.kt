/*
 * Slingshot Organizer
 * Copyright (C) 2021-2026 Slingshot Collective
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.slingshot.planner.shared.platform

import com.slingshot.planner.shared.model.CalendarAccount
import com.slingshot.planner.shared.model.CalendarEntry
import com.slingshot.planner.shared.model.CalendarEvent
import com.slingshot.planner.shared.model.MenstrualRecord
import com.slingshot.planner.shared.model.SimpleDate
import com.slingshot.planner.shared.model.SimpleDateTime
import com.slingshot.planner.shared.model.SlingshotSettings
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Platform-specific date/time conversions using the device's local timezone.
 */
expect object PlatformTime {
    fun nowEpochMs(): Long
    fun today(): SimpleDate
    fun nowDateTime(): SimpleDateTime
    fun epochMsToLocalDateTime(epochMs: Long): SimpleDateTime
    fun localDateTimeToEpochMs(dateTime: SimpleDateTime): Long
    fun gmtToLocalDateTime(
        year: Int,
        month: Int,
        day: Int,
        hour: Int,
        minute: Int,
        second: Int = 0
    ): Pair<Long, SimpleDateTime>
    fun timezoneId(): String
    fun timezoneShortName(epochMs: Long): String
}

/**
 * Platform-specific persistent storage for settings and menstrual tracker history.
 * On Android, reads/writes the exact legacy SharedPreferences keys and `menstrual_events` file.
 */
interface PlatformStorage {
    fun loadSettings(): SlingshotSettings
    fun saveSettings(settings: SlingshotSettings)
    fun loadMenstrualRecords(): List<MenstrualRecord>
    fun saveMenstrualRecords(records: List<MenstrualRecord>)
}

/**
 * Platform-specific calendar sync & event CRUD service.
 * - Android: Direct Google Calendar REST API v3 OAuth sync + offline queue + disk cache
 * - Desktop: Local persistent JSON calendar store
 * - iOS: Local persistent JSON calendar store (ready for EventKit integration)
 */
interface CalendarSyncService {
    val accounts: StateFlow<List<CalendarAccount>>
    val calendarsByAccount: StateFlow<Map<String, List<CalendarEntry>>>
    val events: StateFlow<List<CalendarEvent>>
    val isSyncing: StateFlow<Boolean>
    val messages: SharedFlow<String>

    fun initialize()
    fun requestSync()
    fun refreshAccountsAndCalendars()
    fun setAccountEnabled(accountName: String, enabled: Boolean)
    fun setCalendarSelected(accountName: String, calendarId: String, selected: Boolean)
    fun addEvent(event: CalendarEvent)
    fun editEvent(event: CalendarEvent)
    fun deleteEvent(event: CalendarEvent, deleteAllRecurring: Boolean)
}

interface PlatformEnvironment {
    val storage: PlatformStorage
    val calendarService: CalendarSyncService
    fun openExternalUrl(url: String)
}
