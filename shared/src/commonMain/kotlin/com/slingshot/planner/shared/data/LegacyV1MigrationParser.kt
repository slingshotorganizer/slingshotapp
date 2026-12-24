/*
 * Slingshot Organizer
 * Copyright (C) 2021-2026 Slingshot Collective
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.slingshot.planner.shared.data

import com.slingshot.planner.shared.model.CalendarEvent
import com.slingshot.planner.shared.model.MenstrualRecord
import com.slingshot.planner.shared.model.SimpleDate
import com.slingshot.planner.shared.model.SimpleDateTime
import com.slingshot.planner.shared.platform.PlatformTime
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject

/**
 * Pure multiplatform migration & compatibility helpers ensuring a zero-data-loss upgrade
 * from legacy Slingshot Organizer 1.x (`versionCode` <= 15) to 2.x:
 *
 * 1. Parses legacy `files/menstrual_events` (`ArrayList<MenstrualEvent>.toString()`).
 * 2. Discovers previously configured 1.x Google accounts & calendar selection keys from
 *    `<package>_preferences.xml` (`settings_account_*`, `<email>_CALENDAR_LIST`, `settings_calendar_*`).
 * 3. Recognizes 1.x's timed all-day event encoding (`00:00:00` .. `23:59:59`).
 * 4. Extracts any local/offline unsynced 1.x calendar events (events saved in `<calendarId>` JSON
 *    without a Google `id`, or queued in `OPERATION_QUEUE`, including repairing 1.x's
 *    `SlingshotEvent.toString()` `}"span":` JSON typo) so they can be inserted into
 *    Android's native `CalendarContract` on first upgrade.
 */
object LegacyV1MigrationParser {

    const val LEGACY_CALENDAR_LIST_SUFFIX = "_CALENDAR_LIST"
    const val LEGACY_OPERATION_QUEUE_KEY = "OPERATION_QUEUE"
    const val PREFIX_ACCOUNT = "settings_account_"
    const val PREFIX_ACCOUNT_ENABLED_LEGACY_UNUSED = "settings_account_enabled_"
    const val KEY_LEGACY_ACCOUNT_NAME_PLACEHOLDER = "settings_account_name"
    const val PREFIX_CALENDAR = "settings_calendar_"

    private val lenientJson = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    private val unixEpochOriginDays = SimpleDate(1970, 1, 1).toEpochDays()

    private val dateOnlyRegex = Regex("""^(\d{4})-(\d{2})-(\d{2})$""")
    private val rfc3339Regex = Regex(
        """^(\d{4})-(\d{2})-(\d{2})[Tt ](\d{2}):(\d{2}):(\d{2})(?:\.(\d{1,9}))?(?:([Zz])|([+-])(\d{2}):?(\d{2}))?$"""
    )

    /**
     * Parses `files/menstrual_events` written by either legacy 1.x (`[{"date":"1467849600000","event":"flow"}, ...]`)
     * or 2.x, tolerating individual malformed elements without dropping valid records.
     */
    fun parseMenstrualRecordsJson(raw: String): List<MenstrualRecord> {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return emptyList()
        val array = runCatching { lenientJson.parseToJsonElement(trimmed).jsonArray }.getOrNull()
            ?: return emptyList()
        return array.mapNotNull { item ->
            runCatching {
                val obj = item.jsonObject
                val dateMs = obj["date"].asStringOrNull()?.trim()?.toLongOrNull()
                    ?: return@runCatching null
                val ev = obj["event"].asStringOrNull()?.trim()?.ifBlank { "flow" } ?: "flow"
                MenstrualRecord(date = dateMs, event = ev)
            }.getOrNull()
        }
    }

