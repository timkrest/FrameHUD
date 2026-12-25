// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.internal

import com.timkrest.framehud.ConfidenceIssue
import com.timkrest.framehud.FrameHudConfig
import com.timkrest.framehud.FrameHudEvent
import com.timkrest.framehud.IntervalId
import com.timkrest.framehud.IntervalStats
import com.timkrest.framehud.MainThreadBlock
import com.timkrest.framehud.MemoryStats
import com.timkrest.framehud.PerformanceMetrics
import com.timkrest.framehud.ProcessStats
import com.timkrest.framehud.ThermalLevel
import com.timkrest.framehud.ThermalStats
import org.junit.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FrameAggregatorTest {

    private val clock = TestMetricsClock().apply { elapsedMs = FIRST_SAMPLE_TIME_MS }
    private val aggregator = FrameAggregator(FrameHudConfig(), clock, isEmulator = false)

    @Test
    fun `a frame that took exactly its deadline is not janky`() {
        aggregator.startCollecting()
        listOf(4_166_667L, 8_333_333L, 11_111_111L, DEADLINE_60HZ_NS, 27_777_777L).forEach { deadlineNs ->
            aggregator.addFrame(totalMs = deadlineNs / NS_PER_MS, deadlineNs = deadlineNs)
        }

        val metrics = aggregator.refreshMetricsIgnoringThrottle()
        assertEquals(0, metrics.window.lateFrames)
        assertEquals(0f, metrics.session.jankPercent)
        assertEquals(0f, metrics.session.lostTimeMs)
    }

    @Test
    fun `a frame past its deadline is janky`() {
        aggregator.startCollecting()
        aggregator.addFrame(totalMs = 16.67f, deadlineNs = DEADLINE_60HZ_NS)

        assertEquals(1, aggregator.metrics.value.window.lateFrames)
        assertEquals(100f, aggregator.metrics.value.session.jankPercent)
    }

    @Test
    fun `without a deadline the budget comes from the refresh rate`() {
        aggregator.startCollecting()
        aggregator.addFrame(totalMs = 10f, refreshRateHz = 120f)

        val metrics = aggregator.metrics.value
        assertEquals(120f, metrics.display.refreshRateHz, TOLERANCE)
        assertEquals(8.333f, metrics.display.frameBudgetMs, TOLERANCE)
        assertEquals(100f, metrics.window.jankPercent, TOLERANCE)
    }

    @Test
    fun `an unknown refresh rate uses the configured one`() {
        aggregator.startCollecting()
        aggregator.addFrame(totalMs = 10f, refreshRateHz = UNKNOWN_REFRESH_RATE_HZ)

        assertEquals(60f, aggregator.metrics.value.display.refreshRateHz, TOLERANCE)
    }

    @Test
    fun `readings wait for the throttle interval`() {
        aggregator.startCollecting()
        aggregator.addFrame(totalMs = 10f)
        clock.elapsedMs += FrameHudConfig.DEFAULT_METRICS_THROTTLE_INTERVAL_MS - 1
        aggregator.addFrame(totalMs = 40f)
        assertEquals(10f, aggregator.metrics.value.phases.total.currentMs, TOLERANCE)

        clock.elapsedMs += 1
        aggregator.addFrame(totalMs = 40f)
        assertEquals(40f, aggregator.metrics.value.phases.total.currentMs, TOLERANCE)
    }

    @Test
    fun `a tick refreshes the live reading before the throttle publishes it`() {
        aggregator.startCollecting()
        aggregator.addFrame(totalMs = 10f)
        clock.elapsedMs += FrameHudConfig.DEFAULT_METRICS_THROTTLE_INTERVAL_MS - 1
        aggregator.addFrame(totalMs = 40f)

        aggregator.onTick()

        assertEquals(40f, aggregator.liveMetrics.phases.total.currentMs, TOLERANCE)
        assertEquals(10f, aggregator.metrics.value.phases.total.currentMs, TOLERANCE)
    }

    @Test
    fun `freezing holds the published reading until unfrozen`() {
        aggregator.startCollecting()
        aggregator.addFrame(totalMs = 10f)
        aggregator.setFrozen(true)

        advancePastThrottle()
        aggregator.addFrame(totalMs = 40f)

        assertEquals(10f, aggregator.metrics.value.phases.total.currentMs, TOLERANCE)
        assertEquals(40f, aggregator.liveMetrics.phases.total.currentMs, TOLERANCE)

        aggregator.setFrozen(false)

        assertEquals(40f, aggregator.metrics.value.phases.total.currentMs, TOLERANCE)
    }

    @Test
    fun `a frame under budget has a negative overrun`() {
        aggregator.startCollecting()
        aggregator.addFrame(totalMs = 10f, deadlineNs = DEADLINE_60HZ_NS)

        val overrun = aggregator.metrics.value.phases.overrun
        assertEquals(-6.667f, overrun.currentMs, TOLERANCE)
        assertEquals(-6.667f, overrun.peakMs ?: 0f, TOLERANCE)
    }

    @Test
    fun `dropped reports alone do not publish again`() {
        aggregator.startCollecting()
        aggregator.addFrame(totalMs = 10f)
        advance(PAST_FPS_WINDOW_MS)
        aggregator.onTick()

        aggregator.addDroppedReports(screen = aggregator.screenName, count = 3)
        advance(PAST_FPS_WINDOW_MS)
        aggregator.onTick()

        assertEquals(0, aggregator.metrics.value.session.droppedReports, "a drained tick published without a frame")
    }

    @Test
    fun `publishing stops when idle and resumes with a frame`() {
        aggregator.startCollecting()
        aggregator.addFrame(totalMs = 10f)
        advance(PAST_FPS_WINDOW_MS)
        aggregator.onTick()
        assertEquals(0, aggregator.metrics.value.window.fps)

        aggregator.addFrame(totalMs = 10f)
        advancePastThrottle()
        aggregator.onTick()
        assertEquals(1, aggregator.metrics.value.window.fps)
    }

    @Test
    fun `dropped reports count for the session and the screen`() {
        aggregator.startCollecting()
        aggregator.addDroppedReports(screen = aggregator.screenName, count = 2)
        aggregator.addFrame(totalMs = 10f)

        assertEquals(2, aggregator.sessionStats().droppedReports)
        assertEquals(2, aggregator.screenStats().droppedReports)
    }

    @Test
    fun `restarting a screen returns its stats and starts empty`() {
        aggregator.startCollecting()
        aggregator.addFrame(totalMs = 10f)
        advancePastThrottle()
        aggregator.addFrame(totalMs = 40f)

        val ended = aggregator.restartScreen()

        assertEquals(2, ended.frames)
        assertEquals(0, aggregator.screenStats().frames)
        assertEquals(2, aggregator.sessionStats().frames)
    }

    @Test
    fun `a new screen starts with the current thermal level`() {
        aggregator.startCollecting()
        aggregator.addThermalLevel(ThermalLevel.SEVERE)
        aggregator.addFrame(totalMs = 10f)

        aggregator.restartScreen()
        assertTrue(hasThermalIssue(aggregator.screenStats()))

        aggregator.addThermalLevel(ThermalLevel.NONE)
        aggregator.restartScreen()
        assertFalse(hasThermalIssue(aggregator.screenStats()))
        assertTrue(hasThermalIssue(aggregator.sessionStats()))
    }

    @Test
    fun `a mark starts with the current thermal level`() {
        aggregator.startCollecting()
        aggregator.addThermalLevel(ThermalLevel.SEVERE)

        aggregator.beginMark("scroll")
        aggregator.addFrame(totalMs = 10f)
        assertTrue(hasThermalIssue(assertNotNull(aggregator.endMark())))

        aggregator.addThermalLevel(ThermalLevel.NONE)
        aggregator.beginMark("scroll")
        advancePastThrottle()
        aggregator.addFrame(totalMs = 10f)
        assertFalse(hasThermalIssue(assertNotNull(aggregator.endMark())))
    }

    @Test
    fun `the thermal level is forgotten when collection stops`() {
        aggregator.startCollecting()
        aggregator.addThermalLevel(ThermalLevel.SEVERE)
        aggregator.stopCollecting()

        aggregator.startCollecting()

        assertFalse(hasThermalIssue(aggregator.screenStats()))
    }

    @Test
    fun `a reset keeps the current thermal level and battery`() {
        aggregator.startCollecting()
        aggregator.addThermalLevel(ThermalLevel.SEVERE)
        aggregator.addBattery(BatterySample(powerSaveMode = true, levelPercent = 10))

        aggregator.reset()

        val issues = aggregator.sessionStats().confidence.issues
        assertTrue(issues.any { it is ConfidenceIssue.ThermalThrottling })
        assertTrue(issues.any { it is ConfidenceIssue.LowBattery })
    }

    @Test
    fun `an export does not wait for the throttle`() {
        aggregator.startCollecting()
        aggregator.addFrame(totalMs = 10f)
        aggregator.addFrame(totalMs = 40f)
        assertEquals(10f, aggregator.metrics.value.phases.total.currentMs, TOLERANCE)

        assertEquals(40f, aggregator.refreshMetricsIgnoringThrottle().phases.total.currentMs, TOLERANCE)
    }

    @Test
    fun `worst frames survive a screen change but not a reset`() {
        aggregator.startCollecting()
        aggregator.addFrame(totalMs = 10f)
        aggregator.restartScreen()
        advancePastThrottle()
        aggregator.addFrame(totalMs = 800f)

        assertEquals(listOf(800f, 10f), aggregator.worstFrames().map { it.totalMs })

        aggregator.reset()
        assertEquals(emptyList(), aggregator.worstFrames())
    }

    @Test
    fun `a mark counts only its own frames`() {
        aggregator.startCollecting()
        aggregator.addFrame(totalMs = 10f)

        aggregator.beginMark("scroll")
        advancePastThrottle()
        aggregator.addFrame(totalMs = 40f)
        advancePastThrottle()
        aggregator.addFrame(totalMs = 40f)

        val stats = assertNotNull(aggregator.endMark())
        assertEquals(2, stats.frames)
        assertEquals(100f, stats.jankPercent, TOLERANCE)
        assertEquals(3, aggregator.sessionStats().frames)
    }

    @Test
    fun `starting a mark again starts it over`() {
        aggregator.startCollecting()
        aggregator.beginMark("scroll")
        aggregator.addFrame(totalMs = 10f)

        aggregator.beginMark("scroll")
        advancePastThrottle()
        aggregator.addFrame(totalMs = 10f)

        assertEquals(1, assertNotNull(aggregator.endMark()).frames)
    }

    @Test
    fun `resizing clears the window but not the session`() {
        aggregator.startCollecting()
        aggregator.addFrame(totalMs = 10f)
        advancePastThrottle()
        aggregator.addFrame(totalMs = 12f)

        aggregator.updateConfig(FrameHudConfig(metricsSampleWindowFrames = 4))
        advancePastThrottle()
        aggregator.addFrame(totalMs = 14f)

        assertEquals(1, aggregator.metrics.value.window.frames.size)
        assertEquals(3, aggregator.sessionStats().frames)
    }

    @Test
    fun `an idle screen keeps the live session time running`() {
        aggregator.startCollecting()
        aggregator.addFrame(totalMs = 10f)
        advance(PAST_FPS_WINDOW_MS)
        aggregator.onTick()
        val drained = aggregator.liveMetrics.session.durationMs

        advance(PAST_FPS_WINDOW_MS)
        aggregator.onTick()

        assertEquals(drained + PAST_FPS_WINDOW_MS, aggregator.liveMetrics.session.durationMs)
        assertEquals(drained, aggregator.metrics.value.session.durationMs, "a still screen published again")
    }

    @Test
    fun `a new screen starts the window over and keeps the peaks`() {
        aggregator.startCollecting("Home")
        aggregator.addFrame(totalMs = 40f)

        aggregator.restartScreen("Checkout")

        val metrics = aggregator.liveMetrics
        assertEquals(0, metrics.window.frames.size)
        assertEquals(0f, metrics.window.jankPercent, TOLERANCE)
        assertEquals(40f, metrics.phases.total.peakMs ?: 0f, TOLERANCE)
    }

    @Test
    fun `resizing keeps the peaks`() {
        aggregator.startCollecting()
        aggregator.addFrame(totalMs = 40f)

        aggregator.updateConfig(FrameHudConfig(metricsSampleWindowFrames = 4))

        assertEquals(40f, aggregator.metrics.value.phases.total.peakMs ?: 0f, TOLERANCE)
    }

    @Test
    fun `resizing publishes the empty window`() {
        aggregator.startCollecting()
        aggregator.addFrame(totalMs = 10f)

        aggregator.updateConfig(FrameHudConfig(metricsSampleWindowFrames = 4))

        assertEquals(0, aggregator.metrics.value.window.frames.size)
        assertEquals(0, aggregator.metrics.value.window.fps)
    }

    @Test
    fun `a reset clears everything`() {
        aggregator.startCollecting()
        aggregator.addFrame(totalMs = 40f)

        aggregator.reset()

        assertEquals(PerformanceMetrics.EMPTY, aggregator.metrics.value)
        assertEquals(0, aggregator.sessionStats().frames)
        assertNull(aggregator.metrics.value.phases.total.peakMs)
    }

    @Test
    fun `a reset keeps the display and its budget`() {
        aggregator.startCollecting()
        aggregator.addFrame(totalMs = 10f, refreshRateHz = 120f)

        aggregator.reset()

        val metrics = aggregator.metrics.value
        assertEquals(120f, metrics.display.refreshRateHz, TOLERANCE)
        assertEquals(metrics.display.frameBudgetMs, metrics.window.frameBudgetMs, TOLERANCE)
    }

    @Test
    fun `a second visit adds to the same screen`() {
        aggregator.startCollecting("Home")
        aggregator.addFrame(totalMs = 10f)
        aggregator.restartScreen("Checkout")
        aggregator.addFrame(totalMs = 10f)
        aggregator.restartScreen("Home")
        aggregator.addFrame(totalMs = 10f)

        assertEquals(2, aggregator.interval(IntervalId.Screen("Home")).frames)
        assertEquals(1, aggregator.interval(IntervalId.Screen("Checkout")).frames)
        assertEquals(3, aggregator.interval(IntervalId.Session).frames)
    }

    @Test
    fun `a jank streak ends with the visit`() {
        aggregator.startCollecting("Home")
        aggregator.addFrame(totalMs = 40f)
        aggregator.restartScreen("Checkout")
        aggregator.addFrame(totalMs = 10f)
        aggregator.restartScreen("Home")
        aggregator.addFrame(totalMs = 40f)

        assertEquals(1, aggregator.interval(IntervalId.Screen("Home")).maxJankStreak)
    }

    @Test
    fun `a repeated mark adds to the same interval`() {
        aggregator.startCollecting("Home")
        aggregator.beginMark("scroll")
        aggregator.addFrame(totalMs = 10f)
        aggregator.endMark()
        aggregator.addFrame(totalMs = 10f)
        aggregator.beginMark("scroll")
        aggregator.addFrame(totalMs = 10f)

        assertEquals(2, aggregator.interval(IntervalId.Mark("scroll")).frames)
    }

    @Test
    fun `a dialog frame counts for the dialog and the session`() {
        aggregator.startCollecting("Home")
        aggregator.beginWindow("promo")
        aggregator.addFrame(totalMs = 10f)
        aggregator.addFrame(totalMs = 40f, screen = "promo")

        assertEquals(1, aggregator.interval(IntervalId.Screen("Home")).frames)
        assertEquals(1, aggregator.interval(IntervalId.Screen("promo")).frames)
        assertEquals(2, aggregator.interval(IntervalId.Session).frames)
        assertEquals(1, aggregator.screenStats().frames)
    }

    @Test
    fun `a dialog frame stays out of the incident`() {
        aggregator.startCollecting("Home")
        aggregator.beginWindow("promo")
        aggregator.addFrame(totalMs = 10f)
        aggregator.armIncident(
            trigger = FrameHudEvent.FrozenFrames.of(count = 1, screen = "Home", mark = null),
            readings = IncidentReadings(
                memory = MemoryStats.EMPTY,
                thermal = ThermalStats.EMPTY,
                process = ProcessStats.EMPTY,
                battery = BatterySample.UNKNOWN,
                counters = emptyList(),
                mainThreadBlock = MainThreadBlock.NONE,
            ),
        )
        aggregator.addFrame(totalMs = 400f, screen = "promo")
        aggregator.addFrame(totalMs = 20f)

        val frames = aggregator.incidents().single().worst.frames
        assertContentEquals(listOf(10f, 20f), List(frames.size) { frames.totalMsAt(it) })
    }

    @Test
    fun `a dialog frame stays out of the rolling window`() {
        aggregator.startCollecting("Home")
        aggregator.beginWindow("promo")
        aggregator.addFrame(totalMs = 10f)
        aggregator.addFrame(totalMs = 400f, screen = "promo")
        advancePastThrottle()
        aggregator.addFrame(totalMs = 10f)

        assertEquals(2, aggregator.metrics.value.window.frames.size)
        assertEquals(10f, aggregator.metrics.value.window.worstFrameMs, TOLERANCE)
    }

    @Test
    fun `a dialog frame stays out of the mark`() {
        aggregator.startCollecting("Home")
        aggregator.beginWindow("promo")
        aggregator.beginMark("scroll")
        aggregator.addFrame(totalMs = 10f)
        aggregator.addFrame(totalMs = 10f, screen = "promo")

        assertEquals(1, aggregator.interval(IntervalId.Mark("scroll")).frames)
    }

    @Test
    fun `a dialog counts only its own time`() {
        aggregator.startCollecting("Home")
        advance(100)
        aggregator.beginWindow("promo")
        advance(400)
        aggregator.addFrame(totalMs = 10f, screen = "promo")
        aggregator.endWindow("promo")
        advance(100)

        assertEquals(400L, aggregator.interval(IntervalId.Screen("promo")).durationMs)
        assertEquals(600L, aggregator.interval(IntervalId.Screen("Home")).durationMs)
    }

    @Test
    fun `a dialog drawing while the session is paused is not counted`() {
        aggregator.startCollecting("Home")
        aggregator.beginWindow("promo")
        aggregator.stopCollecting()

        aggregator.addFrame(totalMs = 40f, screen = "promo")

        assertEquals(0, aggregator.interval(IntervalId.Session).frames)
        assertEquals(0, aggregator.interval(IntervalId.Screen("promo")).frames)
    }

    @Test
    fun `a paused screen takes no frame of a dialog of the same name`() {
        aggregator.startCollecting("Home")
        aggregator.beginWindow("Home")
        aggregator.stopCollecting()

        aggregator.addFrame(totalMs = 800f, screen = "Home")

        assertEquals(0, aggregator.frozenFramesInFocus)
        assertEquals(emptyList(), aggregator.worstFrames())
        assertEquals(0, aggregator.refreshMetricsIgnoringThrottle().window.frames.size)
    }

    @Test
    fun `a forgotten window keeps its frames and stops counting`() {
        aggregator.startCollecting("Home")
        aggregator.beginWindow("promo")
        aggregator.addFrame(totalMs = 10f, screen = "promo")
        aggregator.endWindow("promo")
        aggregator.addFrame(totalMs = 10f, screen = "promo")

        assertEquals(1, aggregator.interval(IntervalId.Screen("promo")).frames)
        assertEquals(2, aggregator.interval(IntervalId.Session).frames)
    }

    @Test
    fun `a dialog does not count time in the background`() {
        aggregator.startCollecting("Home")
        aggregator.beginWindow("promo")
        aggregator.addFrame(totalMs = 10f, screen = "promo")
        aggregator.stopCollecting()
        advance(1_000)
        aggregator.startCollecting("Home")
        aggregator.addFrame(totalMs = 10f, screen = "promo")

        assertEquals(2, aggregator.interval(IntervalId.Screen("promo")).frames)
        assertEquals(0L, aggregator.interval(IntervalId.Screen("promo")).durationMs)
    }

    @Test
    fun `a reset keeps collecting the current screen`() {
        aggregator.startCollecting("Home")
        aggregator.addFrame(totalMs = 10f)
        aggregator.restartScreen("Checkout")
        aggregator.addFrame(totalMs = 10f)

        aggregator.reset()
        aggregator.addFrame(totalMs = 10f)

        assertEquals(listOf(IntervalId.Session, IntervalId.Screen("Checkout")), aggregator.intervals().map { it.id })
        assertEquals(1, aggregator.interval(IntervalId.Screen("Checkout")).frames)
    }

    @Test
    fun `an unnamed screen has no interval`() {
        aggregator.startCollecting()
        aggregator.addFrame(totalMs = 10f)

        assertEquals(listOf(IntervalId.Session), aggregator.intervals().map { it.id })
    }

    @Test
    fun `the interval budget comes from the deadline`() {
        aggregator.startCollecting("Home")
        aggregator.addFrame(totalMs = 5f, deadlineNs = DEADLINE_60HZ_NS / 2, refreshRateHz = UNKNOWN_REFRESH_RATE_HZ)

        assertEquals(8.33f, assertNotNull(aggregator.intervals().first { it.id == IntervalId.Session }.frameBudgetMs), 0.01f)
    }

    @Test
    fun `an interval reports its main budget`() {
        aggregator.startCollecting("Home")
        aggregator.addFrame(totalMs = 10f, refreshRateHz = 60f)
        aggregator.restartScreen("Checkout")
        aggregator.addFrame(totalMs = 10f, refreshRateHz = 120f)

        val budgets = aggregator.intervals().associate { it.id to it.frameBudgetMs }
        assertEquals(16.67f, assertNotNull(budgets[IntervalId.Screen("Home")]), 0.01f)
        assertEquals(8.33f, assertNotNull(budgets[IntervalId.Screen("Checkout")]), 0.01f)
        assertNull(budgets[IntervalId.Session])
    }

    @Test
    fun `a screen budget does not affect the session`() {
        val aggregator = aggregatorBudgeting(IntervalId.Screen("Home") to 8f)
        aggregator.startCollecting("Home")
        aggregator.addFrame(totalMs = 10f)

        val home = aggregator.interval(IntervalId.Screen("Home"))
        assertEquals(100f, home.jankPercent, TOLERANCE)
        assertEquals(2f, home.lostTimeMs, TOLERANCE)
        assertEquals(0f, aggregator.interval(IntervalId.Session).jankPercent, TOLERANCE)
    }

    @Test
    fun `a refresh rate change taints only what the display judged`() {
        val aggregator = aggregatorBudgeting(IntervalId.Screen("Home") to 8f)
        aggregator.startCollecting("Home")
        aggregator.addFrame(totalMs = 5f, refreshRateHz = 60f)
        aggregator.addFrame(totalMs = 5f, refreshRateHz = 120f)

        fun changedRates(id: IntervalId) =
            aggregator.interval(id).confidence.issues.filterIsInstance<ConfidenceIssue.RefreshRateChanged>()
        assertEquals(setOf(60, 120), changedRates(IntervalId.Session).single().ratesHz)
        assertTrue(changedRates(IntervalId.Screen("Home")).isEmpty())
    }

    @Test
    fun `the rolling window uses the screen budget`() {
        val aggregator = aggregatorBudgeting(IntervalId.Screen("Home") to 8f)
        aggregator.startCollecting("Home")
        aggregator.addFrame(totalMs = 10f)

        val window = aggregator.metrics.value.window
        assertEquals(8f, window.frameBudgetMs, TOLERANCE)
        assertEquals(100f, window.jankPercent, TOLERANCE)
    }

    @Test
    fun `a mark budget wins over the screen budget`() {
        val aggregator = aggregatorBudgeting(IntervalId.Screen("Home") to 20f, IntervalId.Mark("scroll") to 8f)
        aggregator.startCollecting("Home")
        aggregator.beginMark("scroll")
        aggregator.addFrame(totalMs = 10f)

        assertEquals(100f, aggregator.interval(IntervalId.Mark("scroll")).jankPercent, TOLERANCE)
        assertEquals(0f, aggregator.interval(IntervalId.Screen("Home")).jankPercent, TOLERANCE)
        assertEquals(8f, aggregator.metrics.value.window.frameBudgetMs, TOLERANCE)
    }

    @Test
    fun `the window budget changes with the next frame`() {
        val aggregator = aggregatorBudgeting(IntervalId.Screen("Home") to 20f, IntervalId.Mark("scroll") to 8f)
        aggregator.startCollecting("Home")
        aggregator.beginMark("scroll")
        aggregator.addFrame(totalMs = 10f)
        aggregator.endMark()

        assertEquals(8f, aggregator.refreshMetricsIgnoringThrottle().window.frameBudgetMs, TOLERANCE)

        advancePastThrottle()
        aggregator.addFrame(totalMs = 10f)

        assertEquals(20f, aggregator.metrics.value.window.frameBudgetMs, TOLERANCE)
    }

    @Test
    fun `a new budget applies to the next frames`() {
        aggregator.startCollecting("Home")
        aggregator.addFrame(totalMs = 10f)
        aggregator.updateConfig(FrameHudConfig(frameBudgetsMs = mapOf(IntervalId.Screen("Home") to 8f)))
        advancePastThrottle()
        aggregator.addFrame(totalMs = 10f)

        assertEquals(50f, aggregator.interval(IntervalId.Screen("Home")).jankPercent, TOLERANCE)
        assertNull(aggregator.intervals().first { it.id == IntervalId.Screen("Home") }.frameBudgetMs)
        assertEquals(8f, aggregator.metrics.value.window.frameBudgetMs, TOLERANCE)
    }

    @Test
    fun `a screen without a budget uses the session budget`() {
        val aggregator = aggregatorBudgeting(IntervalId.Session to 8f)
        aggregator.startCollecting("Home")
        aggregator.addFrame(totalMs = 10f)

        assertEquals(100f, aggregator.interval(IntervalId.Session).jankPercent, TOLERANCE)
        assertEquals(100f, aggregator.interval(IntervalId.Screen("Home")).jankPercent, TOLERANCE)
    }

    @Test
    fun `a mark without a budget uses the screen budget`() {
        val aggregator = aggregatorBudgeting(IntervalId.Screen("Home") to 8f)
        aggregator.startCollecting("Home")
        aggregator.beginMark("scroll")
        aggregator.addFrame(totalMs = 10f)

        assertEquals(100f, aggregator.interval(IntervalId.Mark("scroll")).jankPercent, TOLERANCE)
        assertEquals(8f, aggregator.intervals().first { it.id == IntervalId.Mark("scroll") }.frameBudgetMs)
    }

    @Test
    fun `a mark with two budgets reports none`() {
        val aggregator = aggregatorBudgeting(IntervalId.Screen("Home") to 8f)
        aggregator.startCollecting("Home")
        aggregator.beginMark("scroll")
        aggregator.addFrame(totalMs = 5f)
        aggregator.endMark()
        aggregator.restartScreen("Checkout")
        aggregator.beginMark("scroll")
        aggregator.addFrame(totalMs = 5f)

        assertNull(aggregator.intervals().first { it.id == IntervalId.Mark("scroll") }.frameBudgetMs)
    }

    @Test
    fun `a reset keeps the screen budget`() {
        val aggregator = aggregatorBudgeting(IntervalId.Screen("Home") to 8f)
        aggregator.startCollecting("Home")
        aggregator.addFrame(totalMs = 10f)

        aggregator.reset()

        assertEquals(8f, aggregator.metrics.value.window.frameBudgetMs, TOLERANCE)
        assertEquals(0, aggregator.metrics.value.window.frames.size)
    }

    @Test
    fun `screens over the limit are dropped`() {
        aggregator.startCollecting("Home")
        repeat(40) { index ->
            aggregator.restartScreen("screen-$index")
            aggregator.addFrame(totalMs = 10f)
        }

        val screens = aggregator.intervals().filter { it.id is IntervalId.Screen }
        assertEquals(32, screens.size)
        assertEquals(40, aggregator.interval(IntervalId.Session).frames)
    }

    @Test
    fun `a reset tracks a screen dropped by the limit`() {
        aggregator.startCollecting("Home")
        repeat(32) { index -> aggregator.restartScreen("screen-$index") }

        aggregator.reset()
        aggregator.addFrame(totalMs = 10f)

        assertEquals(1, aggregator.interval(IntervalId.Screen("screen-31")).frames)
    }

    @Test
    fun `a reset does not start a stopped interval`() {
        aggregator.startCollecting("Home")
        aggregator.addFrame(totalMs = 10f)
        aggregator.stopCollecting()

        aggregator.reset()
        advance(1_000)

        assertEquals(0L, aggregator.interval(IntervalId.Screen("Home")).durationMs)
    }

    private fun aggregatorBudgeting(vararg budgets: Pair<IntervalId, Float>) =
        FrameAggregator(FrameHudConfig(frameBudgetsMs = budgets.toMap()), clock, isEmulator = false)

    private fun FrameAggregator.interval(id: IntervalId): IntervalStats =
        assertNotNull(intervals().firstOrNull { it.id == id }, "no interval for $id").stats

    private fun hasThermalIssue(stats: IntervalStats): Boolean = stats.confidence.issues.any { it is ConfidenceIssue.ThermalThrottling }

    private fun FrameAggregator.startCollecting(label: String? = null) = startCollecting(label, atNs = clock.nanos)

    private fun FrameAggregator.stopCollecting() = stopCollecting(atNs = clock.nanos)

    private fun FrameAggregator.restartScreen(label: String? = null): IntervalStats {
        val left = screenName
        val ended = restartScreen(label, atNs = clock.nanos)
        if (left != label) endWindow(left, atNs = clock.nanos)
        return ended
    }

    private fun FrameAggregator.beginWindow(screen: String) = beginWindow(screen, atNs = clock.nanos)

    private fun FrameAggregator.endWindow(screen: String) = endWindow(screen, atNs = clock.nanos)

    private fun FrameAggregator.beginMark(name: String) = beginMark(name, atNs = clock.nanos)

    private fun FrameAggregator.endMark() = endMark(atNs = clock.nanos)

    private fun FrameAggregator.sessionStats() = sessionStats(atNs = clock.nanos)

    private fun FrameAggregator.screenStats() = screenStats(atNs = clock.nanos)

    private fun FrameAggregator.intervals() = intervals(atNs = clock.nanos)

    private fun FrameAggregator.reset() = reset(atNs = clock.nanos)

    private fun advancePastThrottle() {
        clock.elapsedMs += FrameHudConfig.DEFAULT_METRICS_THROTTLE_INTERVAL_MS
    }

    private fun advance(millis: Long) {
        clock.elapsedMs += millis
        clock.nanos += millis * NS_PER_MS_LONG
    }

    private fun FrameAggregator.addFrame(
        totalMs: Float,
        screen: String? = screenName,
        deadlineNs: Long = NO_DEADLINE_NS,
        refreshRateHz: Float = 60f,
    ) {
        addFrame(
            screen = screen,
            durationsMs = phaseDurationsMs(totalMs),
            deadlineNs = deadlineNs,
            frameEndNs = clock.nanos,
            refreshRateHz = refreshRateHz,
        )
    }

    private companion object {
        const val FIRST_SAMPLE_TIME_MS = FrameHudConfig.DEFAULT_METRICS_THROTTLE_INTERVAL_MS
        const val DEADLINE_60HZ_NS = 16_666_666L
        const val TOLERANCE = 0.001f

        const val PAST_FPS_WINDOW_MS = 1_500L
    }
}
