// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.internal

import com.timkrest.framehud.internal.MainThreadTicks.Companion.BLOCKED_AFTER_MS
import org.junit.Test
import kotlin.test.assertEquals

class MainThreadTicksTest {

    private val ticks = MainThreadTicks().apply { startAt(1_000L) }

    @Test
    fun `a block ends with the first tick after it`() {
        ticks.tick(1_000L + BLOCKED_AFTER_MS)
        ticks.tick(1_016L + BLOCKED_AFTER_MS)

        assertEquals(1_000L + BLOCKED_AFTER_MS, ticks.blockEndedMs)
        assertEquals(1_016L + BLOCKED_AFTER_MS, ticks.lastMs)
    }

    @Test
    fun `a pause too short for a block ends none`() {
        ticks.tick(999L + BLOCKED_AFTER_MS)

        assertEquals(0L, ticks.blockEndedMs)
    }
}
