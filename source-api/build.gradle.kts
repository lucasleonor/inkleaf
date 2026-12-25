plugins {
    alias(libs.plugins.kotlin.jvm)
    `java-library`
}

// Seam-A source contract (MediaSource, BrowsableSource, SyncingSource, SourceId, PageRefs …).
// Re-exports :domain via api(project(":domain")).
// Bundled for external plugin authors in the shaded :plugin-sdk (no direct publishing anymore).
dependencies {
    api(project(":domain"))
    implementation(libs.kotlinx.coroutines.core)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.junit.jupiter)
    testImplementation(libs.turbine)
    testImplementation(kotlin("test"))
}
tasks.test { useJUnitPlatform() }
kotlin { jvmToolchain(21) }
