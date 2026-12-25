// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.sample

import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.timkrest.framehud.Baseline
import com.timkrest.framehud.BaselineEntry
import com.timkrest.framehud.BaselineEnvironment
import com.timkrest.framehud.BaselineMetric
import com.timkrest.framehud.BaselineValues
import com.timkrest.framehud.ConfidenceIssue
import com.timkrest.framehud.FrameHud
import com.timkrest.framehud.IntervalId
import com.timkrest.framehud.instrumentation.BaselineThresholds
import com.timkrest.framehud.instrumentation.JankAssertions
import com.timkrest.framehud.instrumentation.JankThresholds
import com.timkrest.framehud.instrumentation.OnInconclusive
import com.timkrest.framehud.shared.drawFrames
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.test.assertContains
import kotlin.test.assertNotNull
import kotlin.test.assertNull

@RunWith(AndroidJUnit4::class)
class BaselineGateTest {

    @Before
    fun startClean() {
        FrameHud.reset()
    }

    @After
    fun forgetTheBaseline() {
        FrameHud.baselineOverride = null
    }

    @Test
    fun aSlowerRunFailsTheGate() {
        FrameHud.baselineOverride = baselineOf(p95FrameMs = UNREACHABLE_P95_MS)

        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.drawFrames(FRAMES_THE_GATE_NEEDS)

            val failure = assertNotNull(gateFailure(), "the gate let a run slower than its baseline pass")
            assertContains(failure, "p95")
        }
    }

    @Test
    fun aNormalRunPassesTheGate() {
        FrameHud.baselineOverride = baselineOf(p95FrameMs = FORGIVING_P95_MS)

        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.drawFrames(FRAMES_THE_GATE_NEEDS)

            assertNull(gateFailure())
        }
    }

    @Test
    fun theGateJudgesTheMarkItIsGiven() {
        FrameHud.baselineOverride = Baseline(
            environment = BaselineEnvironment.current(),
            entries = mapOf(
                IntervalId.Session to entryOf(p95FrameMs = FORGIVING_P95_MS),
                SCROLL to entryOf(p95FrameMs = UNREACHABLE_P95_MS),
            ),
        )

        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { FrameHud.mark = SCROLL.name }
            scenario.drawFrames(FRAMES_THE_GATE_NEEDS)
            scenario.onActivity { FrameHud.mark = null }

            assertNull(gateFailure())
            assertContains(assertNotNull(gateFailure(SCROLL)), "mark scroll")
        }
    }

    private fun gateFailure(interval: IntervalId = IntervalId.Session): String? = try {
        JankAssertions.assertNoJank(TAG, JankThresholds.baselineOnly(P95_ONLY), OnInconclusive.SKIP, interval)
        null
    } catch (failure: AssertionError) {
        assertNotNull(failure.message)
    }

    private fun baselineOf(p95FrameMs: Float) = Baseline(
        environment = BaselineEnvironment.current(),
        entries = mapOf(IntervalId.Session to entryOf(p95FrameMs)),
    )

    private fun entryOf(p95FrameMs: Float) = BaselineEntry(
        metrics = mapOf(BaselineMetric.P95_MS to BaselineValues(List(P95_ONLY.minBaselineRuns) { p95FrameMs })),
    )

    private companion object {
        const val TAG = "baseline gate"
        val SCROLL = IntervalId.Mark("scroll")
        const val UNREACHABLE_P95_MS = 0.1f
        const val FORGIVING_P95_MS = 10_000f
        const val FRAMES_THE_GATE_NEEDS = ConfidenceIssue.ShortSample.MIN_FRAMES_P95 * 2
        val P95_ONLY = BaselineThresholds(metrics = setOf(BaselineMetric.P95_MS))
    }
}
