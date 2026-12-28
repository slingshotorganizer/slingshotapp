/*
 * Slingshot Organizer
 * Copyright (C) 2021-2026 Slingshot Collective
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.slingshot.planner.shared.platform

import com.slingshot.planner.shared.data.ColourPalette
import com.slingshot.planner.shared.model.CalendarAccount
import com.slingshot.planner.shared.model.CalendarEntry
import com.slingshot.planner.shared.model.CalendarEvent
import com.slingshot.planner.shared.model.CalendarTab
import com.slingshot.planner.shared.model.MenstrualRecord
import com.slingshot.planner.shared.model.SimpleDate
import com.slingshot.planner.shared.model.SimpleDateTime
import com.slingshot.planner.shared.model.SlingshotSettings
import com.slingshot.planner.shared.model.TopBarHeight
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.ObjCObjectVar
import kotlinx.cinterop.alloc
import kotlinx.cinterop.get
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.value
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import platform.CoreGraphics.CGColorGetComponents
import platform.CoreGraphics.CGColorGetNumberOfComponents
import platform.CoreGraphics.CGColorRef
import platform.EventKit.EKAlarm
import platform.EventKit.EKAuthorizationStatusAuthorized
import platform.EventKit.EKAuthorizationStatusNotDetermined
import platform.EventKit.EKCalendar
import platform.EventKit.EKEntityType
import platform.EventKit.EKEvent
import platform.EventKit.EKEventStore
import platform.EventKit.EKEventStoreChangedNotification
import platform.EventKit.EKRecurrenceFrequency
import platform.EventKit.EKRecurrenceRule
import platform.EventKit.EKSpan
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
import platform.Foundation.NSError
import platform.Foundation.NSNotificationCenter
import platform.Foundation.NSOperationQueue
import platform.Foundation.NSSelectorFromString
import platform.Foundation.NSTimeZone
import platform.Foundation.NSURL
import platform.Foundation.NSUUID
import platform.Foundation.NSUserDefaults
import platform.Foundation.dateWithTimeIntervalSince1970
import platform.Foundation.localTimeZone
import platform.Foundation.systemTimeZone
import platform.Foundation.timeIntervalSince1970
import platform.Foundation.timeZoneForSecondsFromGMT
import platform.UIKit.UIApplication
import platform.UIKit.UIApplicationDidBecomeActiveNotification
import platform.UIKit.UIApplicationOpenSettingsURLString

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
 * Native iOS `EventKit` ([EKEventStore]) calendar sync & CRUD service.
 *
 * - Automatically reads and writes all calendar accounts configured in iOS Settings
 *   (Google Calendar, iCloud, CalDAV / Nextcloud, Exchange, `.ics` subscriptions, On My iPhone).
 * - Preserves per-account enabled state and per-calendar selected state in `NSUserDefaults`.
 * - Observes [EKEventStoreChangedNotification] and [UIApplicationDidBecomeActiveNotification]
 *   for live updates without restarting the app.
 * - Queries multi-year windows in <= 3-year segments to avoid EventKit's 4-year predicate cap.
 * - Falls back gracefully to a local on-device store if Calendar permission is denied, surfacing
 *   a one-tap shortcut to grant access in iOS Settings.
 */
@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
class IosCalendarSyncService : CalendarSyncService {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val defaults = NSUserDefaults.standardUserDefaults
    private val json = Json { ignoreUnknownKeys = true }
    private val eventStore = EKEventStore()

    private val fallbackAccountName = "On My iPhone (Local)"
    private val fallbackCalendarId = "ios_local_primary"

    private var hasEventKitAccess: Boolean = false
    private var observersRegistered: Boolean = false
    private var fallbackMasterEvents: MutableList<CalendarEvent> = mutableListOf()

    private val _accounts = MutableStateFlow<List<CalendarAccount>>(emptyList())
    override val accounts: StateFlow<List<CalendarAccount>> = _accounts.asStateFlow()

    private val _calendarsByAccount = MutableStateFlow<Map<String, List<CalendarEntry>>>(emptyMap())
    override val calendarsByAccount: StateFlow<Map<String, List<CalendarEntry>>> =
        _calendarsByAccount.asStateFlow()

