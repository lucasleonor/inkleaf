# Font-Plugins P1 — Generic Discover UX (info modal + preview image) — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Every discovered plugin row in the plugins tab gets an ℹ info button that opens a modal with the rendered README (incl. remote images) + optional preview image — generic for all plugin types.

**Architecture:** Three optional, forward-compatible metadata fields (`previewUrl`/`readmeUrl`/`license`) in `RepoPluginEntry` (module `:data`) flow unchanged via the existing `BrowsableEntry`/`BrowserRow` chain to the UI. `PluginRepoClient` loads the README markdown (new `fetchText`), `PluginCatalog` passes it through, `PluginsViewModel` holds the modal state, `PluginsScreen` renders the ℹ button + `PluginInfoModal` (based on `EinkInfoDialog`). Markdown is rendered by the lib `com.mikepenz:multiplatform-markdown-renderer` (Apache-2.0, coil2 variant), E-Ink motion host-gated.

**Tech Stack:** Kotlin, Jetpack Compose (Material3), Coil 2.7.0, kotlinx.serialization, OkHttp/MockWebServer, JUnit5; `com.mikepenz:multiplatform-markdown-renderer:0.41.0` (android + m3 + coil2).

> **Actual addendum (2026-06-13):** Actually pinned to **0.28.0** (not 0.41.0). 0.41.0 is
> built with Kotlin 2.2 → metadata incompatibility with the project Kotlin 2.0.21. 0.28.0 = newest 2.0.21-compatible release,
> **identical API** (m3-`Markdown`/`Coil2ImageTransformerImpl`/`markdownAnimations`), transitively Coil 2.7.0 —
> **no** Kotlin/compileSdk bump (compileSdk stays 34). All "0.41.0"/"compileSdk 36" mentions below are
> superseded by this; the built actual is 0.28.0 on compileSdk 34. Loading state: `LoadingIndicator` (review fix).

**Spec:** `docs/superpowers/specs/2026-06-13-font-plugins-p1-discover-ux-design.md`. **Research evidence:** memory `font-plugins-research` (lib license/AGPL verified).

---

## File structure (what gets touched)

| File | Role | Action |
|---|---|---|
| `gradle/libs.versions.toml` | Version catalog | Modify — lib version + 3 library entries |
| `app/build.gradle.kts` | App deps | Modify — 3 `implementation` lines |
| `data/.../plugin/repo/RepoModels.kt` | Repo data model | Modify — 3 fields on `RepoPluginEntry` |
| `data/.../plugin/repo/RepoIndexParser.kt` | URL resolution | Modify — `resolveApkUrl` → `resolveRepoUrl` (generic) |
| `data/.../plugin/repo/PluginRepoClient.kt` | HTTPS I/O | Modify — `fetchText(url)` |
| `data/src/test/.../RepoIndexParserTest.kt` | Parser tests | Modify — new fields + rename |
| `data/src/test/.../PluginRepoClientTest.kt` | Client tests | Modify — `fetchText` tests |
| `app/.../data/PluginCatalog.kt` | Wiring/discovery | Modify — `fetchReadme` delegation + rename call site |
| `app/.../ui/plugins/PluginsViewModel.kt` | Tab state | Modify — info modal state |
| `app/.../ui/plugins/PluginInfoModal.kt` | Info modal | **Create** |
| `app/.../ui/plugins/PluginsScreen.kt` | Tab UI | Modify — ℹ button + modal wiring |
| `app/.../i18n/Strings.kt` | i18n | Modify — new keys (de+en) |
| `NOTICE`, `README.md` | License/docs | Modify — lib attribution + link |
| `app/src/androidTest/.../PluginInfoModalTest.kt` | UI test | **Create** |

---

## Task 1: Markdown renderer dependency + API spike

**Files:**
- Modify: `gradle/libs.versions.toml`
- Modify: `app/build.gradle.kts:69` (with the Compose/Coil deps)

- [ ] **Step 1: Version + library entries in the catalog**

In `gradle/libs.versions.toml` under `[versions]` (e.g. after `coil = \"2.7.0\"`):

```toml
mikepenzMarkdown = "0.41.0"
```

Under `[libraries]` (e.g. after `coil-compose = ...`):

