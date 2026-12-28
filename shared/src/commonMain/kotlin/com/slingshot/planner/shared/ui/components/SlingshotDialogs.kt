/*
 * Slingshot Organizer
 * Copyright (C) 2021-2026 Slingshot Collective
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.slingshot.planner.shared.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import com.slingshot.planner.shared.platform.AppPlatform
import com.slingshot.planner.shared.platform.CalDavAccountInput
import com.slingshot.planner.shared.platform.IcsSubscriptionInput
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.slingshot.planner.shared.data.ArtworkCatalog
import com.slingshot.planner.shared.data.ColourPalette
import com.slingshot.planner.shared.data.toComposeColor
import com.slingshot.planner.shared.generated.resources.Res
import com.slingshot.planner.shared.generated.resources.about_body
import com.slingshot.planner.shared.generated.resources.about_license_notice
import com.slingshot.planner.shared.generated.resources.about_report_issues_prefix
import com.slingshot.planner.shared.generated.resources.about_title
import com.slingshot.planner.shared.generated.resources.color_picker_default_title
import com.slingshot.planner.shared.generated.resources.dialog_cancel
import com.slingshot.planner.shared.generated.resources.dialog_historical_close
import com.slingshot.planner.shared.generated.resources.dialog_historical_title
import com.slingshot.planner.shared.generated.resources.dialog_ok
import com.slingshot.planner.shared.generated.resources.gpl_license_url
import com.slingshot.planner.shared.generated.resources.lunar_event
import com.slingshot.planner.shared.generated.resources.paper_copies_body
import com.slingshot.planner.shared.generated.resources.paper_copies_title
import com.slingshot.planner.shared.generated.resources.privacy_policy_body
import com.slingshot.planner.shared.generated.resources.privacy_policy_body_desktop
import com.slingshot.planner.shared.generated.resources.privacy_policy_body_ios
import com.slingshot.planner.shared.generated.resources.privacy_policy_title
import com.slingshot.planner.shared.generated.resources.privacy_url
import com.slingshot.planner.shared.generated.resources.report_issues_url
import com.slingshot.planner.shared.generated.resources.source_repo_url
import com.slingshot.planner.shared.generated.resources.tooltip_close_esc
import com.slingshot.planner.shared.model.HistoricalEventItem
import com.slingshot.planner.shared.model.LunarEvent
import com.slingshot.planner.shared.model.SimpleDate
import com.slingshot.planner.shared.ui.theme.LocalSlingshotColors
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

/**
 * 5-column color swatch picker replacing both legacy `ColorPickerDialog` and `colorpicker-library.aar`.
 */
@Composable
fun ColorSwatchPickerDialog(
    title: String = stringResource(Res.string.color_picker_default_title),
    colors: List<Int>,
    selectedColor: Int,
    onColorSelected: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            LazyVerticalGrid(
                columns = GridCells.Fixed(5),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                itemsIndexed(colors) { index, colorArgb ->
                    val isSelected = (colorArgb and 0x00FFFFFF) == (selectedColor and 0x00FFFFFF)
                    val composeColor = colorArgb.toComposeColor()
                    val checkColor = if (ColourPalette.isDarkColor(colorArgb)) Color.White else Color.Black
                    val desc = if (isSelected) {
                        "Colour ${index + 1} selected"
                    } else {
                        "Colour ${index + 1}"
                    }

                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(composeColor)
                            .border(
                                width = if (isSelected) 2.dp else 1.dp,
                                color = if (isSelected) checkColor else Color.Gray.copy(alpha = 0.5f),
                                shape = CircleShape
                            )
                            .handCursor()
                            .semantics { contentDescription = desc }
                            .clickable {
                                onColorSelected(colorArgb)
                                onDismiss()
                            }
                    ) {
                        if (isSelected) {
                            Icon(
                                imageVector = Icons.Default.Check,
                                contentDescription = null,
                                tint = checkColor
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.handCursor()) {
                Text(stringResource(Res.string.dialog_cancel))
            }
        }
    )
}

/**
 * Single-choice radio list picker replacing legacy `ListPickerDialog` and `ListPickerDialogStrings`.
 */
@Composable
fun <T> ListOptionPickerDialog(
    title: String,
    options: List<Pair<String, T>>,
    selectedValue: T,
    onOptionSelected: (T) -> Unit,
    onDismiss: () -> Unit
) {
    val listState = rememberLazyListState()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxWidth().heightIn(max = 360.dp)
            ) {
                items(options) { (label, value) ->
                    val selected = value == selectedValue
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .handCursor()
                            .clickable {
                                onOptionSelected(value)
                                onDismiss()
                            }
                            .padding(vertical = 8.dp, horizontal = 4.dp)
                    ) {
                        RadioButton(
                            selected = selected,
                            onClick = null
                        )
                        Spacer(Modifier.width(12.dp))
                        Text(label, style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.handCursor()) {
                Text(stringResource(Res.string.dialog_cancel))
            }
        }
    )
}

