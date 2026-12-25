// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.internal

import android.os.SystemClock
import android.view.Window
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.timkrest.framehud.shared.AWAIT_TIMEOUT_MS
import com.timkrest.framehud.shared.awaitUntil
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@RunWith(AndroidJUnit4::class)
class MetricsSamplerTest {

    @Test
    fun postedWorkRunsOnTheMetricsThread() {
        val sampler = startSampler()
        val ranOn = ArrayBlockingQueue<String>(1)

        sampler.post { ranOn.put(Thread.currentThread().name) }

        assertEquals(MetricsSampler.METRICS_THREAD_NAME, ranOn.poll(AWAIT_TIMEOUT_MS, TimeUnit.MILLISECONDS))
    }

    @Test
    fun aFailedTaskDoesNotStopTheThread() {
        val sampler = startSampler()
        sampler.post { error("the metrics thread must survive this") }

        val survived = CountDownLatch(1)
        sampler.post(survived::countDown)

        assertTrue(survived.await(AWAIT_TIMEOUT_MS, TimeUnit.MILLISECONDS), "the thread died with the failing task")
    }

    @Test
    fun stoppingEndsAllTicks() {
        val ticks = AtomicInteger()
        val sampler = startSampler(onTick = ticks::incrementAndGet)

        sampler.startTicking()
        sampler.startTicking()
        awaitTicks(ticks, atLeast = 2)

        sampler.stopTicking()
        SystemClock.sleep(TICK_INTERVAL_MS * 3)
        val stoppedAt = ticks.get()
        SystemClock.sleep(TICK_INTERVAL_MS * 10)

        assertEquals(stoppedAt, ticks.get(), "a tick outlived stopTicking")
    }

    private fun startSampler(onTick: () -> Unit = {}): MetricsSampler = MetricsSampler(
        listener = IDLE_LISTENER,
        tickIntervalMs = TICK_INTERVAL_MS,
        onTick = onTick,
    )

    private fun awaitTicks(ticks: AtomicInteger, atLeast: Int) {
        assertTrue(awaitUntil { ticks.get() >= atLeast }, "the tick never ran")
    }

    private companion object {
        val IDLE_LISTENER = Window.OnFrameMetricsAvailableListener { _, _, _ -> }

        const val TICK_INTERVAL_MS = 25L
    }
}
