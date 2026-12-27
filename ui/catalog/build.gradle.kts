plugins {
    alias(libs.plugins.inkleaf.android.library)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.inkleaf.ui.catalog"
    buildFeatures { compose = true }
    composeOptions { kotlinCompilerExtensionVersion = libs.versions.kotlin.get() }
}

dependencies {
    api(project(":ui:api"))     // re-exports UI contracts for consumers
    api(project(":domain"))   // DisplayMode lives here

    // Compose stable API surface
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.compose.material3)
    implementation("androidx.compose.foundation:foundation")

    testImplementation(libs.junit.jupiter)
    testImplementation(kotlin("test"))
}
