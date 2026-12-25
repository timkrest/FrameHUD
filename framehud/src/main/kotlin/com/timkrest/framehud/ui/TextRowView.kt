// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.ui

import android.content.Context
import android.graphics.Canvas
import android.view.View
import kotlin.math.ceil
import kotlin.math.max

internal class TextRowView(context: Context) : View(context) {

    private val text = panelText(resources)

    private var runs = emptyList<ColoredText>()

    private var runsWidth = 0f

    private var reservedWidth = 0f

    fun reserveWidthOf(widest: String) {
        reservedWidth = text.widthOf(widest)
    }

    fun show(shown: List<ColoredText>) {
        val previousWidthPx = contentWidthPx()
        runs = shown
        runsWidth = shown.fold(0f) { sum, run -> sum + text.widthOf(run.text) }
        if (contentWidthPx() != previousWidthPx) requestLayout()
        invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) = setMeasuredDimension(
        resolveSize(contentWidthPx(), widthMeasureSpec),
        resolveSize(text.lineHeightPx, heightMeasureSpec),
    )

    private fun contentWidthPx(): Int = ceil(max(runsWidth, reservedWidth)).toInt()

    override fun onDraw(canvas: Canvas) {
        var x = 0f
        for (run in runs) {
            text.draw(canvas, run.text, run.color, x = x, lineTop = 0f)
            x += text.widthOf(run.text)
        }
    }
}
