/*
 * Slingshot Organizer
 * Copyright (C) 2021-2026 Slingshot Collective
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.slingshot.planner.shared.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.slingshot.planner.shared.data.EventsQueryEngine
import com.slingshot.planner.shared.data.HistoricalEventsRepository
import com.slingshot.planner.shared.data.MenstrualTrackerEngine
import com.slingshot.planner.shared.data.MoonPhaseRepository
import com.slingshot.planner.shared.model.CalendarAccount
import com.slingshot.planner.shared.model.CalendarEntry
import com.slingshot.planner.shared.model.CalendarEvent
import com.slingshot.planner.shared.model.CalendarTab
import com.slingshot.planner.shared.model.HistoricalEventItem
import com.slingshot.planner.shared.model.LunarEvent
import com.slingshot.planner.shared.model.MenstrualRecord
import com.slingshot.planner.shared.model.MenstrualStats
import com.slingshot.planner.shared.model.SimpleDate
import com.slingshot.planner.shared.model.SlingshotSettings
import com.slingshot.planner.shared.platform.AppPlatform
import com.slingshot.planner.shared.platform.CalDavAccountInput
import com.slingshot.planner.shared.platform.IcsSubscriptionInput
import com.slingshot.planner.shared.platform.PlatformEnvironment
import com.slingshot.planner.shared.platform.PlatformTime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Central multiplatform state holder replacing SlingshotState.java, SettingsFragment,
 * MenstrualEventHelper, and SlingshotCalendarService broadcast plumbing.
 */
