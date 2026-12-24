/*
 * Slingshot Organizer
 * Copyright (C) 2021-2026 Slingshot Collective
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.slingshot.planner.shared.platform

import android.Manifest
import android.accounts.Account
import android.accounts.AccountManager
import android.content.ContentResolver
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.database.Cursor
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.CalendarContract
import android.provider.CalendarContract.Calendars
import android.provider.CalendarContract.Colors
import android.provider.CalendarContract.Events
import android.provider.CalendarContract.Instances
import android.provider.CalendarContract.Reminders
import android.util.Log
import androidx.core.content.ContextCompat
import com.google.android.gms.common.AccountPicker
import com.slingshot.planner.shared.data.ColourPalette
import com.slingshot.planner.shared.data.LegacyV1MigrationParser
import com.slingshot.planner.shared.model.CalendarAccount
import com.slingshot.planner.shared.model.CalendarEntry
import com.slingshot.planner.shared.model.CalendarEvent
import com.slingshot.planner.shared.model.SimpleDate
import com.slingshot.planner.shared.model.SimpleDateTime
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.Calendar
import java.util.GregorianCalendar
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Android calendar sync & CRUD service backed by Android's native [CalendarContract] provider
 * and system Google Calendar Sync Adapter.
 *
 * Benefits over direct `GoogleAccountCredential` OAuth REST calls:
 * - Works seamlessly across Debug APKs, Play Store AABs, sideloaded builds, and offline mode
 *   without failing on unregistered debug keystore SHA-1 OAuth client checks.
 * - Live [ContentObserver] updates accounts, calendars, and events automatically in real time
 *   without ever requiring an app close/restart when adding an account for the first time.
 * - Preserves existing Slingshot SharedPreferences keys (`settings_account_*`, `settings_calendar_*`).
 */
