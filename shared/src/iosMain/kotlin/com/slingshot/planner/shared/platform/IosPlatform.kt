/*
 * Slingshot Organizer
 * Copyright (C) 2021-2026 Slingshot Collective
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.slingshot.planner.shared.platform

import com.slingshot.planner.shared.model.CalendarAccount
import com.slingshot.planner.shared.model.CalendarEntry
import com.slingshot.planner.shared.model.CalendarEvent
import com.slingshot.planner.shared.model.CalendarTab
import com.slingshot.planner.shared.model.MenstrualRecord
import com.slingshot.planner.shared.model.SimpleDate
import com.slingshot.planner.shared.model.SimpleDateTime
import com.slingshot.planner.shared.model.SlingshotSettings
import com.slingshot.planner.shared.model.TopBarHeight
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import platform.Foundation.NSCalendar
import platform.Foundation.NSCalendarIdentifierGregorian
import platform.Foundation.NSCalendarUnitDay
import platform.Foundation.NSCalendarUnitHour
import platform.Foundation.NSCalendarUnitMinute
import platform.Foundation.NSCalendarUnitMonth
import platform.Foundation.NSCalendarUnitSecond
import platform.Foundation.NSCalendarUnitYear
import platform.Foundation.NSDate
import platform.Foundation.NSDateComponents
import platform.Foundation.NSTimeZone
import platform.Foundation.NSURL
import platform.Foundation.NSUUID
import platform.Foundation.NSUserDefaults
import platform.Foundation.abbreviationForDate
import platform.Foundation.dateWithTimeIntervalSince1970
import platform.Foundation.localTimeZone
import platform.Foundation.systemTimeZone
import platform.Foundation.timeIntervalSince1970
import platform.Foundation.timeZoneForSecondsFromGMT
import platform.UIKit.UIApplication

actual object PlatformTime {

    private val calendarUnits =
        NSCalendarUnitYear or NSCalendarUnitMonth or NSCalendarUnitDay or
            NSCalendarUnitHour or NSCalendarUnitMinute or NSCalendarUnitSecond

    private fun localCalendar(): NSCalendar {
        val cal = NSCalendar(NSCalendarIdentifierGregorian)
        cal.timeZone = NSTimeZone.localTimeZone
        return cal
    }

    private fun gmtCalendar(): NSCalendar {
        val cal = NSCalendar(NSCalendarIdentifierGregorian)
        cal.timeZone = NSTimeZone.timeZoneForSecondsFromGMT(0)
        return cal
    }

    actual fun nowEpochMs(): Long =
        (NSDate().timeIntervalSince1970 * 1000.0).toLong()

    actual fun today(): SimpleDate = nowDateTime().date

    actual fun nowDateTime(): SimpleDateTime = epochMsToLocalDateTime(nowEpochMs())

    actual fun epochMsToLocalDateTime(epochMs: Long): SimpleDateTime {
        val date = NSDate.dateWithTimeIntervalSince1970(epochMs.toDouble() / 1000.0)
        val comps = localCalendar().components(calendarUnits, fromDate = date)
        return SimpleDateTime(
            date = SimpleDate(
                year = comps.year.toInt(),
                month = comps.month.toInt(),
                day = comps.day.toInt()
            ),
            hour = comps.hour.toInt(),
            minute = comps.minute.toInt(),
            second = comps.second.toInt()
        )
    }

    actual fun localDateTimeToEpochMs(dateTime: SimpleDateTime): Long {
        val comps = NSDateComponents().apply {
            year = dateTime.date.year.toLong()
            month = dateTime.date.month.toLong()
            day = dateTime.date.day.toLong()
            hour = dateTime.hour.coerceIn(0, 23).toLong()
            minute = dateTime.minute.coerceIn(0, 59).toLong()
            second = dateTime.second.coerceIn(0, 59).toLong()
        }
        val nsDate = localCalendar().dateFromComponents(comps) ?: NSDate()
        return (nsDate.timeIntervalSince1970 * 1000.0).toLong()
    }

    actual fun gmtToLocalDateTime(
        year: Int,
        month: Int,
        day: Int,
        hour: Int,
        minute: Int,
        second: Int
    ): Pair<Long, SimpleDateTime> {
        val comps = NSDateComponents().apply {
            this.year = year.toLong()
            this.month = month.toLong()
            this.day = day.toLong()
            this.hour = hour.toLong()
            this.minute = minute.toLong()
            this.second = second.toLong()
        }
        val nsDate = gmtCalendar().dateFromComponents(comps) ?: NSDate()
        val epochMs = (nsDate.timeIntervalSince1970 * 1000.0).toLong()
        return epochMs to epochMsToLocalDateTime(epochMs)
    }

    actual fun timezoneId(): String = NSTimeZone.systemTimeZone.name

    actual fun timezoneShortName(epochMs: Long): String {
        val date = NSDate.dateWithTimeIntervalSince1970(epochMs.toDouble() / 1000.0)
        return NSTimeZone.localTimeZone.abbreviationForDate(date) ?: ""
    }
}

class IosPlatformStorage : PlatformStorage {
    private val defaults = NSUserDefaults.standardUserDefaults
    private val json = Json { ignoreUnknownKeys = true }

    override fun loadSettings(): SlingshotSettings {
        val hasSaved = defaults.objectForKey("slingshot_has_settings") != null
        if (!hasSaved) return SlingshotSettings()
        val dedup = if (defaults.objectForKey("settings_key_deduplicate_events") != null) {
            defaults.boolForKey("settings_key_deduplicate_events")
        } else {
            true
        }
        val cloudBackup = if (defaults.objectForKey("settings_key_cloud_backup_enabled") != null) {
            defaults.boolForKey("settings_key_cloud_backup_enabled")
        } else {
            true
        }
        return SlingshotSettings(
            defaultTab = CalendarTab.fromPrefValue(defaults.stringForKey("settings_key_default_tab")),
            topBarHeight = TopBarHeight.fromPrefValue(defaults.stringForKey("settings_key_top_bar_height")),
            is24HourTime = defaults.stringForKey("settings_key_24_hour_time") == "24",
            deduplicateEvents = dedup,
            numHistoricalEvents = defaults.integerForKey("settings_key_num_historical").toInt().coerceIn(0, 10),
            mainColour = defaults.integerForKey("settings_key_colour").toInt(),
            historicalColour = defaults.integerForKey("settings_key_historical_colour").toInt(),
            backgroundColour = defaults.integerForKey("settings_key_background_colour").toInt(),
            menstrualEnabled = defaults.boolForKey("settings_key_menstrual_enabled"),
            menstrualIcon = defaults.stringForKey("settings_key_menstrual_blood_image") ?: "blood_drop",
            predictOvulation = defaults.boolForKey("settings_key_menstrual_ovulation"),
            predictFertility = defaults.boolForKey("settings_key_menstrual_fertility"),
            ignoreIrregularFlows = defaults.boolForKey("settings_key_menstrual_irregular"),
            cloudBackupEnabled = cloudBackup
        )
    }

    override fun saveSettings(settings: SlingshotSettings) {
        defaults.setBool(true, forKey = "slingshot_has_settings")
        defaults.setObject(settings.defaultTab.prefValue, forKey = "settings_key_default_tab")
        defaults.setObject(settings.topBarHeight.prefValue, forKey = "settings_key_top_bar_height")
        defaults.setObject(if (settings.is24HourTime) "24" else "12", forKey = "settings_key_24_hour_time")
        defaults.setBool(settings.deduplicateEvents, forKey = "settings_key_deduplicate_events")
        defaults.setInteger(settings.numHistoricalEvents.toLong(), forKey = "settings_key_num_historical")
        defaults.setInteger(settings.mainColour.toLong(), forKey = "settings_key_colour")
        defaults.setInteger(settings.historicalColour.toLong(), forKey = "settings_key_historical_colour")
        defaults.setInteger(settings.backgroundColour.toLong(), forKey = "settings_key_background_colour")
        defaults.setBool(settings.menstrualEnabled, forKey = "settings_key_menstrual_enabled")
        defaults.setObject(settings.menstrualIcon, forKey = "settings_key_menstrual_blood_image")
        defaults.setBool(settings.predictOvulation, forKey = "settings_key_menstrual_ovulation")
        defaults.setBool(settings.predictFertility, forKey = "settings_key_menstrual_fertility")
        defaults.setBool(settings.ignoreIrregularFlows, forKey = "settings_key_menstrual_irregular")
        defaults.setBool(settings.cloudBackupEnabled, forKey = "settings_key_cloud_backup_enabled")
    }

    override fun loadMenstrualRecords(): List<MenstrualRecord> {
        val raw = defaults.stringForKey("slingshot_menstrual_events") ?: return emptyList()
        return try {
            json.decodeFromString<List<MenstrualRecord>>(raw)
        } catch (_: Exception) {
            emptyList()
        }
    }

    override fun saveMenstrualRecords(records: List<MenstrualRecord>) {
        try {
            defaults.setObject(json.encodeToString(records), forKey = "slingshot_menstrual_events")
        } catch (_: Exception) {
        }
    }
}

@Serializable
private data class IosLocalCalendarStore(
    val accountEnabled: Boolean = true,
    val primarySelected: Boolean = true,
    val events: List<CalendarEvent> = emptyList()
)

/**
 * Local persistent iOS calendar service; structured for seamless drop-in EventKit integration later.
 */
