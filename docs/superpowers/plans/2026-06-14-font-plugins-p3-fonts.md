# Font-Plugins P3 — Five OFL Fonts Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Publish five free OFL-1.1 reading fonts as installable data-only font plugins in the distribution repo — with specimen preview, README and license hygiene, running via the discover/install/picker path built in P1/P2.

**Architecture:** All deliverables live in the **distribution repo** `KomgaReaderPlugins` (`/home/gabriel/Documents/Projekte/KomgaReaderPlugins`, GitHub `Gabriel-Graf/KomgaReaderPlugins`): five data-only Gradle modules (one font APK each), a Python+Pillow specimen generator, `repo.json` entries + `FONTS provenance.md`. **No** change to the app repo `komga-reader` except this spec/plan doc — P2 delivered all the app code (FONT category, license gate, picker, live sample).

**Tech Stack:** Android `com.android.application` data-only module (`android:hasCode=\"false\"`), Gradle, debug signature (standard key), Python 3 + Pillow 10.2 (specimen), fontTools 4.46 (VF→STATIC instancing fallback), `fc-scan` (family name verification), `aapt2` (APK sanity), emulator `emulator-5554` (E2E).

**Spec:** `docs/superpowers/specs/2026-06-14-font-plugins-p3-fonts-design.md` (in the app repo).

**Convention:** Code/comments/docs **English**; commit messages **English** with real umlauts where needed, each ending with `Co-Authored-By: Claude Opus 4.8 <noreply@anthropic.com>`. Bash one-liners (no newlines in the command).

**Distribution repo path (all KomgaReaderPlugins paths relative to it):** `/home/gabriel/Documents/Projekte/KomgaReaderPlugins` — variable `$R` in the tasks.