    /**
     * Discovers Google account names previously persisted by Slingshot 1.x in `SharedPreferences`.
     */
    fun discoverLegacyAccountNames(allPrefs: Map<String, Any?>): List<String> {
        val discovered = LinkedHashSet<String>()
        for (key in allPrefs.keys) {
            when {
                key.endsWith(LEGACY_CALENDAR_LIST_SUFFIX) -> {
                    val acct = key.removeSuffix(LEGACY_CALENDAR_LIST_SUFFIX).trim()
                    if (acct.contains('@')) discovered.add(acct)
                }
                key.startsWith(PREFIX_ACCOUNT) &&
                    key != KEY_LEGACY_ACCOUNT_NAME_PLACEHOLDER &&
                    !key.startsWith(PREFIX_ACCOUNT_ENABLED_LEGACY_UNUSED) -> {
                    val acct = key.removePrefix(PREFIX_ACCOUNT).trim()
                    if (acct.contains('@')) discovered.add(acct)
                }
            }
        }
        return discovered.toList()
    }

    /**
     * Parses legacy `<accountName>_CALENDAR_LIST` (`CalendarList` JSON) into a map of
     * normalized calendar summary (`summary.trim().lowercase()`) -> legacy Google `calendar.id`,
     * and returns all `(calendarId, summary)` entries in order.
     */
    fun parseLegacyCalendarListEntries(calendarListJson: String?): List<Pair<String, String>> {
        if (calendarListJson.isNullOrBlank()) return emptyList()
        val root = runCatching { lenientJson.parseToJsonElement(calendarListJson).jsonObject }.getOrNull()
            ?: return emptyList()
        val items = (root["items"] as? JsonArray) ?: return emptyList()
        return items.mapNotNull { el ->
            val obj = el as? JsonObject ?: return@mapNotNull null
            val id = obj["id"].asStringOrNull()?.trim().orEmpty()
            if (id.isBlank()) return@mapNotNull null
            val summary = obj["summary"].asStringOrNull()?.trim().orEmpty()
            id to summary
        }
    }

    /**
     * Legacy 1.x `AddEventDialog` encoded all-day events as timed DateTimes starting at
     * local `00:00:00` and ending at local `23:59:59.999` (whereas 1.x's `TimePicker` always
     * set `second = 0`). Detecting `00:00:00` .. `23:59:59` preserves all-day display and editing
     * for events created in 1.x.
     */
    fun isLegacy1xTimedAllDay(startEpochMs: Long, endEpochMs: Long): Boolean {
        if (endEpochMs < startEpochMs) return false
        val startLocal = PlatformTime.epochMsToLocalDateTime(startEpochMs)
        val endLocal = PlatformTime.epochMsToLocalDateTime(endEpochMs)
        return startLocal.hour == 0 && startLocal.minute == 0 && startLocal.second == 0 &&
            endLocal.hour == 23 && endLocal.minute == 59 && endLocal.second == 59
    }

    /**
     * Stable deduplication fingerprint for a migrated legacy unsynced event.
     */
    fun eventMigrationFingerprint(event: CalendarEvent): String =
        "${event.accountName.trim().lowercase()}|${event.calendarId.trim()}|${event.summary.trim()}|${event.startEpochMs}|${event.endEpochMs}"

