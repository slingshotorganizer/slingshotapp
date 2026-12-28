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
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.slingshot.planner.shared.data.ColourPalette
import com.slingshot.planner.shared.data.toComposeColor
import com.slingshot.planner.shared.generated.resources.Res
import com.slingshot.planner.shared.generated.resources.contact_list_url
import com.slingshot.planner.shared.generated.resources.essays_url
import com.slingshot.planner.shared.generated.resources.privacy_url
import com.slingshot.planner.shared.generated.resources.report_issues_url
import com.slingshot.planner.shared.generated.resources.settings_category_about
import com.slingshot.planner.shared.generated.resources.settings_category_account
import com.slingshot.planner.shared.generated.resources.settings_category_contact_list
import com.slingshot.planner.shared.generated.resources.settings_category_essays
import com.slingshot.planner.shared.generated.resources.settings_category_interface
import com.slingshot.planner.shared.generated.resources.settings_category_menstrual
import com.slingshot.planner.shared.generated.resources.settings_category_paper_copies
import com.slingshot.planner.shared.generated.resources.settings_category_privacy
import com.slingshot.planner.shared.generated.resources.settings_category_report_issues
import com.slingshot.planner.shared.generated.resources.settings_category_resources
import com.slingshot.planner.shared.generated.resources.settings_menstrual_help
import com.slingshot.planner.shared.generated.resources.settings_menstrual_help_summary
import com.slingshot.planner.shared.generated.resources.settings_summary_cloud_backup
import com.slingshot.planner.shared.generated.resources.settings_summary_menstrual_irregular
import com.slingshot.planner.shared.generated.resources.settings_summary_pre_num_historical
import com.slingshot.planner.shared.generated.resources.settings_title_24_hour_time
import com.slingshot.planner.shared.generated.resources.settings_title_background_colour
import com.slingshot.planner.shared.generated.resources.settings_title_cloud_backup
import com.slingshot.planner.shared.generated.resources.settings_title_colour
import com.slingshot.planner.shared.generated.resources.settings_title_deduplicate_events
import com.slingshot.planner.shared.generated.resources.settings_title_default_tab
import com.slingshot.planner.shared.generated.resources.settings_title_historical_colour
import com.slingshot.planner.shared.generated.resources.settings_title_menstrual_blood_image
import com.slingshot.planner.shared.generated.resources.settings_title_menstrual_enabled
import com.slingshot.planner.shared.generated.resources.settings_title_menstrual_fertility
import com.slingshot.planner.shared.generated.resources.settings_title_menstrual_irregular
import com.slingshot.planner.shared.generated.resources.settings_title_menstrual_ovulation
import com.slingshot.planner.shared.generated.resources.settings_title_num_historical
import com.slingshot.planner.shared.generated.resources.settings_title_top_bar_height
import com.slingshot.planner.shared.generated.resources.tooltip_back_settings
import com.slingshot.planner.shared.model.CalendarAccount
import com.slingshot.planner.shared.model.CalendarEntry
import com.slingshot.planner.shared.model.CalendarTab
import com.slingshot.planner.shared.model.SlingshotSettings
import com.slingshot.planner.shared.model.TopBarHeight
import com.slingshot.planner.shared.platform.AppPlatform
import com.slingshot.planner.shared.platform.CalDavAccountInput
import com.slingshot.planner.shared.platform.IcsSubscriptionInput
import com.slingshot.planner.shared.ui.components.AboutSlingshotDialog
import com.slingshot.planner.shared.ui.components.CalDavAccountConnectDialog
import com.slingshot.planner.shared.ui.components.ColorSwatchPickerDialog
import com.slingshot.planner.shared.ui.components.HistoricalCountPickerDialog
import com.slingshot.planner.shared.ui.components.IcsSubscriptionConnectDialog
import com.slingshot.planner.shared.ui.components.ListOptionPickerDialog
import com.slingshot.planner.shared.ui.components.LongHaulPaperCopiesDialog
import com.slingshot.planner.shared.ui.components.PrivacyPolicyDialog
import com.slingshot.planner.shared.ui.components.SlingshotTooltipBox
import com.slingshot.planner.shared.ui.components.handCursor
import org.jetbrains.compose.resources.stringResource

