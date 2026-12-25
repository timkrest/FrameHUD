// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.internal

import com.timkrest.framehud.Baseline
import com.timkrest.framehud.BaselineEntry
import com.timkrest.framehud.BaselineMetric
import com.timkrest.framehud.BaselineValues
import com.timkrest.framehud.BudgetClass
import com.timkrest.framehud.FramePhase
import com.timkrest.framehud.IntervalId
import org.junit.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertIs

class BaselineJsonTest {

    @Test
    fun `a baseline survives a round trip`() {
        val baseline = Baseline(
            environment = RECORDED_ENVIRONMENT,
            entries = mapOf(
                IntervalId.Session to ENTRY,
                IntervalId.Screen("product/{id}") to BaselineEntry(phases = mapOf(FramePhase.GPU to BaselineValues(3f))),
                IntervalId.Mark("scroll") to BaselineEntry(),
            ),
        )

        assertEquals(baseline, parsedBaseline(baseline.toJson()))
    }

    @Test
    fun `a person can read the file`() {
        assertEquals(
            """
            {
              "schema":4,
              "environment":{
                "manufacturer":"Google",
                "model":"Pixel 8",
                "apiLevel":34
              },
              "intervals":[
                {
                  "interval":"session",
                  "metrics":{
                    "P95_MS":[10.0,12.5]
                  },
                  "budgets":[
                    {
                      "frameBudgetMs":17,
                      "metrics":{
                        "JANK_PERCENT":[2.0]
                      }
                    },
                    {
                      "frameBudgetMs":"each frame its own",
                      "metrics":{
                        "JANK_PERCENT":[6.0,7.0],
                        "LOST_TIME_MS_PER_FRAME":[0.5]
                      }
                    }
                  ],
                  "phases":{
                    "LAYOUT":[4.0,4.5]
                  }
                }
              ]
            }
            """.trimIndent(),
            sessionBaseline().toJson(),
        )
    }

    @Test
    fun `an older file is ignored with the advice to record again`() {
        for (schema in 2 until BASELINE_SCHEMA_VERSION) {
            val rejected = assertIs<Parsed.Rejected>(parseBaseline(jsonWith(""""schema":4""", """"schema":$schema""")))

            assertContains(rejected.reason, "record the baseline again")
        }
    }

    @Test
    fun `a file with a newer schema is kept`() {
        assertIs<Parsed.Unreadable>(parseBaseline(jsonWith(""""schema":4""", """"schema":5""")))
    }

    @Test
    fun `a file without a schema or an environment is rejected`() {
        assertIs<Parsed.Rejected>(parseBaseline("""{"intervals":[]}"""))
        assertIs<Parsed.Rejected>(parseBaseline("""{"schema":$BASELINE_SCHEMA_VERSION,"intervals":[]}"""))
    }

    @Test
    fun `an unknown interval is skipped`() {
        val json = Baseline(RECORDED_ENVIRONMENT, mapOf(IntervalId.Session to ENTRY, IntervalId.Mark("fling") to ENTRY))
            .toJson()
            .replace(""""interval":"mark:fling"""", """"interval":"gesture:fling"""")

        assertEquals(setOf(IntervalId.Session), parsedBaseline(json)?.entries?.keys)
    }

    @Test
    fun `a broken entry rejects the file`() {
        val breakages = mapOf(
            """"P95_MS":[10.0,12.5]""" to listOf(
                """"P95_MS":[]""",
                """"P95_MS":7""",
                """"P95_MS":[-1.0]""",
                """"P95_MS":[1e400]""",
                """"P95_MS":["10"]""",
                """"P95_MS":[1,2,3,4,5,6,7,8,9,10,11]""",
                """"P42_MS":[10.0]""",
                """"JANK_PERCENT":[10.0]""",
            ),
            """"frameBudgetMs":17""" to listOf(
                """"frameBudgetMs":16.7""",
                """"frameBudgetMs":-1""",
                """"frameBudgetMs":"each frame its own"""",
                """"wasFrameBudgetMs":17""",
            ),
            """"phases":{""" to listOf(""""wasPhases":{"""),
        )

        for ((valid, broken) in breakages) {
            for (replacement in broken) {
                assertIs<Parsed.Rejected>(parseBaseline(jsonWith(valid, replacement)), "read $replacement")
            }
        }
    }

    @Test
    fun `a duplicate interval rejects the file`() {
        val twice = Baseline(RECORDED_ENVIRONMENT, mapOf(IntervalId.Session to ENTRY, IntervalId.Mark("fling") to ENTRY))
            .toJson()
            .replace("mark:fling", "session")

        assertIs<Parsed.Rejected>(parseBaseline(twice))
    }

    @Test
    fun `text that is not JSON is rejected`() {
        assertIs<Parsed.Rejected>(parseBaseline("not json"))
    }

    private fun sessionBaseline() = Baseline(RECORDED_ENVIRONMENT, mapOf(IntervalId.Session to ENTRY))

    private fun jsonWith(valid: String, replacement: String): String {
        val json = sessionBaseline().toJson()
        assertContains(json, valid)
        return json.replace(valid, replacement)
    }

    private companion object {
        val ENTRY = BaselineEntry(
            metrics = mapOf(BaselineMetric.P95_MS to BaselineValues(10f, 12.5f)),
            budgetMetrics = mapOf(
                BudgetClass.SharedBudget(17) to mapOf(BaselineMetric.JANK_PERCENT to BaselineValues(2f)),
                BudgetClass.OwnDeadlines to mapOf(
                    BaselineMetric.JANK_PERCENT to BaselineValues(6f, 7f),
                    BaselineMetric.LOST_TIME_MS_PER_FRAME to BaselineValues(0.5f),
                ),
            ),
            phases = mapOf(FramePhase.LAYOUT to BaselineValues(4f, 4.5f)),
        )
    }
}

internal fun parsedBaseline(json: String): Baseline? = (parseBaseline(json) as? Parsed.Read)?.value
