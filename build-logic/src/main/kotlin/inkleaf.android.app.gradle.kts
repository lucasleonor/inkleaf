import java.util.Properties
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("java-test-fixtures")
}

val libs = extensions.getByType<VersionCatalogsExtension>().named("libs")
val sdkCompile: Int = libs.findVersion("androidCompileSdk").get().requiredVersion.toInt()
val sdkMin: Int = libs.findVersion("androidMinSdk").get().requiredVersion.toInt()
val sdkTarget: Int = libs.findVersion("androidTargetSdk").get().requiredVersion.toInt()
val composeCompilerVer: String = libs.findVersion("kotlin").get().requiredVersion
val javaVer: JavaVersion = JavaVersion.toVersion(libs.findVersion("java").get().requiredVersion)

android {
    compileSdk = sdkCompile

    defaultConfig {
        minSdk = sdkMin
        targetSdk = sdkTarget
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        create("release") {
            val keystorePropsFile = rootProject.file("keystore.properties")
            if (keystorePropsFile.exists()) {
                val keystoreProps = Properties()
                keystorePropsFile.inputStream().use { stream -> 
                    keystoreProps.load(stream)
                }
                storeFile = file(keystoreProps.getProperty("storeFile"))
                storePassword = keystoreProps.getProperty("storePassword")
                keyAlias = keystoreProps.getProperty("keyAlias")
                keyPassword = keystoreProps.getProperty("keyPassword")
            }
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = false
            if (rootProject.file("keystore.properties").exists()) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }

    compileOptions {
        sourceCompatibility = javaVer
        targetCompatibility = javaVer
    }
    buildFeatures { compose = true }
    composeOptions { kotlinCompilerExtensionVersion = composeCompilerVer }
    packaging {
        jniLibs { keepDebugSymbols += setOf("**/libmupdf_java.so", "**/libcr3bridge.so", "**/libz.so", "**/libandroidx.graphics.path.so") }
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
