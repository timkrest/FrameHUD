// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.internal

import kotlin.math.roundToInt

internal data class SizePx(val width: Int, val height: Int)

internal data class PanelPosition(val x: Int, val y: Int) {

    fun insideHost(host: SizePx, panel: SizePx) = PanelPosition(
        x = x.insideHost(host.width, panel.width),
        y = y.insideHost(host.height, panel.height),
    )

    private fun Int.insideHost(hostSize: Int, panelSize: Int): Int =
        coerceIn(0, (hostSize - panelSize).coerceAtLeast(0))
}

internal class PanelDrag(requested: PanelPosition, private val host: SizePx, private val panel: SizePx) {

    private val from = requested.insideHost(host, panel)

    fun movedBy(rightPx: Float, downPx: Float): PanelPosition =
        PanelPosition(x = (from.x - rightPx).roundToInt(), y = (from.y + downPx).roundToInt()).insideHost(host, panel)
}