/**
 * 0..10 selector dialog for "Historical dates" count, replacing `NumberPickerPreferenceDialog`.
 */
@Composable
fun HistoricalCountPickerDialog(
    title: String,
    currentValue: Int,
    onConfirm: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    var value by rememberSaveable { mutableIntStateOf(currentValue.coerceIn(0, 10)) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "Show $value historical ${if (value == 1) "date" else "dates"} per day",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(bottom = 12.dp)
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    TextButton(
                        onClick = { value = if (value <= 0) 10 else value - 1 },
                        modifier = Modifier.handCursor()
                    ) {
                        Text("−", fontSize = 24.sp, fontWeight = FontWeight.Bold)
                    }
                    Text(
                        text = value.toString(),
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 24.dp)
                    )
                    TextButton(
                        onClick = { value = if (value >= 10) 0 else value + 1 },
                        modifier = Modifier.handCursor()
                    ) {
                        Text("+", fontSize = 24.sp, fontWeight = FontWeight.Bold)
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    listOf(0, 1, 2, 3, 5, 10).forEach { preset ->
                        FilterChip(
                            selected = value == preset,
                            onClick = { value = preset },
                            label = { Text(preset.toString()) },
                            modifier = Modifier.handCursor()
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onConfirm(value)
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

/**
 * Moon phase / solar & lunar eclipse dialog (`moon_dialog.xml`).
 */
@Composable
fun LunarEventDialog(
    lunarEvent: LunarEvent,
    onDismiss: () -> Unit
) {
    val colors = LocalSlingshotColors.current
    val closeBtnFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        runCatching { closeBtnFocus.requestFocus() }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.onPreviewKeyEvent { ev ->
            if (ev.type == KeyEventType.KeyDown &&
                (ev.key == Key.Escape || ev.key == Key.Enter || ev.key == Key.NumPadEnter)
            ) {
                onDismiss()
                true
            } else {
                false
            }
        },
        title = { Text(stringResource(Res.string.lunar_event)) },
        text = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().padding(8.dp)
            ) {
                TintedVectorImage(
                    resource = ArtworkCatalog.moonIconForPhase(lunarEvent.phase),
                    tint = colors.mainColor,
                    contentDescription = lunarEvent.description,
                    modifier = Modifier.weight(1f).heightIn(max = 72.dp).padding(end = 8.dp)
                )
                Text(
                    text = lunarEvent.description,
                    fontSize = 18.sp,
                    modifier = Modifier.weight(3f).padding(start = 8.dp)
                )
            }
        },
        confirmButton = {
            SlingshotTooltipBox(tooltip = stringResource(Res.string.tooltip_close_esc)) {
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.focusRequester(closeBtnFocus).handCursor()
                ) {
                    Text(stringResource(Res.string.dialog_ok))
                }
            }
        }
    )
}

/**
 * Full daily radical history dialog (`HistoricalEventDialog.java` + `historical_event_item.xml`).
 */
