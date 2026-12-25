# Font Plugins P3 — Five OFL Fonts + Specimen Generator + repo.json

> Date: 2026-06-14 · Status: Design approved · Phase: P3 of 3 (font plugin project)

## Context: the 3-spec project

- **P1 (done, on main):** generic discover UX (info modal with rendered README + preview image;
  `RepoPluginEntry` carries `previewUrl`/`readmeUrl`/`license`).
- **P2 (done, on main):** font subsystem — `PluginCategory.FONT`, crengine live registration
  (`nativeAddFont`), `extractFontAsset`, hard SPDX license gate (`FontLicensePolicy`, allowlist),
  picker merge + live sample.
- **P3 (this document):** publish the five real fonts as installable data-only font plugins
  — with preview image + README in the info modal and license hygiene. **No
  app-code change**: P3 only uses the category + gate built in P2 and the
  `repo.json` fields built in P1.

## Motivation

P2 built the subsystem and verified it with a manually produced test APK (EB Garamond), but
there are **no** officially distributed font plugins. P3 closes that: five curated, free
reading fonts, built + signed + indexed in the official distribution repo `KomgaReaderPlugins`,
so a user can discover them via plugins tab → repo browser (preview image + README),
install them (license gate allows OFL-1.1) and select them in the novel reader.

## Goals

1. Five data-only font APKs (one OFL-1.1 font each), built in the multi-module Gradle project
   `KomgaReaderPlugins`, debug-signed (standard fingerprint), placed in `plugins/`.
2. A **specimen PNG generator** (TTF → preview image) — deterministic, E-Ink suitable, one PNG per
   font under `plugins/specimens/`.
3. `repo.json` entries per font with `type:\"font\"`, `license:\"OFL-1.1\"`, `previewUrl` (specimen),
   `readmeUrl` (text README), `fingerprint`, `apkUrl`, `versionCode`/`versionName`.
4. **License hygiene:** OFL.txt shipped per module; `FONTS provenance.md` (source/URL/SPDX/date/
   commit pin/family name per font) per `data-provenance.md`; RFN fonts keep the
   original name (no derivative → no renaming obligation).
5. E2E: install at least one font via the real repo-browser path and render in the reader
   (emulator `emulator-5554`).

## Non-goals

- No change to the app repo `komga-reader` except spec/plan docs (P2 delivered all the code).
- No variable fonts (Android/Compose VF axes fragile) — only STATIC instances.
- No multi-face families (bold/italic as own faces) — one family = one Regular TTF in P3
  (the `FontSpec`/picker model is additively extensible, but YAGNI here).
- No UI typography (app font) — reading fonts for the NOVEL/crengine reader.

## Architecture

Everything in the distribution repo `KomgaReaderPlugins` (local clone
`/home/gabriel/Documents/Projekte/KomgaReaderPlugins`, GitHub `Gabriel-Graf/KomgaReaderPlugins`).
Spec/plan live in the app repo `komga-reader/docs/superpowers/` (consistency with P1/P2).

### A) Five font modules (one APK per font)

Granularity: **one APK per font** (5 modules), analogous to `komga-lang-{es,fr,it}` — the user
installs fonts individually. Each module follows the template `komga-reader-preset-eink`:

```
komga-font-<id>/
  build.gradle.kts           # com.android.application; namespace/applicationId
                             #   com.komgareader.font.<id>; minSdk 28; targetSdk 34; vc 1 / 0.1.0
  src/main/AndroidManifest.xml
  src/main/assets/fonts/<Font>.ttf   # STATIC Regular instance
  src/main/assets/fonts.json         # [FontSpec]
  src/main/assets/OFL.txt            # license text (OFL-1.1 obligation)
  README.md                          # text only (name/designer/upstream/license/E-Ink note)
```

`settings.gradle.kts` gets the five new `include(":komga-font-<id>")`.

Manifest per module:
```xml
<manifest xmlns:android="http://schemas.android.com/apk/res/android">
    <application android:label="<Font Name>" android:hasCode="false">
        <meta-data android:name="com.komgareader.plugin.DATA_CATEGORY" android:value="FONT" />
        <meta-data android:name="com.komgareader.plugin.DATA_ASSET"    android:value="fonts.json" />
        <meta-data android:name="com.komgareader.plugin.ABI_VERSION"   android:value="2" />
        <meta-data android:name="com.komgareader.plugin.LICENSE"       android:value="OFL-1.1" />
    </application>
</manifest>
```
ABI_VERSION stays **2** (the FONT category came with ABI 2; `PluginAbi.VERSION` is meanwhile 3 because of
PANEL_MODEL, MIN_SUPPORTED=1 → 2 lies in range 1..3, compatible).