    private val _events = MutableStateFlow<List<CalendarEvent>>(emptyList())
    override val events: StateFlow<List<CalendarEvent>> = _events.asStateFlow()

    private val _isSyncing = MutableStateFlow(false)
    override val isSyncing: StateFlow<Boolean> = _isSyncing.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    override val messages: SharedFlow<String> = _messages.asSharedFlow()

    private val _systemCalendarPermissionActionLabel = MutableStateFlow<String?>(null)
    override val systemCalendarPermissionActionLabel: StateFlow<String?> =
        _systemCalendarPermissionActionLabel.asStateFlow()

    override fun initialize() {
        loadFallbackLocalStore()
        registerNotificationsIfNeeded()
        checkOrRequestCalendarAuthorization()
    }

    override fun requestSync() {
        if (hasEventKitAccess) {
            _isSyncing.value = true
            eventStore.refreshSourcesIfNecessary()
            reloadFromEventKit()
            _isSyncing.value = false
        } else {
            checkOrRequestCalendarAuthorization()
        }
    }

    override fun refreshAccountsAndCalendars() {
        requestSync()
    }

    override fun performSystemCalendarPermissionAction() {
        val url = NSURL.URLWithString(UIApplicationOpenSettingsURLString) ?: return
        UIApplication.sharedApplication.openURL(
            url,
            options = emptyMap<Any?, Any>(),
            completionHandler = null
        )
    }

    override fun setAccountEnabled(accountName: String, enabled: Boolean) {
        defaults.setBool(enabled, forKey = prefKeyForAccount(accountName))
        if (hasEventKitAccess) {
            reloadFromEventKit()
        } else {
            _accounts.value = _accounts.value.map {
                if (it.name == accountName) it.copy(enabled = enabled) else it
            }
            persistAndPublishFallback()
        }
    }

    override fun setCalendarSelected(accountName: String, calendarId: String, selected: Boolean) {
        defaults.setBool(selected, forKey = prefKeyForCalendar(calendarId))
        if (hasEventKitAccess) {
            reloadFromEventKit()
        } else {
            val map = _calendarsByAccount.value.toMutableMap()
            map[accountName] = map[accountName].orEmpty().map {
                if (it.id == calendarId) it.copy(selected = selected) else it
            }
            _calendarsByAccount.value = map
            persistAndPublishFallback()
        }
    }

    override fun addEvent(event: CalendarEvent) {
        if (!hasEventKitAccess) {
            addFallbackEvent(event)
            return
        }

        val targetCalendar = resolveWritableEkCalendar(event.calendarId)
        if (targetCalendar == null) {
            _messages.tryEmit("Event NOT added: selected calendar is read-only or unavailable")
            return
        }

        val ekEvent = EKEvent.eventWithEventStore(eventStore)
        ekEvent.calendar = targetCalendar
        applyFieldsToEkEvent(ekEvent, event, applyRecurrence = true)

        val errMsg = saveEkEvent(ekEvent, EKSpan.EKSpanThisEvent)
        if (errMsg != null) {
            _messages.tryEmit("Could not save event: $errMsg")
        }
        reloadFromEventKit()
    }

    override fun editEvent(event: CalendarEvent) {
        if (!hasEventKitAccess) {
            editFallbackEvent(event)
            return
        }

        val (baseId, occStartMs) = splitCompositeId(event.id, event.recurringEventId)
        val ekEvent = findEkEventInstance(baseId, occStartMs)
            ?: eventStore.eventWithIdentifier(baseId)

        if (ekEvent == null) {
            _messages.tryEmit("Event no longer exists in iOS Calendar")
            reloadFromEventKit()
            return
        }
        if (ekEvent.calendar?.allowsContentModifications != true) {
            _messages.tryEmit("Changes NOT saved: you are not allowed to edit this event")
            return
        }

        // Preserve existing recurrence rules if editing an already-recurring event (matching EditDialog behavior)
        val applyNewRecurrence = !ekEvent.hasRecurrenceRules
        applyFieldsToEkEvent(ekEvent, event, applyRecurrence = applyNewRecurrence)

        val span = if (ekEvent.hasRecurrenceRules) EKSpan.EKSpanFutureEvents else EKSpan.EKSpanThisEvent
        val errMsg = saveEkEvent(ekEvent, span)
        if (errMsg != null) {
            _messages.tryEmit("Could not update event: $errMsg")
        }
        reloadFromEventKit()
    }

