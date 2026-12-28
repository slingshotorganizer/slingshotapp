/*
 * Slingshot Organizer
 * Copyright (C) 2021-2026 Slingshot Collective
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.slingshot.planner.shared.platform

import android.app.backup.BackupManager
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import com.slingshot.planner.shared.data.LegacyV1MigrationParser
import com.slingshot.planner.shared.model.CalendarTab
import com.slingshot.planner.shared.model.MenstrualRecord
import com.slingshot.planner.shared.model.SimpleDate
import com.slingshot.planner.shared.model.SimpleDateTime
import com.slingshot.planner.shared.model.SlingshotSettings
import com.slingshot.planner.shared.model.TopBarHeight
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.io.File
import java.util.Calendar
import java.util.Date
import java.util.GregorianCalendar
import java.util.Locale
import java.util.TimeZone

actual object PlatformTime {
    actual fun nowEpochMs(): Long = System.currentTimeMillis()

    actual fun today(): SimpleDate = nowDateTime().date

    actual fun nowDateTime(): SimpleDateTime = epochMsToLocalDateTime(nowEpochMs())

    actual fun epochMsToLocalDateTime(epochMs: Long): SimpleDateTime {
        val cal = GregorianCalendar(TimeZone.getDefault(), Locale.US).apply {
            timeInMillis = epochMs
        }
        return SimpleDateTime(
            date = SimpleDate(
                year = cal.get(Calendar.YEAR),
                month = cal.get(Calendar.MONTH) + 1,
                day = cal.get(Calendar.DAY_OF_MONTH)
            ),
            hour = cal.get(Calendar.HOUR_OF_DAY),
            minute = cal.get(Calendar.MINUTE),
            second = cal.get(Calendar.SECOND)
        )
    }

    actual fun localDateTimeToEpochMs(dateTime: SimpleDateTime): Long {
        val cal = GregorianCalendar(TimeZone.getDefault(), Locale.US).apply {
            clear()
            set(
                dateTime.date.year,
                (dateTime.date.month - 1).coerceIn(0, 11),
                dateTime.date.day,
                dateTime.hour.coerceIn(0, 23),
                dateTime.minute.coerceIn(0, 59),
                dateTime.second.coerceIn(0, 59)
            )
            set(Calendar.MILLISECOND, 0)
        }
        return cal.timeInMillis
    }

    actual fun gmtToLocalDateTime(
        year: Int,
        month: Int,
        day: Int,
        hour: Int,
        minute: Int,
        second: Int
    ): Pair<Long, SimpleDateTime> {
        val gmtCal = GregorianCalendar(TimeZone.getTimeZone("GMT"), Locale.US).apply {
            clear()
            set(year, (month - 1).coerceIn(0, 11), day, hour, minute, second)
            set(Calendar.MILLISECOND, 0)
        }
        val epochMs = gmtCal.timeInMillis
        return epochMs to epochMsToLocalDateTime(epochMs)
    }

    actual fun timezoneId(): String = TimeZone.getDefault().id

    actual fun timezoneShortName(epochMs: Long): String {
        val tz = TimeZone.getDefault()
        return tz.getDisplayName(tz.inDaylightTime(Date(epochMs)), TimeZone.SHORT, Locale.US)
    }
}

/**
 * Reads and writes the exact legacy SharedPreferences file (`<package>_preferences`)
 * and `menstrual_events` internal storage file so existing users lose zero settings or data.
 */
class AndroidPlatformStorage(private val appContext: Context) : PlatformStorage {

    override val supportsGooglePlayBackup: Boolean = true

    val prefs: SharedPreferences =
        appContext.getSharedPreferences("${appContext.packageName}_preferences", Context.MODE_PRIVATE)

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private val backedUpSettingsFile: File
        get() = File(appContext.filesDir, BACKED_UP_SETTINGS_FILE)

