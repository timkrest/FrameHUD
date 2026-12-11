// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.internal

import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ScreenStartTest {

    @Test
    fun `elapsed time runs from screen start to frame end`() {
        val start = ScreenStart(startedAtNs = 10_000_000L)

        assertEquals(12.5f, start.elapsedMs(frameEndNs = 22_500_000L))
    }

    @Test
    fun `a frame before the screen start is ignored`() {
        val start = ScreenStart(startedAtNs = 10_000_000L)

        assertNull(start.elapsedMs(frameEndNs = 9_000_000L))
    }
}
