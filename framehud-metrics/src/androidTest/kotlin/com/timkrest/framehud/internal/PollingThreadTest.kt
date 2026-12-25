// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.internal

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@RunWith(AndroidJUnit4::class)
class PollingThreadTest {

    private val poller = PollingThread("framehud-polling-test")

    private val published = AtomicInteger()

    private val started = CountDownLatch(1)
    private val released = CountDownLatch(1)
    private val finished = CountDownLatch(1)

    @After
    fun stopPolling() {
        released.countDown()
        poller.quit()
    }

    @Test
    fun aFinishedPollPublishesItsResult() {
        startHeldPoll()

        finishHeldPoll()

        assertEquals(1, published.get())
    }

    @Test
    fun aPollInFlightPublishesNothingAfterQuitting() {
        startHeldPoll()

        poller.quit()
        finishHeldPoll()

        assertEquals(0, published.get())
    }

    @Test
    fun aPollInFlightPublishesNothingOverAReset() {
        startHeldPoll()

        poller.discardPollInFlight { published.set(RESET) }
        finishHeldPoll()

        assertEquals(RESET, published.get())
    }

    private fun startHeldPoll() {
        poller.startPolling { poll ->
            started.countDown()
            released.await()
            poll.publish { published.incrementAndGet() }
            finished.countDown()
            NEVER_AGAIN_MS
        }
        assertTrue(started.await(TIMEOUT_MS, TimeUnit.MILLISECONDS), "the poll never started")
    }

    private fun finishHeldPoll() {
        released.countDown()
        assertTrue(finished.await(TIMEOUT_MS, TimeUnit.MILLISECONDS), "the poll never finished")
    }

    private companion object {
        const val RESET = -1
        const val TIMEOUT_MS = 5_000L
        const val NEVER_AGAIN_MS = 600_000L
    }
}
