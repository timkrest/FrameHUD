// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.ui

import com.timkrest.framehud.CounterReading
import com.timkrest.framehud.FrameWindowStats
import com.timkrest.framehud.IntervalReport
import com.timkrest.framehud.IntervalStats
import com.timkrest.framehud.MemoryStats
import com.timkrest.framehud.MetricValue
import com.timkrest.framehud.PipelineStage
import com.timkrest.framehud.ProcessStats
import com.timkrest.framehud.ThermalStats
import com.timkrest.framehud.internal.MS_PER_SECOND
import com.timkrest.framehud.internal.lowercaseName

private const val LABEL_WIDTH = 8
private const val VALUE_WIDTH = 5
private const val MARK_WIDTH = 14
private const val SCREEN_NAME_WIDTH = 20
private const val COUNTER_NAME_WIDTH = 14

private const val FRAMES_WIDTH = 5
private const val SCREEN_VALUE_WIDTH = 5
private const val FROZEN_WIDTH = 3
private const val COUNTER_VALUE_WIDTH = 6

internal val CPU_COLUMNS_HEADER_LINE: String =
    metricColumns(LABEL_CPU_SECTION, LABEL_COLUMN_NOW, LABEL_COLUMN_AVG, LABEL_COLUMN_PEAK)

internal val GPU_UNAVAILABLE_LINE: String = metricColumns(LABEL_GPU, LABEL_GPU_NA, LABEL_GPU_NA, "")

internal fun formatMetricLine(label: String, value: MetricValue): String {
    val now = formatColumn(value.currentMs)
    val average = formatColumn(value.averageMs)
    val peak = value.peakSinceResetMs ?: return metricColumns(label, now, average)
    return metricColumns(label, now, average, formatColumn(peak))
}

private fun metricColumns(label: String, vararg values: String): String = buildString {
    append(label.padEnd(LABEL_WIDTH))
    for (value in values) append(' ').append(value.padStart(VALUE_WIDTH))
}

private fun formatColumn(valueMs: Float): String {
    val withDecimal = fixed(valueMs, decimals = 1)
    return if (withDecimal.length <= VALUE_WIDTH) withDecimal else fixed(valueMs, decimals = 0)
}

private fun aligned(value: Float, width: Int): String = fixed(value, decimals = 1).padStart(width)

internal fun formatFps(fps: Int): String = if (fps == 0) LABEL_IDLE else "$fps FPS"

internal fun formatSpoken(window: FrameWindowStats, isFrozen: Boolean): String = listOfNotNull(
    SPOKEN_PANEL,
    SPOKEN_FROZEN.takeIf { isFrozen },
    formatFps(window.fps),
    "$LABEL_COLUMN_JANK ${fixed(window.jankPercent, decimals = 0)}%",
).joinToString()

internal fun formatMark(mark: String): String = MARK_PREFIX + truncated(mark, MARK_WIDTH)

internal val SCREEN_COLUMNS_HEADER_LINE: String = screenColumns(
    name = LABEL_COLUMN_SCREEN,
    frames = LABEL_COLUMN_FRAMES,
    jank = LABEL_COLUMN_JANK,
    p95 = LABEL_COLUMN_P95,
    frozen = LABEL_COLUMN_FROZEN,
)

internal fun formatScreenLine(screen: IntervalReport): String = screenColumns(
    name = truncated(screen.id.name, SCREEN_NAME_WIDTH),
    frames = screen.stats.frames.toString(),
    jank = fixed(screen.stats.jankPercent, decimals = 1),
    p95 = fixed(screen.stats.p95FrameMs, decimals = 1),
    frozen = screen.stats.frozenFrames.toString(),
)

private fun screenColumns(name: String, frames: String, jank: String, p95: String, frozen: String): String =
    name.padEnd(SCREEN_NAME_WIDTH) +
        " " + frames.padStart(FRAMES_WIDTH) +
        " " + jank.padStart(SCREEN_VALUE_WIDTH) +
        " " + p95.padStart(SCREEN_VALUE_WIDTH) +
        " " + frozen.padStart(FROZEN_WIDTH)

internal fun formatMoreScreens(count: Int): String = "+$count more"

internal fun formatCounterLine(counter: CounterReading): String =
    truncated(counter.name, COUNTER_NAME_WIDTH).padEnd(COUNTER_NAME_WIDTH) +
        " " + counter.value.toString().padStart(COUNTER_VALUE_WIDTH) +
        peakOf(counter.peakSinceReset.takeIf { it > counter.value })

internal fun formatMoreRows(count: Int): String = "+$count rows"

internal fun formatMoreCounters(count: Int): String = "+$count more counters"

private fun truncated(text: String, width: Int): String =
    if (text.length <= width) text else text.take(width - 1) + ELLIPSIS