class AndroidGoogleCalendarService(
    private val appContext: Context,
    private val prefs: SharedPreferences
) : CalendarSyncService {

    data class OAuthConsentRequest(val accountName: String, val intent: Intent)

    private data class ProviderCalendarMeta(
        val providerId: Long,
        val id: String,
        val accountName: String,
        val accountType: String,
        val summary: String,
        val internalName: String,
        val ownerAccount: String,
        val syncId: String,
        val isPrimary: Boolean,
        val canWrite: Boolean,
        val visibleByDefault: Boolean
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val refreshMutex = Mutex()
    private val initialized = AtomicBoolean(false)
    private val initialPermissionPromptSent = AtomicBoolean(false)

    private val providerCalendarsById = ConcurrentHashMap<String, ProviderCalendarMeta>()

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

    private val _permissionRequests = Channel<Array<String>>(Channel.BUFFERED)
    val permissionRequests: Flow<Array<String>> = _permissionRequests.receiveAsFlow()

    private val _accountPickerRequests = Channel<Intent>(Channel.BUFFERED)
    val accountPickerRequests: Flow<Intent> = _accountPickerRequests.receiveAsFlow()

    private val _oauthConsentRequests = Channel<OAuthConsentRequest>(Channel.BUFFERED)
    val oauthConsentRequests: Flow<OAuthConsentRequest> = _oauthConsentRequests.receiveAsFlow()

    @Volatile
    private var contentObserverRegistered = false
    private var observerDebounceJob: Job? = null

    @Volatile
    private var pendingAfterPermissionAction: (suspend () -> Unit)? = null

    private val calendarContentObserver = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) {
            onChange(selfChange, null)
        }

        override fun onChange(selfChange: Boolean, uri: Uri?) {
            observerDebounceJob?.cancel()
            observerDebounceJob = scope.launch {
                delay(350L)
                if (hasCalendarReadPermission()) {
                    reloadFromCalendarProvider()
                }
            }
        }
    }

    override fun initialize() {
        if (!initialized.compareAndSet(false, true)) {
            onAppResumed()
            return
        }
        publishKnownAccountsImmediately()
        scope.launch {
            if (!hasRequiredPermissions()) {
                if (initialPermissionPromptSent.compareAndSet(false, true)) {
                    _permissionRequests.trySend(REQUIRED_PERMISSIONS)
                }
                return@launch
            }
            registerCalendarObserverIfNeeded()
            reloadFromCalendarProvider()
        }
    }

    /**
     * Called when the hosting Activity resumes (e.g. after returning from Android system
     * Settings, Account sign-in wizard, or permission screen) so new accounts/calendars
     * appear automatically without restarting the app.
     */
    fun onAppResumed() {
        scope.launch {
            if (hasCalendarReadPermission()) {
                registerCalendarObserverIfNeeded()
                reloadFromCalendarProvider()
            } else {
                publishKnownAccountsImmediately()
            }
        }
    }

    fun launchAccountPicker() {
        val intent = try {
            AccountPicker.newChooseAccountIntent(
                AccountPicker.AccountChooserOptions.Builder()
                    .setAllowableAccountsTypes(listOf(GOOGLE_ACCOUNT_TYPE))
                    .build()
            )
        } catch (_: Exception) {
            @Suppress("DEPRECATION")
            AccountManager.newChooseAccountIntent(
                null,
                null,
                arrayOf(GOOGLE_ACCOUNT_TYPE),
                null,
                null,
                null,
                null
            )
        }
        _accountPickerRequests.trySend(intent)
    }

    fun onAccountPicked(accountName: String?) {
        if (accountName.isNullOrBlank()) {
            onAppResumed()
            return
        }
        val cleanName = accountName.trim()
        val known = prefs.getStringSet(KEY_KNOWN_ACCOUNTS, emptySet()).orEmpty().toMutableSet()
        known.add(cleanName)
        // Use commit() on a new Set copy so SharedPreferences persists immediately and reliably
        prefs.edit()
            .putStringSet(KEY_KNOWN_ACCOUNTS, HashSet(known))
            .putBoolean(AndroidPlatformStorage.PREFIX_ACCOUNT + cleanName, true)
            .apply()

        // Immediately reflect the newly picked account in UI state (zero wait / no restart needed)
        val existing = _accounts.value.toMutableList()
        val idx = existing.indexOfFirst { it.name.equals(cleanName, ignoreCase = true) }
        if (idx >= 0) {
            existing[idx] = existing[idx].copy(enabled = true)
        } else {
            existing.add(CalendarAccount(name = cleanName, enabled = true))
        }
        _accounts.value = existing

        scope.launch {
            if (!hasRequiredPermissions()) {
                pendingAfterPermissionAction = {
                    syncAndAwaitNewlyPickedAccount(cleanName)
                }
                _permissionRequests.trySend(REQUIRED_PERMISSIONS)
                return@launch
            }
            syncAndAwaitNewlyPickedAccount(cleanName)
        }
    }

    fun onPermissionsResult(granted: Boolean) {
        scope.launch {
            if (granted || hasCalendarReadPermission()) {
                registerCalendarObserverIfNeeded()
                reloadFromCalendarProvider()
                val action = pendingAfterPermissionAction
                pendingAfterPermissionAction = null
                action?.invoke()
            } else {
                pendingAfterPermissionAction = null
                _messages.tryEmit("Calendar permission is required to sync and save events.")
            }
        }
    }

    fun onOAuthResult(accountName: String, granted: Boolean) {
        if (!granted && accountName.isNotBlank()) {
            prefs.edit().putBoolean(AndroidPlatformStorage.PREFIX_ACCOUNT + accountName, false).apply()
        }
        refreshAccountsAndCalendars()
    }

    override fun requestSync() {
        scope.launch {
            if (!hasRequiredPermissions()) {
                pendingAfterPermissionAction = { performManualSync(triggerPickerIfNoAccounts = true) }
                _permissionRequests.trySend(REQUIRED_PERMISSIONS)
                return@launch
            }
            performManualSync(triggerPickerIfNoAccounts = true)
        }
    }

    override fun refreshAccountsAndCalendars() {
        scope.launch {
            if (!hasCalendarReadPermission()) {
                _permissionRequests.trySend(REQUIRED_PERMISSIONS)
                return@launch
            }
            registerCalendarObserverIfNeeded()
            reloadFromCalendarProvider()
        }
    }

    override fun setAccountEnabled(accountName: String, enabled: Boolean) {
        prefs.edit().putBoolean(AndroidPlatformStorage.PREFIX_ACCOUNT + accountName, enabled).apply()
        _accounts.value = _accounts.value.map {
            if (it.name == accountName) it.copy(enabled = enabled) else it
        }
        scope.launch {
            if (enabled) {
                requestSystemCalendarSync(accountName, GOOGLE_ACCOUNT_TYPE)
            }
            if (hasCalendarReadPermission()) {
                reloadFromCalendarProvider()
            }
        }
    }

    override fun setCalendarSelected(accountName: String, calendarId: String, selected: Boolean) {
        val meta = providerCalendarsById[calendarId]
        val editor = prefs.edit()
        editor.putBoolean("${AndroidPlatformStorage.PREFIX_CALENDAR}${accountName}_$calendarId", selected)
        if (meta != null) {
            for (legacyKeyId in legacyCandidateCalendarIds(meta)) {
                editor.putBoolean("${AndroidPlatformStorage.PREFIX_CALENDAR}${accountName}_$legacyKeyId", selected)
            }
        }
        editor.apply()

        val updated = _calendarsByAccount.value.toMutableMap()
        updated[accountName] = updated[accountName].orEmpty().map {
            if (it.id == calendarId) it.copy(selected = selected) else it
        }
        _calendarsByAccount.value = updated

        scope.launch {
            if (selected) {
                requestSystemCalendarSync(accountName, meta?.accountType ?: GOOGLE_ACCOUNT_TYPE)
            }
            if (hasCalendarReadPermission()) {
                reloadFromCalendarProvider()
            }
        }
    }

    override fun addEvent(event: CalendarEvent) {
        scope.launch {
            if (!hasRequiredPermissions()) {
                pendingAfterPermissionAction = { addEventInternal(event) }
                _permissionRequests.trySend(REQUIRED_PERMISSIONS)
                return@launch
            }
            addEventInternal(event)
        }
    }

    override fun editEvent(event: CalendarEvent) {
        scope.launch {
            if (!hasRequiredPermissions()) {
                pendingAfterPermissionAction = { editEventInternal(event) }
                _permissionRequests.trySend(REQUIRED_PERMISSIONS)
                return@launch
            }
            editEventInternal(event)
        }
    }

    override fun deleteEvent(event: CalendarEvent, deleteAllRecurring: Boolean) {
        scope.launch {
            if (!hasRequiredPermissions()) {
                pendingAfterPermissionAction = { deleteEventInternal(event, deleteAllRecurring) }
                _permissionRequests.trySend(REQUIRED_PERMISSIONS)
                return@launch
            }
            deleteEventInternal(event, deleteAllRecurring)
        }
    }

    private suspend fun syncAndAwaitNewlyPickedAccount(accountName: String) {
        _isSyncing.value = true
        try {
            registerCalendarObserverIfNeeded()
            requestSystemCalendarSync(accountName, GOOGLE_ACCOUNT_TYPE)
            reloadFromCalendarProvider()

            // If this Google account was just signed into on the device, Google Calendar Sync Adapter
            // may take a few seconds to create its initial CalendarContract rows. Poll briefly so
            // calendars & events appear automatically without the user needing to tap refresh or restart.
            var attempts = 0
            while (attempts < 6 && _calendarsByAccount.value[accountName].isNullOrEmpty()) {
                delay(1000L)
                reloadFromCalendarProvider()
                attempts++
            }
        } finally {
            _isSyncing.value = false
        }
    }

    private suspend fun performManualSync(triggerPickerIfNoAccounts: Boolean) {
        registerCalendarObserverIfNeeded()
        reloadFromCalendarProvider()
        if (_accounts.value.isEmpty()) {
            if (triggerPickerIfNoAccounts) {
                launchAccountPicker()
            }
            return
        }

        _isSyncing.value = true
        try {
            val enabledNames = _accounts.value.filter { it.enabled }.map { it.name }.toSet()
            val typesByAccount = LinkedHashMap<String, String>()
            for (meta in providerCalendarsById.values) {
                if (meta.accountName in enabledNames) {
                    typesByAccount.putIfAbsent(meta.accountName, meta.accountType)
                }
            }
            for (name in enabledNames) {
                val acctType = typesByAccount[name] ?: GOOGLE_ACCOUNT_TYPE
                requestSystemCalendarSync(name, acctType)
            }
            // Give the expedited sync adapter a brief moment, then refresh immediately
            // (any subsequent remote changes will also arrive automatically via ContentObserver).
            delay(500L)
            reloadFromCalendarProvider()
        } finally {
            _isSyncing.value = false
        }
    }

    private suspend fun addEventInternal(event: CalendarEvent) {
        _isSyncing.value = true
        try {
            if (providerCalendarsById.isEmpty()) {
                reloadFromCalendarProvider()
            }
            var targetCal = resolveTargetCalendar(event.accountName, event.calendarId)
            if (targetCal == null && event.accountName.isNotBlank()) {
                // Newly added account may still be initializing its CalendarContract rows
                requestSystemCalendarSync(event.accountName, GOOGLE_ACCOUNT_TYPE)
                for (attempt in 0 until 4) {
                    delay(750L)
                    reloadFromCalendarProvider()
                    targetCal = resolveTargetCalendar(event.accountName, event.calendarId)
                    if (targetCal != null) break
                }
            }

            if (targetCal == null) {
                _messages.tryEmit(
                    "No synced calendar found for ${event.accountName.ifBlank { "this account" }}. " +
                        "Please ensure Calendar sync is enabled in Android Settings > Accounts."
                )
                return
            }
            if (!targetCal.canWrite) {
                _messages.tryEmit("Event NOT added: you are not allowed to add events to this calendar")
                return
            }

            val validColorKeys = queryValidEventColorKeys(targetCal.accountName, targetCal.accountType)
            val values = buildEventContentValues(
                event = event,
                calendarProviderId = targetCal.providerId,
                allowRecurrence = true,
                validColorKeys = validColorKeys,
                isUpdate = false
            )

            val resolver = appContext.contentResolver
            val insertedUri = resolver.insert(Events.CONTENT_URI, values)
                ?: throw IllegalStateException("Calendar provider returned null URI on insert")
            val newEventId = ContentUris.parseId(insertedUri)

            if (event.reminderMinutes >= 0 && newEventId > 0L) {
                insertEventReminder(resolver, newEventId, event.reminderMinutes)
            }

            reloadFromCalendarProvider()
            requestSystemCalendarSync(targetCal.accountName, targetCal.accountType)
        } catch (secEx: SecurityException) {
            Log.e(TAG, "SecurityException adding event", secEx)
            _permissionRequests.trySend(REQUIRED_PERMISSIONS)
        } catch (e: Exception) {
            Log.e(TAG, "Error adding event", e)
            val detail = unwrapErrorMessage(e)
            val msg = if (detail.contains("403") || detail.contains("Forbidden", ignoreCase = true)) {
                "Event NOT added: you are not allowed to add events to this calendar"
            } else {
                "Sync error adding event: $detail"
            }
            _messages.tryEmit(msg)
        } finally {
            _isSyncing.value = false
        }
    }

    private suspend fun editEventInternal(event: CalendarEvent) {
        if (event.id.isBlank()) {
            _messages.tryEmit("Unable to edit event: missing event ID")
            return
        }
        _isSyncing.value = true
        try {
            if (providerCalendarsById.isEmpty()) {
                reloadFromCalendarProvider()
            }
            val targetCal = resolveTargetCalendar(event.accountName, event.calendarId)
            if (targetCal != null && !targetCal.canWrite) {
                _messages.tryEmit("Changes NOT saved: you are not allowed to edit this event")
                return
            }

            val acctName = targetCal?.accountName ?: event.accountName
            val acctType = targetCal?.accountType ?: GOOGLE_ACCOUNT_TYPE
            val validColorKeys = queryValidEventColorKeys(acctName, acctType)
            val resolver = appContext.contentResolver

            val (masterId, rawInstanceBeginMs) = parseCompositeEventId(event.id)
            if (masterId <= 0L) {
                _messages.tryEmit("Unable to edit event: invalid event ID")
                return
            }

            if (rawInstanceBeginMs != null) {
                // Single-occurrence edit of a recurring series via CONTENT_EXCEPTION_URI
                val exceptionValues = buildEventContentValues(
                    event = event.copy(recurrenceFreq = "NONE"),
                    calendarProviderId = null,
                    allowRecurrence = false,
                    validColorKeys = emptySet(),
                    isUpdate = false
                ).apply {
                    put(Events.ORIGINAL_INSTANCE_TIME, rawInstanceBeginMs)
                    put(Events.STATUS, Events.STATUS_CONFIRMED)
                }
                val exceptionUri = Uri.withAppendedPath(Events.CONTENT_EXCEPTION_URI, masterId.toString())
                val createdUri = resolver.insert(exceptionUri, exceptionValues)
                val exceptionEventId = createdUri?.let { runCatching { ContentUris.parseId(it) }.getOrNull() } ?: -1L
                if (exceptionEventId > 0L) {
                    applyColorAndRemindersAfterWrite(
                        resolver = resolver,
                        eventId = exceptionEventId,
                        colorId = event.colorId,
                        validColorKeys = validColorKeys,
                        reminderMinutes = event.reminderMinutes
                    )
                }
            } else {
                // Direct update on standalone event or existing exception row
                val isExistingException = !event.recurringEventId.isNullOrBlank()
                val values = buildEventContentValues(
                    event = event,
                    calendarProviderId = null,
                    allowRecurrence = !isExistingException,
                    validColorKeys = validColorKeys,
                    isUpdate = true
                )
                val updateUri = ContentUris.withAppendedId(Events.CONTENT_URI, masterId)
                resolver.update(updateUri, values, null, null)
                replaceEventReminders(resolver, masterId, event.reminderMinutes)
            }

            reloadFromCalendarProvider()
            if (acctName.isNotBlank()) {
                requestSystemCalendarSync(acctName, acctType)
            }
        } catch (secEx: SecurityException) {
            Log.e(TAG, "SecurityException editing event", secEx)
            _permissionRequests.trySend(REQUIRED_PERMISSIONS)
        } catch (e: Exception) {
            Log.e(TAG, "Error editing event", e)
            val detail = unwrapErrorMessage(e)
            val msg = if (detail.contains("403") || detail.contains("Forbidden", ignoreCase = true)) {
                "Changes NOT saved: you are not allowed to edit this event"
            } else {
                "Sync error editing event: $detail"
            }
            _messages.tryEmit(msg)
        } finally {
            _isSyncing.value = false
        }
    }

    private suspend fun deleteEventInternal(event: CalendarEvent, deleteAllRecurring: Boolean) {
        if (event.id.isBlank()) return
        _isSyncing.value = true
        try {
            val resolver = appContext.contentResolver
            val (parsedId, rawInstanceBeginMs) = parseCompositeEventId(event.id)
            val recurringMasterId = event.recurringEventId?.toLongOrNull()

            if (deleteAllRecurring && recurringMasterId != null && recurringMasterId > 0L) {
                // Delete master recurring event (CalendarProvider2 automatically removes its exceptions)
                resolver.delete(ContentUris.withAppendedId(Events.CONTENT_URI, recurringMasterId), null, null)
            } else if (!deleteAllRecurring && rawInstanceBeginMs != null && parsedId > 0L) {
                // Cancel just this single occurrence of a recurring series
                val cancelValues = ContentValues().apply {
                    put(Events.ORIGINAL_INSTANCE_TIME, rawInstanceBeginMs)
                    put(Events.STATUS, Events.STATUS_CANCELED)
                }
                val exceptionUri = Uri.withAppendedPath(Events.CONTENT_EXCEPTION_URI, parsedId.toString())
                resolver.insert(exceptionUri, cancelValues)
            } else if (!deleteAllRecurring && recurringMasterId != null && parsedId > 0L && parsedId != recurringMasterId) {
                // Cancel an already-materialized exception occurrence row so the original occurrence doesn't reappear
                val cancelValues = ContentValues().apply {
                    put(Events.STATUS, Events.STATUS_CANCELED)
                }
                resolver.update(ContentUris.withAppendedId(Events.CONTENT_URI, parsedId), cancelValues, null, null)
            } else if (parsedId > 0L) {
                resolver.delete(ContentUris.withAppendedId(Events.CONTENT_URI, parsedId), null, null)
            }

            val targetCal = resolveTargetCalendar(event.accountName, event.calendarId)
            reloadFromCalendarProvider()
            val acctName = targetCal?.accountName ?: event.accountName
            val acctType = targetCal?.accountType ?: GOOGLE_ACCOUNT_TYPE
            if (acctName.isNotBlank()) {
                requestSystemCalendarSync(acctName, acctType)
            }
        } catch (secEx: SecurityException) {
            Log.e(TAG, "SecurityException deleting event", secEx)
            _permissionRequests.trySend(REQUIRED_PERMISSIONS)
        } catch (e: Exception) {
            Log.e(TAG, "Error deleting event", e)
            val detail = unwrapErrorMessage(e)
            val msg = if (detail.contains("403") || detail.contains("Forbidden", ignoreCase = true)) {
                "Event NOT deleted: you are not allowed to delete this event"
            } else {
                "Sync error deleting event: $detail"
            }
            _messages.tryEmit(msg)
        } finally {
            _isSyncing.value = false
        }
    }

    private suspend fun reloadFromCalendarProvider() {
        refreshMutex.withLock {
            if (!hasCalendarReadPermission()) return

            val providerCalendars = queryProviderCalendars()
            providerCalendarsById.clear()
            for (meta in providerCalendars) {
                providerCalendarsById[meta.id] = meta
            }

            if (providerCalendars.isNotEmpty() && hasRequiredPermissions()) {
                migrateLegacyV1UnsyncedEventsIfNeeded()
            }

            val accountNames = LinkedHashSet<String>()
            // 1. Google accounts from CalendarContract first
            providerCalendars
                .filter { it.accountType == GOOGLE_ACCOUNT_TYPE && it.accountName.isNotBlank() }
                .forEach { accountNames.add(it.accountName) }
            // 2. Persisted / explicitly picked Google accounts
            discoverKnownAccountNames().forEach { accountNames.add(it) }
            // 3. Any other synced calendar accounts (e.g. DAVx5 / Nextcloud / Exchange)
            providerCalendars
                .filter { it.accountName.isNotBlank() }
                .forEach { accountNames.add(it.accountName) }

            if (accountNames.isNotEmpty()) {
                val persistedSet = prefs.getStringSet(KEY_KNOWN_ACCOUNTS, emptySet()).orEmpty()
                val googleNames = providerCalendars
                    .filter { it.accountType == GOOGLE_ACCOUNT_TYPE && it.accountName.isNotBlank() }
                    .map { it.accountName }
                    .toSet()
                if (!persistedSet.containsAll(googleNames)) {
                    prefs.edit()
                        .putStringSet(KEY_KNOWN_ACCOUNTS, HashSet(persistedSet + googleNames))
                        .apply()
                }
            }

            val accountsList = accountNames.map { name ->
                CalendarAccount(
                    name = name,
                    enabled = readBooleanPrefSafe(AndroidPlatformStorage.PREFIX_ACCOUNT + name, true)
                )
            }
            _accounts.value = accountsList

            val groupedByAccount = providerCalendars.groupBy { it.accountName }
            val calendarsMap = LinkedHashMap<String, List<CalendarEntry>>()
            for (acct in accountNames) {
                val metas = groupedByAccount[acct].orEmpty()
                    .sortedWith(compareByDescending<ProviderCalendarMeta> { it.isPrimary }.thenBy { it.summary.lowercase() })
                calendarsMap[acct] = metas.map { meta ->
                    CalendarEntry(
                        id = meta.id,
                        accountName = acct,
                        summary = meta.summary,
                        isPrimary = meta.isPrimary,
                        canWrite = meta.canWrite,
                        selected = isCalendarSelectedInPrefs(meta)
                    )
                }
            }
            _calendarsByAccount.value = calendarsMap

            val enabledAccounts = accountsList.filter { it.enabled }.map { it.name }.toSet()
            val selectedProviderCalIds = calendarsMap
                .filterKeys { it in enabledAccounts }
                .values
                .flatten()
                .filter { it.selected }
                .mapNotNull { it.id.toLongOrNull() }
                .toSet()

            _events.value = if (selectedProviderCalIds.isEmpty()) {
                emptyList()
            } else {
                queryProviderEvents(selectedProviderCalIds)
            }
        }
    }

    private fun queryProviderCalendars(): List<ProviderCalendarMeta> {
        val result = mutableListOf<ProviderCalendarMeta>()
        val projection = arrayOf(
            Calendars._ID,
            Calendars.ACCOUNT_NAME,
            Calendars.ACCOUNT_TYPE,
            Calendars.CALENDAR_DISPLAY_NAME,
            Calendars.NAME,
            Calendars.OWNER_ACCOUNT,
            Calendars._SYNC_ID,
            Calendars.CALENDAR_ACCESS_LEVEL,
            Calendars.IS_PRIMARY,
            Calendars.VISIBLE
        )
        try {
            appContext.contentResolver.query(
                Calendars.CONTENT_URI,
                projection,
                null,
                null,
                null
            )?.use { cursor ->
                val idxId = cursor.getColumnIndex(Calendars._ID)
                val idxAccountName = cursor.getColumnIndex(Calendars.ACCOUNT_NAME)
                val idxAccountType = cursor.getColumnIndex(Calendars.ACCOUNT_TYPE)
                val idxDisplayName = cursor.getColumnIndex(Calendars.CALENDAR_DISPLAY_NAME)
                val idxName = cursor.getColumnIndex(Calendars.NAME)
                val idxOwner = cursor.getColumnIndex(Calendars.OWNER_ACCOUNT)
                val idxSyncId = cursor.getColumnIndex(Calendars._SYNC_ID)
                val idxAccess = cursor.getColumnIndex(Calendars.CALENDAR_ACCESS_LEVEL)
                val idxPrimary = cursor.getColumnIndex(Calendars.IS_PRIMARY)
                val idxVisible = cursor.getColumnIndex(Calendars.VISIBLE)

                while (cursor.moveToNext()) {
                    val providerId = cursor.getLongOrDefault(idxId, -1L)
                    if (providerId <= 0L) continue
                    val accountName = cursor.getStringOrEmpty(idxAccountName).trim()
                    if (accountName.isBlank()) continue
                    val accountType = cursor.getStringOrEmpty(idxAccountType).trim()
                    val displayName = cursor.getStringOrEmpty(idxDisplayName).trim()
                    val internalName = cursor.getStringOrEmpty(idxName).trim()
                    val ownerAccount = cursor.getStringOrEmpty(idxOwner).trim()
                    val syncId = cursor.getStringOrEmpty(idxSyncId).trim()
                    val accessLevel = cursor.getIntOrDefault(idxAccess, 0)
                    val hasExplicitPrimary = idxPrimary >= 0 && !cursor.isNull(idxPrimary)
                    val isPrimaryFlag = hasExplicitPrimary && cursor.getInt(idxPrimary) != 0
                    val isPrimary = isPrimaryFlag ||
                        ownerAccount.equals(accountName, ignoreCase = true) ||
                        displayName.equals(accountName, ignoreCase = true)
                    val canWrite = accessLevel >= Calendars.CAL_ACCESS_CONTRIBUTOR
                    val visible = cursor.getIntOrDefault(idxVisible, 1) != 0

                    val summary = displayName
                        .ifBlank { internalName }
                        .ifBlank { ownerAccount }
                        .ifBlank { accountName }

                    result.add(
                        ProviderCalendarMeta(
                            providerId = providerId,
                            id = providerId.toString(),
                            accountName = accountName,
                            accountType = accountType,
                            summary = summary,
                            internalName = internalName,
                            ownerAccount = ownerAccount,
                            syncId = syncId,
                            isPrimary = isPrimary,
                            canWrite = canWrite,
                            visibleByDefault = visible
                        )
                    )
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error querying CalendarContract.Calendars", e)
        }
        return result
    }

    private fun queryProviderEvents(selectedCalendarIds: Set<Long>): List<CalendarEvent> {
        val currentYear = PlatformTime.today().year
        val startEpoch = PlatformTime.localDateTimeToEpochMs(
            SimpleDateTime(SimpleDate(currentYear - 1, 1, 1), 0, 0, 0)
        )
        val endEpoch = PlatformTime.localDateTimeToEpochMs(
            SimpleDateTime(SimpleDate(currentYear + 2, 1, 1), 0, 0, 0)
        )

        val builder = Instances.CONTENT_URI.buildUpon()
        ContentUris.appendId(builder, startEpoch)
        ContentUris.appendId(builder, endEpoch)

        val projection = arrayOf(
            Instances.EVENT_ID,
            Instances.CALENDAR_ID,
            Instances.TITLE,
            Instances.DESCRIPTION,
            Instances.BEGIN,
            Instances.END,
            Instances.ALL_DAY,
            Instances.EVENT_COLOR_KEY,
            Instances.EVENT_COLOR,
            Instances.RRULE,
            Instances.ORIGINAL_ID,
            Instances.HAS_ALARM,
            Instances.ORGANIZER,
            Instances.GUESTS_CAN_MODIFY,
            Instances.STATUS
        )

        data class RawInstanceRow(
            val eventId: Long,
            val calendarId: Long,
            val title: String,
            val description: String,
            val rawBeginMs: Long,
            val rawEndMs: Long,
            val providerIsAllDay: Boolean,
            val colorId: String?,
            val rrule: String?,
            val originalId: String?,
            val hasAlarm: Boolean,
            val organizer: String,
            val guestsCanModify: Boolean
        )

        val rawRows = mutableListOf<RawInstanceRow>()
        val alarmEventIds = LinkedHashSet<Long>()

        try {
            val selection = "${Instances.CALENDAR_ID} IN (${selectedCalendarIds.joinToString(",")})"
            appContext.contentResolver.query(
                builder.build(),
                projection,
                selection,
                null,
                "${Instances.BEGIN} ASC"
            )?.use { cursor ->
                val idxEventId = cursor.getColumnIndex(Instances.EVENT_ID)
                val idxCalId = cursor.getColumnIndex(Instances.CALENDAR_ID)
                val idxTitle = cursor.getColumnIndex(Instances.TITLE)
                val idxDesc = cursor.getColumnIndex(Instances.DESCRIPTION)
                val idxBegin = cursor.getColumnIndex(Instances.BEGIN)
                val idxEnd = cursor.getColumnIndex(Instances.END)
                val idxAllDay = cursor.getColumnIndex(Instances.ALL_DAY)
                val idxColorKey = cursor.getColumnIndex(Instances.EVENT_COLOR_KEY)
                val idxEventColor = cursor.getColumnIndex(Instances.EVENT_COLOR)
                val idxRrule = cursor.getColumnIndex(Instances.RRULE)
                val idxOriginalId = cursor.getColumnIndex(Instances.ORIGINAL_ID)
                val idxHasAlarm = cursor.getColumnIndex(Instances.HAS_ALARM)
                val idxOrganizer = cursor.getColumnIndex(Instances.ORGANIZER)
                val idxGuestsCanModify = cursor.getColumnIndex(Instances.GUESTS_CAN_MODIFY)
                val idxStatus = cursor.getColumnIndex(Instances.STATUS)

                while (cursor.moveToNext()) {
                    val status = cursor.getIntOrDefault(idxStatus, Events.STATUS_CONFIRMED)
                    if (status == Events.STATUS_CANCELED) continue

                    val calId = cursor.getLongOrDefault(idxCalId, -1L)
                    if (calId !in selectedCalendarIds) continue
                    val eventId = cursor.getLongOrDefault(idxEventId, -1L)
                    if (eventId <= 0L) continue

                    val rawBegin = cursor.getLongOrDefault(idxBegin, 0L)
                    val rawEnd = cursor.getLongOrDefault(idxEnd, rawBegin + 3_600_000L)
                    val providerIsAllDay = cursor.getIntOrDefault(idxAllDay, 0) != 0

                    val colorKey = cursor.getStringOrEmpty(idxColorKey).trim()
                    val resolvedColorId: String? = when {
                        colorKey.toIntOrNull() in 1..11 -> colorKey
                        idxEventColor >= 0 && !cursor.isNull(idxEventColor) -> {
                            val mapped = ColourPalette.colorIdForEventColor(cursor.getInt(idxEventColor))
                            if (mapped != "0") mapped else null
                        }
                        else -> null
                    }

                    val rrule = cursor.getStringOrEmpty(idxRrule).trim().ifBlank { null }
                    val originalId = cursor.getStringOrEmpty(idxOriginalId).trim().ifBlank { null }
                    val hasAlarm = cursor.getIntOrDefault(idxHasAlarm, 0) != 0
                    if (hasAlarm) {
                        alarmEventIds.add(eventId)
                    }

                    rawRows.add(
                        RawInstanceRow(
                            eventId = eventId,
                            calendarId = calId,
                            title = cleanLegacySummary(cursor.getStringOrEmpty(idxTitle)),
                            description = cursor.getStringOrEmpty(idxDesc),
                            rawBeginMs = rawBegin,
                            rawEndMs = rawEnd,
                            providerIsAllDay = providerIsAllDay,
                            colorId = resolvedColorId,
                            rrule = rrule,
                            originalId = originalId,
                            hasAlarm = hasAlarm,
                            organizer = cursor.getStringOrEmpty(idxOrganizer).trim(),
                            guestsCanModify = cursor.getIntOrDefault(idxGuestsCanModify, 0) != 0
                        )
                    )
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error querying CalendarContract.Instances", e)
        }

        val remindersByEventId = queryRemindersByEventIds(alarmEventIds)

        val mappedEvents = ArrayList<CalendarEvent>(rawRows.size)
        for (row in rawRows) {
            val meta = providerCalendarsById[row.calendarId.toString()]
            val accountName = meta?.accountName.orEmpty()
            val calCanWrite = meta?.canWrite ?: true

            val (startMs, endMs, effectiveIsAllDay) = if (row.providerIsAllDay) {
                val startDate = utcMsToSimpleDate(row.rawBeginMs)
                // CalendarContract all-day END is exclusive UTC midnight of (endDate + 1 day)
                val inclusiveEndUtc = (row.rawEndMs - 1_000L).coerceAtLeast(row.rawBeginMs)
                val endDate = utcMsToSimpleDate(inclusiveEndUtc).let {
                    if (it < startDate) startDate else it
                }
                val localStart = PlatformTime.localDateTimeToEpochMs(SimpleDateTime(startDate, 0, 0, 0))
                val localEnd = PlatformTime.localDateTimeToEpochMs(SimpleDateTime(endDate, 23, 59, 59))
                Triple(localStart, localEnd, true)
            } else {
                val endSafe = if (row.rawEndMs < row.rawBeginMs) row.rawBeginMs else row.rawEndMs
                val legacyAllDay = LegacyV1MigrationParser.isLegacy1xTimedAllDay(row.rawBeginMs, endSafe)
                Triple(row.rawBeginMs, endSafe, legacyAllDay)
            }

            val freq = row.rrule
                ?.substringAfter("FREQ=", "")
                ?.substringBefore(';')
                ?.trim()
                ?.uppercase(Locale.US)
                ?.ifBlank { null }
                ?: "NONE"

            val (compositeId, recurringMasterId) = when {
                !row.originalId.isNullOrBlank() -> row.eventId.toString() to row.originalId
                !row.rrule.isNullOrBlank() -> "${row.eventId}_${row.rawBeginMs}" to row.eventId.toString()
                else -> row.eventId.toString() to null
            }

            val isSelfOrganizer = row.organizer.isBlank() ||
                row.organizer.equals(accountName, ignoreCase = true) ||
                (meta != null && row.organizer.equals(meta.ownerAccount, ignoreCase = true))

            val reminderMins = if (row.hasAlarm) {
                remindersByEventId[row.eventId] ?: -1
            } else {
                -1
            }

            mappedEvents.add(
                CalendarEvent(
                    id = compositeId,
                    recurringEventId = recurringMasterId,
                    accountName = accountName,
                    calendarId = row.calendarId.toString(),
                    summary = row.title,
                    description = row.description,
                    startEpochMs = startMs,
                    endEpochMs = endMs,
                    isAllDay = effectiveIsAllDay,
                    colorId = row.colorId,
                    recurrenceFreq = freq,
                    reminderMinutes = reminderMins,
                    canModify = calCanWrite && (isSelfOrganizer || row.guestsCanModify)
                )
            )
        }
        mappedEvents.sortBy { it.startEpochMs }
        return mappedEvents
    }

    private fun queryRemindersByEventIds(eventIds: Set<Long>): Map<Long, Int> {
        if (eventIds.isEmpty()) return emptyMap()
        val result = HashMap<Long, Int>()
        val projection = arrayOf(Reminders.EVENT_ID, Reminders.MINUTES, Reminders.METHOD)
        for (chunk in eventIds.chunked(200)) {
            val selection = "${Reminders.EVENT_ID} IN (${chunk.joinToString(",")})"
            try {
                appContext.contentResolver.query(
                    Reminders.CONTENT_URI,
                    projection,
                    selection,
                    null,
                    null
                )?.use { cursor ->
                    val idxEv = cursor.getColumnIndex(Reminders.EVENT_ID)
                    val idxMins = cursor.getColumnIndex(Reminders.MINUTES)
                    val idxMethod = cursor.getColumnIndex(Reminders.METHOD)
                    while (cursor.moveToNext()) {
                        val evId = cursor.getLongOrDefault(idxEv, -1L)
                        if (evId <= 0L) continue
                        val method = cursor.getIntOrDefault(idxMethod, Reminders.METHOD_DEFAULT)
                        if (method != Reminders.METHOD_DEFAULT && method != Reminders.METHOD_ALERT) continue
                        val mins = cursor.getIntOrDefault(idxMins, -1)
                        if (mins >= 0 && !result.containsKey(evId)) {
                            result[evId] = mins
                        }
                    }
                }
            } catch (_: Exception) {
            }
        }
        return result
    }

    private fun queryValidEventColorKeys(accountName: String, accountType: String): Set<String> {
        if (accountName.isBlank()) return emptySet()
        val keys = HashSet<String>()
        try {
            appContext.contentResolver.query(
                Colors.CONTENT_URI,
                arrayOf(Colors.COLOR_KEY),
                "${Colors.ACCOUNT_NAME}=? AND ${Colors.ACCOUNT_TYPE}=? AND ${Colors.COLOR_TYPE}=?",
                arrayOf(accountName, accountType, Colors.TYPE_EVENT.toString()),
                null
            )?.use { cursor ->
                val idxKey = cursor.getColumnIndex(Colors.COLOR_KEY)
                while (cursor.moveToNext()) {
                    val key = cursor.getStringOrEmpty(idxKey).trim()
                    if (key.isNotBlank()) keys.add(key)
                }
            }
        } catch (_: Exception) {
        }
        return keys
    }

    private fun buildEventContentValues(
        event: CalendarEvent,
        calendarProviderId: Long?,
        allowRecurrence: Boolean,
        validColorKeys: Set<String>,
        isUpdate: Boolean
    ): ContentValues {
        val values = ContentValues()
        if (calendarProviderId != null) {
            values.put(Events.CALENDAR_ID, calendarProviderId)
        }
        values.put(Events.TITLE, event.summary)
        values.put(Events.DESCRIPTION, event.description)

        val freq = event.recurrenceFreq.trim().uppercase(Locale.US)
        val hasRecurrence = allowRecurrence && freq.isNotBlank() && freq != "NONE"

        if (event.isAllDay) {
            val startLocal = PlatformTime.epochMsToLocalDateTime(event.startEpochMs)
            val endLocal = PlatformTime.epochMsToLocalDateTime(event.endEpochMs)
            val startDate = startLocal.date
            var endDate = endLocal.date
            if (endDate > startDate && endLocal.hour == 0 && endLocal.minute == 0 && endLocal.second == 0) {
                endDate = endDate.plusDays(-1)
            }
            if (endDate < startDate) {
                endDate = startDate
            }
            val spanDays = ((endDate.toEpochDays() - startDate.toEpochDays()).toInt() + 1).coerceAtLeast(1)
            val startUtcMs = simpleDateToUtcMidnightMs(startDate)
            val exclusiveEndUtcMs = simpleDateToUtcMidnightMs(startDate.plusDays(spanDays))

            values.put(Events.ALL_DAY, 1)
            values.put(Events.EVENT_TIMEZONE, "UTC")
            values.put(Events.DTSTART, startUtcMs)
            if (hasRecurrence) {
                // AOSP CalendarProvider2 requires DURATION and null DTEND whenever RRULE is set
                values.put(Events.RRULE, "FREQ=$freq")
                values.put(Events.DURATION, "P${spanDays}D")
                values.putNull(Events.DTEND)
            } else {
                values.put(Events.DTEND, exclusiveEndUtcMs)
                values.putNull(Events.DURATION)
                if (isUpdate) {
                    values.putNull(Events.RRULE)
                }
            }
        } else {
            val startMs = event.startEpochMs
            val endMs = event.endEpochMs.coerceAtLeast(startMs)
            val tzId = TimeZone.getDefault().id

            values.put(Events.ALL_DAY, 0)
            values.put(Events.EVENT_TIMEZONE, tzId)
            values.put(Events.DTSTART, startMs)
            if (hasRecurrence) {
                val durationSeconds = ((endMs - startMs) / 1_000L).coerceAtLeast(0L)
                values.put(Events.RRULE, "FREQ=$freq")
                values.put(Events.DURATION, "PT${durationSeconds}S")
                values.putNull(Events.DTEND)
            } else {
                values.put(Events.DTEND, endMs)
                values.putNull(Events.DURATION)
                if (isUpdate) {
                    values.putNull(Events.RRULE)
                }
            }
        }

        // Note: colorId "0" is Slingshot's default Main Colour (not a custom Google Calendar colorId 1..11)
        val cleanColorId = event.colorId?.trim()?.takeIf { it.isNotBlank() && it != "0" }
        if (cleanColorId != null && cleanColorId in validColorKeys) {
            values.put(Events.EVENT_COLOR_KEY, cleanColorId)
        } else if (isUpdate) {
            values.putNull(Events.EVENT_COLOR_KEY)
            values.putNull(Events.EVENT_COLOR)
        }

        return values
    }

    private fun applyColorAndRemindersAfterWrite(
        resolver: ContentResolver,
        eventId: Long,
        colorId: String?,
        validColorKeys: Set<String>,
        reminderMinutes: Int
    ) {
        val cleanColorId = colorId?.trim()?.takeIf { it.isNotBlank() && it != "0" }
        if (cleanColorId != null && cleanColorId in validColorKeys) {
            val colorValues = ContentValues().apply {
                put(Events.EVENT_COLOR_KEY, cleanColorId)
            }
            runCatching {
                resolver.update(ContentUris.withAppendedId(Events.CONTENT_URI, eventId), colorValues, null, null)
            }
        }
        replaceEventReminders(resolver, eventId, reminderMinutes)
    }

    private fun replaceEventReminders(resolver: ContentResolver, eventId: Long, reminderMinutes: Int) {
        runCatching {
            resolver.delete(
                Reminders.CONTENT_URI,
                "${Reminders.EVENT_ID}=?",
                arrayOf(eventId.toString())
            )
        }
        if (reminderMinutes >= 0) {
            insertEventReminder(resolver, eventId, reminderMinutes)
        }
    }

    private fun insertEventReminder(resolver: ContentResolver, eventId: Long, reminderMinutes: Int) {
        val remValues = ContentValues().apply {
            put(Reminders.EVENT_ID, eventId)
            put(Reminders.MINUTES, reminderMinutes)
            put(Reminders.METHOD, Reminders.METHOD_ALERT)
        }
        runCatching {
            resolver.insert(Reminders.CONTENT_URI, remValues)
        }
    }

    private fun resolveTargetCalendar(accountName: String, calendarId: String): ProviderCalendarMeta? {
        providerCalendarsById[calendarId]?.let { return it }

        val all = providerCalendarsById.values
        if (accountName.isNotBlank()) {
            val forAccount = all.filter { it.accountName.equals(accountName, ignoreCase = true) }
            if (calendarId.isNotBlank()) {
                forAccount.firstOrNull { meta ->
                    meta.ownerAccount.equals(calendarId, ignoreCase = true) ||
                        meta.internalName.equals(calendarId, ignoreCase = true) ||
                        meta.syncId.equals(calendarId, ignoreCase = true) ||
                        meta.summary.equals(calendarId, ignoreCase = true) ||
                        legacyCandidateCalendarIds(meta).any { it.equals(calendarId, ignoreCase = true) }
                }?.let { return it }
            }
            forAccount.firstOrNull { it.canWrite && it.isPrimary }?.let { return it }
            forAccount.firstOrNull { it.canWrite }?.let { return it }
            forAccount.firstOrNull()?.let { return it }
        }

        if (calendarId.isNotBlank()) {
            all.firstOrNull { meta ->
                meta.ownerAccount.equals(calendarId, ignoreCase = true) ||
                    meta.internalName.equals(calendarId, ignoreCase = true) ||
                    meta.syncId.equals(calendarId, ignoreCase = true) ||
                    legacyCandidateCalendarIds(meta).any { it.equals(calendarId, ignoreCase = true) }
            }?.let { return it }
        }

        return all.firstOrNull { it.canWrite && it.isPrimary }
            ?: all.firstOrNull { it.canWrite }
    }

    /**
     * Collects all legacy 1.x Google Calendar IDs that could correspond to [meta] in
     * `settings_calendar_<accountName>_<legacyCalendarId>`, including checking 1.x's cached
     * `<accountName>_CALENDAR_LIST` JSON by summary if present.
     */
    private fun legacyCandidateCalendarIds(meta: ProviderCalendarMeta): List<String> {
        val candidates = LinkedHashSet<String>()
        if (meta.ownerAccount.isNotBlank()) candidates.add(meta.ownerAccount)
        if (meta.internalName.isNotBlank()) candidates.add(meta.internalName)
        if (meta.syncId.isNotBlank()) candidates.add(meta.syncId)
        if (meta.isPrimary && meta.accountName.isNotBlank()) candidates.add(meta.accountName)

        val legacyListJson = prefs.all[meta.accountName + LegacyV1MigrationParser.LEGACY_CALENDAR_LIST_SUFFIX] as? String
        if (!legacyListJson.isNullOrBlank()) {
            for ((legacyId, legacySummary) in LegacyV1MigrationParser.parseLegacyCalendarListEntries(legacyListJson)) {
                if (legacySummary.equals(meta.summary, ignoreCase = true) ||
                    (meta.isPrimary && legacyId.equals(meta.accountName, ignoreCase = true))
                ) {
                    candidates.add(legacyId)
                }
            }
        }
        return candidates.toList()
    }

    private fun isCalendarSelectedInPrefs(meta: ProviderCalendarMeta): Boolean {
        val keyById = "${AndroidPlatformStorage.PREFIX_CALENDAR}${meta.accountName}_${meta.id}"
        if (prefs.contains(keyById)) {
            return readBooleanPrefSafe(keyById, true)
        }
        for (legacyGoogleId in legacyCandidateCalendarIds(meta)) {
            val legacyKey = "${AndroidPlatformStorage.PREFIX_CALENDAR}${meta.accountName}_$legacyGoogleId"
            if (prefs.contains(legacyKey)) {
                return readBooleanPrefSafe(legacyKey, true)
            }
        }
        return true
    }

    private fun readBooleanPrefSafe(key: String, default: Boolean): Boolean {
        val raw = prefs.all[key] ?: return default
        return when (raw) {
            is Boolean -> raw
            is String -> raw.trim().toBooleanStrictOrNull() ?: default
            is Number -> raw.toInt() != 0
            else -> default
        }
    }

    /**
     * One-time idempotent migration for users upgrading from Slingshot 1.x:
     * Imports any local/offline calendar events that were created in 1.x without ever completing
     * a sync to Google Calendar (events cached in `<calendarId>` JSON with no Google `id`, or
     * pending `ADD` entries in `OPERATION_QUEUE`) directly into Android's `CalendarContract`.
     */
    private fun migrateLegacyV1UnsyncedEventsIfNeeded() {
        if (readBooleanPrefSafe(KEY_V1_UNSYNCED_MIGRATED, false)) return
        try {
            val allSnapshot = prefs.all
            val unsyncedEvents = LegacyV1MigrationParser.extractUnsyncedV1Events(allSnapshot)
            if (unsyncedEvents.isEmpty()) {
                prefs.edit()
                    .putBoolean(KEY_V1_UNSYNCED_MIGRATED, true)
                    .remove(LegacyV1MigrationParser.LEGACY_OPERATION_QUEUE_KEY)
                    .apply()
                return
            }

            val migratedFingerprints = prefs.getStringSet(KEY_V1_MIGRATED_FINGERPRINTS, emptySet())
                .orEmpty()
                .toMutableSet()
            val resolver = appContext.contentResolver
            val touchedAccounts = LinkedHashMap<String, String>()
            var allResolved = true

            for (legacyEvent in unsyncedEvents) {
                val fingerprint = LegacyV1MigrationParser.eventMigrationFingerprint(legacyEvent)
                if (fingerprint in migratedFingerprints) continue

                val targetCal = resolveTargetCalendar(legacyEvent.accountName, legacyEvent.calendarId)
                if (targetCal == null || !targetCal.canWrite) {
                    allResolved = false
                    continue
                }

                val validColorKeys = queryValidEventColorKeys(targetCal.accountName, targetCal.accountType)
                val values = buildEventContentValues(
                    event = legacyEvent,
                    calendarProviderId = targetCal.providerId,
                    allowRecurrence = true,
                    validColorKeys = validColorKeys,
                    isUpdate = false
                )
                val expectedDtStart = values.getAsLong(Events.DTSTART) ?: legacyEvent.startEpochMs

                if (!providerAlreadyHasMatchingEvent(resolver, targetCal.providerId, legacyEvent.summary, expectedDtStart)) {
                    val insertedUri = resolver.insert(Events.CONTENT_URI, values)
                    val newEventId = insertedUri?.let { runCatching { ContentUris.parseId(it) }.getOrNull() } ?: -1L
                    if (newEventId > 0L) {
                        if (legacyEvent.reminderMinutes >= 0) {
                            insertEventReminder(resolver, newEventId, legacyEvent.reminderMinutes)
                        }
                        migratedFingerprints.add(fingerprint)
                        touchedAccounts[targetCal.accountName] = targetCal.accountType
                    } else {
                        allResolved = false
                    }
                } else {
                    migratedFingerprints.add(fingerprint)
                }
            }

            val editor = prefs.edit()
                .putStringSet(KEY_V1_MIGRATED_FINGERPRINTS, HashSet(migratedFingerprints))
            if (allResolved) {
                editor.putBoolean(KEY_V1_UNSYNCED_MIGRATED, true)
                editor.remove(LegacyV1MigrationParser.LEGACY_OPERATION_QUEUE_KEY)
            }
            editor.apply()

            for ((acctName, acctType) in touchedAccounts) {
                requestSystemCalendarSync(acctName, acctType)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Error migrating legacy 1.x unsynced events", e)
        }
    }

    private fun providerAlreadyHasMatchingEvent(
        resolver: ContentResolver,
        calendarProviderId: Long,
        title: String,
        dtStartMs: Long
    ): Boolean {
        return try {
            resolver.query(
                Events.CONTENT_URI,
                arrayOf(Events._ID),
                "${Events.CALENDAR_ID}=? AND ${Events.TITLE}=? AND ${Events.DTSTART}=? AND ${Events.DELETED}=0",
                arrayOf(calendarProviderId.toString(), title, dtStartMs.toString()),
                null
            )?.use { cursor ->
                cursor.moveToFirst()
            } ?: false
        } catch (_: Exception) {
            false
        }
    }

    private fun publishKnownAccountsImmediately() {
        val names = discoverKnownAccountNames()
        if (names.isEmpty()) return
        _accounts.value = names.map { name ->
            CalendarAccount(
                name = name,
                enabled = readBooleanPrefSafe(AndroidPlatformStorage.PREFIX_ACCOUNT + name, true)
            )
        }
    }

    private fun discoverKnownAccountNames(): List<String> {
        val combined = LinkedHashSet<String>()
        val persisted = prefs.getStringSet(KEY_KNOWN_ACCOUNTS, emptySet()).orEmpty()
        persisted.map { it.trim() }.filter { it.isNotBlank() }.forEach { combined.add(it) }
        LegacyV1MigrationParser.discoverLegacyAccountNames(prefs.all).forEach { combined.add(it) }
        return combined.toList()
    }

    private fun requestSystemCalendarSync(accountName: String, accountType: String) {
        if (accountName.isBlank() || accountType.isBlank()) return
        try {
            val account = Account(accountName, accountType)
            val extras = Bundle().apply {
                putBoolean(ContentResolver.SYNC_EXTRAS_MANUAL, true)
                putBoolean(ContentResolver.SYNC_EXTRAS_EXPEDITED, true)
            }
            ContentResolver.requestSync(account, CalendarContract.AUTHORITY, extras)
        } catch (e: Exception) {
            Log.w(TAG, "requestSync failed for $accountName", e)
        }
    }

    private fun registerCalendarObserverIfNeeded() {
        if (contentObserverRegistered || !hasCalendarReadPermission()) return
        synchronized(this) {
            if (contentObserverRegistered) return
            try {
                appContext.contentResolver.registerContentObserver(
                    CalendarContract.CONTENT_URI,
                    true,
                    calendarContentObserver
                )
                contentObserverRegistered = true
            } catch (e: Exception) {
                Log.w(TAG, "Failed to register CalendarContract ContentObserver", e)
            }
        }
    }

    private fun hasCalendarReadPermission(): Boolean =
        ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.READ_CALENDAR
        ) == PackageManager.PERMISSION_GRANTED

    private fun hasRequiredPermissions(): Boolean =
        REQUIRED_PERMISSIONS.all { perm ->
            ContextCompat.checkSelfPermission(appContext, perm) == PackageManager.PERMISSION_GRANTED
        }

    private fun parseCompositeEventId(rawId: String): Pair<Long, Long?> {
        val idx = rawId.indexOf('_')
        return if (idx > 0) {
            val master = rawId.substring(0, idx).toLongOrNull() ?: -1L
            val instanceMs = rawId.substring(idx + 1).toLongOrNull()
            master to instanceMs
        } else {
            (rawId.toLongOrNull() ?: -1L) to null
        }
    }

    private fun cleanLegacySummary(raw: String): String {
        val idx = raw.indexOf(" (Day ")
        return if (idx > 0 && raw.endsWith(")")) raw.substring(0, idx) else raw
    }

    private fun simpleDateToUtcMidnightMs(date: SimpleDate): Long {
        val cal = GregorianCalendar(TimeZone.getTimeZone("UTC"), Locale.US).apply {
            clear()
            set(date.year, (date.month - 1).coerceIn(0, 11), date.day, 0, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }
        return cal.timeInMillis
    }

    private fun utcMsToSimpleDate(utcMs: Long): SimpleDate {
        val cal = GregorianCalendar(TimeZone.getTimeZone("UTC"), Locale.US).apply {
            timeInMillis = utcMs
        }
        return SimpleDate(
            year = cal.get(Calendar.YEAR),
            month = cal.get(Calendar.MONTH) + 1,
            day = cal.get(Calendar.DAY_OF_MONTH)
        )
    }

    private fun unwrapErrorMessage(throwable: Throwable): String {
        var cur: Throwable? = throwable
        while (cur != null) {
            val msg = cur.message?.trim()
            if (!msg.isNullOrBlank()) return msg
            cur = cur.cause
        }
        return throwable::class.simpleName ?: "Unknown calendar error"
    }

    private fun Cursor.getStringOrEmpty(columnIndex: Int): String =
        if (columnIndex >= 0 && !isNull(columnIndex)) getString(columnIndex).orEmpty() else ""

    private fun Cursor.getIntOrDefault(columnIndex: Int, defaultValue: Int): Int =
        if (columnIndex >= 0 && !isNull(columnIndex)) getInt(columnIndex) else defaultValue

    private fun Cursor.getLongOrDefault(columnIndex: Int, defaultValue: Long): Long =
        if (columnIndex >= 0 && !isNull(columnIndex)) getLong(columnIndex) else defaultValue

    companion object {
        private const val TAG = "SlingshotCalendarSync"
        private const val GOOGLE_ACCOUNT_TYPE = "com.google"
        const val KEY_KNOWN_ACCOUNTS = "slingshot_known_google_accounts"
        const val KEY_V1_UNSYNCED_MIGRATED = "slingshot_v1_unsynced_events_migrated"
        const val KEY_V1_MIGRATED_FINGERPRINTS = "slingshot_v1_migrated_event_fingerprints"

        val REQUIRED_PERMISSIONS = arrayOf(
            Manifest.permission.READ_CALENDAR,
            Manifest.permission.WRITE_CALENDAR
        )
    }
}
