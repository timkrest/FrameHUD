// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.internal

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.view.Window
import androidx.annotation.AnyThread
import androidx.annotation.MainThread
import androidx.annotation.WorkerThread
import androidx.core.content.ContextCompat
import com.timkrest.framehud.BaselineEnvironment
import com.timkrest.framehud.CounterReading
import com.timkrest.framehud.FrameHudConfig
import com.timkrest.framehud.FrameHudCounter
import com.timkrest.framehud.FrameHudEventListener
import com.timkrest.framehud.Incident
import com.timkrest.framehud.IntervalReport
import com.timkrest.framehud.IntervalStats
import com.timkrest.framehud.JankDiagnosis
import com.timkrest.framehud.MainThreadBlock
import com.timkrest.framehud.MemoryStats
import com.timkrest.framehud.PerformanceMetrics
import com.timkrest.framehud.ProcessStats
import com.timkrest.framehud.ThermalStats
import com.timkrest.framehud.internal.MeasuredWindows.CountedScreen
import com.timkrest.framehud.internal.MeasuredWindows.Measured
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import java.util.concurrent.Executor
import kotlin.coroutines.resume

@MainThread
internal class MetricsEngine(
    private val config: () -> FrameHudConfig,
    private val clock: MetricsClock = SystemMetricsClock,
    eventDelivery: Executor = EventThread(),
    leaveSummary: (ByteArray) -> Unit = {},
) {

    private val aggregator = FrameAggregator(config(), clock, isEmulator = isEmulatorDevice)
    private val eventDispatcher = EventDispatcher(config = config, delivery = eventDelivery)
    private val tracer = FrameHudTracer()
    private val runIds = RunIds()
    private val shownState = ProcessStateSummary(firstRun = runIds.of(0), publish = leaveSummary)
    private val shownListeners = listOf<ShownListener>(tracer, shownState)
    private val windows = MeasuredWindows<Window>(
        refreshRateOf = { RefreshRate.of(ContextCompat.getDisplayOrDefault(it.context)) },
        listen = ::startListening,
        stopListening = ::stopListening,
    )
    private val displayChanges = DisplayChanges(windows)
    private val collector = FrameMetricsCollector(
        aggregator = aggregator,
        clock = clock,
        windows = windows,
        runBoundariesBefore = ::runBoundariesBefore,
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

    private var countedContext: Map<String, String> = emptyMap()

    fun setContext(value: Map<String, String>) {
        reportJankBeforeItsOriginChanges()
        val changed = value.toMap()
        context = changed
        metricsThread.atBoundaryOrHere { countedContext = changed }
    }

    private val _activeMark = MutableStateFlow<String?>(null)

    private val metricsThread = MetricsThread(
        listener = collector,
        clock = clock,
        onTick = ::onTick,
        reportsMayCome = windows::mayReport,
    )

    private val mainThread = Handler(Looper.getMainLooper())

    private class Focus(val window: Window, val measured: Measured<Window>)

    @Volatile
    private var focus: Focus? = null

    private var countedFocus: Focus? = null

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
        metricsThread.atBoundary { monitors.bind(context) }
    }

    fun stop() {
        isRunning = false
        unbindWindow()
        windows.windows().forEach(::forgetWindow)
        displayChanges.unbind()
        mainThreadWatchdog.stop()
        metricsThread.atBoundaryIfStarted { monitors.process.stop() }
    }

    fun bindWindow(window: Window, screen: String?, start: ScreenStart?) {
        if (!isRunning || focus?.window === window) return
        unbindWindow()
        val label = measuredScreen.bind(screen)
        screenChanged(label)
        if (start != null && start.precedesCreation) collector.expectFirstFrame(window, creation = start)
        val measured = windows.claim(window)
        val focused = Focus(window, measured)
        focus = focused
        metricsThread.atBoundary { atNs ->
            guarded("sampling the monitors") {
                monitors.startCollecting()
                sampleMonitors()
            }
            countedFocus = focused
            aggregator.startCollecting(label, atNs)
            count(measured, on = CountedScreen(label), atNs)
            collector.expectUsable(measured, label, start ?: ScreenStart(atNs))
            metricsThread.started?.startTicking()
        }
        choreographerTickMonitor.start()
        mainThreadWatchdog.startWatching()
    }

    fun measureWindow(window: Window, screen: String) {
        if (!isRunning || windows[window]?.handedOverAs == screen) return
        val measured = windows.claim(window)
        measured.handedOverAs = screen
        if (window === focus?.window) return
        metricsThread.atBoundary { atNs -> countHandedOver(measured, screen, atNs) }
    }

    fun forgetWindow(window: Window) {
        val measured = windows[window] ?: return
        if (measured.handedOverAs == null) return
        measured.handedOverAs = null
        if (window === focus?.window) return
        val release = windows.releaseUnlessClaimedAgain(measured)
        metricsThread.atBoundary { atNs ->
            count(measured, on = null, atNs)
            mainThread.post(release)
        }
    }

    @WorkerThread
    private fun countHandedOver(measured: Measured<Window>, screen: String, atNs: Long) {
        if (measured.get() == null) return
        count(measured, on = CountedScreen(screen), atNs)
        aggregator.beginWindow(screen, atNs)
    }

    @WorkerThread
    private fun count(measured: Measured<Window>, on: CountedScreen?, atNs: Long) {
        windows.count(measured, on)?.let { aggregator.endWindow(it, atNs) }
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
        val measured = focus?.measured ?: return
        screenChanged(rename.current)
        val listeners = config().eventListeners
        metricsThread.atBoundary { atNs ->
            jankWatch.onScreenEnded()
            val ended = aggregator.restartScreen(rename.current, atNs)
            count(measured, on = CountedScreen(rename.current), atNs)
            collector.restartUsable(rename.current, atNs)
            eventDispatcher.onScreenEnded(
                listenersWhenItEnded = listeners,
                stats = ended,
                screen = rename.previous,
                context = countedContext,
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
        metricsThread.atBoundaryOrHere { atNs -> aggregator.beginMark(name, atNs) }
    }

    @AnyThread
    fun counter(name: String): FrameHudCounter = monitors.counterRegistry.counter(name)

    @AnyThread
    fun reportUsable(start: ScreenStart? = null) {
        metricsThread.atBoundaryIfStarted { atNs -> collector.reportUsable(atNs, start) }
    }

    @AnyThread
    fun retainTrace() {
        metricsThread.atBoundaryOrHere { jankWatch.retainTrace() }
    }

    fun unbindWindow() {
        val measured = focus?.measured ?: return
        reportFirstFrameBeforeItsScreenEnds()
        reportJankBeforeItsOriginChanges()
        focus = null
        collector.forgetFirstFrame()
        endMark()
        val endedScreen = measuredScreen.unbind()
        screenChanged(null)
        val listeners = config().eventListeners
        val handedOverAs = measured.handedOverAs
        val release = windows.releaseUnlessClaimedAgain(measured)
        metricsThread.atBoundary { atNs ->
            metricsThread.started?.stopTicking()
            countedFocus = null
            jankWatch.onScreenEnded()
            aggregator.stopCollecting(atNs)
            monitors.stopCollecting()
            collector.forgetUsable()
            eventDispatcher.onScreenEnded(
                listenersWhenItEnded = listeners,
                stats = aggregator.screenStats(atNs),
                screen = endedScreen,
                context = countedContext,
            )
            if (handedOverAs != null) {
                countHandedOver(measured, handedOverAs, atNs)
            } else {
                count(measured, on = null, atNs)
                mainThread.post(release)
            }
        }
        choreographerTickMonitor.stop()
        mainThreadWatchdog.stopWatching()
    }

    fun applyConfig(newConfig: FrameHudConfig) {
        metricsThread.atBoundaryOrHere { aggregator.updateConfig(newConfig) }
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
        metricsThread.atBoundaryOrHere { atNs ->
            runNumber++
            shownState.runChanged(runId)
            aggregator.reset(atNs)
            monitors.reset()
            eventDispatcher.reset()
            jankWatch.reset()
            reportedFailures.clear()
        }
    }

    @AnyThread
    suspend fun sessionStats(): IntervalStats? = readAtBoundary(aggregator::sessionStats)

    @AnyThread
    suspend fun intervals(): List<IntervalReport>? = readAtBoundary(aggregator::intervals)

    @AnyThread
    suspend fun incidents(): List<Incident>? = readAtBoundary { aggregator.incidents() }

    @AnyThread
    suspend fun worstScreens(): List<IntervalReport>? = readAtBoundary { atNs -> aggregator.intervals(atNs).worstScreensFirst() }

    @AnyThread
    suspend fun exportStats(): ExportStats? = readAtBoundary { atNs ->
        ExportStats(
            session = aggregator.sessionStats(atNs),
            screen = aggregator.screenStats(atNs),
            intervals = aggregator.intervals(atNs),
            metrics = aggregator.refreshMetricsIgnoringThrottle(),
            memory = monitors.memory.liveStats,
            thermal = monitors.thermal.liveStats,
            process = monitors.process.liveStats,
            counters = monitors.counterRegistry.liveCounters,
            worstFrames = aggregator.worstFrames(),
            incidents = aggregator.incidents(),
            screenName = aggregator.screenName,
            mark = aggregator.markName,
            context = countedContext,
            flightRecording = jankWatch.flightRecording,
        )
    }

    @AnyThread
    suspend fun runStats(): RunStats? = readAtBoundary(::runStatsHere)

    @AnyThread
    suspend fun runIdAfterPendingReset(): String = readAtBoundary { runId } ?: runId

    @AnyThread
    fun postRunStats(onRead: (RunStats) -> Unit) {
        metricsThread.atBoundaryIfStarted { atNs -> onRead(runStatsHere(atNs)) }
    }

    @WorkerThread
    private fun runStatsHere(atNs: Long): RunStats = RunStats(
        runNumber = runNumber,
        runId = runId,
        session = aggregator.sessionStats(atNs),
        environment = BaselineEnvironment.current(),
        intervals = aggregator.intervals(atNs),
    )

    @AnyThread
    private suspend fun <T : Any> readAtBoundary(read: (atNs: Long) -> T): T? = suspendCancellableCoroutine { waiting ->
        val isStarted = metricsThread.atBoundaryIfStarted { atNs ->
            if (waiting.isActive) waiting.resumeWith(runCatching { read(atNs) })
        }
        if (!isStarted) waiting.resume(null)
    }

    private fun screenChanged(screen: String?) = shownListeners.forEach { it.screenChanged(screen) }

    private fun markChanged(mark: String?) = shownListeners.forEach { it.markChanged(mark) }

    private fun endMark(endedScreen: String? = measuredScreen.active) {
        val ended = _activeMark.value ?: return
        _activeMark.value = null
        markChanged(null)
        val listeners = config().eventListeners
        metricsThread.atBoundary { atNs ->
            aggregator.endMark(atNs)?.let { stats ->
                eventDispatcher.onMarkEnded(
                    listenersWhenItEnded = listeners,
                    stats = stats,
                    mark = ended,
                    screen = endedScreen,
                    context = countedContext,
                )
            }
        }
    }

    @AnyThread
    fun onInternalFailure(what: String, error: Throwable) {
        metricsThread.atBoundary {
            if (!reportedFailures.add(what)) return@atBoundary
            eventDispatcher.onInternalFailure(what = what, error = error, origin = countedOrigin())
        }
    }

    @WorkerThread
    private fun onFirstFrame(firstFrame: FirstFrame, listeners: List<FrameHudEventListener>) {
        eventDispatcher.onFirstFrame(
            listeners = listeners,
            timeToDisplayMs = firstFrame.timeToDisplayMs,
            origin = firstFrame.originAtCommit ?: countedOrigin(),
        )
    }

    @WorkerThread
    private fun onUsableFrame(timeToUsableMs: Float, screen: String?) {
        eventDispatcher.onUsableFrame(
            timeToUsableMs = timeToUsableMs,
            screen = screen,
            context = countedContext,
        )
    }

    private fun startListening(window: Window): Unit = metricsThread.start().bind(window)

    private fun stopListening(window: Window) {
        metricsThread.started?.unbind(window)
    }

    @WorkerThread
    private fun runBoundariesBefore(drawStartNs: Long): Unit = metricsThread.runBoundariesBefore(drawStartNs)

    @WorkerThread
    private fun sampleMonitors() {
        monitors.sample()
        aggregator.addThermalLevel(monitors.thermal.liveStats.level)
        aggregator.addBattery(monitors.battery.sample)
    }

    @WorkerThread
    private fun onTick() {
        val nowNs = clock.nanoTime()
        windows.takeEndedScreens().forEach { aggregator.endWindow(it, nowNs) }
        collector.onTick()
        aggregator.onTick()
        sampleMonitors()
        val ticksPerSecond = choreographerTickMonitor.liveTicksPerSecond
        val mainThreadBlock = mainThreadWatchdog.latestBlock
        val focusAfterReading = focus
        if (focusAfterReading == null || focusAfterReading !== countedFocus) return
        reportJank(ticksPerSecond, mainThreadBlock)
    }

    private fun reportFirstFrameBeforeItsScreenEnds() {
        val firstFrame = collector.committedFirstFrame() ?: return
        val listeners = config().eventListeners
        metricsThread.atBoundaryIfStarted { onFirstFrame(firstFrame, listeners) }
    }

    private fun reportJankBeforeItsOriginChanges() {
        if (focus == null) return
        val ticksPerSecond = choreographerTickMonitor.liveTicksPerSecond
        val mainThreadBlock = mainThreadWatchdog.latestBlock
        metricsThread.atBoundaryIfStarted {
            aggregator.refreshMetricsIgnoringThrottle()
            reportJank(ticksPerSecond, mainThreadBlock)
        }
    }

    @WorkerThread
    private fun reportJank(ticksPerSecond: Int, mainThreadBlock: MainThreadBlock) = jankWatch.onSample(
        readings = monitors.readings(mainThreadBlock),
        choreographerTicksPerSecond = ticksPerSecond,
        origin = countedOrigin(),
    )

    @WorkerThread
    private fun countedOrigin() =
        EventOrigin(screen = aggregator.screenName, mark = aggregator.markName, context = countedContext)

    private fun originOnScreen() =
        EventOrigin(screen = measuredScreen.active, mark = _activeMark.value, context = context)
}
