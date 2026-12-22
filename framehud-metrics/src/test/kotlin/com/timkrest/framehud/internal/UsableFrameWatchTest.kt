// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.internal

import com.timkrest.framehud.internal.UsableFrameWatch.UsableFrame
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class UsableFrameWatchTest {

    private val clock = TestMetricsClock()
    private val watch = UsableFrameWatch<Any>(clock)
    private val window = Any()

    @Test
    fun `the first frame after the report is measured`() {
        val start = ScreenStart(startedAtNs = ms(0))
        watch.expectScreen(window, screen = "home", start = start)
        clock.nanos = ms(100)
        watch.reportUsable(start)

        assertEquals(UsableFrame(110f, "home"), watch.onFrame(window, frameEndNs = ms(110)))
    }

    @Test
    fun `a frame before the report is ignored`() {
        val start = ScreenStart(startedAtNs = ms(0))
        watch.expectScreen(window, screen = "home", start = start)
        clock.nanos = ms(100)
        watch.reportUsable(start)

        assertNull(watch.onFrame(window, frameEndNs = ms(90)))
        assertEquals(UsableFrame(116f, "home"), watch.onFrame(window, frameEndNs = ms(116)))
    }

    @Test
    fun `a frame without a report is ignored`() {
        watch.expectScreen(window, screen = "home", start = ScreenStart(startedAtNs = ms(0)))

        assertNull(watch.onFrame(window, frameEndNs = ms(50)))
    }

    @Test
    fun `a screen is measured once`() {
        watch.expectScreen(window, screen = "home", start = ScreenStart(startedAtNs = ms(0)))
        watch.reportUsable()
        watch.onFrame(window, frameEndNs = ms(10))

        watch.reportUsable()
        assertNull(watch.onFrame(window, frameEndNs = ms(20)))
    }

    @Test
    fun `a report for a restarted screen is ignored`() {
        val launch = ScreenStart(startedAtNs = ms(0))
        watch.expectScreen(window, screen = "home", start = launch)
        watch.restartScreen("checkout")
        watch.reportUsable(launch)

        assertNull(watch.onFrame(window, frameEndNs = ms(10)))
    }

    @Test
    fun `a rename after the report cancels it`() {
        watch.expectScreen(window, screen = "home", start = ScreenStart(startedAtNs = ms(0)))
        watch.reportUsable()
        watch.restartScreen("checkout")

        assertNull(watch.onFrame(window, frameEndNs = ms(10)))
    }

    @Test
    fun `a report for a replaced screen is ignored`() {
        val previous = ScreenStart(startedAtNs = ms(0))
        watch.expectScreen(window, screen = "home", start = previous)
        val nextWindow = Any()
        watch.expectScreen(nextWindow, screen = "checkout", start = ScreenStart(startedAtNs = ms(0)))
        watch.reportUsable(previous)

        assertNull(watch.onFrame(nextWindow, frameEndNs = ms(10)))
    }

    @Test
    fun `a report without a start applies to the current screen`() {
        watch.expectScreen(window, screen = "home", start = ScreenStart(startedAtNs = ms(0)))
        watch.reportUsable()

        assertEquals(UsableFrame(10f, "home"), watch.onFrame(window, frameEndNs = ms(10)))
    }

    @Test
    fun `a restarted screen is measured again`() {
        watch.expectScreen(window, screen = "home", start = ScreenStart(startedAtNs = ms(0)))
        watch.reportUsable()
        watch.onFrame(window, frameEndNs = ms(10))

        clock.nanos = ms(500)
        watch.restartScreen("checkout")
        watch.reportUsable()

        assertEquals(UsableFrame(40f, "checkout"), watch.onFrame(window, frameEndNs = ms(540)))
    }

    @Test
    fun `a frame from an old window is ignored`() {
        watch.expectScreen(window, screen = "home", start = ScreenStart(startedAtNs = ms(0)))
        watch.reportUsable()

        assertNull(watch.onFrame(Any(), frameEndNs = ms(10)))
        assertEquals(UsableFrame(12f, "home"), watch.onFrame(window, frameEndNs = ms(12)))
    }

    @Test
    fun `a forgotten screen reports nothing`() {
        val start = ScreenStart(startedAtNs = ms(0))
        watch.expectScreen(window, screen = "home", start = start)
        watch.forgetScreen()
        watch.reportUsable(start)

        assertNull(watch.onFrame(window, frameEndNs = ms(10)))
    }

    private fun ms(value: Long): Long = value * 1_000_000L
}
