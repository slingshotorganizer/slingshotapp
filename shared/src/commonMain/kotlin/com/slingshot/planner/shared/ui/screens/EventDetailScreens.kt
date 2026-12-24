/*
 * Slingshot Organizer
 * Copyright (C) 2021-2026 Slingshot Collective
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.slingshot.planner.shared.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.slingshot.planner.shared.data.ColourPalette
import com.slingshot.planner.shared.data.EventsQueryEngine
import com.slingshot.planner.shared.data.toComposeColor
import com.slingshot.planner.shared.generated.resources.Res
import com.slingshot.planner.shared.generated.resources.dialog_add_account
import com.slingshot.planner.shared.generated.resources.dialog_add_all_day
import com.slingshot.planner.shared.generated.resources.dialog_add_calendar
import com.slingshot.planner.shared.generated.resources.dialog_add_colour
import com.slingshot.planner.shared.generated.resources.dialog_add_desktop_google_readonly_note
import com.slingshot.planner.shared.generated.resources.dialog_add_discard
import com.slingshot.planner.shared.generated.resources.dialog_add_event_desc
import com.slingshot.planner.shared.generated.resources.dialog_add_event_details
import com.slingshot.planner.shared.generated.resources.dialog_add_from
import com.slingshot.planner.shared.generated.resources.dialog_add_reminder
import com.slingshot.planner.shared.generated.resources.dialog_add_repeats
import com.slingshot.planner.shared.generated.resources.dialog_add_save
import com.slingshot.planner.shared.generated.resources.dialog_add_title
import com.slingshot.planner.shared.generated.resources.dialog_add_to
import com.slingshot.planner.shared.generated.resources.dialog_cancel
import com.slingshot.planner.shared.generated.resources.dialog_delete_cancel
import com.slingshot.planner.shared.generated.resources.dialog_delete_confirm
import com.slingshot.planner.shared.generated.resources.dialog_delete_message
import com.slingshot.planner.shared.generated.resources.dialog_delete_repeat_all
import com.slingshot.planner.shared.generated.resources.dialog_delete_repeat_just_one
import com.slingshot.planner.shared.generated.resources.dialog_delete_repeat_message
import com.slingshot.planner.shared.generated.resources.dialog_delete_title
import com.slingshot.planner.shared.generated.resources.dialog_edit_title
import com.slingshot.planner.shared.generated.resources.dialog_event_all_day
import com.slingshot.planner.shared.generated.resources.dialog_event_colour
import com.slingshot.planner.shared.generated.resources.dialog_event_delete
import com.slingshot.planner.shared.generated.resources.dialog_event_edit
import com.slingshot.planner.shared.generated.resources.dialog_event_from
import com.slingshot.planner.shared.generated.resources.dialog_event_ok
import com.slingshot.planner.shared.generated.resources.dialog_event_repeats_no
import com.slingshot.planner.shared.generated.resources.dialog_event_repeats_yes
import com.slingshot.planner.shared.generated.resources.dialog_event_title
import com.slingshot.planner.shared.generated.resources.dialog_event_to
import com.slingshot.planner.shared.generated.resources.dialog_ok
import com.slingshot.planner.shared.generated.resources.error_event_not_synced_cannot_del
import com.slingshot.planner.shared.generated.resources.error_event_not_synced_cannot_edit
import com.slingshot.planner.shared.generated.resources.tooltip_close_esc
import com.slingshot.planner.shared.generated.resources.tooltip_discard_esc
import com.slingshot.planner.shared.generated.resources.tooltip_pick_colour
import com.slingshot.planner.shared.generated.resources.tooltip_select_end_date
import com.slingshot.planner.shared.generated.resources.tooltip_select_end_time
import com.slingshot.planner.shared.generated.resources.tooltip_select_start_date
import com.slingshot.planner.shared.generated.resources.tooltip_select_start_time
import com.slingshot.planner.shared.model.CalendarAccount
import com.slingshot.planner.shared.model.CalendarEntry
import com.slingshot.planner.shared.model.CalendarEvent
import com.slingshot.planner.shared.model.SimpleDate
import com.slingshot.planner.shared.model.SimpleDateTime
import com.slingshot.planner.shared.platform.PlatformTime
import com.slingshot.planner.shared.ui.components.ColorSwatchPickerDialog
import com.slingshot.planner.shared.ui.components.ListOptionPickerDialog
import com.slingshot.planner.shared.ui.components.SlingshotTooltipBox
import com.slingshot.planner.shared.ui.components.handCursor
import org.jetbrains.compose.resources.stringResource

/**
 * Navigation 3 detail pane for viewing an event (`EventViewerDialog.java` + `event_viewer.xml`).
 *
 * Adapts seamlessly between mobile single-pane (shows back arrow) and tablet/foldable/desktop
 * two-pane `ListDetailSceneStrategy` (omits mobile back arrow per Android Adaptive Skill Step 4.1,
 * providing a clean pane close button instead).
 */
