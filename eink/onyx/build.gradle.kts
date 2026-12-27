plugins {
    alias(libs.plugins.inkleaf.android.library)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
}

android {
    namespace = "com.inkleaf.eink.onyx"
    buildFeatures { buildConfig = true }
    defaultConfig {
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
}

dependencies {
    implementation(project(":domain"))
    api(project(":domain"))
    // Onyx Boox SDK – E-Ink-Steuern auf echten BOOX-Geräten
    implementation(libs.onyx.android.sdk)
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    implementation(libs.androidx.core.ktx)
}
