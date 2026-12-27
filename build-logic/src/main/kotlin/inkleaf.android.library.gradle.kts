plugins {
    id("com.android.library")
    id("org.jetbrains.kotlin.android")
    id("java-test-fixtures")
}

val libs = extensions.getByType<VersionCatalogsExtension>().named("libs")
val sdkCompile: Int = libs.findVersion("androidCompileSdk").get().requiredVersion.toInt()
val sdkMin: Int = libs.findVersion("androidMinSdk").get().requiredVersion.toInt()

android {
    compileSdk = sdkCompile

    defaultConfig {
        minSdk = sdkMin
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }
    kotlinOptions { jvmTarget = "21" }
    testOptions { unitTests { isIncludeAndroidResources = false } }
}

// Apply standard test configurations
tasks.withType<Test> {
    useJUnitPlatform()
}
