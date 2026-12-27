plugins {
    id("org.jetbrains.kotlin.jvm")
    id("java-library")
}

java {
    sourceCompatibility = JavaVersion.VERSION_21
    targetCompatibility = JavaVersion.VERSION_21
}

kotlin {
    jvmToolchain(21)
}

// Apply standard test configurations
tasks.withType<Test> {
    useJUnitPlatform()
}

// Guard: check that test-fixtures plugin is applied when main src exists
tasks.register("checkTestFixtures") {
    val projectPath = project.path
    group = "verification"
    description = "Fails if a module has src/main code but lacks the java-test-fixtures plugin"

    doLast {
        val mainSrcExists = file("src/main/kotlin").exists() || file("src/main/java").exists()
        val hasTestFixturesPlugin = plugins.any { it is org.gradle.api.plugins.JavaTestFixturesPlugin }

        // Parents and aggregated modules without main code are automatically exempt
        // (they have no src/main/kotlin or src/main/java)
        if (mainSrcExists && !hasTestFixturesPlugin) {
            throw GradleException(
                "Module $projectPath has src/main code but lacks the java-test-fixtures plugin. " +
                "Apply org.gradle.api.plugins.JavaTestFixturesPlugin or infra flags this as ok."
            )
        }
    }
}

tasks.named("check") {
    dependsOn("checkTestFixtures")
}
