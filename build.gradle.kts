// Root-level build file. Convention plugins are defined in build-logic/src/main/kotlin/*.gradle.kts
// and applied by every module. The root applies inkleaf.root-conventions via the plugins DSL
// (the only mechanism that can resolve included-build plugins); catalog plugin entries for
// plugins on build-logic's classpath are versionless so a root plugins block does not break
// them in subprojects.
plugins {
    id("inkleaf.root-conventions")
}

// Guard, applied unconditionally to every project (root included): a module with src/main code
// must apply the java-test-fixtures plugin. Pushed into allProjects here so it cannot be lost
// by a module skipping a convention or a convention dropping it.
allprojects {
    apply(plugin = "inkleaf.root-conventions")
}

tasks.register("checkEnvAndPrint") {
    doLast {
        println("Build info:")
        println("  Project: ${rootProject.name}")
        println("  Java: ${System.getProperty("java.version")}")
        println("  Gradle: ${gradle.gradleVersion}")
    }
}
