// Root-level build file. Convention plugins are defined in build-logic/src/main/kotlin/*.gradle.kts
// and applied by every module; the root itself deliberately has no plugins {} block (a plugins
// block here breaks version = "unspecified" catalog aliases in subprojects).

// Guard, applied unconditionally to every project (root included): a module with src/main code
// must apply the java-test-fixtures plugin. Lives here in allProjects so it cannot be lost by
// a module skipping a convention or a convention dropping it.
allprojects {
    val modulePath = path
    val mainSrcExists = file("src/main/kotlin").exists() || file("src/main/java").exists()
    // Read at configuration time (plugins are not reliably visible at execution time under
    // the configuration cache), via callback so it works no matter when the module applies it.
    var hasTestFixtures = false
    plugins.withId("java-test-fixtures") { hasTestFixtures = true }
    tasks.register("checkTestFixtures") {
        group = "verification"
        description = "Fails if this project has src/main code but lacks the java-test-fixtures plugin"
        doLast {
            if (mainSrcExists && !hasTestFixtures) {
                throw GradleException(
                    "Module $modulePath has src/main code but lacks the java-test-fixtures plugin (apply id(\"java-test-fixtures\"))."
                )
            }
        }
    }
    pluginManager.withPlugin("base") {
        tasks.named("check") {
            dependsOn("checkTestFixtures")
        }
    }
}

tasks.register("checkEnvAndPrint") {
    doLast {
        println("Build info:")
        println("  Project: ${rootProject.name}")
        println("  Java: ${System.getProperty("java.version")}")
        println("  Gradle: ${gradle.gradleVersion}")
    }
}
