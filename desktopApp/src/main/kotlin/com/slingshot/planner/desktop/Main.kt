/*
 * Slingshot Organizer
 * Copyright (C) 2021-2026 Slingshot Collective
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.slingshot.planner.desktop

import androidx.compose.runtime.remember
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.slingshot.planner.shared.generated.resources.Res
import com.slingshot.planner.shared.generated.resources.icon_slingshot
import com.slingshot.planner.shared.platform.JvmPlatformEnvironment
import com.slingshot.planner.shared.ui.SlingshotApp
import org.jetbrains.compose.resources.painterResource

fun main() = application {
    val windowState = rememberWindowState(size = DpSize(1120.dp, 820.dp))

    Window(
        onCloseRequest = ::exitApplication,
        state = windowState,
        title = "Slingshot Organizer",
        icon = painterResource(Res.drawable.icon_slingshot)
    ) {
        val environment = remember { JvmPlatformEnvironment() }
        SlingshotApp(environment = environment)
    }
}
