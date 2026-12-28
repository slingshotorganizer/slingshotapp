/*
 * Slingshot Organizer
 * Copyright (C) 2021-2026 Slingshot Collective
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.slingshot.planner.shared.platform

import com.slingshot.planner.shared.data.ColourPalette
import com.slingshot.planner.shared.data.ICalendarCalDavCodec
import com.slingshot.planner.shared.model.CalendarAccount
import com.slingshot.planner.shared.model.CalendarEntry
import com.slingshot.planner.shared.model.CalendarEvent
import com.slingshot.planner.shared.model.CalendarTab
import com.slingshot.planner.shared.model.MenstrualRecord
import com.slingshot.planner.shared.model.SimpleDate
import com.slingshot.planner.shared.model.SimpleDateTime
import com.slingshot.planner.shared.model.SlingshotSettings
import com.slingshot.planner.shared.model.TopBarHeight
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
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.awt.Desktop
import java.awt.EventQueue
import java.awt.FileDialog
import java.awt.Frame
import java.io.File
import java.io.FilenameFilter
import java.net.URI
import java.net.URLDecoder
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.charset.StandardCharsets
import java.time.Duration
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.time.format.TextStyle
import java.util.Base64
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

@Serializable
private data class CachedCalDavResourceDto(
    val uid: String,
    val hrefUrl: String,
    val etag: String? = null,
    val rawIcs: String
)

@Serializable
private data class StoredCalDavCalendarDto(
    val id: String,
    val summary: String,
    val isPrimary: Boolean = false,
    val canWrite: Boolean = true,
    val selected: Boolean = true,
    val colorId: String? = null,
    val cachedResources: List<CachedCalDavResourceDto> = emptyList()
)

@Serializable
private data class StoredCalDavAccountDto(
    val accountName: String,
    val serverUrl: String,
    val calendarHomeUrl: String,
    val username: String,
    val password: String,
    val enabled: Boolean = true,
    val calendars: List<StoredCalDavCalendarDto> = emptyList()
)

@Serializable
private data class StoredIcsSubscriptionDto(
    val accountName: String,
    val calendarId: String,
    val summary: String,
    val url: String,
    val enabled: Boolean = true,
    val selected: Boolean = true,
    val colorId: String? = null,
    val cachedIcs: String = ""
)

@Serializable
private data class ExternalDesktopCalendarsStoreDto(
    val calDavAccounts: List<StoredCalDavAccountDto> = emptyList(),
    val icsSubscriptions: List<StoredIcsSubscriptionDto> = emptyList()
)

private data class HttpExchangeResult(
    val statusCode: Int,
    val finalUrl: String,
    val body: String,
    val etag: String?
)

/**
 * Lightweight WebDAV / CalDAV / `.ics` HTTP client built on JDK 11+ [HttpClient].
 * Handles `PROPFIND`, `REPORT`, `GET`, `PUT`, and `DELETE`, following redirects manually
 * so WebDAV methods (`PROPFIND`/`REPORT`) and Basic Auth survive `/.well-known/caldav` and
 * shard-host redirects (such as Nextcloud and Apple iCloud `pXX-caldav.icloud.com`).
 */
private class JvmCalDavHttpClient {

    private val client: HttpClient = HttpClient.newBuilder()
        .followRedirects(HttpClient.Redirect.NEVER)
        .connectTimeout(Duration.ofSeconds(15))
        .build()

    fun execute(
        method: String,
        url: String,
        username: String? = null,
        password: String? = null,
        depth: String? = null,
        contentType: String? = null,
        body: String? = null
    ): HttpExchangeResult {
        var currentUrl = url
        val initialUri = URI.create(url)
        val authHeader = if (!username.isNullOrBlank() || !password.isNullOrBlank()) {
            val raw = "${username.orEmpty()}:${password.orEmpty()}"
            "Basic " + Base64.getEncoder().encodeToString(raw.toByteArray(StandardCharsets.UTF_8))
        } else {
            null
        }

        repeat(6) {
            val uri = URI.create(currentUrl)
            val publisher = if (body != null) {
                HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8)
            } else {
                HttpRequest.BodyPublishers.noBody()
            }
            val reqBuilder = HttpRequest.newBuilder(uri)
                .timeout(Duration.ofSeconds(25))
                .header("User-Agent", "SlingshotOrganizer/2.0")
                .method(method, publisher)

            if (authHeader != null && canForwardAuth(initialUri, uri)) {
                reqBuilder.header("Authorization", authHeader)
            }
            if (depth != null) {
                reqBuilder.header("Depth", depth)
            }
            if (contentType != null) {
                reqBuilder.header("Content-Type", contentType)
            }
            if (method == "PROPFIND" || method == "REPORT") {
                reqBuilder.header("Accept", "application/xml, text/xml, */*")
            }

            val response = client.send(reqBuilder.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8))
            val code = response.statusCode()
            if (code in listOf(301, 302, 303, 307, 308)) {
                val loc = response.headers().firstValue("Location").orElse(null)
                if (!loc.isNullOrBlank()) {
                    currentUrl = ICalendarCalDavCodec.resolveHref(currentUrl, loc)
                    return@repeat
                }
            }
            val etag = response.headers().firstValue("ETag").orElse(null)
            return HttpExchangeResult(
                statusCode = code,
                finalUrl = currentUrl,
                body = response.body().orEmpty(),
                etag = etag
            )
        }
        throw IllegalStateException("Too many HTTP redirects from $url")
    }

    private fun canForwardAuth(initial: URI, current: URI): Boolean {
        val h1 = initial.host?.lowercase() ?: return false
        val h2 = current.host?.lowercase() ?: return false
        if (h1 == h2) {
            return initial.scheme.equals(current.scheme, ignoreCase = true) ||
                current.scheme.equals("https", ignoreCase = true)
        }
        // Allow HTTPS subdomain redirects within the same registrable domain (e.g. caldav.icloud.com -> p42-caldav.icloud.com)
        if (!current.scheme.equals("https", ignoreCase = true)) return false
        val parts1 = h1.split('.')
        val parts2 = h2.split('.')
        return parts1.size >= 2 && parts2.size >= 2 &&
            parts1.takeLast(2) == parts2.takeLast(2)
    }
}

