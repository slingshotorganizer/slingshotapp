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
import java.awt.Desktop
import java.io.File
import java.net.URI
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.time.format.TextStyle
import java.util.Locale
import java.util.UUID

actual object PlatformTime {
    actual fun nowEpochMs(): Long = System.currentTimeMillis()

    actual fun today(): SimpleDate = nowDateTime().date

    actual fun nowDateTime(): SimpleDateTime = epochMsToLocalDateTime(nowEpochMs())

    actual fun epochMsToLocalDateTime(epochMs: Long): SimpleDateTime {
        val zdt = Instant.ofEpochMilli(epochMs).atZone(ZoneId.systemDefault())
        return SimpleDateTime(
            date = SimpleDate(zdt.year, zdt.monthValue, zdt.dayOfMonth),
            hour = zdt.hour,
            minute = zdt.minute,
            second = zdt.second
        )
    }

    actual fun localDateTimeToEpochMs(dateTime: SimpleDateTime): Long {
        val ldt = LocalDateTime.of(
            dateTime.date.year,
            dateTime.date.month,
            dateTime.date.day,
            dateTime.hour.coerceIn(0, 23),
            dateTime.minute.coerceIn(0, 59),
            dateTime.second.coerceIn(0, 59)
        )
        return ldt.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    }

    actual fun gmtToLocalDateTime(
        year: Int,
        month: Int,
        day: Int,
        hour: Int,
        minute: Int,
        second: Int
    ): Pair<Long, SimpleDateTime> {
        val gmt = ZonedDateTime.of(year, month, day, hour, minute, second, 0, ZoneOffset.UTC)
        val epochMs = gmt.toInstant().toEpochMilli()
        return epochMs to epochMsToLocalDateTime(epochMs)
    }

    actual fun timezoneId(): String = ZoneId.systemDefault().id

    actual fun timezoneShortName(epochMs: Long): String {
        val zone = ZoneId.systemDefault()
        val zdt = Instant.ofEpochMilli(epochMs).atZone(zone)
        return zone.getDisplayName(TextStyle.SHORT, Locale.US).ifBlank { zdt.offset.id }
    }
}

@Serializable
private data class PersistedSettingsDto(
    val defaultTab: String = "Week",
    val topBarHeight: String = "Normal",
    val is24HourTime: Boolean = false,
    val deduplicateEvents: Boolean = true,
    val numHistoricalEvents: Int = 2,
    val mainColour: Int = SlingshotSettings.DEFAULT_MAIN_COLOUR,
    val historicalColour: Int = SlingshotSettings.DEFAULT_HISTORICAL_COLOUR,
    val backgroundColour: Int = SlingshotSettings.DEFAULT_BACKGROUND_COLOUR,
    val menstrualEnabled: Boolean = false,
    val menstrualIcon: String = "blood_drop",
    val predictOvulation: Boolean = true,
    val predictFertility: Boolean = true,
    val ignoreIrregularFlows: Boolean = true,
    val cloudBackupEnabled: Boolean = true
)

