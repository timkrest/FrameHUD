// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.internal

import com.timkrest.framehud.FrameHudConfig
import com.timkrest.framehud.OverlayMode
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PanelWindowModeTest {

    @Test
    fun `collecting without a panel needs no window`() {
        assertNull(modeOf(FrameHudConfig(overlayMode = OverlayMode.NONE)))
    }

    @Test
    fun `nothing is shown while collection is off`() {
        OverlayMode.entries.forEach { assertNull(modeOf(FrameHudConfig(enabled = false, overlayMode = it)), "$it") }
    }

    @Test
    fun `the system window is used only when it is preferred and permitted`() {
        assertEquals(PanelWindowMode.SYSTEM, modeOf(FrameHudConfig(overlayMode = OverlayMode.PREFER_SYSTEM)))
        assertEquals(
            PanelWindowMode.APP,
            modeOf(FrameHudConfig(overlayMode = OverlayMode.PREFER_SYSTEM), canDrawOverlays = false),
        )
        assertEquals(PanelWindowMode.APP, modeOf(FrameHudConfig(overlayMode = OverlayMode.APP_WINDOW)))
    }

    private fun modeOf(config: FrameHudConfig, canDrawOverlays: Boolean = true): PanelWindowMode? =
        panelWindowMode(config) { canDrawOverlays }
}
