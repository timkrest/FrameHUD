// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.internal

import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class FlightRecorderTest {

    private val clock = TestMetricsClock()

    private val asked = mutableListOf<String>()

    private val recorder = FlightRecorder(clock) { asked += it }

    @Test
    fun `a burst of incidents asks once`() {
        repeat(20) {
            clock.elapsedMs += 100
            recorder.retainTrace("framehud_incident")
        }

        assertEquals(1, asked.size)
    }

    @Test
    fun `a later incident asks again`() {
        recorder.retainTrace("framehud_incident")
        clock.elapsedMs += 5_000

        recorder.retainTrace("framehud_incident")

        assertEquals(2, asked.size)
        assertEquals(2, recorder.recordingFor(null)?.timesAsked)
    }

    @Test
    fun `after a reset the next incident asks at once`() {
        recorder.retainTrace("framehud_incident")

        recorder.reset()
        recorder.retainTrace("framehud_incident")

        assertEquals(2, asked.size)
        assertEquals(1, recorder.recordingFor(null)?.timesAsked)
    }

    @Test
    fun `another trigger asks at once`() {
        recorder.retainTrace("framehud_incident")

        recorder.retainTrace("framehud_scroll")

        assertEquals(listOf("framehud_incident", "framehud_scroll"), asked)
    }

    @Test
    fun `asks are counted per trigger`() {
        recorder.retainTrace("framehud_incident")
        recorder.retainTrace("framehud_scroll")

        val recording = recorder.recordingFor("framehud_incident")

        assertEquals("framehud_scroll", recording?.trigger)
        assertEquals(1, recording?.timesAsked)
    }

    @Test
    fun `a trigger keeps its count after another one`() {
        recorder.retainTrace("framehud_incident")
        recorder.retainTrace("framehud_scroll")

        recorder.retainTrace("framehud_incident")

        val recording = recorder.recordingFor(null)
        assertEquals("framehud_incident", recording?.trigger)
        assertEquals(2, recording?.timesAsked)
    }

    @Test
    fun `an unused trigger has no asks`() {
        val recording = recorder.recordingFor("framehud_incident")

        assertEquals("framehud_incident", recording?.trigger)
        assertEquals(0, recording?.timesAsked)
    }

    @Test
    fun `without a trigger nothing is recorded`() {
        assertNull(recorder.recordingFor(null))
    }
}