**The five fonts** (family name verified per font via `fc-scan` at build time — mandatory, otherwise crengine won't pick it):

| id | label / android:label | family (expected) | package | RFN | upstream |
|---|---|---|---|---|---|
| `ebgaramond` | EB Garamond | EB Garamond | `com.komgareader.font.ebgaramond` | no | google/fonts `ofl/ebgaramond` |
| `lora` | Lora | Lora | `com.komgareader.font.lora` | yes | github.com/cyrealtype/Lora-Cyrillic (release v3.021) |
| `merriweather` | Merriweather | Merriweather | `com.komgareader.font.merriweather` | yes | github.com/SorkinType/Merriweather |
| `sourceserif` | Source Serif 4 | Source Serif 4 | `com.komgareader.font.sourceserif` | yes | github.com/adobe-fonts/source-serif (release 4.005R, STATIC TTF) |
| `atkinson` | Atkinson Hyperlegible Next | Atkinson Hyperlegible Next | `com.komgareader.font.atkinson` | no (trademark) | github.com/googlefonts/atkinson-hyperlegible-next |

---

## Task 1: Distribution repo — branch + isolate pending WIP

`KomgaReaderPlugins` has **pre-existing, uncommitted third-party WIP**: the Aurora→"Tablet UI" rename (0.1.0→0.1.1) + adding "Smartphone UI" in `repo.json`, plus a `.gitignore` addition (YOLO-ONNX ignore) and the deleted old `plugins/komga-ui-pack-aurora-0.1.0.apk`. The matching new APKs (`komga-ui-pack-aurora-0.1.1.apk`, `komga-ui-pack-sample-0.1.0.apk`) are **already** in `plugins/` → the WIP is coherent + complete, just not committed. So the font commits stay clean, this WIP is completed first as its **own** commit, then the font branch is based on it.

**Files:**
- `$R` (KomgaReaderPlugins working tree)

- [ ] **Step 1: Inspect the state**

Run: `cd /home/gabriel/Documents/Projekte/KomgaReaderPlugins && git status --short && git branch --show-current`
Expected: on `main`; `M .gitignore`, `M repo.json`, `D plugins/komga-ui-pack-aurora-0.1.0.apk` (possibly further `??` entries). Note all untracked/modified paths.

- [ ] **Step 2: Create the branch for the font work** (takes the WIP along in the working tree — that's ok, it gets committed first in Step 3)

Run: `cd /home/gabriel/Documents/Projekte/KomgaReaderPlugins && git checkout -b feat/font-plugins`
Expected: "Switched to a new branch 'feat/font-plugins'".

- [ ] **Step 3: Complete the pending Aurora WIP as its own cleanup commit**

Stage only the already-existing WIP paths (those belonging to the Aurora rename) — NO font files (don't exist yet).
Run: `cd /home/gabriel/Documents/Projekte/KomgaReaderPlugins && git add -A && git status --short`
Check that only the Aurora-rename-related paths (`.gitignore`, `repo.json`, the deleted/new ui-pack APK) are staged. If further unexpected paths show up, report them in the report, do NOT commit, BLOCKED.
Run: `git commit -m "chore(repo): complete Aurora→Tablet-UI rename + smartphone UI entry (pending WIP)$(printf '\\n\\nCo-Authored-By: Claude Opus 4.8 <noreply@anthropic.com>')"`
Expected: commit created; `git status --short` **empty** afterwards.

- [ ] **Step 4: Verify the repo builds (baseline before font work)**

Run: `cd /home/gabriel/Documents/Projekte/KomgaReaderPlugins && ./gradlew projects -q 2>&1 | tail -20`
Expected: list of existing modules (`:komga-lang-es` etc.), no error. (No full build needed.)

No further commit in this task (only the cleanup commit from Step 3).

---

## Task 2: Specimen PNG generator (Python + Pillow) + smoke test

A deterministic script that renders a preview PNG from a TTF + display name (English pangram in the actual font, black on white).

**Files:**
- Create: `$R/tools/make_specimen.py`
- Create: `$R/tools/test_make_specimen.py`
- Create: `$R/tools/requirements.txt`

- [ ] **Step 1: requirements.txt**

Create `$R/tools/requirements.txt`:
```
Pillow==10.2.0
```

- [ ] **Step 2: Write the failing test**

Create `$R/tools/test_make_specimen.py`:
```python
"""Smoke test for the specimen generator (deterministic, non-blank, expected size)."""
import os
import subprocess
import tempfile
from PIL import Image

# A TTF guaranteed present on this machine (used only by the test).
SYSTEM_TTF = "/usr/share/fonts/truetype/ebgaramond/EBGaramond12-Regular.ttf"
SCRIPT = os.path.join(os.path.dirname(__file__), "make_specimen.py")


def _render(out_path):
    subprocess.run(
        ["python3", SCRIPT, SYSTEM_TTF, "EB Garamond", out_path],
        check=True,
    )


def test_produces_non_blank_png_of_expected_size():
    with tempfile.TemporaryDirectory() as d:
        out = os.path.join(d, "spec.png")
        _render(out)
        assert os.path.exists(out)
        img = Image.open(out).convert("L")
        assert img.size == (1000, 420)  # WIDTH x HEIGHT from make_specimen
        # Not entirely white: at least some dark pixels were drawn (glyphs rendered).
        extrema = img.getextrema()  # (min, max)
        assert extrema[0] < 64, f"expected some dark pixels, got extrema={extrema}"


def test_is_deterministic():
    with tempfile.TemporaryDirectory() as d:
        a, b = os.path.join(d, "a.png"), os.path.join(d, "b.png")
        _render(a)
        _render(b)
        assert open(a, "rb").read() == open(b, "rb").read(), "specimen must be byte-stable"
```

- [ ] **Step 3: Run the test, check the failure**

Run: `cd /home/gabriel/Documents/Projekte/KomgaReaderPlugins/tools && python3 -m pytest test_make_specimen.py -q`
Expected: FAIL (make_specimen.py does not exist / no output PNG). If `pytest` is missing: `python3 -m pytest` → `pip install --user pytest` or run the test directly via `python3 test_make_specimen.py` with an `if __name__=="__main__"` runner; prefer pytest.

- [ ] **Step 4: Implement the generator**

Create `$R/tools/make_specimen.py`:
```python
#!/usr/bin/env python3
"""Render a deterministic font specimen PNG: the font name + an English pangram,
in the font's own face, black on white (E-Ink friendly, maximum contrast).

Usage: make_specimen.py <ttf-path> <display-name> <out-png>

Deterministic: no date/random; identical TTF + name -> byte-stable PNG.
The specimen text is English Basic-Latin only (A-Z a-z 0-9) so every bundled
font renders it without .notdef/tofu.
"""
import sys
from PIL import Image, ImageDraw, ImageFont

WIDTH, HEIGHT = 1000, 420
MARGIN = 48
BG, FG = 255, 0  # white bg, black text (grayscale 'L')
PANGRAM = "The quick brown fox jumps over the lazy dog"
ALPHA = "ABCDEFGHIJKLM NOPQRSTUVWXYZ"
ALPHA2 = "abcdefghijklm nopqrstuvwxyz  0123456789"


def render(ttf_path: str, display_name: str, out_png: str) -> None:
    img = Image.new("L", (WIDTH, HEIGHT), BG)
    draw = ImageDraw.Draw(img)
    name_font = ImageFont.truetype(ttf_path, 72)
    body_font = ImageFont.truetype(ttf_path, 40)
    small_font = ImageFont.truetype(ttf_path, 34)
    y = MARGIN
    draw.text((MARGIN, y), display_name, font=name_font, fill=FG)
    y += 96
    draw.text((MARGIN, y), PANGRAM, font=body_font, fill=FG)
    y += 64
    draw.text((MARGIN, y), ALPHA, font=small_font, fill=FG)
    y += 50
    draw.text((MARGIN, y), ALPHA2, font=small_font, fill=FG)
    img.save(out_png, "PNG", optimize=True)


if __name__ == "__main__":
    if len(sys.argv) != 4:
        sys.exit("usage: make_specimen.py <ttf-path> <display-name> <out-png>")
    render(sys.argv[1], sys.argv[2], sys.argv[3])
```

- [ ] **Step 5: Run the test, check green**

Run: `cd /home/gabriel/Documents/Projekte/KomgaReaderPlugins/tools && python3 -m pytest test_make_specimen.py -q`
Expected: PASS (2 tests). If the determinism check fails (PNG metadata with timestamp): `img.save(..., pnginfo=...)` is not set here; Pillow by default writes no timestamp chunk → should be byte-stable. If it still isn't, report it.

- [ ] **Step 6: Commit**

```bash
cd /home/gabriel/Documents/Projekte/KomgaReaderPlugins && git add tools/make_specimen.py tools/test_make_specimen.py tools/requirements.txt && git commit -m "feat(tools): deterministic specimen PNG generator (Pillow) + smoke test

Co-Authored-By: Claude Opus 4.8 <noreply@anthropic.com>"
```

---

## Task 3: Procure the five STATIC TTFs + verify family names

Per font, procure the **STATIC Regular** TTF + the OFL license, put them in a staging folder, verify the family name via `fc-scan` and note it. (The modules are created in Task 4; here only procurement + verification, so Task 4 knows the exact family names.)

**Files:**
- Create: `$R/.fonts-staging/<id>/<Font>.ttf` and `$R/.fonts-staging/<id>/OFL.txt` (temporary; add `.fonts-staging/` to `.gitignore` — do NOT commit)
- Modify: `$R/.gitignore` (line `.fonts-staging/`)
- Create: `$R/.fonts-staging/families.txt` (note: id → verified family name + source/pin)

- [ ] **Step 1: gitignore the staging folder**

Add to `$R/.gitignore`: `.fonts-staging/`. (Prevents accidentally committing the raw downloads; the final TTFs land in the module assets in Task 4.)

- [ ] **Step 2: Procure TTFs + OFL (per font)**

For each of the five fonts, fetch the **STATIC Regular** TTF (curl from the upstream `raw.githubusercontent.com` URL of the pinned commit/release assets). Concrete sourcing rules:
- **EB Garamond:** already present on the host — `cp /usr/share/fonts/truetype/ebgaramond/EBGaramond12-Regular.ttf .fonts-staging/ebgaramond/EBGaramond.ttf`. OFL: from the google/fonts repo `ofl/ebgaramond/OFL.txt` (curl). Note source/pin (distro package version + google/fonts path).
- **Lora:** github.com/cyrealtype/Lora-Cyrillic, release **v3.021** — STATIC `fonts/ttf/Lora-Regular.ttf` (release asset or tag path). OFL `OFL.txt` from the repo root.
- **Merriweather:** github.com/SorkinType/Merriweather — STATIC `fonts/ttf/Merriweather-Regular.ttf` at the HEAD commit (pin commit SHA, since there are no releases). OFL `OFL.txt`.
- **Source Serif 4:** github.com/adobe-fonts/source-serif, release **4.005R** — STATIC `TTF/SourceSerif4-Regular.ttf` (NOT the VF/CFF2). OFL `LICENSE.md` (Adobe uses the full OFL text).
- **Atkinson Hyperlegible Next:** github.com/googlefonts/atkinson-hyperlegible-next — STATIC Regular TTF (`fonts/ttf/AtkinsonHyperlegibleNext-Regular.ttf` or similar) at the HEAD commit (pin SHA). OFL `OFL.txt`.

If an upstream provides **only** a variable font (no STATIC in the repo): generate the Regular instance with fontTools — `python3 -m fontTools.varLib.instancer <VF>.ttf wght=400 -o <Font>.ttf` — and note it in the provenance (Task 6). Store under `.fonts-staging/<id>/<Font>.ttf` (plain file name, e.g. `EBGaramond.ttf`, `Lora.ttf`, `Merriweather.ttf`, `SourceSerif4.ttf`, `AtkinsonHyperlegibleNext.ttf`).

If a URL does not resolve (404), do NOT guess — determine the exact path/release structure of the repo via `curl -sL https://api.github.com/repos/<owner>/<repo>/releases` or `.../git/trees/<branch>?recursive=1`, find the STATIC Regular TTF, fetch it, and note the final URL+SHA. If a font is not procurable at all, report BLOCKED with details.

- [ ] **Step 3: Verify family names (mandatory)**

For each TTF: `fc-scan --format '%{family}\\n' .fonts-staging/<id>/<Font>.ttf`. Record the **primary** family name (before the first comma). Write `$R/.fonts-staging/families.txt` with one line per font: `<id> | <verified family name> | <source URL> | <commit/release pin> | <instanced? yes/no>`.
Expected primary family names (compare — on deviation the `fc-scan` value wins, and Task 4 uses THIS): `EB Garamond`, `Lora`, `Merriweather`, `Source Serif 4`, `Atkinson Hyperlegible Next`.
Also check per TTF that it is **static** (no `fvar` axes): `python3 -c "from fontTools.ttLib import TTFont; import sys; f=TTFont(sys.argv[1]); print('VARIABLE' if 'fvar' in f else 'static')" .fonts-staging/<id>/<Font>.ttf` → must print `static` (otherwise instance it in Step 2).

- [ ] **Step 4: Commit (only .gitignore + the families.txt note is NOT committed, since it lives under .fonts-staging/)**

Commit only the `.gitignore` change (the staging contents stay untracked):
```bash
cd /home/gabriel/Documents/Projekte/KomgaReaderPlugins && git add .gitignore && git commit -m "chore(repo): ignore .fonts-staging/ (raw font downloads, not versioned)

Co-Authored-By: Claude Opus 4.8 <noreply@anthropic.com>"
```
The report MUST contain the contents of `families.txt` (the five verified family names + pins) — Task 4 needs them.

---

## Task 4: Scaffold the five font modules

Per font one data-only Gradle module (template `komga-reader-preset-eink`), with the family verified in Task 3. Copy the TTF + OFL from `.fonts-staging/` into the module assets (THESE get committed — small TTFs).

**Files per `<id>` in {ebgaramond, lora, merriweather, sourceserif, atkinson}:**
- Create: `$R/komga-font-<id>/build.gradle.kts`
- Create: `$R/komga-font-<id>/src/main/AndroidManifest.xml`
- Create: `$R/komga-font-<id>/src/main/assets/fonts/<Font>.ttf` (from staging)
- Create: `$R/komga-font-<id>/src/main/assets/fonts.json`
- Create: `$R/komga-font-<id>/src/main/assets/OFL.txt` (from staging)
- Create: `$R/komga-font-<id>/README.md`
- Modify: `$R/settings.gradle.kts` (five `include`s)

- [ ] **Step 1: Extend settings.gradle.kts**

Extend the `include(...)` line with the five modules (keep existing entries):
```kotlin
include(":komga-lang-es", ":komga-lang-fr", ":komga-lang-it", ":komga-reader-preset-eink", ":komga-panel-model-yolo", ":komga-font-ebgaramond", ":komga-font-lora", ":komga-font-merriweather", ":komga-font-sourceserif", ":komga-font-atkinson")
```

- [ ] **Step 2: Per module `build.gradle.kts`** (values per `<id>`/package from the table above)

Example `komga-font-ebgaramond/build.gradle.kts` (analogous for the others with their `applicationId`/`namespace`):
```kotlin
plugins {
    id("com.android.application")
}
android {
    namespace = "com.komgareader.font.ebgaramond"
    compileSdk = 34
    defaultConfig {
        applicationId = "com.komgareader.font.ebgaramond"
        minSdk = 28
        targetSdk = 34
        versionCode = 1
        versionName = "0.1.0"
    }
}
```
Namespaces/applicationIds: `com.komgareader.font.{ebgaramond,lora,merriweather,sourceserif,atkinson}`.

- [ ] **Step 3: Per module `AndroidManifest.xml`** (`android:label` = the display name)

Example `komga-font-ebgaramond/src/main/AndroidManifest.xml`:
```xml
<?xml version="1.0" encoding="utf-8"?>
<manifest xmlns:android="http://schemas.android.com/apk/res/android">
    <application android:label="EB Garamond" android:hasCode="false">
        <meta-data android:name="com.komgareader.plugin.DATA_CATEGORY" android:value="FONT" />
        <meta-data android:name="com.komgareader.plugin.DATA_ASSET" android:value="fonts.json" />
        <meta-data android:name="com.komgareader.plugin.ABI_VERSION" android:value="2" />
        <meta-data android:name="com.komgareader.plugin.LICENSE" android:value="OFL-1.1" />
    </application>
</manifest>
```
`android:label` per font: "EB Garamond" / "Lora" / "Merriweather" / "Source Serif 4" / "Atkinson Hyperlegible Next".

- [ ] **Step 4: Per module copy TTF + OFL + `fonts.json`**

TTF + OFL from staging: `cp .fonts-staging/<id>/<Font>.ttf komga-font-<id>/src/main/assets/fonts/<Font>.ttf` and `cp .fonts-staging/<id>/OFL.txt komga-font-<id>/src/main/assets/OFL.txt`.
`fonts.json` (the `family` is the **name verified via fc-scan in Task 3**; `asset` the real file name; `label` the display name):
```json
[ { "family": "EB Garamond", "label": "EB Garamond", "asset": "fonts/EBGaramond.ttf", "license": "OFL-1.1" } ]
```
(Analogous per font with its verified `family`/`asset`/`label`.)

- [ ] **Step 5: Per module `README.md`** (text only — no image; the specimen comes via `previewUrl`)

Example `komga-font-ebgaramond/README.md`:
```markdown
# EB Garamond

A classic Garamond revival serif, well suited to long-form reading.

- **License:** SIL Open Font License 1.1 (OFL-1.1)
- **Upstream:** https://github.com/octaviopardo/EBGaramond12
- **Family name:** EB Garamond

Installs as a reading font for the novel/reflow reader. On E-Ink, larger sizes
keep the fine serifs crisp.
```
(Analogous per font: name, 1-sentence description, license OFL-1.1, upstream link, family name, short E-Ink note. For RFN fonts — Lora/Merriweather/Source Serif — NO renaming, original name.)

- [ ] **Step 6: Build check (all five modules compile/assemble)**

Run: `cd /home/gabriel/Documents/Projekte/KomgaReaderPlugins && ./gradlew :komga-font-ebgaramond:assembleDebug :komga-font-lora:assembleDebug :komga-font-merriweather:assembleDebug :komga-font-sourceserif:assembleDebug :komga-font-atkinson:assembleDebug -q 2>&1 | tail -20`
Expected: BUILD SUCCESSFUL; per font `komga-font-<id>/build/outputs/apk/debug/komga-font-<id>-debug.apk` exists.

- [ ] **Step 7: Commit**

```bash
cd /home/gabriel/Documents/Projekte/KomgaReaderPlugins && git add settings.gradle.kts komga-font-ebgaramond komga-font-lora komga-font-merriweather komga-font-sourceserif komga-font-atkinson && git commit -m "feat(fonts): 5 data-only font modules (EB Garamond, Lora, Merriweather, Source Serif 4, Atkinson Hyperlegible Next)

Co-Authored-By: Claude Opus 4.8 <noreply@anthropic.com>"
```

---

## Task 5: Copy APKs to plugins/ + generate specimens

Copy the five debug APKs into the `plugins/` directory using the index naming scheme, and generate one specimen PNG per font.

**Files:**
- Create: `$R/plugins/komga-font-<id>-0.1.0.apk` (×5)
- Create: `$R/plugins/specimens/<id>.png` (×5)

- [ ] **Step 1: Copy/rename APKs**

Run (per font): `cp komga-font-<id>/build/outputs/apk/debug/komga-font-<id>-debug.apk plugins/komga-font-<id>-0.1.0.apk` for all five ids.

- [ ] **Step 2: APK sanity (metadata + fingerprint)**

Per APK: `$HOME/Android/Sdk/build-tools/35.0.0/aapt2 dump xmltree --file AndroidManifest.xml plugins/komga-font-<id>-0.1.0.apk | grep -iE "DATA_CATEGORY|FONT|fonts.json|OFL|hasCode"` → must show DATA_CATEGORY=FONT, DATA_ASSET=fonts.json, LICENSE=OFL-1.1, hasCode=false.
Check cert SHA-256 (must match the standard debug fingerprint): `$HOME/Android/Sdk/build-tools/35.0.0/apksigner verify --print-certs plugins/komga-font-<id>-0.1.0.apk | grep -i "SHA-256"` → `f416a7f7...068da` (= `F4:16:A7:...:DA`). Note it.

- [ ] **Step 3: Generate specimens**

Run: `mkdir -p plugins/specimens` then per font: `python3 tools/make_specimen.py komga-font-<id>/src/main/assets/fonts/<Font>.ttf "<display name>" plugins/specimens/<id>.png`.
Check: per PNG exists, is not blank, dimensions 1000×420 (`python3 -c "from PIL import Image; print(Image.open('plugins/specimens/<id>.png').size)"`). Visually inspect a sample PNG (Read tool on the file) that the font really renders in its own face + readable.

- [ ] **Step 4: Commit**

```bash
cd /home/gabriel/Documents/Projekte/KomgaReaderPlugins && git add plugins/komga-font-*-0.1.0.apk plugins/specimens && git commit -m "build(fonts): 5 font APKs + specimen preview images into plugins/

Co-Authored-By: Claude Opus 4.8 <noreply@anthropic.com>"
```

---

## Task 6: repo.json entries + FONTS provenance.md + README

Register the five fonts in the index (with previewUrl/readmeUrl/license), document provenance, extend the repo README.

**Files:**
- Modify: `$R/repo.json`
- Create: `$R/FONTS provenance.md`
- Modify: `$R/README.md`

- [ ] **Step 1: repo.json — add five font entries**

In `repo.json` `plugins[]` add five objects (mind comma hygiene; valid JSON). Pattern per font (insert values; `fingerprint` = the standard debug SHA-256 confirmed in Task 5 `F4:16:A7:F7:44:DE:08:44:8F:E9:99:1C:AC:DB:2A:19:7E:14:82:DA:55:AE:2C:18:5F:EC:C6:24:C6:C0:68:DA`):
```json
{ "packageName": "com.komgareader.font.ebgaramond", "name": "EB Garamond", "description": "Classic Garamond serif for reading", "type": "font", "abiVersion": 2, "versionCode": 1, "versionName": "0.1.0", "apkUrl": "plugins/komga-font-ebgaramond-0.1.0.apk", "fingerprint": "F4:16:A7:F7:44:DE:08:44:8F:E9:99:1C:AC:DB:2A:19:7E:14:82:DA:55:AE:2C:18:5F:EC:C6:24:C6:C0:68:DA", "previewUrl": "plugins/specimens/ebgaramond.png", "readmeUrl": "komga-font-ebgaramond/README.md", "license": "OFL-1.1" }
```
Analogous for `lora` ("Lora serif, moderate contrast"), `merriweather` ("Merriweather serif, very readable"), `sourceserif` ("Source Serif 4 by Adobe"), `atkinson` ("Atkinson Hyperlegible Next — optimized for legibility").
Validate: `python3 -c "import json; json.load(open('repo.json'))"` → no error.

- [ ] **Step 2: FONTS provenance.md** (data-provenance mandatory fields per font)

Create `$R/FONTS provenance.md` with a table/section per font: name · upstream URL (permalink) · SPDX license (OFL-1.1) · scope (one Regular STATIC TTF) · filter/processing (STATIC selection or `fontTools` instancing if used) · collection date (2026-06-14) · commit/release pin · verified family name (from `families.txt`) · risk note (RFN for Lora/Merriweather/Source Serif → no derivative/no renaming; OFL coexists with AGPL, font = separate work). Closing line `Last full revision: 2026-06-14 (P3 font plugins)`.

- [ ] **Step 3: README.md — add the font category**

In `$R/README.md` add a short section that the repo now also contains **font plugins** (`type: font`, OFL-1.1, data-only) and how to build them (`./gradlew :komga-font-<id>:assembleDebug`, `tools/make_specimen.py`). English.

- [ ] **Step 4: Commit**

```bash
cd /home/gabriel/Documents/Projekte/KomgaReaderPlugins && git add repo.json FONTS provenance.md README.md && git commit -m "docs(repo): 5 font entries in repo.json + FONTS provenance + README

Co-Authored-By: Claude Opus 4.8 <noreply@anthropic.com>"
```

---

## Task 7: E2E on the emulator (real repo browser path)

Prove the whole chain works: repo browser shows a font row with info modal (preview + README), install (fingerprint + license gate OFL-1.1 allowed), picker shows the font with live sample, novel reader renders in it. **Only `emulator-5554`** — physical Boox `db4c96d` NEVER without explicit OK.

**Files:** none (verification).

- [ ] **Step 1: Get the app from main onto the emulator**

Build the current app (main = with P1/P2) + install ONLY on the emulator (never `installDebug` with the Boox connected):
Run: `cd /home/gabriel/Documents/Projekte/komga-reader-main && ./gradlew :app:assembleDebug -q && adb -s emulator-5554 install -r app/build/outputs/apk/debug/app-debug.apk`
(In case of a versionCode downgrade block: `adb -s emulator-5554 uninstall com.komgareader.app` first.)

- [ ] **Step 2: Start the local repo server (no GitHub push needed)**

Run (background): `cd /home/gabriel/Documents/Projekte/KomgaReaderPlugins && python3 -m http.server 8077 >/tmp/komga-repo-http.log 2>&1 &`
The emulator reaches the host via `10.0.2.2`. Repo URL for the app: `http://10.0.2.2:8077/repo.json`.
Run: `curl -s http://localhost:8077/repo.json | python3 -c "import json,sys; d=json.load(sys.stdin); print([p['packageName'] for p in d['plugins'] if p['type']=='font'])"` → must list the five font packages.

- [ ] **Step 3: Add the repo in the app + check the font row**

Start the app, Plugins tab → Repo settings (⚙) → add repo URL `http://10.0.2.2:8077/repo.json` → Reload (⟳). Filter "Fonts". A font row (e.g. "EB Garamond") must appear in "Available". Open the ℹ info modal → preview specimen image + rendered README + license "OFL-1.1" visible (screenshot `adb -s emulator-5554 exec-out screencap -p > /tmp/p3-info-modal.png`).
(UI navigation via `adb -s emulator-5554 shell uiautomator dump` + `input tap` as in P2; dismiss the notification-permission dialog with "Don't allow" if it appears.)

- [ ] **Step 4: Install + picker + reader**

Install one font via the ℹ/download control (confirm the PackageInstaller OS dialog). After install: Settings → Reader → font picker shows the font with a **live sample in the real face**; select it; open a NOVEL title → reflow renders in the font (screenshots `/tmp/p3-picker.png`, `/tmp/p3-reader.png`). License gate proof: OFL-1.1 was NOT blocked (install + registration succeeded).
If no NOVEL content is available: at minimum show picker + live sample; note the render step as "picker shows font, reader render = P2-proven".

- [ ] **Step 5: Cleanup + evidence**

Stop the HTTP server (`kill %1` or the python process). Uninstall the test font plugin from the emulator (`adb -s emulator-5554 uninstall com.komgareader.font.<id>`). Keep the screenshots as evidence. Confirm that `db4c96d` was never touched (`adb -s db4c96d shell pm list packages | grep komgareader.font` → empty). No commit.

---

## Task 8: Doc/memory sync + wrap-up

**Files:**
- Modify (app repo worktree `font-plugins-p3`): possibly `docs/PROJECT-STATUS.md` (font plugins now distributed), `README.md` if it lists plugin types.
- Memory (via memory tool, not in the repo): `font-plugins-research`, `data-plugin-distribution` set to "P3 done".

- [ ] **Step 1: Check komga-doc-sync (app repo)**

P3 changed **no** app code, only distribution content. Check whether an app doc lists plugin types/fonts that should mention "distributed font plugins now exist" (`docs/PROJECT-STATUS.md`). If yes, add briefly (English). If no, do nothing. Commit in the app repo worktree `/home/gabriel/Documents/Projekte/komga-reader/.claude/worktrees/font-plugins-p3`:
```bash
git -C /home/gabriel/Documents/Projekte/komga-reader/.claude/worktrees/font-plugins-p3 add -A && git -C /home/gabriel/Documents/Projekte/komga-reader/.claude/worktrees/font-plugins-p3 commit -m "docs: mention distributed font plugins (P3)

Co-Authored-By: Claude Opus 4.8 <noreply@anthropic.com>"
```
(If no app doc is affected, skip this commit.)

- [ ] **Step 2: Provenance/license cross-check**

Verify: per module `assets/OFL.txt` is in the APK (Task 5 aapt dump or `unzip -l plugins/komga-font-<id>-0.1.0.apk | grep OFL`), `FONTS provenance.md` covers all five, RFN fonts keep their original names. Confirm in the report.

- [ ] **Step 3: Verification note**

Summarize the E2E result (screenshots, fingerprint match, gate allowed). No further commit.

---

## Wrap-up

After Task 8: `superpowers:finishing-a-development-branch` for **both** repos separately:
- **KomgaReaderPlugins** (`feat/font-plugins`): merge to `main` + **push** (GitHub) makes sense here, so `PluginRepoDefaults.OFFICIAL_URL` serves the fonts — but push only with explicit user OK (outward action). Keep in mind the pending Aurora WIP (Task 1) is in there as its own commit.
- **komga-reader** (`feat/font-plugins-p3-fonts`): only spec/plan(/maybe docs) — local merge to `main` like in P2 (no push, `origin` is the foreign line / multi-session).
Memory updates (`font-plugins-research`, `data-plugin-distribution`) separately via the memory tool.
