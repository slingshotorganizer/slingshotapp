/*
 * Slingshot Organizer
 * Copyright (C) 2021-2026 Slingshot Collective
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.slingshot.planner.shared.data

import com.slingshot.planner.shared.model.CalendarEvent
import com.slingshot.planner.shared.model.SimpleDate
import com.slingshot.planner.shared.model.SimpleDateTime
import com.slingshot.planner.shared.platform.PlatformTime

/**
 * Pure Kotlin Multiplatform RFC 5545 iCalendar (`.ics`) & RFC 4791 CalDAV XML codec.
 *
 * Supports:
 * - Parsing `.ics` files, Google Calendar / Proton / Nextcloud `.ics` feeds, and CalDAV `calendar-data`
 *   (including line unfolding, `VTIMEZONE` offsets + platform `TZID` hook, all-day exclusive `DTEND`,
 *   `DURATION`, `RRULE` with `FREQ`/`INTERVAL`/`COUNT`/`UNTIL`/`BYDAY`, `EXDATE`, `RECURRENCE-ID`
 *   overrides, `VALARM` reminders, and `COLOR` / `X-APPLE-CALENDAR-COLOR`).
 * - Generating RFC 5545 `VCALENDAR` / `VEVENT` payloads for CalDAV `PUT`, single-instance `EXDATE`
 *   deletions, and `.ics` file export.
 * - Building and parsing WebDAV / CalDAV `PROPFIND` and `REPORT` multistatus XML documents across
 *   Nextcloud/SabreDAV, Radicale, Baïkal, Fastmail, Apple iCloud, SOGo, and Google CalDAV.
 */
object ICalendarCalDavCodec {

    data class ParsedIcsCalendar(
        val calendarName: String?,
        val calendarColorId: String?,
        val events: List<CalendarEvent>
    )

    data class DavResponseItem(
        val href: String,
        val statusOk: Boolean,
        val displayName: String? = null,
        val principalHref: String? = null,
        val calendarHomeHref: String? = null,
        val isCalendar: Boolean = false,
        val isScheduleBoxOrProxy: Boolean = false,
        val supportsVEvent: Boolean = true,
        val canWrite: Boolean = true,
        val calendarColorHex: String? = null,
        val etag: String? = null,
        val calendarData: String? = null
    )

    private data class IcsProperty(
        val name: String,
        val params: Map<String, String>,
        val value: String
    )

    private data class ParsedDateTime(
        val epochMs: Long,
        val localDate: SimpleDate,
        val isDateOnly: Boolean
    )

    private data class ParsedRRule(
        val freq: String,
        val interval: Int = 1,
        val count: Int? = null,
        val untilEpochMs: Long? = null,
        val byDays: List<ByDaySpec> = emptyList()
    )

    private data class ByDaySpec(
        val ordinal: Int?,       // e.g. 1 for "1TU", -1 for "-1FR", null for "MO"
        val weekdayMondayZero: Int // 0 = MO .. 6 = SU
    )

    private data class RawVEvent(
        val uid: String,
        val summary: String,
        val description: String,
        val location: String,
        val status: String,
        val start: ParsedDateTime,
        val end: ParsedDateTime?,
        val durationMs: Long?,
        val rrule: ParsedRRule?,
        val exDateDays: Set<SimpleDate>,
        val recurrenceIdDay: SimpleDate?,
        val reminderMinutes: Int,
        val colorId: String?
    )

    /**
     * Normalizes `webcal://` and `webcals://` subscription links to `https://`.
     */
    fun normalizeIcsSubscriptionUrl(rawUrl: String): String {
        val trimmed = rawUrl.trim()
        return when {
            trimmed.startsWith("webcal://", ignoreCase = true) ->
                "https://" + trimmed.substring("webcal://".length)
            trimmed.startsWith("webcals://", ignoreCase = true) ->
                "https://" + trimmed.substring("webcals://".length)
            !trimmed.contains("://") && trimmed.isNotBlank() ->
                "https://$trimmed"
            else -> trimmed
        }
    }

