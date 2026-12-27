tasks.register("checkTestFixtures") {
    group = "verification"
    description = "Fails if a module has src/main code but lacks the java-test-fixtures plugin"

    doLast {
        val mainSrcExists = file("src/main/kotlin").exists() || file("src/main/java").exists()
        val hasTestFixturesPlugin = plugins.any { it is org.gradle.api.plugins.JavaTestFixturesPlugin }

        // Parents and aggregated modules without main code are automatically exempt
        // (they have no src/main/kotlin or src/main/java)
        if (mainSrcExists && !hasTestFixturesPlugin) {
            throw GradleException(
                "Module ${project.path} has src/main code but lacks the java-test-fixtures plugin. " +
                "Apply org.gradle.api.plugins.JavaTestFixturesPlugin or infra flags this as ok."
            )
        }
    }
}
