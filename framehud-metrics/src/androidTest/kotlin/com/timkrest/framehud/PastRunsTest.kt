// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud

import android.app.Application
import android.os.SystemClock
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.timkrest.framehud.internal.historyFile
import com.timkrest.framehud.shared.BlankActivity
import com.timkrest.framehud.shared.await
import com.timkrest.framehud.shared.awaitUntil
import com.timkrest.framehud.shared.drawFrames
import com.timkrest.framehud.shared.pollFor
import com.timkrest.framehud.shared.runOnMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.test.fail

@RunWith(AndroidJUnit4::class)
class PastRunsTest {

    private val application: Application
        get() = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as Application

    @Before
    fun startKeepingRuns() {
        historyFile(application).delete()
        setKeptRuns(KEPT_RUNS)
        FrameHud.reset()
    }

    @After
    fun stopKeepingRuns() {
        setKeptRuns(0)
        historyFile(application).delete()
    }

    @Test
    fun aRunIsInHistoryAfterAReset() {
        ActivityScenario.launch(BlankActivity::class.java).use { scenario ->
            scenario.drawFrames(FRAMES)
        }
        assertTrue(awaitUntil { historyFile(application).exists() }, "leaving the app wrote no run")
        runOnMain { FrameHud.reset() }

        val previous = awaitRecordedRun()
        val session = assertNotNull(previous.interval(IntervalId.Session), "the run recorded no session")
        assertTrue(session.stats.frames > 0, "the run recorded no frame")
    }

    @Test
    fun recreatingTheActivityWritesNoRun() {
        ActivityScenario.launch(BlankActivity::class.java).use { scenario ->
            startRunWithoutRecord()
            scenario.drawFrames(FRAMES)

            scenario.recreate()
            scenario.drawFrames(FRAMES)
            SystemClock.sleep(LONGER_THAN_A_WRITE_MS)

            assertFalse(historyFile(application).exists(), "recreating the activity wrote a run")
        }
    }

    private fun startRunWithoutRecord() {
        runOnMain { FrameHud.reset() }
        SystemClock.sleep(LONGER_THAN_A_WRITE_MS)
        historyFile(application).delete()
    }

    private fun setKeptRuns(kept: Int) {
        runOnMain {
            FrameHud.config = FrameHud.config.copy(keptRuns = kept)
        }
    }

    private fun awaitRecordedRun(): RecordedRun =
        pollFor { await { FrameHud.history() }.firstOrNull() } ?: fail("the run that ended is not history")

    private companion object {
        const val FRAMES = 30
        const val KEPT_RUNS = 5
        const val LONGER_THAN_A_WRITE_MS = 500L
    }
}
