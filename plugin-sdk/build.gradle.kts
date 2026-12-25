plugins {
    alias(libs.plugins.kotlin.jvm)
    id("com.gradleup.shadow") version "8.3.11"
    `maven-publish`
    `java-library`
}

// Shaded single-jar SDK for external plugin authors.
// Bundles the classes of :domain, :source-api and :plugin-api in a single jar –
// without package relocation, without third-party libs (kotlin-stdlib, kotlinx-coroutines).
// A plugin APK only links: compileOnly("com.inkleaf:plugin-sdk:0.1.0")
group = "com.inkleaf"
version = "0.1.0"

dependencies {
    // Brings in :source-api and :domain transitively
    implementation(project(":plugin-api"))
}

tasks.named<com.github.jengelman.gradle.plugins.shadow.tasks.ShadowJar>("shadowJar") {
    archiveClassifier.set("")

    // Include only our own project classes – no stdlib, no external libs.
    // The shadow dependencies block limits which resolved artifacts get merged.
    dependencies {
        include(project(":domain"))
        include(project(":source-api"))
        include(project(":plugin-api"))
    }
}

// Disable the standard jar task so that only the shadow jar is published
tasks.named<Jar>("jar") {
    enabled = false
}

publishing {
    publications {
        create<MavenPublication>("shadow") {
            artifactId = "plugin-sdk"
            // The shadow component publishes the fat jar with a cleaned-up POM
            from(components["shadow"])
        }
    }
}

kotlin { jvmToolchain(21) }
