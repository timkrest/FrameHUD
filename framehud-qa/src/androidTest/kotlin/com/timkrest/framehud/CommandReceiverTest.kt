// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.timkrest.framehud.internal.baselineFile
import com.timkrest.framehud.internal.historyFile
import com.timkrest.framehud.shared.BlankActivity
import com.timkrest.framehud.shared.awaitCollectorStarted
import com.timkrest.framehud.shared.drawFrames
import com.timkrest.framehud.shared.drawRunWithoutDroppedReports
import com.timkrest.framehud.shared.pollFor
import com.timkrest.framehud.shared.runOnMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

@RunWith(AndroidJUnit4::class)
class CommandReceiverTest {

    private val targetContext: Context get() = InstrumentationRegistry.getInstrumentation().targetContext

    private val application: Application get() = targetContext.applicationContext as Application

    @Before
    fun resetCollector() {
        FrameHud.reset()
    }

    @After
    fun clearDebugState() {
        runOnMain {
            FrameHud.screen = null
            FrameHud.mark = null
            FrameHud.context = emptyMap()
            FrameHud.config = FrameHud.config.copy(keptRuns = 0)
        }
        FrameHud.baselineOverride = null
        baselineFile(application).delete()
        historyFile(application).delete()
    }

    @Test
    fun theScreenCommandSetsTheScreen() {
        val result = broadcast(
            Intent(FrameHudCommandReceiver.ACTION_SCREEN)
                .putExtra(FrameHudCommandReceiver.EXTRA_NAME, "product/{id}"),
        )

        assertEquals("screen product/{id}", result)
        assertEquals("product/{id}", FrameHud.screen)
    }

    @Test
    fun anInvalidNameIsRejected() {
        runOnMain { FrameHud.screen = "cart" }

        listOf(" ", "q".repeat(TOO_LONG_FOR_A_TRACE)).forEach { name ->
            val result = assertNotNull(
                broadcast(
                    Intent(FrameHudCommandReceiver.ACTION_SCREEN)
                        .putExtra(FrameHudCommandReceiver.EXTRA_NAME, name),
                ),
                "the command never answered",
            )

            assertTrue(result.startsWith("failed:"), result)
            assertEquals("cart", FrameHud.screen, "a name FrameHud refused cleared the one already set")
        }
    }

    @Test
    fun theContextCommandReadsStringExtras() {
        broadcast(
            Intent(FrameHudCommandReceiver.ACTION_CONTEXT)
                .putExtra("variant", "b")
                .putExtra("scenario", "smoke")
                .putExtra("blank", " ")
                .putExtra("dropped", 7),
        )

        assertEquals(mapOf("variant" to "b", "scenario" to "smoke"), FrameHud.context)

        broadcast(Intent(FrameHudCommandReceiver.ACTION_CONTEXT))
        assertEquals(emptyMap(), FrameHud.context)
    }

    @Test
    fun theExportCommandReturnsTheReportPath() {
        ActivityScenario.launch(BlankActivity::class.java).use {
            awaitCollectorStarted()

            val result = assertNotNull(broadcast(Intent(FrameHudCommandReceiver.ACTION_EXPORT)))
            assertTrue(result.endsWith(".json"), "expected a report path, got $result")
            assertTrue(File(result).length() > 0L, "the exported report is empty")
        }
    }

    @Test
    fun theBaselineCommandReturnsTheBaselinePath() {
        ActivityScenario.launch(BlankActivity::class.java).use { scenario ->
            awaitCollectorStarted()
            scenario.drawRunWithoutDroppedReports(FRAMES)

            val result = assertNotNull(broadcast(Intent(FrameHudCommandReceiver.ACTION_BASELINE)))
            assertTrue(result.endsWith("baseline.json"), "expected a baseline path, got $result")
            assertTrue(File(result).length() > 0L, "the baseline is empty")
        }
    }

    @Test
    fun theHistoryCommandReportsThatRunsAreNotKept() {
        ActivityScenario.launch(BlankActivity::class.java).use {
            awaitCollectorStarted()

            assertEquals("no runs kept, keptRuns is 0", broadcast(Intent(FrameHudCommandReceiver.ACTION_HISTORY)))
        }
    }

    @Test
    fun theHistoryCommandReturnsTheHistoryPath() {
        runOnMain { FrameHud.config = FrameHud.config.copy(keptRuns = KEPT_RUNS) }
        ActivityScenario.launch(BlankActivity::class.java).use { scenario ->
            scenario.drawFrames(FRAMES)
        }
        assertTrue(pollFor { historyFile(application).takeIf { it.exists() } } != null, "leaving the app wrote no run")
        runOnMain { FrameHud.reset() }

        val result = pollFor {
            broadcast(Intent(FrameHudCommandReceiver.ACTION_HISTORY))?.takeIf { it.endsWith("history.json") }
        }
        assertNotNull(result, "the history command never named the file")
        assertTrue(File(result).length() > 0L, "the history is empty")
    }

    private fun broadcast(intent: Intent): String? {
        val done = CountDownLatch(1)
        val resultData = AtomicReference<String?>()
        targetContext.sendOrderedBroadcast(
            intent.setPackage(targetContext.packageName),
            null,
            object : BroadcastReceiver() {
                override fun onReceive(context: Context, received: Intent) {
                    resultData.set(getResultData())
                    done.countDown()
                }
            },
            null,
            0,
            null,
            null,
        )
        assertTrue(done.await(COLD_START_AND_DELIVERY_MS, TimeUnit.MILLISECONDS), "the broadcast was never delivered")
        return resultData.get()
    }

    private companion object {
        const val COLD_START_AND_DELIVERY_MS = 60_000L
        const val FRAMES = 30
        const val KEPT_RUNS = 3
        const val TOO_LONG_FOR_A_TRACE = 111
    }
}
