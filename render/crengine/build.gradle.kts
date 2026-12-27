plugins {
    alias(libs.plugins.inkleaf.android.library)
}

android {
    namespace = "com.inkleaf.render.crengine"
    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    // Pinned NDK that built the committed crengine-ng prefix (native/make.conf):
    // STL c++_static, ANDROID_PLATFORM=android-21, arm64-v8a. Must match or the
    // prebuilt static libs won't link.
    ndkVersion = "28.2.13676358"

    defaultConfig {
        minSdk = 28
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
            version = "3.22.1"
        }
    }
}
