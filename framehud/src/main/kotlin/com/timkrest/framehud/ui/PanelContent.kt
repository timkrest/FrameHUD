// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.ui

import com.timkrest.framehud.FrameWindowStats
import com.timkrest.framehud.IntervalReport

internal sealed interface PanelContent {

    val isFrozen: Boolean

    val spoken: String

    data class Mini(
        override val isFrozen: Boolean,
        override val spoken: String,
        val window: FrameWindowStats,
        val summary: List<ColoredText>,
    ) : PanelContent

    data class Readings(
        override val isFrozen: Boolean,
        override val spoken: String,
        val status: List<ColoredText>,
        val fps: ColoredText,
        val charted: FrameWindowStats?,
        val lines: List<PanelLine>,
    ) : PanelContent
}

internal fun panelContent(
    readings: PanelReadings,
    controls: PanelControls,
    choreographerTicksPerSecond: Int,
    activeMark: String?,
    screens: List<IntervalReport>,
    isEmulator: Boolean,
): PanelContent {
    val metrics = readings.metrics
    val window = metrics.window
    val spoken = formatSpoken(window, controls.isFrozen)
    if (controls.detail == PanelDetail.MINI) {
        return PanelContent.Mini(
            isFrozen = controls.isFrozen,
            spoken = spoken,
            window = window,
            summary = buildMiniLine(metrics, isEmulator),
        )
    }
    val status = headerStatus(
        controls = controls,
        activeMark = activeMark,
        choreographerTicksPerSecond = choreographerTicksPerSecond,
        frameBudgetMs = window.frameBudgetMs,
    )
    return PanelContent.Readings(
        isFrozen = controls.isFrozen,
        spoken = spoken,
        status = if (isEmulator) listOf(EMULATOR_BADGE, status) else listOf(status),
        fps = ColoredText(formatFps(window.fps), fpsColor(window.fps, metrics.display.frameRateAskedOfTheAppHz)),
        charted = window.takeIf { controls.view == PanelView.METRICS },
        lines = when {
            controls.view == PanelView.SCREENS -> buildScreenLines(screens)
            controls.detail == PanelDetail.FRAMES -> buildFrameLines(metrics, isEmulator)
            else -> buildPanelLines(readings, isEmulator)
        },
    )
}

private val EMULATOR_BADGE = ColoredText("$LABEL_EMULATOR ", TextCaution)

private fun headerStatus(
    controls: PanelControls,
    activeMark: String?,
    choreographerTicksPerSecond: Int,
    frameBudgetMs: Float,
): ColoredText = when {
    controls.isFrozen -> ColoredText(LABEL_HEADER_FROZEN, TextFrozen)
    controls.view == PanelView.SCREENS -> ColoredText(LABEL_HEADER_SCREENS, TextHeader)
    activeMark != null -> ColoredText(formatMark(activeMark), TextNormal)
    else -> ColoredText(formatTiming(choreographerTicksPerSecond, frameBudgetMs), TextHeader)
}