    /**
     * Extracts any local/offline unsynced calendar events saved by Slingshot 1.x in `SharedPreferences`
     * (either inside cached `<calendarId>` Google `Events` JSON where `id` is missing/blank, or
     * inside `OPERATION_QUEUE` `ADD` operations).
     */
    fun extractUnsyncedV1Events(allPrefs: Map<String, Any?>): List<CalendarEvent> {
        if (allPrefs.isEmpty()) return emptyList()

        // 1. Map known 1.x calendarIds -> owning Google accountName from `<account>_CALENDAR_LIST`
        val calendarToAccount = LinkedHashMap<String, String>()
        val legacyAccounts = discoverLegacyAccountNames(allPrefs)
        for (account in legacyAccounts) {
            val rawList = allPrefs[account + LEGACY_CALENDAR_LIST_SUFFIX] as? String
            for ((calId, _) in parseLegacyCalendarListEntries(rawList)) {
                calendarToAccount.putIfAbsent(calId, account)
            }
            // Primary calendar ID in Google Calendar is typically the account email itself
            calendarToAccount.putIfAbsent(account, account)
        }
        // Also infer calendarId -> accountName from `settings_calendar_<account>_<calendarId>` keys
        for (key in allPrefs.keys) {
            if (!key.startsWith(PREFIX_CALENDAR)) continue
            val rest = key.removePrefix(PREFIX_CALENDAR)
            val matchedAccount = legacyAccounts.firstOrNull { acct -> rest.startsWith("${acct}_") }
            if (matchedAccount != null) {
                val calId = rest.removePrefix("${matchedAccount}_").trim()
                if (calId.isNotBlank()) {
                    calendarToAccount.putIfAbsent(calId, matchedAccount)
                }
            }
        }

        val extractedByFingerprint = LinkedHashMap<String, CalendarEvent>()

        // 2. Scan cached `<calendarId>` Google `Events` JSON blobs for items without a server `id`
        for ((key, rawValue) in allPrefs) {
            if (rawValue !is String) continue
            if (key == LEGACY_OPERATION_QUEUE_KEY ||
                key.endsWith(LEGACY_CALENDAR_LIST_SUFFIX) ||
                key.startsWith("settings_") ||
                key.startsWith("slingshot_")
            ) {
                continue
            }
            val trimmed = rawValue.trim()
            if (!trimmed.startsWith("{") || !trimmed.contains("\"items\"")) continue

            val root = runCatching { lenientJson.parseToJsonElement(trimmed) as? JsonObject }.getOrNull()
                ?: continue
            val items = root["items"] as? JsonArray ?: continue
            val accountName = calendarToAccount[key]
                ?: key.takeIf { it.contains('@') && !it.contains("calendar.google.com") }
                ?: legacyAccounts.firstOrNull().orEmpty()

            for (item in items) {
                val evObj = item as? JsonObject ?: continue
                val existingId = evObj["id"].asStringOrNull()?.trim().orEmpty()
                // Synced events always carry a non-empty Google server `id`; missing/blank `id` means unsynced local 1.x event
                if (existingId.isNotBlank()) continue

                val parsed = parseGoogleEventJsonObject(
                    accountName = accountName,
                    calendarId = key,
                    evObj = evObj
                ) ?: continue
                extractedByFingerprint.putIfAbsent(eventMigrationFingerprint(parsed), parsed)
            }
        }

        // 3. Also scan `OPERATION_QUEUE` for pending `ADD` (type 2) events.
        // Note: legacy 1.x `SlingshotEvent.toString()` appended an extra `}` instead of `,` after
        // `event.toString()` (`"\"event\":" + event.toString() + "}" + "\"span\":" + span + "}"`),
        // producing `}}"span":` at the boundary of `event` and `"span"`.
        val rawQueue = (allPrefs[LEGACY_OPERATION_QUEUE_KEY] as? String)?.trim().orEmpty()
        if (rawQueue.startsWith("[")) {
            val repairedQueue = rawQueue.replace("}}\"span\":", "},\"span\":")
            val queueArray = runCatching { lenientJson.parseToJsonElement(repairedQueue) as? JsonArray }.getOrNull()
            if (queueArray != null) {
                for (opEl in queueArray) {
                    val opObj = opEl as? JsonObject ?: continue
                    val opType = opObj["operation_type"].asStringOrNull()?.trim()?.toIntOrNull() ?: continue
                    if (opType != 2) continue // 2 == CalendarOperation.ADD
                    val slingshotEv = opObj["slingshot_event"] as? JsonObject ?: continue
                    val evObj = slingshotEv["event"] as? JsonObject ?: continue
                    val existingId = evObj["id"].asStringOrNull()?.trim().orEmpty()
                    if (existingId.isNotBlank()) continue

                    val calId = slingshotEv["calendar_id"].asStringOrNull()?.trim().orEmpty()
                    val acct = slingshotEv["account_name"].asStringOrNull()?.trim()
                        ?.ifBlank { calendarToAccount[calId].orEmpty() }
                        .orEmpty()
                    val parsed = parseGoogleEventJsonObject(
                        accountName = acct,
                        calendarId = calId,
                        evObj = evObj
                    ) ?: continue
                    extractedByFingerprint.putIfAbsent(eventMigrationFingerprint(parsed), parsed)
                }
            }
        }

        return extractedByFingerprint.values.toList()
    }