enum class SettingsSubScreen {
    ROOT,
    INTERFACE,
    MENSTRUAL,
    RESOURCES
}

/**
 * Compose Multiplatform migration of `SettingsFragment.java` + `res/xml/preferences.xml`,
 * rendered inside Slingshot's signature left navigation drawer (`320.dp` wide, `#CCCCCC`).
 */
@Composable
fun SettingsDrawerContent(
    subScreen: SettingsSubScreen,
    onSubScreenChange: (SettingsSubScreen) -> Unit,
    settings: SlingshotSettings,
    onUpdateSettings: ((SlingshotSettings) -> SlingshotSettings) -> Unit,
    accounts: List<CalendarAccount>,
    calendarsByAccount: Map<String, List<CalendarEntry>>,
    onAccountEnabledChange: (String, Boolean) -> Unit,
    onCalendarSelectedChange: (String, String, Boolean) -> Unit,
    onConnectAccountClick: (() -> Unit)?,
    onOpenMenstrualCalendar: () -> Unit,
    onOpenExternalUrl: (String) -> Unit,
    supportsExternalCalDavAndIcs: Boolean = false,
    removableAccounts: Set<String> = emptySet(),
    systemCalendarPermissionActionLabel: String? = null,
    onConnectCalDavAccount: (suspend (CalDavAccountInput) -> Result<String>)? = null,
    onAddIcsSubscription: (suspend (IcsSubscriptionInput) -> Result<String>)? = null,
    onRemoveAccount: ((String) -> Unit)? = null,
    onImportIcsClick: (() -> Unit)? = null,
    onExportIcsClick: (() -> Unit)? = null,
    onSystemCalendarPermissionAction: (() -> Unit)? = null,
    supportsGooglePlayBackup: Boolean = false,
    appPlatform: AppPlatform = AppPlatform.DESKTOP,
    modifier: Modifier = Modifier
) {
    val scrollState = rememberScrollState()

    var showDefaultTabDialog by rememberSaveable { mutableStateOf(false) }
    var showTopBarHeightDialog by rememberSaveable { mutableStateOf(false) }
    var showHourFormatDialog by rememberSaveable { mutableStateOf(false) }
    var showNumHistoricalDialog by rememberSaveable { mutableStateOf(false) }
    var showMainColourDialog by rememberSaveable { mutableStateOf(false) }
    var showHistoricalColourDialog by rememberSaveable { mutableStateOf(false) }
    var showBackgroundColourDialog by rememberSaveable { mutableStateOf(false) }
    var showMenstrualIconDialog by rememberSaveable { mutableStateOf(false) }
    var showAboutDialog by rememberSaveable { mutableStateOf(false) }
    var showPaperCopiesDialog by rememberSaveable { mutableStateOf(false) }
    var showPrivacyDialog by rememberSaveable { mutableStateOf(false) }
    var showCalDavConnectDialog by rememberSaveable { mutableStateOf(false) }
    var showIcsSubscribeDialog by rememberSaveable { mutableStateOf(false) }
    var pendingRemoveAccountName by rememberSaveable { mutableStateOf<String?>(null) }

    val contactListUrl = stringResource(Res.string.contact_list_url)
    val essaysUrl = stringResource(Res.string.essays_url)
    val privacyUrl = stringResource(Res.string.privacy_url)
    val reportIssuesUrl = stringResource(Res.string.report_issues_url)

    Column(
        modifier = modifier
            .fillMaxHeight()
            .background(Color(0xFFCCCCCC))
            .windowInsetsPadding(
                WindowInsets.safeDrawing.only(WindowInsetsSides.Start + WindowInsetsSides.Vertical)
            )
            .width(304.dp)
    ) {
        if (subScreen != SettingsSubScreen.ROOT) {
            val subTitle = when (subScreen) {
                SettingsSubScreen.INTERFACE -> stringResource(Res.string.settings_category_interface)
                SettingsSubScreen.MENSTRUAL -> stringResource(Res.string.settings_category_menstrual)
                SettingsSubScreen.RESOURCES -> stringResource(Res.string.settings_category_resources)
                SettingsSubScreen.ROOT -> ""
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFFB8B8B8))
                    .padding(horizontal = 4.dp, vertical = 4.dp)
            ) {
                val backTooltip = stringResource(Res.string.tooltip_back_settings)
                SlingshotTooltipBox(tooltip = backTooltip) {
                    IconButton(
                        onClick = { onSubScreenChange(SettingsSubScreen.ROOT) },
                        modifier = Modifier.handCursor()
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = backTooltip,
                            tint = Color.Black
                        )
                    }
                }
                Text(
                    text = subTitle,
                    fontWeight = FontWeight.Bold,
                    color = Color.Black,
                    fontSize = 16.sp
                )
            }
            HorizontalDivider(color = Color.DarkGray.copy(alpha = 0.3f))
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(scrollState)
                .padding(vertical = 8.dp)
        ) {
            when (subScreen) {
                SettingsSubScreen.ROOT -> {
                    // 1. Account & Calendar Settings
                    Text(
                        text = stringResource(Res.string.settings_category_account),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF444444),
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                    )

                    if (systemCalendarPermissionActionLabel != null && onSystemCalendarPermissionAction != null) {
                        OutlinedButton(
                            onClick = onSystemCalendarPermissionAction,
                            modifier = Modifier
                                .padding(horizontal = 16.dp, vertical = 4.dp)
                                .fillMaxWidth()
                                .handCursor()
                        ) {
                            Text(systemCalendarPermissionActionLabel, fontSize = 12.sp, color = Color.Black)
                        }
                    }

                    if (accounts.isEmpty() && onConnectAccountClick != null) {
                        OutlinedButton(
                            onClick = onConnectAccountClick,
                            modifier = Modifier
                                .padding(horizontal = 16.dp, vertical = 6.dp)
                                .fillMaxWidth()
                                .handCursor()
                        ) {
                            Text("Connect Google Account", color = Color.Black)
                        }
                    } else {
                        accounts.forEach { account ->
                            val isRemovable = account.name in removableAccounts && onRemoveAccount != null
                            DrawerCheckboxItem(
                                title = account.name,
                                checked = account.enabled,
                                indented = false,
                                enabled = true,
                                onCheckedChange = { onAccountEnabledChange(account.name, it) },
                                onRemoveClick = if (isRemovable) {
                                    { pendingRemoveAccountName = account.name }
                                } else {
                                    null
                                }
                            )
                            val cals = calendarsByAccount[account.name].orEmpty()
                            cals.forEach { cal ->
                                val readOnlySuffix = if (!cal.canWrite) " (read-only)" else ""
                                DrawerCheckboxItem(
                                    title = "${cal.displayTitle}$readOnlySuffix",
                                    checked = cal.selected,
                                    indented = true,
                                    enabled = account.enabled,
                                    onCheckedChange = { onCalendarSelectedChange(account.name, cal.id, it) }
                                )
                            }
                        }
                        if (onConnectAccountClick != null) {
                            OutlinedButton(
                                onClick = onConnectAccountClick,
                                modifier = Modifier
                                    .padding(horizontal = 16.dp, vertical = 4.dp)
                                    .handCursor()
                            ) {
                                Text("Add / Switch Google Account", fontSize = 12.sp, color = Color.Black)
                            }
                        }
                    }

                    if (supportsExternalCalDavAndIcs) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 6.dp)
                        ) {
                            if (onConnectCalDavAccount != null) {
                                OutlinedButton(
                                    onClick = { showCalDavConnectDialog = true },
                                    modifier = Modifier.fillMaxWidth().handCursor()
                                ) {
                                    Text("Add CalDAV Account…", fontSize = 12.sp, color = Color.Black)
                                }
                            }
                            if (onAddIcsSubscription != null) {
                                OutlinedButton(
                                    onClick = { showIcsSubscribeDialog = true },
                                    modifier = Modifier.fillMaxWidth().handCursor()
                                ) {
                                    Text("Subscribe to .ics URL…", fontSize = 12.sp, color = Color.Black)
                                }
                            }
                            if (onImportIcsClick != null || onExportIcsClick != null) {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    if (onImportIcsClick != null) {
                                        OutlinedButton(
                                            onClick = onImportIcsClick,
                                            modifier = Modifier.weight(1f).handCursor()
                                        ) {
                                            Text("Import .ics", fontSize = 11.sp, color = Color.Black)
                                        }
                                    }
                                    if (onExportIcsClick != null) {
                                        OutlinedButton(
                                            onClick = onExportIcsClick,
                                            modifier = Modifier.weight(1f).handCursor()
                                        ) {
                                            Text("Export .ics", fontSize = 11.sp, color = Color.Black)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    HorizontalDivider(
                        color = Color.DarkGray.copy(alpha = 0.25f),
                        modifier = Modifier.padding(vertical = 6.dp)
                    )

                    // 2. Interface settings -> Sub-screen
                    DrawerNavItem(
                        title = stringResource(Res.string.settings_category_interface),
                        showChevron = true,
                        onClick = { onSubScreenChange(SettingsSubScreen.INTERFACE) }
                    )

                    // 3. Menstrual Calendar -> Sub-screen
                    DrawerNavItem(
                        title = stringResource(Res.string.settings_category_menstrual),
                        showChevron = true,
                        onClick = { onSubScreenChange(SettingsSubScreen.MENSTRUAL) }
                    )

                    // 4. Google Play Backup toggle (Android only; hidden on iOS & Desktop)
                    if (supportsGooglePlayBackup) {
                        DrawerCheckboxItem(
                            title = stringResource(Res.string.settings_title_cloud_backup),
                            summary = stringResource(Res.string.settings_summary_cloud_backup),
                            checked = settings.cloudBackupEnabled,
                            indented = false,
                            enabled = true,
                            onCheckedChange = { enabled ->
                                onUpdateSettings { it.copy(cloudBackupEnabled = enabled) }
                            }
                        )
                    }

                    HorizontalDivider(
                        color = Color.DarkGray.copy(alpha = 0.25f),
                        modifier = Modifier.padding(vertical = 6.dp)
                    )

                    // 5. About
                    DrawerNavItem(
                        title = stringResource(Res.string.settings_category_about),
                        showChevron = false,
                        onClick = { showAboutDialog = true }
                    )

                    // 6. Support Slingshot (Long Haul bookstore / paper copies)
                    DrawerNavItem(
                        title = stringResource(Res.string.settings_category_paper_copies),
                        showChevron = false,
                        onClick = { showPaperCopiesDialog = true }
                    )

                    // 7. Report issues
                    DrawerNavItem(
                        title = stringResource(Res.string.settings_category_report_issues),
                        showChevron = false,
                        onClick = { onOpenExternalUrl(reportIssuesUrl) }
                    )

                    // 8. Resources -> Sub-screen
                    DrawerNavItem(
                        title = stringResource(Res.string.settings_category_resources),
                        showChevron = true,
                        onClick = { onSubScreenChange(SettingsSubScreen.RESOURCES) }
                    )

                    // 9. Privacy Policy
                    DrawerNavItem(
                        title = stringResource(Res.string.settings_category_privacy),
                        showChevron = false,
                        onClick = { showPrivacyDialog = true }
                    )
                }

                SettingsSubScreen.INTERFACE -> {
                    DrawerValueItem(
                        title = stringResource(Res.string.settings_title_default_tab),
                        summary = settings.defaultTab.label,
                        onClick = { showDefaultTabDialog = true }
                    )
                    DrawerValueItem(
                        title = stringResource(Res.string.settings_title_top_bar_height),
                        summary = settings.topBarHeight.label,
                        onClick = { showTopBarHeightDialog = true }
                    )
                    DrawerValueItem(
                        title = stringResource(Res.string.settings_title_24_hour_time),
                        summary = if (settings.is24HourTime) "24-Hour" else "12-Hour (AM/PM)",
                        onClick = { showHourFormatDialog = true }
                    )
                    DrawerCheckboxItem(
                        title = stringResource(Res.string.settings_title_deduplicate_events),
                        checked = settings.deduplicateEvents,
                        indented = false,
                        enabled = true,
                        onCheckedChange = { checked ->
                            onUpdateSettings { it.copy(deduplicateEvents = checked) }
                        }
                    )
                    DrawerValueItem(
                        title = stringResource(Res.string.settings_title_num_historical),
                        summary = "${stringResource(Res.string.settings_summary_pre_num_historical)} ${settings.numHistoricalEvents}",
                        onClick = { showNumHistoricalDialog = true }
                    )
                    DrawerColorItem(
                        title = stringResource(Res.string.settings_title_colour),
                        colorArgb = settings.mainColour,
                        onClick = { showMainColourDialog = true }
                    )
                    DrawerColorItem(
                        title = stringResource(Res.string.settings_title_historical_colour),
                        colorArgb = settings.historicalColour,
                        onClick = { showHistoricalColourDialog = true }
                    )
                    DrawerColorItem(
                        title = stringResource(Res.string.settings_title_background_colour),
                        colorArgb = settings.backgroundColour,
                        onClick = { showBackgroundColourDialog = true }
                    )
                }

                SettingsSubScreen.MENSTRUAL -> {
                    DrawerCheckboxItem(
                        title = stringResource(Res.string.settings_title_menstrual_enabled),
                        checked = settings.menstrualEnabled,
                        indented = false,
                        enabled = true,
                        onCheckedChange = { enabled ->
                            onUpdateSettings { it.copy(menstrualEnabled = enabled) }
                        }
                    )
                    DrawerValueItem(
                        title = stringResource(Res.string.settings_title_menstrual_blood_image),
                        summary = if (settings.menstrualIcon == "flower") "Flower" else "Blood Drop",
                        enabled = settings.menstrualEnabled,
                        onClick = { showMenstrualIconDialog = true }
                    )
                    DrawerCheckboxItem(
                        title = stringResource(Res.string.settings_title_menstrual_ovulation),
                        checked = settings.predictOvulation,
                        indented = false,
                        enabled = settings.menstrualEnabled,
                        onCheckedChange = { checked ->
                            onUpdateSettings { it.copy(predictOvulation = checked) }
                        }
                    )
                    DrawerCheckboxItem(
                        title = stringResource(Res.string.settings_title_menstrual_fertility),
                        checked = settings.predictFertility,
                        indented = false,
                        enabled = settings.menstrualEnabled,
                        onCheckedChange = { checked ->
                            onUpdateSettings { it.copy(predictFertility = checked) }
                        }
                    )
                    DrawerCheckboxItem(
                        title = stringResource(Res.string.settings_title_menstrual_irregular),
                        summary = stringResource(Res.string.settings_summary_menstrual_irregular),
                        checked = settings.ignoreIrregularFlows,
                        indented = false,
                        enabled = settings.menstrualEnabled,
                        onCheckedChange = { checked ->
                            onUpdateSettings { it.copy(ignoreIrregularFlows = checked) }
                        }
                    )
                    DrawerValueItem(
                        title = stringResource(Res.string.settings_menstrual_help),
                        summary = stringResource(Res.string.settings_menstrual_help_summary),
                        enabled = settings.menstrualEnabled,
                        onClick = onOpenMenstrualCalendar
                    )
                }

                SettingsSubScreen.RESOURCES -> {
                    DrawerNavItem(
                        title = stringResource(Res.string.settings_category_contact_list),
                        showChevron = false,
                        onClick = { onOpenExternalUrl(contactListUrl) }
                    )
                    DrawerNavItem(
                        title = stringResource(Res.string.settings_category_essays),
                        showChevron = false,
                        onClick = { onOpenExternalUrl(essaysUrl) }
                    )
                }
            }
        }
    }

    // Dialogs triggered from Settings
    if (showDefaultTabDialog) {
        ListOptionPickerDialog(
            title = stringResource(Res.string.settings_title_default_tab),
            options = listOf(
                "Day" to CalendarTab.DAY,
                "Week" to CalendarTab.WEEK,
                "Month" to CalendarTab.MONTH
            ),
            selectedValue = settings.defaultTab,
            onOptionSelected = { picked -> onUpdateSettings { it.copy(defaultTab = picked) } },
            onDismiss = { showDefaultTabDialog = false }
        )
    }

    if (showTopBarHeightDialog) {
        ListOptionPickerDialog(
            title = stringResource(Res.string.settings_title_top_bar_height),
            options = listOf(
                "Large" to TopBarHeight.LARGE,
                "Normal" to TopBarHeight.NORMAL,
                "Compact" to TopBarHeight.COMPACT
            ),
            selectedValue = settings.topBarHeight,
            onOptionSelected = { picked -> onUpdateSettings { it.copy(topBarHeight = picked) } },
            onDismiss = { showTopBarHeightDialog = false }
        )
    }

    if (showHourFormatDialog) {
        ListOptionPickerDialog(
            title = stringResource(Res.string.settings_title_24_hour_time),
            options = listOf(
                "12-Hour (AM/PM)" to false,
                "24-Hour" to true
            ),
            selectedValue = settings.is24HourTime,
            onOptionSelected = { picked -> onUpdateSettings { it.copy(is24HourTime = picked) } },
            onDismiss = { showHourFormatDialog = false }
        )
    }

    if (showNumHistoricalDialog) {
        HistoricalCountPickerDialog(
            title = stringResource(Res.string.settings_title_num_historical),
            currentValue = settings.numHistoricalEvents,
            onConfirm = { count -> onUpdateSettings { it.copy(numHistoricalEvents = count) } },
            onDismiss = { showNumHistoricalDialog = false }
        )
    }

    if (showMainColourDialog) {
        ColorSwatchPickerDialog(
            title = stringResource(Res.string.settings_title_colour),
            colors = ColourPalette.ForegroundColorChoices,
            selectedColor = settings.mainColour,
            onColorSelected = { argb -> onUpdateSettings { it.copy(mainColour = argb) } },
            onDismiss = { showMainColourDialog = false }
        )
    }

    if (showHistoricalColourDialog) {
        ColorSwatchPickerDialog(
            title = stringResource(Res.string.settings_title_historical_colour),
            colors = ColourPalette.ForegroundColorChoices,
            selectedColor = settings.historicalColour,
            onColorSelected = { argb -> onUpdateSettings { it.copy(historicalColour = argb) } },
            onDismiss = { showHistoricalColourDialog = false }
        )
    }

    if (showBackgroundColourDialog) {
        ColorSwatchPickerDialog(
            title = stringResource(Res.string.settings_title_background_colour),
            colors = ColourPalette.BackgroundColorChoices,
            selectedColor = settings.backgroundColour,
            onColorSelected = { argb -> onUpdateSettings { it.copy(backgroundColour = argb) } },
            onDismiss = { showBackgroundColourDialog = false }
        )
    }

    if (showMenstrualIconDialog) {
        ListOptionPickerDialog(
            title = stringResource(Res.string.settings_title_menstrual_blood_image),
            options = listOf(
                "Blood Drop" to "blood_drop",
                "Flower" to "flower"
            ),
            selectedValue = settings.menstrualIcon,
            onOptionSelected = { iconKey -> onUpdateSettings { it.copy(menstrualIcon = iconKey) } },
            onDismiss = { showMenstrualIconDialog = false }
        )
    }

    if (showAboutDialog) {
        AboutSlingshotDialog(
            onOpenWebsite = onOpenExternalUrl,
            onDismiss = { showAboutDialog = false }
        )
    }

    if (showPaperCopiesDialog) {
        LongHaulPaperCopiesDialog(
            onOpenWebsite = onOpenExternalUrl,
            onDismiss = { showPaperCopiesDialog = false }
        )
    }

    if (showPrivacyDialog) {
        PrivacyPolicyDialog(
            onOpenWebsite = onOpenExternalUrl,
            onDismiss = { showPrivacyDialog = false },
            appPlatform = appPlatform
        )
    }

    if (showCalDavConnectDialog && onConnectCalDavAccount != null) {
        CalDavAccountConnectDialog(
            onConnect = onConnectCalDavAccount,
            onDismiss = { showCalDavConnectDialog = false }
        )
    }

    if (showIcsSubscribeDialog && onAddIcsSubscription != null) {
        IcsSubscriptionConnectDialog(
            onSubscribe = onAddIcsSubscription,
            onDismiss = { showIcsSubscribeDialog = false }
        )
    }

    pendingRemoveAccountName?.let { acctToRemove ->
        AlertDialog(
            onDismissRequest = { pendingRemoveAccountName = null },
            title = { Text("Remove Account") },
            text = { Text("Remove \"$acctToRemove\" and its cached events from Slingshot Organizer?") },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingRemoveAccountName = null
                        onRemoveAccount?.invoke(acctToRemove)
                    },
                    modifier = Modifier.handCursor()
                ) {
                    Text("Remove")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { pendingRemoveAccountName = null },
                    modifier = Modifier.handCursor()
                ) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun DrawerNavItem(
    title: String,
    showChevron: Boolean,
    onClick: () -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .handCursor()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp)
    ) {
        Text(
            text = title,
            color = Color(0xFF1A1A1A),
            fontSize = 16.sp,
            modifier = Modifier.weight(1f)
        )
        if (showChevron) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = Color(0xFF444444)
            )
        }
    }
}

