// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.internal

import org.junit.Test
import kotlin.test.assertEquals

class WorstFramesTest {

    @Test
    fun `only the slowest frames are kept, worst first`() {
        val frames = WorstFrames(capacity = 3)
        frames.add(totalMs = 10f, endedAtEpochMs = 1L)
        frames.add(totalMs = 40f, endedAtEpochMs = 2L)
        frames.add(totalMs = 20f, endedAtEpochMs = 3L)
        frames.add(totalMs = 30f, endedAtEpochMs = 4L)
        frames.add(totalMs = 5f, endedAtEpochMs = 5L)

        assertEquals(listOf(40f, 30f, 20f), frames.snapshot().map { it.totalMs })
        assertEquals(listOf(2L, 4L, 3L), frames.snapshot().map { it.endedAtEpochMs })
    }

    @Test
    fun `clear drops every frame`() {
        val frames = WorstFrames(capacity = 3)
        frames.add(totalMs = 10f, endedAtEpochMs = 1L)

        frames.clear()

        assertEquals(emptyList(), frames.snapshot())
    }
}
