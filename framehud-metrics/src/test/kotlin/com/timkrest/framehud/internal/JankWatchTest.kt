// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.internal

import com.timkrest.framehud.FrameHudConfig
import com.timkrest.framehud.FrameHudEvent
import com.timkrest.framehud.FrameHudEventListener
import com.timkrest.framehud.JankCause
import com.timkrest.framehud.JankDiagnosis
import com.timkrest.framehud.JankSeverity
import com.timkrest.framehud.MainThreadBlock
import com.timkrest.framehud.MemoryStats
import com.timkrest.framehud.ProcessStats
import com.timkrest.framehud.ThermalLevel
import com.timkrest.framehud.ThermalStats
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class JankWatchTest {

    private val clock = TestMetricsClock().apply { elapsedMs = FrameHudConfig.DEFAULT_METRICS_THROTTLE_INTERVAL_MS }

    private val events = mutableListOf<FrameHudEvent>()

    private val askedTraces = mutableListOf<String>()

    private var config = FrameHudConfig(
        eventListeners = listOf(FrameHudEventListener { events += it }),
        perfettoTrigger = TRIGGER,
    )

    private val aggregator = FrameAggregator(config, clock, isEmulator = false).apply { startCollecting(SCREEN, atNs = 0L) }

    private val watch = JankWatch(
        config = { config },
        aggregator = aggregator,
        eventDispatcher = EventDispatcher(config = { config }, delivery = Runnable::run),
        flightRecorder = FlightRecorder(clock) { askedTraces += it },
        tracer = FrameHudTracer(),
    )

    @Test
    fun `an incident keeps its first readings and asks for a trace`() {
        drawFrame(FROZEN_MS)

        sample(memory = MemoryStats.of(usedHeapMb = 48))
        sample(memory = MemoryStats.of(usedHeapMb = 96))

        val incident = aggregator.incidents().single()
        assertEquals(48, incident.worst.memory.usedHeapMb)
        assertEquals(SCREEN, incident.worst.trigger.screen)
        assertEquals(listOf(TRIGGER), askedTraces)
    }

    @Test
    fun `throttling alone is an event, not an incident`() {
        drawFrame(SMOOTH_MS)

        sample(thermal = ThermalStats.of(level = ThermalLevel.SEVERE, headroom = null))

        assertIs<FrameHudEvent.ThermalChanged>(events.single())
        assertTrue(aggregator.incidents().isEmpty())
        assertTrue(askedTraces.isEmpty())
    }

    @Test
    fun `without a trigger no trace is asked for`() {
        config = config.copy(perfettoTrigger = null)
        drawFrame(FROZEN_MS)

        sample()

        assertEquals(1, aggregator.incidents().size)
        assertTrue(askedTraces.isEmpty())
    }

    @Test
    fun `the diagnosis clears when the screen goes away`() {
        drawFrame(FROZEN_MS)
        sample()
        assertEquals(JankSeverity.SEVERE, watch.diagnosis.value.severity)

        watch.onScreenEnded()

        assertEquals(JankDiagnosis.NOT_MEASURED, watch.diagnosis.value)
    }

    @Test
    fun `a few late frames on a new screen are not a burst`() {
        repeat(FRAMES_OF_A_BURST - 1) { drawFrame(LATE_MS) }
        sample()
        assertTrue(events.isEmpty(), "$events")

        drawFrame(LATE_MS)
        sample()
        assertIs<FrameHudEvent.JankBurst>(events.single())
    }

    @Test
    fun `a frozen frame is reported on the next tick however long the throttle is`() {
        aggregator.refreshMetricsIgnoringThrottle()
        aggregator.updateConfig(config.copy(metricsThrottleIntervalMs = Long.MAX_VALUE))
        drawFrame(FROZEN_MS)

        aggregator.onTick()
        sample()

        assertIs<FrameHudEvent.FrozenFrames>(events.first())
    }

    @Test
    fun `a frozen frame of another window is not blamed on the screen in focus`() {
        aggregator.beginWindow("dialog", atNs = clock.nanos)
        drawFrame(FROZEN_MS, screen = "dialog")

        sample()

        assertTrue(events.isEmpty(), "$events")
        assertTrue(aggregator.incidents().isEmpty())
    }

    @Test
    fun `smooth frames around the late ones do not hide a burst`() {
        repeat(13) { drawFrame(SMOOTH_MS) }
        repeat(FRAMES_OF_A_BURST) { drawFrame(LATE_MS) }

        sample()

        assertIs<FrameHudEvent.JankBurst>(events.single())
    }

    @Test
    fun `a few frames that waited to start are blamed on the wait`() {
        repeat(114) { drawFrame(SMOOTH_MS) }
        repeat(6) { drawFrame(totalMs = 46f, unknownDelayMs = 40f) }

        sample()

        val diagnosis = watch.diagnosis.value
        assertEquals(5f, diagnosis.jankPercent)
        assertEquals(JankCause.LateStart.of(delayMs = 40f), diagnosis.cause)
    }

    private fun drawFrame(totalMs: Float, unknownDelayMs: Float = 0f, screen: String = SCREEN) {
        clock.elapsedMs += FrameHudConfig.DEFAULT_METRICS_THROTTLE_INTERVAL_MS
        aggregator.addFrame(
            screen = screen,
            durationsMs = phaseDurationsMs(
                totalMs = totalMs,
                layoutMs = LAYOUT_MS,
                unknownDelayMs = unknownDelayMs,
            ),
            deadlineNs = NO_DEADLINE_NS,
            frameEndNs = clock.nanos,
            refreshRateHz = 60f,
        )
    }

    private fun sample(memory: MemoryStats = MemoryStats.EMPTY, thermal: ThermalStats = ThermalStats.EMPTY) =
        watch.onSample(
            readings = IncidentReadings(
                memory = memory,
                thermal = thermal,
                process = ProcessStats.EMPTY,
                battery = BatterySample.UNKNOWN,
                counters = emptyList(),
                mainThreadBlock = MainThreadBlock.NONE,
            ),
            choreographerTicksPerSecond = 60,
            origin = EventOrigin(screen = SCREEN, mark = null, context = emptyMap()),
        )

    private companion object {
        const val SCREEN = "Home"
        const val TRIGGER = "framehud_incident"
        const val SMOOTH_MS = 8f
        const val LAYOUT_MS = 5.7f
        const val LATE_MS = 40f
        const val FROZEN_MS = 800f
        const val FRAMES_OF_A_BURST = 6
    }
}
