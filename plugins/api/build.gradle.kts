plugins {
    alias(libs.plugins.inkleaf.jvm.library)
}

// Plugin-Vertrag (SourcePlugin, ConfigSchema, PluginMetadata, PluginAbi, ColorPresetSpec).
// Re-exportiert Naht-Typen über api(project(":sources:api")) → api(project(":domain")).
// NICHT eingefroren/versioniert: die App entwickelt sich noch.
// Externe Plugin-Autoren linken das geshadete :plugin-sdk (kein direktes Publish mehr):
//   compileOnly("com.inkleaf:plugin-sdk:0.1.0")
dependencies {
    api(project(":sources:api"))
    testImplementation(kotlin("test"))
}
