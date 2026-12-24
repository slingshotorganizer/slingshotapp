/*
 * Slingshot Organizer
 * Copyright (C) 2021-2026 Slingshot Collective
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.slingshot.planner.shared.ui.previews

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.tooling.preview.Preview
import com.slingshot.planner.shared.model.CalendarAccount
import com.slingshot.planner.shared.model.CalendarEntry
import com.slingshot.planner.shared.model.CalendarEvent
import com.slingshot.planner.shared.model.MenstrualRecord
import com.slingshot.planner.shared.model.SlingshotSettings
import com.slingshot.planner.shared.platform.CalendarSyncService
import com.slingshot.planner.shared.platform.PlatformEnvironment
import com.slingshot.planner.shared.platform.PlatformStorage
import com.slingshot.planner.shared.platform.PlatformTime
import com.slingshot.planner.shared.ui.SlingshotApp
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * In-memory PlatformEnvironment for multi-form-factor Compose Previews and UI tests.
 */
class PreviewPlatformEnvironment(
    private val initialSettings: SlingshotSettings = SlingshotSettings(menstrualEnabled = true)
) : PlatformEnvironment {

    override val storage: PlatformStorage = object : PlatformStorage {
        private var current = initialSettings
        private var records = emptyList<MenstrualRecord>()
        override fun loadSettings(): SlingshotSettings = current
        override fun saveSettings(settings: SlingshotSettings) {
            current = settings
        }
        override fun loadMenstrualRecords(): List<MenstrualRecord> = records
        override fun saveMenstrualRecords(records: List<MenstrualRecord>) {
            this.records = records
        }
    }

    override val calendarService: CalendarSyncService = object : CalendarSyncService {
        private val now = PlatformTime.nowEpochMs()
        override val accounts: StateFlow<List<CalendarAccount>> =
            MutableStateFlow(listOf(CalendarAccount("collective@slingshot.org", enabled = true)))
        override val calendarsByAccount: StateFlow<Map<String, List<CalendarEntry>>> =
            MutableStateFlow(
                mapOf(
                    "collective@slingshot.org" to listOf(
                        CalendarEntry(
                            id = "primary",
                            accountName = "collective@slingshot.org",
                            summary = "Primary calendar",
                            isPrimary = true,
                            canWrite = true,
                            selected = true
                        )
                    )
                )
            )
        override val events: StateFlow<List<CalendarEvent>> = MutableStateFlow(
            listOf(
                CalendarEvent(
                    id = "1",
                    accountName = "collective@slingshot.org",
                    calendarId = "primary",
                    summary = "Food Not Bombs Meal Share",
                    description = "People's Park community kitchen setup & distribution",
                    startEpochMs = now,
                    endEpochMs = now + 7_200_000L,
                    colorId = "0"
                ),
                CalendarEvent(
                    id = "2",
                    accountName = "collective@slingshot.org",
                    calendarId = "primary",
                    summary = "Long Haul Infoshop Editorial Collective",
                    description = "3124 Shattuck Avenue, Berkeley",
                    startEpochMs = now + 14_400_000L,
                    endEpochMs = now + 18_000_000L,
                    colorId = "9"
                )
            )
        )
        override val isSyncing: StateFlow<Boolean> = MutableStateFlow(false)
        override val messages: SharedFlow<String> = MutableSharedFlow()

        override fun initialize() = Unit
        override fun requestSync() = Unit
        override fun refreshAccountsAndCalendars() = Unit
        override fun setAccountEnabled(accountName: String, enabled: Boolean) = Unit
        override fun setCalendarSelected(accountName: String, calendarId: String, selected: Boolean) = Unit
        override fun addEvent(event: CalendarEvent) = Unit
        override fun editEvent(event: CalendarEvent) = Unit
        override fun deleteEvent(event: CalendarEvent, deleteAllRecurring: Boolean) = Unit
    }

    override fun openExternalUrl(url: String) = Unit
}

@Preview
@Composable
fun SlingshotSharedPreview() {
    val env = remember { PreviewPlatformEnvironment() }
    SlingshotApp(environment = env)
}
