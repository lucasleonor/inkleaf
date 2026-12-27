// Root-level build file now only applies plugin versions via settings.gradle.kts pluginManagement.
// Convention plugins are defined in build-logic/src/main/kotlin/*.gradle.kts
// No direct plugin declarations here anymore.

// Credentials for the dev-local "*LiveTest" androidTest suite (NOT the CI `ci.` package, which uses
// static fixture Basic-Auth — see CiKomga). Sourced from a Gradle property, an env var, or the
// gitignored local.properties — NEVER committed. Empty by default → those tests skip (assumeTrue).
// Configure once: add `komga.test.apiKey=<key>` to local.properties (see CONTRIBUTING.md).
val komgaTestApiKey: String = run {
    fun prop(k: String) = (project.findProperty(k) as String?)?.takeIf { it.isNotBlank() }
    val fromLocal = rootProject.file("local.properties").takeIf { it.exists() }?.let { f ->
        val props = java.util.Properties().apply { f.inputStream().use { load(it) } }
        props.getProperty("komga.test.apiKey")
    }?.takeIf { it.isNotBlank() }
    prop("komga.test.apiKey") ?: System.getenv("KOMGA_TEST_API_KEY")?.takeIf { it.isNotBlank() } ?: fromLocal ?: ""
}
val komgaTestBaseUrl: String =
    (project.findProperty("komga.test.baseUrl") as String?)?.takeIf { it.isNotBlank() }
        ?: System.getenv("KOMGA_TEST_BASE_URL")?.takeIf { it.isNotBlank() }
        ?: "http://10.0.2.2:25600/api/v1/"

// Release signing. Credentials live in the gitignored `keystore.properties` (never committed); the
// keystore itself is also gitignored. If the file is absent (CI / fresh clones), the release build is
// left unsigned rather than failing — only local release builds with the keystore are installable.
val keystorePropsFile = rootProject.file("keystore.properties")
val keystoreProps = java.util.Properties().apply {
    if (keystorePropsFile.exists()) keystorePropsFile.inputStream().use { load(it) }
}

tasks.register("checkEnvAndPrint") {
    doLast {
        println("Build info:")
        println("  Project: ${rootProject.name}")
        println("  Java: ${System.getProperty("java.version")}")
        println("  Gradle: ${gradle.gradleVersion}")
    }
}
