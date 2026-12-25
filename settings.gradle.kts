pluginManagement {
    repositories { google(); mavenCentral(); gradlePluginPortal() }
}
dependencyResolutionManagement {
    repositories {
        // MuPDF (render engine). Single-purpose repo → content-filtered to the MuPDF group
        // (prevents dependency confusion: this repo cannot deliver anything else).
        maven {
            url = uri("https://maven.ghostscript.com")
            content { includeGroup("com.artifex.mupdf") }
        }
        // Onyx Boox SDK (EpdController for E-Ink refresh control).
        // Insecure HTTP (Onyx' server has no usable TLS — weak DH). Content-filtered to the Onyx group
        // so this repo can deliver ONLY the SDK and cannot be abused as an
        // MITM vector for other dependencies. The integrity of the
        // artifact itself is additionally pinned by SHA-256 in gradle/verification-metadata.xml.
        maven {
            url = uri("http://repo.boox.com/repository/maven-public/")
            isAllowInsecureProtocol = true
            content { includeGroup("com.onyx.android.sdk") }
        }
        google()
        mavenCentral()
        // comic-cutter panel-detection library, published via JitPack. Content-filtered to the JitPack
        // groups (com.github.Gabriel-Graf[.ComicCutter]) so this repo can deliver nothing else.
        maven {
            url = uri("https://jitpack.io")
            content { includeGroupByRegex("com\\.github\\.Gabriel-Graf.*") }
        }
    }
}
rootProject.name = "komga-reader"
include(":domain")
include(":ui-api")
include(":source-komga")
include(":source-opds")
include(":source-local")
include(":app")
include(":render-core")
include(":render-crengine")
include(":data")
include(":eink-onyx")
include(":source-api")
include(":plugin-api")
include(":plugin-host")
include(":plugin-sdk")
