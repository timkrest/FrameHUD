// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud

import org.junit.Test
import kotlin.test.assertEquals

class DisplayInfoTest {

    @Test
    fun `a longer deadline lowers the rate asked of the app`() {
        assertEquals(60f, askedOfTheAppHz(refreshRateHz = 120f, frameBudgetMs = 16.667f), TOLERANCE_HZ)
    }

    @Test
    fun `a shorter deadline does not raise the rate above the display`() {
        assertEquals(60f, askedOfTheAppHz(refreshRateHz = 60f, frameBudgetMs = 11f), TOLERANCE_HZ)
    }

    private fun askedOfTheAppHz(refreshRateHz: Float, frameBudgetMs: Float): Float =
        DisplayInfo.of(refreshRateHz = refreshRateHz, frameBudgetMs = frameBudgetMs).frameRateAskedOfTheAppHz

    private companion object {
        const val TOLERANCE_HZ = 0.01f
    }
}
