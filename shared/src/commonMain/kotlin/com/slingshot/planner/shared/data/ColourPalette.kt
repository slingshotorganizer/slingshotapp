/*
 * Slingshot Organizer
 * Copyright (C) 2021-2026 Slingshot Collective
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.slingshot.planner.shared.data

import androidx.compose.ui.graphics.Color
import com.slingshot.planner.shared.model.SlingshotSettings
import kotlin.math.max
import kotlin.math.min

/**
 * Ports ColourUtil.java, EventColourMap.java, and values/colors.xml + values/values.xml
 * to pure multiplatform Compose Color utilities with 100% visual parity.
 */
object ColourPalette {
    const val GREYED_OUT_ALPHA = 0.35f

    const val DEEP_RED_ARGB: Int = 0xFF6D0101.toInt()
    const val LIGHT_GREY_ARGB: Int = 0xFFEFEFEF.toInt()
    const val DARK_GREY_ARGB: Int = 0xFF888888.toInt()
    const val RIPPLE_ARGB: Int = 0xFFC9C9C9.toInt()

    val FlowColor = Color(0xFFC40808)
    val PredictedFlowColor = Color(0xFFED9797)
    val FertileColor = Color(0xFF19C408)
    val OvulationColor = Color(0xFF08C4BD)

    /** Swatches for Main Colour and Historical Dates colour pickers (default_color_choice_values). */
    val ForegroundColorChoices: List<Int> = listOf(
        0xFF6D0101.toInt(),
        0xFF000000.toInt(),
        0xFF33B5E5.toInt(),
        0xFFAA66CC.toInt(),
        0xFF99CC00.toInt(),
        0xFFFFBB33.toInt(),
        0xFFFF4444.toInt(),
        0xFF0099CC.toInt(),
        0xFF9933CC.toInt(),
        0xFF669900.toInt(),
        0xFFFF8800.toInt(),
        0xFFCC0000.toInt(),
        0xFFFFFFFF.toInt(),
        0xFFCCCCCC.toInt(),
        0xFF888888.toInt()
    )

    /** Swatches for Background Colour picker (background_color_choice_values). */
    val BackgroundColorChoices: List<Int> = listOf(
        0xFFFFFFFF.toInt(),
        0xFFEFEFEF.toInt(),
        0xFFEEEEEE.toInt(),
        0xFFCCCCCC.toInt(),
        0xFF888888.toInt(),
        0xFF000000.toInt(),
        0xFF6D0101.toInt(),
        0xFF33B5E5.toInt(),
        0xFFAA66CC.toInt(),
        0xFF99CC00.toInt(),
        0xFFFFBB33.toInt(),
        0xFFFF4444.toInt(),
        0xFF0099CC.toInt(),
        0xFF9933CC.toInt(),
        0xFF669900.toInt(),
        0xFFFF8800.toInt(),
        0xFFCC0000.toInt()
    )

    /** Google Calendar event colour map (EventColourMap.java & calendar_event_colours). */
    val CalendarEventColors: List<Int> = listOf(
        0xFF6D0101.toInt(), // 0
        0xFFA4BDFC.toInt(), // 1
        0xFF7AE7BF.toInt(), // 2
        0xFFDBADFF.toInt(), // 3
        0xFFFF887C.toInt(), // 4
        0xFFFBD75B.toInt(), // 5
        0xFFFFB878.toInt(), // 6
        0xFF46D6DB.toInt(), // 7
        0xFFE1E1E1.toInt(), // 8
        0xFF5484ED.toInt(), // 9
        0xFF51B749.toInt(), // 10
        0xFFDC2127.toInt()  // 11
    )

    fun eventColorForId(colorId: String?, defaultColorArgb: Int = SlingshotSettings.DEFAULT_MAIN_COLOUR): Int {
        if (colorId.isNullOrBlank()) return defaultColorArgb
        val idx = colorId.toIntOrNull() ?: return defaultColorArgb
        return if (idx in CalendarEventColors.indices) CalendarEventColors[idx] else CalendarEventColors[0]
    }

    fun eventColorForIdStrict(colorId: String?): Int {
        if (colorId.isNullOrBlank()) return CalendarEventColors[0]
        val idx = colorId.toIntOrNull() ?: return CalendarEventColors[0]
        return if (idx in CalendarEventColors.indices) CalendarEventColors[idx] else CalendarEventColors[0]
    }

    fun colorIdForEventColor(colorArgb: Int): String {
        val rgb = colorArgb and 0x00FFFFFF
        val idx = CalendarEventColors.indexOfFirst { (it and 0x00FFFFFF) == rgb }
        return if (idx >= 0) idx.toString() else "0"
    }

    /**
     * Exact multiplatform port of ColourUtil.getHighlight(foreground, background) using HSV:
     * Highlights "today" subtly relative to the user's Main Colour and Background Colour.
     */
    fun getTodayHighlightArgb(foregroundArgb: Int, backgroundArgb: Int): Int {
        val foreHsv = rgbToHsv(foregroundArgb)
        val backHsv = rgbToHsv(backgroundArgb)

        if (foreHsv[2] < backHsv[2]) {
            foreHsv[2] = 1.0f - 0.1f * (1.0f - foreHsv[2])
            foreHsv[1] = 0.2f
        } else {
            foreHsv[2] = 1.0f - 0.1f * (1.0f - backHsv[2])
            foreHsv[1] = 0.95f * backHsv[1]
        }
        return hsvToArgb(foreHsv[0], foreHsv[1], foreHsv[2])
    }

    fun isDarkColor(argb: Int): Boolean {
        val r = ((argb shr 16) and 0xFF) / 255f
        val g = ((argb shr 8) and 0xFF) / 255f
        val b = (argb and 0xFF) / 255f
        val luminance = 0.299f * r + 0.587f * g + 0.114f * b
        return luminance < 0.5f
    }

    private fun rgbToHsv(argb: Int): FloatArray {
        val r = ((argb shr 16) and 0xFF) / 255f
        val g = ((argb shr 8) and 0xFF) / 255f
        val b = (argb and 0xFF) / 255f

        val cMax = max(r, max(g, b))
        val cMin = min(r, min(g, b))
        val delta = cMax - cMin

        var h = when {
            delta == 0f -> 0f
            cMax == r -> 60f * (((g - b) / delta) % 6f)
            cMax == g -> 60f * (((b - r) / delta) + 2f)
            else -> 60f * (((r - g) / delta) + 4f)
        }
        if (h < 0f) h += 360f
        val s = if (cMax == 0f) 0f else delta / cMax
        val v = cMax
        return floatArrayOf(h, s, v)
    }

    private fun hsvToArgb(h: Float, s: Float, v: Float): Int {
        val c = v * s
        val hPrime = (h / 60f) % 6f
        val x = c * (1f - kotlin.math.abs((hPrime % 2f) - 1f))
        val m = v - c

        val (r1, g1, b1) = when {
            hPrime < 1f -> Triple(c, x, 0f)
            hPrime < 2f -> Triple(x, c, 0f)
            hPrime < 3f -> Triple(0f, c, x)
            hPrime < 4f -> Triple(0f, x, c)
            hPrime < 5f -> Triple(x, 0f, c)
            else -> Triple(c, 0f, x)
        }

        val r = ((r1 + m) * 255f).toInt().coerceIn(0, 255)
        val g = ((g1 + m) * 255f).toInt().coerceIn(0, 255)
        val b = ((b1 + m) * 255f).toInt().coerceIn(0, 255)
        return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    }
}

fun Int.toComposeColor(): Color = Color(this)
