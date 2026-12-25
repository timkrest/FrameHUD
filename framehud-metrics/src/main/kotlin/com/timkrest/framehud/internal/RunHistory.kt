// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.internal

import android.app.Application
import android.os.Process
import androidx.annotation.AnyThread
import androidx.annotation.WorkerThread
import com.timkrest.framehud.RecordedRun
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import java.io.File
import java.util.concurrent.Executors

@AnyThread
internal class RunHistory(
    private val queue: CoroutineScope,
    private val read: (File) -> List<StoredRun> = ::readHistory,
    private val write: (File, List<StoredRun>) -> Unit = ::writeHistory,
    private val exits: () -> List<RunExit> = ::emptyList,
) {

    private var exitsRead = false

    fun record(keptRuns: Int, runId: String, file: () -> File, run: () -> RecordedRun) {
        queue.launch {
            val target = file()
            val recorded = StoredRun(runId, run())
            write(target, (listOf(recorded) + withExitsOnce(read(target)).withoutTheRun(runId)).take(keptRuns))
        }
    }

    suspend fun recorded(file: File, currentRunId: suspend () -> String): List<RecordedRun> = queue.async {
        val stored = read(file)
        val runs = withExitsOnce(stored)
        if (runs !== stored) guarded("keeping how earlier processes ended") { write(file, runs) }
        runs
    }.await().withoutTheRun(currentRunId()).map { it.run }

    private fun withExitsOnce(stored: List<StoredRun>): List<StoredRun> {
        if (exitsRead) return stored
        exitsRead = true
        return stored.withExits(guarded("reading how earlier processes ended", otherwise = emptyList(), exits))
    }

    private fun List<StoredRun>.withoutTheRun(runId: String): List<StoredRun> = filterNot { it.runId == runId }
}

internal fun oneAtATime(onFailure: (Throwable) -> Unit): CoroutineScope = CoroutineScope(
    SupervisorJob() +
        Executors.newSingleThreadExecutor { runnable ->
            Thread(
                {
                    Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND)
                    runnable.run()
                },
                "framehud-history",
            ).apply { isDaemon = true }
        }.asCoroutineDispatcher() +
        CoroutineExceptionHandler { _, error -> onFailure(error) },
)

@WorkerThread
internal fun measuredRun(application: Application, stats: RunStats): RecordedRun {
    val version = appVersion(application)
    return RecordedRun.of(
        recordedAtEpochMs = System.currentTimeMillis(),
        environment = stats.environment,
        appVersionName = version.name,
        appVersionCode = version.code,
        intervals = stats.intervals,
    )
}
