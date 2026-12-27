plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
}

android {
    compileSdk = libs.versions.androidCompileSdk.get().toInt()

    defaultConfig {
        minSdk = libs.versions.androidMinSdk.get().toInt()
        targetSdk = libs.versions.androidTargetSdk.get().toInt()
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true }
    composeOptions { kotlinCompilerExtensionVersion = libs.versions.kotlin.get() }
    packaging {
        jniLibs { keepDebugSymbols += setOf("**/libmupdf_java.so", "**/libcr3bridge.so", "**/libz.so", "**/libandroidx.graphics.path.so") }
    }
    testOptions { unitTests { isIncludeAndroidResources = false } }
}

// Apply standard test configurations
tasks.withType<Test> {
    useJUnitPlatform()
}
