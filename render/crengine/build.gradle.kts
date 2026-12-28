plugins {
    alias(libs.plugins.inkleaf.android.library)
}

android {
    namespace = "com.inkleaf.render.crengine"
    buildFeatures { buildConfig = false }
    // Pinned NDK that built the committed crengine-ng prefix (native/make.conf):
    // STL c++_static, ANDROID_PLATFORM=android-21, arm64-v8a. Must match or the
    // prebuilt static libs won't link.
    ndkVersion = libs.versions.androidNdk.get()

    defaultConfig {
        ndk {
            abiFilters += "arm64-v8a"
        }
        externalNativeBuild {
            cmake {
                arguments += "-DANDROID_STL=c++_static"
            }
        }
    }
    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = libs.versions.cmake.get()
        }
    }
}

dependencies {
    implementation(project(":domain"))
    testImplementation(kotlin("test"))
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.ext.junit)
}
