// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.internal

import com.timkrest.framehud.internal.UsableFrameWatch.UsableFrame
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class UsableFrameWatchTest {

    private val watch = UsableFrameWatch<Any>()
    private val window = Any()

    @Test
    fun `the first frame after the report is measured`() {
        val start = ScreenStart(startedAtNs = ms(0))
        watch.expectScreen(window, screen = "home", start = start)
        watch.reportUsable(atNs = ms(100), start = start)

        assertEquals(UsableFrame(110f, "home"), watch.onFrame(window, drawStartNs = ms(100), frameEndNs = ms(110)))
    }

    @Test
    fun `a frame before the report is ignored`() {
        val start = ScreenStart(startedAtNs = ms(0))
        watch.expectScreen(window, screen = "home", start = start)
        watch.reportUsable(atNs = ms(100), start = start)

        assertNull(watch.onFrame(window, drawStartNs = ms(80), frameEndNs = ms(90)))
        assertEquals(UsableFrame(116f, "home"), watch.onFrame(window, drawStartNs = ms(106), frameEndNs = ms(116)))
    }

    @Test
    fun `a frame that began to draw before the report is ignored though it ended after it`() {
        val start = ScreenStart(startedAtNs = ms(0))
        watch.expectScreen(window, screen = "home", start = start)
        watch.reportUsable(atNs = ms(100), start = start)

        assertNull(watch.onFrame(window, drawStartNs = ms(99), frameEndNs = ms(110)))
        assertEquals(UsableFrame(126f, "home"), watch.onFrame(window, drawStartNs = ms(100), frameEndNs = ms(126)))
    }

    @Test
    fun `a frame without a report is ignored`() {
        watch.expectScreen(window, screen = "home", start = ScreenStart(startedAtNs = ms(0)))

        assertNull(watch.onFrame(window, drawStartNs = ms(40), frameEndNs = ms(50)))
    }

    @Test
    fun `a screen is measured once`() {
        watch.expectScreen(window, screen = "home", start = ScreenStart(startedAtNs = ms(0)))
        watch.reportUsable(atNs = ms(0))
        watch.onFrame(window, drawStartNs = ms(0), frameEndNs = ms(10))

        watch.reportUsable(atNs = ms(0))
        assertNull(watch.onFrame(window, drawStartNs = ms(10), frameEndNs = ms(20)))
    }

    @Test
    fun `a report for a restarted screen is ignored`() {
        val launch = ScreenStart(startedAtNs = ms(0))
        watch.expectScreen(window, screen = "home", start = launch)
        watch.restartScreen("checkout", atNs = ms(0))
        watch.reportUsable(atNs = ms(0), start = launch)

        assertNull(watch.onFrame(window, drawStartNs = ms(0), frameEndNs = ms(10)))
    }

    @Test
    fun `a rename after the report cancels it`() {
        watch.expectScreen(window, screen = "home", start = ScreenStart(startedAtNs = ms(0)))
        watch.reportUsable(atNs = ms(0))
        watch.restartScreen("checkout", atNs = ms(0))

        assertNull(watch.onFrame(window, drawStartNs = ms(0), frameEndNs = ms(10)))
    }

    @Test
    fun `a report for a replaced screen is ignored`() {
        val previous = ScreenStart(startedAtNs = ms(0))
        watch.expectScreen(window, screen = "home", start = previous)
        val nextWindow = Any()
        watch.expectScreen(nextWindow, screen = "checkout", start = ScreenStart(startedAtNs = ms(0)))
        watch.reportUsable(atNs = ms(0), start = previous)

        assertNull(watch.onFrame(nextWindow, drawStartNs = ms(0), frameEndNs = ms(10)))
    }

    @Test
    fun `a report without a start applies to the current screen`() {
        watch.expectScreen(window, screen = "home", start = ScreenStart(startedAtNs = ms(0)))
        watch.reportUsable(atNs = ms(0))

        assertEquals(UsableFrame(10f, "home"), watch.onFrame(window, drawStartNs = ms(0), frameEndNs = ms(10)))
    }

    @Test
    fun `a restarted screen is measured again`() {
        watch.expectScreen(window, screen = "home", start = ScreenStart(startedAtNs = ms(0)))
        watch.reportUsable(atNs = ms(0))
        watch.onFrame(window, drawStartNs = ms(0), frameEndNs = ms(10))

        watch.restartScreen("checkout", atNs = ms(500))
        watch.reportUsable(atNs = ms(500))

        assertEquals(UsableFrame(40f, "checkout"), watch.onFrame(window, drawStartNs = ms(530), frameEndNs = ms(540)))
    }

    @Test
    fun `a frame from an old window is ignored`() {
        watch.expectScreen(window, screen = "home", start = ScreenStart(startedAtNs = ms(0)))
        watch.reportUsable(atNs = ms(0))

        assertNull(watch.onFrame(Any(), drawStartNs = ms(0), frameEndNs = ms(10)))
        assertEquals(UsableFrame(12f, "home"), watch.onFrame(window, drawStartNs = ms(2), frameEndNs = ms(12)))
    }

    @Test
    fun `a forgotten screen reports nothing`() {
        val start = ScreenStart(startedAtNs = ms(0))
        watch.expectScreen(window, screen = "home", start = start)
        watch.forgetScreen()
        watch.reportUsable(atNs = ms(0), start = start)

        assertNull(watch.onFrame(window, drawStartNs = ms(0), frameEndNs = ms(10)))
    }

    private fun ms(value: Long): Long = value * 1_000_000L
}