```toml
markdown-renderer-android = { module = "com.mikepenz:multiplatform-markdown-renderer-android", version.ref = "mikepenzMarkdown" }
markdown-renderer-m3 = { module = "com.mikepenz:multiplatform-markdown-renderer-m3", version.ref = "mikepenzMarkdown" }
markdown-renderer-coil2 = { module = "com.mikepenz:multiplatform-markdown-renderer-coil2", version.ref = "mikepenzMarkdown" }
```

- [ ] **Step 2: App module deps**

In `app/build.gradle.kts` directly after `implementation(libs.coil.compose)` (line ~69):

```kotlin
implementation(libs.markdown.renderer.android)
implementation(libs.markdown.renderer.m3)
implementation(libs.markdown.renderer.coil2)
```

- [ ] **Step 3: Verify resolution**

Run: `./gradlew :app:dependencies --configuration debugRuntimeClasspath | grep -i markdown`
Expected: three `com.mikepenz:multiplatform-markdown-renderer-*:0.41.0` lines (resolved, no FAILED).

- [ ] **Step 4: API spike — pin the exact 0.41.0 symbols**

Confirm the exact package/class names against the resolved artifact (do NOT guess). Source:
`https://github.com/mikepenz/multiplatform-markdown-renderer/tree/v0.41.0` or the unpacked
`.aar`/`-sources`. Note three symbols (to be entered as a comment in `PluginInfoModal.kt` in Task 5):
1. The M3 `Markdown` composable entrypoint (expected: `com.mikepenz.markdown.m3.Markdown`).
2. The coil2 image transformer (expected: `com.mikepenz.markdown.coil2.Coil2ImageTransformerImpl`).
3. The animations factory + its opt-out parameter (expected: `com.mikepenz.markdown.model.markdownAnimations`, param `animateTextSize: Modifier.() -> Modifier`).

Run (help for finding): `find ~/.gradle/caches -path '*multiplatform-markdown-renderer-m3*' -name '*.aar' 2>/dev/null | head` and, if needed, `unzip -l <aar>`.
Expected: the three symbols exist; Task 5 uses the confirmed names.

- [ ] **Step 5: Commit**

```bash
git add gradle/libs.versions.toml app/build.gradle.kts
git commit -m "build: multiplatform-markdown-renderer 0.41.0 (android+m3+coil2) for plugin info modal"
```

---

## Task 2: `RepoPluginEntry` fields + generic URL resolution (`:data`, pure, test-driven)

**Files:**
- Modify: `data/src/main/kotlin/com/komgareader/data/plugin/repo/RepoModels.kt:20-31`
- Modify: `data/src/main/kotlin/com/komgareader/data/plugin/repo/RepoIndexParser.kt:18-22`
- Modify: `data/src/test/kotlin/com/komgareader/data/plugin/repo/RepoIndexParserTest.kt`
- Modify: `app/src/main/kotlin/com/komgareader/app/data/PluginCatalog.kt:20,242` (rename call site)

- [ ] **Step 1: Write failing tests**

In `RepoIndexParserTest.kt` add (rename the existing `resolveApkUrl_*` tests to the new name `resolveRepoUrl` — verbatim replace, same assertions):

```kotlin
@Test fun parsesOptionalMetadataFields() {
    val json = """
        {"name":"R","plugins":[{
          "packageName":"com.x","apkUrl":"x.apk","fingerprint":"ab","versionCode":1,
          "previewUrl":"img/x.png","readmeUrl":"x/README.md","license":"OFL-1.1"
        }]}
    """.trimIndent()
    val e = parseRepoIndex(json)!!.plugins.single()
    assertEquals("img/x.png", e.previewUrl)
    assertEquals("x/README.md", e.readmeUrl)
    assertEquals("OFL-1.1", e.license)
}

@Test fun optionalMetadataDefaultsToEmpty() {
    val json = """{"name":"R","plugins":[{"packageName":"com.x","apkUrl":"x.apk","fingerprint":"ab","versionCode":1}]}"""
    val e = parseRepoIndex(json)!!.plugins.single()
    assertEquals("", e.previewUrl)
    assertEquals("", e.readmeUrl)
    assertEquals("", e.license)
}

@Test fun resolveRepoUrl_absolutePassesThrough() {
    assertEquals("https://x/c.png", resolveRepoUrl("https://r/repo.json", "https://x/c.png"))
}

@Test fun resolveRepoUrl_relativeAgainstRepoBase() {
    assertEquals("https://r/sub/p/a.png", resolveRepoUrl("https://r/sub/repo.json", "p/a.png"))
    assertEquals("https://r/p/a.png", resolveRepoUrl("https://r/repo.json", "/p/a.png"))
}
```

