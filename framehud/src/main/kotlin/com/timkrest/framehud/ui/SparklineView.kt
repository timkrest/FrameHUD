// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.drawable.GradientDrawable
import android.view.View
import com.timkrest.framehud.FrameHistory
import com.timkrest.framehud.FrameWindowStats
import kotlin.math.max

internal class SparklineView(context: Context) : View(context) {

    private val scale = PanelScale(resources)

    private val minSlotWidth = scale.dp(SPARKLINE_MIN_SLOT_WIDTH_DP)

    private val barGap = scale.dp(SPARKLINE_BAR_GAP_DP)

    private val barPaint = Paint()

    private val budgetPaint = Paint().apply {
        color = SparklineBudgetLine
        strokeWidth = scale.dp(SPARKLINE_BUDGET_STROKE_DP)
    }

    private var frameBudgetMs = 0f

    private var history = FrameHistory.EMPTY

    init {
        background = GradientDrawable().apply {
            setColor(SparklineBackground)
            cornerRadius = scale.dp(SPARKLINE_CORNER_RADIUS_DP)
        }
        clipToOutline = true
    }

    fun show(window: FrameWindowStats) {
        history = window.history
        frameBudgetMs = window.frameBudgetMs
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val slotCount = (width / minSlotWidth).toInt()
        val bars = worstFramePerSlot(history = history, slotCount = slotCount)
        if (bars.size == 0) return

        val fullHeightMs = budgetDoublingCovering(bars = bars, frameBudgetMs = frameBudgetMs)
        val slotWidth = width.toFloat() / slotCount
        val barWidth = max(slotWidth - barGap, slotWidth * SPARKLINE_MIN_BAR_FRACTION)
        val firstSlotX = width - bars.size * slotWidth
        for (bar in 0 until bars.size) {
            val totalMs = bars.totalMsAt(bar)
            if (totalMs <= 0f) continue
            val barHeight = (totalMs / fullHeightMs).coerceIn(0f, 1f) * height
            val left = firstSlotX + bar * slotWidth
            barPaint.color = sparklineBarColor(totalMs = totalMs, budgetMs = bars.budgetMsAt(bar))
            canvas.drawRect(left, height - barHeight, left + barWidth, height.toFloat(), barPaint)
        }

        val budgetY = height - (frameBudgetMs / fullHeightMs) * height
        canvas.drawLine(0f, budgetY, width.toFloat(), budgetY, budgetPaint)
    }
}
