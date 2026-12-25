// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.internal

import com.timkrest.framehud.internal.MeasuredWindows.CountedScreen
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MeasuredWindowsTest {

    private val listenedTo = mutableListOf<Any>()

    private val windows = MeasuredWindows<Any>(
        refreshRateOf = { RefreshRate(displayId = 0, readHz = { 60f }) },
        listen = { listenedTo += it },
        stopListening = { listenedTo -= it },
    )

    private val window = Any()

    private val otherWindow = Any()

    @Test
    fun `a window handed over and then focused is listened to once`() {
        windows.claim(window)
        windows.claim(window)

        assertEquals(listOf(window), listenedTo)
    }

    @Test
    fun `a window stays listened to until it is released`() {
        val release = windows.releaseUnlessClaimedAgain(windows.claim(window))
        assertEquals(listOf(window), listenedTo)
        assertTrue(windows.mayReport())

        release()

        assertEquals(emptyList(), listenedTo)
        assertFalse(windows.mayReport())
    }

    @Test
    fun `a window claimed again survives the release of its earlier visit`() {
        val releaseOfTheFirstVisit = windows.releaseUnlessClaimedAgain(windows.claim(window))
        val releaseOfTheSecondVisit = windows.releaseUnlessClaimedAgain(windows.claim(window))

        releaseOfTheFirstVisit()
        assertEquals(listOf(window), listenedTo)

        releaseOfTheSecondVisit()
        assertEquals(emptyList(), listenedTo)
    }

    @Test
    fun `a screen ends with the last window counted on it`() {
        val first = windows.claim(window)
        val second = windows.claim(otherWindow)
        windows.count(first, CountedScreen("promo"))
        windows.count(second, CountedScreen("promo"))

        assertNull(windows.count(first, on = null))
        assertEquals("promo", windows.count(second, on = null))
    }

    @Test
    fun `a collected window ends its screen once`() {
        val collected = windows.claim(window)
        windows.count(collected, CountedScreen("promo"))
        collected.clear()

        assertEquals(listOf("promo"), windows.takeEndedScreens())
        assertEquals(emptyList(), windows.takeEndedScreens())
        assertFalse(windows.mayReport())
    }

    @Test
    fun `the same frame reported twice in a row is a repeat`() {
        val measured = windows.claim(window)

        assertFalse(measured.hasReported(frameStartNs = 100))
        assertTrue(measured.hasReported(frameStartNs = 100))
        assertFalse(measured.hasReported(frameStartNs = 200))
    }
}