@Composable
fun EventViewerPane(
    event: CalendarEvent?,
    calendarDisplayName: String,
    is24HourTime: Boolean,
    isMultiPane: Boolean,
    onEdit: (CalendarEvent) -> Unit,
    onDelete: (CalendarEvent, Boolean) -> Unit,
    onShowMessage: (String) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val scrollState = rememberScrollState()
    var showSingleDeleteConfirm by rememberSaveable { mutableStateOf(false) }
    var showRecurringDeleteConfirm by rememberSaveable { mutableStateOf(false) }

    val unsyncedDeleteMsg = stringResource(Res.string.error_event_not_synced_cannot_del)
    val unsyncedEditMsg = stringResource(Res.string.error_event_not_synced_cannot_edit)

    Surface(
        color = Color.White,
        contentColor = Color(0xFF1A1A1A),
        modifier = modifier
            .fillMaxSize()
            .let { if (isMultiPane) it.border(1.dp, Color(0xFFCCCCCC)) else it }
    ) {
        if (event == null) {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize().padding(24.dp)) {
                Text("Event no longer available.", color = Color.DarkGray)
            }
            return@Surface
        }

        val startDt = remember(event.startEpochMs) { PlatformTime.epochMsToLocalDateTime(event.startEpochMs) }
        val endDt = remember(event.endEpochMs) { PlatformTime.epochMsToLocalDateTime(event.endEpochMs) }
        val eventColor = remember(event.colorId) {
            ColourPalette.eventColorForIdStrict(event.colorId).toComposeColor()
        }

        Column(modifier = Modifier.fillMaxSize()) {
            // Black Top Toolbar (`toolbar_event_dialog`)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color.Black)
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            ) {
                if (!isMultiPane) {
                    SlingshotTooltipBox(tooltip = stringResource(Res.string.tooltip_close_esc)) {
                        IconButton(onClick = onClose, modifier = Modifier.handCursor()) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = stringResource(Res.string.tooltip_close_esc),
                                tint = Color.White
                            )
                        }
                    }
                } else {
                    Spacer(Modifier.width(8.dp))
                }

                Text(
                    text = stringResource(Res.string.dialog_event_title),
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp,
                    modifier = Modifier.weight(1f)
                )

                if (event.canModify) {
                    val editLabel = stringResource(Res.string.dialog_event_edit)
                    SlingshotTooltipBox(tooltip = editLabel) {
                        IconButton(
                            onClick = {
                                if (!event.isSynced || event.id.startsWith("pending_")) {
                                    onShowMessage(unsyncedEditMsg)
                                } else {
                                    onEdit(event)
                                }
                            },
                            modifier = Modifier.handCursor()
                        ) {
                            Icon(
                                imageVector = Icons.Default.Edit,
                                contentDescription = editLabel,
                                tint = Color.White
                            )
                        }
                    }

                    val deleteLabel = stringResource(Res.string.dialog_event_delete)
                    SlingshotTooltipBox(tooltip = deleteLabel) {
                        IconButton(
                            onClick = {
                                if (!event.isSynced || event.id.startsWith("pending_")) {
                                    onShowMessage(unsyncedDeleteMsg)
                                } else if (event.isRecurring) {
                                    showRecurringDeleteConfirm = true
                                } else {
                                    showSingleDeleteConfirm = true
                                }
                            },
                            modifier = Modifier.handCursor()
                        ) {
                            Icon(
                                imageVector = Icons.Default.Delete,
                                contentDescription = deleteLabel,
                                tint = Color.White
                            )
                        }
                    }
                }

                if (isMultiPane) {
                    SlingshotTooltipBox(tooltip = stringResource(Res.string.tooltip_close_esc)) {
                        IconButton(onClick = onClose, modifier = Modifier.handCursor()) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = stringResource(Res.string.tooltip_close_esc),
                                tint = Color.White
                            )
                        }
                    }
                }
            }

            SelectionContainer {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(scrollState)
                        .padding(16.dp)
                ) {
                    Text(
                        text = event.summary.ifBlank { "(No title)" },
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold
                    )

                    if (event.description.isNotBlank()) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = event.description,
                            style = MaterialTheme.typography.bodyLarge,
                            modifier = Modifier.padding(vertical = 4.dp)
                        )
                    }

                    Spacer(Modifier.height(16.dp))

                    if (event.isAllDay) {
                        Text(
                            text = stringResource(Res.string.dialog_event_all_day),
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(vertical = 4.dp)
                        )
                    }

                    EventDetailRow(
                        label = stringResource(Res.string.dialog_event_from),
                        value = startDt.date.formatShort(),
                        trailing = if (event.isAllDay) "" else startDt.formatTime(is24HourTime)
                    )
                    EventDetailRow(
                        label = stringResource(Res.string.dialog_event_to),
                        value = endDt.date.formatShort(),
                        trailing = if (event.isAllDay) "" else endDt.formatTime(is24HourTime)
                    )

                    HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))

                    EventDetailRow(
                        label = stringResource(Res.string.dialog_add_repeats),
                        value = if (event.isRecurring) {
                            stringResource(Res.string.dialog_event_repeats_yes)
                        } else {
                            stringResource(Res.string.dialog_event_repeats_no)
                        }
                    )

                    EventDetailRow(
                        label = stringResource(Res.string.dialog_add_reminder),
                        value = EventsQueryEngine.reminderLabelForMinutes(event.reminderMinutes)
                    )

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)
                    ) {
                        Text(
                            text = stringResource(Res.string.dialog_event_colour),
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.width(100.dp)
                        )
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .background(eventColor)
                                .border(1.dp, Color.DarkGray)
                        )
                    }

                    Spacer(Modifier.height(16.dp))

                    Row(
                        horizontalArrangement = Arrangement.End,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        if (event.accountName.isNotBlank()) {
                            Text(
                                text = event.accountName,
                                fontSize = 12.sp,
                                fontStyle = FontStyle.Italic,
                                color = Color.DarkGray,
                                modifier = Modifier.padding(end = 12.dp)
                            )
                        }
                        if (calendarDisplayName.isNotBlank()) {
                            Text(
                                text = calendarDisplayName,
                                fontSize = 12.sp,
                                fontStyle = FontStyle.Italic,
                                color = Color.DarkGray
                            )
                        }
                    }
                }
            }

            // Footer Ok button matching legacy AlertDialog positive button
            Row(
                horizontalArrangement = Arrangement.End,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)
            ) {
                SlingshotTooltipBox(tooltip = stringResource(Res.string.tooltip_close_esc)) {
                    TextButton(onClick = onClose, modifier = Modifier.handCursor()) {
                        Text(stringResource(Res.string.dialog_event_ok))
                    }
                }
            }
        }
    }

    if (showSingleDeleteConfirm && event != null) {
        AlertDialog(
            onDismissRequest = { showSingleDeleteConfirm = false },
            title = { Text(stringResource(Res.string.dialog_delete_title)) },
            text = { Text(stringResource(Res.string.dialog_delete_message)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showSingleDeleteConfirm = false
                        onDelete(event, false)
                    },
                    modifier = Modifier.handCursor()
                ) {
                    Text(stringResource(Res.string.dialog_delete_confirm))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showSingleDeleteConfirm = false },
                    modifier = Modifier.handCursor()
                ) {
                    Text(stringResource(Res.string.dialog_delete_cancel))
                }
            }
        )
    }

    if (showRecurringDeleteConfirm && event != null) {
        AlertDialog(
            onDismissRequest = { showRecurringDeleteConfirm = false },
            title = { Text(stringResource(Res.string.dialog_delete_title)) },
            text = { Text(stringResource(Res.string.dialog_delete_repeat_message)) },
            confirmButton = {
                Row {
                    TextButton(
                        onClick = {
                            showRecurringDeleteConfirm = false
                            onDelete(event, false)
                        },
                        modifier = Modifier.handCursor()
                    ) {
                        Text(stringResource(Res.string.dialog_delete_repeat_just_one))
                    }
                    TextButton(
                        onClick = {
                            showRecurringDeleteConfirm = false
                            onDelete(event, true)
                        },
                        modifier = Modifier.handCursor()
                    ) {
                        Text(stringResource(Res.string.dialog_delete_repeat_all))
                    }
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showRecurringDeleteConfirm = false },
                    modifier = Modifier.handCursor()
                ) {
                    Text(stringResource(Res.string.dialog_delete_cancel))
                }
            }
        )
    }
}

