/*
 * Slingshot Organizer
 * Copyright (C) 2021-2026 Slingshot Collective
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.slingshot.planner.shared.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import com.slingshot.planner.shared.data.ColourPalette
import com.slingshot.planner.shared.data.toComposeColor
import com.slingshot.planner.shared.model.SlingshotSettings

@Immutable
data class SlingshotExtendedColors(
    val mainColor: Color,
    val mainColorArgb: Int,
    val onMainColor: Color,
    val backgroundColor: Color,
    val backgroundColorArgb: Int,
    val onBackgroundColor: Color,
    val historicalColor: Color,
    val todayHighlightColor: Color,
    val drawerBackground: Color,
    val isDarkBackground: Boolean
)

val LocalSlingshotColors = staticCompositionLocalOf {
    SlingshotExtendedColors(
        mainColor = Color(0xFF6D0101),
        mainColorArgb = SlingshotSettings.DEFAULT_MAIN_COLOUR,
        onMainColor = Color.White,
        backgroundColor = Color(0xFFEFEFEF),
        backgroundColorArgb = SlingshotSettings.DEFAULT_BACKGROUND_COLOUR,
        onBackgroundColor = Color(0xFF1A1A1A),
        historicalColor = Color(0xFF888888),
        todayHighlightColor = Color(
            ColourPalette.getTodayHighlightArgb(
                SlingshotSettings.DEFAULT_MAIN_COLOUR,
                SlingshotSettings.DEFAULT_BACKGROUND_COLOUR
            )
        ),
        drawerBackground = Color(0xFFCCCCCC),
        isDarkBackground = false
    )
}

@Composable
fun SlingshotTheme(
    settings: SlingshotSettings,
    content: @Composable () -> Unit
) {
    val mainColor = settings.mainColour.toComposeColor()
    val bgColor = settings.backgroundColour.toComposeColor()
    val histColor = settings.historicalColour.toComposeColor()
    val isDarkBg = ColourPalette.isDarkColor(settings.backgroundColour)
    val isDarkMain = ColourPalette.isDarkColor(settings.mainColour)

    val onBg = if (isDarkBg) Color(0xFFF5F5F5) else Color(0xFF1A1A1A)
    val onMain = if (isDarkMain) Color.White else Color.Black
    val highlightArgb = ColourPalette.getTodayHighlightArgb(settings.mainColour, settings.backgroundColour)

    val extended = SlingshotExtendedColors(
        mainColor = mainColor,
        mainColorArgb = settings.mainColour,
        onMainColor = onMain,
        backgroundColor = bgColor,
        backgroundColorArgb = settings.backgroundColour,
        onBackgroundColor = onBg,
        historicalColor = histColor,
        todayHighlightColor = highlightArgb.toComposeColor(),
        drawerBackground = Color(0xFFCCCCCC),
        isDarkBackground = isDarkBg
    )

    val materialScheme = if (isDarkBg) {
        darkColorScheme(
            primary = mainColor,
            onPrimary = onMain,
            background = bgColor,
            onBackground = onBg,
            surface = bgColor,
            onSurface = onBg
        )
    } else {
        lightColorScheme(
            primary = mainColor,
            onPrimary = onMain,
            background = bgColor,
            onBackground = onBg,
            surface = bgColor,
            onSurface = onBg
        )
    }

    CompositionLocalProvider(LocalSlingshotColors provides extended) {
        MaterialTheme(
            colorScheme = materialScheme,
            content = content
        )
    }
}