    override fun deleteEvent(event: CalendarEvent, deleteAllRecurring: Boolean) {
        if (!hasEventKitAccess) {
            deleteFallbackEvent(event, deleteAllRecurring)
            return
        }

        val (baseId, occStartMs) = splitCompositeId(event.id, event.recurringEventId)
        val ekEvent = if (!deleteAllRecurring && occStartMs != null) {
            findEkEventInstance(baseId, occStartMs) ?: eventStore.eventWithIdentifier(baseId)
        } else {
            eventStore.eventWithIdentifier(baseId) ?: findEkEventInstance(baseId, occStartMs)
        }

        if (ekEvent == null) {
            reloadFromEventKit()
            return
        }
        if (ekEvent.calendar?.allowsContentModifications != true) {
            _messages.tryEmit("Event NOT deleted: you are not allowed to delete this event")
            return
        }

        val span = if (deleteAllRecurring && ekEvent.hasRecurrenceRules) {
            // If deleting entire series, remove from master start so past & future occurrences are removed
            val master = eventStore.eventWithIdentifier(baseId) ?: ekEvent
            val err = removeEkEvent(master, EKSpan.EKSpanFutureEvents)
            if (err != null) _messages.tryEmit("Could not delete series: $err")
            reloadFromEventKit()
            return
        } else {
            EKSpan.EKSpanThisEvent
        }

        val errMsg = removeEkEvent(ekEvent, span)
        if (errMsg != null) {
            _messages.tryEmit("Could not delete event: $errMsg")
        }
        reloadFromEventKit()
    }

    // -------------------------------------------------------------------------
    // EventKit Authorization, Observation & Querying
    // -------------------------------------------------------------------------

    private fun checkOrRequestCalendarAuthorization() {
        val status = EKEventStore.authorizationStatusForEntityType(EKEntityType.EKEntityTypeEvent)
        when (status) {
            EKAuthorizationStatusAuthorized -> {
                onEventKitAuthorized()
            }
            EKAuthorizationStatusNotDetermined -> {
                requestEventKitPermission()
            }
            else -> {
                hasEventKitAccess = false
                _systemCalendarPermissionActionLabel.value = "Grant Calendar Access in iOS Settings"
                publishFallback()
            }
        }
    }

    private fun requestEventKitPermission() {
        val fullAccessSelector = NSSelectorFromString("requestFullAccessToEventsWithCompletion:")
        if (eventStore.respondsToSelector(fullAccessSelector)) {
            eventStore.requestFullAccessToEventsWithCompletion { granted, _ ->
                scope.launch {
                    if (granted) {
                        onEventKitAuthorized()
                    } else {
                        hasEventKitAccess = false
                        _systemCalendarPermissionActionLabel.value = "Grant Calendar Access in iOS Settings"
                        publishFallback()
                    }
                }
            }
        } else {
            @Suppress("DEPRECATION")
            eventStore.requestAccessToEntityType(EKEntityType.EKEntityTypeEvent) { granted, _ ->
                scope.launch {
                    if (granted) {
                        onEventKitAuthorized()
                    } else {
                        hasEventKitAccess = false
                        _systemCalendarPermissionActionLabel.value = "Grant Calendar Access in iOS Settings"
                        publishFallback()
                    }
                }
            }
        }
    }

    private fun onEventKitAuthorized() {
        hasEventKitAccess = true
        _systemCalendarPermissionActionLabel.value = null
        migrateFallbackLocalEventsIfNeeded()
        reloadFromEventKit()
    }

