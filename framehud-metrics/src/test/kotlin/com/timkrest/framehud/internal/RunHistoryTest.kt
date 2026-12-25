// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.internal

import com.timkrest.framehud.ExitReason
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.Test
import java.io.File
import java.io.IOException
import kotlin.coroutines.CoroutineContext
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs

class RunHistoryTest {

    private var stored = emptyList<StoredRun>()

    private var isReadable = true

    private var failure: Throwable? = null

    private var ended: () -> List<RunExit> = ::emptyList

    private val history = runHistory(Dispatchers.Unconfined)

    @Test
    fun `writing the same run again replaces it`() {
        history.record(runNumber = 1, recordedAtEpochMs = 100L)
        history.record(runNumber = 1, recordedAtEpochMs = 200L)

        assertEquals(listOf(200L), recordedAt())
    }

    @Test
    fun `a new run is added before the old one`() {
        history.record(runNumber = 1, recordedAtEpochMs = 100L)
        history.record(runNumber = 2, recordedAtEpochMs = 200L)

        assertEquals(listOf(200L, 100L), recordedAt())
    }

    @Test
    fun `the oldest run is dropped over the limit`() {
        repeat(4) { history.record(runNumber = it, recordedAtEpochMs = it + 1L, keptRuns = 2) }

        assertEquals(listOf(4L, 3L), recordedAt())
    }

    @Test
    fun `queued writes do not lose runs`() {
        val queued = Queued()
        val history = runHistory(queued)

        history.record(runNumber = 1, recordedAtEpochMs = 100L)
        history.record(runNumber = 2, recordedAtEpochMs = 200L)
        queued.runAll()

        assertEquals(listOf(200L, 100L), recordedAt())
    }

    @Test
    fun `an unreadable history is not overwritten`() {
        isReadable = false

        history.record(runNumber = 1, recordedAtEpochMs = 100L)

        assertEquals(emptyList(), stored)
        assertIs<IOException>(failure)
    }

    @Test
    fun `reading an unreadable history fails`() {
        isReadable = false

        assertFailsWith<IOException> { runBlocking { history.recorded(FILE) { runId(1) } } }
    }

    @Test
    fun `the current run is not in the history`() {
        history.record(runNumber = 1, recordedAtEpochMs = 100L)

        assertEquals(emptyList(), runBlocking { history.recorded(FILE) { runId(1) } })
    }

    @Test
    fun `a run started and saved while the history is read is not in it`() {
        history.record(runNumber = 1, recordedAtEpochMs = 100L)
        var current = 1
        val queued = Queued()
        val reading = runHistory(queued)
        val read = CoroutineScope(Dispatchers.Unconfined).async { reading.recorded(FILE) { runId(current) } }

        current = 2
        history.record(runNumber = 2, recordedAtEpochMs = 200L)
        queued.runAll()

        assertEquals(listOf(100L), runBlocking { read.await() }.map { it.recordedAtEpochMs })
    }

    @Test
    fun `a run from another process with the same number is in the history`() {
        history.record(runNumber = 1, recordedAtEpochMs = 100L)
        val nextProcess = runHistory(Dispatchers.Unconfined)

        val read = runBlocking { nextProcess.recorded(FILE) { "4e5f6a7b:1" } }

        assertEquals(listOf(100L), read.map { it.recordedAtEpochMs })
    }

    @Test
    fun `reading the history adds and saves exits`() {
        stored = listOf(storedRun(runId = "before:1", recordedAtEpochMs = 100L))
        val exit = processExit(endedAtEpochMs = 300L)
        ended = { listOf(RunExit(runId = "before:1", exit = exit)) }

        val read = runBlocking { history.recorded(FILE) { runId(1) } }

        assertEquals(exit, read.single().exit)
        assertEquals(exit, stored.single().run.exit)
    }

    @Test
    fun `the first write saves exits of earlier runs`() {
        stored = listOf(storedRun(runId = "before:1", recordedAtEpochMs = 100L))
        ended = { listOf(RunExit(runId = "before:1", exit = processExit(endedAtEpochMs = 300L))) }

        history.record(runNumber = 1, recordedAtEpochMs = 400L)

        assertEquals(listOf(null, ExitReason.ANR), stored.map { it.run.exit?.reason })
    }

    @Test
    fun `a run is saved when exits cannot be read`() {
        ended = { throw SecurityException("not this package") }

        history.record(runNumber = 1, recordedAtEpochMs = 100L)

        assertEquals(listOf(100L), recordedAt())
    }

    private fun runHistory(dispatcher: CoroutineDispatcher) = RunHistory(
        queue = CoroutineScope(dispatcher + CoroutineExceptionHandler { _, error -> failure = error }),
        read = { if (isReadable) stored else throw IOException("the file is busy") },
        write = { _, runs -> stored = runs },
        exits = { ended() },
    )

    private fun RunHistory.record(runNumber: Int, recordedAtEpochMs: Long, keptRuns: Int = 5) {
        record(
            keptRuns = keptRuns,
            runId = runId(runNumber),
            file = { FILE },
            run = { recordedRun(recordedAtEpochMs = recordedAtEpochMs) },
        )
    }

    private fun runId(runNumber: Int): String = "$PROCESS:$runNumber"

    private fun recordedAt(): List<Long> = stored.map { it.run.recordedAtEpochMs }

    private class Queued : CoroutineDispatcher() {

        private val waiting = ArrayDeque<Runnable>()

        override fun dispatch(context: CoroutineContext, block: Runnable) {
            waiting.addLast(block)
        }

        fun runAll() {
            while (waiting.isNotEmpty()) waiting.removeFirst().run()
        }
    }

    private companion object {
        val FILE = File("history.json")
        const val PROCESS = "0a1b2c3d"
    }
}
