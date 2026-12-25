// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud

import android.app.Activity
import android.app.Application
import android.content.Intent
import android.os.Looper
import android.util.Log
import android.view.Window
import androidx.activity.ComponentActivity
import androidx.annotation.AnyThread
import androidx.annotation.MainThread
import androidx.annotation.WorkerThread
import androidx.core.content.FileProvider
import com.timkrest.framehud.internal.ActivityTracker
import com.timkrest.framehud.internal.GuardedFailures
import com.timkrest.framehud.internal.HistoryWriteLimit
import com.timkrest.framehud.internal.LOG_TAG
import com.timkrest.framehud.internal.MetricsEngine
import com.timkrest.framehud.internal.ProcessExits
import com.timkrest.framehud.internal.RunHistory
import com.timkrest.framehud.internal.RunWrite
import com.timkrest.framehud.internal.SavedBaseline
import com.timkrest.framehud.internal.ScreenNames
import com.timkrest.framehud.internal.ScreenStart
import com.timkrest.framehud.internal.SystemMetricsClock
import com.timkrest.framehud.internal.baselineFile
import com.timkrest.framehud.internal.exportAuthority
import com.timkrest.framehud.internal.exportDirectory
import com.timkrest.framehud.internal.fragmentScreensOrNull
import com.timkrest.framehud.internal.historyFile
import com.timkrest.framehud.internal.measuredRun
import com.timkrest.framehud.internal.oneAtATime
import com.timkrest.framehud.internal.requireNameStandsApart
import com.timkrest.framehud.internal.sessionSnapshot
import com.timkrest.framehud.internal.writeTo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@MainThread
public object FrameHud {

    @Volatile
    private var currentConfig = FrameHudConfig()

    private val historyQueue = oneAtATime { error -> GuardedFailures.report("writing the run history", error) }

    private val processExits = ProcessExits(
        post = { task -> historyQueue.launch { task() } },
    )

    private val engine = MetricsEngine(::currentConfig, leaveSummary = processExits::leave)

    init {
        GuardedFailures.reportTo(engine::onInternalFailure)
    }

    private val activityTracker = ActivityTracker(
        onFocused = ::onActivityFocused,
        onLost = ::onActivityLost,
        onAppLeft = { recordRun(RunWrite.APP_LEFT) },
    )

    private val fragmentScreens = fragmentScreensOrNull(onShown = ::renameScreenOf)

    private val screenNames = ScreenNames(config = ::currentConfig, fragmentOf = { fragmentScreens?.screenOf(it) })

    private val _isFrozen = MutableStateFlow(false)

    private val freezeLock = Any()

    private val savedBaseline = SavedBaseline()

    private val runHistory = RunHistory(queue = historyQueue, exits = processExits::read)

    private val historyWriteLimit = HistoryWriteLimit(SystemMetricsClock)

    @Volatile
    private var application: Application? = null

    private var panel: FrameHudPanel? = null

    @get:AnyThread
    @set:MainThread
    public var config: FrameHudConfig
        get() = currentConfig
        set(value) = applyConfig(value)

    @get:AnyThread
    public val isFrozen: StateFlow<Boolean> = _isFrozen.asStateFlow()

    @get:AnyThread
    public val metrics: StateFlow<PerformanceMetrics> get() = engine.metrics

    @get:AnyThread
    public val choreographerTicksPerSecond: StateFlow<Int> get() = engine.choreographerTicksPerSecond

    @get:AnyThread
    public val memoryStats: StateFlow<MemoryStats> get() = engine.memoryStats

    @get:AnyThread
    public val thermalStats: StateFlow<ThermalStats> get() = engine.thermalStats

    @get:AnyThread
    public val processStats: StateFlow<ProcessStats> get() = engine.processStats

    @get:AnyThread
    public val counters: StateFlow<List<CounterReading>> get() = engine.counters

    @AnyThread
    public fun counter(name: String): FrameHudCounter = engine.counter(name)

    @get:AnyThread
    public val diagnosis: StateFlow<JankDiagnosis> get() = engine.diagnosis

    @get:AnyThread
    @set:MainThread
    public var screen: String?
        get() = engine.screenOverride
        set(value) {
            checkMainThread()
            value?.let { requireNameStandsApart("A screen name", it) }
            engine.setScreen(value)
        }