    private fun registerNotificationsIfNeeded() {
        if (observersRegistered) return
        observersRegistered = true
        val center = NSNotificationCenter.defaultCenter
        center.addObserverForName(
            name = EKEventStoreChangedNotification,
            `object` = eventStore,
            queue = NSOperationQueue.mainQueue
        ) { _ ->
            if (hasEventKitAccess) {
                reloadFromEventKit()
            }
        }
        center.addObserverForName(
            name = UIApplicationDidBecomeActiveNotification,
            `object` = null,
            queue = NSOperationQueue.mainQueue
        ) { _ ->
            val status = EKEventStore.authorizationStatusForEntityType(EKEntityType.EKEntityTypeEvent)
            if (status == EKAuthorizationStatusAuthorized) {
                onEventKitAuthorized()
            } else if (hasEventKitAccess) {
                hasEventKitAccess = false
                _systemCalendarPermissionActionLabel.value = "Grant Calendar Access in iOS Settings"
                publishFallback()
            }
        }
    }

    private fun reloadFromEventKit() {
        @Suppress("UNCHECKED_CAST")
        val rawCalendars = (eventStore.calendarsForEntityType(EKEntityType.EKEntityTypeEvent) as? List<EKCalendar>)
            .orEmpty()
        val defaultCalId = eventStore.defaultCalendarForNewEvents?.calendarIdentifier

        val groupedBySource = LinkedHashMap<String, MutableList<EKCalendar>>()
        for (cal in rawCalendars) {
            val sourceTitle = cal.source?.title?.trim()?.takeIf { it.isNotEmpty() } ?: "iOS Calendars"
            groupedBySource.getOrPut(sourceTitle) { mutableListOf() }.add(cal)
        }

        val accountList = mutableListOf<CalendarAccount>()
        val calEntryMap = LinkedHashMap<String, List<CalendarEntry>>()
        val selectedEkCalendars = mutableListOf<EKCalendar>()
        val calColorById = HashMap<String, String>()
        val calAccountById = HashMap<String, String>()

        for ((accountName, ekCals) in groupedBySource) {
            val acctEnabled = readBoolDefaultTrue(prefKeyForAccount(accountName))
            accountList.add(CalendarAccount(name = accountName, enabled = acctEnabled))

            val entries = ekCals.mapIndexed { idx, ekCal ->
                val calId = ekCal.calendarIdentifier
                val calSelected = readBoolDefaultTrue(prefKeyForCalendar(calId))
                val isPrimary = (defaultCalId != null && calId == defaultCalId) ||
                    (defaultCalId == null && idx == 0)
                val colorId = cgColorToColorId(ekCal.CGColor)
                if (colorId != null) {
                    calColorById[calId] = colorId
                }
                calAccountById[calId] = accountName

                if (acctEnabled && calSelected) {
                    selectedEkCalendars.add(ekCal)
                }

                CalendarEntry(
                    id = calId,
                    accountName = accountName,
                    summary = ekCal.title.ifBlank { "Calendar" },
                    isPrimary = isPrimary,
                    canWrite = ekCal.allowsContentModifications,
                    selected = calSelected
                )
            }
            calEntryMap[accountName] = entries
        }

        _accounts.value = accountList
        _calendarsByAccount.value = calEntryMap

        if (selectedEkCalendars.isEmpty()) {
            _events.value = emptyList()
            return
        }

        // EventKit caps a single predicate query to 4 years; query two 3-year segments around today
        val today = PlatformTime.today()
        val seg1Start = PlatformTime.localDateTimeToEpochMs(SimpleDateTime(today.plusMonths(-36), 0, 0, 0))
        val seg1End = PlatformTime.localDateTimeToEpochMs(SimpleDateTime(today, 23, 59, 59))
        val seg2Start = seg1End + 1000L
        val seg2End = PlatformTime.localDateTimeToEpochMs(SimpleDateTime(today.plusMonths(36), 23, 59, 59))

        val collected = ArrayList<CalendarEvent>()
        val seenKeys = HashSet<String>()

        for ((startMs, endMs) in listOf(seg1Start to seg1End, seg2Start to seg2End)) {
            val nsStart = NSDate.dateWithTimeIntervalSince1970(startMs.toDouble() / 1000.0)
            val nsEnd = NSDate.dateWithTimeIntervalSince1970(endMs.toDouble() / 1000.0)
            val predicate = eventStore.predicateForEventsWithStartDate(
                startDate = nsStart,
                endDate = nsEnd,
                calendars = selectedEkCalendars
            )
            @Suppress("UNCHECKED_CAST")
            val matches = (eventStore.eventsMatchingPredicate(predicate) as? List<EKEvent>).orEmpty()
            for (ekEv in matches) {
                val mapped = mapEkEventToCalendarEvent(ekEv, calAccountById, calColorById) ?: continue
                val dedupKey = "${mapped.id}_${mapped.startEpochMs}"
                if (seenKeys.add(dedupKey)) {
                    collected.add(mapped)
                }
            }
        }

        collected.sortBy { it.startEpochMs }
        _events.value = collected
    }

