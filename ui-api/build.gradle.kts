plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

// UI contract module (A1): the in-tree UI contracts (region slots, shell pack, theme pack, icon pack)
// as their own module — the UI counterpart to :source-api. Contains the capability surfaces, slot/pack
// contracts, pure value/resolve types, CompositionLocal declarations AND the decoupled built-ins
// (theme packs, icon stack). The coupled default renderers (Onyx look tied to app-i18n/-components)
// stay in :app — the KomgaSource equivalent. DAG: domain → ui-api → app, cycle-free.
// NOT yet frozen (no ABI gate) — that comes with the pack loader (L1/L2).
android {
    namespace = "com.inkleaf.ui"
    compileSdk = 34
    defaultConfig { minSdk = 28 }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true }
}

dependencies {
    api(project(":domain")) // re-exportiert Series, DisplayBehavior, ShellLayoutMode
    implementation(platform(libs.compose.bom))
    api(libs.compose.ui) // @Composable, Modifier, Color, ImageVector, BoxScope …
    api(libs.compose.material3) // ColorScheme, Shapes, Typography (UiPack-Vertrag)
    implementation("androidx.compose.foundation:foundation")

    testImplementation(libs.junit.jupiter)
    testImplementation(kotlin("test"))
}

// JUnit5 for the pure contract tests (SlotFallback/ShellSelection/IconPack).
tasks.withType<Test> { useJUnitPlatform() }