@Composable
fun HistoricalEventsDialog(
    date: SimpleDate,
    events: List<HistoricalEventItem>,
    onDismiss: () -> Unit
) {
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val closeBtnFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        runCatching { closeBtnFocus.requestFocus() }
    }
    val baseTitle = stringResource(Res.string.dialog_historical_title)
    val fullTitle = "$baseTitle for ${date.monthNameTitle} ${date.day}"

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.onPreviewKeyEvent { ev ->
            if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
            when (ev.key) {
                Key.Escape, Key.Enter, Key.NumPadEnter -> {
                    onDismiss()
                    true
                }
                Key.DirectionDown -> {
                    scope.launch { listState.scrollBy(90f) }
                    true
                }
                Key.DirectionUp -> {
                    scope.launch { listState.scrollBy(-90f) }
                    true
                }
                Key.PageDown -> {
                    scope.launch { listState.scrollBy(320f) }
                    true
                }
                Key.PageUp -> {
                    scope.launch { listState.scrollBy(-320f) }
                    true
                }
                else -> false
            }
        },
        title = { Text(fullTitle) },
        text = {
            LazyColumn(
                state = listState,
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxWidth().heightIn(max = 420.dp)
            ) {
                items(events) { item ->
                    Row(
                        verticalAlignment = Alignment.Top,
                        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)
                    ) {
                        if (item.year.isNotBlank()) {
                            Text(
                                text = item.year,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(end = 8.dp)
                            )
                        }
                        Text(
                            text = item.cleanEventText,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        },
        confirmButton = {
            SlingshotTooltipBox(tooltip = stringResource(Res.string.tooltip_close_esc)) {
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.focusRequester(closeBtnFocus).handCursor()
                ) {
                    Text(stringResource(Res.string.dialog_historical_close))
                }
            }
        }
    )
}

@Composable
fun AboutSlingshotDialog(
    onOpenWebsite: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val scrollState = rememberScrollState()
    val sourceRepoUrl = stringResource(Res.string.source_repo_url)
    val reportIssuesPrefix = stringResource(Res.string.about_report_issues_prefix)
    val reportIssuesUrl = stringResource(Res.string.report_issues_url)
    val gplLicenseUrl = stringResource(Res.string.gpl_license_url)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.about_title), fontWeight = FontWeight.Bold) },
        text = {
            SelectionContainer {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp)
                        .verticalScroll(scrollState)
                ) {
                    Text(
                        text = stringResource(Res.string.about_body),
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = "Visit slingshotcollective.org",
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .handCursor()
                            .clickable { onOpenWebsite("https://slingshotcollective.org") }
                            .padding(vertical = 4.dp)
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = buildAnnotatedString {
                            append("$reportIssuesPrefix ")
                            withLink(
                                LinkAnnotation.Clickable(
                                    tag = "report_issues",
                                    styles = TextLinkStyles(
                                        style = SpanStyle(
                                            color = MaterialTheme.colorScheme.primary,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    ),
                                    linkInteractionListener = { onOpenWebsite(reportIssuesUrl) }
                                )
                            ) {
                                append(reportIssuesUrl)
                            }
                        },
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = stringResource(Res.string.about_license_notice),
                        style = MaterialTheme.typography.bodySmall
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "Source Code (GitHub) • GNU GPLv3 License",
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier
                            .handCursor()
                            .clickable { onOpenWebsite(sourceRepoUrl) }
                            .padding(vertical = 4.dp)
                    )
                    Text(
                        text = "Read full GNU GPLv3 terms (gnu.org)",
                        color = MaterialTheme.colorScheme.primary,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier
                            .handCursor()
                            .clickable { onOpenWebsite(gplLicenseUrl) }
                            .padding(vertical = 2.dp)
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.handCursor()) {
                Text(stringResource(Res.string.dialog_ok))
            }
        }
    )
}

/**
 * Invites users to visit the Long Haul Infoshop & bookstore in Berkeley to pick up
 * paper copies of the Slingshot Organizer and Slingshot Newspaper.
 */