    private val backedUpMenstrualFile: File
        get() = File(appContext.filesDir, MENSTRUAL_EVENTS_FILE)

    private val localOnlyMenstrualFile: File
        get() = File(appContext.noBackupFilesDir, MENSTRUAL_EVENTS_FILE)

    private fun isCloudBackupEnabled(): Boolean =
        readBooleanSafe(KEY_CLOUD_BACKUP_ENABLED, true)

    private fun readStringSafe(key: String, default: String): String {
        val raw = prefs.all[key] ?: return default
        return when (raw) {
            is String -> raw
            else -> raw.toString()
        }
    }

    private fun readIntSafe(key: String, default: Int): Int {
        val raw = prefs.all[key] ?: return default
        return when (raw) {
            is Int -> raw
            is Number -> raw.toInt()
            is String -> raw.trim().toIntOrNull() ?: default
            else -> default
        }
    }

    private fun readBooleanSafe(key: String, default: Boolean): Boolean {
        val raw = prefs.all[key] ?: return default
        return when (raw) {
            is Boolean -> raw
            is String -> raw.trim().toBooleanStrictOrNull() ?: default
            is Number -> raw.toInt() != 0
            else -> default
        }
    }

    override fun loadSettings(): SlingshotSettings {
        val allKeys = prefs.all.keys
        val hasLocalPrefs = allKeys.any {
            it.startsWith("settings_") || it.endsWith(LegacyV1MigrationParser.LEGACY_CALENDAR_LIST_SUFFIX)
        }

        // If reinstalling or moving to a new device where Google Play Auto Backup restored
        // `backed_up_settings.json` before first launch, import it seamlessly into local prefs.
        if (!hasLocalPrefs && backedUpSettingsFile.exists()) {
            try {
                val restored = json.decodeFromString<SlingshotSettings>(backedUpSettingsFile.readText())
                    .copy(cloudBackupEnabled = true)
                writeSettingsToPrefs(restored)
                return restored
            } catch (_: Exception) {
            }
        }

        val defaultTabStr = readStringSafe(KEY_DEFAULT_TAB, "Week")
        val topBarHeightStr = readStringSafe(KEY_TOP_BAR_HEIGHT, "Normal")
        val timeFormatStr = readStringSafe(KEY_24_HOUR_TIME, "12")
        val loaded = SlingshotSettings(
            defaultTab = CalendarTab.fromPrefValue(defaultTabStr),
            topBarHeight = TopBarHeight.fromPrefValue(topBarHeightStr),
            is24HourTime = timeFormatStr == "24",
            deduplicateEvents = readBooleanSafe(KEY_DEDUPLICATE_EVENTS, true),
            numHistoricalEvents = readIntSafe(KEY_NUM_HISTORICAL, 2).coerceIn(0, 10),
            mainColour = readIntSafe(KEY_MAIN_COLOUR, SlingshotSettings.DEFAULT_MAIN_COLOUR),
            historicalColour = readIntSafe(KEY_HISTORICAL_COLOUR, SlingshotSettings.DEFAULT_HISTORICAL_COLOUR),
            backgroundColour = readIntSafe(KEY_BACKGROUND_COLOUR, SlingshotSettings.DEFAULT_BACKGROUND_COLOUR),
            menstrualEnabled = readBooleanSafe(KEY_MENSTRUAL_ENABLED, false),
            menstrualIcon = readStringSafe(KEY_MENSTRUAL_ICON, "blood_drop").ifBlank { "blood_drop" },
            predictOvulation = readBooleanSafe(KEY_MENSTRUAL_OVULATION, true),
            predictFertility = readBooleanSafe(KEY_MENSTRUAL_FERTILITY, true),
            ignoreIrregularFlows = readBooleanSafe(KEY_MENSTRUAL_IRREGULAR, true),
            cloudBackupEnabled = isCloudBackupEnabled()
        )

        val hadBackupSnapshot = backedUpSettingsFile.exists()
        syncBackupStorageLocations(loaded)
        if (!hadBackupSnapshot && loaded.cloudBackupEnabled && backedUpSettingsFile.exists()) {
            // Schedule an initial Auto Backup snapshot immediately on first launch after a 1.x -> 2.x upgrade
            notifyBackupManager()
        }
        return loaded
    }

