// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.ui

import com.timkrest.framehud.DisplayInfo
import com.timkrest.framehud.FrameWindowStats
import com.timkrest.framehud.IntervalReport
import com.timkrest.framehud.MemoryStats
import com.timkrest.framehud.PerformanceMetrics
import com.timkrest.framehud.ProcessStats
import com.timkrest.framehud.ThermalStats
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class PanelContentTest {

    @Test
    fun `the header names what the readings are held by`() {
        assertEquals(LABEL_HEADER_FROZEN, statusOf(view = PanelView.SCREENS, isFrozen = true, activeMark = MARK))
        assertEquals(LABEL_HEADER_SCREENS, statusOf(view = PanelView.SCREENS, activeMark = MARK))
        assertEquals(formatMark(MARK), statusOf(activeMark = MARK))
        assertEquals(formatTiming(TICKS_PER_SECOND, PerformanceMetrics.EMPTY.window.frameBudgetMs), statusOf())
    }

    @Test
    fun `an emulator is named before the status`() {
        assertEquals(LABEL_EMULATOR, readings(isEmulator = true).status.first().text.trim())
    }

    @Test
    fun `the screens replace the chart and the rows`() {
        assertNotNull(readings().charted)

        val screens = readings(view = PanelView.SCREENS)
        assertNull(screens.charted)
        assertEquals(listOf(SCREEN_COLUMNS_HEADER_LINE, LABEL_NO_SCREENS), screens.lines.map { it.text })
    }

    @Test
    fun `the smallest view stays small over the screens`() {
        assertIs<PanelContent.Mini>(content(view = PanelView.SCREENS, detail = PanelDetail.MINI))
    }

    @Test
    fun `the fps are judged by the rate the system asks of the app`() {
        val atHalfTheDisplayRate = PerformanceMetrics.of(
            window = FrameWindowStats.of(fps = 60),
            display = DisplayInfo.of(refreshRateHz = 120f, frameBudgetMs = 16.6f),
        )

        assertEquals(TextGood, assertIs<PanelContent.Readings>(content(metrics = atHalfTheDisplayRate)).fps.color)
        val mini = assertIs<PanelContent.Mini>(content(metrics = atHalfTheDisplayRate, detail = PanelDetail.MINI))
        assertEquals(TextGood, mini.summary.first().color)
    }

    private fun statusOf(
        view: PanelView = PanelView.METRICS,
        isFrozen: Boolean = false,
        activeMark: String? = null,
    ): String = readings(view = view, isFrozen = isFrozen, activeMark = activeMark).status.single().text

    private fun readings(
        view: PanelView = PanelView.METRICS,
        isFrozen: Boolean = false,
        activeMark: String? = null,
        isEmulator: Boolean = false,
    ): PanelContent.Readings = assertIs(
        content(view = view, isFrozen = isFrozen, activeMark = activeMark, isEmulator = isEmulator),
    )

    private fun content(
        view: PanelView = PanelView.METRICS,
        metrics: PerformanceMetrics = PerformanceMetrics.EMPTY,
        detail: PanelDetail = PanelDetail.FULL,
        isFrozen: Boolean = false,
        activeMark: String? = null,
        isEmulator: Boolean = false,
    ): PanelContent = panelContent(
        readings = PanelReadings(
            metrics = metrics,
            memory = MemoryStats.EMPTY,
            thermal = ThermalStats.EMPTY,
            process = ProcessStats.EMPTY,
            counters = emptyList(),
        ),
        controls = PanelControls(view = view, detail = detail, isFrozen = isFrozen),
        choreographerTicksPerSecond = TICKS_PER_SECOND,
        activeMark = activeMark,
        screens = emptyList<IntervalReport>(),
        isEmulator = isEmulator,
    )

    private companion object {
        const val MARK = "scroll"
        const val TICKS_PER_SECOND = 60
    }
}
