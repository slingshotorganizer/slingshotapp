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
import kotlinx.coroutines.flow.MutableStateFlow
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

data class CalDavAccountInput(
    val displayName: String,
    val serverUrl: String,
    val username: String,
    val password: String
)

data class IcsSubscriptionInput(
    val displayName: String,
    val url: String
)

private val EmptyRemovableAccountsFlow: StateFlow<Set<String>> = MutableStateFlow(emptySet())
private val EmptyNullableStringFlow: StateFlow<String?> = MutableStateFlow(null)
private val EmptyFalseFlow: StateFlow<Boolean> = MutableStateFlow(false)

enum class AppPlatform {
    ANDROID,
    IOS,
    DESKTOP
}

/**
 * Platform-specific persistent storage for settings and menstrual tracker history.
 * On Android, reads/writes the exact legacy SharedPreferences keys and `menstrual_events` file.
 */
interface PlatformStorage {
    val supportsGooglePlayBackup: Boolean get() = false
    fun loadSettings(): SlingshotSettings
    fun saveSettings(settings: SlingshotSettings)
    fun loadMenstrualRecords(): List<MenstrualRecord>
    fun saveMenstrualRecords(records: List<MenstrualRecord>)
}

/**
 * Platform-specific calendar sync & event CRUD service.
 * - Android: Native `CalendarContract` provider (Google Calendar, DAVx⁵ CalDAV, ICSx⁵, etc.)
 * - iOS: Native `EventKit` (`EKEventStore`) (Google Calendar, iCloud, CalDAV, `.ics` subscriptions)
 * - Desktop: Local JSON store + two-way CalDAV sync + `.ics` URL subscriptions + `.ics` file import/export
 */
interface CalendarSyncService {
    val accounts: StateFlow<List<CalendarAccount>>
    val calendarsByAccount: StateFlow<Map<String, List<CalendarEntry>>>
    val events: StateFlow<List<CalendarEvent>>
    val isSyncing: StateFlow<Boolean>
    val messages: SharedFlow<String>

    val supportsExternalCalDavAndIcs: Boolean get() = false
    val removableAccounts: StateFlow<Set<String>> get() = EmptyRemovableAccountsFlow
    val systemCalendarPermissionActionLabel: StateFlow<String?> get() = EmptyNullableStringFlow
    val showDesktopGoogleReadOnlyNotice: StateFlow<Boolean> get() = EmptyFalseFlow

    fun initialize()
    fun requestSync()
    fun refreshAccountsAndCalendars()
    fun setAccountEnabled(accountName: String, enabled: Boolean)
    fun setCalendarSelected(accountName: String, calendarId: String, selected: Boolean)
    fun addEvent(event: CalendarEvent)
    fun editEvent(event: CalendarEvent)
    fun deleteEvent(event: CalendarEvent, deleteAllRecurring: Boolean)

    suspend fun connectCalDavAccount(input: CalDavAccountInput): Result<String> =
        Result.failure(UnsupportedOperationException("CalDAV accounts are managed by the system on this platform"))

    suspend fun addIcsSubscription(input: IcsSubscriptionInput): Result<String> =
        Result.failure(UnsupportedOperationException(".ics subscriptions are managed by the system on this platform"))

    fun removeAccount(accountName: String) = Unit

    fun promptImportIcs(targetAccountName: String = "", targetCalendarId: String = "") = Unit

    fun promptExportIcs(eventsToExport: List<CalendarEvent> = emptyList()) = Unit

    fun performSystemCalendarPermissionAction() = Unit
}

interface PlatformEnvironment {
    val appPlatform: AppPlatform get() = AppPlatform.DESKTOP
    val storage: PlatformStorage
    val calendarService: CalendarSyncService
    fun openExternalUrl(url: String)
}