class SlingshotViewModel(
    private val environment: PlatformEnvironment
) : ViewModel() {

    private val _today = MutableStateFlow(PlatformTime.today())
    val today: StateFlow<SimpleDate> = _today.asStateFlow()

    private val _currentDate = MutableStateFlow(PlatformTime.today())
    val currentDate: StateFlow<SimpleDate> = _currentDate.asStateFlow()

    private val _settings = MutableStateFlow(environment.storage.loadSettings())
    val settings: StateFlow<SlingshotSettings> = _settings.asStateFlow()

    private val _menstrualRecords = MutableStateFlow(environment.storage.loadMenstrualRecords())
    val menstrualRecords: StateFlow<List<MenstrualRecord>> = _menstrualRecords.asStateFlow()

    private val _assetsReady = MutableStateFlow(false)
    val assetsReady: StateFlow<Boolean> = _assetsReady.asStateFlow()

    private val _snackbarMessages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val snackbarMessages: SharedFlow<String> = _snackbarMessages.asSharedFlow()

    val appPlatform: AppPlatform = environment.appPlatform
    val supportsGooglePlayBackup: Boolean = environment.storage.supportsGooglePlayBackup
    val accounts: StateFlow<List<CalendarAccount>> = environment.calendarService.accounts
    val calendarsByAccount: StateFlow<Map<String, List<CalendarEntry>>> =
        environment.calendarService.calendarsByAccount
    val isSyncing: StateFlow<Boolean> = environment.calendarService.isSyncing
    val supportsExternalCalDavAndIcs: Boolean = environment.calendarService.supportsExternalCalDavAndIcs
    val removableAccounts: StateFlow<Set<String>> = environment.calendarService.removableAccounts
    val systemCalendarPermissionActionLabel: StateFlow<String?> =
        environment.calendarService.systemCalendarPermissionActionLabel
    val showDesktopGoogleReadOnlyNotice: StateFlow<Boolean> =
        environment.calendarService.showDesktopGoogleReadOnlyNotice

    val rawEvents: StateFlow<List<CalendarEvent>> = environment.calendarService.events

    val eventsByDate: StateFlow<Map<SimpleDate, List<CalendarEvent>>> =
        combine(
            environment.calendarService.events,
            _settings.map { it.deduplicateEvents }.distinctUntilChanged()
        ) { list, deduplicate ->
            withContext(Dispatchers.Default) {
                EventsQueryEngine.indexEventsByDate(list, deduplicateSameName = deduplicate)
            }
        }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())

    init {
        viewModelScope.launch {
            withContext(Dispatchers.Default) {
                HistoricalEventsRepository.ensureLoaded()
                MoonPhaseRepository.ensureLoaded()
            }
            _assetsReady.value = true
        }
        viewModelScope.launch {
            environment.calendarService.messages.collect { msg ->
                if (msg.isNotBlank()) {
                    _snackbarMessages.tryEmit(msg)
                }
            }
        }
        environment.calendarService.initialize()
    }

    fun showMessage(message: String) {
        _snackbarMessages.tryEmit(message)
    }

    fun setCurrentDate(newDate: SimpleDate, notifyYearChange: Boolean = true) {
        val clampedYear = newDate.year.coerceIn(SimpleDate.MIN_YEAR, SimpleDate.MAX_YEAR - 1)
        val clamped = if (clampedYear != newDate.year) {
            newDate.copy(
                year = clampedYear,
                day = newDate.day.coerceAtMost(SimpleDate.daysInMonth(clampedYear, newDate.month))
            )
        } else {
            newDate
        }
        val oldYear = _currentDate.value.year
        _currentDate.value = clamped
        if (notifyYearChange && clamped.year != oldYear) {
            // Replicates legacy Slingshot.changeYear() toast when crossing a year boundary!
            _snackbarMessages.tryEmit(clamped.year.toString())
        }
    }

    fun jumpToToday() {
        val nowToday = PlatformTime.today()
        _today.value = nowToday
        setCurrentDate(nowToday, notifyYearChange = false)
    }

    fun stepPeriod(tab: CalendarTab, delta: Int) {
        val cur = _currentDate.value
        val next = when (tab) {
            CalendarTab.DAY -> cur.plusDays(delta)
            CalendarTab.WEEK -> cur.plusWeeks(delta)
            CalendarTab.MONTH -> cur.plusMonths(delta)
        }
        setCurrentDate(next, notifyYearChange = true)
    }

    fun updateSettings(transform: (SlingshotSettings) -> SlingshotSettings) {
        val updated = transform(_settings.value)
        _settings.value = updated
        environment.storage.saveSettings(updated)
    }

    fun toggleMenstrualFlow(date: SimpleDate) {
        val updated = MenstrualTrackerEngine.toggleFlowForDate(_menstrualRecords.value, date)
        _menstrualRecords.value = updated
        environment.storage.saveMenstrualRecords(updated)
    }

    fun calculateMenstrualStats(): MenstrualStats? =
        MenstrualTrackerEngine.calculateAverages(
            records = _menstrualRecords.value,
            ignoreIrregular = _settings.value.ignoreIrregularFlows
        )

    fun getHistoricalEventsForDate(date: SimpleDate, all: Boolean = false): List<HistoricalEventItem> {
        if (!_assetsReady.value) return emptyList()
        return if (all) {
            HistoricalEventsRepository.getAllEventsForDate(date)
        } else {
            HistoricalEventsRepository.getSampledEventsForDate(date, _settings.value.numHistoricalEvents)
        }
    }

    fun getLunarEventForDate(date: SimpleDate): LunarEvent? {
        if (!_assetsReady.value) return null
        return MoonPhaseRepository.getLunarEvent(date)
    }

    fun requestSync() {
        environment.calendarService.requestSync()
    }

    fun refreshAccountsAndCalendars() {
        environment.calendarService.refreshAccountsAndCalendars()
    }

    fun setAccountEnabled(accountName: String, enabled: Boolean) {
        environment.calendarService.setAccountEnabled(accountName, enabled)
    }

    fun setCalendarSelected(accountName: String, calendarId: String, selected: Boolean) {
        environment.calendarService.setCalendarSelected(accountName, calendarId, selected)
    }

    fun hasEnabledWritableAccount(): Boolean {
        val enabledAccounts = accounts.value.filter { it.enabled }.map { it.name }.toSet()
        if (enabledAccounts.isEmpty()) return false
        return enabledAccounts.any { acct ->
            val cals = calendarsByAccount.value[acct]
            cals.isNullOrEmpty() || cals.any { it.canWrite }
        }
    }

    fun bestDefaultAccountAndCalendar(): Pair<String, CalendarEntry>? {
        val enabledAccounts = accounts.value.filter { it.enabled }
        if (enabledAccounts.isEmpty()) return null

        // Prefer first account that has a selected writable calendar, preferring primary
        for (acct in enabledAccounts) {
            val writable = calendarsByAccount.value[acct.name].orEmpty().filter { it.canWrite }
            val selectedPrimary = writable.firstOrNull { it.selected && it.isPrimary }
            if (selectedPrimary != null) return acct.name to selectedPrimary
            val selectedFirst = writable.firstOrNull { it.selected }
            if (selectedFirst != null) return acct.name to selectedFirst
        }

        // Fallback to first enabled account's primary/first writable calendar
        val firstAcct = enabledAccounts.first().name
        val writable = calendarsByAccount.value[firstAcct].orEmpty().filter { it.canWrite }
        val fallbackCal = writable.firstOrNull { it.isPrimary }
            ?: writable.firstOrNull()
            ?: CalendarEntry(
                id = firstAcct,
                accountName = firstAcct,
                summary = "Primary calendar",
                isPrimary = true,
                canWrite = true,
                selected = true
            )
        return firstAcct to fallbackCal
    }

    fun findEventById(calendarId: String, eventId: String): CalendarEvent? =
        rawEvents.value.firstOrNull { it.calendarId == calendarId && it.id == eventId }
            ?: rawEvents.value.firstOrNull { it.id == eventId }

    fun addEvent(event: CalendarEvent) {
        environment.calendarService.addEvent(event)
    }

    fun editEvent(event: CalendarEvent) {
        environment.calendarService.editEvent(event)
    }

    fun deleteEvent(event: CalendarEvent, deleteAllRecurring: Boolean) {
        environment.calendarService.deleteEvent(event, deleteAllRecurring)
    }

    suspend fun connectCalDavAccount(input: CalDavAccountInput): Result<String> =
        environment.calendarService.connectCalDavAccount(input)

    suspend fun addIcsSubscription(input: IcsSubscriptionInput): Result<String> =
        environment.calendarService.addIcsSubscription(input)

    fun removeAccount(accountName: String) {
        environment.calendarService.removeAccount(accountName)
    }

    fun promptImportIcs() {
        val target = bestDefaultAccountAndCalendar()
        environment.calendarService.promptImportIcs(
            targetAccountName = target?.first.orEmpty(),
            targetCalendarId = target?.second?.id.orEmpty()
        )
    }

    fun promptExportIcs() {
        environment.calendarService.promptExportIcs(rawEvents.value)
    }

    fun performSystemCalendarPermissionAction() {
        environment.calendarService.performSystemCalendarPermissionAction()
    }

    fun openExternalUrl(url: String) {
        environment.openExternalUrl(url)
    }
}
