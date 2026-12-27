plugins {
    id("org.jetbrains.kotlin.jvm")
    id("java-library")
    id("java-test-fixtures")
}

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
