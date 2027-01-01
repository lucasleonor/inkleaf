import java.util.Properties

plugins {
    alias(libs.plugins.inkleaf.android.app)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
}

// Credentials for the dev-local "*LiveTest" androidTest suite (NOT the CI `ci.` package, which uses
// static fixture Basic-Auth — see CiKomga). Sourced from a Gradle property, an env var, or the
// gitignored local.properties — NEVER committed. Empty by default → those tests skip (assumeTrue).
// Configure once: add `komga.test.apiKey=<key>` to local.properties (see CONTRIBUTING.md).
val komgaTestApiKey: String = run {
    fun prop(k: String) = (project.findProperty(k) as String?)?.takeIf { it.isNotBlank() }
    val fromLocal = rootProject.file("local.properties").takeIf { it.exists() }?.let { f ->
        Properties().apply { f.inputStream().use { load(it) } }.getProperty("komga.test.apiKey")
    }?.takeIf { it.isNotBlank() }
    prop("komga.test.apiKey") ?: System.getenv("KOMGA_TEST_API_KEY")?.takeIf { it.isNotBlank() } ?: fromLocal ?: ""
}
val komgaTestBaseUrl: String =
    (project.findProperty("komga.test.baseUrl") as String?)?.takeIf { it.isNotBlank() }
        ?: System.getenv("KOMGA_TEST_BASE_URL")?.takeIf { it.isNotBlank() }
        ?: "http://10.0.2.2:25600/api/v1/"

android {
    namespace = "com.inkleaf.app"

    defaultConfig {
        applicationId = "com.inkleaf.app"
        // Version can be overridden from the command line. The release CI passes only
        // `-PversionName=<tag without v>` and lets the derivation below compute versionCode, so a
        // tag build never drifts from the hardcoded default. Fallbacks are used for local/dev builds.
        val defaultVersionName = (project.findProperty("versionName") as String?) ?: "0.6.0"
        versionName = defaultVersionName
        // Single source of truth for versionCode (dev builds and tag CI alike):
        // major*10000 + minor*100 + patch, pre-release suffix dropped (0.4.1-beta1 -> 401).
        versionCode = (project.findProperty("versionCode") as String?)?.toInt()
            ?: defaultVersionName.split('.').let { (maj, min, pat) ->
                maj.toInt() * 10000 + min.toInt() * 100 + pat.substringBefore('-').toInt()
            }
        testInstrumentationRunner = "com.inkleaf.app.HiltTestRunner"
        // Ship arm64 only: E-Ink readers (Boox) are arm64, and the fat APK (149MB with all ABIs)
        // exceeds GitHub's 100MB file limit when published to the F-Droid repo on gh-pages (#39).
        ndk { abiFilters += "arm64-v8a" }
        buildConfigField("String", "KOMGA_TEST_API_KEY", "\"$komgaTestApiKey\"")
        buildConfigField("String", "KOMGA_TEST_BASE_URL", "\"$komgaTestBaseUrl\"")
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
        }
    }
    buildFeatures { buildConfig = true }
}

dependencies {
    implementation(project(":data"))
    implementation(project(":domain"))
    implementation(project(":ui:api"))
    implementation(project(":ui:catalog"))
    implementation(project(":sources:api"))
    implementation(project(":plugins:api"))
    implementation(project(":plugins:host"))
    implementation(project(":eink:onyx"))
    implementation(project(":sources:komga"))
    implementation(project(":sources:opds"))
    implementation(project(":sources:local"))
    implementation(project(":render:mupdf"))
    implementation(project(":render:crengine"))
    // Comic panel detection libraries
    implementation(libs.comic.cutter.jvm)
    implementation(libs.comic.cutter.onnx.jvm) {
        exclude(group = "com.microsoft.onnxruntime", module = "onnxruntime")
    }
    implementation(libs.onnxruntime.android)
    implementation(libs.coil.compose)
    implementation(libs.markdown.renderer.android)
    implementation(libs.markdown.renderer.m3)
    implementation(libs.markdown.renderer.coil2)
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    implementation(libs.hilt.navigation.compose)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.androidx.hilt.work)
    ksp(libs.androidx.hilt.compiler)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.documentfile)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.navigation.compose)

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.compose.material3)
    implementation("androidx.compose.foundation:foundation")
    debugImplementation(libs.compose.ui.tooling)

    testImplementation(libs.junit.jupiter)
    testImplementation(kotlin("test"))
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.mockk)
    testImplementation(libs.org.json)

    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.kotlinx.coroutines.test)
    androidTestImplementation(libs.room.runtime)
    androidTestImplementation(libs.room.ktx)
    androidTestImplementation(libs.okhttp.mockwebserver)
    androidTestImplementation(platform(libs.compose.bom))
    androidTestImplementation(libs.compose.ui.test.junit4)
    androidTestImplementation(libs.hilt.android.testing)
    androidTestImplementation(libs.androidx.test.core)
    kspAndroidTest(libs.hilt.compiler)
    debugImplementation(libs.compose.ui.test.manifest)
}
