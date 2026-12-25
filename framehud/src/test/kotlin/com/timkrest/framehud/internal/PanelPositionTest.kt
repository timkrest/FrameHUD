// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.internal

import org.junit.Test
import kotlin.test.assertEquals

class PanelPositionTest {

    @Test
    fun `a panel stops at the edge`() {
        assertEquals(PanelPosition(x = 0, y = 0), PanelPosition(x = -4000, y = -4000).insideHost(HOST, PANEL))
        assertEquals(
            PanelPosition(x = HOST.width - PANEL.width, y = HOST.height - PANEL.height),
            PanelPosition(x = 4000, y = 4000).insideHost(HOST, PANEL),
        )
    }

    @Test
    fun `a panel larger than the screen does not move`() {
        val larger = SizePx(HOST.width + 1, HOST.height + 1)
        assertEquals(PanelPosition(x = 0, y = 0), PanelPosition(x = 4000, y = 4000).insideHost(HOST, larger))
    }

    @Test
    fun `a panel that grew at the edge follows the finger from its first pixel`() {
        val whereTheSmallPanelStood = PanelPosition(x = HOST.width - 100, y = HOST.height - 100)

        val drag = PanelDrag(requested = whereTheSmallPanelStood, host = HOST, panel = PANEL)

        assertEquals(
            PanelPosition(x = HOST.width - PANEL.width - 10, y = HOST.height - PANEL.height - 10),
            drag.movedBy(rightPx = 10f, downPx = -10f),
        )
    }

    private companion object {
        val HOST = SizePx(width = 1080, height = 2000)
        val PANEL = SizePx(width = 600, height = 900)
    }
}
