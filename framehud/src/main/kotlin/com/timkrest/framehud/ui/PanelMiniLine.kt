// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.ui

import com.timkrest.framehud.PerformanceMetrics

internal fun buildMiniLine(metrics: PerformanceMetrics, isEmulator: Boolean = false): List<ColoredText> {
    val window = metrics.window
    val verdict = panelVerdict(phases = metrics.phases, jankPercent = window.jankPercent, isEmulator = isEmulator)
    return listOfNotNull(
        ColoredText(
            text = formatFps(window.fps).padStart(FPS_FIELD_WIDTH),
            color = fpsColor(fps = window.fps, refreshRateHz = metrics.display.refreshRateHz),
        ),
        ColoredText(text = MINI_SEPARATOR + formatJankShort(window.jankPercent), color = jankColor(window.jankPercent)),
        (verdict as? PanelVerdict.Attention)?.let {
            ColoredText(
                text = MINI_SEPARATOR + formatVerdictShort(it.phaseLabel).padStart(VERDICT_FIELD_WIDTH),
                color = verdictColor(it),
            )
        },
    )
}

internal val MINI_WIDEST_READING: String =
    formatFps(WIDEST_FPS_READING) + MINI_SEPARATOR + formatJankShort(ALL_FRAMES_JANKY) +
        MINI_SEPARATOR + formatVerdictShort(LONGEST_PHASE_LABEL)

private const val WIDEST_FPS_READING = 999

private const val ALL_FRAMES_JANKY = 100f

private val FPS_FIELD_WIDTH = formatFps(WIDEST_FPS_READING).length

private val VERDICT_FIELD_WIDTH = formatVerdictShort(LONGEST_PHASE_LABEL).length