Delete the old `resolveApkUrl_absolutePassesThrough` / `resolveApkUrl_relativeAgainstRepoBase` (lines 44-51) (replaced by the above).

- [ ] **Step 2: Run the test, confirm failure**

Run: `./gradlew :data:testDebugUnitTest --tests "com.komgareader.data.plugin.repo.RepoIndexParserTest"`
Expected: FAIL — `previewUrl`/`readmeUrl`/`license` unknown, `resolveRepoUrl` not resolved.

- [ ] **Step 3: Implement fields + rename**

`RepoModels.kt` — extend `RepoPluginEntry` with three fields (at the end, before `)`):

```kotlin
    val apkUrl: String = "",
    val fingerprint: String = "",
    val previewUrl: String = "",
    val readmeUrl: String = "",
    val license: String = "",
)
```

`RepoIndexParser.kt` — rename `resolveApkUrl` to `resolveRepoUrl` + generic doc:

```kotlin
/** Resolves a repo-relative URL against the base of [repoUrl]; absolute http(s) URLs unchanged.
 *  Generic for apkUrl/previewUrl/readmeUrl. */
fun resolveRepoUrl(repoUrl: String, path: String): String {
    if (path.startsWith("http://") || path.startsWith("https://")) return path
    return URI(repoUrl).resolve(path).toString()
}
```

`PluginCatalog.kt` — pull import (line 20) + call site (line 242) to the new name:

```kotlin
import com.komgareader.data.plugin.repo.resolveRepoUrl
```
```kotlin
        val url = resolveRepoUrl(row.item.repoUrl, row.item.entry.apkUrl)
```

- [ ] **Step 4: Tests green**

Run: `./gradlew :data:testDebugUnitTest --tests "com.komgareader.data.plugin.repo.RepoIndexParserTest"`
Expected: PASS (all, incl. the renamed resolve tests).

- [ ] **Step 5: App compiles (rename call site)**

Run: `./gradlew :app:compileDebugKotlin`
Expected: BUILD SUCCESSFUL (no remaining `resolveApkUrl`).

- [ ] **Step 6: Commit**

```bash
git add data/src/main/kotlin/com/komgareader/data/plugin/repo/RepoModels.kt data/src/main/kotlin/com/komgareader/data/plugin/repo/RepoIndexParser.kt data/src/test/kotlin/com/komgareader/data/plugin/repo/RepoIndexParserTest.kt app/src/main/kotlin/com/komgareader/app/data/PluginCatalog.kt
git commit -m "feat(data): repo.json previewUrl/readmeUrl/license (generic) + resolveApkUrl→resolveRepoUrl"
```

---

## Task 3: `PluginRepoClient.fetchText` (`:data`, test-driven with MockWebServer)

**Files:**
- Modify: `data/src/main/kotlin/com/komgareader/data/plugin/repo/PluginRepoClient.kt:14-23`
- Modify: `data/src/test/kotlin/com/komgareader/data/plugin/repo/PluginRepoClientTest.kt`

- [ ] **Step 1: Write failing tests**

In `PluginRepoClientTest.kt` (pattern of the existing `fetchIndex` tests, lines 20-31):

```kotlin
@Test fun fetchTextReturnsBody() = runTest {
    server.enqueue(MockResponse().setBody("# Hello\n![x](https://h/x.png)"))
    val client = PluginRepoClient(OkHttpClient())
    val body = client.fetchText(server.url("/README.md").toString())
    assertEquals("# Hello\n![x](https://h/x.png)", body)
}

@Test fun fetchTextReturnsNullOn404() = runTest {
    server.enqueue(MockResponse().setResponseCode(404))
    val client = PluginRepoClient(OkHttpClient())
    assertNull(client.fetchText(server.url("/missing").toString()))
}
```

(Imports `assertEquals`/`assertNull` are present in the file — otherwise add them.)

- [ ] **Step 2: Run the test, confirm failure**

Run: `./gradlew :data:testDebugUnitTest --tests "com.komgareader.data.plugin.repo.PluginRepoClientTest"`
Expected: FAIL — `fetchText` does not exist.

- [ ] **Step 3: Implement `fetchText`**

