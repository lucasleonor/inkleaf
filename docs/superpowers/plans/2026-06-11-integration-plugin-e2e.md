# Integration test — Plan 6: Plugin E2E (tab UI + colour preset + Kavita fixture)

> **For agentic workers:** REQUIRED SUB-SKILL: subagent-driven-development / executing-plans. Checkbox steps.

**Goal:** Cover the plugin steps (phase-4 loader) reproducibly in the integration-suite style,
complementing the existing `KavitaPluginLiveTest` (source-plugin load chain). Three pieces:
1. **Plugin-tab UI E2E** — discovery→**UI integration**: the installed Kavita plugin shows up in the
   plugins tab (the "not only loads, but integrates" guarantee), via the Hilt UI harness.
2. **Colour-preset plugin E2E** — `PluginHost.discoverColorPresetPlugins()` finds the (data-only)
   Kindle preset APK and parses its `ColorPresetSpec`s.
3. **Kavita reproducible** — add a Kavita instance to the `tools/ci-fixtures` orchestration, so the
   source-plugin E2E runs against a freshly seeded Kavita instead of the manual container.

**Architecture:** (1)+(2) are **server-less** — they only depend on installed plugin APKs (discovery
via the real `PackageManager`/`PluginHost`, not on the source server). (1) uses the Plan-4 Hilt UI
harness (`UiTestBase`), no server seeded. (2) is an on-device test directly on `PluginHost`.
(3) mirrors the Komga fixture orchestration; the dynamically generated Kavita `apiKey` is emitted by the
seed and passed to the source-plugin E2E via an **instrumentation argument**.

**Prerequisites:** emulator `emulator-5554`; Kavita plugin APK (`com.komgareader.plugin.kavita`) and
Kindle preset APK (`com.komgareader.plugin.preset.kindle` or similar) installed on the emulator (Task 1
builds+installs the preset APK; the Kavita APK is already installed). Plugin source repos live under
`plugin/` in the main checkout (gitignored).

**Reference:** CLAUDE.md (plugin loader actual state), `architecture-seams.md` (seam A plugin branch),
memories [[plugin-host-kavita]] / [[local-test-kavita]]. Complements `KavitaPluginLiveTest`.

---

## Grounding (verified)

- `PluginHost(context)`: `discoverPlugins(): List<DiscoveredPlugin>` (per `packageName`, `metadata.displayName`,
  `abiVersion`, `entryClass`, `signatureSha256`, `configSchema`), `sourceFor(pkg, entry, sig, config): BrowsableSource?`,
  `discoverColorPresetPlugins(): List<DiscoveredPresetPlugin>` (`packageName`, `displayName?`, `abiVersion`,
  `presets: List<ColorPresetSpec>`).
- `PluginsScreen` (bottom-nav tab **"Plugins"**, `navPlugins`): lists source plugins (row with
  `Text(metadata.displayName)` e.g. **"Kavita"** + ABI label) and preset plugins; per row ⚙/🗑.
- Kavita plugin: `packageName = "com.komgareader.plugin.kavita"`, `displayName = "Kavita"`, `abiVersion = 1`,
  config-schema fields `url`/`apiKey`.
- Hilt UI harness (Plan 4a): `UiTestBase` (HiltAndroidRule + createEmptyComposeRule + `inject()`/`launch()`),
  `TestDataModule` replaces only `DataModule` (DB) — **PluginHost** comes from `AppModule` (real, discovers
  installed APKs). Selection via UI text strings.
- Komga fixture pattern (Plan 1): `tools/ci-fixtures/{docker-compose.yml, seed.sh, up.sh, verify.sh, manifest.json}`.
- Kavita seed flow ([[local-test-kavita]]): `POST /api/account/register` → `token`+`apiKey`;
  `POST /api/library/create` (mandatory fields `name,type,folders,fileGroupTypes:[1,2,3,4],excludePatterns:[]`);
  `POST /api/library/scan?libraryId=&force=true`; `POST /api/series/v2 {}` → list.

---

## Task 1: Build + install the Kindle preset plugin APK (prereq for Task 3)

**Files:** none (setup step; APK from a separate repo).

- [ ] **Step 1: Build the APK**

Run: `cd /home/gabriel/Documents/Projekte/komga-reader/plugin/komga-eink-preset-kindle && ./gradlew assembleDebug 2>&1 | tail -5`
Expected: BUILD SUCCESSFUL; APK under `app/build/outputs/apk/debug/*.apk` (or `build/outputs/...`).

- [ ] **Step 2: Install on the emulator**

Run: `APK=$(find /home/gabriel/Documents/Projekte/komga-reader/plugin/komga-eink-preset-kindle -name '*.apk' -path '*debug*' | head -1); ANDROID_SERIAL=emulator-5554 adb install -r "$APK"`
Expected: `Success`.