`fonts.json` per module (one entry):
```json
[ { "family": "<exact FreeType family>", "label": "<Font Name>", "asset": "fonts/<Font>.ttf", "license": "OFL-1.1" } ]
```

The five fonts (details/upstreams: memory `font-plugins-research`):

| id / package suffix | `android:label` / FontSpec.label | family (FreeType) | RFN | upstream + pin |
|---|---|---|---|---|
| `ebgaramond` | EB Garamond | EB Garamond | no | google/fonts `ofl/ebgaramond` (commit pin) |
| `lora` | Lora | Lora | **yes** | cyrealtype/Lora-Cyrillic release v3.021 |
| `merriweather` | Merriweather | Merriweather | **yes** | SorkinType/Merriweather (commit pin) |
| `sourceserif` | Source Serif 4 | Source Serif 4 | **yes** | adobe-fonts/source-serif release 4.005R — **STATIC TTF**, not CFF2 VF |
| `atkinson` | Atkinson Hyperlegible Next | Atkinson Hyperlegible Next | no (trademark™) | googlefonts/atkinson-hyperlegible-next (commit pin) |

**Family-name criticality:** `FontSpec.family` must exactly match the internal FreeType name
(crengine selects via it: `novelFontFamily` → `font.face.default`). Check per TTF at build time via
`fc-scan --format '%{family}\n'` and enter it exactly in `fonts.json` (precedent: the P2 E2E
verified "EB Garamond" this way). RFN fonts keep the original name → no derivative, no
renaming.

### B) Specimen PNG generator

Tooling: **Python + Pillow**, script `tools/make_specimen.py` in `KomgaReaderPlugins`.

- Input: TTF path + display name + output path. Renders on a white background, black text
  (E-Ink suitable, maximum contrast): the **font name** (large) + an **English
  pangram** ("The quick brown fox jumps over the lazy dog") + upper/lowercase letters + digits,
  in the **actual font** (Pillow `ImageFont.truetype`). **Specimen text is English** (standard
  specimen convention; at the same time avoids missing special-glyph issues like "ẞ").
- Size such that the info modal shows it legibly; EB Garamond's fine hairlines → sufficiently large
  point size/pixel density, no downscaling blur.
- **Deterministic:** no date/random in the image; same TTF → byte-stable PNG (reproducible,
  diff-able). Pin the Pillow version.
- Output `plugins/specimens/<id>.png` (committed — small PNGs, not a binary giant like ONNX).
- A `tools/make_all_specimens.sh` (or a Python `main`) generates all five from the module TTFs.

### C) repo.json entries + docs

Per font one object in `repo.json` `plugins[]` (URLs **relative** to the repo base; the app
resolves them via `resolveRepoUrl`):
```json
{
  "packageName": "com.komgareader.font.<id>",
  "name": "<Font Name>",
  "description": "<short description, e.g. 'serif font for reading'>",
  "type": "font",
  "abiVersion": 2,
  "versionCode": 1,
  "versionName": "0.1.0",
  "apkUrl": "plugins/komga-font-<id>-0.1.0.apk",
  "fingerprint": "F4:16:A7:...:DA",   // standard debug key (known)
  "previewUrl": "plugins/specimens/<id>.png",
  "readmeUrl": "komga-font-<id>/README.md",
  "license": "OFL-1.1"
}
```

Split previewUrl vs. readmeUrl: `previewUrl` = specimen image; `README.md` = **text only**
(font name, designer/upstream link, license OFL-1.1, short "good for E-Ink" note). **No image in the
README** — the specimen already arrives in the modal via `previewUrl`; avoid double embedding.
(If README images were desired, they'd have to be absolute `raw.githubusercontent` URLs, since the
markdown renderer does not resolve relative image paths against the repo base — deliberately omitted.)

Provenance: `FONTS provenance.md` in the repo root with per font name · URL (permalink) · SPDX license ·
scope (one Regular TTF) · filter (STATIC selection) · collection date · commit/release pin ·
family name · risk note (RFN for Lora/Merriweather/Source Serif). OFL.txt per module = the
OFL's full-license-text obligation.

### D) Build & verification

1. Pull the TTFs from the upstreams, **select the STATIC Regular**, pin release/commit, pull OFL.txt per
   font. Check the family name per font via `fc-scan` → `fonts.json`.
