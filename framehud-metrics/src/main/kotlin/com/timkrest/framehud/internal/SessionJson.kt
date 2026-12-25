// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.internal

import com.timkrest.framehud.BaselineComparison
import com.timkrest.framehud.CounterReading
import com.timkrest.framehud.FrameHistory
import com.timkrest.framehud.FrameHudEvent
import com.timkrest.framehud.IntervalComparison
import com.timkrest.framehud.IntervalId
import com.timkrest.framehud.JankCause
import com.timkrest.framehud.JankDiagnosis
import com.timkrest.framehud.MainThreadBlock
import com.timkrest.framehud.MemoryStats
import com.timkrest.framehud.MetricValue
import com.timkrest.framehud.PerformanceMetrics
import com.timkrest.framehud.ProcessStats
import com.timkrest.framehud.ThermalStats

internal const val EXPORT_SCHEMA_VERSION = 9

internal fun SessionSnapshot.toJson(): String = buildJsonObject {
    put("schema", EXPORT_SCHEMA_VERSION)
    put("generatedAt", formatTimestamp(takenAtEpochMs))
    put("generatedAtMs", takenAtEpochMs)
    put("frameHudVersion", frameHudVersion)
    putObject("app") {
        put("packageName", packageName)
        put("versionName", appVersionName)
        put("versionCode", appVersionCode)
    }
    putObject("device") { putEnvironment(environment) }
    putObject("display") {
        put("refreshRateHz", measured.metrics.display.refreshRateHz)
        put("frameBudgetMs", measured.metrics.display.frameBudgetMs)
    }
    putObject("measurement") {
        put("enabled", isEnabled)
        put("frozen", isFrozen)
        put("screen", measured.screenName)
        put("mark", measured.mark)
        putObject("context") { putContext(measured.context) }
    }
    putPerfetto(measured.flightRecording)
    putObject("session") {
        measured.sessionBudgetMs()?.let { put("frameBudgetMs", it) }
        putIntervalStats(measured.session)
    }
    putObject("screen") {
        put("name", measured.screenName)
        putIntervalStats(measured.screen)
    }
    putArray("intervals") {
        for (interval in measured.intervals) {
            if (interval.id != IntervalId.Session) addObject { putIntervalReport(interval) }
        }
    }
    putBaseline(baseline)
    putObject("window") { putWindow(measured.metrics) }
    putArray("worstFrames") {
        for (frame in measured.worstFrames) {
            val endedAtEpochMs = frameEndEpochMs(frame.endNs)
            addObject {
                put("totalMs", frame.totalMs)
                put("at", formatTimestamp(endedAtEpochMs))
                put("atMs", endedAtEpochMs)
            }
        }
    }
    putObject("memory") { putMemory(measured.memory) }
    putObject("thermal") { putThermal(measured.thermal) }
    putObject("process") { putProcess(measured.process) }
    putCounters(measured.counters)
    putArray("incidents") {
        for (incident in measured.incidents) {
            val worst = incident.worst
            addObject {
                put("occurrences", incident.occurrences)
                put("firstAt", formatTimestamp(incident.firstAtEpochMs))
                put("firstAtMs", incident.firstAtEpochMs)
                put("lastAt", formatTimestamp(incident.lastAtEpochMs))
                put("lastAtMs", incident.lastAtEpochMs)
                putObject("trigger") { putTrigger(worst.trigger) }
                putObject("worst") {
                    put("at", formatTimestamp(worst.triggeredAtEpochMs))
                    put("atMs", worst.triggeredAtEpochMs)
                    put("framesBeforeTrigger", worst.framesBeforeTrigger)
                    putObject("stats") { putIntervalStats(worst.stats) }
                    putFrames(worst.frames)
                    putObject("memory") { putMemory(worst.memory) }
                    putObject("thermal") { putThermal(worst.thermal) }
                    putObject("process") { putProcess(worst.process) }
                    putCounters(worst.counters)
                    putObject("mainThreadBlock") { putMainThreadBlock(worst.mainThreadBlock) }
                }
            }
        }
    }
}

