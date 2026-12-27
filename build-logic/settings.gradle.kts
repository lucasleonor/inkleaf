rootProject.name = "build-logic"

// Import the version catalog from the root project's gradle folder
dependencyResolutionManagement {
    versionCatalogs {
        create("libs") {
            from(files("../gradle/libs.versions.toml"))
        }
    }
    repositories {
        gradlePluginPortal()
        mavenCentral()
        google()
    }
}
