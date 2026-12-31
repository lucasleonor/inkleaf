plugins {
    id("org.jetbrains.kotlin.jvm")
    id("java-library")
}

// java-test-fixtures must be applied imperatively: in the plugins DSL it would be
// applied to the build-logic project itself during accessor generation, where kotlin-dsl
// already applied it (error since Gradle 9).
apply(plugin = "java-test-fixtures")

val libs = extensions.getByType<VersionCatalogsExtension>().named("libs")

// Single source of truth for the Java version is the "java" version in the catalog;
// the toolchain implies source/target compatibility.
kotlin {
    jvmToolchain(libs.findVersion("java").get().requiredVersion.toInt())
}

// Apply standard test configurations
tasks.withType<Test> {
    useJUnitPlatform()
}