private fun JsonObjectScope.putWindow(metrics: PerformanceMetrics) {
    val window = metrics.window
    val phases = metrics.phases
    put("fps", window.fps)
    put("lateFrames", window.lateFrames)
    put("jankPercent", window.jankPercent)
    put("p95FrameMs", window.p95FrameMs)
    put("worstFrameMs", window.worstFrameMs)
    put("frameBudgetMs", window.frameBudgetMs)
    putObject("phases") {
        put("bottleneckStage", phases.bottleneckStage.name)
        putPhase("unknownDelay", phases.unknownDelay)
        putPhase("input", phases.input)
        putPhase("animation", phases.animation)
        putPhase("layout", phases.layout)
        putPhase("draw", phases.draw)
        putPhase("sync", phases.sync)
        putPhase("commandIssue", phases.commandIssue)
        putPhase("swapBuffers", phases.swapBuffers)
        putPhase("gpu", phases.gpu)
        putPhase("total", phases.total)
        putPhase("overrun", phases.overrun)
    }
    if (window.lateFrames > 0) {
        putObject("lateFramePhases") {
            put("culprit", window.lateFramePhases.culprit.name)
            putPhaseAverages(window.lateFramePhases)
        }
    }
    putFrames(window.frames)
}

private fun JsonObjectScope.putTrigger(trigger: FrameHudEvent.IncidentTrigger) {
    when (trigger) {
        is FrameHudEvent.JankBurst -> {
            put("type", "jankBurst")
            putObject("diagnosis") { putDiagnosis(trigger.diagnosis) }
        }
        is FrameHudEvent.FrozenFrames -> {
            put("type", "frozenFrames")
            put("count", trigger.count)
        }
    }
    put("screen", trigger.screen)
    put("mark", trigger.mark)
    putObject("context") { putContext(trigger.context) }
}

private fun JsonObjectScope.putDiagnosis(diagnosis: JankDiagnosis) {
    put("severity", diagnosis.severity.name)
    put("jankPercent", diagnosis.jankPercent)
    put("worstFrameMs", diagnosis.worstFrameMs)
    put("frameBudgetMs", diagnosis.frameBudgetMs)
    putObject("cause") { putCause(diagnosis.cause) }
}

private fun JsonObjectScope.putCause(cause: JankCause) {
    when (cause) {
        JankCause.None -> put("type", "none")
        is JankCause.Thermal -> {
            put("type", "thermal")
            put("level", cause.level.name)
        }
        is JankCause.Gc -> {
            put("type", "gc")
            put("recentTimePercent", cause.recentTimePercent)
        }
        is JankCause.VsyncStarvation -> {
            put("type", "vsyncStarvation")
            put("ticksPerSecond", cause.ticksPerSecond)
            put("refreshRateHz", cause.refreshRateHz)
        }
        is JankCause.LateStart -> {
            put("type", "lateStart")
            put("delayMs", cause.delayMs)
        }
        is JankCause.Stage -> {
            put("type", "stage")
            put("stage", cause.stage.name)
            put("averageMs", cause.averageMs)
        }
    }
}

private fun JsonObjectScope.putPerfetto(recording: FlightRecording?) {
    if (recording == null) return
    putObject("perfetto") {
        put("trigger", recording.trigger)
        put("timesAsked", recording.timesAsked)
    }
}

private fun JsonObjectScope.putContext(context: Map<String, String>) {
    for ((key, value) in context) put(key, value)
}

private fun JsonObjectScope.putFrames(history: FrameHistory) {
    putArray("frames") {
        for (index in 0 until history.size) {
            addObject {
                put("totalMs", history.totalMsAt(index))
                put("budgetMs", history.budgetMsAt(index))
            }
        }
    }
}