@Composable
fun LongHaulPaperCopiesDialog(
    onOpenWebsite: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val scrollState = rememberScrollState()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.paper_copies_title), fontWeight = FontWeight.Bold) },
        text = {
            SelectionContainer {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(scrollState)
                ) {
                    Text(
                        text = stringResource(Res.string.paper_copies_body),
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = "thelonghaul.org • slingshotcollective.org",
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .handCursor()
                            .clickable { onOpenWebsite("https://slingshotcollective.org") }
                            .padding(vertical = 4.dp)
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.handCursor()) {
                Text(stringResource(Res.string.dialog_ok))
            }
        }
    )
}

@Composable
fun PrivacyPolicyDialog(
    onOpenWebsite: (String) -> Unit,
    onDismiss: () -> Unit,
    appPlatform: AppPlatform = AppPlatform.DESKTOP
) {
    val scrollState = rememberScrollState()
    val onlineUrl = stringResource(Res.string.privacy_url)
    val bodyRes = when (appPlatform) {
        AppPlatform.ANDROID -> Res.string.privacy_policy_body
        AppPlatform.IOS -> Res.string.privacy_policy_body_ios
        AppPlatform.DESKTOP -> Res.string.privacy_policy_body_desktop
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.privacy_policy_title), fontWeight = FontWeight.Bold) },
        text = {
            SelectionContainer {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 440.dp)
                        .verticalScroll(scrollState)
                ) {
                    Text(
                        text = stringResource(bodyRes),
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = "View online Privacy Policy",
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .handCursor()
                            .clickable { onOpenWebsite(onlineUrl) }
                            .padding(vertical = 4.dp)
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.handCursor()) {
                Text(stringResource(Res.string.dialog_ok))
            }
        }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CalDavAccountConnectDialog(
    onConnect: suspend (CalDavAccountInput) -> Result<String>,
    onDismiss: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val scrollState = rememberScrollState()

    var serverUrl by rememberSaveable { mutableStateOf("") }
    var username by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    var displayName by rememberSaveable { mutableStateOf("") }
    var showPassword by rememberSaveable { mutableStateOf(false) }
    var isConnecting by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    val presets = remember {
        listOf(
            "Nextcloud" to "https://cloud.example.org/remote.php/dav",
            "Fastmail" to "https://caldav.fastmail.com/dav/",
            "iCloud" to "https://caldav.icloud.com",
            "Radicale" to "http://localhost:5232"
        )
    }

    AlertDialog(
        onDismissRequest = { if (!isConnecting) onDismiss() },
        title = { Text("Connect CalDAV Account", fontWeight = FontWeight.Bold) },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 460.dp)
                    .verticalScroll(scrollState)
            ) {
                Text(
                    text = "Two-way sync with Nextcloud, Radicale, Baïkal, Fastmail, iCloud (using an App-Specific Password), or any CalDAV server.",
                    style = MaterialTheme.typography.bodySmall
                )

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    presets.forEach { (label, templateUrl) ->
                        FilterChip(
                            selected = serverUrl == templateUrl,
                            onClick = { serverUrl = templateUrl },
                            label = { Text(label, fontSize = 12.sp) },
                            modifier = Modifier.handCursor()
                        )
                    }
                }

                OutlinedTextField(
                    value = serverUrl,
                    onValueChange = {
                        serverUrl = it
                        errorMessage = null
                    },
                    label = { Text("CalDAV Server URL") },
                    placeholder = { Text("https://cloud.example.org/remote.php/dav") },
                    singleLine = true,
                    enabled = !isConnecting,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = username,
                    onValueChange = {
                        username = it
                        errorMessage = null
                    },
                    label = { Text("Username or Email") },
                    singleLine = true,
                    enabled = !isConnecting,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = password,
                    onValueChange = {
                        password = it
                        errorMessage = null
                    },
                    label = { Text("Password / App Password") },
                    singleLine = true,
                    enabled = !isConnecting,
                    visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        TextButton(
                            onClick = { showPassword = !showPassword },
                            modifier = Modifier.handCursor()
                        ) {
                            Text(if (showPassword) "Hide" else "Show", fontSize = 12.sp)
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = displayName,
                    onValueChange = { displayName = it },
                    label = { Text("Account Label (optional)") },
                    singleLine = true,
                    enabled = !isConnecting,
                    modifier = Modifier.fillMaxWidth()
                )

                if (isConnecting) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.padding(top = 4.dp)
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        Text("Discovering calendars…", style = MaterialTheme.typography.bodySmall)
                    }
                }

                errorMessage?.let { err ->
                    Text(
                        text = err,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !isConnecting,
                onClick = {
                    isConnecting = true
                    errorMessage = null
                    scope.launch {
                        val res = onConnect(
                            CalDavAccountInput(
                                displayName = displayName,
                                serverUrl = serverUrl,
                                username = username,
                                password = password
                            )
                        )
                        isConnecting = false
                        res.fold(
                            onSuccess = { onDismiss() },
                            onFailure = { e -> errorMessage = e.message ?: "Failed to connect to CalDAV server." }
                        )
                    }
                },
                modifier = Modifier.handCursor(!isConnecting)
            ) {
                Text("Connect")
            }
        },
        dismissButton = {
            TextButton(
                enabled = !isConnecting,
                onClick = onDismiss,
                modifier = Modifier.handCursor(!isConnecting)
            ) {
                Text(stringResource(Res.string.dialog_cancel))
            }
        }
    )
}

