/*
 * Slingshot Organizer
 * Copyright (C) 2021-2026 Slingshot Collective
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.slingshot.planner.shared.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.isShiftPressed
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource

/**
 * Applies `PointerIcon.Hand` on active clickable icon controls, tabs, switches, and links,
 * falling back to `PointerIcon.Default` when disabled (per Android Adaptive custom_cursors guide).
 */
fun Modifier.handCursor(enabled: Boolean = true): Modifier =
    this.pointerHoverIcon(if (enabled) PointerIcon.Hand else PointerIcon.Default)

/**
 * Invokes [onClick] on a secondary mouse click (right-click) across Desktop, Android, and iOS.
 */
fun Modifier.onSecondaryClick(
    enabled: Boolean = true,
    onClick: () -> Unit
): Modifier = if (!enabled) {
    this
} else {
    this.pointerInput(onClick) {
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent()
                if (event.type == PointerEventType.Press && event.buttons.isSecondaryPressed) {
                    event.changes.forEach { it.consume() }
                    onClick()
                }
            }
        }
    }
}

/**
 * Steps previous (`-1`) or next (`+1`) calendar period on `Shift + Mouse Wheel` or deliberate
 * horizontal scroll-wheel / desktop trackpad scroll gestures, debounced to one step per gesture.
 */
fun Modifier.onShiftOrHorizontalWheelStep(
    onStep: (Int) -> Unit
): Modifier = this.pointerInput(onStep) {
    var lastStepMark: TimeMark? = null
    awaitPointerEventScope {
        while (true) {
            val event = awaitPointerEvent()
            if (event.type == PointerEventType.Scroll) {
                val sumX = event.changes.fold(0f) { acc, c -> acc + c.scrollDelta.x }
                val sumY = event.changes.fold(0f) { acc, c -> acc + c.scrollDelta.y }
                val shiftPressed = event.keyboardModifiers.isShiftPressed

                val effectiveDelta = when {
                    shiftPressed -> if (abs(sumX) > abs(sumY)) sumX else sumY
                    abs(sumX) >= 0.8f && abs(sumX) > abs(sumY) * 1.8f -> sumX
                    else -> 0f
                }

                if (abs(effectiveDelta) > 0.05f) {
                    val elapsed = lastStepMark?.elapsedNow()
                    if (elapsed == null || elapsed >= 300.milliseconds) {
                        lastStepMark = TimeSource.Monotonic.markNow()
                        event.changes.forEach { it.consume() }
                        onStep(if (effectiveDelta > 0f) 1 else -1)
                    }
                }
            }
        }
    }
}

/**
 * Shared Material 3 Tooltip wrapper for icon-only controls and shortcut hints
 * (per Android Adaptive tooltips guide). Each instance owns its own `TooltipState`.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SlingshotTooltipBox(
    tooltip: String,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    // Wrap in an outer Box(modifier) so parent-data modifiers (e.g. RowScope.weight,
    // BoxScope.align) apply directly to the parent layout rather than getting swallowed
    // inside Material 3 BasicTooltipBox's unweighted outer Box.
    Box(modifier = modifier) {
        if (tooltip.isBlank()) {
            content()
        } else {
            TooltipBox(
                positionProvider = TooltipDefaults.rememberTooltipPositionProvider(
                    positioning = TooltipAnchorPosition.Above
                ),
                tooltip = {
                    PlainTooltip {
                        Text(tooltip)
                    }
                },
                state = rememberTooltipState(),
                focusable = false,
                content = content
            )
        }
    }
}

/**
 * Renders any monochrome Slingshot XML vector drawable from `composeResources/drawable/`
 * dynamically tinted to `tint` on Android, iOS, and Desktop.
 */
@Composable
fun TintedVectorImage(
    resource: DrawableResource,
    tint: Color,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    alpha: Float = 1f,
    alignment: Alignment = Alignment.Center,
    contentScale: ContentScale = ContentScale.Fit
) {
    Image(
        painter = painterResource(resource),
        contentDescription = contentDescription,
        modifier = modifier,
        alpha = alpha,
        alignment = alignment,
        contentScale = contentScale,
        colorFilter = ColorFilter.tint(tint)
    )
}

/**
 * Renders a hand-drawn horizontal divider vector across the full width of its container without
 * overstretching vertically. Preserves the vector's natural aspect ratio within [minHeight]..[maxHeight]
 * and seamlessly repeats (tiles) the vector horizontally whenever the container is wider than one tile.
 */
@Composable
fun RepeatingHorizontalVectorDivider(
    resource: DrawableResource,
    tint: Color,
    modifier: Modifier = Modifier,
    alpha: Float = 1f,
    minHeight: Dp = 10.dp,
    maxHeight: Dp = 24.dp,
    referenceTileWidth: Dp = 360.dp
) {
    val painter = painterResource(resource)
    val intrinsic = painter.intrinsicSize
    val aspectRatio = if (
        intrinsic.isSpecified &&
        intrinsic.width.isFinite() &&
        intrinsic.height.isFinite() &&
        intrinsic.width > 0f &&
        intrinsic.height > 0f
    ) {
        intrinsic.width / intrinsic.height
    } else {
        15f
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .clipToBounds()
    ) {
        val availableWidth = if (maxWidth.value.isFinite() && maxWidth > 0.dp) maxWidth else referenceTileWidth
        val baseWidth = minOf(availableWidth, referenceTileWidth)
        val rawHeight = (baseWidth.value / aspectRatio).dp
        val tileHeight = rawHeight.coerceIn(minHeight, maxHeight)
        val tileWidth = (tileHeight.value * aspectRatio).dp.coerceAtLeast(16.dp)
        val colorFilter = remember(tint) { ColorFilter.tint(tint) }

        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(tileHeight)
        ) {
            val tileW = tileWidth.toPx().coerceAtLeast(1f)
            val tileH = size.height
            clipRect(left = 0f, top = 0f, right = size.width, bottom = tileH) {
                var x = 0f
                while (x < size.width) {
                    translate(left = x, top = 0f) {
                        with(painter) {
                            draw(
                                size = Size(tileW, tileH),
                                alpha = alpha,
                                colorFilter = colorFilter
                            )
                        }
                    }
                    x += tileW
                }
            }
        }
    }
}
