plugins {
    id("com.android.library")
    id("org.jetbrains.kotlin.android")
    id("java-test-fixtures")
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
    kotlinOptions { jvmTarget = javaVer.toString() }
    testOptions { unitTests { isIncludeAndroidResources = false } }
}

// Apply standard test configurations
tasks.withType<Test> {
    useJUnitPlatform()
}