class IosCalendarSyncService : CalendarSyncService {
    private val defaults = NSUserDefaults.standardUserDefaults
    private val json = Json { ignoreUnknownKeys = true }

    private val accountName = "On My iPhone"
    private val calendarId = "ios_local_primary"

    private val _accounts = MutableStateFlow(listOf(CalendarAccount(accountName, enabled = true)))
    override val accounts: StateFlow<List<CalendarAccount>> = _accounts.asStateFlow()

    private val _calendarsByAccount = MutableStateFlow(
        mapOf(
            accountName to listOf(
                CalendarEntry(
                    id = calendarId,
                    accountName = accountName,
                    summary = "Primary calendar",
                    isPrimary = true,
                    canWrite = true,
                    selected = true
                )
            )
        )
    )
    override val calendarsByAccount: StateFlow<Map<String, List<CalendarEntry>>> =
        _calendarsByAccount.asStateFlow()

    private var masterEvents: MutableList<CalendarEvent> = mutableListOf()

    private val _events = MutableStateFlow<List<CalendarEvent>>(emptyList())
    override val events: StateFlow<List<CalendarEvent>> = _events.asStateFlow()

    private val _isSyncing = MutableStateFlow(false)
    override val isSyncing: StateFlow<Boolean> = _isSyncing.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    override val messages: SharedFlow<String> = _messages.asSharedFlow()