class JvmCalendarSyncService(
    private val configDir: File = File(System.getProperty("user.home"), ".config/slingshot-organizer")
) : CalendarSyncService {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val storeMutex = Mutex()
    private val httpClient = JvmCalDavHttpClient()

    private val json = Json { ignoreUnknownKeys = true; prettyPrint = true }
    private val localStoreFile get() = File(configDir, "local_calendar.json")
    private val externalStoreFile get() = File(configDir, "external_calendars.json")

    private val localAccountName = "Local Calendar"
    private val localCalendarId = "local_primary"

    private var localAccountEnabled: Boolean = true
    private var localPrimarySelected: Boolean = true
    private var localMasterEvents: MutableList<CalendarEvent> = mutableListOf()

    private var calDavAccounts: MutableList<StoredCalDavAccountDto> = mutableListOf()
    private var icsSubscriptions: MutableList<StoredIcsSubscriptionDto> = mutableListOf()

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

    private val _removableAccounts = MutableStateFlow<Set<String>>(emptySet())
    override val removableAccounts: StateFlow<Set<String>> = _removableAccounts.asStateFlow()

    private val _showDesktopGoogleReadOnlyNotice = MutableStateFlow(false)
    override val showDesktopGoogleReadOnlyNotice: StateFlow<Boolean> =
        _showDesktopGoogleReadOnlyNotice.asStateFlow()

    override val supportsExternalCalDavAndIcs: Boolean = true

    private val _events = MutableStateFlow<List<CalendarEvent>>(emptyList())
    override val events: StateFlow<List<CalendarEvent>> = _events.asStateFlow()

    private val _isSyncing = MutableStateFlow(false)
    override val isSyncing: StateFlow<Boolean> = _isSyncing.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    override val messages: SharedFlow<String> = _messages.asSharedFlow()

    override fun initialize() {
        loadStoresFromDisk()
        publishStateSnapshot()
        if (calDavAccounts.any { it.enabled } || icsSubscriptions.any { it.enabled }) {
            requestSync()
        }
    }

    override fun requestSync() {
        scope.launch {
            syncAllExternalAccounts(notifyOnComplete = false)
        }
    }

    override fun refreshAccountsAndCalendars() {
        requestSync()
    }

    override fun setAccountEnabled(accountName: String, enabled: Boolean) {
        scope.launch {
            var shouldSync = false
            storeMutex.withLock {
                if (accountName == localAccountName) {
                    localAccountEnabled = enabled
                    saveLocalStoreLocked()
                } else {
                    calDavAccounts = calDavAccounts.map {
                        if (it.accountName == accountName) {
                            if (enabled && !it.enabled) shouldSync = true
                            it.copy(enabled = enabled)
                        } else {
                            it
                        }
                    }.toMutableList()
                    icsSubscriptions = icsSubscriptions.map {
                        if (it.accountName == accountName) {
                            if (enabled && !it.enabled) shouldSync = true
                            it.copy(enabled = enabled)
                        } else {
                            it
                        }
                    }.toMutableList()
                    saveExternalStoreLocked()
                }
                publishStateSnapshot()
            }
            if (shouldSync) {
                syncAllExternalAccounts(notifyOnComplete = false)
            }
        }
    }

    override fun setCalendarSelected(accountName: String, calendarId: String, selected: Boolean) {
        scope.launch {
            storeMutex.withLock {
                if (accountName == localAccountName && calendarId == localCalendarId) {
                    localPrimarySelected = selected
                    saveLocalStoreLocked()
                } else {
                    calDavAccounts = calDavAccounts.map { acct ->
                        if (acct.accountName != accountName) {
                            acct
                        } else {
                            acct.copy(
                                calendars = acct.calendars.map { cal ->
                                    if (cal.id == calendarId) cal.copy(selected = selected) else cal
                                }
                            )
                        }
                    }.toMutableList()
                    icsSubscriptions = icsSubscriptions.map { sub ->
                        if (sub.accountName == accountName && sub.calendarId == calendarId) {
                            sub.copy(selected = selected)
                        } else {
                            sub
                        }
                    }.toMutableList()
                    saveExternalStoreLocked()
                }
                publishStateSnapshot()
            }
        }
    }

    override suspend fun connectCalDavAccount(input: CalDavAccountInput): Result<String> =
        withContext(Dispatchers.IO) {
            val normalizedServer = ICalendarCalDavCodec.normalizeCalDavServerUrl(input.serverUrl)
            if (normalizedServer.isBlank()) {
                return@withContext Result.failure(IllegalArgumentException("Please enter a CalDAV server URL."))
            }
            if (input.username.isBlank()) {
                return@withContext Result.failure(IllegalArgumentException("Please enter your username or email."))
            }

            _isSyncing.value = true
            try {
                val (homeUrl, discoveredCalendars) = discoverCalDavCalendars(
                    serverUrl = normalizedServer,
                    username = input.username.trim(),
                    password = input.password
                )
                if (discoveredCalendars.isEmpty()) {
                    return@withContext Result.failure(
                        IllegalStateException("Connected to server, but no VEVENT calendars were found at $homeUrl")
                    )
                }

                val syncedCalendars = discoveredCalendars.map { cal ->
                    val resources = runCatching {
                        fetchCalDavCalendarResources(cal.id, input.username.trim(), input.password)
                    }.getOrElse { emptyList() }
                    cal.copy(cachedResources = resources)
                }

                val baseLabel = input.displayName.trim().ifBlank {
                    val host = runCatching { URI.create(normalizedServer).host }.getOrNull().orEmpty()
                    if (input.username.contains('@')) input.username.trim() else "${input.username.trim()} ($host)"
                }

                var finalAccountName = baseLabel
                storeMutex.withLock {
                    finalAccountName = deduplicateAccountNameLocked(baseLabel, replacing = baseLabel)
                    calDavAccounts.removeAll { it.accountName == finalAccountName }
                    calDavAccounts.add(
                        StoredCalDavAccountDto(
                            accountName = finalAccountName,
                            serverUrl = normalizedServer,
                            calendarHomeUrl = homeUrl,
                            username = input.username.trim(),
                            password = input.password,
                            enabled = true,
                            calendars = syncedCalendars
                        )
                    )
                    saveExternalStoreLocked()
                    publishStateSnapshot()
                }

                val msg = "Connected ${syncedCalendars.size} CalDAV calendar(s) for $finalAccountName"
                _messages.tryEmit(msg)
                Result.success(msg)
            } catch (e: Exception) {
                Result.failure(e)
            } finally {
                _isSyncing.value = false
            }
        }

    override suspend fun addIcsSubscription(input: IcsSubscriptionInput): Result<String> =
        withContext(Dispatchers.IO) {
            val normalizedUrl = ICalendarCalDavCodec.normalizeIcsSubscriptionUrl(input.url)
            if (normalizedUrl.isBlank()) {
                return@withContext Result.failure(IllegalArgumentException("Please enter an .ics or webcal:// URL."))
            }

            _isSyncing.value = true
            try {
                val resp = httpClient.execute(method = "GET", url = normalizedUrl)
                if (resp.statusCode !in 200..299) {
                    return@withContext Result.failure(
                        IllegalStateException("HTTP ${resp.statusCode} while fetching .ics URL")
                    )
                }
                if (!resp.body.contains("BEGIN:VCALENDAR", ignoreCase = true)) {
                    return@withContext Result.failure(
                        IllegalStateException("The URL did not return a valid iCalendar (.ics) feed.")
                    )
                }

                val tempId = "ics_sub_${UUID.randomUUID()}"
                val parsed = ICalendarCalDavCodec.parseIcsCalendar(
                    icsText = resp.body,
                    accountName = "temp",
                    calendarId = tempId,
                    canModify = false,
                    tzResolver = ::resolveJvmTimeZone
                )

                val chosenName = input.displayName.trim()
                    .ifBlank { parsed.calendarName.orEmpty() }
                    .ifBlank {
                        val host = runCatching { URI.create(normalizedUrl).host }.getOrNull() ?: "Subscribed .ics"
                        "$host (.ics)"
                    }

                var finalAccountName = chosenName
                storeMutex.withLock {
                    finalAccountName = deduplicateAccountNameLocked(chosenName, replacing = null)
                    icsSubscriptions.add(
                        StoredIcsSubscriptionDto(
                            accountName = finalAccountName,
                            calendarId = tempId,
                            summary = parsed.calendarName?.takeIf { it.isNotBlank() } ?: finalAccountName,
                            url = normalizedUrl,
                            enabled = true,
                            selected = true,
                            colorId = parsed.calendarColorId,
                            cachedIcs = resp.body
                        )
                    )
                    saveExternalStoreLocked()
                    publishStateSnapshot()
                }

                val msg = "Subscribed to $finalAccountName (${parsed.events.size} event occurrences)"
                _messages.tryEmit(msg)
                Result.success(msg)
            } catch (e: Exception) {
                Result.failure(e)
            } finally {
                _isSyncing.value = false
            }
        }

    override fun removeAccount(accountName: String) {
        if (accountName == localAccountName) return
        scope.launch {
            storeMutex.withLock {
                val removedCalDav = calDavAccounts.removeAll { it.accountName == accountName }
                val removedIcs = icsSubscriptions.removeAll { it.accountName == accountName }
                if (removedCalDav || removedIcs) {
                    saveExternalStoreLocked()
                    publishStateSnapshot()
                    _messages.tryEmit("Removed $accountName")
                }
            }
        }
    }

    override fun addEvent(event: CalendarEvent) {
        scope.launch {
            val calDavTarget = storeMutex.withLock {
                calDavAccounts.firstOrNull { it.accountName == event.accountName }
                    ?.let { acct ->
                        val cal = acct.calendars.firstOrNull { it.id == event.calendarId && it.canWrite }
                        if (cal != null) acct to cal else null
                    }
            }

            if (calDavTarget == null) {
                // Save to Local Calendar
                storeMutex.withLock {
                    val newId = UUID.randomUUID().toString()
                    val seriesId = if (event.recurrenceFreq != "NONE") newId else null
                    val saved = event.copy(
                        id = newId,
                        recurringEventId = seriesId,
                        accountName = localAccountName,
                        calendarId = localCalendarId,
                        canModify = true
                    )
                    localMasterEvents.add(saved)
                    saveLocalStoreLocked()
                    publishStateSnapshot()
                }
                return@launch
            }

            val (acct, cal) = calDavTarget
            val uid = UUID.randomUUID().toString()
            val savedEvent = event.copy(
                id = uid,
                recurringEventId = if (event.recurrenceFreq != "NONE") uid else null,
                accountName = acct.accountName,
                calendarId = cal.id,
                canModify = true
            )
            val icsPayload = ICalendarCalDavCodec.serializeSingleEventToIcs(savedEvent, uid = uid)
            val targetHref = cal.id.trimEnd('/') + "/$uid.ics"

            // Optimistic cache update
            storeMutex.withLock {
                updateCalDavCachedResourceLocked(
                    accountName = acct.accountName,
                    calendarId = cal.id,
                    updated = CachedCalDavResourceDto(uid = uid, hrefUrl = targetHref, etag = null, rawIcs = icsPayload)
                )
                saveExternalStoreLocked()
                publishStateSnapshot()
            }

            _isSyncing.value = true
            try {
                val resp = httpClient.execute(
                    method = "PUT",
                    url = targetHref,
                    username = acct.username,
                    password = acct.password,
                    contentType = "text/calendar; charset=utf-8",
                    body = icsPayload
                )
                if (resp.statusCode !in 200..299) {
                    _messages.tryEmit("CalDAV server returned HTTP ${resp.statusCode} when adding event")
                    syncAllExternalAccounts(notifyOnComplete = false)
                } else if (resp.etag != null) {
                    storeMutex.withLock {
                        updateCalDavCachedResourceLocked(
                            accountName = acct.accountName,
                            calendarId = cal.id,
                            updated = CachedCalDavResourceDto(uid = uid, hrefUrl = resp.finalUrl, etag = resp.etag, rawIcs = icsPayload)
                        )
                        saveExternalStoreLocked()
                    }
                }
            } catch (e: Exception) {
                _messages.tryEmit("CalDAV sync error: ${e.message ?: "Failed to upload event"}")
            } finally {
                _isSyncing.value = false
            }
        }
    }

    override fun editEvent(event: CalendarEvent) {
        scope.launch {
            val calDavTarget = storeMutex.withLock {
                calDavAccounts.firstOrNull { it.accountName == event.accountName }
                    ?.let { acct ->
                        val cal = acct.calendars.firstOrNull { it.id == event.calendarId }
                        if (cal != null) acct to cal else null
                    }
            }

            if (calDavTarget == null) {
                if (event.accountName != localAccountName) {
                    _messages.tryEmit("This calendar is read-only.")
                    return@launch
                }
                storeMutex.withLock {
                    val targetMasterId = event.recurringEventId ?: event.id
                    val idx = localMasterEvents.indexOfFirst { it.id == event.id || it.id == targetMasterId }
                    if (idx >= 0) {
                        localMasterEvents[idx] = event.copy(id = localMasterEvents[idx].id)
                        saveLocalStoreLocked()
                        publishStateSnapshot()
                    }
                }
                return@launch
            }

            val (acct, cal) = calDavTarget
            if (!cal.canWrite) {
                _messages.tryEmit("Changes NOT saved: ${cal.summary} is read-only")
                return@launch
            }

            val masterUid = event.recurringEventId?.takeIf { it.isNotBlank() } ?: event.id
            val existingRes = cal.cachedResources.firstOrNull { it.uid == masterUid }
            val targetHref = existingRes?.hrefUrl ?: (cal.id.trimEnd('/') + "/$masterUid.ics")
            val updatedIcs = ICalendarCalDavCodec.serializeSingleEventToIcs(
                event = event.copy(id = masterUid),
                uid = masterUid
            )

            storeMutex.withLock {
                updateCalDavCachedResourceLocked(
                    accountName = acct.accountName,
                    calendarId = cal.id,
                    updated = CachedCalDavResourceDto(
                        uid = masterUid,
                        hrefUrl = targetHref,
                        etag = existingRes?.etag,
                        rawIcs = updatedIcs
                    )
                )
                saveExternalStoreLocked()
                publishStateSnapshot()
            }

            _isSyncing.value = true
            try {
                val resp = httpClient.execute(
                    method = "PUT",
                    url = targetHref,
                    username = acct.username,
                    password = acct.password,
                    contentType = "text/calendar; charset=utf-8",
                    body = updatedIcs
                )
                if (resp.statusCode !in 200..299) {
                    _messages.tryEmit("CalDAV server returned HTTP ${resp.statusCode} when updating event")
                    syncAllExternalAccounts(notifyOnComplete = false)
                }
            } catch (e: Exception) {
                _messages.tryEmit("CalDAV update error: ${e.message ?: "Network error"}")
            } finally {
                _isSyncing.value = false
            }
        }
    }

    override fun deleteEvent(event: CalendarEvent, deleteAllRecurring: Boolean) {
        scope.launch {
            val calDavTarget = storeMutex.withLock {
                calDavAccounts.firstOrNull { it.accountName == event.accountName }
                    ?.let { acct ->
                        val cal = acct.calendars.firstOrNull { it.id == event.calendarId }
                        if (cal != null) acct to cal else null
                    }
            }

            if (calDavTarget == null) {
                if (event.accountName != localAccountName) {
                    _messages.tryEmit("This calendar is read-only.")
                    return@launch
                }
                storeMutex.withLock {
                    if (deleteAllRecurring && !event.recurringEventId.isNullOrBlank()) {
                        localMasterEvents.removeAll {
                            it.id == event.recurringEventId || it.recurringEventId == event.recurringEventId
                        }
                    } else {
                        localMasterEvents.removeAll { it.id == event.id }
                    }
                    saveLocalStoreLocked()
                    publishStateSnapshot()
                }
                return@launch
            }

            val (acct, cal) = calDavTarget
            if (!cal.canWrite) {
                _messages.tryEmit("Event NOT deleted: ${cal.summary} is read-only")
                return@launch
            }

            val masterUid = event.recurringEventId?.takeIf { it.isNotBlank() } ?: event.id
            val existingRes = cal.cachedResources.firstOrNull { it.uid == masterUid }
            val targetHref = existingRes?.hrefUrl ?: (cal.id.trimEnd('/') + "/$masterUid.ics")

            if (!deleteAllRecurring && event.isRecurring) {
                // Single occurrence deletion on CalDAV: add EXDATE to master VEVENT and PUT
                val updatedIcs = ICalendarCalDavCodec.appendExDateToIcs(
                    existingRawIcs = existingRes?.rawIcs,
                    masterEvent = event,
                    uid = masterUid,
                    excludedOccurrenceStartMs = event.startEpochMs
                )
                storeMutex.withLock {
                    updateCalDavCachedResourceLocked(
                        accountName = acct.accountName,
                        calendarId = cal.id,
                        updated = CachedCalDavResourceDto(
                            uid = masterUid,
                            hrefUrl = targetHref,
                            etag = existingRes?.etag,
                            rawIcs = updatedIcs
                        )
                    )
                    saveExternalStoreLocked()
                    publishStateSnapshot()
                }

                _isSyncing.value = true
                try {
                    val resp = httpClient.execute(
                        method = "PUT",
                        url = targetHref,
                        username = acct.username,
                        password = acct.password,
                        contentType = "text/calendar; charset=utf-8",
                        body = updatedIcs
                    )
                    if (resp.statusCode !in 200..299) {
                        _messages.tryEmit("CalDAV server returned HTTP ${resp.statusCode} when updating recurrence")
                        syncAllExternalAccounts(notifyOnComplete = false)
                    }
                } catch (e: Exception) {
                    _messages.tryEmit("CalDAV error: ${e.message ?: "Network error"}")
                } finally {
                    _isSyncing.value = false
                }
            } else {
                // Delete entire resource
                storeMutex.withLock {
                    removeCalDavCachedResourceLocked(acct.accountName, cal.id, masterUid)
                    saveExternalStoreLocked()
                    publishStateSnapshot()
                }

                _isSyncing.value = true
                try {
                    val resp = httpClient.execute(
                        method = "DELETE",
                        url = targetHref,
                        username = acct.username,
                        password = acct.password
                    )
                    if (resp.statusCode !in 200..299 && resp.statusCode != 404) {
                        _messages.tryEmit("CalDAV server returned HTTP ${resp.statusCode} when deleting event")
                        syncAllExternalAccounts(notifyOnComplete = false)
                    }
                } catch (e: Exception) {
                    _messages.tryEmit("CalDAV delete error: ${e.message ?: "Network error"}")
                } finally {
                    _isSyncing.value = false
                }
            }
        }
    }

    override fun promptImportIcs(targetAccountName: String, targetCalendarId: String) {
        scope.launch {
            val pickedFile = pickIcsFileWithNativeDialog(saveMode = false, defaultFileName = null) ?: return@launch
            if (!pickedFile.exists() || !pickedFile.canRead()) {
                _messages.tryEmit("Cannot read file: ${pickedFile.absolutePath}")
                return@launch
            }
            try {
                val rawText = pickedFile.readText(StandardCharsets.UTF_8)
                if (!rawText.contains("BEGIN:VCALENDAR", ignoreCase = true)) {
                    _messages.tryEmit("${pickedFile.name} is not a valid .ics calendar file.")
                    return@launch
                }

                // Import master events (using a wide window, collapsing recurring series to master definitions)
                val parsed = ICalendarCalDavCodec.parseIcsCalendar(
                    icsText = rawText,
                    accountName = localAccountName,
                    calendarId = localCalendarId,
                    canModify = true,
                    tzResolver = ::resolveJvmTimeZone
                )

                // Collapse expanded recurring series back to one master event per series for clean storage
                val masterEventsToImport = mutableListOf<CalendarEvent>()
                val seenSeries = HashSet<String>()
                for (ev in parsed.events) {
                    val series = ev.recurringEventId
                    if (series != null) {
                        if (seenSeries.add(series)) {
                            masterEventsToImport.add(ev.copy(id = series))
                        }
                    } else {
                        masterEventsToImport.add(ev)
                    }
                }

                if (masterEventsToImport.isEmpty()) {
                    _messages.tryEmit("No events found in ${pickedFile.name}")
                    return@launch
                }

                // Check if user's default writable target is a CalDAV calendar or Local Calendar
                val calDavTarget = storeMutex.withLock {
                    calDavAccounts.firstOrNull { it.accountName == targetAccountName && it.enabled }
                        ?.let { acct ->
                            val cal = acct.calendars.firstOrNull { it.id == targetCalendarId && it.canWrite }
                            if (cal != null) acct to cal else null
                        }
                }

                if (calDavTarget != null) {
                    val (acct, cal) = calDavTarget
                    _isSyncing.value = true
                    var uploaded = 0
                    try {
                        for (ev in masterEventsToImport) {
                            val uid = ev.id.ifBlank { UUID.randomUUID().toString() }
                            val icsSingle = ICalendarCalDavCodec.serializeSingleEventToIcs(ev, uid = uid)
                            val href = cal.id.trimEnd('/') + "/$uid.ics"
                            val resp = httpClient.execute(
                                method = "PUT",
                                url = href,
                                username = acct.username,
                                password = acct.password,
                                contentType = "text/calendar; charset=utf-8",
                                body = icsSingle
                            )
                            if (resp.statusCode in 200..299) {
                                uploaded++
                                storeMutex.withLock {
                                    updateCalDavCachedResourceLocked(
                                        acct.accountName,
                                        cal.id,
                                        CachedCalDavResourceDto(uid = uid, hrefUrl = resp.finalUrl, etag = resp.etag, rawIcs = icsSingle)
                                    )
                                }
                            }
                        }
                        storeMutex.withLock {
                            saveExternalStoreLocked()
                            publishStateSnapshot()
                        }
                        _messages.tryEmit("Imported $uploaded event(s) into ${cal.summary}")
                    } finally {
                        _isSyncing.value = false
                    }
                } else {
                    storeMutex.withLock {
                        var importedCount = 0
                        for (ev in masterEventsToImport) {
                            val localEv = ev.copy(
                                accountName = localAccountName,
                                calendarId = localCalendarId,
                                canModify = true
                            )
                            val existingIdx = localMasterEvents.indexOfFirst { it.id == localEv.id }
                            if (existingIdx >= 0) {
                                localMasterEvents[existingIdx] = localEv
                            } else {
                                localMasterEvents.add(localEv)
                            }
                            importedCount++
                        }
                        localAccountEnabled = true
                        localPrimarySelected = true
                        saveLocalStoreLocked()
                        publishStateSnapshot()
                        _messages.tryEmit("Imported $importedCount event(s) into $localAccountName")
                    }
                }
            } catch (e: Exception) {
                _messages.tryEmit("Import failed: ${e.message ?: "Invalid .ics file"}")
            }
        }
    }

    override fun promptExportIcs(eventsToExport: List<CalendarEvent>) {
        scope.launch {
            val snapshot = eventsToExport.ifEmpty { _events.value }
            if (snapshot.isEmpty()) {
                _messages.tryEmit("No visible events to export.")
                return@launch
            }
            val pickedFile = pickIcsFileWithNativeDialog(
                saveMode = true,
                defaultFileName = "slingshot-calendar.ics"
            ) ?: return@launch

            val finalFile = if (pickedFile.name.endsWith(".ics", ignoreCase = true)) {
                pickedFile
            } else {
                File(pickedFile.parentFile, "${pickedFile.name}.ics")
            }

            try {
                val icsContent = ICalendarCalDavCodec.serializeEventsToIcs(
                    events = snapshot,
                    calendarName = "Slingshot Organizer"
                )
                finalFile.parentFile?.mkdirs()
                finalFile.writeText(icsContent, StandardCharsets.UTF_8)
                _messages.tryEmit("Exported calendar to ${finalFile.name}")
            } catch (e: Exception) {
                _messages.tryEmit("Export failed: ${e.message ?: "Could not write file"}")
            }
        }
    }

    // -------------------------------------------------------------------------
    // CalDAV & .ics Sync Implementation
    // -------------------------------------------------------------------------

    private suspend fun syncAllExternalAccounts(notifyOnComplete: Boolean) {
        val (activeCalDav, activeSubs) = storeMutex.withLock {
            calDavAccounts.filter { it.enabled } to icsSubscriptions.filter { it.enabled }
        }
        if (activeCalDav.isEmpty() && activeSubs.isEmpty()) return

        _isSyncing.value = true
        var errors = 0
        try {
            for (acct in activeCalDav) {
                try {
                    val refreshedCals = runCatching {
                        val (_, discovered) = discoverCalDavCalendars(acct.serverUrl, acct.username, acct.password)
                        if (discovered.isNotEmpty()) mergeDiscoveredCalendars(acct.calendars, discovered) else acct.calendars
                    }.getOrElse { acct.calendars }

                    val syncedCals = refreshedCals.map { cal ->
                        if (!cal.selected) {
                            cal
                        } else {
                            val resources = fetchCalDavCalendarResources(cal.id, acct.username, acct.password)
                            cal.copy(cachedResources = resources)
                        }
                    }

                    storeMutex.withLock {
                        calDavAccounts = calDavAccounts.map { existing ->
                            if (existing.accountName == acct.accountName) {
                                existing.copy(calendars = syncedCals)
                            } else {
                                existing
                            }
                        }.toMutableList()
                        saveExternalStoreLocked()
                        publishStateSnapshot()
                    }
                } catch (e: Exception) {
                    errors++
                    _messages.tryEmit("Sync error (${acct.accountName}): ${e.message ?: "Connection failed"}")
                }
            }

            for (sub in activeSubs) {
                if (!sub.selected) continue
                try {
                    val resp = httpClient.execute(method = "GET", url = sub.url)
                    if (resp.statusCode in 200..299 && resp.body.contains("BEGIN:VCALENDAR", ignoreCase = true)) {
                        storeMutex.withLock {
                            icsSubscriptions = icsSubscriptions.map { existing ->
                                if (existing.calendarId == sub.calendarId) {
                                    existing.copy(cachedIcs = resp.body)
                                } else {
                                    existing
                                }
                            }.toMutableList()
                            saveExternalStoreLocked()
                            publishStateSnapshot()
                        }
                    } else {
                        errors++
                    }
                } catch (e: Exception) {
                    errors++
                    _messages.tryEmit("Sync error (${sub.accountName}): ${e.message ?: "Connection failed"}")
                }
            }

            if (notifyOnComplete && errors == 0) {
                _messages.tryEmit("Calendars synced")
            }
        } finally {
            _isSyncing.value = false
        }
    }

    private fun mergeDiscoveredCalendars(
        existing: List<StoredCalDavCalendarDto>,
        discovered: List<StoredCalDavCalendarDto>
    ): List<StoredCalDavCalendarDto> {
        val existingById = existing.associateBy { it.id.trimEnd('/') }
        return discovered.map { disc ->
            val prev = existingById[disc.id.trimEnd('/')]
            if (prev != null) {
                disc.copy(
                    selected = prev.selected,
                    cachedResources = prev.cachedResources
                )
            } else {
                disc
            }
        }
    }

    private fun discoverCalDavCalendars(
        serverUrl: String,
        username: String,
        password: String
    ): Pair<String, List<StoredCalDavCalendarDto>> {
        val propfindBody = ICalendarCalDavCodec.buildPrincipalDiscoveryPropfindXml()
        var initialResp = runCatching {
            httpClient.execute(
                method = "PROPFIND",
                url = serverUrl,
                username = username,
                password = password,
                depth = "0",
                contentType = "application/xml; charset=utf-8",
                body = propfindBody
            )
        }.getOrNull()

        if (initialResp != null && (initialResp.statusCode == 401 || initialResp.statusCode == 403)) {
            throw IllegalStateException("Authentication failed (HTTP ${initialResp.statusCode}). Check your username and password / app password.")
        }

        var items = initialResp?.takeIf { it.statusCode in 200..299 }
            ?.let { ICalendarCalDavCodec.parseMultistatusXml(it.body) }
            .orEmpty()

        // Try /.well-known/caldav if initial URL didn't yield DAV properties
        if (items.isEmpty() || (items.none { it.principalHref != null || it.calendarHomeHref != null || it.isCalendar })) {
            val origin = extractOrigin(serverUrl)
            if (origin != null) {
                val wellKnownResp = runCatching {
                    httpClient.execute(
                        method = "PROPFIND",
                        url = "$origin/.well-known/caldav",
                        username = username,
                        password = password,
                        depth = "0",
                        contentType = "application/xml; charset=utf-8",
                        body = propfindBody
                    )
                }.getOrNull()
                if (wellKnownResp != null) {
                    if (wellKnownResp.statusCode == 401 || wellKnownResp.statusCode == 403) {
                        throw IllegalStateException("Authentication failed (HTTP ${wellKnownResp.statusCode}). Check your username and password / app password.")
                    }
                    if (wellKnownResp.statusCode in 200..299) {
                        val wkItems = ICalendarCalDavCodec.parseMultistatusXml(wellKnownResp.body)
                        if (wkItems.isNotEmpty()) {
                            initialResp = wellKnownResp
                            items = wkItems
                        }
                    }
                }
            }
        }

        val effectiveBase = initialResp?.finalUrl ?: serverUrl
        if (initialResp == null || initialResp.statusCode !in 200..299) {
            val codeInfo = initialResp?.statusCode?.let { "HTTP $it" } ?: "Could not connect"
            throw IllegalStateException("CalDAV discovery failed at $serverUrl ($codeInfo)")
        }

        // Resolve calendar-home-set URL
        var calendarHomeUrl: String? = items.firstNotNullOfOrNull { it.calendarHomeHref }
            ?.let { ICalendarCalDavCodec.resolveHref(effectiveBase, it) }

        if (calendarHomeUrl == null) {
            val principalUrl = items.firstNotNullOfOrNull { it.principalHref }
                ?.let { ICalendarCalDavCodec.resolveHref(effectiveBase, it) }
            if (principalUrl != null) {
                val principalResp = httpClient.execute(
                    method = "PROPFIND",
                    url = principalUrl,
                    username = username,
                    password = password,
                    depth = "0",
                    contentType = "application/xml; charset=utf-8",
                    body = propfindBody
                )
                if (principalResp.statusCode in 200..299) {
                    val pItems = ICalendarCalDavCodec.parseMultistatusXml(principalResp.body)
                    calendarHomeUrl = pItems.firstNotNullOfOrNull { it.calendarHomeHref }
                        ?.let { ICalendarCalDavCodec.resolveHref(principalResp.finalUrl, it) }
                }
            }
        }

        val homeTarget = calendarHomeUrl ?: effectiveBase
        val listResp = httpClient.execute(
            method = "PROPFIND",
            url = homeTarget,
            username = username,
            password = password,
            depth = "1",
            contentType = "application/xml; charset=utf-8",
            body = ICalendarCalDavCodec.buildCalendarListPropfindXml()
        )
        if (listResp.statusCode !in 200..299) {
            throw IllegalStateException("Failed to list calendars at $homeTarget (HTTP ${listResp.statusCode})")
        }

        val calItems = ICalendarCalDavCodec.parseMultistatusXml(listResp.body)
            .filter { it.isCalendar && !it.isScheduleBoxOrProxy && it.supportsVEvent }

        val calendars = calItems.mapIndexed { index, item ->
            val calUrl = ICalendarCalDavCodec.resolveHref(listResp.finalUrl, item.href)
            val fallbackName = calUrl.trimEnd('/').substringAfterLast('/')
                .let { runCatching { URLDecoder.decode(it, "UTF-8") }.getOrDefault(it) }
                .ifBlank { "Calendar ${index + 1}" }
            val colorId = ColourPalette.parseHexOrCssColor(item.calendarColorHex)
                ?.let { ColourPalette.nearestEventColorId(it) }
            StoredCalDavCalendarDto(
                id = if (calUrl.endsWith("/")) calUrl else "$calUrl/",
                summary = item.displayName ?: fallbackName,
                isPrimary = index == 0,
                canWrite = item.canWrite,
                selected = true,
                colorId = colorId
            )
        }

        return listResp.finalUrl to calendars
    }

    private fun fetchCalDavCalendarResources(
        calendarUrl: String,
        username: String,
        password: String
    ): List<CachedCalDavResourceDto> {
        val minUtc = ICalendarCalDavCodec.formatIcsDate(PlatformTime.today().plusMonths(-24)) + "T000000Z"
        val maxUtc = ICalendarCalDavCodec.formatIcsDate(PlatformTime.today().plusMonths(36)) + "T235959Z"

        var reportResp = httpClient.execute(
            method = "REPORT",
            url = calendarUrl,
            username = username,
            password = password,
            depth = "1",
            contentType = "application/xml; charset=utf-8",
            body = ICalendarCalDavCodec.buildCalendarQueryReportXml(minUtc, maxUtc)
        )

        // Fallback to unfiltered calendar-query REPORT if server rejected time-range
        if (reportResp.statusCode !in 200..299) {
            reportResp = httpClient.execute(
                method = "REPORT",
                url = calendarUrl,
                username = username,
                password = password,
                depth = "1",
                contentType = "application/xml; charset=utf-8",
                body = ICalendarCalDavCodec.buildCalendarQueryReportXml()
            )
        }

        if (reportResp.statusCode in 200..299) {
            val items = ICalendarCalDavCodec.parseMultistatusXml(reportResp.body)
            val resources = mutableListOf<CachedCalDavResourceDto>()
            for (item in items) {
                val ics = item.calendarData ?: continue
                if (!ics.contains("BEGIN:VEVENT", ignoreCase = true)) continue
                val hrefUrl = ICalendarCalDavCodec.resolveHref(reportResp.finalUrl, item.href)
                val uid = extractFirstUidFromIcs(ics)
                    ?: hrefUrl.substringAfterLast('/').removeSuffix(".ics").ifBlank { UUID.randomUUID().toString() }
                resources.add(
                    CachedCalDavResourceDto(
                        uid = uid,
                        hrefUrl = hrefUrl,
                        etag = item.etag,
                        rawIcs = ics
                    )
                )
            }
            return resources
        }

        throw IllegalStateException("CalDAV REPORT failed on $calendarUrl (HTTP ${reportResp.statusCode})")
    }

    private fun extractFirstUidFromIcs(ics: String): String? {
        for (line in ICalendarCalDavCodec.unfoldIcsLines(ics)) {
            if (line.startsWith("UID:", ignoreCase = true) || line.startsWith("UID;", ignoreCase = true)) {
                val colon = line.indexOf(':')
                if (colon > 0) {
                    val v = line.substring(colon + 1).trim()
                    if (v.isNotEmpty()) return v
                }
            }
        }
        return null
    }

    private fun extractOrigin(url: String): String? {
        return try {
            val uri = URI.create(url)
            val scheme = uri.scheme ?: return null
            val auth = uri.rawAuthority ?: return null
            "$scheme://$auth"
        } catch (_: Exception) {
            null
        }
    }

    // -------------------------------------------------------------------------
    // Disk Persistence & State Publishing
    // -------------------------------------------------------------------------

    private fun deduplicateAccountNameLocked(desired: String, replacing: String?): String {
        val existing = buildSet {
            add(localAccountName)
            calDavAccounts.mapTo(this) { it.accountName }
            icsSubscriptions.mapTo(this) { it.accountName }
            if (replacing != null) remove(replacing)
        }
        if (desired !in existing) return desired
        var suffix = 2
        while ("$desired ($suffix)" in existing) {
            suffix++
        }
        return "$desired ($suffix)"
    }

    private fun updateCalDavCachedResourceLocked(
        accountName: String,
        calendarId: String,
        updated: CachedCalDavResourceDto
    ) {
        calDavAccounts = calDavAccounts.map { acct ->
            if (acct.accountName != accountName) {
                acct
            } else {
                acct.copy(
                    calendars = acct.calendars.map { cal ->
                        if (cal.id != calendarId) {
                            cal
                        } else {
                            val list = cal.cachedResources.toMutableList()
                            val idx = list.indexOfFirst { it.uid == updated.uid || it.hrefUrl == updated.hrefUrl }
                            if (idx >= 0) list[idx] = updated else list.add(updated)
                            cal.copy(cachedResources = list)
                        }
                    }
                )
            }
        }.toMutableList()
    }

    private fun removeCalDavCachedResourceLocked(
        accountName: String,
        calendarId: String,
        uid: String
    ) {
        calDavAccounts = calDavAccounts.map { acct ->
            if (acct.accountName != accountName) {
                acct
            } else {
                acct.copy(
                    calendars = acct.calendars.map { cal ->
                        if (cal.id != calendarId) {
                            cal
                        } else {
                            cal.copy(cachedResources = cal.cachedResources.filterNot { it.uid == uid })
                        }
                    }
                )
            }
        }.toMutableList()
    }

    private fun loadStoresFromDisk() {
        try {
            if (localStoreFile.exists()) {
                val dto = json.decodeFromString<LocalDesktopCalendarStoreDto>(localStoreFile.readText())
                localAccountEnabled = dto.accountEnabled
                localPrimarySelected = dto.primaryCalendarSelected
                localMasterEvents = dto.events.toMutableList()
            }
        } catch (_: Exception) {
        }
        try {
            if (externalStoreFile.exists()) {
                val ext = json.decodeFromString<ExternalDesktopCalendarsStoreDto>(externalStoreFile.readText())
                calDavAccounts = ext.calDavAccounts.toMutableList()
                icsSubscriptions = ext.icsSubscriptions.toMutableList()
            }
        } catch (_: Exception) {
        }
    }

    private fun saveLocalStoreLocked() {
        try {
            configDir.mkdirs()
            localStoreFile.writeText(
                json.encodeToString(
                    LocalDesktopCalendarStoreDto(
                        accountEnabled = localAccountEnabled,
                        primaryCalendarSelected = localPrimarySelected,
                        events = localMasterEvents
                    )
                )
            )
        } catch (_: Exception) {
        }
    }

    private fun saveExternalStoreLocked() {
        try {
            configDir.mkdirs()
            externalStoreFile.writeText(
                json.encodeToString(
                    ExternalDesktopCalendarsStoreDto(
                        calDavAccounts = calDavAccounts,
                        icsSubscriptions = icsSubscriptions
                    )
                )
            )
            // Restrict file permissions to owner-only (0600) so CalDAV passwords stay private on multi-user systems
            externalStoreFile.setReadable(false, false)
            externalStoreFile.setReadable(true, true)
            externalStoreFile.setWritable(false, false)
            externalStoreFile.setWritable(true, true)
        } catch (_: Exception) {
        }
    }

    private fun publishStateSnapshot() {
        val allAccounts = mutableListOf<CalendarAccount>()
        val calMap = LinkedHashMap<String, List<CalendarEntry>>()
        val removable = LinkedHashSet<String>()

        // 1. Built-in Local Calendar
        allAccounts.add(CalendarAccount(name = localAccountName, enabled = localAccountEnabled))
        calMap[localAccountName] = listOf(
            CalendarEntry(
                id = localCalendarId,
                accountName = localAccountName,
                summary = "Primary calendar",
                isPrimary = true,
                canWrite = true,
                selected = localPrimarySelected
            )
        )

        // 2. Connected CalDAV Accounts
        for (acct in calDavAccounts) {
            allAccounts.add(CalendarAccount(name = acct.accountName, enabled = acct.enabled))
            removable.add(acct.accountName)
            calMap[acct.accountName] = acct.calendars.map { cal ->
                CalendarEntry(
                    id = cal.id,
                    accountName = acct.accountName,
                    summary = cal.summary,
                    isPrimary = cal.isPrimary,
                    canWrite = cal.canWrite,
                    selected = cal.selected
                )
            }
        }

        // 3. Subscribed .ics Feeds (read-only)
        for (sub in icsSubscriptions) {
            allAccounts.add(CalendarAccount(name = sub.accountName, enabled = sub.enabled))
            removable.add(sub.accountName)
            calMap[sub.accountName] = listOf(
                CalendarEntry(
                    id = sub.calendarId,
                    accountName = sub.accountName,
                    summary = sub.summary,
                    isPrimary = false,
                    canWrite = false,
                    selected = sub.selected
                )
            )
        }

        _accounts.value = allAccounts
        _calendarsByAccount.value = calMap
        _removableAccounts.value = removable
        _showDesktopGoogleReadOnlyNotice.value = icsSubscriptions.any { isGoogleCalendarSubscription(it) }

        // Aggregate events from all enabled accounts & selected calendars
        val combinedEvents = mutableListOf<CalendarEvent>()

        if (localAccountEnabled && localPrimarySelected) {
            for (ev in localMasterEvents) {
                expandLocalRecurrence(ev, combinedEvents)
            }
        }

        for (acct in calDavAccounts) {
            if (!acct.enabled) continue
            for (cal in acct.calendars) {
                if (!cal.selected) continue
                for (res in cal.cachedResources) {
                    val parsed = runCatching {
                        ICalendarCalDavCodec.parseIcsCalendar(
                            icsText = res.rawIcs,
                            accountName = acct.accountName,
                            calendarId = cal.id,
                            defaultColorId = cal.colorId,
                            canModify = cal.canWrite,
                            tzResolver = ::resolveJvmTimeZone
                        )
                    }.getOrNull()
                    if (parsed != null) {
                        combinedEvents.addAll(parsed.events)
                    }
                }
            }
        }

        for (sub in icsSubscriptions) {
            if (!sub.enabled || !sub.selected || sub.cachedIcs.isBlank()) continue
            val parsed = runCatching {
                ICalendarCalDavCodec.parseIcsCalendar(
                    icsText = sub.cachedIcs,
                    accountName = sub.accountName,
                    calendarId = sub.calendarId,
                    defaultColorId = sub.colorId,
                    canModify = false,
                    tzResolver = ::resolveJvmTimeZone
                )
            }.getOrNull()
            if (parsed != null) {
                combinedEvents.addAll(parsed.events)
            }
        }

        combinedEvents.sortBy { it.startEpochMs }
        _events.value = combinedEvents
    }

    private fun isGoogleCalendarSubscription(sub: StoredIcsSubscriptionDto): Boolean {
        return sub.url.contains("google.com", ignoreCase = true) ||
            sub.url.contains("googleusercontent.com", ignoreCase = true) ||
            sub.cachedIcs.contains("Google Inc//Google Calendar", ignoreCase = true) ||
            sub.accountName.contains("google", ignoreCase = true) ||
            sub.accountName.contains("@gmail.com", ignoreCase = true) ||
            sub.summary.contains("google", ignoreCase = true) ||
            sub.summary.contains("@gmail.com", ignoreCase = true)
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

    private fun resolveJvmTimeZone(tzId: String, localDt: SimpleDateTime): Long? {
        val mappedId = windowsToIanaZoneMap[tzId] ?: tzId
        val zone = runCatching { ZoneId.of(mappedId) }.getOrNull() ?: return null
        return runCatching {
            val ldt = LocalDateTime.of(
                localDt.date.year,
                localDt.date.month,
                localDt.date.day,
                localDt.hour.coerceIn(0, 23),
                localDt.minute.coerceIn(0, 59),
                localDt.second.coerceIn(0, 59)
            )
            ldt.atZone(zone).toInstant().toEpochMilli()
        }.getOrNull()
    }

    private fun pickIcsFileWithNativeDialog(saveMode: Boolean, defaultFileName: String?): File? {
        var chosen: File? = null
        val task = Runnable {
            val dialog = FileDialog(
                null as Frame?,
                if (saveMode) "Export Calendar (.ics)" else "Import Calendar (.ics)",
                if (saveMode) FileDialog.SAVE else FileDialog.LOAD
            )
            dialog.filenameFilter = FilenameFilter { _, name ->
                name.endsWith(".ics", ignoreCase = true) || name.endsWith(".ical", ignoreCase = true)
            }
            if (defaultFileName != null) {
                dialog.file = defaultFileName
            }
            dialog.isVisible = true
            val dir = dialog.directory
            val file = dialog.file
            if (dir != null && file != null) {
                chosen = File(dir, file)
            }
            dialog.dispose()
        }
        if (EventQueue.isDispatchThread()) {
            task.run()
        } else {
            runCatching { EventQueue.invokeAndWait(task) }
        }
        return chosen
    }

    companion object {
        private val windowsToIanaZoneMap = mapOf(
            "Pacific Standard Time" to "America/Los_Angeles",
            "Mountain Standard Time" to "America/Denver",
            "US Mountain Standard Time" to "America/Phoenix",
            "Central Standard Time" to "America/Chicago",
            "Eastern Standard Time" to "America/New_York",
            "Atlantic Standard Time" to "America/Halifax",
            "GMT Standard Time" to "Europe/London",
            "W. Europe Standard Time" to "Europe/Berlin",
            "Romance Standard Time" to "Europe/Paris",
            "Central European Standard Time" to "Europe/Warsaw",
            "E. Europe Standard Time" to "Europe/Bucharest",
            "AUS Eastern Standard Time" to "Australia/Sydney",
            "Tokyo Standard Time" to "Asia/Tokyo",
            "China Standard Time" to "Asia/Shanghai",
            "India Standard Time" to "Asia/Kolkata",
            "UTC" to "UTC"
        )
    }
}

class JvmPlatformEnvironment : PlatformEnvironment {
    override val appPlatform: AppPlatform = AppPlatform.DESKTOP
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