In `PluginRepoClient.kt` after `fetchIndex` (before `download`):

```kotlin
    /** Loads arbitrary text (e.g. README markdown); null on network/HTTP error. */
    suspend fun fetchText(url: String): String? = withContext(Dispatchers.IO) {
        runCatching {
            http.newCall(Request.Builder().url(url).build()).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                resp.body?.string()
            }
        }.getOrNull()
    }
```

- [ ] **Step 4: Tests green**

Run: `./gradlew :data:testDebugUnitTest --tests "com.komgareader.data.plugin.repo.PluginRepoClientTest"`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add data/src/main/kotlin/com/komgareader/data/plugin/repo/PluginRepoClient.kt data/src/test/kotlin/com/komgareader/data/plugin/repo/PluginRepoClientTest.kt
git commit -m "feat(data): PluginRepoClient.fetchText for README markdown"
```

---

## Task 4: `fetchReadme` delegation + info modal state (`:app`)

**Files:**
- Modify: `app/src/main/kotlin/com/komgareader/app/data/PluginCatalog.kt` (new method)
- Modify: `app/src/main/kotlin/com/komgareader/app/ui/plugins/PluginsViewModel.kt`

- [ ] **Step 1: `fetchReadme` in `PluginCatalog`**

In `PluginCatalog.kt` (e.g. after `dismissError()`, line ~126) — the catalog encapsulates the
`client`, the ViewModel does not know `PluginRepoClient`:

```kotlin
    /** Load the README markdown of a discovered plugin (null on error/blank). */
    suspend fun fetchReadme(url: String): String? =
        if (url.isBlank()) null else client.fetchText(url)
```

- [ ] **Step 2: Info state in `PluginsViewModel`**

In `PluginsViewModel.kt`:

ReadmeState type (top of the file, before the class):

```kotlin
/** State of the README area in the plugin info modal. */
sealed interface ReadmeState {
    data object Loading : ReadmeState
    data class Loaded(val markdown: String) : ReadmeState
    data object Empty : ReadmeState   // no README / error → description fallback in the UI
}
```

In the class (e.g. after the `typeFilter` fields):

```kotlin
    private val _infoFor = MutableStateFlow<BrowserRow?>(null)
    val infoFor: StateFlow<BrowserRow?> = _infoFor.asStateFlow()

    private val _readmeState = MutableStateFlow<ReadmeState>(ReadmeState.Empty)
    val readmeState: StateFlow<ReadmeState> = _readmeState.asStateFlow()

    /** Opens the info modal for [row] and loads — if present — its README. */
    fun openInfo(row: BrowserRow) {
        _infoFor.value = row
        val raw = row.item.entry.readmeUrl
        if (raw.isBlank()) { _readmeState.value = ReadmeState.Empty; return }
        _readmeState.value = ReadmeState.Loading
        viewModelScope.launch {
            val url = resolveRepoUrl(row.item.repoUrl, raw)
            val md = catalog.fetchReadme(url)
            _readmeState.value = if (md.isNullOrBlank()) ReadmeState.Empty else ReadmeState.Loaded(md)
        }
    }

    /** Closes the info modal. */
    fun closeInfo() { _infoFor.value = null; _readmeState.value = ReadmeState.Empty }
```

Add import: `import com.komgareader.data.plugin.repo.resolveRepoUrl`.

- [ ] **Step 3: Compile**

Run: `./gradlew :app:compileDebugKotlin`
Expected: BUILD SUCCESSFUL.

- [ ] **Step 4: Commit**

```bash
git add app/src/main/kotlin/com/komgareader/app/data/PluginCatalog.kt app/src/main/kotlin/com/komgareader/app/ui/plugins/PluginsViewModel.kt
git commit -m "feat(app): plugin info modal state + fetchReadme delegation"
```

---

## Task 5: `PluginInfoModal` + ℹ button + i18n (`:app`)

**Files:**
- Create: `app/src/main/kotlin/com/komgareader/app/ui/plugins/PluginInfoModal.kt`
- Modify: `app/src/main/kotlin/com/komgareader/app/ui/plugins/PluginsScreen.kt` (RepoRow + wiring)
- Modify: `app/src/main/kotlin/com/komgareader/app/i18n/Strings.kt`

- [ ] **Step 1: i18n keys (interface + de + en)**

In `Strings.kt` in the Strings interface (with the `plugin*` keys, ~line 294):

```kotlin
    val pluginInfo: String
    val pluginInfoLicense: String
    val pluginInfoLoadingReadme: String
    val pluginInfoNoDescription: String