    private fun mapEkEventToCalendarEvent(
        ekEv: EKEvent,
        calAccountById: Map<String, String>,
        calColorById: Map<String, String>
    ): CalendarEvent? {
        val nsStart = ekEv.startDate ?: return null
        val nsEnd = ekEv.endDate ?: nsStart
        val baseId = ekEv.eventIdentifier ?: ekEv.calendarItemIdentifier
        val calId = ekEv.calendar?.calendarIdentifier.orEmpty()
        val accountName = calAccountById[calId]
            ?: ekEv.calendar?.source?.title?.takeIf { it.isNotBlank() }
            ?: "iOS Calendars"

        val isAllDay = ekEv.allDay
        val rawStartMs = (nsStart.timeIntervalSince1970 * 1000.0).toLong()
        val rawEndMs = (nsEnd.timeIntervalSince1970 * 1000.0).toLong()

        val startMs: Long
        val endMs: Long
        if (isAllDay) {
            val startLocalDate = PlatformTime.epochMsToLocalDateTime(rawStartMs).date
            val endLocalDt = PlatformTime.epochMsToLocalDateTime(rawEndMs)
            val inclusiveEndDate = if (endLocalDt.date > startLocalDate &&
                endLocalDt.hour == 0 && endLocalDt.minute == 0 && endLocalDt.second == 0
            ) {
                endLocalDt.date.plusDays(-1)
            } else {
                endLocalDt.date.coerceAtLeast(startLocalDate)
            }
            startMs = PlatformTime.localDateTimeToEpochMs(SimpleDateTime(startLocalDate, 0, 0, 0))
            endMs = PlatformTime.localDateTimeToEpochMs(SimpleDateTime(inclusiveEndDate, 23, 59, 59)) + 999L
        } else {
            startMs = rawStartMs
            endMs = rawEndMs.coerceAtLeast(rawStartMs)
        }

        val isRecurring = ekEv.hasRecurrenceRules
        val recurrenceFreq = if (isRecurring) {
            @Suppress("UNCHECKED_CAST")
            val firstRule = (ekEv.recurrenceRules as? List<EKRecurrenceRule>)?.firstOrNull()
            when (firstRule?.frequency) {
                EKRecurrenceFrequency.EKRecurrenceFrequencyDaily -> "DAILY"
                EKRecurrenceFrequency.EKRecurrenceFrequencyWeekly -> "WEEKLY"
                EKRecurrenceFrequency.EKRecurrenceFrequencyMonthly -> "MONTHLY"
                EKRecurrenceFrequency.EKRecurrenceFrequencyYearly -> "YEARLY"
                else -> "WEEKLY"
            }
        } else {
            "NONE"
        }

        @Suppress("UNCHECKED_CAST")
        val firstAlarm = (ekEv.alarms as? List<EKAlarm>)?.firstOrNull()
        val reminderMinutes = if (firstAlarm != null) {
            val offsetSec = firstAlarm.relativeOffset
            val minsBefore = if (offsetSec <= 0.0) ((-offsetSec) / 60.0).toInt() else 0
            listOf(0, 10, 30, 60, 120, 1440).minByOrNull { kotlin.math.abs(it - minsBefore) } ?: 10
        } else {
            -1
        }

        val notes = ekEv.notes.orEmpty().trim()
        val location = ekEv.location.orEmpty().trim()
        val description = buildString {
            append(notes)
            if (location.isNotEmpty() && !notes.contains(location, ignoreCase = true)) {
                if (isNotEmpty()) append("\n")
                append("Location: ")
                append(location)
            }
        }

        val instanceId = if (isRecurring) "${baseId}_$startMs" else baseId

        return CalendarEvent(
            id = instanceId,
            recurringEventId = if (isRecurring) baseId else null,
            accountName = accountName,
            calendarId = calId,
            summary = ekEv.title.orEmpty(),
            displaySummary = ekEv.title.orEmpty(),
            description = description,
            startEpochMs = startMs,
            endEpochMs = endMs,
            isAllDay = isAllDay,
            colorId = calColorById[calId]?.takeIf { it != "0" },
            recurrenceFreq = recurrenceFreq,
            reminderMinutes = reminderMinutes,
            canModify = ekEv.calendar?.allowsContentModifications == true
        )
    }