    private fun parseGoogleEventJsonObject(
        accountName: String,
        calendarId: String,
        evObj: JsonObject
    ): CalendarEvent? {
        val rawSummary = evObj["summary"].asStringOrNull().orEmpty()
        val summary = stripLegacyDayExpansionSuffix(rawSummary)
        val description = evObj["description"].asStringOrNull().orEmpty()

        val startObj = evObj["start"] as? JsonObject ?: return null
        val endObj = evObj["end"] as? JsonObject

        val startParsed = parseEventDateTime(startObj, isEndOfDateOnly = false) ?: return null
        val endParsed = endObj?.let { parseEventDateTime(it, isEndOfDateOnly = true) }

        val startMs = startParsed.first
        val endMs = (endParsed?.first ?: (startMs + 3_600_000L)).coerceAtLeast(startMs)
        val isDateOnly = startParsed.second
        val isAllDay = isDateOnly || isLegacy1xTimedAllDay(startMs, endMs)

        val rawColorId = evObj["colorId"].asStringOrNull()?.trim()
        val colorId = rawColorId?.takeIf { it.isNotBlank() && it != "0" }

        val recurrenceFreq = parseRecurrenceFreq(evObj["recurrence"])
        val reminderMinutes = parseReminderMinutes(evObj["reminders"])

        return CalendarEvent(
            id = "",
            accountName = accountName,
            calendarId = calendarId,
            summary = summary,
            displaySummary = summary,
            description = description,
            startEpochMs = startMs,
            endEpochMs = endMs,
            isAllDay = isAllDay,
            colorId = colorId,
            recurrenceFreq = recurrenceFreq,
            reminderMinutes = reminderMinutes,
            canModify = true
        )
    }

    private fun parseEventDateTime(dtObj: JsonObject, isEndOfDateOnly: Boolean): Pair<Long, Boolean>? {
        val dateTimeEl = dtObj["dateTime"]
        val dateTimeMs = parseDateTimeElement(dateTimeEl, dateOnly = false)
        if (dateTimeMs != null) {
            return dateTimeMs to false
        }

        val dateEl = dtObj["date"]
        val rawDateStr = dateEl.asStringOrNull()?.trim()
        if (!rawDateStr.isNullOrBlank()) {
            val match = dateOnlyRegex.matchEntire(rawDateStr)
            if (match != null) {
                val y = match.groupValues[1].toInt()
                val m = match.groupValues[2].toInt()
                val d = match.groupValues[3].toInt()
                val simpleDate = SimpleDate(y, m, d)
                val targetDate = if (isEndOfDateOnly) simpleDate.plusDays(-1) else simpleDate
                val ms = if (isEndOfDateOnly) {
                    PlatformTime.localDateTimeToEpochMs(SimpleDateTime(targetDate, 23, 59, 59))
                } else {
                    PlatformTime.localDateTimeToEpochMs(SimpleDateTime(targetDate, 0, 0, 0))
                }
                return ms to true
            }
        }
        val dateMs = parseDateTimeElement(dateEl, dateOnly = true)
        if (dateMs != null) {
            return dateMs to true
        }
        return null
    }

