// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.internal

import com.timkrest.framehud.DisplayInfo
import com.timkrest.framehud.FrameHudConfig
import com.timkrest.framehud.FrameHudEvent
import com.timkrest.framehud.FrameHudEventListener
import com.timkrest.framehud.FramePhases
import com.timkrest.framehud.FrameWindowStats
import com.timkrest.framehud.IntervalStats
import com.timkrest.framehud.JankDiagnosis
import com.timkrest.framehud.MemoryStats
import com.timkrest.framehud.MetricValue
import com.timkrest.framehud.PerformanceMetrics
import com.timkrest.framehud.ThermalLevel
import com.timkrest.framehud.ThermalStats
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class EventDispatcherTest {

    private val events = mutableListOf<FrameHudEvent>()
    private val listeners = listOf(FrameHudEventListener { events += it })
    private val dispatcher = EventDispatcher(
        config = { FrameHudConfig(eventListeners = listeners) },
        delivery = Runnable::run,
    )

    @Test
    fun `a failing listener does not stop the others`() {
        val failing = FrameHudEventListener { throw NoSuchMethodError("com.example.Analytics.log") }

        dispatcher.onMarkEnded(
            listenersWhenItEnded = listOf(failing) + listeners,
            stats = IntervalStats.EMPTY,
            mark = "scroll",
            screen = null,
            context = emptyMap(),
        )

        assertEquals(1, events.size, "the failure of one listener reached the next: $events")
    }

    @Test
    fun `a burst is reported once until it clears`() {
        sample(jankPercent = 30f)
        sample(jankPercent = 40f)
        assertEquals(1, events.count { it is FrameHudEvent.JankBurst })

        sample(jankPercent = 0f)
        sample(jankPercent = 30f)
        assertEquals(2, events.count { it is FrameHudEvent.JankBurst })
    }

    @Test
    fun `only newly frozen frames are reported`() {
        sample(newFrozenFrames = 2)
        sample(newFrozenFrames = 0)
        sample(newFrozenFrames = 1)
        val counts = events.filterIsInstance<FrameHudEvent.FrozenFrames>().map { it.count }
        assertEquals(listOf(2, 1), counts)
    }

    @Test
    fun `a normal first thermal reading is not reported`() {
        sample(thermal = ThermalStats.of(level = ThermalLevel.NONE, headroom = null))
        assertTrue(events.isEmpty())

        sample(thermal = ThermalStats.of(level = ThermalLevel.MODERATE, headroom = null))
        val event = assertIs<FrameHudEvent.ThermalChanged>(events.single())
        assertEquals(ThermalLevel.MODERATE, event.level)
    }

    @Test
    fun `throttling on the first reading is reported`() {
        sample(thermal = ThermalStats.of(level = ThermalLevel.SEVERE, headroom = null))
        assertIs<FrameHudEvent.ThermalChanged>(events.single())
    }

    @Test
    fun `a new burst or frozen frame opens an incident`() {
        assertIs<FrameHudEvent.JankBurst>(sample(jankPercent = 30f, newFrozenFrames = 1))
        assertNull(sample(jankPercent = 30f))
        assertIs<FrameHudEvent.FrozenFrames>(sample(newFrozenFrames = 1))
    }

    @Test
    fun `a screen without frames is not reported`() {
        dispatcher.onScreenEnded(listenersWhenItEnded = listeners, stats = IntervalStats.EMPTY, screen = SCREEN, context = emptyMap())
        assertTrue(events.isEmpty())

        dispatcher.onScreenEnded(listeners, IntervalStats.of(frames = 12), SCREEN, context = emptyMap())
        assertIs<FrameHudEvent.ScreenEnded>(events.single())
    }

    @Test
    fun `a burst on the next screen is reported again`() {
        sample(jankPercent = 30f)
        dispatcher.endBurst()
        sample(jankPercent = 30f)

        assertEquals(2, events.count { it is FrameHudEvent.JankBurst })
    }

    @Test
    fun `events wait for their thread and keep their order`() {
        val waiting = mutableListOf<Runnable>()
        val dispatcher = EventDispatcher(config = { FrameHudConfig(eventListeners = listeners) }, delivery = waiting::add)

        dispatcher.onMarkEnded(listeners, IntervalStats.EMPTY, mark = MARK, screen = SCREEN, context = emptyMap())
        dispatcher.onScreenEnded(listeners, IntervalStats.of(frames = 1), SCREEN, context = emptyMap())
        assertTrue(events.isEmpty(), "a listener ran on the thread that measures")

        waiting.forEach(Runnable::run)
        assertEquals(listOf(FrameHudEvent.MarkEnded::class, FrameHudEvent.ScreenEnded::class), events.map { it::class })
    }

    @Test
    fun `a mark without frames is still reported`() {
        dispatcher.onMarkEnded(listeners, IntervalStats.EMPTY, mark = MARK, screen = SCREEN, context = emptyMap())

        val event = assertIs<FrameHudEvent.MarkEnded>(events.single())
        assertEquals(MARK, event.mark)
        assertEquals(SCREEN, event.screen)
    }

    private fun sample(
        jankPercent: Float = 0f,
        newFrozenFrames: Int = 0,
        thermal: ThermalStats = ThermalStats.EMPTY,
        choreographerTicksPerSecond: Int = 60,
        mark: String? = null,
    ): FrameHudEvent.IncidentTrigger? {
        val metrics = PerformanceMetrics.of(
            phases = FramePhases.of(draw = MetricValue.of(averageMs = 12f)),
            window = FrameWindowStats.of(jankPercent = jankPercent),
            session = IntervalStats.of(frames = 100, durationMs = 1_000L),
            display = DisplayInfo.of(refreshRateHz = 60f),
        )
        return dispatcher.onSample(
            diagnosis = JankDiagnosis.of(
                metrics = metrics,
                memory = MemoryStats.EMPTY,
                thermal = thermal,
                choreographerTicksPerSecond = choreographerTicksPerSecond,
            ),
            isJankBurst = jankPercent > 0f,
            newFrozenFrames = newFrozenFrames,
            thermalLevel = thermal.level,
            origin = EventOrigin(screen = SCREEN, mark = mark, context = emptyMap()),
        )
    }

    private companion object {
        const val SCREEN = "SampleActivity"
        const val MARK = "scroll"
    }
}
