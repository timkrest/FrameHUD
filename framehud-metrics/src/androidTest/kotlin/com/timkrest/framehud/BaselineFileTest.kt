// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud

import android.app.Application
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.timkrest.framehud.internal.baselineFile
import com.timkrest.framehud.shared.BlankActivity
import com.timkrest.framehud.shared.await
import com.timkrest.framehud.shared.drawFrames
import com.timkrest.framehud.shared.drawRunWithoutDroppedReports
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@RunWith(AndroidJUnit4::class)
class BaselineFileTest {

    private val application: Application
        get() = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as Application

    @Before
    fun startClean() {
        FrameHud.baselineOverride = null
        baselineFile(application).delete()
        FrameHud.reset()
    }

    @After
    fun removeBaseline() {
        FrameHud.baselineOverride = null
        baselineFile(application).delete()
    }

    @Test
    fun aSavedBaselineReachesTheNextReport() {
        ActivityScenario.launch(BlankActivity::class.java).use { scenario ->
            scenario.drawRunWithoutDroppedReports(FRAMES)
            val saved = assertNotNull(await { FrameHud.saveBaseline() }, "a clean run was left out of the baseline")
            assertTrue(saved.entries.containsKey(IntervalId.Session), "the session never reached the baseline")
            assertTrue(baselineFile(application).length() > 0L, "the baseline file is empty")

            FrameHud.baselineOverride = null
            FrameHud.reset()
            scenario.drawFrames(FRAMES)

            val compared = assertIs<BaselineComparison.Compared>(await { FrameHud.compareWithBaseline() })
            assertNotNull(compared.interval(IntervalId.Session), "the session was not compared")

            val export = assertNotNull(await { FrameHud.exportSession() }, "nothing was collecting")
            assertContains(export.json.readText(), """"baseline":{"comparable":true""")
        }
    }

    @Test
    fun savingTwiceCountsTheRunOnce() {
        ActivityScenario.launch(BlankActivity::class.java).use { scenario ->
            scenario.drawRunWithoutDroppedReports(FRAMES)
            assertNotNull(await { FrameHud.saveBaseline() }, "a clean run was left out of the baseline")
            val afterTheFirstSave = baselineFile(application).readText()

            assertNull(await { FrameHud.saveBaseline() }, "the run joined the baseline twice")

            assertEquals(afterTheFirstSave, baselineFile(application).readText())
        }
    }

    private companion object {
        const val FRAMES = 30
    }
}
