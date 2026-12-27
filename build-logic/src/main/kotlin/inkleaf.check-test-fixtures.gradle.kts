import inkleaf.buildlogic.CheckTestFixturesTask

// Guard task: fails the build if a module has src/main code but lacks the java-test-fixtures plugin.
// Forced into every module by the inkleaf.* conventions (applied right after java-test-fixtures
// in their plugins block), so modules never declare this plugin themselves. Plugin presence is
// read lazily at execution time and wiring into `check` waits for the base plugin.
if (!tasks.names.contains("checkTestFixtures")) {
    val mainSrcExists = file("src/main/kotlin").exists() || file("src/main/java").exists()
    tasks.register<CheckTestFixturesTask>("checkTestFixtures") {
        group = "verification"
        description = "Fails if a module has src/main code but lacks the java-test-fixtures plugin"
        this.mainSrcExists.set(mainSrcExists)
        this.hasTestFixturesPlugin.set(provider { project.plugins.hasPlugin("java-test-fixtures") })
    }
    pluginManager.withPlugin("base") {
        tasks.named("check") {
            dependsOn("checkTestFixtures")
        }
    }
}
