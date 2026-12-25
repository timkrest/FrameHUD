// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.ui

import androidx.annotation.ColorInt
import com.timkrest.framehud.MetricValue

internal data class PanelLine(
    val text: String,
    @param:ColorInt val color: Int,
    val loadFraction: Float,
    val hasSeparatorAbove: Boolean,
)

internal enum class MetricRowKind {
    PHASE,
    TOTAL,
    OVERRUN,
}

internal data class MetricRowContext(
    val frameBudgetMs: Float,
    val attentionLabel: String?,
) {
    fun loadFractionOf(value: MetricValue): Float = (value.averageMs / frameBudgetMs).coerceIn(0f, 1f)
}

internal fun textRow(text: String, @ColorInt color: Int): PanelLine =
    PanelLine(text = text, color = color, loadFraction = 0f, hasSeparatorAbove = false)

internal fun metricRow(
    label: String,
    value: MetricValue,
    rowContext: MetricRowContext,
    kind: MetricRowKind = MetricRowKind.PHASE,
    dimmed: Boolean = false,
): PanelLine {
    val isAttention = label == rowContext.attentionLabel && !dimmed
    val text = formatMetricLine(label = label, value = value)
    return PanelLine(
        text = if (isAttention) text + ATTENTION_MARKER else text,
        color = if (dimmed) {
            TextDimmed
        } else {
            metricRowColor(
                valueMs = value.averageMs,
                frameBudgetMs = rowContext.frameBudgetMs,
                kind = kind,
                isAttention = isAttention,
            )
        },
        loadFraction = rowContext.loadFractionOf(value),
        hasSeparatorAbove = false,
    )
}

internal fun List<PanelLine>.fittingInto(rowCount: Int): List<PanelLine> {
    if (size <= rowCount) return this
    if (rowCount == 0) return emptyList()
    val visible = take(rowCount - 1)
    return visible + textRow(formatMoreRows(size - visible.size), TextHeader)
}

internal fun List<PanelLine>.separatedFromRowsAbove(): List<PanelLine> =
    mapIndexed { index, line -> if (index == 0) line.copy(hasSeparatorAbove = true) else line }
