// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.internal

import android.content.Context
import android.os.Looper
import android.view.Window
import androidx.annotation.AnyThread
import androidx.annotation.MainThread
import androidx.annotation.WorkerThread
import com.timkrest.framehud.BaselineEnvironment
import com.timkrest.framehud.CounterReading
import com.timkrest.framehud.FrameHudConfig
import com.timkrest.framehud.FrameHudCounter
import com.timkrest.framehud.FrameHudEventListener
import com.timkrest.framehud.Incident
import com.timkrest.framehud.IntervalReport
import com.timkrest.framehud.IntervalStats
import com.timkrest.framehud.JankDiagnosis
import com.timkrest.framehud.MemoryStats
import com.timkrest.framehud.PerformanceMetrics
import com.timkrest.framehud.ProcessStats
import com.timkrest.framehud.ThermalStats
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import java.util.concurrent.Executor
import kotlin.coroutines.resume

@MainThread
internal class MetricsEngine(
    private val config: () -> FrameHudConfig,
    clock: MetricsClock = SystemMetricsClock,
    eventDelivery: Executor = EventThread(),
    leaveSummary: (ByteArray) -> Unit = {},
) {

    private val aggregator = FrameAggregator(config(), clock, isEmulator = isEmulatorDevice)
    private val eventDispatcher = EventDispatcher(config = config, delivery = eventDelivery)
    private val tracer = FrameHudTracer()
    private val runIds = RunIds()
    private val shownState = ProcessStateSummary(firstRun = runIds.of(0), publish = leaveSummary)
    private val shownListeners = listOf<ShownListener>(tracer, shownState)
    private val windows = MeasuredWindows()
    private val displayChanges = DisplayChanges(windows)
    private val collector = FrameMetricsCollector(
        aggregator = aggregator,
        clock = clock,
        windows = windows,
        originOnScreen = ::originOnScreen,
        onFirstFrame = { onFirstFrame(it, config().eventListeners) },
        onUsableFrame = ::onUsableFrame,
    )
    private val choreographerTickMonitor = ChoreographerTickMonitor(clock)
    private val monitors = Monitors(clock)
    private val jankWatch = JankWatch(
        config = config,
        aggregator = aggregator,
        eventDispatcher = eventDispatcher,
        flightRecorder = FlightRecorder(clock),
        tracer = tracer,
    )
    private val mainThreadWatchdog = MainThreadWatchdog(
        mainThread = Looper.getMainLooper().thread,
        lastTickMs = choreographerTickMonitor::lastTickUptimeMs,
        clock = clock,
    )

    private val measuredScreen = MeasuredScreen()

    @Volatile
    var runNumber = 0
        private set

    val runId: String get() = runIds.of(runNumber)

    private val reportedFailures = mutableSetOf<String>()

    val screenOverride: String? get() = measuredScreen.screenOverride

    @Volatile
    var context: Map<String, String> = emptyMap()
        private set

    fun setContext(value: Map<String, String>) {
        reportJankBeforeItsOriginChanges()
        context = value.toMap()
    }

    private val _activeMark = MutableStateFlow<String?>(null)

    private val metricsThread = MetricsThread(
        listener = collector,
        tickIntervalMs = ::tickIntervalMs,
        onTick = ::onTick,
    )

    @Volatile
    private var focusedWindow: Window? = null

    private var isRunning = false

    @get:AnyThread
    val metrics: StateFlow<PerformanceMetrics> get() = aggregator.metrics

    @get:AnyThread
    val choreographerTicksPerSecond: StateFlow<Int> get() = choreographerTickMonitor.ticksPerSecond

    @get:AnyThread
    val memoryStats: StateFlow<MemoryStats> get() = monitors.memory.stats

    @get:AnyThread
    val thermalStats: StateFlow<ThermalStats> get() = monitors.thermal.stats

    @get:AnyThread
    val processStats: StateFlow<ProcessStats> get() = monitors.process.stats

    @get:AnyThread
    val counters: StateFlow<List<CounterReading>> get() = monitors.counterRegistry.counters

    @get:AnyThread
    val activeMark: StateFlow<String?> = _activeMark.asStateFlow()

    @get:AnyThread
    val diagnosis: StateFlow<JankDiagnosis> get() = jankWatch.diagnosis

    fun start(context: Context) {
        if (isRunning) return
        isRunning = true
        displayChanges.bind(context)
        metricsThread.require(config().metricsThreadName).post { monitors.bind(context) }
    }

    fun stop() {
        isRunning = false
        unbindWindow()
        forgetAllWindows()
        displayChanges.unbind()
        mainThreadWatchdog.stop()
        metricsThread.started?.post { monitors.unbind() }
    }

    fun bindWindow(window: Window, screen: String?, start: ScreenStart?) {
        val sampler = metricsThread.started?.takeIf { isRunning } ?: return
        if (focusedWindow === window) return
        unbindFocusedWindow()
        val label = measuredScreen.bind(screen)
        screenChanged(label)
        collector.expectScreen(window = window, screen = label, start = start)
        focusedWindow = window
        windows.add(window, label)
        sampler.post {
            monitors.startCollecting()
            sampleMonitors()
            aggregator.startCollecting(label)
        }
        sampler.bind(window)
        sampler.startTicking()
        choreographerTickMonitor.start()
        mainThreadWatchdog.startWatching()
    }

    fun measureWindow(window: Window, screen: String) {
        val sampler = metricsThread.started?.takeIf { isRunning } ?: return
        if (windows[window] != null) return
        windows.add(window, screen)
        sampler.post { aggregator.beginWindow(screen) }
        sampler.bind(window)
    }

    fun forgetWindow(window: Window) {
        val sampler = metricsThread.started ?: return
        if (window === focusedWindow) return
        val screen = (windows.remove(window) ?: return).screen
        sampler.unbind(window)
        if (windows.stillMeasures(screen)) return
        sampler.post { aggregator.endWindow(screen) }
    }

    private fun forgetAllWindows() {
        val sampler = metricsThread.started ?: return
        val forgotten = windows.clear()
        if (forgotten.isEmpty()) return
        forgotten.mapNotNull { it.get() }.forEach(sampler::unbind)
        val screens = forgotten.map { it.screen }
        sampler.post { screens.forEach(aggregator::endWindow) }
    }

    fun setScreen(name: String?) {
        when (val rename = measuredScreen.rename(name)) {
            MeasuredScreen.Rename.None -> Unit
            MeasuredScreen.Rename.WhileUnbound -> endMark()
            is MeasuredScreen.Rename.Renamed -> restartScreen(rename)
        }
    }

    fun rebindScreen(name: String?) {
        val rename = measuredScreen.rebind(name) as? MeasuredScreen.Rename.Renamed ?: return
        restartScreen(rename)
    }

    private fun restartScreen(rename: MeasuredScreen.Rename.Renamed) {
        reportFirstFrameBeforeItsScreenEnds()
        reportJankBeforeItsOriginChanges()
        endMark(endedScreen = rename.previous)
        val sampler = metricsThread.started ?: return
        val measured = focusedWindow?.let(windows::get) ?: return
        screenChanged(rename.current)
        collector.restartScreen(rename.current)
        val listeners = config().eventListeners
        val endedContext = context
        sampler.post {
            measured.screen = rename.current
            jankWatch.onScreenEnded()
            eventDispatcher.onScreenEnded(
                listenersWhenItEnded = listeners,
                stats = aggregator.restartScreen(rename.current),
                screen = rename.previous,
                context = endedContext,
            )
        }
    }

    fun setMark(name: String?) {
        if (_activeMark.value == name) return
        reportJankBeforeItsOriginChanges()
        endMark()
        if (name == null) return
        _activeMark.value = name
        markChanged(name)
        onAggregates { aggregator.beginMark(name) }
    }

    @AnyThread
    fun counter(name: String): FrameHudCounter = monitors.counterRegistry.counter(name)

    @AnyThread
    fun reportUsable(start: ScreenStart? = null) {
        collector.reportUsable(start)
    }

    @AnyThread
    fun retainTrace() {
        onAggregates(jankWatch::retainTrace)
    }

    fun unbindWindow() {
        reportFirstFrameBeforeItsScreenEnds()
        reportJankBeforeItsOriginChanges()
        val sampler = metricsThread.started ?: return
        if (!unbindFocusedWindow()) return
        sampler.stopTicking()
        collector.forgetScreen()
        endMark()
        val endedScreen = measuredScreen.unbind()
        screenChanged(null)
        val listeners = config().eventListeners
        val endedContext = context
        sampler.post {
            jankWatch.onScreenEnded()
            aggregator.stopCollecting()
            monitors.stopCollecting()
            eventDispatcher.onScreenEnded(
                listenersWhenItEnded = listeners,
                stats = aggregator.screenStats(),
                screen = endedScreen,
                context = endedContext,
            )
        }
        choreographerTickMonitor.stop()
        mainThreadWatchdog.stopWatching()
    }

    fun applyConfig(newConfig: FrameHudConfig) {
        metricsThread.renameTo(
            threadName = newConfig.metricsThreadName,
            rebind = windows::windows,
            keepTicking = focusedWindow != null,
        )
        onAggregates { aggregator.updateConfig(newConfig) }
        shownState.setPublishing(newConfig.keptRuns > 0)
    }

    @AnyThread
    fun setFrozen(frozen: Boolean) {
        jankWatch.setFrozen(frozen)
        aggregator.setFrozen(frozen)
        choreographerTickMonitor.setFrozen(frozen)
        monitors.setFrozen(frozen)
    }

    @AnyThread
    fun reset() {
        onAggregates {
            runNumber++
            shownState.runChanged(runId)
            aggregator.reset()
            monitors.reset()
            eventDispatcher.reset()
            jankWatch.reset()
            reportedFailures.clear()
        }
    }

    @AnyThread
    suspend fun sessionStats(): IntervalStats? = readOnMetricsThread(aggregator::sessionStats)

    @AnyThread
    suspend fun intervals(): List<IntervalReport>? = readOnMetricsThread(aggregator::intervals)

    @AnyThread
    suspend fun incidents(): List<Incident>? = readOnMetricsThread(aggregator::incidents)

    @AnyThread
    suspend fun screens(): List<IntervalReport>? = readOnMetricsThread { aggregator.intervals().worstScreensFirst() }

    @AnyThread
    suspend fun exportStats(): ExportStats? = readOnMetricsThread {
        ExportStats(
            session = aggregator.sessionStats(),
            screen = aggregator.screenStats(),
            intervals = aggregator.intervals(),
            metrics = aggregator.refreshMetricsIgnoringThrottle(),
            memory = monitors.memory.liveStats,
            thermal = monitors.thermal.liveStats,
            process = monitors.process.liveStats,
            counters = monitors.counterRegistry.liveCounters,
            worstFrames = aggregator.worstFrames(),
            incidents = aggregator.incidents(),
            screenName = aggregator.screenName,
            mark = aggregator.markName,
            context = context,
            flightRecording = jankWatch.flightRecording,
        )
    }

    @AnyThread
    suspend fun runStats(): RunStats? = readOnMetricsThread(::runStatsHere)

    @AnyThread
    fun postRunStats(onRead: (RunStats) -> Unit) {
        metricsThread.postIfStarted { onRead(runStatsHere()) }
    }

    @WorkerThread
    private fun runStatsHere(): RunStats = RunStats(
        runNumber = runNumber,
        runId = runId,
        session = aggregator.sessionStats(),
        environment = BaselineEnvironment.current(),
        intervals = aggregator.intervals(),
    )

    @AnyThread
    private suspend fun <T : Any> readOnMetricsThread(read: () -> T): T? = suspendCancellableCoroutine { waiting ->
        val posted = metricsThread.postIfStarted {
            if (waiting.isActive) waiting.resumeWith(runCatching(read))
        }
        if (!posted) waiting.resume(null)
    }

    private fun screenChanged(screen: String?) = shownListeners.forEach { it.screenChanged(screen) }

    private fun markChanged(mark: String?) = shownListeners.forEach { it.markChanged(mark) }

    private fun endMark(endedScreen: String? = measuredScreen.active) {
        val ended = _activeMark.value ?: return
        _activeMark.value = null
        markChanged(null)
        val listeners = config().eventListeners
        val endedContext = context
        onMetricsThread {
            aggregator.endMark()?.let { stats ->
                eventDispatcher.onMarkEnded(
                    listenersWhenItEnded = listeners,
                    stats = stats,
                    mark = ended,
                    screen = endedScreen,
                    context = endedContext,
                )
            }
        }
    }

    @AnyThread
    fun onInternalFailure(what: String, error: Throwable) {
        onMetricsThread {
            if (!reportedFailures.add(what)) return@onMetricsThread
            eventDispatcher.onInternalFailure(what = what, error = error, origin = eventOrigin(context))
        }
    }

    @WorkerThread
    private fun onFirstFrame(firstFrame: FirstFrame, listeners: List<FrameHudEventListener>) {
        eventDispatcher.onFirstFrame(
            listeners = listeners,
            timeToDisplayMs = firstFrame.timeToDisplayMs,
            origin = firstFrame.originAtCommit ?: eventOrigin(context),
        )
    }

    @WorkerThread
    private fun onUsableFrame(timeToUsableMs: Float, screen: String?) {
        eventDispatcher.onUsableFrame(
            timeToUsableMs = timeToUsableMs,
            screen = screen,
            context = context,
        )
    }

    private fun unbindFocusedWindow(): Boolean {
        val window = focusedWindow ?: return false
        focusedWindow = null
        windows.remove(window)
        metricsThread.started?.unbind(window)
        return true
    }

    @AnyThread
    private fun onMetricsThread(action: () -> Unit) {
        metricsThread.post(config().metricsThreadName, action)
    }

    @AnyThread
    private fun onAggregates(action: () -> Unit) {
        metricsThread.postOrRunHere(action)
    }

    @WorkerThread
    private fun sampleMonitors() {
        monitors.sample()
        aggregator.addThermalLevel(monitors.thermal.liveStats.level)
        aggregator.addBattery(monitors.battery.sample)
    }

    @WorkerThread
    private fun onTick() {
        windows.takeEndedScreens().forEach(aggregator::endWindow)
        collector.onTick()
        aggregator.onTick()
        sampleMonitors()
        if (focusedWindow == null) return
        reportJank(choreographerTickMonitor.liveTicksPerSecond, eventOrigin(context))
    }

    private fun reportFirstFrameBeforeItsScreenEnds() {
        val firstFrame = collector.committedFirstFrame() ?: return
        val listeners = config().eventListeners
        metricsThread.postIfStarted { onFirstFrame(firstFrame, listeners) }
    }

    private fun reportJankBeforeItsOriginChanges() {
        if (focusedWindow == null) return
        val ticksPerSecond = choreographerTickMonitor.liveTicksPerSecond
        val contextBefore = context
        metricsThread.postIfStarted {
            aggregator.refreshMetricsIgnoringThrottle()
            reportJank(ticksPerSecond, eventOrigin(contextBefore))
        }
    }

    @WorkerThread
    private fun reportJank(ticksPerSecond: Int, origin: EventOrigin) = jankWatch.onSample(
        readings = monitors.readings(mainThreadWatchdog.latestBlock),
        choreographerTicksPerSecond = ticksPerSecond,
        origin = origin,
    )

    @WorkerThread
    private fun eventOrigin(context: Map<String, String>) =
        EventOrigin(screen = aggregator.screenName, mark = aggregator.markName, context = context)

    private fun originOnScreen() =
        EventOrigin(screen = measuredScreen.active, mark = _activeMark.value, context = context)

    private fun tickIntervalMs(): Long = maxOf(config().metricsThrottleIntervalMs, MIN_TICK_INTERVAL_MS)

    private companion object {
        const val MIN_TICK_INTERVAL_MS = 250L
    }
}
