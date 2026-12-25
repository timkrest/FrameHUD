// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.ui

import androidx.annotation.ColorInt
import com.timkrest.framehud.JankSeverity
import com.timkrest.framehud.ThermalLevel

@ColorInt
internal fun fpsColor(fps: Int, askedOfTheAppHz: Float): Int = when {
    fps == 0 -> TextHeader
    fps >= askedOfTheAppHz * FPS_GOOD_THRESHOLD -> TextGood
    fps >= askedOfTheAppHz * FPS_WARN_THRESHOLD -> TextNormal
    else -> TextWarning
}

@ColorInt
internal fun jankColor(jankPercent: Float): Int = when (JankSeverity.of(jankPercent)) {
    JankSeverity.SEVERE -> TextWarning
    JankSeverity.WARNING -> TextNormal
    JankSeverity.NONE -> TextHeader
}

@ColorInt
internal fun verdictColor(verdict: PanelVerdict): Int = when (verdict) {
    PanelVerdict.Ok -> TextGood
    is PanelVerdict.Attention -> if (verdict.isSevere) TextWarning else TextCaution
}

@ColorInt
internal fun metricRowColor(
    valueMs: Float,
    frameBudgetMs: Float,
    kind: MetricRowKind,
    isAttention: Boolean,
): Int = when {
    valueMs > frameBudgetMs -> TextWarning
    kind == MetricRowKind.OVERRUN -> if (valueMs > 0f) TextCaution else TextGood
    isAttention -> TextCaution
    kind == MetricRowKind.TOTAL -> TextGood
    else -> TextNormal
}

@ColorInt
internal fun sparklineBarColor(totalMs: Float, budgetMs: Float): Int = when {
    totalMs <= budgetMs -> TextGood
    totalMs > budgetMs * SPARKLINE_SEVERE_OVERRUN_RATIO -> TextWarning
    else -> TextCaution
}

@ColorInt
internal fun thermalColor(level: ThermalLevel): Int = when {
    level >= ThermalLevel.SEVERE -> TextWarning
    level.isThrottling -> TextCaution
    else -> TextHeader
}
