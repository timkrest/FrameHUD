// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.internal

import androidx.annotation.WorkerThread
import com.timkrest.framehud.FramePhase
import com.timkrest.framehud.IntervalId
import com.timkrest.framehud.IntervalReport
import com.timkrest.framehud.IntervalStats
import com.timkrest.framehud.ThermalLevel

@WorkerThread
internal class IntervalAccumulators(
    private val isEmulator: Boolean,
    budgetsMs: Map<IntervalId, Float>,
) {

    private class ActiveMark(val name: String, val accumulator: SessionAccumulator)

    private val session = SessionAccumulator(isEmulator)

    private val screen = SessionAccumulator(isEmulator)

    private var activeMark: ActiveMark? = null

    private val screenTotals = IntervalTotals(isEmulator, IntervalId::Screen)

    private val markTotals = IntervalTotals(isEmulator, IntervalId::Mark)

    private var sessionBudgetMs: Float? = null

    private var screenBudgetsMs = emptyMap<String, Float>()

    private var markBudgetsMs = emptyMap<String, Float>()

    var screenName: String? = null
        private set

    val markName: String? get() = activeMark?.name

    val activeBudgetMs: Float? get() = budgetMsUnder(screenName, markName)

    private var latestThermalLevel: ThermalLevel? = null

    private var latestBattery: BatterySample? = null

    init {
        updateBudgets(budgetsMs)
    }

    fun updateBudgets(budgetsMs: Map<IntervalId, Float>) {
        sessionBudgetMs = budgetsMs[IntervalId.Session]
        screenBudgetsMs = budgetsMs.byNameOf<IntervalId.Screen>()
        markBudgetsMs = budgetsMs.byNameOf<IntervalId.Mark>()
    }

    private fun budgetMsUnder(onScreen: String?, onMark: String?): Float? = onMark?.let { markBudgetsMs[it] }
        ?: onScreen?.let { screenBudgetsMs[it] }
        ?: sessionBudgetMs

    private fun forEachActive(action: (SessionAccumulator) -> Unit) {
        action(session)
        action(screen)
        activeMark?.accumulator?.let(action)
        screenTotals.forEachCollecting(action)
        markTotals.forEachCollecting(action)
    }

    private inline fun forEachOn(fromScreen: String?, action: (SessionAccumulator, budgetMs: Float?) -> Unit) {
        action(session, sessionBudgetMs)
        val screenBudgetMs = budgetMsUnder(fromScreen, onMark = null)
        screenTotals.collecting(fromScreen)?.let { action(it, screenBudgetMs) }
        if (fromScreen != screenName) return
        action(screen, screenBudgetMs)
        val mark = activeMark ?: return
        val markBudgetMs = budgetMsUnder(fromScreen, mark.name)
        action(mark.accumulator, markBudgetMs)
        markTotals.collecting(mark.name)?.let { action(it, markBudgetMs) }
    }

    fun addFrame(
        fromScreen: String?,
        durationsMs: FloatArray,
        overrunMs: Float,
        refreshRateHz: Float,
        frameBudgetMs: Float,
    ) {
        val totalMs = durationsMs[FramePhase.TOTAL.ordinal]
        forEachOn(fromScreen) { accumulator, budgetMs ->
            accumulator.addFrame(
                durationsMs = durationsMs,
                overrunMs = overrunAgainst(budgetMs, totalMs = totalMs, displayOverrunMs = overrunMs),
                refreshRateHz = refreshRateHz,
                frameBudgetMs = budgetMs ?: frameBudgetMs,
            )
        }
    }

    fun addDroppedReports(fromScreen: String?, count: Int) =
        forEachOn(fromScreen) { accumulator, _ -> accumulator.addDroppedReports(count) }

    fun addThermalLevel(level: ThermalLevel) {
        latestThermalLevel = level
        forEachActive { it.addThermalLevel(level) }
    }

    fun addBattery(sample: BatterySample) {
        latestBattery = sample
        forEachActive { it.addBattery(sample) }
    }

    fun startCollecting(label: String?, atNs: Long) {
        session.startCollecting(atNs)
        screenTotals.resume(atNs)
        beginScreen(label, atNs)
    }

    fun stopCollecting(atNs: Long) {
        session.stopCollecting(atNs)
        screen.stopCollecting(atNs)
        screenTotals.pause(atNs)
        latestThermalLevel = null
        latestBattery = null
    }

    fun restartScreen(label: String?, atNs: Long): IntervalStats {
        screen.stopCollecting(atNs)
        val ended = screen.stats(atNs)
        beginScreen(label, atNs)
        return ended
    }

    private fun beginScreen(label: String?, atNs: Long) {
        screenTotals.end(screenName, atNs)
        screenName = label
        screen.clear(atNs)
        screen.startCollecting(atNs)
        seedEnvironment(screen)
        screenTotals.begin(label, atNs)?.let(::seedEnvironment)
    }

    fun beginWindow(name: String, atNs: Long) {
        screenTotals.begin(name, atNs)?.let(::seedEnvironment)
    }

    fun endWindow(name: String?, atNs: Long) {
        if (name == screenName) return
        screenTotals.end(name, atNs)
    }

    fun beginMark(name: String, atNs: Long) {
        endMark(atNs)
        val accumulator = SessionAccumulator(isEmulator).apply { startCollecting(atNs) }.also(::seedEnvironment)
        activeMark = ActiveMark(name, accumulator)
        markTotals.begin(name, atNs)?.let(::seedEnvironment)
    }

    fun endMark(atNs: Long): IntervalStats? {
        val ended = activeMark ?: return null
        activeMark = null
        markTotals.end(ended.name, atNs)
        ended.accumulator.stopCollecting(atNs)
        return ended.accumulator.stats(atNs)
    }

    private fun seedEnvironment(accumulator: SessionAccumulator) {
        latestThermalLevel?.let(accumulator::addThermalLevel)
        latestBattery?.let(accumulator::addBattery)
    }

    fun sessionStats(atNs: Long): IntervalStats = session.stats(atNs)

    fun screenStats(atNs: Long): IntervalStats = screen.stats(atNs)

    fun intervals(atNs: Long): List<IntervalReport> = buildList {
        add(IntervalReport.of(IntervalId.Session, session.stats(atNs), session.frameBudgetMs()))
        addAll(screenTotals.intervals(atNs))
        addAll(markTotals.intervals(atNs))
    }

    fun clear(atNs: Long) {
        session.clear(atNs)
        screen.clear(atNs)
        activeMark?.accumulator?.clear(atNs)
        screenTotals.clear(atNs)
        markTotals.clear(atNs)
        forEachActive(::seedEnvironment)
    }
}

private inline fun <reified T : IntervalId> Map<IntervalId, Float>.byNameOf(): Map<String, Float> =
    entries.filter { it.key is T }.associate { (id, budgetMs) -> id.name to budgetMs }
