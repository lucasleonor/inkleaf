import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.library")
}

val libs = extensions.getByType<VersionCatalogsExtension>().named("libs")
val sdkCompile: Int = libs.findVersion("androidCompileSdk").get().requiredVersion.toInt()
val sdkMin: Int = libs.findVersion("androidMinSdk").get().requiredVersion.toInt()
val javaVer: JavaVersion = JavaVersion.toVersion(libs.findVersion("java").get().requiredVersion)

android {
    compileSdk = sdkCompile

    defaultConfig {
        minSdk = sdkMin
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    compileOptions {
        sourceCompatibility = javaVer
        targetCompatibility = javaVer
    }
    testOptions { unitTests { isIncludeAndroidResources = false } }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.fromTarget(javaVer.toString()))
    }
}

// Apply standard test configurations
tasks.withType<Test> {
    useJUnitPlatform()
}

// AGP 9's built-in Kotlin does not auto-add the JUnit 5 framework artifact for kotlin("test"),
// and kotlin-test 2.4+ ships the kotlin.test annotations only in the framework artifacts.
// Tests run on the JUnit platform (useJUnitPlatform above), so add it explicitly; its runtime
// variant also brings junit-platform-launcher, which Gradle 9 no longer adds automatically.
dependencies {
    add("testImplementation", libs.findLibrary("kotlin-test-junit5").get())
}