    override fun saveSettings(settings: SlingshotSettings) {
        writeSettingsToPrefs(settings)
        syncBackupStorageLocations(settings)
        notifyBackupManager()
    }

    private fun writeSettingsToPrefs(settings: SlingshotSettings) {
        prefs.edit()
            .putString(KEY_DEFAULT_TAB, settings.defaultTab.prefValue)
            .putString(KEY_TOP_BAR_HEIGHT, settings.topBarHeight.prefValue)
            .putString(KEY_24_HOUR_TIME, if (settings.is24HourTime) "24" else "12")
            .putBoolean(KEY_DEDUPLICATE_EVENTS, settings.deduplicateEvents)
            .putInt(KEY_NUM_HISTORICAL, settings.numHistoricalEvents)
            .putInt(KEY_MAIN_COLOUR, settings.mainColour)
            .putInt(KEY_HISTORICAL_COLOUR, settings.historicalColour)
            .putInt(KEY_BACKGROUND_COLOUR, settings.backgroundColour)
            .putBoolean(KEY_MENSTRUAL_ENABLED, settings.menstrualEnabled)
            .putString(KEY_MENSTRUAL_ICON, settings.menstrualIcon)
            .putBoolean(KEY_MENSTRUAL_OVULATION, settings.predictOvulation)
            .putBoolean(KEY_MENSTRUAL_FERTILITY, settings.predictFertility)
            .putBoolean(KEY_MENSTRUAL_IRREGULAR, settings.ignoreIrregularFlows)
            .putBoolean(KEY_CLOUD_BACKUP_ENABLED, settings.cloudBackupEnabled)
            .apply()
    }

    /**
     * Enforces the user's cloud backup preference at the filesystem level:
     * - When enabled: writes `backed_up_settings.json` and stores `menstrual_events` in `filesDir`
     *   (the two paths explicitly `<include>`d in `backup_rules.xml` / `data_extraction_rules.xml`).
     * - When disabled: deletes `backed_up_settings.json` from `filesDir` and moves `menstrual_events`
     *   into Android's OS-excluded `noBackupFilesDir`, so zero bytes are eligible for cloud backup.
     */
    private fun syncBackupStorageLocations(settings: SlingshotSettings) {
        try {
            appContext.filesDir?.mkdirs()
            appContext.noBackupFilesDir?.mkdirs()
            if (settings.cloudBackupEnabled) {
                if (localOnlyMenstrualFile.exists()) {
                    if (!backedUpMenstrualFile.exists()) {
                        localOnlyMenstrualFile.copyTo(backedUpMenstrualFile, overwrite = true)
                    }
                    localOnlyMenstrualFile.delete()
                }
                backedUpSettingsFile.writeText(json.encodeToString(settings))
            } else {
                if (backedUpSettingsFile.exists()) {
                    backedUpSettingsFile.delete()
                }
                if (backedUpMenstrualFile.exists()) {
                    backedUpMenstrualFile.copyTo(localOnlyMenstrualFile, overwrite = true)
                    backedUpMenstrualFile.delete()
                }
            }
        } catch (_: Exception) {
        }
    }

    override fun loadMenstrualRecords(): List<MenstrualRecord> {
        return try {
            val activeFile = when {
                isCloudBackupEnabled() && backedUpMenstrualFile.exists() -> backedUpMenstrualFile
                localOnlyMenstrualFile.exists() -> localOnlyMenstrualFile
                backedUpMenstrualFile.exists() -> backedUpMenstrualFile
                else -> return emptyList()
            }
            val raw = activeFile.readText()
            LegacyV1MigrationParser.parseMenstrualRecordsJson(raw)
        } catch (_: Exception) {
            emptyList()
        }
    }

