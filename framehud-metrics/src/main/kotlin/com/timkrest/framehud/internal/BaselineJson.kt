// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.internal

import com.timkrest.framehud.Baseline
import com.timkrest.framehud.BaselineEntry
import com.timkrest.framehud.BaselineMetric
import com.timkrest.framehud.BaselineValues
import com.timkrest.framehud.BudgetClass
import com.timkrest.framehud.IntervalId

internal const val BASELINE_SCHEMA_VERSION = 4

internal fun Baseline.toJson(): String = buildIndentedJsonObject {
    put(SCHEMA, BASELINE_SCHEMA_VERSION)
    putObject(ENVIRONMENT) { putEnvironment(environment) }
    putArray(INTERVALS) {
        for ((id, entry) in entries) {
            addObject {
                put(INTERVAL, id.key())
                putValues(METRICS, entry.metrics)
                putArray(BUDGETS) {
                    for ((budget, metrics) in entry.budgetMetrics) {
                        addObject {
                            putBudget(budget)
                            putValues(METRICS, metrics)
                        }
                    }
                }
                putValues(PHASES, entry.phases)
            }
        }
    }
}

private fun JsonObjectScope.putBudget(budget: BudgetClass) = when (budget) {
    is BudgetClass.SharedBudget -> put(FRAME_BUDGET_MS, budget.roundedMs)
    BudgetClass.OwnDeadlines -> put(FRAME_BUDGET_MS, OWN_DEADLINES)
}

private fun JsonObjectScope.putValues(name: String, values: Map<out Enum<*>, BaselineValues>) = putObject(name) {
    for ((figure, recorded) in values) {
        putArray(figure.name) { recorded.oldestFirst.forEach(::add) }
    }
}

internal fun parseBaseline(text: String): Parsed<Baseline?> =
    parseVersioned(text, BASELINE_SCHEMA_VERSION, ::baselineIn)

private fun baselineIn(root: JsonValue): Parsed<Baseline?> {
    val environment = root.obj(ENVIRONMENT)?.environment() ?: return unreadable("it names no environment")
    val intervals = (root.member(INTERVALS) as? JsonValue.Arr)?.items ?: return unreadable("it lists no intervals")
    val entries = LinkedHashMap<IntervalId, BaselineEntry>()
    for (item in intervals) {
        if (item !is JsonValue.Obj) return unreadable("it holds a broken interval")
        val key = item.string(INTERVAL) ?: return unreadable("it holds an unnamed interval")
        val id = intervalId(key) ?: continue
        val entry = item.entry() ?: return unreadable("its ${id.label} entry is broken")
        if (entries.put(id, entry) != null) return unreadable("it holds ${id.label} twice")
    }
    return Parsed.Read(Baseline(environment = environment, entries = entries))
}

private fun JsonValue.entry(): BaselineEntry? = readOrNull {
    val budgets = (member(BUDGETS) as? JsonValue.Arr)?.items ?: return@readOrNull null
    val budgetMetrics = budgets.associate { judged ->
        val budget = judged.budget() ?: return@readOrNull null
        budget to (judged.values<BaselineMetric>(METRICS) ?: return@readOrNull null)
    }
    if (budgetMetrics.size != budgets.size) return@readOrNull null
    BaselineEntry(
        metrics = values(METRICS) ?: return@readOrNull null,
        budgetMetrics = budgetMetrics,
        phases = values(PHASES) ?: return@readOrNull null,
    )
}

private fun JsonValue.budget(): BudgetClass? =
    if (string(FRAME_BUDGET_MS) == OWN_DEADLINES) {
        BudgetClass.OwnDeadlines
    } else {
        int(FRAME_BUDGET_MS)?.let { roundedMs -> BudgetClass.of(roundedMs.toFloat()) }
    }

private inline fun <reified E : Enum<E>> JsonValue.values(name: String): Map<E, BaselineValues>? =
    obj(name)?.members?.entries?.associate { (figureName, recorded) ->
        val figure = enumNamed<E>(figureName) ?: return null
        figure to (recorded.baselineValues() ?: return null)
    }

private fun JsonValue.baselineValues(): BaselineValues? {
    val numbers = (this as? JsonValue.Arr)?.items ?: return null
    return BaselineValues(numbers.map { number -> (number as? JsonValue.Num)?.value?.toFloat() ?: return null })
}

private const val ENVIRONMENT = "environment"
private const val INTERVALS = "intervals"
private const val INTERVAL = "interval"
private const val METRICS = "metrics"
private const val BUDGETS = "budgets"
private const val FRAME_BUDGET_MS = "frameBudgetMs"
private const val OWN_DEADLINES = "each frame its own"
private const val PHASES = "phases"
