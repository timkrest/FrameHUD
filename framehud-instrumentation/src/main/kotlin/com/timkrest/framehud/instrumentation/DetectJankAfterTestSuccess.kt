// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.instrumentation

import com.timkrest.framehud.FrameHud
import com.timkrest.framehud.IntervalId
import org.junit.rules.TestRule
import org.junit.runner.Description
import org.junit.runners.model.Statement

@Retention(AnnotationRetention.RUNTIME)
@Target(AnnotationTarget.FUNCTION, AnnotationTarget.CLASS)
public annotation class SkipJankDetection

public class DetectJankAfterTestSuccess @JvmOverloads constructor(
    private val thresholds: JankThresholds = JankThresholds(),
    private val onInconclusive: OnInconclusive = OnInconclusive.FAIL,
    private val interval: IntervalId = IntervalId.Session,
) : TestRule {

    override fun apply(base: Statement, description: Description): Statement = object : Statement() {
        override fun evaluate() {
            if (description.skipsJankDetection()) {
                base.evaluate()
                return
            }
            FrameHud.reset()
            base.evaluate()
            JankAssertions.assertNoJank(
                tag = description.displayName,
                thresholds = thresholds,
                onInconclusive = onInconclusive,
                interval = interval,
            )
        }
    }

    private fun Description.skipsJankDetection(): Boolean =
        getAnnotation(SkipJankDetection::class.java) != null ||
            testClass?.isAnnotationPresent(SkipJankDetection::class.java) == true
}