internal fun formatTiming(choreographerTicksPerSecond: Int, frameBudgetMs: Float): String =
    "ui $choreographerTicksPerSecond/s · ${fixed(frameBudgetMs, decimals = 1)}ms"

internal fun formatJankShort(jankPercent: Float): String = "jank ${aligned(jankPercent, width = 5)}%"

internal fun formatWindowSummary(window: FrameWindowStats): String =
    "$LABEL_WINDOW  jank ${aligned(window.jankPercent, width = 4)}%" +
        "  p95 ${aligned(window.p95FrameMs, width = 5)}  max ${aligned(window.worstFrameMs, width = 5)}"

internal fun formatSessionLatency(session: IntervalStats): String =
    "$LABEL_SESSION  p50 ${aligned(session.p50FrameMs, width = 5)}" +
        "  p95 ${aligned(session.p95FrameMs, width = 5)}  p99 ${aligned(session.p99FrameMs, width = 5)}"

internal fun formatSessionTotals(session: IntervalStats): String =
    "$LABEL_SESSION ${session.frames}f ${formatDuration(session.durationMs)}" +
        " jank ${fixed(session.jankPercent, decimals = 1)}% frz${session.frozenFrames} run${session.maxJankStreak}"

internal fun formatLostTime(lostTimeMs: Float): String = if (lostTimeMs < MS_PER_SECOND) {
    "$LABEL_LOST_TIME ${fixed(lostTimeMs, decimals = 0)}ms"
} else {
    "$LABEL_LOST_TIME ${fixed(lostTimeMs / MS_PER_SECOND, decimals = 1)}s"
}

internal fun formatMemory(memory: MemoryStats): String =
    "$LABEL_MEMORY ${memory.usedHeapMb}/${memory.maxHeapMb}${peakOf(memory.peakUsedHeapMb)}" +
        " · nat ${memory.nativeHeapMb}${peakOf(memory.peakNativeHeapMb)} MB"

internal fun formatGc(memory: MemoryStats): String = "$LABEL_GC x${memory.blockingGcCount} · ${memory.blockingGcTimeMs} ms"

internal fun formatDroppedReports(droppedReports: Int): String = "$LABEL_DROPPED x$droppedReports"

internal fun formatThermal(thermal: ThermalStats): String {
    val level = "$LABEL_THERMAL ${thermal.level.lowercaseName()}"
    val headroom = thermal.headroom ?: return level
    return "$level · hr ${fixed(headroom, decimals = 2)}"
}

internal fun formatProcessLines(process: ProcessStats): List<String> = listOfNotNull(
    joinParts(
        process.cpuPercent?.let { "$LABEL_PROCESS_CPU ${fixed(it, decimals = 0)}%${peakOf(process.peakCpuPercent)}" },
        process.pssMb?.let { "$LABEL_PSS $it${peakOf(process.peakPssMb)} MB" },
    ),
    joinParts(
        process.threads?.let { "$LABEL_THREADS $it${peakOf(process.peakThreads)}" },
        process.openFiles?.let { "$LABEL_OPEN_FILES $it${peakOf(process.peakOpenFiles)}" },
    ),
)

private fun peakOf(value: Float?): String = value?.let { " ▲${fixed(it, decimals = 0)}" }.orEmpty()

private fun peakOf(value: Int?): String = value?.let { " ▲$it" }.orEmpty()

private fun joinParts(vararg parts: String?): String? =
    parts.filterNotNull().takeIf { it.isNotEmpty() }?.joinToString(PART_SEPARATOR)

internal fun formatVerdict(verdict: PanelVerdict): String = when (verdict) {
    PanelVerdict.Ok -> LABEL_VERDICT_OK
    is PanelVerdict.Attention -> "⚠ ${verdict.phase.panelLabel()} ${fixed(verdict.lateFrameAverageMs, decimals = 1)} ms"
}

internal fun formatVerdictShort(phaseLabel: String): String = "⚠$phaseLabel"

internal fun pipeLabel(stage: PipelineStage): String = when (stage) {
    PipelineStage.CPU -> LABEL_PIPE_CPU
    PipelineStage.RENDER -> LABEL_PIPE_RENDER
    PipelineStage.GPU -> LABEL_PIPE_GPU
}

private fun formatDuration(durationMs: Long): String {
    val seconds = durationMs / MS_PER_SECOND
    val wholeSeconds = seconds.toLong()
    return if (wholeSeconds < SECONDS_PER_MINUTE) {
        "${fixed(seconds, decimals = 1)}s"
    } else {
        "${wholeSeconds / SECONDS_PER_MINUTE}m${(wholeSeconds % SECONDS_PER_MINUTE).toString().padStart(2, '0')}s"
    }
}

private const val SECONDS_PER_MINUTE = 60L
