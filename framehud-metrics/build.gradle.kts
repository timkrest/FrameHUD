plugins {
    alias(libs.plugins.framehud.android.library)
    alias(libs.plugins.framehud.publish)
}

android {
    defaultConfig {
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        buildConfigField("String", "FRAMEHUD_VERSION", "\"${property("VERSION_NAME")}\"")
        consumerProguardFiles("consumer-rules.pro")
    }
    buildFeatures {
        buildConfig = true
    }
    testOptions {
        unitTests.isReturnDefaultValues = true
    }

    lint {
        val enforcedByKotlinc = "UnsafeOptInUsageError"
        disable += enforcedByKotlinc
    }

    sourceSets.getByName("androidTest") {
        kotlin.srcDir(rootProject.file("test-support/kotlin"))
        kotlin.srcDir(rootProject.file("test-support/activity"))
    }
}

dependencies {
    api(project(":framehud-api"))
    api(libs.coroutines.core.minimum)
    implementation(libs.androidx.activity.minimum)
    implementation(libs.androidx.annotation.minimum)
    implementation(libs.androidx.core.minimum)
    implementation(libs.androidx.tracing.minimum)
    compileOnly(libs.androidx.fragment.minimum)

    testImplementation(libs.junit4.minimum)
    testImplementation(libs.kotlin.test)

    androidTestImplementation(libs.androidx.test.core)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.kotlin.test)
}
