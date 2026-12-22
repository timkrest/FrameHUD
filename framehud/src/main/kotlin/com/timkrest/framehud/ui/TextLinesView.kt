// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint

internal class TextLinesView(context: Context) : DrawnTextView(context) {

    private val text = panelText(resources)

    private val dividerPx = PanelScale(resources).dp(DIVIDER_THICKNESS_DP)

    private val fill = Paint()

    private var lines = emptyList<PanelLine>()

    override val spokenText: String get() = lines.joinToString(separator = "\n") { it.text }

    fun show(shown: List<PanelLine>) {
        val previousCount = lines.size
        lines = shown
        if (lines.size != previousCount) requestLayout()
        invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) = setMeasuredDimension(
        getDefaultSize(suggestedMinimumWidth, widthMeasureSpec),
        resolveSize(lines.size * text.lineHeightPx, heightMeasureSpec),
    )

    override fun onDraw(canvas: Canvas) {
        for (index in lines.indices) {
            val line = lines[index]
            val top = (index * text.lineHeightPx).toFloat()
            if (line.loadFraction > 0f) {
                fill.color = line.color
                fill.alpha = LOAD_BAR_ALPHA
                canvas.drawRect(0f, top, width * line.loadFraction, top + text.lineHeightPx, fill)
            }
            if (line.hasSeparatorAbove) {
                fill.color = DividerColor
                canvas.drawRect(0f, top, width.toFloat(), top + dividerPx, fill)
            }
            text.draw(canvas, line.text, line.color, x = 0f, lineTop = top)
        }
    }
}
