plugins {
    alias(libs.plugins.inkleaf.android.library)
}

android {
    namespace = "com.inkleaf.render"
    buildFeatures { buildConfig = false }
    defaultConfig {
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
}

dependencies {
    implementation(project(":domain"))
    api(project(":domain"))
    implementation(libs.mupdf.fitz)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.ext.junit)
}
