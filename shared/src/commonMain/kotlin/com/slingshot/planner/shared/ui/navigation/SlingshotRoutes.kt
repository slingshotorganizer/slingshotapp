/*
 * Slingshot Organizer
 * Copyright (C) 2021-2026 Slingshot Collective
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.slingshot.planner.shared.ui.navigation

import androidx.navigation3.runtime.NavKey
import androidx.savedstate.serialization.SavedStateConfiguration
import com.slingshot.planner.shared.model.CalendarTab
import kotlinx.serialization.Serializable
import kotlinx.serialization.modules.SerializersModule
import kotlinx.serialization.modules.polymorphic
import kotlinx.serialization.modules.subclass

@Serializable
data object MonthCalendarKey : NavKey

@Serializable
data object WeekCalendarKey : NavKey

@Serializable
data object DayCalendarKey : NavKey

@Serializable
data class EventViewerKey(
    val calendarId: String,
    val eventId: String
) : NavKey

@Serializable
data class AddEventKey(
    val defaultEpochDays: Long
) : NavKey

@Serializable
data class EditEventKey(
    val calendarId: String,
    val eventId: String
) : NavKey

fun CalendarTab.toNavKey(): NavKey = when (this) {
    CalendarTab.MONTH -> MonthCalendarKey
    CalendarTab.WEEK -> WeekCalendarKey
    CalendarTab.DAY -> DayCalendarKey
}

fun NavKey.toCalendarTabOrNull(): CalendarTab? = when (this) {
    is MonthCalendarKey -> CalendarTab.MONTH
    is WeekCalendarKey -> CalendarTab.WEEK
    is DayCalendarKey -> CalendarTab.DAY
    else -> null
}

fun NavKey.isDetailPaneKey(): Boolean =
    this is EventViewerKey || this is AddEventKey || this is EditEventKey

/**
 * Explicit polymorphic SavedStateConfiguration required for Kotlin Multiplatform
 * (Android, iOS, and Desktop) Navigation 3 back stack persistence.
 */
val SlingshotNavSavedStateConfig = SavedStateConfiguration {
    serializersModule = SerializersModule {
        polymorphic(NavKey::class) {
            subclass(MonthCalendarKey::class, MonthCalendarKey.serializer())
            subclass(WeekCalendarKey::class, WeekCalendarKey.serializer())
            subclass(DayCalendarKey::class, DayCalendarKey.serializer())
            subclass(EventViewerKey::class, EventViewerKey.serializer())
            subclass(AddEventKey::class, AddEventKey.serializer())
            subclass(EditEventKey::class, EditEventKey.serializer())
        }
    }
}