- [ ] **Step 3: Verify**

Run: `ANDROID_SERIAL=emulator-5554 adb shell pm list packages | grep -i 'komgareader.plugin'`
Expected: both `com.komgareader.plugin.kavita` and the preset package listed. Note the **exact
preset package name** (for Task 3 + the docs).

*(No commit — pure device setup step.)*

---

## Task 2: Plugin-tab UI E2E (discovery → UI integration)

**Files:**
- Create: `app/src/androidTest/kotlin/com/komgareader/app/ci/ui/PluginTabUiTest.kt`

- [ ] **Step 1: Write the test class**

```kotlin
package com.komgareader.app.ci.ui

import androidx.compose.ui.test.assertExists
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import dagger.hilt.android.testing.HiltAndroidTest
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Spec guarantee "plugin loads AND is integrated in the UI": the installed Kavita source plugin
 * appears in the plugins tab. Server-less — lists only installed APKs (real PluginHost from AppModule).
 */
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class PluginTabUiTest : UiTestBase() {

    @Test fun installed_kavita_plugin_appears_in_plugins_tab() {
        inject()
        launch()   // no server needed — plugin discovery is server-independent

        // Go to the plugins tab.
        composeRule.onNodeWithText("Plugins").performClick()

        // The installed Kavita plugin must appear as a row (displayName "Kavita").
        composeRule.waitUntil(15_000) {
            composeRule.onAllNodesWithText("Kavita", substring = true).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Kavita", substring = true).assertExists()
    }
}
```

> Implementer note: if the plugins tab only shows the row after scroll/discovery, `waitUntil` covers the discovery
> latency. If "Kavita" does not appear, on the first run use `composeRule.onRoot().printToLog("UI")`
> — and check whether the APK is installed (`adb shell pm list packages`). **Do not hide a real finding:**
> plugin installed + discovered (KavitaPluginLiveTest green) but NOT in the tab → discovery→UI integration
> is broken → BLOCKED.

- [ ] **Step 2: Compile + run**

Run: `./gradlew :app:compileDebugAndroidTestKotlin`, then
`ANDROID_SERIAL=emulator-5554 ./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.komgareader.app.ci.ui.PluginTabUiTest`
Expected: 1 test green.

- [ ] **Step 3: Commit**

```bash
git add app/src/androidTest/kotlin/com/komgareader/app/ci/ui/PluginTabUiTest.kt
git commit -m "test(ci): plugin-tab UI E2E — installed Kavita plugin appears in the plugins tab"
```

---

## Task 3: Colour-preset plugin discovery E2E (server-less)

**Files:**
- Create: `app/src/androidTest/kotlin/com/komgareader/app/ci/PluginColorPresetTest.kt`

- [ ] **Step 1: Write the test class**

```kotlin
package com.komgareader.app.ci

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.komgareader.plugin.host.PluginHost
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * E2E of the data-only colour-preset plugin: PluginHost discovers the installed preset APK and parses
 * its ColorPresetSpec(s) from the asset. Server-less — only PackageManager + asset reading.
 * Prerequisite: the Kindle preset APK is installed (Plan 6 Task 1).
 */
@RunWith(AndroidJUnit4::class)
class PluginColorPresetTest {

    private val ctx = ApplicationProvider.getApplicationContext<Context>()
    private val host = PluginHost(ctx)

    @Test fun preset_plugin_discovered_and_specs_parsed() {
        val presetPlugins = host.discoverColorPresetPlugins()
        assertTrue("No colour-preset plugin discovered (preset APK installed?)", presetPlugins.isNotEmpty())

        val pkg = presetPlugins.first()
        assertTrue("Discovered preset plugin must have ABI 1", pkg.abiVersion == 1)
        assertTrue("Preset plugin must deliver at least one ColorPresetSpec, got: ${pkg.presets.size}", pkg.presets.isNotEmpty())
        val spec = pkg.presets.first()
        assertNotNull("ColorPresetSpec needs a name", spec.name)
        assertTrue("ColorPresetSpec name must not be blank", spec.name.isNotBlank())
    }
}
```

> Implementer note: verify the `ColorPresetSpec` fields (`plugin-api/.../ColorPresetSpec.kt`) —
> `name` should exist; adapt the further asserts (saturation/contrast etc.) to the real fields.
> If `discoverColorPresetPlugins` is empty: check whether the preset APK is installed
> (Task 1) — otherwise BLOCKED (real discovery gap).

- [ ] **Step 2: Compile + run**

Run: compile, then
`ANDROID_SERIAL=emulator-5554 ./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.komgareader.app.ci.PluginColorPresetTest`
Expected: 1 test green.

- [ ] **Step 3: Commit**

```bash
git add app/src/androidTest/kotlin/com/komgareader/app/ci/PluginColorPresetTest.kt
git commit -m "test(ci): colour-preset plugin discovery E2E (data-only APK → discoverColorPresetPlugins)"
```

