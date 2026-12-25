// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.ui

import android.content.Context
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import kotlin.math.max

internal class ReadingsPanel(context: Context) : LinearLayout(context) {

    private val scale = PanelScale(resources)

    private val status = TextRowView(context)

    private val fps = TextRowView(context)

    private val header = LinearLayout(context).apply {
        gravity = Gravity.CENTER_VERTICAL
        addView(status, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
        addView(
            fps,
            LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
                rightMargin = scale.dpPx(ITEM_SPACING_DP)
            },
        )
    }

    private val sparkline = SparklineView(context)

    private val lines = TextLinesView(context)

    init {
        orientation = VERTICAL
        val width = max(scale.dpPx(PANEL_MIN_WIDTH_DP), panelText(resources).widthOfColumns(PANEL_TEXT_COLUMNS))
        addView(header, LayoutParams(width, LayoutParams.WRAP_CONTENT))
        addView(sparkline, LayoutParams(width, scale.dpPx(SPARKLINE_HEIGHT_DP)))
        addView(lines, LayoutParams(width, LayoutParams.WRAP_CONTENT))
    }

    fun addButtons(actions: PanelActions) {
        actions.requestOverlayPermission?.let { addButton(ICON_DETACH, SPOKEN_DETACH, it) }
        addButton(ICON_SCREENS, SPOKEN_SCREENS, actions.toggleView)
        addButton(ICON_RESET, SPOKEN_RESET, actions.reset)
    }

    private fun addButton(icon: String, spoken: String, onClick: () -> Unit) =
        header.addView(IconButtonView(context).apply { show(icon, spoken, onClick) })

    fun show(content: PanelContent.Readings) {
        status.show(content.status)
        fps.show(listOf(content.fps))
        sparkline.visibility = if (content.charted == null) View.GONE else View.VISIBLE
        content.charted?.let(sparkline::show)
        lines.show(content.lines)
    }
}
