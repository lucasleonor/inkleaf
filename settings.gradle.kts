pluginManagement {
    repositories { google(); mavenCentral(); gradlePluginPortal() }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        // MuPDF (Render-Engine). Single-purpose Repo → auf die MuPDF-Gruppe content-gefiltert
        // (verhindert Dependency-Confusion: dieser Repo kann nichts anderes ausliefern).
        maven {
            url = uri("https://maven.ghostscript.com")
            content { includeGroup("com.artifex.mupdf") }
        }
        // Onyx Boox SDK (EpdController für E-Ink-Refresh-Steuerung).
        // Insecure HTTP (Onyx' Server hat kein nutzbares TLS — weak-DH). Auf die Onyx-Gruppe
        // content-gefiltert, damit dieser Repo NUR den SDK ausliefern kann und nicht als
        // MITM-Vektor für andere Dependencies missbraucht werden kann. Die Integrität des
        // Artefakts selbst ist zusätzlich in gradle/verification-metadata.xml per SHA-256 gepinnt.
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
rootProject.name = "inkleaf"
include(":domain")
include(":data")
include(":app")
include(":sources")
include(":render")
include(":eink")
include(":ui")
include(":plugins")
include(":sources:api")
include(":sources:komga")
include(":sources:opds")
include(":sources:local")
include(":render:mupdf")
include(":render:crengine")
include(":eink:onyx")
include(":ui:api")
include(":ui:catalog")
include(":plugins:api")
include(":plugins:sdk")
include(":plugins:host")
includeBuild("build-logic")