    @get:AnyThread
    @set:MainThread
    public var context: Map<String, String>
        get() = engine.context
        set(value) {
            checkMainThread()
            require(value.all { (key, entry) -> key.isNotBlank() && entry.isNotBlank() }) {
                "Context keys and values must not be blank, got $value"
            }
            engine.setContext(value)
        }

    @AnyThread
    public fun reportUsable() {
        engine.reportUsable()
    }

    @AnyThread
    public fun retainTrace() {
        engine.retainTrace()
    }

    public fun measureWindow(window: Window, screen: String) {
        checkMainThread()
        requireNameStandsApart("A screen name", screen)
        engine.measureWindow(window, screen)
    }

    public fun forgetWindow(window: Window) {
        checkMainThread()
        engine.forgetWindow(window)
    }

    @get:AnyThread
    @set:MainThread
    public var mark: String?
        get() = engine.activeMark.value
        set(value) {
            checkMainThread()
            value?.let { requireNameStandsApart("A mark name", it) }
            engine.setMark(value)
        }

    @Volatile
    @get:AnyThread
    @set:AnyThread
    public var baselineOverride: Baseline? = null

    @InternalFrameHudApi
    @get:AnyThread
    public val activeMark: StateFlow<String?> get() = engine.activeMark

    @InternalFrameHudApi
    public val focusedActivity: Activity? get() = activityTracker.focusedActivity

    public fun install(application: Application) {
        checkMainThread()
        if (this.application != null) {
            Log.w(LOG_TAG, "Already installed, ignoring install()")
            return
        }
        this.application = application
        processExits.bind(application)
        application.registerActivityLifecycleCallbacks(activityTracker)
        fragmentScreens?.let(application::registerActivityLifecycleCallbacks)
    }

    @InternalFrameHudApi
    public fun attachPanel(panel: FrameHudPanel) {
        checkMainThread()
        if (this.panel != null) {
            Log.w(LOG_TAG, "A panel is already attached, ignoring attachPanel()")
            return
        }
        this.panel = panel
    }

    public fun enable() {
        config = currentConfig.copy(enabled = true)
    }

    public fun disable() {
        config = currentConfig.copy(enabled = false)
    }

    public fun toggleEnabled() {
        config = currentConfig.copy(enabled = !currentConfig.enabled)
    }

    @AnyThread
    public fun reset() {
        setFrozen(false)
        engine.reset()
    }

    @AnyThread
    public fun toggleFreeze() {
        synchronized(freezeLock) { setFrozen(!_isFrozen.value) }
    }

    @AnyThread
    public suspend fun sessionStats(): IntervalStats = engine.sessionStats() ?: IntervalStats.EMPTY

    @AnyThread
    public suspend fun intervals(): List<IntervalReport> = engine.intervals().orEmpty()

    @AnyThread
    public suspend fun screens(): List<IntervalReport> = engine.screens().orEmpty()

    @AnyThread
    public suspend fun incidents(): List<Incident> = engine.incidents().orEmpty()

    @AnyThread
    public suspend fun exportSession(): SessionExport? {
        val application = installedApplication("export")
        val stats = engine.exportStats() ?: return null
        return withContext(Dispatchers.IO) {
            val snapshot = sessionSnapshot(
                application = application,
                stats = stats,
                isEnabled = currentConfig.enabled,
                isFrozen = _isFrozen.value,
                baseline = loadedBaseline(),
            )
            snapshot.writeTo(exportDirectory(application))
        }
    }

    @AnyThread
    public suspend fun saveBaseline(): Baseline? {
        val application = installedApplication("save a baseline")
        val stats = engine.runStats()?.takeIf { it.session.frames > 0 } ?: return null
        return withContext(Dispatchers.IO) { savedBaseline.updated(baselineFile(application), stats) }
    }

    @AnyThread
    public suspend fun compareWithBaseline(): BaselineComparison = gateStats().comparison

    @AnyThread
    public suspend fun history(): List<RecordedRun> {
        val application = installedApplication("read the run history")
        val runId = engine.runIdAfterPendingReset()
        return withContext(Dispatchers.IO) { runHistory.recorded(historyFile(application), runId) }
    }

