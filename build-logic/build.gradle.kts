plugins {
    `kotlin-dsl`
}

group = "com.inkleaf.build"
version = "1.0"

// Convention plugins must have the plugin marker artifacts on the classpath.
// These are resolved via the included build's dependencyResolutionManagement.

dependencies {
    implementation(libs.android.gradlePlugin)
    implementation(libs.android.library.gradlePlugin)
    implementation(libs.android.application.gradlePlugin)
    implementation(libs.kotlin.gradlePlugin)
    implementation(libs.kotlin.compose.gradlePlugin)
    implementation(libs.ksp.gradlePlugin)
    implementation(libs.hilt.gradlePlugin)
    implementation(libs.shadow.gradlePlugin)
}

repositories {
    gradlePluginPortal()
    mavenCentral()
    google()
}