    private fun applyFieldsToEkEvent(
        ekEvent: EKEvent,
        source: CalendarEvent,
        applyRecurrence: Boolean
    ) {
        ekEvent.title = source.summary
        ekEvent.notes = source.description.ifBlank { null }
        ekEvent.allDay = source.isAllDay

        if (source.isAllDay) {
            val startDate = PlatformTime.epochMsToLocalDateTime(source.startEpochMs).date
            val endDate = PlatformTime.epochMsToLocalDateTime(source.endEpochMs).date.coerceAtLeast(startDate)
            val startMs = PlatformTime.localDateTimeToEpochMs(SimpleDateTime(startDate, 0, 0, 0))
            val endMs = PlatformTime.localDateTimeToEpochMs(SimpleDateTime(endDate, 23, 59, 59))
            ekEvent.startDate = NSDate.dateWithTimeIntervalSince1970(startMs.toDouble() / 1000.0)
            ekEvent.endDate = NSDate.dateWithTimeIntervalSince1970(endMs.toDouble() / 1000.0)
        } else {
            val startMs = source.startEpochMs
            val endMs = source.endEpochMs.coerceAtLeast(startMs)
            ekEvent.startDate = NSDate.dateWithTimeIntervalSince1970(startMs.toDouble() / 1000.0)
            ekEvent.endDate = NSDate.dateWithTimeIntervalSince1970(endMs.toDouble() / 1000.0)
        }

        // Alarms
        @Suppress("UNCHECKED_CAST")
        val existingAlarms = (ekEvent.alarms as? List<EKAlarm>).orEmpty()
        for (al in existingAlarms) {
            ekEvent.removeAlarm(al)
        }
        if (source.reminderMinutes >= 0) {
            ekEvent.addAlarm(EKAlarm.alarmWithRelativeOffset(-source.reminderMinutes.toDouble() * 60.0))
        }

        // Recurrence rule
        if (applyRecurrence) {
            @Suppress("UNCHECKED_CAST")
            val existingRules = (ekEvent.recurrenceRules as? List<EKRecurrenceRule>).orEmpty()
            for (r in existingRules) {
                ekEvent.removeRecurrenceRule(r)
            }
            val ekFreq = when (source.recurrenceFreq.uppercase()) {
                "DAILY" -> EKRecurrenceFrequency.EKRecurrenceFrequencyDaily
                "WEEKLY" -> EKRecurrenceFrequency.EKRecurrenceFrequencyWeekly
                "MONTHLY" -> EKRecurrenceFrequency.EKRecurrenceFrequencyMonthly
                "YEARLY" -> EKRecurrenceFrequency.EKRecurrenceFrequencyYearly
                else -> null
            }
            if (ekFreq != null) {
                val rule = EKRecurrenceRule(
                    recurrenceWithFrequency = ekFreq,
                    interval = 1,
                    end = null
                )
                ekEvent.addRecurrenceRule(rule)
            }
        }
    }

