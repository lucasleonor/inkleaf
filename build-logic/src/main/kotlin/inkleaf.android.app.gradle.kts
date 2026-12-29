import java.util.Properties
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.application")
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

// AGP 9's built-in Kotlin does not auto-add the JUnit 5 framework artifact for kotlin("test"),
// and kotlin-test 2.4+ ships the kotlin.test annotations only in the framework artifacts.
// Tests run on the JUnit platform (useJUnitPlatform above), so add it explicitly; its runtime
// variant also brings junit-platform-launcher, which Gradle 9 no longer adds automatically.
dependencies {
    add("testImplementation", libs.findLibrary("kotlin-test-junit5").get())
}
