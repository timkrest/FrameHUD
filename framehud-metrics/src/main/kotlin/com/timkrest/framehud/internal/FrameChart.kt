// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.internal

import com.timkrest.framehud.FrameHistory
import kotlin.math.max

internal fun frameChart(history: FrameHistory, label: String, framesBeforeTrigger: Int? = null): String {
    var scaleMs = 0f
    for (index in 0 until history.size) {
        scaleMs = max(scaleMs, max(history.totalMsAt(index), history.budgetMsAt(index)))
    }
    if (scaleMs <= 0f) return ""
    scaleMs *= CHART_HEADROOM

    val step = CHART_WIDTH / history.size
    val barWidth = step * CHART_BAR_SHARE
    return buildString {
        appendLine(
            """<svg viewBox="0 0 $CHART_WIDTH $CHART_HEIGHT" preserveAspectRatio="none" role="img" """ +
                """aria-label="${escapeHtml(label)}">""",
        )
        for (index in 0 until history.size) {
            val totalMs = history.totalMsAt(index)
            val budgetMs = history.budgetMsAt(index)
            val cssClass = if (totalMs > budgetMs) "janky" else "ok"
            val barHeight = CHART_HEIGHT * (totalMs / scaleMs)
            val left = formatFloat(step * index)
            val right = formatFloat(step * index + barWidth)
            val barTop = formatFloat(CHART_HEIGHT - barHeight)
            val budgetY = formatFloat(CHART_HEIGHT * (1f - budgetMs / scaleMs))
            appendLine(
                """<rect class="$cssClass" x="$left" y="$barTop" """ +
                    """width="${formatFloat(barWidth)}" height="${formatFloat(barHeight)}"/>""",
            )
            appendLine("""<line class="budget" x1="$left" x2="$right" y1="$budgetY" y2="$budgetY"/>""")
        }
        if (framesBeforeTrigger != null) {
            val x = formatFloat(step * framesBeforeTrigger)
            appendLine("""<line class="trigger" x1="$x" x2="$x" y1="0" y2="${formatFloat(CHART_HEIGHT)}"/>""")
        }
        appendLine("</svg>")
    }
}

private const val CHART_WIDTH = 600f
private const val CHART_HEIGHT = 120f
private const val CHART_BAR_SHARE = 0.8f
private const val CHART_HEADROOM = 1.05f