private fun JsonObjectScope.putMemory(memory: MemoryStats) {
    put("usedHeapMb", memory.usedHeapMb)
    put("maxHeapMb", memory.maxHeapMb)
    put("nativeHeapMb", memory.nativeHeapMb)
    put("peakUsedHeapMb", memory.peakUsedHeapMb)
    put("peakNativeHeapMb", memory.peakNativeHeapMb)
    put("blockingGcCount", memory.blockingGcCount)
    put("blockingGcTimeMs", memory.blockingGcTimeMs)
    put("recentBlockingGcPercent", memory.recentBlockingGcPercent)
}

private fun JsonObjectScope.putThermal(thermal: ThermalStats) {
    put("level", thermal.level.name)
    put("headroom", thermal.headroom)
}

private fun JsonObjectScope.putMainThreadBlock(block: MainThreadBlock) {
    put("durationMs", block.durationMs)
    put("stacksTaken", block.stacksTaken)
    putArray("calls") {
        for (call in block.calls) {
            addObject {
                put("name", call.name)
                put("samples", call.samples)
            }
        }
    }
}

private fun JsonObjectScope.putCounters(counters: List<CounterReading>) {
    putArray("counters") {
        for (counter in counters) {
            addObject {
                put("name", counter.name)
                put("value", counter.value)
                put("peak", counter.peakSinceReset)
            }
        }
    }
}

private fun JsonObjectScope.putProcess(process: ProcessStats) {
    put("cpuPercent", process.cpuPercent)
    put("peakCpuPercent", process.peakCpuPercent)
    put("pssMb", process.pssMb)
    put("peakPssMb", process.peakPssMb)
    put("threads", process.threads)
    put("peakThreads", process.peakThreads)
    put("openFiles", process.openFiles)
    put("peakOpenFiles", process.peakOpenFiles)
}

private fun ExportStats.sessionBudgetMs(): Float? =
    intervals.firstOrNull { it.id == IntervalId.Session }?.frameBudgetMs

private fun JsonObjectScope.putBaseline(comparison: BaselineComparison) {
    when (comparison) {
        BaselineComparison.NoBaseline -> putNull("baseline")
        is BaselineComparison.OtherEnvironment -> putObject("baseline") {
            put("comparable", false)
            putObject("recordedEnvironment") { putEnvironment(comparison.recorded) }
            putObject("environment") { putEnvironment(comparison.current) }
        }
        is BaselineComparison.Compared -> putObject("baseline") {
            put("comparable", true)
            putArray("intervals") {
                for (interval in comparison.intervals) addObject { putIntervalComparison(interval) }
            }
        }
    }
}

private fun JsonObjectScope.putIntervalComparison(interval: IntervalComparison) {
    put("interval", interval.id.key())
    put("frames", interval.currentFrames)
    putArray("metrics") {
        for (delta in interval.metrics) {
            addObject {
                put("metric", delta.metric.name)
                put("baselineMedian", delta.baselineMedian)
                put("noise", delta.noise)
                put("baselineRuns", delta.baselineRuns)
                put("current", delta.current)
                put("change", delta.change)
                put("changePercent", delta.changePercent)
            }
        }
    }
    putArray("uncompared") {
        for (left in interval.uncompared) {
            addObject {
                put("metric", left.metric.name)
                put("gap", left.gap.name)
                put("baselineRuns", left.baselineRuns)
            }
        }
    }
    putArray("phases") {
        for (delta in interval.phases) {
            addObject {
                put("phase", delta.phase.name)
                put("baselineMs", delta.baselineMs)
                put("currentMs", delta.currentMs)
                put("changeMs", delta.changeMs)
            }
        }
    }
}

private fun JsonObjectScope.putPhase(name: String, value: MetricValue?) {
    if (value == null) {
        putNull(name)
        return
    }
    putObject(name) {
        put("averageMs", value.averageMs)
        put("peakSinceResetMs", value.peakMs)
    }
}
