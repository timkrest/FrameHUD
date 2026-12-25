// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.ui

import com.timkrest.framehud.CounterReading
import com.timkrest.framehud.FrameHistory
import com.timkrest.framehud.FramePhases
import com.timkrest.framehud.FrameWindowStats
import com.timkrest.framehud.IntervalStats
import com.timkrest.framehud.MemoryStats
import com.timkrest.framehud.MetricValue
import com.timkrest.framehud.PerformanceMetrics
import com.timkrest.framehud.PhaseAverages
import com.timkrest.framehud.ProcessStats
import com.timkrest.framehud.ThermalLevel
import com.timkrest.framehud.ThermalStats
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class PanelLinesTest {

    @Test
    fun `the gpu row is n a without data`() {
        val withoutGpu = lines(metrics(gpuMs = null)).gpuRow()
        assertTrue(withoutGpu.contains("n/a"), withoutGpu)

        val withGpu = lines(metrics(gpuMs = 4f)).gpuRow()
        assertTrue(withGpu.contains("4.0"), withGpu)
    }

    @Test
    fun `process rows show only known values`() {
        assertFalse(lines(metrics()).any { it.startsWith(LABEL_PROCESS_CPU) || it.startsWith(LABEL_THREADS) })

        val sampled = lines(metrics(), process = ProcessStats.of(cpuPercent = 42f, peakCpuPercent = 61f, threads = 38))
        assertTrue(sampled.any { it == "$LABEL_PROCESS_CPU 42% ▲61" }, sampled.toString())
        assertTrue(sampled.any { it == "$LABEL_THREADS 38" }, sampled.toString())
    }

    @Test
    fun `a counter shows its peak only above the value`() {
        val rows = lines(
            metrics(),
            counters = listOf(
                CounterReading.of(name = "decode queue", value = 4, peakSinceReset = 31),
                CounterReading.of(name = "cache misses", value = 12, peakSinceReset = 12),
            ),
        )

        assertTrue(rows.any { it.startsWith("decode queue") && it.endsWith("4 \u25B231") }, rows.toString())
        assertTrue(rows.any { it.startsWith("cache misses") && it.endsWith("12") }, rows.toString())
    }

    @Test
    fun `counters have a divider`() {
        val counters = listOf(
            CounterReading.of(name = "decode queue", value = 4, peakSinceReset = 4),
            CounterReading.of(name = "cache misses", value = 12, peakSinceReset = 12),
        )
        val divided = buildPanelLines(readings(metrics(), counters = counters), isEmulator = false)
            .filter { it.hasSeparatorAbove }
            .map { it.text }

        assertTrue(divided.last().startsWith("decode queue"), divided.toString())
    }

    @Test
    fun `extra counters are shown as a number`() {
        val rows = lines(
            metrics(),
            counters = List(6) { CounterReading.of(name = "counter-$it", value = it, peakSinceReset = it) },
        )

        assertTrue(rows.any { it == "+2 more counters" }, rows.toString())
        assertFalse(rows.any { it.startsWith("counter-4") }, rows.toString())
    }

    @Test
    fun `rows that do not fit are shown as a number`() {
        val rows = List(5) { textRow("row-$it", TextNormal) }

        assertEquals(rows, rows.fittingInto(rowCount = 5))
        assertEquals(listOf("row-0", "row-1", "+3 rows"), rows.fittingInto(rowCount = 3).map { it.text })
        assertEquals(listOf("+5 rows"), rows.fittingInto(rowCount = 1).map { it.text })
        assertEquals(emptyList(), rows.fittingInto(rowCount = 0))
    }

    @Test
    fun `dropped reports are shown only when there are some`() {
        assertFalse(lines(metrics()).any { it.startsWith(LABEL_DROPPED) })
        assertTrue(lines(metrics(droppedReports = 3)).any { it == "$LABEL_DROPPED x3" })
    }

    @Test
    fun `an unknown thermal level is not shown`() {
        assertFalse(lines(metrics(), thermal = ThermalStats.EMPTY).any { it.startsWith(LABEL_THERMAL) })

        val throttled = ThermalStats.of(level = ThermalLevel.LIGHT, headroom = null)
        assertTrue(lines(metrics(), thermal = throttled).any { it == "$LABEL_THERMAL light" })
    }

    @Test
    fun `only the blamed phase is marked`() {
        val marked = lines(metrics(jankPercent = 30f, layoutMs = 12f)).filter { it.endsWith(ATTENTION_MARKER) }
        assertEquals(1, marked.size, marked.toString())
        assertTrue(marked.single().startsWith("layout"), marked.single())
    }

    @Test
    fun `on an emulator only app phases are marked`() {
        val lines = buildPanelLines(readings(metrics(jankPercent = 30f, layoutMs = 4f, swapMs = 12f)), isEmulator = true)
        val marked = lines.map { it.text }.filter { it.endsWith(ATTENTION_MARKER) }
        assertEquals(1, marked.size, marked.toString())
        assertTrue(marked.single().startsWith(LABEL_LAYOUT), marked.single())
    }

    @Test
    fun `nothing is marked without jank`() {
        assertFalse(lines(metrics(jankPercent = 1f, layoutMs = 12f)).any { it.endsWith(ATTENTION_MARKER) })
    }

    @Test
    fun `only the delay and the window rows have dividers`() {
        val divided = panelLines(isEmulator = false).filter { it.hasSeparatorAbove }.map { it.text }

        assertEquals(2, divided.size, divided.toString())
        assertTrue(divided.first().startsWith(LABEL_DELAY), divided.first())
        assertTrue(divided.last().startsWith(LABEL_WINDOW), divided.last())
    }

    @Test
    fun `the load bar is a share of the frame budget`() {
        val row = MetricRowContext(frameBudgetMs = 16f, attentionLabel = null)
        assertEquals(0.5f, row.loadFractionOf(MetricValue.of(averageMs = 8f)), TOLERANCE)
        assertEquals(1f, row.loadFractionOf(MetricValue.of(averageMs = 40f)), TOLERANCE)
    }

    @Test
    fun `the total is judged by the budgets its frames had`() {
        val metrics = PerformanceMetrics.of(
            phases = FramePhases.of(total = MetricValue.of(averageMs = 10f)),
            window = FrameWindowStats.of(
                frameBudgetMs = 8.3f,
                history = FrameHistory.of(
                    totalsMs = floatArrayOf(11f, 11f, 8f),
                    budgetsMs = floatArrayOf(16.7f, 16.7f, 8.3f),
                ),
            ),
        )

        assertEquals(TextGood, buildPanelLines(readings(metrics), isEmulator = false).colorOf(LABEL_TOTAL))
    }

    @Test
    fun `the blamed row keeps the average of all frames`() {
        val metrics = PerformanceMetrics.of(
            phases = FramePhases.of(
                unknownDelay = MetricValue.of(averageMs = 2f),
                layout = MetricValue.of(averageMs = 5.7f),
            ),
            window = FrameWindowStats.of(
                jankPercent = 5f,
                lateFramePhases = PhaseAverages.of(unknownDelayMs = 40f, layoutMs = 5.7f),
            ),
        )
        val rows = lines(metrics)

        assertTrue(rows.first().endsWith("$LABEL_DELAY 40.0 ms"), rows.first())
        val marked = rows.single { it.endsWith(ATTENTION_MARKER) }
        assertTrue(marked.startsWith(LABEL_DELAY) && marked.contains("2.0"), marked)
    }

    @Test
    fun `on an emulator the render rows are dimmed`() {
        val onDevice = panelLines(isEmulator = false)
        val onEmulator = panelLines(isEmulator = true)

        assertEquals(TextDimmed, onEmulator.colorOf(LABEL_SWAP))
        assertNotEquals(TextDimmed, onDevice.colorOf(LABEL_SWAP))
        assertEquals(onDevice.colorOf(LABEL_DRAW), onEmulator.colorOf(LABEL_DRAW))
    }

    @Test
    fun `on an emulator the render section names the host`() {
        assertEquals(
            LABEL_RENDER_SECTION + LABEL_HOST_SECTION,
            panelLines(isEmulator = true).textOf(LABEL_RENDER_SECTION),
        )
        assertEquals(LABEL_RENDER_SECTION, panelLines(isEmulator = false).textOf(LABEL_RENDER_SECTION))
    }

    private fun panelLines(isEmulator: Boolean): List<PanelLine> =
        buildPanelLines(readings(metrics(layoutMs = 4f)), isEmulator = isEmulator)

    private fun List<PanelLine>.colorOf(label: String): Int = lineStartingWith(label).color

    private fun List<PanelLine>.textOf(label: String): String = lineStartingWith(label).text

    private fun List<PanelLine>.lineStartingWith(label: String): PanelLine = single { it.text.startsWith(label) }

    private fun lines(
        metrics: PerformanceMetrics,
        thermal: ThermalStats = ThermalStats.EMPTY,
        process: ProcessStats = ProcessStats.EMPTY,
        counters: List<CounterReading> = emptyList(),
    ): List<String> = buildPanelLines(readings(metrics, thermal, process, counters), isEmulator = false).map { it.text }

    private fun readings(
        metrics: PerformanceMetrics,
        thermal: ThermalStats = ThermalStats.EMPTY,
        process: ProcessStats = ProcessStats.EMPTY,
        counters: List<CounterReading> = emptyList(),
    ) = PanelReadings(metrics, MemoryStats.EMPTY, thermal, process, counters)

    private fun List<String>.gpuRow(): String = single { it.startsWith(LABEL_GPU) }

    @Test
    fun `the frames view shows only app phases`() {
        val frames = buildFrameLines(metrics(gpuMs = 4f), isEmulator = false).map { it.text }

        assertEquals(
            listOf(LABEL_INPUT, LABEL_ANIMATION, LABEL_LAYOUT, LABEL_DRAW, LABEL_DELAY, LABEL_OTHER, LABEL_TOTAL),
            frames.mapNotNull { line -> APP_OWNED_LABELS.firstOrNull(line::startsWith) },
        )
        assertTrue(frames.last().startsWith(LABEL_WINDOW), frames.toString())
        assertTrue(frames.none { line -> FULL_ONLY_LABELS.any(line::startsWith) }, frames.toString())
    }

    @Test
    fun `the widest mini line fits the panel`() {
        val readings = listOf(
            metrics(fps = 0),
            metrics(fps = 60),
            metrics(fps = 999),
            metrics(fps = 60, jankPercent = 50f, layoutMs = 9f),
            metrics(fps = 60, jankPercent = 50f, swapMs = 9f),
            metrics(fps = 60, jankPercent = 50f, gpuMs = 9f),
        ).map { metrics -> buildMiniLine(metrics, isEmulator = false).joinToString(separator = "") { it.text } }

        assertEquals(MINI_WIDEST_READING.length, readings.maxOf { it.length }, readings.toString())
    }

    private fun metrics(
        fps: Int = 0,
        jankPercent: Float = 0f,
        layoutMs: Float = 0f,
        swapMs: Float = 0f,
        gpuMs: Float? = null,
        droppedReports: Int = 0,
    ) = PerformanceMetrics.of(
        phases = FramePhases.of(
            layout = MetricValue.of(currentMs = layoutMs, averageMs = layoutMs),
            swapBuffers = MetricValue.of(currentMs = swapMs, averageMs = swapMs),
            gpu = gpuMs?.let { MetricValue.of(currentMs = it, averageMs = it) },
        ),
        window = FrameWindowStats.of(
            fps = fps,
            jankPercent = jankPercent,
            lateFramePhases = PhaseAverages.of(layoutMs = layoutMs, swapBuffersMs = swapMs, gpuMs = gpuMs),
        ),
        session = IntervalStats.of(droppedReports = droppedReports),
    )

    private companion object {
        const val TOLERANCE = 0.0001f

        val APP_OWNED_LABELS = listOf(
            LABEL_INPUT,
            LABEL_ANIMATION,
            LABEL_LAYOUT,
            LABEL_DRAW,
            LABEL_DELAY,
            LABEL_OTHER,
            LABEL_TOTAL,
        )

        val FULL_ONLY_LABELS = listOf(
            LABEL_RENDER_SECTION,
            LABEL_GPU_SECTION,
            LABEL_OVERRUN,
            LABEL_PIPE_CPU,
            LABEL_SESSION,
            LABEL_MEMORY,
        )
    }
}