    private fun parseDateTimeElement(element: JsonElement?, dateOnly: Boolean): Long? {
        if (element == null || element is JsonNull) return null
        if (element is JsonObject) {
            // Fallback in case a DateTime bean was ever serialized as {"value": 1467849600000}
            val numeric = element["value"].asStringOrNull()?.trim()?.toLongOrNull()
            if (numeric != null) return numeric
        }
        val text = element.asStringOrNull()?.trim().orEmpty()
        if (text.isEmpty()) return null
        text.toLongOrNull()?.let { return it }
        return if (dateOnly) {
            val m = dateOnlyRegex.matchEntire(text) ?: return null
            val date = SimpleDate(m.groupValues[1].toInt(), m.groupValues[2].toInt(), m.groupValues[3].toInt())
            PlatformTime.localDateTimeToEpochMs(SimpleDateTime(date, 0, 0, 0))
        } else {
            parseRfc3339ToEpochMs(text)
        }
    }

    fun parseRfc3339ToEpochMs(raw: String): Long? {
        val m = rfc3339Regex.matchEntire(raw.trim()) ?: return null
        val year = m.groupValues[1].toIntOrNull() ?: return null
        val month = m.groupValues[2].toIntOrNull() ?: return null
        val day = m.groupValues[3].toIntOrNull() ?: return null
        val hour = m.groupValues[4].toIntOrNull() ?: return null
        val minute = m.groupValues[5].toIntOrNull() ?: return null
        val second = m.groupValues[6].toIntOrNull() ?: return null
        val frac = m.groupValues[7]
        val millis = if (frac.isEmpty()) {
            0L
        } else {
            frac.take(3).padEnd(3, '0').toLongOrNull() ?: 0L
        }
        val zFlag = m.groupValues[8]
        val sign = m.groupValues[9]
        val tzHour = m.groupValues[10]
        val tzMin = m.groupValues[11]

        if (zFlag.isEmpty() && sign.isEmpty()) {
            // Floating local time without offset
            return PlatformTime.localDateTimeToEpochMs(
                SimpleDateTime(SimpleDate(year, month, day), hour, minute, second)
            ) + millis
        }

        val offsetSeconds = if (zFlag.isNotEmpty()) {
            0L
        } else {
            val total = (tzHour.toLongOrNull() ?: 0L) * 3_600L + (tzMin.toLongOrNull() ?: 0L) * 60L
            if (sign == "-") -total else total
        }

        val daysSinceUnixEpoch = SimpleDate(year, month, day).toEpochDays() - unixEpochOriginDays
        val utcSeconds = daysSinceUnixEpoch * 86_400L +
            hour * 3_600L +
            minute * 60L +
            second -
            offsetSeconds
        return utcSeconds * 1_000L + millis
    }

    private fun parseRecurrenceFreq(element: JsonElement?): String {
        val arr = element as? JsonArray ?: return "NONE"
        for (item in arr) {
            val line = item.asStringOrNull()?.trim().orEmpty()
            if (line.contains("FREQ=", ignoreCase = true)) {
                val idx = line.uppercase().indexOf("FREQ=")
                val freq = if (idx >= 0) {
                    line.substring(idx + 5).substringBefore(';').trim().uppercase()
                } else {
                    ""
                }
                if (freq.isNotBlank()) return freq
            }
        }
        return "NONE"
    }

    private fun parseReminderMinutes(element: JsonElement?): Int {
        val obj = element as? JsonObject ?: return -1
        val overrides = obj["overrides"] as? JsonArray ?: return -1
        for (item in overrides) {
            val rem = item as? JsonObject ?: continue
            val mins = rem["minutes"].asStringOrNull()?.trim()?.toIntOrNull()
            if (mins != null && mins >= 0) return mins
        }
        return -1
    }

    fun stripLegacyDayExpansionSuffix(raw: String): String {
        val idx = raw.indexOf(" (Day ")
        return if (idx > 0 && raw.endsWith(")")) raw.substring(0, idx) else raw
    }

    private fun JsonElement?.asStringOrNull(): String? {
        val prim = this as? JsonPrimitive ?: return null
        if (this is JsonNull) return null
        return prim.content
    }
}
