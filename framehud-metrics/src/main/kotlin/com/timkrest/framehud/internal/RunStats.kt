// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.internal

import com.timkrest.framehud.BaselineEnvironment
import com.timkrest.framehud.IntervalReport
import com.timkrest.framehud.IntervalStats

internal class RunStats(
    val runNumber: Int,
    val runId: String,
    val session: IntervalStats,
    val environment: BaselineEnvironment,
    val intervals: List<IntervalReport>,
)
