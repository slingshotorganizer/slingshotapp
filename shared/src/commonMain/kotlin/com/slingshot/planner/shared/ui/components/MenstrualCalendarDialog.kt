/*
 * Slingshot Organizer
 * Copyright (C) 2021-2026 Slingshot Collective
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.slingshot.planner.shared.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.slingshot.planner.shared.data.ColourPalette
import com.slingshot.planner.shared.data.MenstrualTrackerEngine
import com.slingshot.planner.shared.generated.resources.Res
import com.slingshot.planner.shared.generated.resources.menstrual_fertile
import com.slingshot.planner.shared.generated.resources.menstrual_flow
import com.slingshot.planner.shared.generated.resources.menstrual_ovulation
import com.slingshot.planner.shared.generated.resources.menstrual_predicted_flow
import com.slingshot.planner.shared.generated.resources.settings_category_menstrual
import com.slingshot.planner.shared.generated.resources.tooltip_close_esc
import com.slingshot.planner.shared.model.MenstrualRecord
import com.slingshot.planner.shared.model.MenstrualStats
import com.slingshot.planner.shared.model.MenstrualStatus
import com.slingshot.planner.shared.model.SimpleDate
import com.slingshot.planner.shared.ui.theme.LocalSlingshotColors
import org.jetbrains.compose.resources.stringResource
import kotlin.math.roundToInt

/**
 * Full-screen / wide-adaptive Menstrual Cycle Calendar dialog (`MenstrualCalendarDialog.java`
 * + `menstrual_dialog.xml` + `menstrual_calendar_item.xml`).
 *
 * Displays the 14-row x 29-column (month column + 28 days) matrix starting 9 months before
 * `pivotDate`, allowing single-tap flow toggling with live recalculation of average period
 * length, average cycle length, predicted flow, fertile window, and ovulation.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MenstrualCalendarDialog(
    pivotDate: SimpleDate,
    records: List<MenstrualRecord>,
    stats: MenstrualStats?,
    showOvulation: Boolean,
    showFertility: Boolean,
    onToggleFlowDate: (SimpleDate) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = LocalSlingshotColors.current
    val verticalScroll = rememberScrollState()
    val horizontalScroll = rememberScrollState()

    val matrix = remember(pivotDate, records, stats, showOvulation, showFertility) {
        MenstrualTrackerEngine.buildMenstrualCalendarMatrix(
            pivotDate = pivotDate,
            records = records,
            stats = stats,
            showOvulation = showOvulation,
            showFertility = showFertility
        )
    }

    val flowLabel = stringResource(Res.string.menstrual_flow)
    val predictedFlowLabel = stringResource(Res.string.menstrual_predicted_flow)
    val fertileLabel = stringResource(Res.string.menstrual_fertile)
    val ovulationLabel = stringResource(Res.string.menstrual_ovulation)
    val closeTooltip = stringResource(Res.string.tooltip_close_esc)

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false
        )
    ) {
        Surface(
            color = Color(0xFFEEEEEE),
            contentColor = Color(0xFF1A1A1A),
            modifier = Modifier
                .fillMaxSize()
                .onPreviewKeyEvent { ev ->
                    if (ev.type == KeyEventType.KeyDown && ev.key == Key.Escape) {
                        onDismiss()
                        true
                    } else {
                        false
                    }
                }
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .safeDrawingPadding()
            ) {
                // Dark Top Toolbar
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color.Black)
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = stringResource(Res.string.settings_category_menstrual),
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp,
                        modifier = Modifier.weight(1f)
                    )
                    SlingshotTooltipBox(tooltip = closeTooltip) {
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier.handCursor()
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = closeTooltip,
                                tint = Color.White
                            )
                        }
                    }
                }

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(verticalScroll)
                        .padding(8.dp)
                ) {
                    // 14 rows x 29 columns matrix; fits phones densely and scrolls smoothly if zoomed
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(horizontalScroll)
                            .border(1.dp, Color.DarkGray)
                    ) {
                        Column {
                            val colsPerRow = 29
                            val numRows = 14
                            for (row in 0 until numRows) {
                                Row {
                                    for (col in 0 until colsPerRow) {
                                        val cell = matrix[row * colsPerRow + col]
                                        val cellWidth = if (col == 0) 34.dp else 24.dp
                                        val cellBg = when (cell.status) {
                                            MenstrualStatus.FLOW -> ColourPalette.FlowColor
                                            MenstrualStatus.PREDICTED_FLOW -> ColourPalette.PredictedFlowColor
                                            MenstrualStatus.FERTILE -> ColourPalette.FertileColor
                                            MenstrualStatus.OVULATION -> ColourPalette.OvulationColor
                                            MenstrualStatus.NONE -> Color.Transparent
                                        }
                                        val isHeader = cell.isDayHeader || cell.isMonthHeader
                                        val textColor = when {
                                            isHeader -> Color.Black
                                            cell.status == MenstrualStatus.FLOW -> Color.White
                                            else -> colors.mainColor
                                        }
                                        val d = cell.date
                                        val cellTooltip = if (!isHeader && d != null) {
                                            val statusText = when (cell.status) {
                                                MenstrualStatus.FLOW -> " — $flowLabel"
                                                MenstrualStatus.PREDICTED_FLOW -> " — $predictedFlowLabel"
                                                MenstrualStatus.FERTILE -> " — $fertileLabel"
                                                MenstrualStatus.OVULATION -> " — $ovulationLabel"
                                                MenstrualStatus.NONE -> ""
                                            }
                                            "${d.formatShort()}$statusText (Click to toggle flow)"
                                        } else {
                                            ""
                                        }

                                        SlingshotTooltipBox(tooltip = cellTooltip) {
                                            Box(
                                                contentAlignment = Alignment.Center,
                                                modifier = Modifier
                                                    .width(cellWidth)
                                                    .height(24.dp)
                                                    .background(cellBg)
                                                    .border(0.5.dp, Color(0xFF666666))
                                                    .let { base ->
                                                        if (!isHeader && d != null) {
                                                            base.handCursor().clickable { onToggleFlowDate(d) }
                                                        } else {
                                                            base
                                                        }
                                                    }
                                            ) {
                                                Text(
                                                    text = cell.text,
                                                    fontSize = 9.sp,
                                                    fontFamily = if (isHeader) FontFamily.Monospace else FontFamily.SansSerif,
                                                    fontWeight = if (isHeader) FontWeight.Bold else FontWeight.Normal,
                                                    color = textColor,
                                                    textAlign = TextAlign.Center,
                                                    maxLines = 1
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(12.dp))

                    val avgPeriodStr = stats?.let { formatOneDecimal(it.averagePeriodLength) } ?: "N/A"
                    val avgCycleStr = stats?.let { formatOneDecimal(it.averageCycleLength) } ?: "N/A"

                    Text(
                        text = "Average period length: $avgPeriodStr",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                    )
                    Text(
                        text = "Average cycle length: $avgCycleStr",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                    )

                    Spacer(Modifier.height(12.dp))

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(20.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxWidth().padding(4.dp)
                    ) {
                        LegendSwatch(ColourPalette.FlowColor, stringResource(Res.string.menstrual_flow))
                        LegendSwatch(ColourPalette.PredictedFlowColor, stringResource(Res.string.menstrual_predicted_flow))
                        LegendSwatch(ColourPalette.FertileColor, stringResource(Res.string.menstrual_fertile))
                        LegendSwatch(ColourPalette.OvulationColor, stringResource(Res.string.menstrual_ovulation))
                    }
                }
            }
        }
    }
}

@Composable
private fun LegendSwatch(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(20.dp)
                .background(color)
                .border(1.dp, Color.DarkGray)
        )
        Spacer(Modifier.width(8.dp))
        Text(text = label, fontSize = 13.sp, color = Color(0xFF1A1A1A))
    }
}

private fun formatOneDecimal(value: Float): String {
    val tenths = (value * 10f).roundToInt()
    val whole = tenths / 10
    val frac = kotlin.math.abs(tenths % 10)
    return "$whole.$frac"
}
