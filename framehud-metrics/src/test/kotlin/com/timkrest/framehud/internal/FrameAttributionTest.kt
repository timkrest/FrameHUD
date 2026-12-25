// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.internal

import com.timkrest.framehud.FrameHudConfig
import com.timkrest.framehud.IntervalId
import com.timkrest.framehud.IntervalStats
import com.timkrest.framehud.internal.MeasuredWindows.CountedScreen
import com.timkrest.framehud.internal.MeasuredWindows.Measured
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

class FrameAttributionTest {

    private val clock = TestMetricsClock()

    private val graceEnds = ArrayDeque<() -> Unit>()

    private val aggregator = FrameAggregator(FrameHudConfig(), clock, isEmulator = false, FreezeSwitch())

    private val windows = MeasuredWindows<Any>(
        refreshRateOf = { RefreshRate(displayId = 0, readHz = { 60f }) },
        listen = {},
        stopListening = {},
    )

    private val boundaries = FrameBoundaries(
        clock = clock,
        reportsMayCome = windows::mayReport,
        runAfterGrace = graceEnds::addLast,
    )

    private val activity = Any()

    private val nextActivity = Any()

    @Test
    fun `a late report counts on the screen its frame was drawn on`() {
        bind(activity, "Home", atMs = 0)
        rename(activity, "Checkout", atMs = 100)

        report(activity, drawStartMs = 95)
        report(activity, drawStartMs = 101)

        assertEquals(1, stats(IntervalId.Screen("Home")).frames)
        assertEquals(1, stats(IntervalId.Screen("Checkout")).frames)
    }

    @Test
    fun `a frozen frame drawn right before the pause is counted`() {
        bind(activity, "Home", atMs = 0)
        unbind(activity, atMs = 900)

        report(activity, drawStartMs = 850, totalMs = 860f)

        assertEquals(1, stats(IntervalId.Screen("Home")).frozenFrames)
        assertEquals(1, stats(IntervalId.Session).frozenFrames)
    }

    @Test
    fun `a frame drawn after the pause is not counted`() {
        bind(activity, "Home", atMs = 0)
        unbind(activity, atMs = 100)

        report(activity, drawStartMs = 110)

        assertEquals(0, stats(IntervalId.Session).frames)
    }

    @Test
    fun `a frame drawn before a reset stays out of the new run`() {
        bind(activity, "Home", atMs = 0)
        atBoundary(ms(100)) { aggregator.reset(it) }

        report(activity, drawStartMs = 90, totalMs = 800f)
        report(activity, drawStartMs = 110)

        val session = stats(IntervalId.Session)
        assertEquals(1, session.frames)
        assertEquals(0, session.frozenFrames)
    }

    @Test
    fun `a dialog frame drawn before a reset stays out of the new run though the activity reported first`() {
        val dialog = Any()
        bind(activity, "Home", atMs = 0)
        measureDialog(dialog, "Promo", atMs = 10)
        atBoundary(ms(100)) { aggregator.reset(it) }

        report(activity, drawStartMs = 110)
        report(dialog, drawStartMs = 90, totalMs = 800f, droppedBefore = 2)

        assertEquals(1, stats(IntervalId.Session).frames)
        assertEquals(0, stats(IntervalId.Session).droppedReports)
        assertEquals(0, stats(IntervalId.Screen("Promo")).frames)
    }

    @Test
    fun `a dialog handed over before the first screen counts its time from that screen`() {
        measureDialog(Any(), "Promo", atMs = 0)
        bind(activity, "Home", atMs = 500)
        endEveryGrace(atMs = 1_000)

        assertEquals(500L, stats(IntervalId.Screen("Promo")).durationMs)
    }

    @Test
    fun `a mark shorter than the report delay gets its frames`() {
        bind(activity, "Home", atMs = 0)
        atBoundary(ms(100)) { aggregator.beginMark("tap", it) }
        atBoundary(ms(120)) { aggregator.endMark(it) }

        listOf(90L, 105L, 115L, 125L).forEach { report(activity, drawStartMs = it) }

        val mark = stats(IntervalId.Mark("tap"))
        assertEquals(2, mark.frames)
        assertEquals(20L, mark.durationMs)
    }

    @Test
    fun `quick focus changes keep every late frame on its screen`() {
        bind(activity, "Home", atMs = 0)
        unbind(activity, atMs = 100)
        bind(nextActivity, "Checkout", atMs = 100)
        unbind(nextActivity, atMs = 200)
        bind(activity, "Home again", atMs = 200)

        report(activity, drawStartMs = 95)
        report(nextActivity, drawStartMs = 150)
        report(nextActivity, drawStartMs = 195)
        report(activity, drawStartMs = 210)

        assertEquals(1, stats(IntervalId.Screen("Home")).frames)
        assertEquals(2, stats(IntervalId.Screen("Checkout")).frames)
        assertEquals(1, stats(IntervalId.Screen("Home again")).frames)
    }

