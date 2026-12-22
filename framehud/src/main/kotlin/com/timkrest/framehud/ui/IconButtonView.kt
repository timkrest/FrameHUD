// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.widget.Button

internal class IconButtonView(context: Context) : DrawnTextView(context) {

    private val scale = PanelScale(resources)

    private val sidePx = scale.dpPx(ICON_BUTTON_SIZE_DP)

    private val text = MonospaceText(textSizePx = scale.sp(ICON_SIZE_SP), lineHeightPx = sidePx)

    private var icon = ""

    override val spokenText: String get() = icon

    init {
        val pressed = GradientDrawable().apply {
            setColor(ButtonBackgroundPressed)
            cornerRadius = scale.dp(BUTTON_CORNER_RADIUS_DP)
        }
        background = StateListDrawable().apply { addState(intArrayOf(android.R.attr.state_pressed), pressed) }
    }

    fun show(icon: String, onClick: () -> Unit) {
        this.icon = icon
        setOnClickListener { onClick() }
        invalidate()
    }

    override fun getAccessibilityClassName(): CharSequence = Button::class.java.name

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) = setMeasuredDimension(sidePx, sidePx)

    override fun onDraw(canvas: Canvas) =
        text.draw(canvas, icon, TextHeader, x = (width - text.widthOf(icon)) / 2f, lineTop = 0f)
}
