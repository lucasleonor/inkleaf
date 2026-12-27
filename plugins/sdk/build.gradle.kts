plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.shadow)
    id("java-test-fixtures")
    alias(libs.plugins.inkleaf.check.test.fixtures)
    `maven-publish`
    `java-library`
}
