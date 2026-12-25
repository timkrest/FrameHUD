// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.internal

import androidx.annotation.WorkerThread
import com.timkrest.framehud.ConfidenceIssue
import com.timkrest.framehud.MeasurementConfidence
import com.timkrest.framehud.ThermalLevel
import kotlin.math.min
import kotlin.math.roundToInt

@WorkerThread
internal class ConfidenceTracker(private val isEmulator: Boolean) {

    private val refreshRatesHz = mutableSetOf<Int>()
    private var latestRefreshRateHz = 0f
    private var worstThrottlingLevel: ThermalLevel? = null
    private var sawPowerSaveMode = false
    private var lowestBatteryPercent: Int? = null

    fun addRefreshRate(refreshRateHz: Float) {
        if (refreshRateHz == latestRefreshRateHz) return
        latestRefreshRateHz = refreshRateHz
        refreshRatesHz += refreshRateHz.roundToInt()
    }

    fun addThermalLevel(level: ThermalLevel) {
        if (!level.isThrottling) return
        val current = worstThrottlingLevel
        if (current == null || level > current) worstThrottlingLevel = level
    }

    fun addBattery(sample: BatterySample) {
        sawPowerSaveMode = sawPowerSaveMode || sample.powerSaveMode
        val level = sample.levelPercent ?: return
        lowestBatteryPercent = min(level, lowestBatteryPercent ?: level)
    }

    fun confidence(frames: Int, droppedReports: Int): MeasurementConfidence = MeasurementConfidence.of(
        buildList {
            if (droppedReports > 0) add(ConfidenceIssue.DroppedReports.of(droppedReports))
            worstThrottlingLevel?.let { add(ConfidenceIssue.ThermalThrottling.of(it)) }
            val lowest = lowestBatteryPercent
            if (sawPowerSaveMode || (lowest != null && lowest <= SYSTEM_LOW_BATTERY_WARNING_PERCENT)) {
                add(ConfidenceIssue.LowBattery.of(powerSaveMode = sawPowerSaveMode, levelPercent = lowest))
            }
            if (refreshRatesHz.size > 1) add(ConfidenceIssue.RefreshRateChanged.of(refreshRatesHz.toSet()))
            if (isEmulator) add(ConfidenceIssue.Emulator)
            if (frames < ConfidenceIssue.ShortSample.MIN_FRAMES_P99) add(ConfidenceIssue.ShortSample.of(frames))
        },
    )

    fun clear() {
        refreshRatesHz.clear()
        latestRefreshRateHz = 0f
        worstThrottlingLevel = null
        sawPowerSaveMode = false
        lowestBatteryPercent = null
    }
}

private const val SYSTEM_LOW_BATTERY_WARNING_PERCENT = 15