    @Test
    fun `waiting for late reports does not lengthen an interval`() {
        bind(activity, "Home", atMs = 0)
        unbind(activity, atMs = 1_000)

        endEveryGrace(atMs = 1_500)

        assertEquals(1_000L, stats(IntervalId.Screen("Home")).durationMs)
        assertEquals(1_000L, stats(IntervalId.Session).durationMs)
    }

    @Test
    fun `a dialog keeps its screen when the activity of the same name is renamed`() {
        val dialog = Any()
        bind(activity, "Home", atMs = 0)
        measureDialog(dialog, "Home", atMs = 10)
        rename(activity, "Checkout", atMs = 100)

        report(dialog, drawStartMs = 110)
        report(activity, drawStartMs = 120)

        assertEquals(1, stats(IntervalId.Screen("Home")).frames)
        assertEquals(1, stats(IntervalId.Screen("Checkout")).frames)
    }

    @Test
    fun `a dismissed dialog does not end the activity's screen of the same name`() {
        val dialog = Any()
        bind(activity, "Home", atMs = 0)
        measureDialog(dialog, "Home", atMs = 10)
        val dismissed = measured(dialog)
        atBoundary(ms(100)) { count(dismissed, on = null, atNs = it) }

        report(activity, drawStartMs = 110)

        assertEquals(1, stats(IntervalId.Screen("Home")).frames)
    }

    @Test
    fun `a screen stops its clock when the last window on it is renamed`() {
        bind(activity, "Home", atMs = 0)
        rename(activity, "Checkout", atMs = 100)
        endEveryGrace(atMs = 1_000)

        assertEquals(100L, stats(IntervalId.Screen("Home")).durationMs)
        assertEquals(900L, stats(IntervalId.Screen("Checkout")).durationMs)
    }

    private fun bind(window: Any, screen: String, atMs: Long) {
        val measured = windows.claim(window)
        atBoundary(ms(atMs)) {
            aggregator.startCollecting(screen, it)
            count(measured, on = CountedScreen(screen), atNs = it)
        }
    }

    private fun unbind(window: Any, atMs: Long) {
        val measured = measured(window)
        atBoundary(ms(atMs)) {
            aggregator.stopCollecting(it)
            count(measured, on = null, atNs = it)
        }
    }

    private fun rename(window: Any, screen: String, atMs: Long) {
        val measured = measured(window)
        atBoundary(ms(atMs)) {
            aggregator.restartScreen(screen, it)
            count(measured, on = CountedScreen(screen), atNs = it)
        }
    }

    private fun measureDialog(window: Any, screen: String, atMs: Long) {
        val measured = windows.claim(window)
        atBoundary(ms(atMs)) {
            count(measured, on = CountedScreen(screen), atNs = it)
            aggregator.beginWindow(screen, it)
        }
    }

    private fun count(measured: Measured<Any>, on: CountedScreen?, atNs: Long) {
        windows.count(measured, on)?.let { aggregator.endWindow(it, atNs) }
    }

    private fun atBoundary(atNs: Long, action: (Long) -> Unit) {
        clock.nanos = atNs
        boundaries.settle(boundaries.add(action))
    }

    private fun report(window: Any, drawStartMs: Long, totalMs: Float = 10f, droppedBefore: Int = 0) {
        boundaries.beforeFrame(ms(drawStartMs))
        val counted = measured(window).countedOn ?: return
        aggregator.addDroppedReports(counted.name, droppedBefore, nextDrawStartNs = ms(drawStartMs))
        aggregator.addFrame(
            screen = counted.name,
            durationsMs = phaseDurationsMs(totalMs),
            deadlineNs = NO_DEADLINE_NS,
            drawStartNs = ms(drawStartMs),
            frameEndNs = ms(drawStartMs),
            refreshRateHz = 60f,
        )
    }

    private fun measured(window: Any): Measured<Any> = assertNotNull(windows[window], "the window is not measured")

    private fun stats(id: IntervalId): IntervalStats {
        endEveryGrace(atMs = clock.nanos / NS_PER_MS_LONG)
        return assertNotNull(aggregator.intervals(clock.nanos).firstOrNull { it.id == id }, "no interval for $id").stats
    }

    private fun endEveryGrace(atMs: Long) {
        clock.nanos = ms(atMs)
        while (graceEnds.isNotEmpty()) graceEnds.removeFirst()()
    }

    private fun ms(value: Long): Long = value * NS_PER_MS_LONG
}
