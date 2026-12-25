// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jlleitschuh.gradle.ktlint")
}

android {
    applyFrameHudDefaults(project)

    defaultConfig {
        targetSdk = libs.int("androidCompileSdk")
    }
}

checkCompilesDeviceTests()

kotlin {
    jvmToolchain(libs.int("jvmToolchain"))
    compilerOptions {
        jvmTarget = JvmTarget.fromTarget(libs.javaTarget.toString())
    }
}
