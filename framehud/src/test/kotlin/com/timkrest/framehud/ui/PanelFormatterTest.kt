// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.ui

import com.timkrest.framehud.FramePhase
import com.timkrest.framehud.FrameWindowStats
import com.timkrest.framehud.IntervalStats
import com.timkrest.framehud.MemoryStats
import com.timkrest.framehud.MetricValue
import com.timkrest.framehud.PipelineStage
import com.timkrest.framehud.ThermalLevel
import com.timkrest.framehud.ThermalStats
import org.junit.Test
import java.util.Locale
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PanelFormatterTest {

    @Test
    fun `metric rows align with the header`() {
        val row = formatMetricLine(label = "layout", value = MetricValue.of(currentMs = 1.2f, averageMs = 3.4f, peakSinceResetMs = 15.6f))
        assertEquals(CPU_COLUMNS_HEADER_LINE.length, row.length)
        assertEquals(CPU_COLUMNS_HEADER_LINE.length, GPU_UNAVAILABLE_LINE.length)

        val avgColumnEnd = CPU_COLUMNS_HEADER_LINE.indexOf("avg") + "avg".length
        assertEquals(avgColumnEnd, row.indexOf("3.4") + "3.4".length)
    }

    @Test
    fun `every label fits its column`() {
        val labels = FramePhase.entries.map { it.panelLabel() } + PipelineStage.entries.map(::pipeLabel) +
            listOf(LABEL_OTHER, LABEL_OVERRUN)

        labels.forEach { label ->
            val row = formatMetricLine(label, MetricValue.of(currentMs = 1.2f, averageMs = 3.4f, peakSinceResetMs = 15.6f))
            assertEquals(CPU_COLUMNS_HEADER_LINE.length, row.length, row)
        }
    }

    @Test
    fun `a long time drops its decimals`() {
        val row = formatMetricLine(LABEL_TOTAL, MetricValue.of(currentMs = 1200.4f, averageMs = 987.6f, peakSinceResetMs = 60_000f))

        assertEquals(CPU_COLUMNS_HEADER_LINE.length, row.length, row)
        assertTrue(row.contains(" 1200 "), row)
        assertTrue(row.contains("987.6"), row)
    }

    @Test
    fun `a half rounds away from zero`() {
        assertEquals("0.3", fixed(0.25f, decimals = 1))
        assertEquals("-0.3", fixed(-0.25f, decimals = 1))
        assertEquals("10.0", fixed(9.96f, decimals = 1))
        assertEquals("3", fixed(2.5f, decimals = 0))
        assertEquals("0.05", fixed(0.05f, decimals = 2))
    }

    @Test
    fun `a negative value that rounds to zero has no sign`() {
        assertEquals("0.0", fixed(-0.04f, decimals = 1))
    }

    @Test
    fun `a negative peak is still shown`() {
        val row = formatMetricLine(label = "over", value = MetricValue.of(currentMs = -6.7f, averageMs = -5.2f, peakSinceResetMs = -1.1f))
        assertEquals(CPU_COLUMNS_HEADER_LINE.length, row.length)
        assertTrue(row.contains("-1.1"), row)
    }

    @Test
    fun `a row without a peak has two columns`() {
        val row = formatMetricLine(label = "other", value = MetricValue.of(currentMs = 1.2f, averageMs = 3.4f))
        assertTrue(row.length < CPU_COLUMNS_HEADER_LINE.length)
    }

    @Test
    fun `durations use minutes from sixty seconds`() {
        assertTrue(sessionTotals(durationMs = 59_900L).contains("59.9s"))
        assertTrue(sessionTotals(durationMs = 60_000L).contains("1m00s"))
        assertTrue(sessionTotals(durationMs = 61_400L).contains("1m01s"))
        assertTrue(sessionTotals(durationMs = 3_599_000L).contains("59m59s"))
    }

    @Test
    fun `lost time under a second is in milliseconds`() {
        assertEquals("lost 40ms", formatLostTime(40f))
        assertEquals("lost 999ms", formatLostTime(999f))
        assertEquals("lost 1.0s", formatLostTime(1_000f))
        assertEquals("lost 12.5s", formatLostTime(12_500f))
    }

    @Test
    fun `no frames is shown as idle`() {
        assertEquals("idle", formatFps(0))
        assertEquals("60 FPS", formatFps(60))
    }

    @Test
    fun `a long mark is cut`() {
        val cut = formatMark("a".repeat(64))
        assertTrue(cut.endsWith(ELLIPSIS), cut)
        assertEquals(cut.length, formatMark("b".repeat(200)).length)
    }

    @Test
    fun `missing thermal headroom is not shown`() {
        val level = ThermalLevel.MODERATE
        assertEquals("therm moderate", formatThermal(ThermalStats.of(level = level, headroom = null)))
        assertEquals("therm moderate · hr 0.42", formatThermal(ThermalStats.of(level = level, headroom = 0.42f)))
    }

    @Test
    fun `the longest rows fit the width of the panel`() {
        val session = IntervalStats.of(
            frames = 99_999,
            durationMs = 5_999_000,
            jankPercent = 100f,
            p50FrameMs = 999.9f,
            p95FrameMs = 999.9f,
            p99FrameMs = 999.9f,
            frozenFrames = 99,
            maxJankStreak = 99,
        )
        val window = FrameWindowStats.of(jankPercent = 100f, p95FrameMs = 999.9f, worstFrameMs = 999.9f)
        val memory = MemoryStats.of(
            usedHeapMb = 512,
            maxHeapMb = 512,
            nativeHeapMb = 999,
            peakUsedHeapMb = 512,
            peakNativeHeapMb = 999,
        )

        listOf(
            formatSessionTotals(session),
            formatSessionLatency(session),
            formatWindowSummary(window),
            formatMemory(memory),
            SCREEN_COLUMNS_HEADER_LINE,
            CPU_COLUMNS_HEADER_LINE + ATTENTION_MARKER,
        ).forEach { row -> assertTrue(row.length <= PANEL_TEXT_COLUMNS, "${row.length} columns: $row") }
    }

    @Test
    fun `a screen reader hears the state and not every row`() {
        val window = FrameWindowStats.of(fps = 55, jankPercent = 33.3f)

        assertEquals("FrameHUD, 55 FPS, jank 33%", formatSpoken(window, isFrozen = false))
        assertEquals("FrameHUD, frozen, 55 FPS, jank 33%", formatSpoken(window, isFrozen = true))
    }

    @Test
    fun `numbers use dots in any locale`() {
        withLocale(Locale.GERMANY) {
            assertEquals(
                "ui 60/s · 16.7ms",
                formatTiming(choreographerTicksPerSecond = 60, frameBudgetMs = 16.7f),
            )
            assertEquals("jank   7.5%", formatJankShort(7.5f))
            val row = formatMetricLine(label = "draw", value = MetricValue.of(currentMs = 1.5f, averageMs = 2.5f))
            assertFalse(row.contains(','), row)
        }
    }

    private fun sessionTotals(durationMs: Long): String =
        formatSessionTotals(IntervalStats.of(frames = 120, durationMs = durationMs))

    private fun withLocale(locale: Locale, block: () -> Unit) {
        val previous = Locale.getDefault()
        Locale.setDefault(locale)
        try {
            block()
        } finally {
            Locale.setDefault(previous)
        }
    }
}
