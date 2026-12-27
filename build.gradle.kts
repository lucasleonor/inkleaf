// Root-level build file. Convention plugins are defined in build-logic/src/main/kotlin/*.gradle.kts
// and applied by every module; the root itself deliberately has no plugins {} block (a plugins
// block here breaks version = "unspecified" catalog aliases in subprojects).

tasks.register("checkEnvAndPrint") {
    doLast {
        println("Build info:")
        println("  Project: ${rootProject.name}")
        println("  Java: ${System.getProperty("java.version")}")
        println("  Gradle: ${gradle.gradleVersion}")
    }
}
