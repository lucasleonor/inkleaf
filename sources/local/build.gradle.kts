plugins {
    alias(libs.plugins.inkleaf.android.library)
}

android {
    namespace = "com.inkleaf.source.local"
}

dependencies {
    api(project(":domain"))
    api(project(":sources:api"))
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.androidx.documentfile)
    testImplementation(kotlin("test"))
    testImplementation(libs.kotlinx.coroutines.test)
}
