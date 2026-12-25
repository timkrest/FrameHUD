// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.internal

import android.os.Handler
import android.os.HandlerThread
import android.os.Process
import androidx.annotation.AnyThread
import androidx.annotation.WorkerThread

@AnyThread
internal class PollingThread(private val threadName: String) {

    private val lock = Any()

    private var thread: HandlerThread? = null

    private var handler: Handler? = null

    private var generation = 0

    private var pollInFlight: Poll? = null

    fun startPolling(poll: (Poll) -> Long) {
        synchronized(lock) {
            val running = handler ?: start()
            val startedAs = ++generation
            running.post { pollAgain(running, startedAs, isFirst = true, poll) }
        }
    }

    fun stopPolling() {
        synchronized(lock) { generation++ }
    }

    fun quit() {
        synchronized(lock) {
            generation++
            pollInFlight = null
            thread?.quit()
            thread = null
            handler = null
        }
    }

    fun discardPollInFlight(andThen: () -> Unit) {
        synchronized(lock) {
            pollInFlight = null
            andThen()
        }
    }

    @WorkerThread
    private fun pollAgain(on: Handler, startedAs: Int, isFirst: Boolean, poll: (Poll) -> Long) {
        val current = Poll(isFirst)
        synchronized(lock) {
            if (startedAs != generation) return
            pollInFlight = current
        }
        val nextPollInMs = poll(current)
        on.postDelayed({ pollAgain(on, startedAs, isFirst = false, poll) }, nextPollInMs)
    }

    private fun start(): Handler {
        val started = HandlerThread(threadName, Process.THREAD_PRIORITY_BACKGROUND).apply { start() }
        thread = started
        return Handler(started.looper).also { handler = it }
    }

    inner class Poll(val isFirst: Boolean) {

        fun publish(result: () -> Unit) {
            synchronized(lock) { if (pollInFlight === this) result() }
        }
    }
}
