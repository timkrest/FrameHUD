// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.internal

import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame

class FirstFrameWatchTest {

    private val clock = TestMetricsClock()
    private val watch = FirstFrameWatch<Any>(clock)
    private val window = Any()
    private val creation = ScreenStart(startedAtNs = 0L, precedesCreation = true)
    private val origin = EventOrigin(screen = "home", mark = null, context = emptyMap())

    @Test
    fun `a report that follows the commit gives the time`() {
        watch.expect(window, creation)
        commitAt(ms(100))

        clock.nanos = ms(130)
        assertNull(watch.committedWithoutReport())
        assertEquals(95f, watch.reported(window, frameEndNs = ms(95))?.timeToDisplayMs)
    }

    @Test
    fun `a report that never comes leaves the time of the commit`() {
        watch.expect(window, creation)
        commitAt(ms(100))

        clock.nanos = ms(100) + FirstFrameWatch.REPORT_FOLLOWS_COMMIT_WITHIN_NS
        assertEquals(100f, watch.committedWithoutReport()?.timeToDisplayMs)
    }

    @Test
    fun `a first frame is measured once`() {
        watch.expect(window, creation)
        commitAt(ms(100))
        clock.nanos = ms(100) + FirstFrameWatch.REPORT_FOLLOWS_COMMIT_WITHIN_NS

        watch.committedWithoutReport()
        assertNull(watch.reported(window, frameEndNs = ms(95)))
        assertNull(watch.committedWithoutReport())
    }

    @Test
    fun `a frame that was not displayed yet is waited for`() {
        watch.expect(window, creation)

        clock.nanos = ms(5_000)
        assertNull(watch.committedWithoutReport())
    }

    @Test
    fun `another window does not end the wait`() {
        watch.expect(window, creation)

        assertNull(watch.reported(Any(), frameEndNs = ms(50)))
        assertEquals(95f, watch.reported(window, frameEndNs = ms(95))?.timeToDisplayMs)
    }

    @Test
    fun `a commit of the previous screen is ignored`() {
        watch.expect(window, creation)
        watch.expect(Any(), ScreenStart(startedAtNs = ms(200), precedesCreation = true))
        commitAt(ms(210))

        clock.nanos = ms(5_000)
        assertNull(watch.committedWithoutReport())
    }

    @Test
    fun `a screen that ends right after the commit keeps its first frame`() {
        watch.expect(window, creation)
        commitAt(ms(100))

        assertEquals(100f, watch.committed()?.timeToDisplayMs)
        assertNull(watch.reported(window, frameEndNs = ms(95)))
    }

    @Test
    fun `a screen that ends before the commit has no first frame`() {
        watch.expect(window, creation)

        assertNull(watch.committed())
        watch.forget()
        commitAt(ms(100))
        clock.nanos = ms(5_000)
        assertNull(watch.committedWithoutReport())
    }

    @Test
    fun `a screen renamed before the commit still waits for its first frame`() {
        watch.expect(window, creation)

        assertNull(watch.committed())
        commitAt(ms(100))
        assertEquals(100f, watch.committed()?.timeToDisplayMs)
    }

    @Test
    fun `a report after the commit keeps the origin of the commit`() {
        watch.expect(window, creation)
        commitAt(ms(100))

        assertSame(origin, watch.reported(window, frameEndNs = ms(95))?.originAtCommit)
    }

    private fun commitAt(nanos: Long) {
        clock.nanos = nanos
        watch.onFrameCommitted(creation, origin)
    }

    private fun ms(value: Long): Long = value * 1_000_000L
}
