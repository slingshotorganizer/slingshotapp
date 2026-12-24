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
     * Maps any external ARGB color (e.g. from iOS EventKit `CGColor` or CalDAV `calendar-color`)
     * to the nearest Slingshot/Google event swatch ID (`"0"`..`"11"`).
     */
    fun nearestEventColorId(colorArgb: Int): String {
        val exact = CalendarEventColors.indexOfFirst { (it and 0x00FFFFFF) == (colorArgb and 0x00FFFFFF) }
        if (exact >= 0) return exact.toString()

        val r = (colorArgb shr 16) and 0xFF
        val g = (colorArgb shr 8) and 0xFF
        val b = colorArgb and 0xFF

        var bestIdx = 0
        var bestDist = Int.MAX_VALUE
        CalendarEventColors.forEachIndexed { idx, candidate ->
            val cr = (candidate shr 16) and 0xFF
            val cg = (candidate shr 8) and 0xFF
            val cb = candidate and 0xFF
            val dr = r - cr
            val dg = g - cg
            val db = b - cb
            val dist = dr * dr + dg * dg + db * db
            if (dist < bestDist) {
                bestDist = dist
                bestIdx = idx
            }
        }
        return bestIdx.toString()
    }

    /**
     * Parses `#RRGGBB`, `#RRGGBBAA` (Apple/CalDAV hex format), or basic CSS3 color names into ARGB,
     * returning `null` if unrecognized.
     */
    fun parseHexOrCssColor(raw: String?): Int? {
        val cleaned = raw?.trim()?.lowercase() ?: return null
        if (cleaned.isEmpty()) return null
        if (cleaned.startsWith("#")) {
            val hex = cleaned.removePrefix("#")
            return when (hex.length) {
                6 -> hex.toLongOrNull(16)?.let { (0xFF000000L or it).toInt() }
                8 -> {
                    // CalDAV `ic:calendar-color` uses #RRGGBBAA
                    val rgb = hex.substring(0, 6).toLongOrNull(16) ?: return null
                    (0xFF000000L or rgb).toInt()
                }
                3 -> {
                    val r = hex[0].digitToIntOrNull(16) ?: return null
                    val g = hex[1].digitToIntOrNull(16) ?: return null
                    val b = hex[2].digitToIntOrNull(16) ?: return null
                    (0xFF shl 24) or ((r * 17) shl 16) or ((g * 17) shl 8) or (b * 17)
                }
                else -> null
            }
        }
        return cssNamedColors[cleaned]
    }

    private val cssNamedColors: Map<String, Int> = mapOf(
        "crimson" to 0xFFDC143C.toInt(),
        "red" to 0xFFDC2127.toInt(),
        "darkred" to 0xFF6D0101.toInt(),
        "maroon" to 0xFF6D0101.toInt(),
        "tomato" to 0xFFFF887C.toInt(),
        "salmon" to 0xFFFF887C.toInt(),
        "coral" to 0xFFFF887C.toInt(),
        "orange" to 0xFFFFB878.toInt(),
        "darkorange" to 0xFFFF8800.toInt(),
        "gold" to 0xFFFBD75B.toInt(),
        "yellow" to 0xFFFBD75B.toInt(),
        "green" to 0xFF51B749.toInt(),
        "forestgreen" to 0xFF51B749.toInt(),
        "lightgreen" to 0xFF7AE7BF.toInt(),
        "aquamarine" to 0xFF7AE7BF.toInt(),
        "teal" to 0xFF46D6DB.toInt(),
        "cyan" to 0xFF46D6DB.toInt(),
        "turquoise" to 0xFF46D6DB.toInt(),
        "blue" to 0xFF5484ED.toInt(),
        "royalblue" to 0xFF5484ED.toInt(),
        "cornflowerblue" to 0xFFA4BDFC.toInt(),
        "lightblue" to 0xFFA4BDFC.toInt(),
        "purple" to 0xFFDBADFF.toInt(),
        "violet" to 0xFFDBADFF.toInt(),
        "lavender" to 0xFFDBADFF.toInt(),
        "gray" to 0xFFE1E1E1.toInt(),
        "grey" to 0xFFE1E1E1.toInt()
    )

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