class JvmPlatformStorage(
    private val configDir: File = File(System.getProperty("user.home"), ".config/slingshot-organizer")
) : PlatformStorage {

    private val json = Json { ignoreUnknownKeys = true; prettyPrint = true }
    private val settingsFile get() = File(configDir, "settings.json")
    private val menstrualFile get() = File(configDir, "menstrual_events.json")

    override fun loadSettings(): SlingshotSettings {
        return try {
            if (!settingsFile.exists()) return SlingshotSettings()
            val dto = json.decodeFromString<PersistedSettingsDto>(settingsFile.readText())
            SlingshotSettings(
                defaultTab = CalendarTab.fromPrefValue(dto.defaultTab),
                topBarHeight = TopBarHeight.fromPrefValue(dto.topBarHeight),
                is24HourTime = dto.is24HourTime,
                deduplicateEvents = dto.deduplicateEvents,
                numHistoricalEvents = dto.numHistoricalEvents.coerceIn(0, 10),
                mainColour = dto.mainColour,
                historicalColour = dto.historicalColour,
                backgroundColour = dto.backgroundColour,
                menstrualEnabled = dto.menstrualEnabled,
                menstrualIcon = dto.menstrualIcon,
                predictOvulation = dto.predictOvulation,
                predictFertility = dto.predictFertility,
                ignoreIrregularFlows = dto.ignoreIrregularFlows,
                cloudBackupEnabled = dto.cloudBackupEnabled
            )
        } catch (_: Exception) {
            SlingshotSettings()
        }
    }

    override fun saveSettings(settings: SlingshotSettings) {
        try {
            configDir.mkdirs()
            val dto = PersistedSettingsDto(
                defaultTab = settings.defaultTab.prefValue,
                topBarHeight = settings.topBarHeight.prefValue,
                is24HourTime = settings.is24HourTime,
                deduplicateEvents = settings.deduplicateEvents,
                numHistoricalEvents = settings.numHistoricalEvents,
                mainColour = settings.mainColour,
                historicalColour = settings.historicalColour,
                backgroundColour = settings.backgroundColour,
                menstrualEnabled = settings.menstrualEnabled,
                menstrualIcon = settings.menstrualIcon,
                predictOvulation = settings.predictOvulation,
                predictFertility = settings.predictFertility,
                ignoreIrregularFlows = settings.ignoreIrregularFlows,
                cloudBackupEnabled = settings.cloudBackupEnabled
            )
            settingsFile.writeText(json.encodeToString(dto))
        } catch (_: Exception) {
        }
    }

    override fun loadMenstrualRecords(): List<MenstrualRecord> {
        return try {
            if (!menstrualFile.exists()) return emptyList()
            json.decodeFromString<List<MenstrualRecord>>(menstrualFile.readText())
        } catch (_: Exception) {
            emptyList()
        }
    }

    override fun saveMenstrualRecords(records: List<MenstrualRecord>) {
        try {
            configDir.mkdirs()
            menstrualFile.writeText(json.encodeToString(records))
        } catch (_: Exception) {
        }
    }
}

@Serializable
private data class LocalDesktopCalendarStoreDto(
    val accountEnabled: Boolean = true,
    val primaryCalendarSelected: Boolean = true,
    val events: List<CalendarEvent> = emptyList()
)