@Composable
private fun DrawerValueItem(
    title: String,
    summary: String,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    val textAlpha = if (enabled) 1f else 0.45f
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .handCursor(enabled)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Text(
            text = title,
            color = Color(0xFF1A1A1A).copy(alpha = textAlpha),
            fontSize = 16.sp
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = summary,
            color = Color(0xFF444444).copy(alpha = textAlpha),
            fontSize = 13.sp
        )
    }
}

@Composable
private fun DrawerColorItem(
    title: String,
    colorArgb: Int,
    onClick: () -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier
            .fillMaxWidth()
            .handCursor()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Text(
            text = title,
            color = Color(0xFF1A1A1A),
            fontSize = 16.sp,
            modifier = Modifier.weight(1f)
        )
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(CircleShape)
                .background(colorArgb.toComposeColor())
                .border(1.dp, Color.DarkGray, CircleShape)
        )
    }
}

@Composable
private fun DrawerCheckboxItem(
    title: String,
    checked: Boolean,
    indented: Boolean,
    enabled: Boolean,
    summary: String? = null,
    onCheckedChange: (Boolean) -> Unit,
    onRemoveClick: (() -> Unit)? = null
) {
    val alpha = if (enabled) 1f else 0.45f
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .handCursor(enabled)
            .clickable(enabled = enabled) { onCheckedChange(!checked) }
            .padding(
                start = if (indented) 32.dp else 16.dp,
                end = if (onRemoveClick != null) 4.dp else 12.dp,
                top = 6.dp,
                bottom = 6.dp
            )
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = Color(0xFF1A1A1A).copy(alpha = alpha),
                fontSize = if (indented) 14.sp else 15.sp,
                style = MaterialTheme.typography.bodyMedium
            )
            if (!summary.isNullOrBlank()) {
                Text(
                    text = summary,
                    color = Color(0xFF444444).copy(alpha = alpha),
                    fontSize = 12.sp
                )
            }
        }
        Checkbox(
            checked = checked,
            enabled = enabled,
            onCheckedChange = null
        )
        if (onRemoveClick != null) {
            SlingshotTooltipBox(tooltip = "Remove $title") {
                IconButton(
                    onClick = onRemoveClick,
                    modifier = Modifier.size(32.dp).handCursor()
                ) {
                    Icon(
                        imageVector = Icons.Default.Delete,
                        contentDescription = "Remove $title",
                        tint = Color(0xFF555555),
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}
