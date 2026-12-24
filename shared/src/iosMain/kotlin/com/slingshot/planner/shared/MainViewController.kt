/*
 * Slingshot Organizer
 * Copyright (C) 2021-2026 Slingshot Collective
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.slingshot.planner.shared

import androidx.compose.runtime.remember
import androidx.compose.ui.window.ComposeUIViewController
import com.slingshot.planner.shared.platform.IosPlatformEnvironment
import com.slingshot.planner.shared.ui.SlingshotApp
import platform.UIKit.UIViewController

/**
 * Entry point exported to SwiftUI (`iosApp`) via `Shared.framework`.
 */
fun MainViewController(): UIViewController = ComposeUIViewController {
    val environment = remember { IosPlatformEnvironment() }
    SlingshotApp(environment = environment)
}