class JvmCalendarSyncService(
    private val configDir: File = File(System.getProperty("user.home"), ".config/slingshot-organizer")
) : CalendarSyncService {

    private val json = Json { ignoreUnknownKeys = true; prettyPrint = true }
    private val storeFile get() = File(configDir, "local_calendar.json")

    private val localAccountName = "Local Calendar"
    private val localCalendarId = "local_primary"

    private val _accounts = MutableStateFlow(listOf(CalendarAccount(localAccountName, enabled = true)))
    override val accounts: StateFlow<List<CalendarAccount>> = _accounts.asStateFlow()

    private val _calendarsByAccount = MutableStateFlow(
        mapOf(
            localAccountName to listOf(
                CalendarEntry(
                    id = localCalendarId,
                    accountName = localAccountName,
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
        loadStore()
    }

    override fun requestSync() {
        loadStore()
    }

    override fun refreshAccountsAndCalendars() {
        loadStore()
    }

    override fun setAccountEnabled(accountName: String, enabled: Boolean) {
        _accounts.value = _accounts.value.map {
            if (it.name == accountName) it.copy(enabled = enabled) else it
        }
        publishFilteredEvents()
        saveStore()
    }

    override fun setCalendarSelected(accountName: String, calendarId: String, selected: Boolean) {
        val updated = _calendarsByAccount.value.toMutableMap()
        updated[accountName] = updated[accountName].orEmpty().map {
            if (it.id == calendarId) it.copy(selected = selected) else it
        }
        _calendarsByAccount.value = updated
        publishFilteredEvents()
        saveStore()
    }

    override fun addEvent(event: CalendarEvent) {
        val newId = UUID.randomUUID().toString()
        val seriesId = if (event.recurrenceFreq != "NONE") newId else null
        val saved = event.copy(
            id = newId,
            recurringEventId = seriesId,
            accountName = event.accountName.ifBlank { localAccountName },
            calendarId = event.calendarId.ifBlank { localCalendarId },
            canModify = true
        )
        masterEvents.add(saved)
        publishFilteredEvents()
        saveStore()
    }

    override fun editEvent(event: CalendarEvent) {
        val targetMasterId = event.recurringEventId ?: event.id
        val idx = masterEvents.indexOfFirst { it.id == event.id || it.id == targetMasterId }
        if (idx >= 0) {
            masterEvents[idx] = event.copy(id = masterEvents[idx].id)
            publishFilteredEvents()
            saveStore()
        }
    }

    override fun deleteEvent(event: CalendarEvent, deleteAllRecurring: Boolean) {
        if (deleteAllRecurring && !event.recurringEventId.isNullOrBlank()) {
            masterEvents.removeAll { it.id == event.recurringEventId || it.recurringEventId == event.recurringEventId }
        } else {
            masterEvents.removeAll { it.id == event.id }
        }
        publishFilteredEvents()
        saveStore()
    }

    private fun loadStore() {
        try {
            if (storeFile.exists()) {
                val dto = json.decodeFromString<LocalDesktopCalendarStoreDto>(storeFile.readText())
                _accounts.value = listOf(CalendarAccount(localAccountName, enabled = dto.accountEnabled))
                _calendarsByAccount.value = mapOf(
                    localAccountName to listOf(
                        CalendarEntry(
                            id = localCalendarId,
                            accountName = localAccountName,
                            summary = "Primary calendar",
                            isPrimary = true,
                            canWrite = true,
                            selected = dto.primaryCalendarSelected
                        )
                    )
                )
                masterEvents = dto.events.toMutableList()
            }
        } catch (_: Exception) {
        }
        publishFilteredEvents()
    }

    private fun saveStore() {
        try {
            configDir.mkdirs()
            val acctEnabled = _accounts.value.firstOrNull()?.enabled ?: true
            val calSelected = _calendarsByAccount.value[localAccountName]?.firstOrNull()?.selected ?: true
            storeFile.writeText(
                json.encodeToString(
                    LocalDesktopCalendarStoreDto(
                        accountEnabled = acctEnabled,
                        primaryCalendarSelected = calSelected,
                        events = masterEvents
                    )
                )
            )
        } catch (_: Exception) {
        }
    }

    private fun publishFilteredEvents() {
        val acctEnabled = _accounts.value.firstOrNull()?.enabled ?: true
        val calSelected = _calendarsByAccount.value[localAccountName]?.firstOrNull()?.selected ?: true
        if (!acctEnabled || !calSelected) {
            _events.value = emptyList()
            return
        }
        val expanded = mutableListOf<CalendarEvent>()
        for (ev in masterEvents) {
            expandLocalRecurrence(ev, expanded)
        }
        _events.value = expanded.sortedBy { it.startEpochMs }
    }

    private fun expandLocalRecurrence(event: CalendarEvent, out: MutableList<CalendarEvent>) {
        val freq = event.recurrenceFreq.uppercase()
        if (freq == "NONE" || freq.isBlank()) {
            out.add(event)
            return
        }
        val startDt = PlatformTime.epochMsToLocalDateTime(event.startEpochMs)
        val durationMs = (event.endEpochMs - event.startEpochMs).coerceAtLeast(0L)
        val maxOccurrences = when (freq) {
            "DAILY" -> 366
            "WEEKLY" -> 104
            "MONTHLY" -> 36
            "YEARLY" -> 10
            else -> 1
        }
        val seriesId = event.recurringEventId ?: event.id
        for (i in 0 until maxOccurrences) {
            val nextDate = when (freq) {
                "DAILY" -> startDt.date.plusDays(i)
                "WEEKLY" -> startDt.date.plusWeeks(i)
                "MONTHLY" -> startDt.date.plusMonths(i)
                "YEARLY" -> startDt.date.plusMonths(i * 12)
                else -> startDt.date
            }
            val occStart = PlatformTime.localDateTimeToEpochMs(startDt.copy(date = nextDate))
            out.add(
                event.copy(
                    id = if (i == 0) event.id else "${event.id}_$i",
                    recurringEventId = seriesId,
                    startEpochMs = occStart,
                    endEpochMs = occStart + durationMs
                )
            )
        }
    }
}

class JvmPlatformEnvironment : PlatformEnvironment {
    override val storage: PlatformStorage = JvmPlatformStorage()
    override val calendarService: CalendarSyncService = JvmCalendarSyncService()

    override fun openExternalUrl(url: String) {
        try {
            if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
                Desktop.getDesktop().browse(URI(url))
            } else {
                ProcessBuilder("xdg-open", url).start()
            }
        } catch (_: Exception) {
        }
    }
}
