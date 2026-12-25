// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.internal

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import org.junit.Test
import kotlin.concurrent.thread
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class FreezeSwitchTest {

    private val freezeSwitch = FreezeSwitch()

    private val reading = freezeSwitch.reading("first")

    @Test
    fun `freezing holds only the published value`() {
        freezeSwitch.setFrozen(true)

        reading.update("second")

        assertEquals("first", reading.published.value)
        assertEquals("second", reading.live)
    }

    @Test
    fun `unfreezing publishes the latest value of every reading`() {
        val other = freezeSwitch.reading(1)
        freezeSwitch.setFrozen(true)
        reading.update("second")
        other.update(2)

        freezeSwitch.setFrozen(false)

        assertEquals("second", reading.published.value)
        assertEquals(2, other.published.value)
    }

    @Test
    fun `a collector can wait for a thread that freezes`() {
        var hasFrozen = false
        val collecting = CoroutineScope(Dispatchers.Unconfined).launch {
            reading.published.drop(1).collect {
                val freezing = thread(isDaemon = true) { freezeSwitch.setFrozen(false) }
                freezing.join(FREEZE_TIMEOUT_MS)
                hasFrozen = !freezing.isAlive
            }
        }

        reading.update("second")
        collecting.cancel()

        assertTrue(hasFrozen, "publishing a reading holds what another thread needs to freeze")
    }

    private companion object {
        const val FREEZE_TIMEOUT_MS = 2_000L
    }
}
