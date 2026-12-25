// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.dsl.KotlinVersion

plugins {
    id("com.android.library")
    id("org.jetbrains.kotlin.android")
    id("org.jlleitschuh.gradle.ktlint")
}

android {
    applyFrameHudDefaults(project)
    testOptions {
        targetSdk = libs.int("androidCompileSdk")
    }
    lint {
        val enforcedByKotlinc = "UnsafeOptInUsageError"
        disable += enforcedByKotlinc
    }
}

checkCompilesDeviceTests()

kotlin {
    jvmToolchain(libs.int("jvmToolchain"))
    coreLibrariesVersion = libs.version("kotlinMinimum")
    compilerOptions {
        jvmTarget = JvmTarget.fromTarget(libs.javaTarget.toString())
        languageVersion = KotlinVersion.fromVersion(libs.version("kotlinMinimum").substringBeforeLast("."))
        apiVersion = languageVersion
        optIn.add("com.timkrest.framehud.InternalFrameHudApi")
    }
    explicitApi()
}
