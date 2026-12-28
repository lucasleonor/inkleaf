plugins {
    `kotlin-dsl`
}

group = "com.inkleaf.build"
version = "1.0"

// Class-based registration so the plugin is visible to legacy apply(plugin = ...) in the
// root build file (precompiled script plugins are only resolvable via the plugins DSL).
gradlePlugin {
    plugins {
        register("rootConventions") {
            id = "inkleaf.root-conventions"
            implementationClass = "inkleaf.buildlogic.RootConventionsPlugin"
        }
    }
}

// Convention plugins must have the plugin marker artifacts on the classpath.
// These are resolved via the included build's dependencyResolutionManagement.

dependencies {
    implementation(libs.androidGradlePlugin)
    implementation(libs.androidLibraryGradlePlugin)
    implementation(libs.androidApplicationGradlePlugin)
    implementation(libs.kotlinGradlePlugin)
    implementation(libs.kotlinComposeGradlePlugin)
    implementation(libs.kspGradlePlugin)
    implementation(libs.hiltGradlePlugin)
    implementation(libs.shadowGradlePlugin)
}

repositories {
    gradlePluginPortal()
    mavenCentral()
    google()
}
