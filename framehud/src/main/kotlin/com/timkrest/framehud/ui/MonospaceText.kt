// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.ui

import android.content.res.Resources
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import androidx.annotation.ColorInt
import kotlin.math.ceil

internal class MonospaceText(textSizePx: Float, val lineHeightPx: Int) {

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.MONOSPACE
        textSize = textSizePx
    }

    private val baselineInLine = (lineHeightPx - paint.descent() - paint.ascent()) / 2f

    fun widthOf(text: String): Float = paint.measureText(text)

    fun draw(canvas: Canvas, text: String, @ColorInt color: Int, x: Float, lineTop: Float) {
        paint.color = color
        canvas.drawText(text, x, lineTop + baselineInLine, paint)
    }
}

internal fun panelText(resources: Resources): MonospaceText {
    val scale = PanelScale(resources)
    return MonospaceText(textSizePx = scale.sp(TEXT_SIZE_SP), lineHeightPx = ceil(scale.sp(LINE_HEIGHT_SP)).toInt())
}
