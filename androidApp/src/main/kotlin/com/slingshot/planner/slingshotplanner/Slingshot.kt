/*
 * Slingshot Organizer
 * Copyright (C) 2021-2026 Slingshot Collective
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.slingshot.planner.slingshotplanner

import android.accounts.AccountManager
import android.app.Activity
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import android.view.KeyboardShortcutGroup
import android.view.KeyboardShortcutInfo
import android.view.Menu
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.tooling.preview.Devices
import androidx.compose.ui.tooling.preview.Preview
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.slingshot.planner.shared.model.CalendarTab
import com.slingshot.planner.shared.model.SlingshotSettings
import com.slingshot.planner.shared.platform.AndroidPlatformEnvironment
import com.slingshot.planner.shared.ui.SlingshotApp
import com.slingshot.planner.shared.ui.previews.PreviewPlatformEnvironment
import kotlinx.coroutines.launch

/**
 * Android launcher Activity replacing legacy `Slingshot.java`.
 *
 * Implements:
 * - Edge-to-edge system bar rendering (`enableEdgeToEdge()`)
 * - Modern `ActivityResultContracts` for runtime permissions, Google Account Picker, and OAuth consent
 * - Android Desktop / Tablet System Keyboard Shortcut Helper (`onProvideKeyboardShortcuts`)
 */
class Slingshot : ComponentActivity() {

    private lateinit var environment: AndroidPlatformEnvironment
    private var pendingOAuthAccount: String = ""

    private val permissionsLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        val allGranted = grants.values.isNotEmpty() && grants.values.all { it }
        environment.calendarService.onPermissionsResult(allGranted)
    }

    private val accountPickerLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val accountName = result.data?.getStringExtra(AccountManager.KEY_ACCOUNT_NAME)
            environment.calendarService.onAccountPicked(accountName)
        } else {
            environment.calendarService.onAppResumed()
        }
    }

    private val oauthConsentLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val acct = pendingOAuthAccount
        pendingOAuthAccount = ""
        environment.calendarService.onOAuthResult(
            accountName = acct,
            granted = result.resultCode == Activity.RESULT_OK
        )
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
        }

        environment = AndroidPlatformEnvironment.getInstance(applicationContext)

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    environment.calendarService.permissionRequests.collect { perms ->
                        permissionsLauncher.launch(perms)
                    }
                }
                launch {
                    environment.calendarService.accountPickerRequests.collect { intent ->
                        accountPickerLauncher.launch(intent)
                    }
                }
                launch {
                    environment.calendarService.oauthConsentRequests.collect { req ->
                        pendingOAuthAccount = req.accountName
                        oauthConsentLauncher.launch(req.intent)
                    }
                }
            }
        }

        setContent {
            SlingshotApp(
                environment = environment,
                onConnectAccountClick = { environment.calendarService.launchAccountPicker() }
            )
        }
    }

    override fun onResume() {
        super.onResume()
        environment.calendarService.onAppResumed()
    }

    /**
     * Publishes Slingshot's keyboard shortcuts to the Android Desktop / Tablet system
     * Keyboard Shortcut Helper (`Meta+/`), matching the handlers in `SlingshotApp.kt`
     * and `EventDetailScreens.kt` (per Android Adaptive Skill `keyboard_shortcuts.md`).
     */
    override fun onProvideKeyboardShortcuts(
        data: MutableList<KeyboardShortcutGroup>?,
        menu: Menu?,
        deviceId: Int
    ) {
        super.onProvideKeyboardShortcuts(data, menu, deviceId)
        val navGroup = KeyboardShortcutGroup(
            "Calendar Navigation",
            listOf(
                KeyboardShortcutInfo("Previous Week / Day (or Month Day)", KeyEvent.KEYCODE_DPAD_LEFT, 0),
                KeyboardShortcutInfo("Next Week / Day (or Month Day)", KeyEvent.KEYCODE_DPAD_RIGHT, 0),
                KeyboardShortcutInfo("Previous Month (in Month View)", KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.META_SHIFT_ON),
                KeyboardShortcutInfo("Next Month (in Month View)", KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.META_SHIFT_ON),
                KeyboardShortcutInfo("Next Event or Item", KeyEvent.KEYCODE_TAB, 0),
                KeyboardShortcutInfo("Previous Event or Item", KeyEvent.KEYCODE_TAB, KeyEvent.META_SHIFT_ON),
                KeyboardShortcutInfo("Open Selected Event, Item, or Day", KeyEvent.KEYCODE_ENTER, 0),
                KeyboardShortcutInfo("Month View", KeyEvent.KEYCODE_1, KeyEvent.META_CTRL_ON),
                KeyboardShortcutInfo("Week View", KeyEvent.KEYCODE_2, KeyEvent.META_CTRL_ON),
                KeyboardShortcutInfo("Day View", KeyEvent.KEYCODE_3, KeyEvent.META_CTRL_ON),
                KeyboardShortcutInfo("Jump to Today", KeyEvent.KEYCODE_T, KeyEvent.META_CTRL_ON),
                KeyboardShortcutInfo("Previous Period", KeyEvent.KEYCODE_PAGE_UP, 0),
                KeyboardShortcutInfo("Next Period", KeyEvent.KEYCODE_PAGE_DOWN, 0)
            )
        )
        val actionsGroup = KeyboardShortcutGroup(
            "Events, Menstrual & Sync",
            listOf(
                KeyboardShortcutInfo("Toggle Menstrual Flow (when enabled)", KeyEvent.KEYCODE_SPACE, 0),
                KeyboardShortcutInfo("Open Menstrual Calendar (when enabled)", KeyEvent.KEYCODE_SPACE, KeyEvent.META_SHIFT_ON),
                KeyboardShortcutInfo("Add Event", KeyEvent.KEYCODE_N, KeyEvent.META_CTRL_ON),
                KeyboardShortcutInfo("Save Event", KeyEvent.KEYCODE_S, KeyEvent.META_CTRL_ON),
                KeyboardShortcutInfo("Sync Calendars", KeyEvent.KEYCODE_R, KeyEvent.META_CTRL_ON),
                KeyboardShortcutInfo("Dismiss Dialog, Pane, or Selection", KeyEvent.KEYCODE_ESCAPE, 0)
            )
        )
        data?.add(navGroup)
        data?.add(actionsGroup)
    }
}

@Preview(name = "Phone", device = Devices.PHONE, showBackground = true)
@Preview(name = "Foldable", device = Devices.FOLDABLE, showBackground = true)
@Preview(name = "Tablet", device = Devices.TABLET, showBackground = true)
@Preview(name = "Desktop", device = Devices.DESKTOP, showBackground = true)
annotation class FormFactorPreviews

@FormFactorPreviews
@Composable
fun SlingshotWeeklyFormFactorPreview() {
    val env = remember { PreviewPlatformEnvironment() }
    SlingshotApp(environment = env)
}

@FormFactorPreviews
@Composable
fun SlingshotMonthlyFormFactorPreview() {
    val env = remember {
        PreviewPlatformEnvironment(
            initialSettings = SlingshotSettings(defaultTab = CalendarTab.MONTH, menstrualEnabled = true)
        )
    }
    SlingshotApp(environment = env)
}
