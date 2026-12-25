// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.internal

import android.app.Activity
import org.junit.Test
import kotlin.test.assertEquals

class ActivityTrackerTest {

    private var timesAppLeft = 0

    private val tracker = ActivityTracker(onFocused = { _, _ -> }, onLost = {}, onAppLeft = { timesAppLeft++ })

    @Test
    fun `stopping the last started activity leaves the app`() {
        val only = TestActivity()
        tracker.onActivityStarted(only)

        tracker.onActivityStopped(only)

        assertEquals(1, timesAppLeft)
    }

    @Test
    fun `moving to another activity does not leave the app`() {
        val first = TestActivity()
        tracker.onActivityStarted(first)

        tracker.onActivityStarted(TestActivity())
        tracker.onActivityStopped(first)

        assertEquals(0, timesAppLeft)
    }

    @Test
    fun `rotating the only activity does not leave the app`() {
        val rotated = TestActivity(changesConfiguration = true)
        tracker.onActivityStarted(rotated)

        tracker.onActivityStopped(rotated)

        assertEquals(0, timesAppLeft)
    }

    private class TestActivity(private val changesConfiguration: Boolean = false) : Activity() {
        override fun isChangingConfigurations(): Boolean = changesConfiguration
    }
}
