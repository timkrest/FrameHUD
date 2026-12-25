// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.internal

import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.timkrest.framehud.MainThreadBlock
import com.timkrest.framehud.shared.awaitUntil
import com.timkrest.framehud.shared.pollFor
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.atomic.AtomicLong
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@RunWith(AndroidJUnit4::class)
class MainThreadWatchdogTest {

    private val lastTickMs = AtomicLong(SystemClock.uptimeMillis())

    private val watchdog = MainThreadWatchdog(
        mainThread = Thread.currentThread(),
        lastTickMs = lastTickMs::get,
    )

    @After
    fun stopWatchdog() {
        watchdog.stop()
    }

    @Test
    fun aBlockedThreadIsSampled() {
        val block = awaitStackTakenHere()

        assertTrue(block.durationMs >= QUIET_FOR_MS, "the block lasted ${block.durationMs} ms")
    }

    @Test
    fun aDrawingThreadIsNotBlocked() {
        watchdog.startWatching()

        repeat(TICKS_TO_KEEP_DRAWING) {
            lastTickMs.set(SystemClock.uptimeMillis())
            SystemClock.sleep(POLL_INTERVAL_MS)
        }

        assertEquals(MainThreadBlock.NONE, watchdog.latestBlock)
    }

    @Test
    fun anOldBlockExpires() {
        val block = awaitStackTakenHere()

        watchdog.stopWatching()
        SystemClock.sleep(POLL_INTERVAL_MS * 4)
        assertEquals(
            block.stacksTaken,
            watchdog.latestBlock.stacksTaken,
            "the watch kept sampling after it stopped",
        )

        SystemClock.sleep(BLOCK_GOES_STALE_AFTER_MS)
        assertEquals(MainThreadBlock.NONE, watchdog.latestBlock)
    }

    @Test
    fun drawingEndsTheBlock() {
        awaitStackTakenHere()

        repeat(TICKS_TO_DRAW_AGAIN) {
            lastTickMs.set(SystemClock.uptimeMillis())
            SystemClock.sleep(POLL_INTERVAL_MS)
        }
        val ended = watchdog.latestBlock
        lastTickMs.set(SystemClock.uptimeMillis() - SHORT_STALL_MS)

        val next = awaitBlockOtherThan(ended)

        assertTrue(
            next.durationMs < ended.durationMs,
            "the next block carried on from the ${ended.durationMs} ms one that ended: $next",
        )
    }

    @Test
    fun aDrawBetweenSamplesEndsTheBlock() {
        awaitStackTakenHere()
        SystemClock.sleep(SAMPLING_BACKS_OFF_AFTER_MS)

        lastTickMs.set(SystemClock.uptimeMillis() - SHORT_STALL_MS)

        awaitBlockShorterThan(QUIET_FOR_MS)
    }

    @Test
    fun restartingMeasuresANewBlock() {
        val stalled = awaitStackTakenHere()

        watchdog.stopWatching()
        lastTickMs.set(SystemClock.uptimeMillis() - SHORT_STALL_MS)
        watchdog.startWatching()

        val next = awaitBlockOtherThan(stalled)

        assertTrue(
            next.durationMs < stalled.durationMs,
            "the watch resumed the ${stalled.durationMs} ms stall it was stopped in: $next",
        )
    }

    @Test
    fun restartingForgetsTheOldBlock() {
        awaitStackTakenHere()

        watchdog.stopWatching()
        lastTickMs.set(SystemClock.uptimeMillis())
        watchdog.startWatching()

        check(awaitUntil(SOONER_THAN_A_BLOCK_GOES_STALE_MS) { watchdog.latestBlock == MainThreadBlock.NONE }) {
            "the watch still explains jank with the block it took before it stopped"
        }
    }

    @Test
    fun aResetForgetsABlockThatEndedBeforeIt() {
        awaitStackTakenHere()
        lastTickMs.set(SystemClock.uptimeMillis())
        SystemClock.sleep(POLL_INTERVAL_MS)

        watchdog.reset()

        repeat(TICKS_TO_KEEP_DRAWING) {
            assertEquals(MainThreadBlock.NONE, watchdog.latestBlock, "a block of the run before explains jank of this one")
            lastTickMs.set(SystemClock.uptimeMillis())
            SystemClock.sleep(POLL_INTERVAL_MS)
        }
    }

    @Test
    fun theWatchdogWorksAfterAStop() {
        awaitStackTakenHere()

        watchdog.stop()
        SystemClock.sleep(BLOCK_GOES_STALE_AFTER_MS)

        awaitStackTakenHere()
    }

    private fun awaitBlockOtherThan(block: MainThreadBlock): MainThreadBlock =
        pollFor { watchdog.latestBlock.takeIf { it != block } }
            ?: error("the watch took no stack of the thread it left quiet for $SHORT_STALL_MS ms")

    private fun awaitBlockShorterThan(limitMs: Long): MainThreadBlock =
        pollFor { watchdog.latestBlock.takeIf { it != MainThreadBlock.NONE && it.durationMs < limitMs } }
            ?: error("the watch carried the stall before the draw into the $SHORT_STALL_MS ms one after it")

    private fun awaitStackTakenHere(): MainThreadBlock {
        lastTickMs.set(SystemClock.uptimeMillis())
        watchdog.startWatching()
        lastTickMs.set(SystemClock.uptimeMillis() - QUIET_FOR_MS)
        return pollFor { watchdog.latestBlock.takeIf { block -> block.calls.any { it.name.contains(TAKEN_HERE) } } }
            ?: error("no stack the watch took names $TAKEN_HERE, where this thread stood")
    }

    private companion object {
        const val TAKEN_HERE = "awaitStackTakenHere"
        const val QUIET_FOR_MS = 2_000L
        const val SHORT_STALL_MS = 400L
        const val POLL_INTERVAL_MS = 50L
        const val TICKS_TO_KEEP_DRAWING = 20
        const val TICKS_TO_DRAW_AGAIN = 8
        const val SAMPLING_BACKS_OFF_AFTER_MS = MainThreadWatchdog.MAX_SAMPLE_INTERVAL_MS * 2
        const val BLOCK_GOES_STALE_AFTER_MS = MainThreadWatchdog.BLOCK_EXPLAINS_JANK_FOR_MS + 100L
        const val SOONER_THAN_A_BLOCK_GOES_STALE_MS = MainThreadWatchdog.BLOCK_EXPLAINS_JANK_FOR_MS / 2
    }
}
