// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.ui

import android.content.Context
import android.view.Gravity
import android.widget.LinearLayout

internal class MiniPanel(context: Context) : LinearLayout(context) {

    private val sparkline = SparklineView(context)

    private val summary = TextRowView(context).apply { reserveWidthOf(MINI_WIDEST_READING) }

    init {
        val scale = PanelScale(resources)
        gravity = Gravity.CENTER_VERTICAL
        minimumHeight = scale.dpPx(MINI_ROW_HEIGHT_DP)
        addView(sparkline, LayoutParams(scale.dpPx(SPARKLINE_MINI_WIDTH_DP), scale.dpPx(SPARKLINE_MINI_HEIGHT_DP)))
        addView(
            summary,
            LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
                leftMargin = scale.dpPx(ITEM_SPACING_DP)
            },
        )
    }

    fun show(content: PanelContent.Mini) {
        sparkline.show(content.window)
        summary.show(content.summary)
    }
}
