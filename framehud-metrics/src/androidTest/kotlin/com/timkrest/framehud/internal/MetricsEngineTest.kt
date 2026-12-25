// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.internal

import android.app.Activity
import android.app.Application
import android.app.Dialog
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Choreographer
import android.view.Window
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.timkrest.framehud.CounterReading
import com.timkrest.framehud.FrameHudConfig
import com.timkrest.framehud.FrameHudEvent
import com.timkrest.framehud.FrameHudEventListener
import com.timkrest.framehud.IntervalId
import com.timkrest.framehud.shared.AWAIT_TIMEOUT_MS
import com.timkrest.framehud.shared.BlankActivity
import com.timkrest.framehud.shared.await
import com.timkrest.framehud.shared.awaitFrames
import com.timkrest.framehud.shared.awaitUntil
import com.timkrest.framehud.shared.drawFrames
import com.timkrest.framehud.shared.pollFor
import com.timkrest.framehud.shared.postFrames
import com.timkrest.framehud.shared.runOnMain
import kotlinx.coroutines.flow.first
import org.junit.After
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@RunWith(AndroidJUnit4::class)
class MetricsEngineTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()

    private val events = CopyOnWriteArrayList<FrameHudEvent>()

    private val deliveryThreads = CopyOnWriteArrayList<String>()

    private var config = FrameHudConfig(
        eventListeners = listOf(
            FrameHudEventListener {
                deliveryThreads += Thread.currentThread().name
                events += it
            },
        ),
    )

    private val eventThread = EventThread()

    private val engine = MetricsEngine(config = { config }, eventDelivery = eventThread)

    @After
    fun stopEngine() {
        runOnMain { engine.stop() }
    }

    @Test
    fun thereAreNoStatsBeforeStart() {
        assertNull(await { engine.sessionStats() }, "an engine that never started answered")
    }

    @Test
    fun statsStayReadableAfterStop() {
        runOnMain { engine.start(context) }
        assertNotNull(await { engine.sessionStats() }, "nothing was collecting")

        runOnMain { engine.stop() }

        assertNotNull(await { engine.sessionStats() }, "the aggregates went away with the last activity")
    }

    @Test
    fun aMarkSetBeforeTheFirstScreenIsKept() {
        runOnMain { engine.setMark(MARK) }
        runOnMain { engine.unbindWindow() }
        runOnMain { engine.start(context) }
        runOnMain { engine.setMark(null) }
        awaitEvents()

        val ended = assertIs<FrameHudEvent.MarkEnded>(events.single())
        assertEquals(MARK, ended.mark)
    }

    @Test
    fun settingTheSameMarkChangesNothing() {
        runOnMain { engine.start(context) }
        runOnMain { engine.setMark(MARK) }
        runOnMain { engine.setMark(MARK) }
        awaitEvents()

        assertTrue(events.isEmpty(), "the interval was cut in two: $events")
    }

    @Test
    fun aMarkEndedBeforeStartIsReported() {
        runOnMain { engine.setMark(MARK) }
        runOnMain { engine.setMark(null) }
        awaitEvents()

        assertIs<FrameHudEvent.MarkEnded>(events.single())
        assertEquals(listOf(EventThread.EVENT_THREAD_NAME), deliveryThreads.distinct())
    }

    @Test
    fun aListenerThatBlocksDoesNotHoldTheMeasuring() {
        val released = CountDownLatch(1)
        config = config.copy(eventListeners = listOf(FrameHudEventListener { released.await() }))
        try {
            runOnMain { engine.start(context) }
            runOnMain { engine.setMark(MARK) }
            runOnMain { engine.setMark(null) }

            assertNotNull(await { engine.sessionStats() }, "the metrics thread waits for a listener")
        } finally {
            released.countDown()
        }
    }

    @Test
    fun aGoneScreenNamesTheExportButNotNewMarks() {
        runOnMain { engine.start(context) }
        ActivityScenario.launch(BlankActivity::class.java).use { scenario ->
            scenario.onActivity { engine.bindWindow(it.window, screen = SCREEN, start = null) }
            runOnMain { engine.unbindWindow() }
        }
        runOnMain { engine.setMark(MARK) }
        runOnMain { engine.setMark(null) }
        awaitEvents()

        val export = assertNotNull(await { engine.exportStats() }, "the metrics thread never answered")
        assertEquals(SCREEN, export.screenName, "the export lost the name of the screen its numbers came from")
        val ended = events.filterIsInstance<FrameHudEvent.MarkEnded>().single()
        assertNull(ended.screen, "the mark was named after a screen that was already gone")
    }

    @Test
    fun aNamedScreenEndsWithItsWindow() {
        runOnMain { engine.start(context) }
        ActivityScenario.launch(BlankActivity::class.java).use { scenario ->
            runOnMain { engine.setScreen(SCREEN) }
            scenario.onActivity { engine.bindWindow(it.window, screen = "BlankActivity", start = null) }
            runOnMain { engine.unbindWindow() }
        }
        runOnMain { engine.setMark(MARK) }
        runOnMain { engine.setMark(null) }
        awaitEvents()

        val ended = events.filterIsInstance<FrameHudEvent.MarkEnded>().single()
        assertNull(ended.screen, "a screen the app named outlived the window it was named for")
        assertEquals(SCREEN, engine.screenOverride, "the name the app set has to hold until it sets another")
    }

    @Test
    fun aDialogIsMeasuredAsItsOwnScreen() {
        runOnMain { engine.start(context) }
        ActivityScenario.launch(BlankActivity::class.java).use { scenario ->
            scenario.onActivity { engine.bindWindow(it.window, screen = SCREEN, start = null) }
            lateinit var dialog: Dialog
            lateinit var drawn: CountDownLatch
            scenario.onActivity { activity ->
                dialog = Dialog(activity).apply { show() }
                val window = assertNotNull(dialog.window, "the dialog has no window to measure")
                engine.measureWindow(window, WINDOW)
                drawn = window.postFrames(DRAWN_FRAMES)
            }
            awaitFrames(drawn, DRAWN_FRAMES)
            awaitMetricsThread()
            val intervals = assertNotNull(await { engine.intervals() }, "the metrics thread never answered")
            runOnMain { dialog.dismiss() }

            val measured = assertNotNull(
                intervals.firstOrNull { it.id == IntervalId.Screen(WINDOW) },
                "the window the app handed over is missing from $intervals",
            )
            assertTrue(measured.stats.frames > 0, "the window the app handed over drew nothing FrameHud saw")
        }
    }

    @Test
    fun aForgottenWindowStopsCounting() {
        runOnMain { engine.start(context) }
        ActivityScenario.launch(BlankActivity::class.java).use { scenario ->
            scenario.onActivity { engine.bindWindow(it.window, screen = SCREEN, start = null) }
            lateinit var window: Window
            lateinit var dialog: Dialog
            lateinit var drawn: CountDownLatch
            scenario.onActivity { activity ->
                dialog = Dialog(activity).apply { show() }
                window = assertNotNull(dialog.window, "the dialog has no window to measure")
                engine.measureWindow(window, WINDOW)
                drawn = window.postFrames(DRAWN_FRAMES)
            }
            awaitFrames(drawn, DRAWN_FRAMES)
            runOnMain { engine.forgetWindow(window) }
            awaitMetricsThread()
            val measured = framesOn(IntervalId.Screen(WINDOW))
            assertTrue(measured > 0, "the window the app handed over drew nothing FrameHud saw")

            scenario.onActivity { drawn = window.postFrames(DRAWN_FRAMES) }
            awaitFrames(drawn, DRAWN_FRAMES)
            awaitMetricsThread()
            runOnMain { dialog.dismiss() }

            assertEquals(measured, framesOn(IntervalId.Screen(WINDOW)), "a window the app took back kept counting")
        }
    }

    @Test
    fun aHandedOverWindowTakesANewName() {
        runOnMain { engine.start(context) }
        ActivityScenario.launch(BlankActivity::class.java).use { scenario ->
            scenario.onActivity { engine.bindWindow(it.window, screen = SCREEN, start = null) }
            lateinit var dialog: Dialog
            lateinit var drawn: CountDownLatch
            scenario.onActivity { activity ->
                dialog = Dialog(activity).apply { show() }
                val window = assertNotNull(dialog.window, "the dialog has no window to measure")
                engine.measureWindow(window, WINDOW)
                engine.measureWindow(window, NEXT_SCREEN)
                drawn = window.postFrames(DRAWN_FRAMES)
            }
            awaitFrames(drawn, DRAWN_FRAMES)
            awaitMetricsThread()
            runOnMain { dialog.dismiss() }

            assertTrue(framesOn(IntervalId.Screen(NEXT_SCREEN)) > 0, "the window kept the name it had first")
        }
    }

    @Test
    fun aCounterValueReachesTheReadings() {
        engine.counter(COUNTER).set(7)
        runOnMain { engine.start(context) }
        ActivityScenario.launch(BlankActivity::class.java).use { scenario ->
            scenario.onActivity { engine.bindWindow(it.window, screen = SCREEN, start = null) }

            val readings = await { engine.counters.first { it.isNotEmpty() } }

            runOnMain { engine.unbindWindow() }
            assertEquals(listOf(CounterReading.of(COUNTER, value = 7, peakSinceReset = 7)), readings)
        }
    }

    @Test
    fun noThreadRunsBeforeStart() {
        val runningBefore = metricsThreads()
        engine.reset()
        runOnMain { engine.applyConfig(config) }

        assertEquals(runningBefore, metricsThreads(), "a metrics thread was started before the panel")

        runOnMain { engine.start(context) }
        awaitMetricsThread()

        assertEquals(runningBefore + 1, metricsThreads(), "the engine is running more than one metrics thread")
    }

    private fun metricsThreads(): Int = threadsNamed(MetricsSampler.METRICS_THREAD_NAME)

    @Test
    fun aSlowFrameDrawnRightBeforeARenameCountsOnTheOldScreen() {
        assumeFrameReportsCarryTheirTime()
        launchOnScreen { scenario ->
            scenario.rightAfterAFrozenFrame { engine.setScreen(NEXT_SCREEN) }

            assertEquals(1, frozenFramesOn(SCREEN), "the slow frame left the screen it was drawn on")
            assertEquals(0, frozenFramesOn(NEXT_SCREEN), "the slow frame moved to the next screen")
        }
    }

    @Test
    fun aSlowFrameDrawnRightBeforeTheScreenClosesIsCounted() {
        assumeFrameReportsCarryTheirTime()
        launchOnScreen { scenario ->
            scenario.rightAfterAFrozenFrame { engine.unbindWindow() }

            assertEquals(1, frozenFramesOn(SCREEN), "the last frame of the screen was lost")
        }
    }

    @Test
    fun aHandedOverWindowThatGetsFocusCountsEachFrameOnce() {
        assumeFrameReportsCarryTheirTime()
        runOnMain { engine.start(context) }
        ActivityScenario.launch(BlankActivity::class.java).use { scenario ->
            scenario.drawFrames(DRAWN_FRAMES)
            scenario.onActivity {
                engine.measureWindow(it.window, WINDOW)
                engine.bindWindow(it.window, screen = SCREEN, start = null)
            }

            scenario.rightAfterAFrozenFrame { engine.unbindWindow() }

            assertEquals(1, frozenFramesOn(SCREEN), "the window reported its frame more than once")
        }
    }

    private fun assumeFrameReportsCarryTheirTime() =
        assumeTrue("a frame report carries its time from API 26", Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)

    private fun launchOnScreen(test: (ActivityScenario<BlankActivity>) -> Unit) {
        runOnMain { engine.start(context) }
        ActivityScenario.launch(BlankActivity::class.java).use { scenario ->
            scenario.drawFrames(DRAWN_FRAMES)
            scenario.onActivity { engine.bindWindow(it.window, screen = SCREEN, start = null) }
            test(scenario)
        }
    }

    private fun ActivityScenario<BlankActivity>.rightAfterAFrozenFrame(change: (Activity) -> Unit) {
        val changed = CountDownLatch(1)
        onActivity { activity ->
            Choreographer.getInstance().postFrameCallback {
                Thread.sleep(FROZEN_MS)
                activity.window.decorView.invalidate()
                Handler(Looper.getMainLooper()).post {
                    change(activity)
                    changed.countDown()
                }
            }
        }
        assertTrue(changed.await(AWAIT_TIMEOUT_MS, TimeUnit.MILLISECONDS), "the frozen frame was never drawn")
    }

    private fun frozenFramesOn(screen: String): Int {
        val intervals = assertNotNull(await { engine.intervals() }, "the metrics thread never answered")
        return intervals.firstOrNull { it.id == IntervalId.Screen(screen) }?.stats?.frozenFrames ?: 0
    }

    @Test
    fun aNewScreenIsMeasuredAtTheRateOfItsDisplay() {
        config = config.copy(fallbackRefreshRateHz = RATE_NO_DISPLAY_HAS_HZ)
        runOnMain { engine.applyConfig(config) }
        runOnMain { engine.start(context) }
        val bindOnResume = object : Application.ActivityLifecycleCallbacks {
            override fun onActivityResumed(activity: Activity) {
                engine.bindWindow(activity.window, screen = SCREEN, start = null)
            }

            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit

            override fun onActivityStarted(activity: Activity) = Unit

            override fun onActivityPaused(activity: Activity) = Unit

            override fun onActivityStopped(activity: Activity) = Unit

            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit

            override fun onActivityDestroyed(activity: Activity) = Unit
        }
        val application = context as Application
        application.registerActivityLifecycleCallbacks(bindOnResume)
        try {
            ActivityScenario.launch(BlankActivity::class.java).use { scenario ->
                scenario.drawFrames(DRAWN_FRAMES)
                val stats = assertNotNull(await { engine.exportStats() }, "the metrics thread never answered")

                assertTrue(stats.session.frames > 0, "the screen drew nothing FrameHud saw")
                assertNotEquals(RATE_NO_DISPLAY_HAS_HZ, stats.metrics.display.refreshRateHz, "the display went unread")
            }
        } finally {
            application.unregisterActivityLifecycleCallbacks(bindOnResume)
        }
    }

    @Test
    fun aFirstFrameDisplayedBeforeItsScreenEndsIsReported() {
        displayFirstFrame(beforeItsReport = { engine.unbindWindow() }) {
            awaitEvents()

            assertFirstFrameThenScreenEnded()
        }
    }

    @Test
    fun aFirstFrameKeepsTheScreenItWasDisplayedOn() {
        val renameTheScreen = {
            engine.setContext(mapOf("variant" to "b"))
            engine.setScreen(WINDOW)
        }
        displayFirstFrame(beforeItsReport = renameTheScreen) {
            awaitUntil { events.any { it is FrameHudEvent.ScreenEnded } }

            assertFirstFrameThenScreenEnded()
            assertEquals(emptyMap(), events.filterIsInstance<FrameHudEvent.FirstFrame>().single().context)
        }
    }

    private fun assertFirstFrameThenScreenEnded() {
        val reported = events.mapNotNull { event ->
            when (event) {
                is FrameHudEvent.FirstFrame -> "first frame" to event.screen
                is FrameHudEvent.ScreenEnded -> "ended" to event.screen
                else -> null
            }
        }
        assertEquals(listOf("first frame" to SCREEN, "ended" to SCREEN), reported)
    }

    private fun displayFirstFrame(beforeItsReport: () -> Unit, afterwards: () -> Unit) {
        assumeTrue("the frame commit is reported from API 29", Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
        runOnMain { engine.start(context) }
        ActivityScenario.launch(BlankActivity::class.java).use { scenario ->
            val committed = CountDownLatch(1)
            lateinit var dialog: Dialog
            scenario.onActivity { activity ->
                dialog = Dialog(activity)
                val window = assertNotNull(dialog.window, "the dialog has no window to measure")
                engine.bindWindow(window, SCREEN, ScreenStart(System.nanoTime(), precedesCreation = true))
                engine.measureWindow(activity.window, SCREEN)
                window.decorView.viewTreeObserver.registerFrameCommitCallback { committed.countDown() }
            }
            scenario.drawFrames(DRAWN_FRAMES)
            assertTrue(awaitUntil { framesOn(IntervalId.Screen(SCREEN)) > 0 }, "the screen has no frames to end with")
            val metricsThreadReleased = CountDownLatch(1)
            engine.postRunStats { metricsThreadReleased.await(AWAIT_TIMEOUT_MS, TimeUnit.MILLISECONDS) }
            runOnMain { dialog.show() }
            assertTrue(committed.await(AWAIT_TIMEOUT_MS, TimeUnit.MILLISECONDS), "the dialog was never displayed")
            runOnMain(beforeItsReport)
            metricsThreadReleased.countDown()
            afterwards()
            runOnMain { dialog.dismiss() }
        }
    }

    private fun framesOn(id: IntervalId): Int {
        val intervals = assertNotNull(await { engine.intervals() }, "the metrics thread never answered")
        return assertNotNull(intervals.firstOrNull { it.id == id }, "$id is missing from $intervals").stats.frames
    }

    @Test
    fun anInternalFailureIsReportedOncePerCall() {
        runOnMain { engine.start(context) }

        engine.onInternalFailure(FAILED_AT, NoSuchMethodError())
        engine.onInternalFailure(FAILED_AT, NoSuchMethodError())
        engine.onInternalFailure(FAILED_AT_ANOTHER_CALL, IllegalStateException())
        awaitEvents()

        val failures = events.filterIsInstance<FrameHudEvent.InternalFailure>()
        assertEquals(listOf(FAILED_AT, FAILED_AT_ANOTHER_CALL), failures.map { it.what })
    }

    @Test
    fun aResetReportsTheFailureAgain() {
        runOnMain { engine.start(context) }
        engine.onInternalFailure(FAILED_AT, NoSuchMethodError())
        awaitEvents()

        engine.reset()
        engine.onInternalFailure(FAILED_AT, NoSuchMethodError())
        awaitEvents()

        assertEquals(2, events.filterIsInstance<FrameHudEvent.InternalFailure>().size, "$events")
    }

    @Test
    fun aFrozenFrameKeepsItsScreenAfterARename() {
        val frozen = frozenFrameReportedAfter { engine.setScreen(NEXT_SCREEN) }

        assertEquals(SCREEN, frozen.screen)
    }

    @Test
    fun aFrozenFrameKeepsItsScreenAfterItCloses() {
        val frozen = frozenFrameReportedAfter { activity ->
            engine.unbindWindow()
            engine.bindWindow(activity.window, screen = NEXT_SCREEN, start = null)
        }

        assertEquals(SCREEN, frozen.screen)
    }

    @Test
    fun aFrozenFrameKeepsItsMark() {
        runOnMain { engine.setMark(MARK) }

        val frozen = frozenFrameReportedAfter { engine.setMark(null) }

        assertEquals(MARK, frozen.mark)
    }

    @Test
    fun aFrozenFrameKeepsItsContext() {
        runOnMain { engine.setContext(mapOf("ab" to "before")) }

        val frozen = frozenFrameReportedAfter { engine.setContext(mapOf("ab" to "after")) }

        assertEquals(mapOf("ab" to "before"), frozen.context)
    }

    private fun frozenFrameReportedAfter(change: (Activity) -> Unit): FrameHudEvent.FrozenFrames {
        lateinit var frozen: FrameHudEvent.FrozenFrames
        launchOnScreen { scenario ->
            scenario.rightAfterAFrozenFrame(change)

            frozen = assertNotNull(
                pollFor { events.filterIsInstance<FrameHudEvent.FrozenFrames>().firstOrNull() },
                "the frozen frame was not reported, got $events",
            )
        }
        return frozen
    }

    private fun awaitMetricsThread() {
        assertNotNull(await { engine.sessionStats() }, "the metrics thread never answered")
    }

    private fun awaitEvents() {
        awaitMetricsThread()
        val delivered = CountDownLatch(1)
        eventThread.execute(delivered::countDown)
        assertTrue(delivered.await(AWAIT_TIMEOUT_MS, TimeUnit.MILLISECONDS), "the event thread never answered")
    }

    private companion object {
        const val MARK = "scroll"
        const val SCREEN = "checkout"
        const val NEXT_SCREEN = "receipt"
        const val WINDOW = "checkout/promo"
        const val COUNTER = "decode queue"
        const val DRAWN_FRAMES = 20
        const val RATE_NO_DISPLAY_HAS_HZ = 13f
        const val FROZEN_MS = 800L
        const val FAILED_AT = "reading frame metrics"
        const val FAILED_AT_ANOTHER_CALL = "sampling the main thread"
    }
}
