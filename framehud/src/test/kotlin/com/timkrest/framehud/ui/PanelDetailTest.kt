// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.ui

import org.junit.Test
import kotlin.test.assertEquals

class PanelDetailTest {

    @Test
    fun `taps over the metrics go through every detail`() {
        assertEquals(
            listOf(PanelDetail.FRAMES, PanelDetail.MINI, PanelDetail.FULL),
            detailsAfterTaps(PanelView.METRICS),
        )
    }

    @Test
    fun `every tap over the screens changes the panel`() {
        assertEquals(
            listOf(PanelDetail.MINI, PanelDetail.FULL, PanelDetail.MINI),
            detailsAfterTaps(PanelView.SCREENS),
        )
        assertEquals(PanelDetail.MINI, PanelDetail.FRAMES.next(PanelView.SCREENS))
    }

    private fun detailsAfterTaps(view: PanelView): List<PanelDetail> =
        generateSequence(PanelDetail.FULL) { it.next(view) }.drop(1).take(3).toList()
}
