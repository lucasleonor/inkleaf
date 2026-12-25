plugins {
    alias(libs.plugins.kotlin.jvm)
    `java-library`
}

// Plugin-Vertrag (SourcePlugin, ConfigSchema, PluginMetadata, PluginAbi, ColorPresetSpec).
// Re-exports the seam types via api(project(":source-api")) → api(project(":domain")).
// NOT frozen/versioned: the app is still evolving.
// External plugin authors link the shaded :plugin-sdk (no direct publishing anymore):
//   compileOnly("com.inkleaf:plugin-sdk:0.1.0")
dependencies {
    api(project(":source-api"))
    testImplementation(kotlin("test"))
}
tasks.test { useJUnitPlatform() }
kotlin { jvmToolchain(21) }
