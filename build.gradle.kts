// Root-level build file now only applies plugin versions via settings.gradle.kts pluginManagement.
// Convention plugins are defined in build-logic/src/main/kotlin/*.gradle.kts
// No direct plugin declarations here anymore.

tasks.register("checkEnvAndPrint") {
    doLast {
        println("Build info:")
        println("  Project: ${rootProject.name}")
        println("  Java: ${System.getProperty("java.version")}")
        println("  Gradle: ${gradle.gradleVersion}")
    }
}