    @InternalFrameHudApi
    @AnyThread
    public suspend fun gateStats(): GateStats {
        val baseline = withContext(Dispatchers.IO) { loadedBaseline() }
        val stats = engine.runStats()
        return GateStats(
            intervals = stats?.intervals.orEmpty(),
            comparison = when {
                baseline == null -> BaselineComparison.NoBaseline
                stats == null -> BaselineComparison.Compared.of(emptyList())
                else -> baseline.compare(stats.environment, stats.intervals)
            },
            isCollecting = stats != null,
        )
    }

    @InternalFrameHudApi
    public class GateStats(
        public val intervals: List<IntervalReport>,
        public val comparison: BaselineComparison,
        public val isCollecting: Boolean,
    )

    public fun shareSession(activity: Activity, export: SessionExport) {
        checkMainThread()
        val authority = exportAuthority(activity)
        val uris = arrayListOf(
            FileProvider.getUriForFile(activity, authority, export.json),
            FileProvider.getUriForFile(activity, authority, export.html),
        )
        val send = Intent(Intent.ACTION_SEND_MULTIPLE)
            .setType(EXPORT_MIME_TYPE)
            .putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        activity.startActivity(Intent.createChooser(send, "FrameHUD session"))
    }

    @WorkerThread
    private fun loadedBaseline(): Baseline? =
        baselineOverride ?: application?.let { savedBaseline.stored(baselineFile(it)) }

    @AnyThread
    private fun installedApplication(action: String): Application =
        checkNotNull(application) { "FrameHud is not installed, cannot $action" }

    private fun applyConfig(newConfig: FrameHudConfig) {
        checkMainThread()
        if (currentConfig == newConfig) return
        currentConfig = newConfig

        if (!newConfig.enabled) stopCollecting()
        engine.applyConfig(newConfig)
        if (newConfig.enabled) {
            startCollecting()
            activityTracker.focusedActivity?.let(::renameScreenOf)
        }
        panel?.sync()
    }

    private fun startCollecting(start: ScreenStart? = null) {
        val application = application ?: return
        engine.start(application)
        val activity = activityTracker.focusedActivity ?: return
        engine.bindWindow(window = activity.window, screen = screenNames.of(activity), start = start)
        if (start != null) reportUsableWhenFullyDrawn(activity, start)
    }

    private fun renameScreenOf(activity: Activity) {
        if (!currentConfig.enabled || activity !== activityTracker.focusedActivity) return
        engine.rebindScreen(screenNames.of(activity))
    }

    private fun reportUsableWhenFullyDrawn(activity: Activity, start: ScreenStart) {
        if (activity !is ComponentActivity) return
        activity.fullyDrawnReporter.addOnReportDrawnListener { engine.reportUsable(start) }
    }

    private fun stopCollecting() {
        engine.stop()
        setFrozen(false)
    }

    private fun onActivityFocused(activity: Activity, previous: Activity?) {
        if (previous !== activity) engine.unbindWindow()
        if (previous != null && previous !== activity) recordRun(RunWrite.SCREEN_LEFT)
        val start = activityTracker.takeScreenStart(activity)
        if (currentConfig.enabled) startCollecting(start)
        panel?.sync()
    }

    private fun onActivityLost(activity: Activity) {
        engine.unbindWindow()
        panel?.sync()
        if (!activity.isChangingConfigurations) recordRun(RunWrite.SCREEN_LEFT)
    }

    private fun recordRun(write: RunWrite) {
        val application = application ?: return
        val keptRuns = currentConfig.keptRuns
        if (keptRuns == 0) return
        engine.postRunStats { stats ->
            if (stats.session.frames == 0) return@postRunStats
            if (!historyWriteLimit.allows(write, stats.runId)) return@postRunStats
            runHistory.record(
                keptRuns = keptRuns,
                runId = stats.runId,
                file = { historyFile(application) },
                run = { measuredRun(application, stats) },
            )
        }
    }

    @AnyThread
    private fun setFrozen(frozen: Boolean) {
        synchronized(freezeLock) {
            _isFrozen.value = frozen
            engine.setFrozen(frozen)
        }
    }

    private fun checkMainThread() {
        check(Looper.myLooper() === Looper.getMainLooper()) { "FrameHud must be used from the main thread" }
    }

    private const val EXPORT_MIME_TYPE = "*/*"
}