```

In the DE impl (`GermanStrings`, with the `plugin*` overrides):

```kotlin
    override val pluginInfo = "Info"
    override val pluginInfoLicense = "License"
    override val pluginInfoLoadingReadme = "Loading README…"
    override val pluginInfoNoDescription = "No description available."
```

In the EN impl (`EnglishStrings`):

```kotlin
    override val pluginInfo = "Info"
    override val pluginInfoLicense = "License"
    override val pluginInfoLoadingReadme = "Loading README…"
    override val pluginInfoNoDescription = "No description available."
```

- [ ] **Step 2: Create `PluginInfoModal`**

> Before writing: use the exact 0.41.0 symbols noted in **Task 1 Step 4**. Below are the
> expected names — on deviation, use the confirmed ones.

Create `app/src/main/kotlin/com/komgareader/app/ui/plugins/PluginInfoModal.kt`:

```kotlin
package com.komgareader.app.ui.plugins

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import coil.request.ImageRequest
import com.komgareader.app.i18n.LocalStrings
import com.komgareader.app.ui.components.EinkInfoDialog
import com.komgareader.app.ui.components.FilteredAsyncImage
import com.komgareader.app.ui.components.LoadingIndicator
import com.komgareader.app.ui.components.LocalEinkMode
import com.komgareader.data.plugin.repo.BrowserRow
import com.komgareader.data.plugin.repo.PluginKind
import com.mikepenz.markdown.m3.Markdown
import com.mikepenz.markdown.coil2.Coil2ImageTransformerImpl
import com.mikepenz.markdown.model.markdownAnimations

/**
 * Plugin info modal: header (name/type/version/license), optional preview image, rendered
 * README (remote images on) with description fallback. Onyx look via [EinkInfoDialog];
 * motion host-gated (no animateContentSize on E-Ink).
 */