2. Create the modules + `settings.gradle.kts`; per font `./gradlew :komga-font-<id>:assembleDebug` (debug-
   signed like the other data-only plugins → standard fingerprint).
3. Copy the APKs to `plugins/` (naming scheme `komga-font-<id>-0.1.0.apk`), generate specimens,
   extend `repo.json` + `FONTS provenance.md`.
4. **E2E on `emulator-5554`** (emulator only; never the Boox `db4c96d` without OK): a local repo server
   (or the default `repo.json` after push) → plugins tab → repo browser shows the font row with
   ℹ info modal (preview + README); install (fingerprint match) → picker shows the font with
   live sample → novel reader renders in it (screenshot proof). At least one font fully; the
   other four via discovery/install visual check.

## Data flow

```
Upstream TTF (STATIC, pinned) ──> komga-font-<id>/src/main/assets/fonts/<Font>.ttf
                                    + fonts.json (family via fc-scan) + OFL.txt + README.md
  ./gradlew :komga-font-<id>:assembleDebug ──> plugins/komga-font-<id>-0.1.0.apk (debug-signed)
  tools/make_specimen.py ──> plugins/specimens/<id>.png
  repo.json += { type:font, license:OFL-1.1, previewUrl, readmeUrl, fingerprint, apkUrl }
        │ (push KomgaReaderPlugins → GitHub raw)
        ▼
App (P1/P2, already on main): repo browser loads repo.json
  → info modal: previewUrl image + readmeUrl markdown + license display
  → install: download → fingerprint verify → [P2 gate A: isLicenseAllowed("OFL-1.1")=true] → PackageInstaller
  → scanLocal: discoverDataPlugins(FONT) → [gate B ok] → extractFontAsset → registerFont → allNovelFonts
  → picker shows font + live sample → reader renders in the family
```

## Error handling / pitfalls

- **Family-name mismatch:** most common error — `fc-scan` is mandatory per font; some families
  have sub-family suffixes (e.g. "EB Garamond 12"), the **primary** family name counts.
- **Variable font caught:** Adobe Source Serif also ships CFF2 VF — **explicitly pick the STATIC TTF**
  (release folder `*/TTF/`), otherwise crengine may not render it or render it wrong.
- **Specimen glyphs:** the English pangram uses basic Latin only (A–Z, a–z, 0–9) — fully present in all
  five fonts, no `.notdef`/tofu risk. (Hence English instead of a German sample with "ẞ".)
- **Fingerprint:** debug-signed → standard key SHA-256 (documented in `data-plugin-distribution`);
  repo install verifies against it. No release key in P3.
- **License gate (P2):** OFL-1.1 is on the allowlist → install/registration allowed; that is the
  proof that the gate lets the curated fonts through.

## E-Ink invariants

P3 delivers **data** (TTFs, JSON, PNGs) — no UI. The E-Ink invariants are enforced by the host (P2):
live sample is static, picker without motion. The specimen PNGs are black-on-white, high
contrast, legible at 1264×1680@300.

## License & doc obligations

- OFL.txt per module (OFL-1.1 obligation: ship the license text, keep the copyright/reserved-font-name notice).
- `FONTS provenance.md` (data-provenance) — in the **same commit** as the fonts.
- Extend `KomgaReaderPlugins/README.md` with the font category.
- App repo `NOTICE`: the fonts are **not** bundled into the app (separate APKs) → no
  app `NOTICE` entry needed; the license obligation is fulfilled by each plugin APK (OFL.txt in the asset).
- `komga-doc-sync` only touches P3 marginally (no app code) — move memory `font-plugins-research`/
  `data-plugin-distribution` to "P3 done".

## Tests

- **Specimen generator:** a small self-test/smoke — run the script against a TTF, check
  that a non-empty PNG of the expected size is produced and (sample) is not pure white (glyphs
  rendered). Deterministic: run twice → identical bytes.
- **fonts.json consistency:** per font `fc-scan` family name == `fonts.json.family` (build check/
  script assert).
- **APK sanity:** `aapt2 dump xmltree` per APK → metadata (DATA_CATEGORY=FONT, LICENSE=OFL-1.1,
  hasCode=false) + asset present.
- **E2E:** see D) — discovery→info modal→install→picker→reader on the emulator, ≥1 font fully.

## Boundary / follow-up

P3 completes the font plugin project. Later additive possibilities (not part of P3): multi-face
families (bold/italic), more fonts, a release signing key instead of debug, auto-specimen in
CI. The picker/gate/discovery path (P2) stays unchanged.