    private fun resolveWritableEkCalendar(requestedCalendarId: String): EKCalendar? {
        if (requestedCalendarId.isNotBlank()) {
            val exact = eventStore.calendarWithIdentifier(requestedCalendarId)
            if (exact != null && exact.allowsContentModifications) return exact
        }
        val def = eventStore.defaultCalendarForNewEvents
        if (def != null && def.allowsContentModifications) return def
        @Suppress("UNCHECKED_CAST")
        val all = (eventStore.calendarsForEntityType(EKEntityType.EKEntityTypeEvent) as? List<EKCalendar>).orEmpty()
        return all.firstOrNull { it.allowsContentModifications }
    }

    private fun findEkEventInstance(baseId: String, occStartMs: Long?): EKEvent? {
        if (occStartMs == null) return eventStore.eventWithIdentifier(baseId)
        val windowStart = NSDate.dateWithTimeIntervalSince1970((occStartMs - 86_400_000L).toDouble() / 1000.0)
        val windowEnd = NSDate.dateWithTimeIntervalSince1970((occStartMs + 86_400_000L).toDouble() / 1000.0)
        val predicate = eventStore.predicateForEventsWithStartDate(
            startDate = windowStart,
            endDate = windowEnd,
            calendars = null
        )
        @Suppress("UNCHECKED_CAST")
        val candidates = (eventStore.eventsMatchingPredicate(predicate) as? List<EKEvent>).orEmpty()
        return candidates.firstOrNull { ev ->
            val idMatch = ev.eventIdentifier == baseId || ev.calendarItemIdentifier == baseId
            val evStartMs = ((ev.startDate?.timeIntervalSince1970 ?: 0.0) * 1000.0).toLong()
            idMatch && kotlin.math.abs(evStartMs - occStartMs) < 60_000L
        }
    }

    private fun saveEkEvent(ekEvent: EKEvent, span: EKSpan): String? = memScoped {
        val errPtr = alloc<ObjCObjectVar<NSError?>>()
        val ok = eventStore.saveEvent(ekEvent, span = span, commit = true, error = errPtr.ptr)
        if (ok) null else (errPtr.value?.localizedDescription ?: "EventKit save failed")
    }

    private fun removeEkEvent(ekEvent: EKEvent, span: EKSpan): String? = memScoped {
        val errPtr = alloc<ObjCObjectVar<NSError?>>()
        val ok = eventStore.removeEvent(ekEvent, span = span, commit = true, error = errPtr.ptr)
        if (ok) null else (errPtr.value?.localizedDescription ?: "EventKit delete failed")
    }

    private fun splitCompositeId(eventId: String, recurringId: String?): Pair<String, Long?> {
        if (!recurringId.isNullOrBlank() && eventId.startsWith("${recurringId}_")) {
            val suffix = eventId.removePrefix("${recurringId}_").toLongOrNull()
            return recurringId to suffix
        }
        return eventId to null
    }

    private fun cgColorToColorId(cgColor: CGColorRef?): String? {
        if (cgColor == null) return null
        val count = CGColorGetNumberOfComponents(cgColor).toInt()
        val comps = CGColorGetComponents(cgColor) ?: return null
        val r: Int
        val g: Int
        val b: Int
        if (count >= 3) {
            r = (comps[0] * 255.0).toInt().coerceIn(0, 255)
            g = (comps[1] * 255.0).toInt().coerceIn(0, 255)
            b = (comps[2] * 255.0).toInt().coerceIn(0, 255)
        } else if (count >= 1) {
            val grey = (comps[0] * 255.0).toInt().coerceIn(0, 255)
            r = grey
            g = grey
            b = grey
        } else {
            return null
        }
        val argb = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
        return ColourPalette.nearestEventColorId(argb)
    }

    private fun prefKeyForAccount(accountName: String): String =
        "slingshot_ios_acct_$accountName"

    private fun prefKeyForCalendar(calendarId: String): String =
        "slingshot_ios_cal_$calendarId"

    private fun readBoolDefaultTrue(key: String): Boolean =
        if (defaults.objectForKey(key) != null) defaults.boolForKey(key) else true