---

## Task 4: Kavita instance in the CI orchestration (reproducible)

**Files:**
- Modify: `tools/ci-fixtures/docker-compose.yml` (Kavita service)
- Create: `tools/ci-fixtures/seed-kavita.sh`
- Modify: `tools/ci-fixtures/up.sh` (seed Kavita, emit key), `manifest.json` (Kavita instance)
- Modify: `tools/ci-fixtures/README.md`

- [ ] **Step 1: Kavita service in docker-compose**

Add to `tools/ci-fixtures/docker-compose.yml` (mounts the committed CC0 manga fixtures as
Kavita content — different server, known content):
```yaml
  kavita:
    image: jvmilazz0/kavita:latest
    ports: ["25710:5000"]
    volumes:
      - kavita-config:/kavita/config
      - ./content/manga:/manga:ro
```
and add `kavita-config:` under `volumes:`. (Port 25710, to not collide with the manual kavita-test:5001.)

- [ ] **Step 2: Write seed-kavita.sh** (executable, ShellCheck-clean)

```bash
#!/bin/bash
# Seeds a fresh Kavita instance: register admin, create library, scan, print apiKey.
# Prints "URL=…" and "KEY=…" on STDOUT. Idempotent: an already-registered admin is reused via
# login. Flow: register → library/create → library/scan. See local-test-kavita.
set -euo pipefail
readonly ADMIN_USER="ci-admin"
readonly ADMIN_PASS="Komga!Test123"
err() { echo "[seed-kavita] $*" >&2; }

wait_up() {
  local base="$1" i
  for i in $(seq 1 90); do
    if curl -fsS -m 3 "${base}/api/health" >/dev/null 2>&1; then return 0; fi
    sleep 2
  done
  err "Kavita at ${base} not reachable"; return 1
}

main() {
  local base="$1"
  wait_up "${base}"
  # register (first user = admin) OR login, if already present.
  local resp token key
  resp="$(curl -fsS -X POST "${base}/api/account/register" -H 'Content-Type: application/json' \
    -d "$(jq -n --arg u "${ADMIN_USER}" --arg p "${ADMIN_PASS}" '{username:$u,password:$p,email:($u+"@ci.local")}')" 2>/dev/null || true)"
  if [[ -z "${resp}" ]]; then
    resp="$(curl -fsS -X POST "${base}/api/account/login" -H 'Content-Type: application/json' \
      -d "$(jq -n --arg u "${ADMIN_USER}" --arg p "${ADMIN_PASS}" '{username:$u,password:$p}')")"
  fi
  token="$(echo "${resp}" | jq -r '.token')"
  key="$(echo "${resp}" | jq -r '.apiKey')"
  # Create library (idempotent: only if none exists) + scan.
  local libs
  libs="$(curl -fsS "${base}/api/library/libraries" -H "Authorization: Bearer ${token}" 2>/dev/null || echo '[]')"
  if [[ "$(echo "${libs}" | jq 'length')" -eq 0 ]]; then
    curl -fsS -X POST "${base}/api/library/create" -H "Authorization: Bearer ${token}" -H 'Content-Type: application/json' \
      -d '{"name":"CI Manga","type":0,"folders":["/manga"],"fileGroupTypes":[1,2,3,4],"excludePatterns":[]}' >/dev/null
  fi
  curl -fsS -X POST "${base}/api/library/scan?libraryId=1&force=true" -H "Authorization: Bearer ${token}" >/dev/null 2>&1 || true
  echo "KAVITA_URL=${base}"
  echo "KAVITA_KEY=${key}"
}
main "$@"
```

> Implementer note: check the exact Kavita endpoints/mandatory fields against the running instance
> (Kavita API varies by version). The manual `kavita-test` (port 5001) serves as reference —
> verify fields/health path against it and adjust on deviation, note it in the report.

- [ ] **Step 3: up.sh + manifest.json** — after the Komga seeds, add a Kavita block that
  calls `seed-kavita.sh "http://localhost:25710"` and writes `KAVITA_URL`/`KAVITA_KEY` to `.keys.env`.
  In `verify.sh`, leave Kavita out (different API) or add a simple health check.
  Extend `manifest.json` with the Kavita instance (port 25710, library "CI Manga").

- [ ] **Step 4: ShellCheck + local run**

Run: `cd tools/ci-fixtures && shellcheck seed-kavita.sh && ./up.sh 2>&1 | grep -E 'KAVITA_|Topology'`
Expected: `shellcheck` clean; `.keys.env` contains `KAVITA_URL`/`KAVITA_KEY`.

- [ ] **Step 5: Commit**

