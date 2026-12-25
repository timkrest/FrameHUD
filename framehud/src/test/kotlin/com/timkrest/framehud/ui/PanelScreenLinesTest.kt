// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.ui

import com.timkrest.framehud.IntervalId
import com.timkrest.framehud.IntervalReport
import com.timkrest.framehud.IntervalStats
import org.junit.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PanelScreenLinesTest {

    @Test
    fun `a screen row has its name and numbers`() {
        val line = rows(screen("cart", frames = 640, jankPercent = 18.4f, p95FrameMs = 31.2f, frozenFrames = 2))
            .single()

        assertContains(line, "cart")
        assertContains(line, "640")
        assertContains(line, "18.4")
        assertContains(line, "31.2")
        assertTrue(line.endsWith("2"), line)
    }

    @Test
    fun `a long screen name is cut`() {
        val line = rows(screen("settings/notifications/email")).single()

        assertTrue(line.startsWith("settings/notificati$ELLIPSIS "), line)
    }

    @Test
    fun `the table is as wide as the panel`() {
        val line = rows(screen("settings/notifications/email", frames = 12_345, jankPercent = 100f, p95FrameMs = 700.5f))
            .single()

        assertEquals(PANEL_TEXT_COLUMNS, SCREEN_COLUMNS_HEADER_LINE.length)
        assertEquals(PANEL_TEXT_COLUMNS, line.length, line)
    }

    @Test
    fun `hidden screens are shown as a number`() {
        val screens = List(12) { screen("screen$it") }

        assertEquals(formatMoreScreens(4), rows(*screens.toTypedArray()).last())
    }

    @Test
    fun `an empty run says so`() {
        assertEquals(listOf(LABEL_NO_SCREENS), rows())
    }

    private fun rows(vararg screens: IntervalReport): List<String> =
        buildScreenLines(screens.toList()).map { it.text } - SCREEN_COLUMNS_HEADER_LINE

    private fun screen(
        name: String,
        frames: Int = 100,
        jankPercent: Float = 0f,
        p95FrameMs: Float = 0f,
        frozenFrames: Int = 0,
    ) = IntervalReport.of(
        id = IntervalId.Screen(name),
        stats = IntervalStats.of(
            frames = frames,
            jankPercent = jankPercent,
            p95FrameMs = p95FrameMs,
            frozenFrames = frozenFrames,
        ),
    )
}