    private fun migrateFallbackLocalEventsIfNeeded() {
        if (fallbackMasterEvents.isEmpty()) return
        if (defaults.boolForKey("slingshot_ios_local_migrated_to_eventkit")) return
        val targetCal = resolveWritableEkCalendar("") ?: return
        var allSaved = true
        for (ev in fallbackMasterEvents) {
            val ekEv = EKEvent.eventWithEventStore(eventStore)
            ekEv.calendar = targetCal
            applyFieldsToEkEvent(ekEv, ev, applyRecurrence = true)
            if (saveEkEvent(ekEv, EKSpan.EKSpanThisEvent) != null) {
                allSaved = false
            }
        }
        if (allSaved) {
            defaults.setBool(true, forKey = "slingshot_ios_local_migrated_to_eventkit")
        }
    }

    // -------------------------------------------------------------------------
    // Local On-Device Fallback (used only when EventKit access is not granted)
    // -------------------------------------------------------------------------

    private fun loadFallbackLocalStore() {
        val raw = defaults.stringForKey("slingshot_ios_local_calendar")
        var acctEnabled = true
        var primarySelected = true
        if (raw != null) {
            try {
                val dto = json.decodeFromString<IosLocalCalendarStore>(raw)
                acctEnabled = dto.accountEnabled
                primarySelected = dto.primarySelected
                fallbackMasterEvents = dto.events.toMutableList()
            } catch (_: Exception) {
            }
        }
        _accounts.value = listOf(CalendarAccount(fallbackAccountName, enabled = acctEnabled))
        _calendarsByAccount.value = mapOf(
            fallbackAccountName to listOf(
                CalendarEntry(
                    id = fallbackCalendarId,
                    accountName = fallbackAccountName,
                    summary = "Primary calendar",
                    isPrimary = true,
                    canWrite = true,
                    selected = primarySelected
                )
            )
        )
    }

    private fun addFallbackEvent(event: CalendarEvent) {
        val newId = NSUUID().UUIDString
        fallbackMasterEvents.add(
            event.copy(
                id = newId,
                recurringEventId = if (event.recurrenceFreq != "NONE") newId else null,
                accountName = fallbackAccountName,
                calendarId = fallbackCalendarId,
                canModify = true
            )
        )
        persistAndPublishFallback()
    }

    private fun editFallbackEvent(event: CalendarEvent) {
        val idx = fallbackMasterEvents.indexOfFirst { it.id == event.id || it.id == event.recurringEventId }
        if (idx >= 0) {
            fallbackMasterEvents[idx] = event.copy(id = fallbackMasterEvents[idx].id)
            persistAndPublishFallback()
        }
    }

    private fun deleteFallbackEvent(event: CalendarEvent, deleteAllRecurring: Boolean) {
        if (deleteAllRecurring && !event.recurringEventId.isNullOrBlank()) {
            fallbackMasterEvents.removeAll { it.id == event.recurringEventId || it.recurringEventId == event.recurringEventId }
        } else {
            fallbackMasterEvents.removeAll { it.id == event.id }
        }
        persistAndPublishFallback()
    }

    private fun persistAndPublishFallback() {
        try {
            val dto = IosLocalCalendarStore(
                accountEnabled = _accounts.value.firstOrNull()?.enabled ?: true,
                primarySelected = _calendarsByAccount.value[fallbackAccountName]?.firstOrNull()?.selected ?: true,
                events = fallbackMasterEvents
            )
            defaults.setObject(json.encodeToString(dto), forKey = "slingshot_ios_local_calendar")
        } catch (_: Exception) {
        }
        publishFallback()
    }

    private fun publishFallback() {
        val enabled = _accounts.value.firstOrNull()?.enabled ?: true
        val selected = _calendarsByAccount.value[fallbackAccountName]?.firstOrNull()?.selected ?: true
        _events.value = if (enabled && selected) fallbackMasterEvents.sortedBy { it.startEpochMs } else emptyList()
    }
}

class IosPlatformEnvironment : PlatformEnvironment {
    override val appPlatform: AppPlatform = AppPlatform.IOS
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