@Composable
fun IcsSubscriptionConnectDialog(
    onSubscribe: suspend (IcsSubscriptionInput) -> Result<String>,
    onDismiss: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val scrollState = rememberScrollState()

    var url by rememberSaveable { mutableStateOf("") }
    var displayName by rememberSaveable { mutableStateOf("") }
    var isFetching by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = { if (!isFetching) onDismiss() },
        title = { Text("Subscribe to .ics Calendar URL", fontWeight = FontWeight.Bold) },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp)
                    .verticalScroll(scrollState)
            ) {
                Text(
                    text = "Subscribe to any https:// or webcal:// iCalendar feed. For Google Calendar: open Google Calendar on the web → Settings → select your calendar → Integrate calendar → copy \"Secret address in iCal format\".",
                    style = MaterialTheme.typography.bodySmall
                )

                OutlinedTextField(
                    value = url,
                    onValueChange = {
                        url = it
                        errorMessage = null
                    },
                    label = { Text(".ics or webcal:// URL") },
                    placeholder = { Text("https://calendar.google.com/calendar/ical/.../basic.ics") },
                    singleLine = true,
                    enabled = !isFetching,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = displayName,
                    onValueChange = { displayName = it },
                    label = { Text("Calendar Name (optional)") },
                    placeholder = { Text("Auto-detected from feed if blank") },
                    singleLine = true,
                    enabled = !isFetching,
                    modifier = Modifier.fillMaxWidth()
                )

                if (isFetching) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.padding(top = 4.dp)
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        Text("Fetching .ics feed…", style = MaterialTheme.typography.bodySmall)
                    }
                }

                errorMessage?.let { err ->
                    Text(
                        text = err,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !isFetching,
                onClick = {
                    isFetching = true
                    errorMessage = null
                    scope.launch {
                        val res = onSubscribe(
                            IcsSubscriptionInput(
                                displayName = displayName,
                                url = url
                            )
                        )
                        isFetching = false
                        res.fold(
                            onSuccess = { onDismiss() },
                            onFailure = { e -> errorMessage = e.message ?: "Failed to fetch .ics feed." }
                        )
                    }
                },
                modifier = Modifier.handCursor(!isFetching)
            ) {
                Text("Subscribe")
            }
        },
        dismissButton = {
            TextButton(
                enabled = !isFetching,
                onClick = onDismiss,
                modifier = Modifier.handCursor(!isFetching)
            ) {
                Text(stringResource(Res.string.dialog_cancel))
            }
        }
    )
}
