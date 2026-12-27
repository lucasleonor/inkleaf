import inkleaf.buildlogic.CheckTestFixturesTask

// Guard task: fails the build if a module has src/main code but lacks the java-test-fixtures plugin.
// Applied by the inkleaf.* conventions (plugins block, AFTER id("java-test-fixtures")) and by plugins/sdk.
// Register only once, typically from root project to avoid per-module circular task registration issues.
if (gradle.parent == null) {
    tasks.register<CheckTestFixturesTask>("globalCheckTestFixturesAggregation") {
        group = "verification"
        description = "Aggregates checkTestFixtures across modules"
    }
}

// Provide a per-project checkTestFixtures task when not already registered to satisfy any consumers.
if (!tasks.names.contains("checkTestFixtures")) {
    val mainSrcExists = file("src/main/kotlin").exists() || file("src/main/java").exists()
    val hasTestFixturesPlugin = plugins.hasPlugin("java-test-fixtures")
    tasks.register<CheckTestFixturesTask>("checkTestFixtures") {
        group = "verification"
        description = "Fails if a module has src/main code but lacks the java-test-fixtures plugin"
        this.mainSrcExists.set(mainSrcExists)
        this.hasTestFixturesPlugin.set(hasTestFixturesPlugin)
        // modulePath is @Internal and initialized eagerly by subclass constructor from project
    }
    tasks.named("check") {
        dependsOn("checkTestFixtures")
    }
}
