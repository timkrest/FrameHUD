// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.internal

import android.os.Handler
import android.os.HandlerThread
import android.os.Process
import androidx.annotation.AnyThread
import java.util.concurrent.Executor

@AnyThread
internal class EventThread : Executor {

    private val handler by lazy {
        Handler(HandlerThread(EVENT_THREAD_NAME, Process.THREAD_PRIORITY_BACKGROUND).apply { start() }.looper)
    }

    override fun execute(delivery: Runnable) {
        handler.post(delivery)
    }

    companion object {
        const val EVENT_THREAD_NAME = "framehud-events"
    }
}
