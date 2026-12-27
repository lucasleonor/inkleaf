plugins {
    alias(libs.plugins.inkleaf.android.library)
}

android {
    namespace = "com.inkleaf.plugin.host"
    buildFeatures { buildConfig = false }
    defaultConfig {
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
}

dependencies {
    api(project(":plugins:api"))
    api(project(":sources:api"))
    api(project(":domain"))
    testImplementation(kotlin("test"))
    testImplementation(libs.junit.jupiter)
    testImplementation(libs.org.json)
}