    /**
     * Normalizes a user-entered CalDAV server URL (defaulting bare hosts to `https://`).
     */
    fun normalizeCalDavServerUrl(rawUrl: String): String {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) return ""
        return if (trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true)
        ) {
            trimmed
        } else {
            "https://$trimmed"
        }
    }

    /**
     * Resolves a relative or root-relative WebDAV `<d:href>` against [baseUrl].
     */
    fun resolveHref(baseUrl: String, href: String): String {
        val cleanHref = href.trim()
        if (cleanHref.startsWith("http://", ignoreCase = true) ||
            cleanHref.startsWith("https://", ignoreCase = true)
        ) {
            return cleanHref
        }
        val schemeSplit = baseUrl.indexOf("://")
        if (schemeSplit <= 0) return cleanHref
        val authorityStart = schemeSplit + 3
        val pathSlash = baseUrl.indexOf('/', authorityStart)
        val origin = if (pathSlash >= 0) baseUrl.substring(0, pathSlash) else baseUrl
        return if (cleanHref.startsWith("/")) {
            "$origin$cleanHref"
        } else {
            val baseDir = if (pathSlash >= 0) {
                baseUrl.substring(0, baseUrl.lastIndexOf('/').coerceAtLeast(pathSlash) + 1)
            } else {
                "$origin/"
            }
            "$baseDir$cleanHref"
        }
    }

    // -------------------------------------------------------------------------
    // RFC 5545 Parsing
    // -------------------------------------------------------------------------

    fun parseIcsCalendar(
        icsText: String,
        accountName: String,
        calendarId: String,
        defaultColorId: String? = null,
        canModify: Boolean = true,
        windowStartDate: SimpleDate = PlatformTime.today().plusMonths(-24),
        windowEndDate: SimpleDate = PlatformTime.today().plusMonths(36),
        tzResolver: ((tzId: String, localDt: SimpleDateTime) -> Long?)? = null
    ): ParsedIcsCalendar {
        val lines = unfoldIcsLines(icsText)
        val vtimezoneOffsetsSeconds = parseVTimezoneOffsets(lines)

        var calName: String? = null
        var calColorHex: String? = null

        val rawVEvents = mutableListOf<RawVEvent>()
        var inVCalendar = false
        var inVEvent = false
        var inVAlarm = false
        var currentEventProps = mutableListOf<IcsProperty>()
        var currentAlarmTriggers = mutableListOf<IcsProperty>()

        for (line in lines) {
            val prop = parsePropertyLine(line) ?: continue
            when {
                prop.name == "BEGIN" && prop.value.equals("VCALENDAR", ignoreCase = true) -> {
                    inVCalendar = true
                }
                prop.name == "END" && prop.value.equals("VCALENDAR", ignoreCase = true) -> {
                    inVCalendar = false
                }
                prop.name == "BEGIN" && prop.value.equals("VEVENT", ignoreCase = true) -> {
                    inVEvent = true
                    inVAlarm = false
                    currentEventProps = mutableListOf()
                    currentAlarmTriggers = mutableListOf()
                }
                prop.name == "END" && prop.value.equals("VEVENT", ignoreCase = true) -> {
                    if (inVEvent) {
                        buildRawVEvent(
                            props = currentEventProps,
                            alarmTriggers = currentAlarmTriggers,
                            vtimezoneOffsetsSeconds = vtimezoneOffsetsSeconds,
                            tzResolver = tzResolver
                        )?.let { rawVEvents.add(it) }
                    }
                    inVEvent = false
                    inVAlarm = false
                }
                inVEvent && prop.name == "BEGIN" && prop.value.equals("VALARM", ignoreCase = true) -> {
                    inVAlarm = true
                }
                inVEvent && prop.name == "END" && prop.value.equals("VALARM", ignoreCase = true) -> {
                    inVAlarm = false
                }
                inVAlarm -> {
                    if (prop.name == "TRIGGER") {
                        currentAlarmTriggers.add(prop)
                    }
                }
                inVEvent -> {
                    currentEventProps.add(prop)
                }
                inVCalendar -> {
                    when (prop.name) {
                        "X-WR-CALNAME", "NAME" -> if (calName.isNullOrBlank()) {
                            calName = unescapeIcsText(prop.value).trim()
                        }
                        "COLOR", "X-APPLE-CALENDAR-COLOR" -> if (calColorHex.isNullOrBlank()) {
                            calColorHex = prop.value.trim()
                        }
                    }
                }
            }
        }

        val resolvedCalColorId = ColourPalette.parseHexOrCssColor(calColorHex)
            ?.let { ColourPalette.nearestEventColorId(it) }
            ?: defaultColorId

        val byUid = rawVEvents
            .filter { !it.status.equals("CANCELLED", ignoreCase = true) }
            .groupBy { it.uid }

        val outEvents = mutableListOf<CalendarEvent>()
        val windowStartMs = PlatformTime.localDateTimeToEpochMs(SimpleDateTime(windowStartDate, 0, 0, 0))
        val windowEndMs = PlatformTime.localDateTimeToEpochMs(SimpleDateTime(windowEndDate, 23, 59, 59))

        for ((uid, group) in byUid) {
            val masters = group.filter { it.recurrenceIdDay == null }
            val overridesByDay = group
                .filter { it.recurrenceIdDay != null }
                .associateBy { it.recurrenceIdDay!! }

            if (masters.isEmpty()) {
                // Orphan override instances without master in feed
                for (ov in group) {
                    outEvents.add(
                        rawToCalendarEvent(
                            raw = ov,
                            id = "${uid}_${ov.start.localDate.toStorageKey()}",
                            recurringId = uid,
                            accountName = accountName,
                            calendarId = calendarId,
                            fallbackColorId = resolvedCalColorId,
                            canModify = canModify
                        )
                    )
                }
                continue
            }

            for (master in masters) {
                if (master.rrule == null) {
                    outEvents.add(
                        rawToCalendarEvent(
                            raw = master,
                            id = uid,
                            recurringId = null,
                            accountName = accountName,
                            calendarId = calendarId,
                            fallbackColorId = resolvedCalColorId,
                            canModify = canModify
                        )
                    )
                } else {
                    expandRecurringVEvent(
                        master = master,
                        overridesByDay = overridesByDay,
                        accountName = accountName,
                        calendarId = calendarId,
                        fallbackColorId = resolvedCalColorId,
                        canModify = canModify,
                        windowStartMs = windowStartMs,
                        windowEndMs = windowEndMs,
                        out = outEvents
                    )
                }
            }
        }

        outEvents.sortBy { it.startEpochMs }
        return ParsedIcsCalendar(
            calendarName = calName?.takeIf { it.isNotBlank() },
            calendarColorId = resolvedCalColorId,
            events = outEvents
        )
    }

    private fun rawToCalendarEvent(
        raw: RawVEvent,
        id: String,
        recurringId: String?,
        accountName: String,
        calendarId: String,
        fallbackColorId: String?,
        canModify: Boolean
    ): CalendarEvent {
        val startMs: Long
        val endMs: Long
        if (raw.start.isDateOnly) {
            startMs = PlatformTime.localDateTimeToEpochMs(SimpleDateTime(raw.start.localDate, 0, 0, 0))
            // RFC 5545 VALUE=DATE DTEND is exclusive (e.g. Dec 24 -> Dec 25 means 1-day event on Dec 24)
            val inclusiveEndDay = when {
                raw.end != null && raw.end.localDate > raw.start.localDate -> raw.end.localDate.plusDays(-1)
                raw.end != null -> raw.end.localDate
                raw.durationMs != null && raw.durationMs > SimpleDate.DAY_IN_MS ->
                    raw.start.localDate.plusDays(((raw.durationMs / SimpleDate.DAY_IN_MS).toInt() - 1).coerceAtLeast(0))
                else -> raw.start.localDate
            }
            endMs = PlatformTime.localDateTimeToEpochMs(SimpleDateTime(inclusiveEndDay, 23, 59, 59)) + 999L
        } else {
            startMs = raw.start.epochMs
            endMs = when {
                raw.end != null -> raw.end.epochMs.coerceAtLeast(startMs)
                raw.durationMs != null -> (startMs + raw.durationMs).coerceAtLeast(startMs)
                else -> startMs + 3_600_000L
            }
        }

        val combinedDesc = buildString {
            append(raw.description)
            if (raw.location.isNotBlank() && !raw.description.contains(raw.location, ignoreCase = true)) {
                if (isNotEmpty()) append("\n")
                append("Location: ")
                append(raw.location)
            }
        }

        val effectiveColorId = raw.colorId ?: fallbackColorId

        return CalendarEvent(
            id = id,
            recurringEventId = recurringId,
            accountName = accountName,
            calendarId = calendarId,
            summary = raw.summary,
            displaySummary = raw.summary,
            description = combinedDesc,
            startEpochMs = startMs,
            endEpochMs = endMs,
            isAllDay = raw.start.isDateOnly,
            colorId = effectiveColorId?.takeIf { it != "0" },
            recurrenceFreq = raw.rrule?.freq ?: "NONE",
            reminderMinutes = raw.reminderMinutes,
            canModify = canModify
        )
    }

    private fun expandRecurringVEvent(
        master: RawVEvent,
        overridesByDay: Map<SimpleDate, RawVEvent>,
        accountName: String,
        calendarId: String,
        fallbackColorId: String?,
        canModify: Boolean,
        windowStartMs: Long,
        windowEndMs: Long,
        out: MutableList<CalendarEvent>
    ) {
        val rule = master.rrule ?: return
        val baseTemplate = rawToCalendarEvent(
            raw = master,
            id = master.uid,
            recurringId = master.uid,
            accountName = accountName,
            calendarId = calendarId,
            fallbackColorId = fallbackColorId,
            canModify = canModify
        )
        val masterStartLocal = PlatformTime.epochMsToLocalDateTime(baseTemplate.startEpochMs)
        val durationMs = (baseTemplate.endEpochMs - baseTemplate.startEpochMs).coerceAtLeast(0L)
        val interval = rule.interval.coerceAtLeast(1)
        val maxCount = rule.count ?: 1500

        val candidateDates = generateRecurrenceDates(
            startDate = master.start.localDate,
            rule = rule,
            interval = interval,
            maxCount = maxCount,
            windowEndMs = windowEndMs,
            masterStartLocal = masterStartLocal
        )

        val consumedOverrideDays = HashSet<SimpleDate>()
        var emittedIdx = 0

        for (occDate in candidateDates) {
            val occStartMs = if (master.start.isDateOnly) {
                PlatformTime.localDateTimeToEpochMs(SimpleDateTime(occDate, 0, 0, 0))
            } else {
                PlatformTime.localDateTimeToEpochMs(masterStartLocal.copy(date = occDate))
            }

            if (rule.untilEpochMs != null && occStartMs > rule.untilEpochMs + 86_400_000L) break
            if (rule.untilEpochMs != null && !master.start.isDateOnly && occStartMs > rule.untilEpochMs) break
            if (occStartMs > windowEndMs) break

            emittedIdx++
            if (emittedIdx > maxCount) break

            if (occDate in master.exDateDays) continue

            val overrideRaw = overridesByDay[occDate]
            if (overrideRaw != null) {
                consumedOverrideDays.add(occDate)
                if (!overrideRaw.status.equals("CANCELLED", ignoreCase = true)) {
                    val ovEvent = rawToCalendarEvent(
                        raw = overrideRaw,
                        id = "${master.uid}_${occDate.toStorageKey()}",
                        recurringId = master.uid,
                        accountName = accountName,
                        calendarId = calendarId,
                        fallbackColorId = fallbackColorId,
                        canModify = canModify
                    )
                    if (ovEvent.endEpochMs >= windowStartMs) {
                        out.add(ovEvent)
                    }
                }
                continue
            }

            val occEndMs = if (master.start.isDateOnly) {
                val spanDays = EventsQueryEngine.calculateSpanDays(
                    baseTemplate.startEpochMs,
                    baseTemplate.endEpochMs,
                    isAllDay = true
                )
                val endDay = occDate.plusDays((spanDays - 1).coerceAtLeast(0))
                PlatformTime.localDateTimeToEpochMs(SimpleDateTime(endDay, 23, 59, 59)) + 999L
            } else {
                occStartMs + durationMs
            }

            if (occEndMs >= windowStartMs) {
                out.add(
                    baseTemplate.copy(
                        id = if (emittedIdx == 1) master.uid else "${master.uid}_${occDate.toStorageKey()}",
                        recurringEventId = master.uid,
                        startEpochMs = occStartMs,
                        endEpochMs = occEndMs
                    )
                )
            }
        }

        // Emit any RECURRENCE-ID overrides whose original day wasn't hit
        for ((day, ov) in overridesByDay) {
            if (day !in consumedOverrideDays && !ov.status.equals("CANCELLED", ignoreCase = true)) {
                out.add(
                    rawToCalendarEvent(
                        raw = ov,
                        id = "${master.uid}_${day.toStorageKey()}",
                        recurringId = master.uid,
                        accountName = accountName,
                        calendarId = calendarId,
                        fallbackColorId = fallbackColorId,
                        canModify = canModify
                    )
                )
            }
        }
    }

    private fun generateRecurrenceDates(
        startDate: SimpleDate,
        rule: ParsedRRule,
        interval: Int,
        maxCount: Int,
        windowEndMs: Long,
        masterStartLocal: SimpleDateTime
    ): Sequence<SimpleDate> = sequence {
        val hardSafetySteps = 2500
        when (rule.freq) {
            "DAILY" -> {
                for (step in 0 until minOf(maxCount, hardSafetySteps)) {
                    val d = startDate.plusDays(step * interval)
                    yield(d)
                    if (PlatformTime.localDateTimeToEpochMs(masterStartLocal.copy(date = d)) > windowEndMs) break
                }
            }
            "WEEKLY" -> {
                if (rule.byDays.isEmpty()) {
                    for (step in 0 until minOf(maxCount, hardSafetySteps)) {
                        val d = startDate.plusWeeks(step * interval)
                        yield(d)
                        if (PlatformTime.localDateTimeToEpochMs(masterStartLocal.copy(date = d)) > windowEndMs) break
                    }
                } else {
                    val targetWeekdays = rule.byDays.map { it.weekdayMondayZero }.distinct().sorted()
                    val baseWeekMonday = startDate.startOfWeekMonday()
                    var count = 0
                    for (weekStep in 0 until hardSafetySteps) {
                        val weekMon = baseWeekMonday.plusWeeks(weekStep * interval)
                        for (wd in targetWeekdays) {
                            val candidate = weekMon.plusDays(wd)
                            if (candidate < startDate) continue
                            yield(candidate)
                            count++
                            if (count >= maxCount) return@sequence
                        }
                        if (PlatformTime.localDateTimeToEpochMs(masterStartLocal.copy(date = weekMon)) > windowEndMs) break
                    }
                }
            }
            "MONTHLY" -> {
                var count = 0
                for (monthStep in 0 until hardSafetySteps) {
                    val monthAnchor = SimpleDate(startDate.year, startDate.month, 1).plusMonths(monthStep * interval)
                    if (rule.byDays.isEmpty()) {
                        val maxDay = monthAnchor.daysInThisMonth()
                        if (startDate.day <= maxDay) {
                            val candidate = SimpleDate(monthAnchor.year, monthAnchor.month, startDate.day)
                            if (candidate >= startDate) {
                                yield(candidate)
                                count++
                                if (count >= maxCount) return@sequence
                            }
                        }
                    } else {
                        val resolved = resolveMonthlyByDays(monthAnchor.year, monthAnchor.month, rule.byDays)
                        for (candidate in resolved) {
                            if (candidate < startDate) continue
                            yield(candidate)
                            count++
                            if (count >= maxCount) return@sequence
                        }
                    }
                    if (PlatformTime.localDateTimeToEpochMs(masterStartLocal.copy(date = monthAnchor)) > windowEndMs) break
                }
            }
            "YEARLY" -> {
                for (yearStep in 0 until minOf(maxCount, 200)) {
                    val targetYear = startDate.year + yearStep * interval
                    if (targetYear >= SimpleDate.MAX_YEAR) break
                    val maxDay = SimpleDate.daysInMonth(targetYear, startDate.month)
                    if (startDate.day <= maxDay) {
                        val d = SimpleDate(targetYear, startDate.month, startDate.day)
                        yield(d)
                        if (PlatformTime.localDateTimeToEpochMs(masterStartLocal.copy(date = d)) > windowEndMs) break
                    }
                }
            }
            else -> yield(startDate)
        }
    }

    private fun resolveMonthlyByDays(year: Int, month: Int, specs: List<ByDaySpec>): List<SimpleDate> {
        val daysInMonth = SimpleDate.daysInMonth(year, month)
        val allInMonth = (1..daysInMonth).map { SimpleDate(year, month, it) }
        val results = mutableListOf<SimpleDate>()
        for (spec in specs) {
            val matching = allInMonth.filter { it.dayOfWeekMondayZero == spec.weekdayMondayZero }
            val ord = spec.ordinal
            when {
                ord == null -> results.addAll(matching)
                ord > 0 && ord <= matching.size -> results.add(matching[ord - 1])
                ord < 0 && (-ord) <= matching.size -> results.add(matching[matching.size + ord])
            }
        }
        return results.distinct().sorted()
    }

    private fun buildRawVEvent(
        props: List<IcsProperty>,
        alarmTriggers: List<IcsProperty>,
        vtimezoneOffsetsSeconds: Map<String, Int>,
        tzResolver: ((tzId: String, localDt: SimpleDateTime) -> Long?)?
    ): RawVEvent? {
        var uid = ""
        var summary = ""
        var description = ""
        var location = ""
        var status = ""
        var dtStart: ParsedDateTime? = null
        var dtEnd: ParsedDateTime? = null
        var durationMs: Long? = null
        var rrule: ParsedRRule? = null
        val exDates = LinkedHashSet<SimpleDate>()
        var recurrenceIdDay: SimpleDate? = null
        var colorId: String? = null

        for (p in props) {
            when (p.name) {
                "UID" -> uid = unescapeIcsText(p.value).trim()
                "SUMMARY" -> summary = unescapeIcsText(p.value).trim()
                "DESCRIPTION" -> description = unescapeIcsText(p.value).trim()
                "LOCATION" -> location = unescapeIcsText(p.value).trim()
                "STATUS" -> status = p.value.trim()
                "DTSTART" -> dtStart = parseIcsDateTime(p.value, p.params, vtimezoneOffsetsSeconds, tzResolver)
                "DTEND" -> dtEnd = parseIcsDateTime(p.value, p.params, vtimezoneOffsetsSeconds, tzResolver)
                "DURATION" -> durationMs = parseIcsDurationMs(p.value)
                "RRULE" -> rrule = parseRRule(p.value, vtimezoneOffsetsSeconds, tzResolver)
                "RECURRENCE-ID" -> {
                    recurrenceIdDay = parseIcsDateTime(p.value, p.params, vtimezoneOffsetsSeconds, tzResolver)?.localDate
                }
                "EXDATE" -> {
                    for (token in p.value.split(',')) {
                        val trimmed = token.trim()
                        if (trimmed.isNotEmpty()) {
                            parseIcsDateTime(trimmed, p.params, vtimezoneOffsetsSeconds, tzResolver)?.let {
                                exDates.add(it.localDate)
                            }
                        }
                    }
                }
                "X-SLINGSHOT-COLOR-ID" -> {
                    val idx = p.value.trim().toIntOrNull()
                    if (idx != null && idx in ColourPalette.CalendarEventColors.indices) {
                        colorId = idx.toString()
                    }
                }
                "COLOR", "X-APPLE-CALENDAR-COLOR" -> if (colorId == null) {
                    ColourPalette.parseHexOrCssColor(p.value)?.let { argb ->
                        colorId = ColourPalette.nearestEventColorId(argb)
                    }
                }
            }
        }

        val start = dtStart ?: return null
        if (uid.isBlank()) {
            uid = "ics_${start.epochMs}_${summary.hashCode()}"
        }

        val reminderMinutes = parseNearestReminderMinutes(alarmTriggers)

        return RawVEvent(
            uid = uid,
            summary = summary,
            description = description,
            location = location,
            status = status,
            start = start,
            end = dtEnd,
            durationMs = durationMs,
            rrule = rrule,
            exDateDays = exDates,
            recurrenceIdDay = recurrenceIdDay,
            reminderMinutes = reminderMinutes,
            colorId = colorId
        )
    }

    private fun parseNearestReminderMinutes(triggers: List<IcsProperty>): Int {
        if (triggers.isEmpty()) return -1
        for (trig in triggers) {
            val raw = trig.value.trim()
            val ms = parseIcsDurationMs(raw) ?: continue
            // Negative trigger (e.g. -PT10M) means before event start; 0 means at event start
            val minsBefore = if (ms <= 0L) ((-ms) / 60_000L).toInt() else 0
            // Snap to closest supported Slingshot reminder option if not exact
            val validOptions = listOf(0, 10, 30, 60, 120, 1440)
            return validOptions.minByOrNull { kotlin.math.abs(it - minsBefore) } ?: 10
        }
        return -1
    }

    private fun parseRRule(
        raw: String,
        vtimezoneOffsetsSeconds: Map<String, Int>,
        tzResolver: ((tzId: String, localDt: SimpleDateTime) -> Long?)?
    ): ParsedRRule? {
        val parts = raw.split(';')
            .mapNotNull { kv ->
                val eq = kv.indexOf('=')
                if (eq > 0) kv.substring(0, eq).trim().uppercase() to kv.substring(eq + 1).trim() else null
            }
            .toMap()

        val freq = parts["FREQ"]?.uppercase() ?: return null
        if (freq !in setOf("DAILY", "WEEKLY", "MONTHLY", "YEARLY")) return null
        val interval = parts["INTERVAL"]?.toIntOrNull()?.coerceAtLeast(1) ?: 1
        val count = parts["COUNT"]?.toIntOrNull()?.coerceAtLeast(1)
        val untilMs = parts["UNTIL"]?.let { untilStr ->
            parseIcsDateTime(untilStr, emptyMap(), vtimezoneOffsetsSeconds, tzResolver)?.let { parsed ->
                if (parsed.isDateOnly) {
                    PlatformTime.localDateTimeToEpochMs(SimpleDateTime(parsed.localDate, 23, 59, 59))
                } else {
                    parsed.epochMs
                }
            }
        }
        val byDays = parts["BYDAY"]
            ?.split(',')
            ?.mapNotNull { parseByDayToken(it.trim().uppercase()) }
            .orEmpty()

        return ParsedRRule(
            freq = freq,
            interval = interval,
            count = count,
            untilEpochMs = untilMs,
            byDays = byDays
        )
    }

    private val byDayRegex = Regex("^([+-]?\\d{1,2})?(MO|TU|WE|TH|FR|SA|SU)$")

    private fun parseByDayToken(token: String): ByDaySpec? {
        val m = byDayRegex.matchEntire(token) ?: return null
        val ord = m.groupValues[1].takeIf { it.isNotEmpty() }?.toIntOrNull()
        val wd = when (m.groupValues[2]) {
            "MO" -> 0
            "TU" -> 1
            "WE" -> 2
            "TH" -> 3
            "FR" -> 4
            "SA" -> 5
            "SU" -> 6
            else -> return null
        }
        return ByDaySpec(ord, wd)
    }

    private fun parseIcsDateTime(
        rawValue: String,
        params: Map<String, String>,
        vtimezoneOffsetsSeconds: Map<String, Int>,
        tzResolver: ((tzId: String, localDt: SimpleDateTime) -> Long?)?
    ): ParsedDateTime? {
        val v = rawValue.trim()
        val isValueDate = params["VALUE"]?.equals("DATE", ignoreCase = true) == true ||
            (v.length == 8 && v.all { it.isDigit() })

        if (v.length < 8) return null
        val year = v.substring(0, 4).toIntOrNull() ?: return null
        val month = v.substring(4, 6).toIntOrNull() ?: return null
        val day = v.substring(6, 8).toIntOrNull() ?: return null
        if (month !in 1..12 || day !in 1..31) return null
        val simpleDate = SimpleDate(year, month, day.coerceAtMost(SimpleDate.daysInMonth(year, month)))

        if (isValueDate || !v.contains('T', ignoreCase = true)) {
            val ms = PlatformTime.localDateTimeToEpochMs(SimpleDateTime(simpleDate, 0, 0, 0))
            return ParsedDateTime(epochMs = ms, localDate = simpleDate, isDateOnly = true)
        }

        val tIdx = v.indexOf('T', ignoreCase = true)
        val timePart = v.substring(tIdx + 1)
        val isUtc = timePart.endsWith("Z", ignoreCase = true)
        val digits = if (isUtc) timePart.dropLast(1) else timePart
        if (digits.length < 4) return null

        val hour = digits.substring(0, 2).toIntOrNull()?.coerceIn(0, 23) ?: 0
        val minute = digits.substring(2, 4).toIntOrNull()?.coerceIn(0, 59) ?: 0
        val second = if (digits.length >= 6) digits.substring(4, 6).toIntOrNull()?.coerceIn(0, 59) ?: 0 else 0

        if (isUtc) {
            val (epochMs, localDt) = PlatformTime.gmtToLocalDateTime(year, month, simpleDate.day, hour, minute, second)
            return ParsedDateTime(epochMs = epochMs, localDate = localDt.date, isDateOnly = false)
        }

        val rawDt = SimpleDateTime(simpleDate, hour, minute, second)
        val tzId = params["TZID"]?.trim()
        if (!tzId.isNullOrBlank()) {
            val platformResolved = tzResolver?.invoke(tzId, rawDt)
            if (platformResolved != null) {
                val localDt = PlatformTime.epochMsToLocalDateTime(platformResolved)
                return ParsedDateTime(epochMs = platformResolved, localDate = localDt.date, isDateOnly = false)
            }
            val offsetSec = vtimezoneOffsetsSeconds[tzId]
            if (offsetSec != null) {
                // Local wall time in TZ = UTC + offsetSec -> UTC = wall - offsetSec
                val (wallAsUtcMs, _) = PlatformTime.gmtToLocalDateTime(year, month, simpleDate.day, hour, minute, second)
                val actualEpochMs = wallAsUtcMs - offsetSec * 1000L
                val localDt = PlatformTime.epochMsToLocalDateTime(actualEpochMs)
                return ParsedDateTime(epochMs = actualEpochMs, localDate = localDt.date, isDateOnly = false)
            }
        }

        val localMs = PlatformTime.localDateTimeToEpochMs(rawDt)
        return ParsedDateTime(epochMs = localMs, localDate = simpleDate, isDateOnly = false)
    }

    private fun parseVTimezoneOffsets(unfoldedLines: List<String>): Map<String, Int> {
        val result = mutableMapOf<String, Int>()
        var inVTimezone = false
        var inStandard = false
        var currentTzId: String? = null
        var fallbackOffset: Int? = null
        var standardOffset: Int? = null

        for (line in unfoldedLines) {
            val prop = parsePropertyLine(line) ?: continue
            when {
                prop.name == "BEGIN" && prop.value.equals("VTIMEZONE", ignoreCase = true) -> {
                    inVTimezone = true
                    inStandard = false
                    currentTzId = null
                    fallbackOffset = null
                    standardOffset = null
                }
                prop.name == "END" && prop.value.equals("VTIMEZONE", ignoreCase = true) -> {
                    val id = currentTzId
                    val off = standardOffset ?: fallbackOffset
                    if (!id.isNullOrBlank() && off != null) {
                        result[id] = off
                    }
                    inVTimezone = false
                }
                inVTimezone && prop.name == "TZID" -> {
                    currentTzId = prop.value.trim()
                }
                inVTimezone && prop.name == "BEGIN" && prop.value.equals("STANDARD", ignoreCase = true) -> {
                    inStandard = true
                }
                inVTimezone && prop.name == "END" && prop.value.equals("STANDARD", ignoreCase = true) -> {
                    inStandard = false
                }
                inVTimezone && prop.name == "TZOFFSETTO" -> {
                    val parsed = parseUtcOffsetSeconds(prop.value.trim())
                    if (parsed != null) {
                        if (inStandard && standardOffset == null) {
                            standardOffset = parsed
                        }
                        if (fallbackOffset == null) {
                            fallbackOffset = parsed
                        }
                    }
                }
            }
        }
        return result
    }

    private fun parseUtcOffsetSeconds(raw: String): Int? {
        if (raw.length < 5) return null
        val sign = when (raw[0]) {
            '+' -> 1
            '-' -> -1
            else -> return null
        }
        val digits = raw.substring(1)
        val hh = digits.substring(0, 2).toIntOrNull() ?: return null
        val mm = digits.substring(2, 4).toIntOrNull() ?: return null
        val ss = if (digits.length >= 6) digits.substring(4, 6).toIntOrNull() ?: 0 else 0
        return sign * (hh * 3600 + mm * 60 + ss)
    }

    private val durationRegex =
        Regex("^([+-])?P(?:(\\d+)W)?(?:(\\d+)D)?(?:T(?:(\\d+)H)?(?:(\\d+)M)?(?:(\\d+)S)?)?$", RegexOption.IGNORE_CASE)

    fun parseIcsDurationMs(raw: String): Long? {
        val m = durationRegex.matchEntire(raw.trim()) ?: return null
        val sign = if (m.groupValues[1] == "-") -1L else 1L
        val weeks = m.groupValues[2].toLongOrNull() ?: 0L
        val days = m.groupValues[3].toLongOrNull() ?: 0L
        val hours = m.groupValues[4].toLongOrNull() ?: 0L
        val minutes = m.groupValues[5].toLongOrNull() ?: 0L
        val seconds = m.groupValues[6].toLongOrNull() ?: 0L
        val totalSec = weeks * 604_800L + days * 86_400L + hours * 3_600L + minutes * 60L + seconds
        return sign * totalSec * 1000L
    }

    fun unfoldIcsLines(icsText: String): List<String> {
        val normalized = icsText.replace("\r\n", "\n").replace('\r', '\n')
        val out = ArrayList<String>()
        for (rawLine in normalized.split('\n')) {
            if ((rawLine.startsWith(' ') || rawLine.startsWith('\t')) && out.isNotEmpty()) {
                out[out.lastIndex] = out[out.lastIndex] + rawLine.substring(1)
            } else if (rawLine.isNotBlank()) {
                out.add(rawLine)
            }
        }
        return out
    }

    private fun parsePropertyLine(line: String): IcsProperty? {
        var inQuotes = false
        var colonIndex = -1
        for (i in line.indices) {
            val ch = line[i]
            if (ch == '"') {
                inQuotes = !inQuotes
            } else if (ch == ':' && !inQuotes) {
                colonIndex = i
                break
            }
        }
        if (colonIndex <= 0) return null

        val header = line.substring(0, colonIndex)
        val value = line.substring(colonIndex + 1)

        val headerTokens = splitUnquoted(header, ';')
        if (headerTokens.isEmpty()) return null
        val propName = headerTokens[0].trim().uppercase()
        val params = LinkedHashMap<String, String>()
        for (idx in 1 until headerTokens.size) {
            val tok = headerTokens[idx]
            val eq = tok.indexOf('=')
            if (eq > 0) {
                val k = tok.substring(0, eq).trim().uppercase()
                val v = tok.substring(eq + 1).trim().removeSurrounding("\"")
                params[k] = v
            }
        }
        return IcsProperty(name = propName, params = params, value = value)
    }

    private fun splitUnquoted(input: String, delimiter: Char): List<String> {
        val parts = mutableListOf<String>()
        var inQuotes = false
        var start = 0
        for (i in input.indices) {
            val ch = input[i]
            if (ch == '"') {
                inQuotes = !inQuotes
            } else if (ch == delimiter && !inQuotes) {
                parts.add(input.substring(start, i))
                start = i + 1
            }
        }
        parts.add(input.substring(start))
        return parts
    }

    private fun unescapeIcsText(raw: String): String {
        if (!raw.contains('\\')) return raw
        val sb = StringBuilder(raw.length)
        var i = 0
        while (i < raw.length) {
            val ch = raw[i]
            if (ch == '\\' && i + 1 < raw.length) {
                when (val next = raw[i + 1]) {
                    'n', 'N' -> sb.append('\n')
                    '\\' -> sb.append('\\')
                    ',' -> sb.append(',')
                    ';' -> sb.append(';')
                    else -> sb.append(next)
                }
                i += 2
            } else {
                sb.append(ch)
                i++
            }
        }
        return sb.toString()
    }

    private fun escapeIcsText(text: String): String =
        text.replace("\\", "\\\\")
            .replace("\r\n", "\n")
            .replace("\r", "\n")
            .replace("\n", "\\n")
            .replace(",", "\\,")
            .replace(";", "\\;")

    // -------------------------------------------------------------------------
    // RFC 5545 Serialization
    // -------------------------------------------------------------------------

    fun serializeSingleEventToIcs(
        event: CalendarEvent,
        uid: String = event.recurringEventId?.takeIf { it.isNotBlank() } ?: event.id,
        exDatesUtcOrDate: List<String> = emptyList()
    ): String {
        val lines = mutableListOf(
            "BEGIN:VCALENDAR",
            "VERSION:2.0",
            "PRODID:-//Slingshot Collective//Slingshot Organizer 2.0//EN",
            "CALSCALE:GREGORIAN"
        )
        appendVEventLines(lines, event, uid, exDatesUtcOrDate)
        lines.add("END:VCALENDAR")
        return lines.joinToString("\r\n", postfix = "\r\n") { foldIcsLine(it) }
    }

    fun serializeEventsToIcs(
        events: List<CalendarEvent>,
        calendarName: String = "Slingshot Organizer"
    ): String {
        val lines = mutableListOf(
            "BEGIN:VCALENDAR",
            "VERSION:2.0",
            "PRODID:-//Slingshot Collective//Slingshot Organizer 2.0//EN",
            "CALSCALE:GREGORIAN",
            "X-WR-CALNAME:${escapeIcsText(calendarName)}"
        )

        // Collapse expanded client-side recurring instances back to one master VEVENT per series UID
        val seenSeries = HashSet<String>()
        for (ev in events.sortedBy { it.startEpochMs }) {
            val seriesUid = ev.recurringEventId?.takeIf { it.isNotBlank() }
            if (seriesUid != null && !seenSeries.add(seriesUid)) {
                continue
            }
            val uid = seriesUid ?: ev.id.ifBlank { "slingshot_${ev.startEpochMs}_${ev.summary.hashCode()}" }
            appendVEventLines(lines, ev, uid, emptyList())
        }

        lines.add("END:VCALENDAR")
        return lines.joinToString("\r\n", postfix = "\r\n") { foldIcsLine(it) }
    }

    /**
     * Appends an `EXDATE` for [excludedOccurrenceStartMs] into an existing CalDAV `.ics` resource
     * (or serializes a fresh master `VCALENDAR` with that `EXDATE` if [existingRawIcs] is null),
     * enabling single-occurrence deletion of a recurring event on CalDAV servers.
     */
    fun appendExDateToIcs(
        existingRawIcs: String?,
        masterEvent: CalendarEvent,
        uid: String,
        excludedOccurrenceStartMs: Long
    ): String {
        val exToken = if (masterEvent.isAllDay) {
            val d = PlatformTime.epochMsToLocalDateTime(excludedOccurrenceStartMs).date
            "EXDATE;VALUE=DATE:${formatIcsDate(d)}"
        } else {
            "EXDATE:${formatEpochMsAsUtcIcs(excludedOccurrenceStartMs)}"
        }

        if (!existingRawIcs.isNullOrBlank() && existingRawIcs.contains("END:VEVENT", ignoreCase = true)) {
            val unfolded = unfoldIcsLines(existingRawIcs).toMutableList()
            // Insert before the first END:VEVENT (master VEVENT)
            val endIdx = unfolded.indexOfFirst { it.trim().equals("END:VEVENT", ignoreCase = true) }
            if (endIdx >= 0) {
                unfolded.add(endIdx, exToken)
                return unfolded.joinToString("\r\n", postfix = "\r\n") { foldIcsLine(it) }
            }
        }
        return serializeSingleEventToIcs(
            event = masterEvent,
            uid = uid,
            exDatesUtcOrDate = listOf(exToken)
        )
    }

    private fun appendVEventLines(
        out: MutableList<String>,
        event: CalendarEvent,
        uid: String,
        extraRawProps: List<String>
    ) {
        val nowStamp = formatEpochMsAsUtcIcs(PlatformTime.nowEpochMs())
        out.add("BEGIN:VEVENT")
        out.add("UID:$uid")
        out.add("DTSTAMP:$nowStamp")

        if (event.isAllDay) {
            val startLocal = PlatformTime.epochMsToLocalDateTime(event.startEpochMs).date
            val spanDays = EventsQueryEngine.calculateSpanDays(event.startEpochMs, event.endEpochMs, isAllDay = true)
            val exclusiveEndDate = startLocal.plusDays(spanDays.coerceAtLeast(1))
            out.add("DTSTART;VALUE=DATE:${formatIcsDate(startLocal)}")
            out.add("DTEND;VALUE=DATE:${formatIcsDate(exclusiveEndDate)}")
        } else {
            val startUtc = formatEpochMsAsUtcIcs(event.startEpochMs)
            val endUtc = formatEpochMsAsUtcIcs(event.endEpochMs.coerceAtLeast(event.startEpochMs))
            out.add("DTSTART:$startUtc")
            out.add("DTEND:$endUtc")
        }

        out.add("SUMMARY:${escapeIcsText(event.summary)}")
        if (event.description.isNotBlank()) {
            out.add("DESCRIPTION:${escapeIcsText(event.description)}")
        }

        val freq = event.recurrenceFreq.trim().uppercase()
        if (freq in setOf("DAILY", "WEEKLY", "MONTHLY", "YEARLY")) {
            out.add("RRULE:FREQ=$freq")
        }

        if (!event.colorId.isNullOrBlank()) {
            out.add("X-SLINGSHOT-COLOR-ID:${event.colorId}")
        }

        for (rawProp in extraRawProps) {
            out.add(rawProp)
        }

        if (event.reminderMinutes >= 0) {
            out.add("BEGIN:VALARM")
            out.add("ACTION:DISPLAY")
            out.add("DESCRIPTION:Reminder")
            val trigger = if (event.reminderMinutes == 0) "PT0S" else "-PT${event.reminderMinutes}M"
            out.add("TRIGGER:$trigger")
            out.add("END:VALARM")
        }

        out.add("END:VEVENT")
    }

    fun formatIcsDate(date: SimpleDate): String =
        "${date.year.toString().padStart(4, '0')}${date.month.toString().padStart(2, '0')}${date.day.toString().padStart(2, '0')}"

    fun formatEpochMsAsUtcIcs(epochMs: Long): String {
        val totalSeconds = floorDivLong(epochMs, 1000L)
        val epochDays = floorDivLong(totalSeconds, 86_400L)
        val secOfDay = (totalSeconds - epochDays * 86_400L).toInt()
        val utcDate = SimpleDate.fromEpochDays(epochDays)
        val hh = (secOfDay / 3600).toString().padStart(2, '0')
        val mm = ((secOfDay % 3600) / 60).toString().padStart(2, '0')
        val ss = (secOfDay % 60).toString().padStart(2, '0')
        return "${formatIcsDate(utcDate)}T$hh$mm${ss}Z"
    }

    private fun floorDivLong(a: Long, b: Long): Long {
        var r = a / b
        if ((a xor b) < 0L && r * b != a) {
            r -= 1L
        }
        return r
    }

    private fun foldIcsLine(line: String): String {
        if (line.length <= 73) return line
        val sb = StringBuilder(line.length + 16)
        var i = 0
        var col = 0
        while (i < line.length) {
            if (col >= 73) {
                sb.append("\r\n ")
                col = 1
            }
            val ch = line[i]
            sb.append(ch)
            i++
            col++
            // Keep UTF-16 surrogate pair together
            if (ch.isHighSurrogate() && i < line.length && line[i].isLowSurrogate()) {
                sb.append(line[i])
                i++
                col++
            }
        }
        return sb.toString()
    }

    // -------------------------------------------------------------------------
    // CalDAV / WebDAV XML Builders & Parser
    // -------------------------------------------------------------------------

    fun buildPrincipalDiscoveryPropfindXml(): String = """
        <?xml version="1.0" encoding="utf-8"?>
        <d:propfind xmlns:d="DAV:" xmlns:c="urn:ietf:params:xml:ns:caldav">
          <d:prop>
            <d:current-user-principal/>
            <c:calendar-home-set/>
            <d:resourcetype/>
            <d:displayname/>
          </d:prop>
        </d:propfind>
    """.trimIndent()

    fun buildCalendarListPropfindXml(): String = """
        <?xml version="1.0" encoding="utf-8"?>
        <d:propfind xmlns:d="DAV:" xmlns:c="urn:ietf:params:xml:ns:caldav" xmlns:ic="http://apple.com/ns/ical/">
          <d:prop>
            <d:displayname/>
            <d:resourcetype/>
            <c:supported-calendar-component-set/>
            <d:current-user-privilege-set/>
            <ic:calendar-color/>
          </d:prop>
        </d:propfind>
    """.trimIndent()

    fun buildCalendarQueryReportXml(
        timeMinUtc: String? = null,
        timeMaxUtc: String? = null
    ): String {
        val timeRangeTag = if (!timeMinUtc.isNullOrBlank() && !timeMaxUtc.isNullOrBlank()) {
            """<c:time-range start="$timeMinUtc" end="$timeMaxUtc"/>"""
        } else {
            ""
        }
        return """
            <?xml version="1.0" encoding="utf-8"?>
            <c:calendar-query xmlns:d="DAV:" xmlns:c="urn:ietf:params:xml:ns:caldav">
              <d:prop>
                <d:getetag/>
                <c:calendar-data/>
              </d:prop>
              <c:filter>
                <c:comp-filter name="VCALENDAR">
                  <c:comp-filter name="VEVENT">
                    $timeRangeTag
                  </c:comp-filter>
                </c:comp-filter>
              </c:filter>
            </c:calendar-query>
        """.trimIndent()
    }

    private val responseBlockRegex =
        Regex("<(?:[A-Za-z0-9_.-]+:)?response\\b[^>]*>([\\s\\S]*?)</(?:[A-Za-z0-9_.-]+:)?response>", RegexOption.IGNORE_CASE)
    private val propstatBlockRegex =
        Regex("<(?:[A-Za-z0-9_.-]+:)?propstat\\b[^>]*>([\\s\\S]*?)</(?:[A-Za-z0-9_.-]+:)?propstat>", RegexOption.IGNORE_CASE)
    private val compAttrRegex =
        Regex("<(?:[A-Za-z0-9_.-]+:)?comp\\b[^>]*\\bname\\s*=\\s*[\"']([^\"']+)[\"']", RegexOption.IGNORE_CASE)

    /**
     * Parses a WebDAV / CalDAV `<multistatus>` XML response into [DavResponseItem] entries,
     * independent of server-chosen XML namespace prefixes (`D:`, `d:`, `C:`, `cal:`, `x1:`, etc.).
     */
    fun parseMultistatusXml(xml: String): List<DavResponseItem> {
        val items = mutableListOf<DavResponseItem>()
        for (respMatch in responseBlockRegex.findAll(xml)) {
            val block = respMatch.groupValues[1]
            // Strip propstat blocks temporarily to find the top-level response <href> cleanly
            val withoutPropstats = propstatBlockRegex.replace(block, "")
            val topHref = extractXmlTagText(withoutPropstats, "href")
                ?: extractXmlTagText(block, "href")
                ?: continue

            // Prefer 200 OK propstat blocks when multiple propstats are returned (e.g. 200 + 404 for optional props)
            val propstats = propstatBlockRegex.findAll(block).map { it.groupValues[1] }.toList()
            val okScope = if (propstats.isNotEmpty()) {
                val okOnes = propstats.filter { ps ->
                    val status = extractXmlTagText(ps, "status")
                    status == null || status.contains(" 200 ") || status.endsWith(" 200")
                }
                if (okOnes.isNotEmpty()) okOnes.joinToString("\n") else continue
            } else {
                block
            }

            val topStatus = extractXmlTagText(withoutPropstats, "status")
            val statusOk = topStatus == null || topStatus.contains(" 200 ") || topStatus.contains(" 201 ") || topStatus.contains(" 204 ")

            val principalBlock = extractXmlTagRaw(okScope, "current-user-principal")
            val principalHref = principalBlock?.let { extractXmlTagText(it, "href") }

            val homeBlock = extractXmlTagRaw(okScope, "calendar-home-set")
            val homeHref = homeBlock?.let { extractXmlTagText(it, "href") }

            val displayName = extractXmlTagText(okScope, "displayname")?.trim()
            val resourceTypeRaw = extractXmlTagRaw(okScope, "resourcetype").orEmpty()
            val isCalendar = hasXmlElement(resourceTypeRaw, "calendar")
            val isScheduleOrProxy = hasXmlElement(resourceTypeRaw, "schedule-inbox") ||
                hasXmlElement(resourceTypeRaw, "schedule-outbox") ||
                hasXmlElement(resourceTypeRaw, "calendar-proxy-read") ||
                hasXmlElement(resourceTypeRaw, "calendar-proxy-write") ||
                hasXmlElement(resourceTypeRaw, "notification") ||
                hasXmlElement(resourceTypeRaw, "trash")

            val compSetRaw = extractXmlTagRaw(okScope, "supported-calendar-component-set")
            val supportedComps = if (compSetRaw != null) {
                compAttrRegex.findAll(compSetRaw).map { it.groupValues[1].uppercase() }.toSet()
            } else {
                emptySet()
            }
            val supportsVEvent = supportedComps.isEmpty() || "VEVENT" in supportedComps

            val privSetRaw = extractXmlTagRaw(okScope, "current-user-privilege-set")
            val canWrite = if (privSetRaw != null) {
                hasXmlElement(privSetRaw, "write") ||
                    hasXmlElement(privSetRaw, "write-content") ||
                    hasXmlElement(privSetRaw, "bind") ||
                    hasXmlElement(privSetRaw, "all")
            } else {
                true
            }

            val calColor = extractXmlTagText(okScope, "calendar-color")?.trim()
            val etag = extractXmlTagText(okScope, "getetag")?.trim()
            val calData = extractXmlTagText(okScope, "calendar-data")?.trim()

            items.add(
                DavResponseItem(
                    href = decodeXmlEntities(topHref.trim()),
                    statusOk = statusOk,
                    displayName = displayName?.takeIf { it.isNotEmpty() },
                    principalHref = principalHref?.trim()?.takeIf { it.isNotEmpty() },
                    calendarHomeHref = homeHref?.trim()?.takeIf { it.isNotEmpty() },
                    isCalendar = isCalendar,
                    isScheduleBoxOrProxy = isScheduleOrProxy,
                    supportsVEvent = supportsVEvent,
                    canWrite = canWrite,
                    calendarColorHex = calColor?.takeIf { it.isNotEmpty() },
                    etag = etag?.takeIf { it.isNotEmpty() },
                    calendarData = calData?.takeIf { it.isNotEmpty() }
                )
            )
        }
        return items
    }

    private fun hasXmlElement(xmlFragment: String, localName: String): Boolean {
        if (xmlFragment.isEmpty()) return false
        val pattern = Regex("<(?:[A-Za-z0-9_.-]+:)?${Regex.escape(localName)}(?:\\s[^>]*)?/?>", RegexOption.IGNORE_CASE)
        return pattern.containsMatchIn(xmlFragment)
    }

    private fun extractXmlTagRaw(xmlFragment: String, localName: String): String? {
        val esc = Regex.escape(localName)
        val pairRegex = Regex(
            "<(?:[A-Za-z0-9_.-]+:)?$esc\\b[^>]*>([\\s\\S]*?)</(?:[A-Za-z0-9_.-]+:)?$esc>",
            RegexOption.IGNORE_CASE
        )
        return pairRegex.find(xmlFragment)?.groupValues?.get(1)
    }

    private fun extractXmlTagText(xmlFragment: String, localName: String): String? {
        val raw = extractXmlTagRaw(xmlFragment, localName) ?: return null
        val cdataRegex = Regex("<!\\[CDATA\\[([\\s\\S]*?)]]>")
        if (cdataRegex.containsMatchIn(raw)) {
            val sb = StringBuilder()
            var last = 0
            for (m in cdataRegex.findAll(raw)) {
                sb.append(decodeXmlEntities(raw.substring(last, m.range.first)))
                sb.append(m.groupValues[1])
                last = m.range.last + 1
            }
            sb.append(decodeXmlEntities(raw.substring(last)))
            return sb.toString()
        }
        return decodeXmlEntities(raw)
    }

    private val numericEntityRegex = Regex("&#(x?[0-9A-Fa-f]+);")

    private fun decodeXmlEntities(input: String): String {
        if (!input.contains('&')) return input
        val numericReplaced = numericEntityRegex.replace(input) { m ->
            val token = m.groupValues[1]
            val code = if (token.startsWith("x", ignoreCase = true)) {
                token.substring(1).toIntOrNull(16)
            } else {
                token.toIntOrNull(10)
            }
            if (code != null && code in 1..0xFFFF) code.toChar().toString() else m.value
        }
        return numericReplaced
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&apos;", "'")
            .replace("&amp;", "&")
    }
}
