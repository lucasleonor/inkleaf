tasks.register("checkTestFixtures") {
    group = "verification"
    description = "Fails if a module has src/main code but lacks the java-test-fixtures plugin"

    doLast {
        val projectPath = project.path
        val mainSrcExists = file("src/main/kotlin").exists() || file("src/main/java").exists()
        val hasTestFixturesPlugin = plugins.any { it is org.gradle.api.plugins.JavaTestFixturesPlugin }

        // Exempt parent groups and modules without main code
        val isParentGroup = listOf(
            ":plugins",
            ":sources",
            ":render",
            ":eink",
            ":ui",
            ":plugins:api",
            ":plugins:sdk",
            ":plugins:host",
            ":sources:api",
            ":render:mupdf",
            ":render:crengine",
            ":eink:onyx"
        ).any { it == projectPath }

        if (mainSrcExists && !hasTestFixturesPlugin && !isParentGroup) {
            throw GradleException(
                "Module $projectPath has src/main code but lacks the java-test-fixtures plugin. " +
                "Apply org.gradle.api.plugins.JavaTestFixturesPlugin or infra flags this as ok."
            )
        }
    }
}
