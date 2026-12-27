plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    compileSdk = 34

    defaultConfig {
        minSdk = 28
        targetSdk = 34
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true }
    composeOptions { kotlinCompilerExtensionVersion = "2.0.21" }
    packaging {
        jniLibs { keepDebugSymbols += setOf("**/libmupdf_java.so", "**/libcr3bridge.so", "**/libz.so", "**/libandroidx.graphics.path.so") }
    }
    testOptions { unitTests { isIncludeAndroidResources = false } }
}

// Apply standard test configurations
tasks.withType<Test> {
    useJUnitPlatform()
}