    override fun initialize() {
        val raw = defaults.stringForKey("slingshot_ios_local_calendar")
        if (raw != null) {
            try {
                val dto = json.decodeFromString<IosLocalCalendarStore>(raw)
                _accounts.value = listOf(CalendarAccount(accountName, enabled = dto.accountEnabled))
                _calendarsByAccount.value = mapOf(
                    accountName to listOf(
                        CalendarEntry(
                            id = calendarId,
                            accountName = accountName,
                            summary = "Primary calendar",
                            isPrimary = true,
                            canWrite = true,
                            selected = dto.primarySelected
                        )
                    )
                )
                masterEvents = dto.events.toMutableList()
            } catch (_: Exception) {
            }
        }
        publish()
    }

    override fun requestSync() = publish()
    override fun refreshAccountsAndCalendars() = publish()

    override fun setAccountEnabled(accountName: String, enabled: Boolean) {
        _accounts.value = _accounts.value.map {
            if (it.name == accountName) it.copy(enabled = enabled) else it
        }
        persistAndPublish()
    }

    override fun setCalendarSelected(accountName: String, calendarId: String, selected: Boolean) {
        val map = _calendarsByAccount.value.toMutableMap()
        map[accountName] = map[accountName].orEmpty().map {
            if (it.id == calendarId) it.copy(selected = selected) else it
        }
        _calendarsByAccount.value = map
        persistAndPublish()
    }

    override fun addEvent(event: CalendarEvent) {
        val newId = NSUUID().UUIDString
        masterEvents.add(
            event.copy(
                id = newId,
                recurringEventId = if (event.recurrenceFreq != "NONE") newId else null,
                accountName = event.accountName.ifBlank { accountName },
                calendarId = event.calendarId.ifBlank { calendarId },
                canModify = true
            )
        )
        persistAndPublish()
    }

    override fun editEvent(event: CalendarEvent) {
        val idx = masterEvents.indexOfFirst { it.id == event.id || it.id == event.recurringEventId }
        if (idx >= 0) {
            masterEvents[idx] = event.copy(id = masterEvents[idx].id)
            persistAndPublish()
        }
    }

    override fun deleteEvent(event: CalendarEvent, deleteAllRecurring: Boolean) {
        if (deleteAllRecurring && !event.recurringEventId.isNullOrBlank()) {
            masterEvents.removeAll { it.id == event.recurringEventId || it.recurringEventId == event.recurringEventId }
        } else {
            masterEvents.removeAll { it.id == event.id }
        }
        persistAndPublish()
    }

    private fun persistAndPublish() {
        try {
            val dto = IosLocalCalendarStore(
                accountEnabled = _accounts.value.firstOrNull()?.enabled ?: true,
                primarySelected = _calendarsByAccount.value[accountName]?.firstOrNull()?.selected ?: true,
                events = masterEvents
            )
            defaults.setObject(json.encodeToString(dto), forKey = "slingshot_ios_local_calendar")
        } catch (_: Exception) {
        }
        publish()
    }

    private fun publish() {
        val enabled = _accounts.value.firstOrNull()?.enabled ?: true
        val selected = _calendarsByAccount.value[accountName]?.firstOrNull()?.selected ?: true
        _events.value = if (enabled && selected) masterEvents.sortedBy { it.startEpochMs } else emptyList()
    }
}

class IosPlatformEnvironment : PlatformEnvironment {
    override val storage: PlatformStorage = IosPlatformStorage()
    override val calendarService: CalendarSyncService = IosCalendarSyncService()

    override fun openExternalUrl(url: String) {
        val nsUrl = NSURL.URLWithString(url) ?: return
        UIApplication.sharedApplication.openURL(
            nsUrl,
            options = emptyMap<Any?, Any>(),
            completionHandler = null
        )
    }
}
