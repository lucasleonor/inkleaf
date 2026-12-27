plugins {
    id("org.jetbrains.kotlin.jvm")
    id("java-library")
    id("java-test-fixtures")
    id("inkleaf.check-test-fixtures")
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