@Composable
fun PluginInfoModal(
    row: BrowserRow,
    readme: ReadmeState,
    onDismiss: () -> Unit,
) {
    val s = LocalStrings.current
    val ctx = LocalContext.current
    val eink = LocalEinkMode.current
    val entry = row.item.entry
    val typeLabel = when (row.item.kind) {
        PluginKind.SOURCE -> s.pluginTabSourceLabel
        PluginKind.PRESET -> s.pluginTabPresetLabel
        PluginKind.LANGUAGE -> s.pluginTabLanguageLabel
        PluginKind.READER_PRESET -> s.pluginTabReaderPresetLabel
        PluginKind.UI_PACK -> s.pluginTabUiPackLabel
    }

    EinkInfoDialog(title = entry.name, onDismiss = onDismiss, closeLabel = s.close) {
        Text(
            "$typeLabel · v${entry.versionName}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (entry.license.isNotBlank()) {
            Text(
                "${s.pluginInfoLicense}: ${entry.license}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (entry.previewUrl.isNotBlank()) {
            val url = com.komgareader.data.plugin.repo.resolveRepoUrl(row.item.repoUrl, entry.previewUrl)
            FilteredAsyncImage(
                model = ImageRequest.Builder(ctx).data(url).crossfade(false).build(),
                contentDescription = entry.name,
                modifier = Modifier.fillMaxWidth().height(120.dp),
            )
        }
        when (readme) {
            is ReadmeState.Loading -> LoadingIndicator()
            is ReadmeState.Loaded -> Markdown(
                content = readme.markdown,
                imageTransformer = Coil2ImageTransformerImpl,
                animations = markdownAnimations(
                    animateTextSize = { if (eink) this else animateContentSize() },
                ),
                modifier = Modifier.fillMaxWidth(),
            )
            is ReadmeState.Empty -> Text(
                entry.description.ifBlank { s.pluginInfoNoDescription },
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}
```

> If `Markdown` in 0.41.0 expects non-optional `colors`/`typography` parameters: pass the
> M3 defaults from the `-m3` module (`com.mikepenz.markdown.m3.markdownColor()` /
> `markdownTypography()`). If the coil2 transformer instance needs an `ImageLoader`, pass the
> app loader (`LocalContext` Coil singleton or via constructor) — clarified in Task 1 Step 4.

- [ ] **Step 3: ℹ button in `RepoRow` + wiring in `PluginsScreen`**

In `PluginsScreen.kt` — extend the `RepoRow` signature with `onInfo` and render the button **before** the
install block. Replace the start of the `when { … }` block so that the ℹ button comes before it:

```kotlin
private fun RepoRow(row: BrowserRow, onInfo: () -> Unit, onInstall: () -> Unit) {
```

In the `Row { … }` directly before the `when { … }` (after the `Column(Modifier.weight(1f)) { … }`):

```kotlin
        IconButton(onClick = onInfo) {
            Icon(AppIcons.Info, contentDescription = s.pluginInfo, modifier = Modifier.size(22.dp))
        }
```

Adjust the call site (line ~191):

```kotlin
        visible.discovered.forEach { row ->
            RepoRow(row = row, onInfo = { viewModel.openInfo(row) }, onInstall = { viewModel.install(row) })
        }
```

Render the modal — at the end of `PluginsScreen` (e.g. after the `presetDetailFor` block):

```kotlin
    val infoFor by viewModel.infoFor.collectAsState()
    val readmeState by viewModel.readmeState.collectAsState()
    infoFor?.let { row ->
        PluginInfoModal(row = row, readme = readmeState, onDismiss = { viewModel.closeInfo() })
    }
```

(`collectAsState`/`getValue` are already imported.)

- [ ] **Step 4: Compile**

Run: `./gradlew :app:compileDebugKotlin`
Expected: BUILD SUCCESSFUL. On Markdown API errors, use the symbols confirmed in Task 1 Step 4.

- [ ] **Step 5: Check i18n parity**

Run: `./gradlew :app:compileDebugKotlin` (the `Strings` interface enforces compile parity — if an override is missing in DE/EN, the build breaks).
Expected: BUILD SUCCESSFUL (both languages complete).

- [ ] **Step 6: Commit**

```bash
git add app/src/main/kotlin/com/komgareader/app/ui/plugins/PluginInfoModal.kt app/src/main/kotlin/com/komgareader/app/ui/plugins/PluginsScreen.kt app/src/main/kotlin/com/komgareader/app/i18n/Strings.kt
git commit -m "feat(app): ℹ info button + plugin info modal (README render + preview image)"
```

---

## Task 6: License/doc obligations (NOTICE + README)

**Files:**
- Modify: `NOTICE`
- Modify: `README.md`

- [ ] **Step 1: NOTICE entry**

In `NOTICE` under "Third-party software:" add a line:

```
- multiplatform-markdown-renderer (markdown rendering in the plugin info modal) — Apache-2.0, Mike Penz.
  https://github.com/mikepenz/multiplatform-markdown-renderer — contains parts under MIT (Copyright 2021 Erik Hellman); remote images via Coil (Apache-2.0).
```

- [ ] **Step 2: README license line + link**

In `README.md` in the `## License` section, extend the "Bundled assets" line or a
dependency line with the lib (with link, user request). Example addition after the
bundled-assets line:

```markdown
Key UI dependency: [multiplatform-markdown-renderer](https://github.com/mikepenz/multiplatform-markdown-renderer)
(Apache‑2.0) renders plugin READMEs in the in‑app info modal.
```

- [ ] **Step 3: Commit**

```bash
git add NOTICE README.md
git commit -m "docs: NOTICE + README — multiplatform-markdown-renderer (Apache-2.0) attribution"
```

---

## Task 7: UI test — info modal (`:app` androidTest)

**Files:**
- Create: `app/src/androidTest/kotlin/com/komgareader/app/ui/plugins/PluginInfoModalTest.kt`

- [ ] **Step 1: Write the Compose UI test**

Tests the two verifiable UI paths without network: (a) `Empty` → description fallback visible;
(b) `Loaded` without remote image → markdown text visible. (Remote image render = manual E2E,
Step 3.)

```kotlin
package com.komgareader.app.ui.plugins

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import com.komgareader.data.plugin.repo.BrowsableEntry
import com.komgareader.data.plugin.repo.BrowserRow
import com.komgareader.data.plugin.repo.InstallState
import com.komgareader.data.plugin.repo.PluginKind
import com.komgareader.data.plugin.repo.RepoPluginEntry
import org.junit.Rule
import org.junit.Test

class PluginInfoModalTest {
    @get:Rule val rule = createComposeRule()

    private fun row(description: String = "", license: String = "") = BrowserRow(
        item = BrowsableEntry(
            entry = RepoPluginEntry(
                packageName = "com.x", name = "Demo Plugin", description = description,
                versionName = "1.2", apkUrl = "x.apk", fingerprint = "ab", versionCode = 1,
                license = license,
            ),
            repoName = "R", repoUrl = "https://r/repo.json", kind = PluginKind.SOURCE,
        ),
        state = InstallState.NOT_INSTALLED, compatible = true,
    )

    @Test fun emptyReadmeShowsDescription() {
        rule.setContent {
            PluginInfoModal(row = row(description = "A demo description."), readme = ReadmeState.Empty, onDismiss = {})
        }
        rule.onNodeWithText("A demo description.").assertIsDisplayed()
    }

    @Test fun loadedReadmeShowsMarkdownText() {
        rule.setContent {
            PluginInfoModal(row = row(), readme = ReadmeState.Loaded("Hello world markdown"), onDismiss = {})
        }
        rule.onNodeWithText("Hello world markdown", substring = true).assertIsDisplayed()
    }
}
```

> If `PluginInfoModal` reads `LocalStrings`/`LocalEinkMode` without a provider and the test crashes:
> wrap the content in the app theme/strings provider (pattern from an existing
> `*SlotPreview`/androidTest — e.g. `KomgaReaderTheme { CompositionLocalProvider(LocalStrings provides GermanStrings) { … } }`).

- [ ] **Step 2: Run the test**

Run: `./gradlew :app:connectedDebugAndroidTest --tests "com.komgareader.app.ui.plugins.PluginInfoModalTest"` (emulator `eink_test` running).
Expected: PASS (2 tests).

- [ ] **Step 3: Manual E2E verification (remote image + README render)**

Serve a `repo.json` + `README.md` + specimen `PNG` via a local HTTP server (or
the later P3 test repo). In the emulator: plugins tab → discovered row → ℹ → modal shows
preview image + rendered README incl. embedded image, **without** motion (E-Ink mode).
Save proof via screenshot.

- [ ] **Step 4: Commit**

```bash
git add app/src/androidTest/kotlin/com/komgareader/app/ui/plugins/PluginInfoModalTest.kt
git commit -m "test(app): plugin info modal UI test (description fallback + markdown render)"
```

---

## Task 8: Doc sync + wrap-up

**Files:**
- Modify: possibly `CLAUDE.md` / `.claude/rules/*` / `docs/*` (only if P1 outdated them)

- [ ] **Step 1: Go through `komga-doc-sync`**

Check whether P1 (generic plugin discover UX, new repo.json fields) outdated any rule/doc
(e.g. mention of the repo.json fields in `architecture-seams.md`/README-Extending). Pull along
affected ones in the same step. `data-provenance.md` does **not** concern P1 (no data source).

- [ ] **Step 2: Full test round**

Run: `./gradlew :data:testDebugUnitTest :app:compileDebugKotlin`
Expected: BUILD SUCCESSFUL, all unit tests green.

- [ ] **Step 3: Commit (if doc changes)**

```bash
git add -A && git commit -m "docs: P1 discover UX actual state synced (doc-sync)"
```

---

## Self-review (spec coverage)

- Goal 1 (3 fields) → Task 2. ✓
- Goal 2 (ℹ button discover row) → Task 5 Step 3. ✓
- Goal 3 (modal: header/license/image/README+fallback) → Task 5 Step 2. ✓
- Goal 4 (AGPL-compatible compose-native lib, E-Ink anim gated) → Task 1 + Task 5 (`markdownAnimations` opt-out). ✓
- Goal 5 (license/doc obligation) → Task 6. ✓
- Error handling (readme empty/error → description; previewUrl empty → omit) → Task 4 (`openInfo`) + Task 5 (conditional render). ✓
- E-Ink (no motion, crossfade(false), EinkInfoDialog) → Task 5. ✓
- Tests (parser/client pure + UI + manual E2E) → Tasks 2,3,7. ✓
- Non-goals (font category/license block/specimen) deliberately out → P2/P3. ✓

Type consistency: `ReadmeState`/`openInfo`/`closeInfo`/`fetchReadme`/`resolveRepoUrl`/`PluginInfoModal(row, readme, onDismiss)` used identically across Tasks 4/5/7. ✓