@Composable
private fun EventDetailRow(
    label: String,
    value: String,
    trailing: String = ""
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)
    ) {
        Text(
            text = label,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.width(100.dp)
        )
        Text(
            text = value,
            modifier = Modifier.weight(1f)
        )
        if (trailing.isNotBlank()) {
            Text(
                text = trailing,
                modifier = Modifier.padding(start = 8.dp)
            )
        }
    }
}

/**
 * Navigation 3 detail pane for adding or editing an event (`AddEventDialog.java`,
 * `EditDialog.java`, and `add_event.xml`).
 *
 * Preserves all draft state across configuration changes via `rememberSaveable`,
 * handles IME insets properly via `imePadding()` before `verticalScroll`, and supports
 * `Ctrl+S` / `Cmd+S` keyboard save shortcut!
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddEditEventPane(
    existingEvent: CalendarEvent?,
    defaultDate: SimpleDate,
    accounts: List<CalendarAccount>,
    calendarsByAccount: Map<String, List<CalendarEntry>>,
    defaultAccountAndCalendar: Pair<String, CalendarEntry>?,
    is24HourTime: Boolean,
    isMultiPane: Boolean,
    onSave: (CalendarEvent) -> Unit,
    onDiscard: () -> Unit,
    showDesktopGoogleReadOnlyNotice: Boolean = false,
    modifier: Modifier = Modifier
) {
    val isEditMode = existingEvent != null
    val stateKey = existingEvent?.id ?: "new_${defaultDate.toStorageKey()}"

    val writableEnabledAccounts = remember(accounts, calendarsByAccount) {
        accounts.filter { acct ->
            acct.enabled && (calendarsByAccount[acct.name].isNullOrEmpty() ||
                calendarsByAccount[acct.name]!!.any { it.canWrite })
        }
    }

    val initialTimes = remember(stateKey) {
        if (existingEvent != null) {
            PlatformTime.epochMsToLocalDateTime(existingEvent.startEpochMs) to
                PlatformTime.epochMsToLocalDateTime(existingEvent.endEpochMs)
        } else {
            val nowDt = PlatformTime.nowDateTime()
            val nextHour = (nowDt.hour + 1) % 24
            val startBaseDate = if (nowDt.hour == 23) defaultDate.plusDays(1) else defaultDate
            val startDt = SimpleDateTime(startBaseDate, nextHour, 0, 0)
            val endBaseDate = if (nextHour == 23) startBaseDate.plusDays(1) else startBaseDate
            val endDt = SimpleDateTime(endBaseDate, (nextHour + 1) % 24, 0, 0)
            startDt to endDt
        }
    }

    var selectedAccount by rememberSaveable(stateKey) {
        mutableStateOf(
            existingEvent?.accountName
                ?: defaultAccountAndCalendar?.first
                ?: writableEnabledAccounts.firstOrNull()?.name.orEmpty()
        )
    }

    val writableCalendarsForAccount = remember(selectedAccount, calendarsByAccount) {
        val allForAcct = calendarsByAccount[selectedAccount]
        val list = allForAcct.orEmpty().filter { it.canWrite }
        if (list.isNotEmpty()) {
            list
        } else if (allForAcct.isNullOrEmpty() && selectedAccount.isNotBlank()) {
            listOf(
                CalendarEntry(
                    id = selectedAccount,
                    accountName = selectedAccount,
                    summary = "Primary calendar",
                    isPrimary = true,
                    canWrite = true,
                    selected = true
                )
            )
        } else {
            emptyList()
        }
    }

    var selectedCalendarId by rememberSaveable(stateKey) {
        mutableStateOf(
            existingEvent?.calendarId
                ?: defaultAccountAndCalendar?.second?.id
                ?: writableCalendarsForAccount.firstOrNull()?.id
                ?: selectedAccount
        )
    }

    LaunchedEffect(writableEnabledAccounts, writableCalendarsForAccount, isEditMode) {
        if (!isEditMode) {
            if ((selectedAccount.isBlank() || writableEnabledAccounts.none { it.name == selectedAccount }) &&
                writableEnabledAccounts.isNotEmpty()
            ) {
                selectedAccount = defaultAccountAndCalendar?.first ?: writableEnabledAccounts.first().name
            }
            if (writableCalendarsForAccount.isNotEmpty() &&
                writableCalendarsForAccount.none { it.id == selectedCalendarId }
            ) {
                selectedCalendarId = writableCalendarsForAccount.firstOrNull { it.isPrimary }?.id
                    ?: writableCalendarsForAccount.first().id
            }
        }
    }

    var summary by rememberSaveable(stateKey) { mutableStateOf(existingEvent?.summary.orEmpty()) }
    var details by rememberSaveable(stateKey) { mutableStateOf(existingEvent?.description.orEmpty()) }
    var isAllDay by rememberSaveable(stateKey) { mutableStateOf(existingEvent?.isAllDay ?: false) }

    var fromEpochDays by rememberSaveable(stateKey) { mutableLongStateOf(initialTimes.first.date.toEpochDays()) }
    var fromHour by rememberSaveable(stateKey) { mutableIntStateOf(initialTimes.first.hour) }
    var fromMinute by rememberSaveable(stateKey) { mutableIntStateOf(initialTimes.first.minute) }

    var toEpochDays by rememberSaveable(stateKey) { mutableLongStateOf(initialTimes.second.date.toEpochDays()) }
    var toHour by rememberSaveable(stateKey) { mutableIntStateOf(initialTimes.second.hour) }
    var toMinute by rememberSaveable(stateKey) { mutableIntStateOf(initialTimes.second.minute) }

    var toDateModified by rememberSaveable(stateKey) { mutableStateOf(isEditMode) }
    var toTimeModified by rememberSaveable(stateKey) { mutableStateOf(isEditMode) }

    var repeatFreq by rememberSaveable(stateKey) {
        mutableStateOf(existingEvent?.recurrenceFreq ?: "NONE")
    }
    var reminderMinutes by rememberSaveable(stateKey) {
        // Legacy default index 2 = 10 mins before for new events, or 0 ("Never") if unset on existing
        mutableIntStateOf(existingEvent?.reminderMinutes ?: 10)
    }
    var eventColorArgb by rememberSaveable(stateKey) {
        mutableIntStateOf(ColourPalette.eventColorForIdStrict(existingEvent?.colorId))
    }

    var showAccountPicker by rememberSaveable { mutableStateOf(false) }
    var showCalendarPicker by rememberSaveable { mutableStateOf(false) }
    var showFromDatePicker by rememberSaveable { mutableStateOf(false) }
    var showToDatePicker by rememberSaveable { mutableStateOf(false) }
    var showFromTimePicker by rememberSaveable { mutableStateOf(false) }
    var showToTimePicker by rememberSaveable { mutableStateOf(false) }
    var showRepeatPicker by rememberSaveable { mutableStateOf(false) }
    var showReminderPicker by rememberSaveable { mutableStateOf(false) }
    var showColorPicker by rememberSaveable { mutableStateOf(false) }

    val fromDate = SimpleDate.fromEpochDays(fromEpochDays)
    val toDate = SimpleDate.fromEpochDays(toEpochDays)
    val fromDt = SimpleDateTime(fromDate, fromHour, fromMinute, 0)
    val toDt = SimpleDateTime(toDate, toHour, toMinute, 0)

    fun performSave() {
        val startMs = if (isAllDay) {
            PlatformTime.localDateTimeToEpochMs(SimpleDateTime(fromDate, 0, 0, 0))
        } else {
            PlatformTime.localDateTimeToEpochMs(fromDt)
        }
        val endMs = if (isAllDay) {
            PlatformTime.localDateTimeToEpochMs(SimpleDateTime(toDate, 23, 59, 59)) + 999L
        } else {
            PlatformTime.localDateTimeToEpochMs(toDt).coerceAtLeast(startMs)
        }

        val payload = (existingEvent ?: CalendarEvent()).copy(
            accountName = selectedAccount,
            calendarId = selectedCalendarId.ifBlank { selectedAccount },
            summary = summary.trim(),
            displaySummary = summary.trim(),
            description = details.trim(),
            startEpochMs = startMs,
            endEpochMs = endMs,
            isAllDay = isAllDay,
            colorId = ColourPalette.colorIdForEventColor(eventColorArgb).takeIf { it != "0" },
            recurrenceFreq = repeatFreq,
            reminderMinutes = reminderMinutes,
            canModify = true
        )
        onSave(payload)
    }

    val scrollState = rememberScrollState()

    Surface(
        color = Color.White,
        contentColor = Color(0xFF1A1A1A),
        modifier = modifier
            .fillMaxSize()
            .let { if (isMultiPane) it.border(1.dp, Color(0xFFCCCCCC)) else it }
            .onPreviewKeyEvent { keyEvent ->
                if (keyEvent.type == KeyEventType.KeyDown &&
                    keyEvent.key == Key.S &&
                    (keyEvent.isCtrlPressed || keyEvent.isMetaPressed)
                ) {
                    performSave()
                    true
                } else {
                    false
                }
            }
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Black Top Toolbar (`toolbar_add_event_dialog`)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color.Black)
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            ) {
                if (!isMultiPane) {
                    SlingshotTooltipBox(tooltip = stringResource(Res.string.tooltip_discard_esc)) {
                        IconButton(onClick = onDiscard, modifier = Modifier.handCursor()) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = stringResource(Res.string.tooltip_discard_esc),
                                tint = Color.White
                            )
                        }
                    }
                } else {
                    Spacer(Modifier.width(8.dp))
                }

                Text(
                    text = if (isEditMode) {
                        stringResource(Res.string.dialog_edit_title)
                    } else {
                        stringResource(Res.string.dialog_add_title)
                    },
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp,
                    modifier = Modifier.weight(1f)
                )

                SlingshotTooltipBox(tooltip = stringResource(Res.string.tooltip_discard_esc)) {
                    TextButton(
                        onClick = onDiscard,
                        modifier = Modifier.handCursor()
                    ) {
                        Text(stringResource(Res.string.dialog_add_discard), color = Color.LightGray)
                    }
                }

                SlingshotTooltipBox(tooltip = "${stringResource(Res.string.dialog_add_save)} (Ctrl+S)") {
                    TextButton(
                        onClick = { performSave() },
                        modifier = Modifier.handCursor()
                    ) {
                        Text(
                            text = stringResource(Res.string.dialog_add_save),
                            color = Color.White,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .imePadding()
                    .verticalScroll(scrollState)
                    .padding(16.dp)
            ) {
                // Account & Calendar pickers (shown in Add mode, hidden in Edit mode per legacy EditDialog)
                if (!isEditMode) {
                    val currentCalendarTitle = writableCalendarsForAccount
                        .firstOrNull { it.id == selectedCalendarId }
                        ?.displayTitle
                        ?: "Primary calendar"

                    Text(
                        text = selectedAccount.ifBlank { stringResource(Res.string.dialog_add_account) },
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .fillMaxWidth()
                            .handCursor(writableEnabledAccounts.size > 1)
                            .clickable(enabled = writableEnabledAccounts.size > 1) { showAccountPicker = true }
                            .padding(vertical = 6.dp)
                    )
                    Text(
                        text = currentCalendarTitle,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .fillMaxWidth()
                            .handCursor(writableCalendarsForAccount.size > 1)
                            .clickable(enabled = writableCalendarsForAccount.size > 1) { showCalendarPicker = true }
                            .padding(vertical = 6.dp)
                    )
                    if (showDesktopGoogleReadOnlyNotice) {
                        Text(
                            text = stringResource(Res.string.dialog_add_desktop_google_readonly_note),
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                            lineHeight = 18.sp,
                            color = Color(0xFF444444),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 4.dp, bottom = 4.dp)
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                }

                OutlinedTextField(
                    value = summary,
                    onValueChange = { summary = it },
                    label = { Text(stringResource(Res.string.dialog_add_event_desc)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(Modifier.height(12.dp))

                // All-day Switch Row
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
                ) {
                    Spacer(Modifier.width(90.dp))
                    Text(
                        text = stringResource(Res.string.dialog_add_all_day),
                        modifier = Modifier.weight(1f)
                    )
                    Switch(
                        checked = isAllDay,
                        onCheckedChange = { isAllDay = it },
                        modifier = Modifier.handCursor()
                    )
                }

                // From Row
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)
                ) {
                    Text(
                        text = stringResource(Res.string.dialog_add_from),
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.width(90.dp)
                    )
                    Box(modifier = Modifier.weight(1f)) {
                        SlingshotTooltipBox(tooltip = stringResource(Res.string.tooltip_select_start_date)) {
                            Text(
                                text = fromDate.formatShort(),
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .handCursor()
                                    .clickable { showFromDatePicker = true }
                                    .padding(vertical = 4.dp)
                            )
                        }
                    }
                    SlingshotTooltipBox(
                        tooltip = if (isAllDay) "" else stringResource(Res.string.tooltip_select_start_time)
                    ) {
                        Text(
                            text = fromDt.formatTime(is24HourTime),
                            color = if (isAllDay) Color.LightGray else MaterialTheme.colorScheme.primary,
                            modifier = Modifier
                                .handCursor(!isAllDay)
                                .clickable(enabled = !isAllDay) { showFromTimePicker = true }
                                .padding(vertical = 4.dp, horizontal = 8.dp)
                        )
                    }
                }

                // To Row
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)
                ) {
                    Text(
                        text = stringResource(Res.string.dialog_add_to),
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.width(90.dp)
                    )
                    Box(modifier = Modifier.weight(1f)) {
                        SlingshotTooltipBox(tooltip = stringResource(Res.string.tooltip_select_end_date)) {
                            Text(
                                text = toDate.formatShort(),
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .handCursor()
                                    .clickable { showToDatePicker = true }
                                    .padding(vertical = 4.dp)
                            )
                        }
                    }
                    SlingshotTooltipBox(
                        tooltip = if (isAllDay) "" else stringResource(Res.string.tooltip_select_end_time)
                    ) {
                        Text(
                            text = toDt.formatTime(is24HourTime),
                            color = if (isAllDay) Color.LightGray else MaterialTheme.colorScheme.primary,
                            modifier = Modifier
                                .handCursor(!isAllDay)
                                .clickable(enabled = !isAllDay) { showToTimePicker = true }
                                .padding(vertical = 4.dp, horizontal = 8.dp)
                        )
                    }
                }

                HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp))

                // Repeats Row (hidden when editing an already-recurring event, matching EditDialog.java)
                val hideRecurrenceRow = isEditMode && existingEvent.isRecurring
                if (!hideRecurrenceRow) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)
                    ) {
                        Text(
                            text = stringResource(Res.string.dialog_add_repeats),
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.width(90.dp)
                        )
                        Text(
                            text = EventsQueryEngine.recurrenceLabelForFreq(repeatFreq),
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier
                                .weight(1f)
                                .handCursor()
                                .clickable { showRepeatPicker = true }
                                .padding(vertical = 4.dp)
                        )
                    }
                }

                // Reminder Row
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)
                ) {
                    Text(
                        text = stringResource(Res.string.dialog_add_reminder),
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.width(90.dp)
                    )
                    Text(
                        text = EventsQueryEngine.reminderLabelForMinutes(reminderMinutes),
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .weight(1f)
                            .handCursor()
                            .clickable { showReminderPicker = true }
                            .padding(vertical = 4.dp)
                    )
                }

                // Colour Swatch Row
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)
                ) {
                    Text(
                        text = stringResource(Res.string.dialog_add_colour),
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.width(90.dp)
                    )
                    SlingshotTooltipBox(tooltip = stringResource(Res.string.tooltip_pick_colour)) {
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .background(eventColorArgb.toComposeColor())
                                .border(1.dp, Color.DarkGray)
                                .handCursor()
                                .clickable { showColorPicker = true }
                        )
                    }
                }

                Spacer(Modifier.height(12.dp))

                OutlinedTextField(
                    value = details,
                    onValueChange = { details = it },
                    label = { Text(stringResource(Res.string.dialog_add_event_details)) },
                    minLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }

    // Sub-pickers
    if (showAccountPicker) {
        val enabledOptions = writableEnabledAccounts.map { it.name to it.name }
        ListOptionPickerDialog(
            title = stringResource(Res.string.dialog_add_account),
            options = enabledOptions,
            selectedValue = selectedAccount,
            onOptionSelected = { newAcct ->
                selectedAccount = newAcct
                val newWritable = calendarsByAccount[newAcct].orEmpty().filter { it.canWrite }
                selectedCalendarId = newWritable.firstOrNull { it.isPrimary }?.id
                    ?: newWritable.firstOrNull()?.id
                    ?: newAcct
            },
            onDismiss = { showAccountPicker = false }
        )
    }

    if (showCalendarPicker) {
        val calOptions = writableCalendarsForAccount.map { it.displayTitle to it.id }
        ListOptionPickerDialog(
            title = stringResource(Res.string.dialog_add_calendar),
            options = calOptions,
            selectedValue = selectedCalendarId,
            onOptionSelected = { selectedCalendarId = it },
            onDismiss = { showCalendarPicker = false }
        )
    }

    if (showRepeatPicker) {
        ListOptionPickerDialog(
            title = stringResource(Res.string.dialog_add_repeats),
            options = EventsQueryEngine.RecurrenceOptions,
            selectedValue = repeatFreq,
            onOptionSelected = { repeatFreq = it },
            onDismiss = { showRepeatPicker = false }
        )
    }

    if (showReminderPicker) {
        ListOptionPickerDialog(
            title = stringResource(Res.string.dialog_add_reminder),
            options = EventsQueryEngine.ReminderOptions,
            selectedValue = reminderMinutes,
            onOptionSelected = { reminderMinutes = it },
            onDismiss = { showReminderPicker = false }
        )
    }

    if (showColorPicker) {
        ColorSwatchPickerDialog(
            colors = ColourPalette.CalendarEventColors,
            selectedColor = eventColorArgb,
            onColorSelected = { eventColorArgb = it },
            onDismiss = { showColorPicker = false }
        )
    }

    if (showFromDatePicker) {
        SlingshotDatePickerModal(
            initialDate = fromDate,
            onDateSelected = { picked ->
                fromEpochDays = picked.toEpochDays()
                if (!toDateModified) {
                    toEpochDays = picked.toEpochDays()
                }
            },
            onDismiss = { showFromDatePicker = false }
        )
    }

    if (showToDatePicker) {
        SlingshotDatePickerModal(
            initialDate = toDate,
            onDateSelected = { picked ->
                toEpochDays = picked.toEpochDays()
                toDateModified = true
            },
            onDismiss = { showToDatePicker = false }
        )
    }

    if (showFromTimePicker) {
        SlingshotTimePickerModal(
            initialHour = fromHour,
            initialMinute = fromMinute,
            is24Hour = is24HourTime,
            onTimeSelected = { h, m ->
                fromHour = h
                fromMinute = m
                if (!toTimeModified) {
                    toHour = (h + 1) % 24
                    toMinute = m
                    if (h == 23 && !toDateModified) {
                        toEpochDays = fromEpochDays + 1L
                    }
                }
            },
            onDismiss = { showFromTimePicker = false }
        )
    }

    if (showToTimePicker) {
        SlingshotTimePickerModal(
            initialHour = toHour,
            initialMinute = toMinute,
            is24Hour = is24HourTime,
            onTimeSelected = { h, m ->
                toHour = h
                toMinute = m
                toTimeModified = true
            },
            onDismiss = { showToTimePicker = false }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SlingshotDatePickerModal(
    initialDate: SimpleDate,
    onDateSelected: (SimpleDate) -> Unit,
    onDismiss: () -> Unit
) {
    // Material3 DatePicker uses UTC midnight millis
    val initialUtcMs = initialDate.toEpochDays() * SimpleDate.DAY_IN_MS
    val state = rememberDatePickerState(initialSelectedDateMillis = initialUtcMs)

    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                onClick = {
                    val millis = state.selectedDateMillis
                    if (millis != null) {
                        val epochDays = kotlin.math.floor(millis.toDouble() / SimpleDate.DAY_IN_MS.toDouble()).toLong()
                        onDateSelected(SimpleDate.fromEpochDays(epochDays))
                    }
                    onDismiss()
                },
                modifier = Modifier.handCursor()
            ) {
                Text(stringResource(Res.string.dialog_ok))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.handCursor()) {
                Text(stringResource(Res.string.dialog_cancel))
            }
        }
    ) {
        DatePicker(state = state)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SlingshotTimePickerModal(
    initialHour: Int,
    initialMinute: Int,
    is24Hour: Boolean,
    onTimeSelected: (Int, Int) -> Unit,
    onDismiss: () -> Unit
) {
    val state = rememberTimePickerState(
        initialHour = initialHour.coerceIn(0, 23),
        initialMinute = initialMinute.coerceIn(0, 59),
        is24Hour = is24Hour
    )
    AlertDialog(
        onDismissRequest = onDismiss,
        text = {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxWidth()) {
                TimePicker(state = state)
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onTimeSelected(state.hour, state.minute)
                    onDismiss()
                },
                modifier = Modifier.handCursor()
            ) {
                Text(stringResource(Res.string.dialog_ok))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.handCursor()) {
                Text(stringResource(Res.string.dialog_cancel))
            }
        }
    )
}