    override fun saveMenstrualRecords(records: List<MenstrualRecord>) {
        try {
            appContext.filesDir?.mkdirs()
            appContext.noBackupFilesDir?.mkdirs()
            val arr = JsonArray(
                records.map { rec ->
                    JsonObject(
                        mapOf(
                            "date" to JsonPrimitive(rec.date.toString()),
                            "event" to JsonPrimitive(rec.event)
                        )
                    )
                }
            )
            if (isCloudBackupEnabled()) {
                backedUpMenstrualFile.writeText(arr.toString())
                if (localOnlyMenstrualFile.exists()) {
                    localOnlyMenstrualFile.delete()
                }
            } else {
                localOnlyMenstrualFile.writeText(arr.toString())
                if (backedUpMenstrualFile.exists()) {
                    backedUpMenstrualFile.delete()
                }
            }
            notifyBackupManager()
        } catch (_: Exception) {
        }
    }

    private fun notifyBackupManager() {
        try {
            BackupManager.dataChanged(appContext.packageName)
        } catch (_: Exception) {
        }
    }

    companion object {
        const val MENSTRUAL_EVENTS_FILE = "menstrual_events"
        const val BACKED_UP_SETTINGS_FILE = "backed_up_settings.json"
        const val KEY_DEFAULT_TAB = "settings_key_default_tab"
        const val KEY_TOP_BAR_HEIGHT = "settings_key_top_bar_height"
        const val KEY_24_HOUR_TIME = "settings_key_24_hour_time"
        const val KEY_DEDUPLICATE_EVENTS = "settings_key_deduplicate_events"
        const val KEY_NUM_HISTORICAL = "settings_key_num_historical"
        const val KEY_MAIN_COLOUR = "settings_key_colour"
        const val KEY_HISTORICAL_COLOUR = "settings_key_historical_colour"
        const val KEY_BACKGROUND_COLOUR = "settings_key_background_colour"
        const val KEY_MENSTRUAL_ENABLED = "settings_key_menstrual_enabled"
        const val KEY_MENSTRUAL_ICON = "settings_key_menstrual_blood_image"
        const val KEY_MENSTRUAL_OVULATION = "settings_key_menstrual_ovulation"
        const val KEY_MENSTRUAL_FERTILITY = "settings_key_menstrual_fertility"
        const val KEY_MENSTRUAL_IRREGULAR = "settings_key_menstrual_irregular"
        const val KEY_CLOUD_BACKUP_ENABLED = "settings_key_cloud_backup_enabled"
        const val PREFIX_ACCOUNT = "settings_account_"
        const val PREFIX_CALENDAR = "settings_calendar_"
    }
}

class AndroidPlatformEnvironment(
    private val appContext: Context,
    override val storage: AndroidPlatformStorage = AndroidPlatformStorage(appContext),
    override val calendarService: AndroidGoogleCalendarService = AndroidGoogleCalendarService(appContext, storage.prefs)
) : PlatformEnvironment {

    override val appPlatform: AppPlatform = AppPlatform.ANDROID

    override fun openExternalUrl(url: String) {
        try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            appContext.startActivity(intent)
        } catch (_: Exception) {
        }
    }

    companion object {
        @Volatile
        private var instance: AndroidPlatformEnvironment? = null

        /**
         * Process-wide singleton ensuring that [SlingshotViewModel] (retained across configuration
         * changes and permission relaunches) and the hosting Activity's `ActivityResultLauncher`s
         * always share the exact same [AndroidGoogleCalendarService] instance.
         */
        fun getInstance(context: Context): AndroidPlatformEnvironment {
            return instance ?: synchronized(this) {
                instance ?: AndroidPlatformEnvironment(context.applicationContext).also {
                    instance = it
                }
            }
        }
    }
}
