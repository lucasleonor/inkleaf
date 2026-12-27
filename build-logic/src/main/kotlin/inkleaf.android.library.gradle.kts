plugins {
    id("com.android.library")
    id("org.jetbrains.kotlin.android")
}

android {
    compileSdk = 34

    defaultConfig {
        minSdk = 28
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    testOptions { unitTests { isIncludeAndroidResources = false } }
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
