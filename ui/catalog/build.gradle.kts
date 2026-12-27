plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

// Generic UI element catalog module (T1): public generic API + internal per-platform impls.
// namespace = `com.inkleaf.ui.catalog`; depends on :ui:api (UI contracts) + :domain + Compose
// so that its public generics can reference slots, themes, and types from those contracts.
android {
    namespace = "com.inkleaf.ui.catalog"
    compileSdk = 34

    defaultConfig {
        minSdk = 28
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true }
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

tasks.withType<Test> { useJUnitPlatform() }
