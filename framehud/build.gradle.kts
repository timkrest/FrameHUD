plugins {
    alias(libs.plugins.framehud.android.library)
    alias(libs.plugins.framehud.publish)
}

android {
    defaultConfig {
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    sourceSets.getByName("androidTest") {
        kotlin.srcDir(rootProject.file("test-support/kotlin"))
    }
}

dependencies {
    api(project(":framehud-metrics"))
    implementation(project(":framehud-qa"))

    implementation(libs.androidx.annotation.minimum)
    implementation(libs.coroutines.core.minimum)
    implementation(libs.coroutines.android.minimum)

    testImplementation(libs.junit4.minimum)
    testImplementation(libs.kotlin.test)
    testImplementation(libs.coroutines.test.minimum)

    androidTestImplementation(libs.androidx.test.core)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.kotlin.test)
}
