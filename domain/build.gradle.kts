plugins {
    alias(libs.plugins.kotlin.jvm)
    `java-library`
}

// Domain models, use cases, repository interfaces — pure Kotlin layer without Android/network.
// Re-exported by :source-api and :plugin-api via api(project(":domain")).
// Bundled for external plugin authors in the shaded :plugin-sdk (no direct publish anymore).
dependencies {
    implementation(libs.kotlinx.coroutines.core)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.junit.jupiter)
    testImplementation(libs.mockk)
    testImplementation(libs.turbine)
    testImplementation(kotlin("test"))
}
tasks.test { useJUnitPlatform() }
kotlin { jvmToolchain(21) }