```bash
git add tools/ci-fixtures/docker-compose.yml tools/ci-fixtures/seed-kavita.sh tools/ci-fixtures/up.sh tools/ci-fixtures/manifest.json tools/ci-fixtures/README.md
git commit -m "feat(ci-fixtures): Kavita instance reproducible (compose + seed-kavita.sh, key emitted)"
```

---

## Task 5: Source-plugin E2E against the CI Kavita (instrumentation args)

**Files:**
- Create: `app/src/androidTest/kotlin/com/komgareader/app/ci/PluginKavitaCiTest.kt`

Like `KavitaPluginLiveTest`, but against the **reproducible** CI Kavita: URL/apiKey from
instrumentation arguments (passed from the `up.sh` seed via `.keys.env` → Gradle invocation), fallback
to the known local values. Thus the source-plugin E2E is deterministic in the CI orchestration.

- [ ] **Step 1: Write the test class**

```kotlin
package com.komgareader.app.ci

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.komgareader.domain.source.BrowsableSource
import com.komgareader.domain.source.SourceFilter
import com.komgareader.plugin.host.PluginHost
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Source-plugin load chain against the reproducible CI Kavita (Plan 6 Task 4). URL/apiKey via
 * instrumentation arguments (`kavitaUrl`/`kavitaKey`), passed from the fixture seed. Without arguments
 * (local ad-hoc run) the test is skipped instead of red — the manual path is KavitaPluginLiveTest.
 */
@RunWith(AndroidJUnit4::class)
class PluginKavitaCiTest {

    private val ctx = ApplicationProvider.getApplicationContext<Context>()
    private val host = PluginHost(ctx)
    private val pkg = "com.komgareader.plugin.kavita"

    @Test fun kavita_plugin_against_ci_kavita() = runTest {
        val args = InstrumentationRegistry.getArguments()
        val url = args.getString("kavitaUrl")
        val key = args.getString("kavitaKey")
        assumeTrue("kavitaUrl/kavitaKey not set — skipped (manual path: KavitaPluginLiveTest)",
            url != null && key != null)

        val discovered = host.discoverPlugins().firstOrNull { it.packageName == pkg }
        assertNotNull("Kavita plugin not discovered (installed?)", discovered)
        discovered!!
        val source = host.sourceFor(discovered.packageName, discovered.entryClass, discovered.signatureSha256,
            mapOf("url" to url!!, "apiKey" to key!!))
        assertNotNull("sourceFor returned null", source)
        source as BrowsableSource
        val items = source.browse(1, SourceFilter()).items
        assertTrue("CI Kavita must deliver at least one series", items.isNotEmpty())
    }
}
```

- [ ] **Step 2: Run with args (from .keys.env)**

Run: `source tools/ci-fixtures/.keys.env; ANDROID_SERIAL=emulator-5554 ./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.komgareader.app.ci.PluginKavitaCiTest -Pandroid.testInstrumentationRunnerArguments.kavitaUrl=$(echo $KAVITA_URL | sed 's/localhost/10.0.2.2/') -Pandroid.testInstrumentationRunnerArguments.kavitaKey=$KAVITA_KEY`
Expected: 1 test green (or skipped if args missing).

> Note: localhost→10.0.2.2 for the emulator's view. If the Kavita plugin misbehaves against the CI Kavita version
> (API drift), use the manual `KavitaPluginLiveTest` (port 5001) as reference + report the deviation.

- [ ] **Step 3: Commit**

```bash
git add app/src/androidTest/kotlin/com/komgareader/app/ci/PluginKavitaCiTest.kt
git commit -m "test(ci): source-plugin E2E against reproducible CI Kavita (instrumentation args)"
```

---

## Task 6: Full run + spec/memory update

- [ ] **Step 1:** `ANDROID_SERIAL=emulator-5554 ./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.package=com.komgareader.app.ci` (+ kavita args) — all previous + new green.
- [ ] **Step 2:** Extend spec §9b + memory [[integration-test-suite]] with the plugin E2E (tab UI, colour preset, Kavita fixture). Commit.

---

## Self-review (plan author)

- **Complements, does not duplicate:** `KavitaPluginLiveTest` (manual, loader chain) stays; new are the
  **UI integration** (tab), **colour-preset discovery** and the **reproducible** Kavita fixture +
  arg-fed CI variant.
- **Server-less where possible:** tab UI + colour preset depend only on installed APKs → robust, no
  Kavita server needed.
- **APK provisioning deliberately NOT in the CI pipeline** (user decision): tests assume installed APKs
  (documented); Task 1 builds+installs the preset APK locally.
- **Open assumptions:** preset package name (determined in Task 1), `ColorPresetSpec` fields, Kavita API
  mandatory fields/health path (verify against the running instance) — implementer checks, reports findings.

## Still open afterwards

- Plugin-APK build/install in the CI pipeline (deliberately deferred; depends on the gitignored plugin repos).
- Block H remaining `[pending]` (UI slot packs), first real CI push.
