// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.ui

import android.content.Context
import android.util.AttributeSet
import android.widget.LinearLayout
import com.timkrest.framehud.CounterReading
import com.timkrest.framehud.DisplayInfo
import com.timkrest.framehud.FrameHistory
import com.timkrest.framehud.FrameHudConfig
import com.timkrest.framehud.FrameWindowStats
import com.timkrest.framehud.IntervalId
import com.timkrest.framehud.IntervalReport
import com.timkrest.framehud.IntervalStats
import com.timkrest.framehud.MemoryStats
import com.timkrest.framehud.PerformanceMetrics
import com.timkrest.framehud.ProcessStats
import com.timkrest.framehud.ThermalStats
import kotlinx.coroutines.flow.flowOf

internal class PanelPreviews(context: Context, attributes: AttributeSet) : LinearLayout(context, attributes) {

    init {
        orientation = VERTICAL
        val spacing = PanelScale(resources).dpPx(PREVIEW_SPACING_DP)
        for (content in PREVIEWS) {
            val panel = Panel(context).apply {
                bind(flowOf(content), PREVIEW_ACTIONS)
                show(content)
            }
            addView(panel, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply { topMargin = spacing })
        }
    }
}

private const val PREVIEW_SPACING_DP = 16f

private val PREVIEW_ACTIONS = PanelActions(
    showNextDetail = {},
    toggleView = {},
    toggleFrozen = {},
    reset = {},
    requestOverlayPermission = {},
)

private val PREVIEWS: List<PanelContent>
    get() = listOf(
        preview(),
        preview(detail = PanelDetail.FRAMES),
        preview(detail = PanelDetail.MINI),
        preview(isFrozen = true),
        preview(isEmulator = true),
        preview(activeMark = "scroll"),
        preview(view = PanelView.SCREENS),
    )

private fun preview(
    view: PanelView = PanelView.METRICS,
    detail: PanelDetail = PanelDetail.FULL,
    isFrozen: Boolean = false,
    isEmulator: Boolean = false,
    activeMark: String? = null,
): PanelContent = panelContent(
    readings = PanelReadings(PREVIEW_METRICS, PREVIEW_MEMORY, ThermalStats.EMPTY, PREVIEW_PROCESS, PREVIEW_COUNTERS),
    controls = PanelControls(view = view, detail = detail, isFrozen = isFrozen),
    choreographerTicksPerSecond = PREVIEW_CHOREOGRAPHER_TICKS_PER_SECOND,
    activeMark = activeMark,
    screens = PREVIEW_SCREENS,
    isEmulator = isEmulator,
)

private val PREVIEW_COUNTERS = listOf(
    CounterReading.of(name = "decode queue", value = 4, peakSinceReset = 31),
    CounterReading.of(name = "cache misses", value = 12, peakSinceReset = 12),
)

private const val PREVIEW_CHOREOGRAPHER_TICKS_PER_SECOND = 120

private val PREVIEW_PROCESS = ProcessStats.of(
    cpuPercent = 42f,
    peakCpuPercent = 61f,
    pssMb = 210,
    peakPssMb = 228,
    threads = 38,
    peakThreads = 41,
    openFiles = 129,
    peakOpenFiles = 140,
)

private val PREVIEW_SCREENS = listOf(
    previewScreen(name = "checkout", frames = 640, jankPercent = 18.4f, p95FrameMs = 31.2f, frozenFrames = 2),
    previewScreen(name = "product/{id}", frames = 1_820, jankPercent = 6.1f, p95FrameMs = 19.7f, frozenFrames = 0),
    previewScreen(name = "cart", frames = 90, jankPercent = 2.2f, p95FrameMs = 13.4f, frozenFrames = 0),
)

private fun previewScreen(
    name: String,
    frames: Int,
    jankPercent: Float,
    p95FrameMs: Float,
    frozenFrames: Int,
) = IntervalReport.of(
    id = IntervalId.Screen(name),
    stats = IntervalStats.of(
        frames = frames,
        jankPercent = jankPercent,
        p95FrameMs = p95FrameMs,
        frozenFrames = frozenFrames,
    ),
)

private val PREVIEW_FRAME_PATTERN_MS = floatArrayOf(11f, 14f, 12f, 23f, 13f, 17f, 11f, 57f, 12f, 15f, 20f, 13f)

private fun previewHistory(): FrameHistory {
    val totalsMs = FloatArray(FrameHudConfig.DEFAULT_METRICS_SAMPLE_WINDOW_FRAMES) {
        PREVIEW_FRAME_PATTERN_MS[it % PREVIEW_FRAME_PATTERN_MS.size]
    }
    val budgetsMs = FloatArray(totalsMs.size) { DisplayInfo.DEFAULT.frameBudgetMs }
    return FrameHistory.of(totalsMs = totalsMs, budgetsMs = budgetsMs)
}

private val PREVIEW_METRICS = PerformanceMetrics.of(
    window = FrameWindowStats.of(
        fps = 55,
        jankPercent = 33.3f,
        p95FrameMs = 23f,
        worstFrameMs = 57f,
        frames = previewHistory(),
    ),
)

private val PREVIEW_MEMORY = MemoryStats.of(
    usedHeapMb = 84,
    maxHeapMb = 256,
    nativeHeapMb = 37,
    peakUsedHeapMb = 96,
    peakNativeHeapMb = 41,
    blockingGcCount = 3,
    blockingGcTimeMs = 18L,
)
