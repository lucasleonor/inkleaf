plugins {
    alias(libs.plugins.inkleaf.android.library)
}

android {
    namespace = "com.inkleaf.render"
    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
}

dependencies {
    api(project(":domain"))
    implementation(libs.mupdf.fitz)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.ext.junit)
}
