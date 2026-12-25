plugins {
    alias(libs.plugins.framehud.android.library)
    alias(libs.plugins.framehud.publish)
}

android {
    lint {
        val enforcedByKotlinc = "UnsafeOptInUsageError"
        disable += enforcedByKotlinc
    }
}

dependencies {
    api(project(":framehud-metrics"))
    api(libs.junit4.minimum)

    testImplementation(libs.kotlin.test)
}
