plugins {
    `kotlin-dsl`
}

group = "com.inkleaf.build"
version = "1.0"

// Convention plugins must have the plugin marker artifacts on the classpath.
// These are resolved via the included build's dependencyResolutionManagement.

dependencies {
    implementation(libs.androidGradlePlugin)
    implementation(libs.androidLibraryGradlePlugin)
    implementation(libs.androidApplicationGradlePlugin)
    implementation(libs.kotlinGradlePlugin)
    implementation(libs.kotlinComposeGradlePlugin)
    implementation(libs.kspGradlePlugin)
    implementation(libs.hiltGradlePlugin)
    implementation(libs.shadowGradlePlugin)
}

repositories {
    gradlePluginPortal()
    mavenCentral()
    google()
}
