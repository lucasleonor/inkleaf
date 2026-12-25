# Panel-confidence config + misdetection capture — Design spec

**Date:** 2026-06-17
**Branch:** `feat/panel-confidence-config` (komga-reader)
**Status:** komga-reader side BUILT (Tasks 4–15, branch `feat/panel-confidence-config`). ComicCutter 0.4.0 released. KomgaReaderPlugins plugin (`komga-panel-model-yolo`, Task 17) still pending. Spans **four repos**: ComicCutter (lib), komga-reader (app + `plugin-api`),
KomgaReaderPlugins (`komga-panel-model-yolo` plugin).
**Builds on:** `2026-06-12-data-plugin-foundation-design.md` (generic `PluginCategory` +
`discoverDataPlugins`) and `2026-06-12-data-plugin-features-design.md` (`PluginConfigForm`,
data-only pattern).

## Problem & motivation

Three related wishes around the `PANEL_MODEL` plugin (YOLO panel detection):

1. **Adjustable minimum confidence.** Today the detector threshold is hardwired:
   `PanelSourceProvider.kt:40` → `MlFilter(0.25f, 0.7f, 0.0f, null)`. The user wants to set the
   minimum confidence for a valid panel themselves — via a **gear on the
   plugin** in the plugins tab (data-only plugins today have only info + uninstall, no gear).
2. **Debug overlay with confidence + panel number.** The existing panel debug overlay
   (`guidedPanelOverlay`) draws only rectangles. It should show, per panel at the top-left, the **number**
   (reading-order index) **and the confidence**.
3. **Misdetection capture for PC labeling.** Instead of rebuilding a box editor on E-Ink
   (latency, touch precision, duplicating the existing `mllabeltool`), the reader overlay gets a
   **1-tap capture button**: copies the current page **plus the currently detected
   (wrong) panels** into a configurable target directory. Labeled + retrained on the
   PC with the existing `mllabeltool` (loads folder, shows sidecar as prediction baseline,
   exports YOLO-txt) → `komga-yolo-spike` (train + INT8 quantize).

### Architecture reality (why four repos)

- The threshold is **host behavior**, not plugin data: the plugin only delivers the
  model bytes (`hasCode="false"`), the host runs the inference. `MlFilter`'s confidence is
  already a **runtime constructor parameter** → changing the value is cheap.
- `com.panela.comiccutter.PanelRect` carries **only** `x/y/width/height`, **no score** (verified
  via `javap` on `comic-cutter-jvm-0.3.1.jar`). The overlay confidence display therefore needs a
  **ComicCutter lib change** (pass the score through on the panel), republished on JitPack,
  version bumped in komga-reader.
- Data-only plugins today have **no** config path: `ConfigSchema`/`PluginConfigForm` are bound to
  code `SourcePlugin`s; `FieldType` knows only `TEXT/SECRET/URL/BOOL`, **no NUMBER**.

## Scope

### In the spec
1. **ComicCutter**: `PanelRect.score: Float`; ML source fills it; geometric source sets e.g. `1.0`.
   Release `0.4.0` (JitPack).
2. **plugin-api**: `FieldType.NUMBER`; `ConfigField` extended with `min/max/step` (nullable).
3. **Generic data-plugin config** (host): plugin declares the schema via a `config.json` asset +
   manifest key `DATA_CONFIG`; host reads it resource-only; persists values in Room
   (`plugincfg:<pkg>:<key>`); gear on `DataPluginRow`; config form with **slider** renderer.
4. **PanelSourceProvider** reads the stored confidence instead of `0.25`; rebuilds the source on
   value change.
5. **Debug overlay**: per panel `#<index> <score>` at the top-left.
6. **Capture loop**: SAF folder picker in settings (persisted tree URI); capture icon button in the
   reader overlay; copies page image + sidecar JSON (mllabeltool prediction format).
7. **komga-panel-model-yolo**: `config.json` asset + `DATA_CONFIG` meta + ABI bump; `repo.json`.

### NOT in the spec (YAGNI)
- NMS/IoU adjustable (stay hardcoded).
- Box editor / in-reader labeling.
- Retraining automation (stays manual on PC: mllabeltool → komga-yolo-spike).
- Generic slider for other data plugins than PANEL_MODEL (the mechanics are generic, but
  only this plugin ships a `config.json` for now).

## Design

### A · ComicCutter — score on the panel (lib, release 0.4.0)

```kotlin
data class PanelRect(
    val x: Int, val y: Int, val width: Int, val height: Int,
    val score: Float = 1.0f,   // additive, default 1.0 → existing callers do not break
)
```
- `MlPanelSource`/`MlFilter`: write the post-NMS score into `PanelRect.score`.
- `GeometricPanelSource`: `score = 1.0f` (no confidence notion → "certain").
- `ReadingOrder.sort` stays unchanged (sorts by geometry, score travels along).
- **Release:** tag `0.4.0` → JitPack builds. komga-reader bumps
  `com.github.Gabriel-Graf.ComicCutter:comic-cutter-{jvm,onnx-jvm}:0.4.0`.
- **Lib tests:** ML source fills score (>0, ≤1); geometric source = 1.0; `copy` default applies.

### B · plugin-api — NUMBER field type

```kotlin
enum class FieldType { TEXT, SECRET, URL, BOOL, NUMBER }

data class ConfigField(
    val key: String, val label: String, val type: FieldType,
    val required: Boolean = false, val default: String? = null,
    val min: Double? = null, val max: Double? = null, val step: Double? = null, // only NUMBER
)
```
- Additive; existing code-plugin `configSchema()` (Kavita/Calibre) untouched.
- ABI: increase `PluginAbi.VERSION` additively (new capability), `MIN_SUPPORTED` unchanged.

### C · Host — generic data-plugin config

**Declaration (no code).** New manifest key parallel to `DATA_ASSET`:
```kotlin
const val DATA_CONFIG = "com.komgareader.plugin.DATA_CONFIG"  // asset name of the config.json
```
`config.json` (plugin asset):
```json
{ "fields": [
  { "key": "min_confidence", "label": "Minimum confidence", "type": "NUMBER",
    "min": 0.1, "max": 1.0, "step": 0.05, "default": "0.25" } ] }
```

**Discovery + parse.** `discoverDataPlugins(category)` additionally returns the optional
`configJson` (resource-only via `createPackageContext(pkg, 0)`, same path as the model bytes).
Pure parser in `:data`: `parseConfigSchema(json): ConfigSchema?` (org.json, NUMBER with
min/max/step; skip unknown fields).

**Persistence.** Values as key-value in the existing Room `SettingsDao`, key schema
`plugincfg:<packageName>:<fieldKey>`. New `SettingsRepository` methods:
```kotlin
fun pluginConfig(pkg: String, key: String): Flow<String?>
suspend fun setPluginConfig(pkg: String, key: String, value: String)
```
Effective value = stored ?: `ConfigField.default`. No new table (YAGNI, follows the
colour-/reader-preset line "no Room table when KV suffices").

**UI.** `PluginsScreen.DataPluginRow`: **gear visible when the plugin carries a `config.json`**
(schema non-empty). Tap → `PluginConfigForm` reused, extended with a **slider renderer**
for `NUMBER` (themed custom slider, E-Ink animation host-gated; min/max/step
from the field, live value label). Save → `setPluginConfig`.

### D · PanelSourceProvider — read confidence

```kotlin
val conf = settings.pluginConfig(PANEL_YOLO_PKG, "min_confidence").first()?.toFloatOrNull() ?: 0.25f
MlPanelSource(OnnxModelRunner(bytes), MlFilter(conf, 0.7f, 0.0f, null))
```
- `PanelSourceProvider` caches the source; on confidence change **invalidate** (rebuild the
  source) so the next detection uses the new value. Observe the confidence flow or
  re-read on reader entry (simplest correct variant: invalidate when the read value
  differs from the last built one).

### E · Debug overlay — index + score

- `ComicPageLoader.PageDetection.panels: List<PanelRect>` carries the score after (A).
- Overlay (reader Compose, behind `guidedPanelOverlay`): per panel top-left text
  `#${i + 1} ${"%.2f".format(panel.score)}` (e.g. `#1 0.83`). Index = position in the
  reading-order-sorted list (1-based). Small, high-contrast, E-Ink-suitable.

### F · Misdetection capture (PC labeling loop)

**Settings (SAF).** New reader-/tools settings row "Misdetection target folder":
- Button → `ACTION_OPEN_DOCUMENT_TREE`; persist the result tree URI via
  `contentResolver.takePersistableUriPermission(...)`; store the URI string in Room
  (`misdetection_dir`). Show the chosen folder name; "Remove" possible.
- **No** raw file path (scoped storage) — write via `DocumentFile`/`ContentResolver`.

**Reader overlay button.** Icon button in the comic reader overlay, **only visible when
`misdetection_dir` is set**. Tap (on the current page) writes into the tree:
- Image: `<series>_<bookId>_p<page>.png` (original/render bitmap of the page).
- Sidecar: `<…>.json` in the **mllabeltool prediction format**, **pixel-space**:
  ```json
  { "items": [ { "box": [x, y, w, h], "label": "panel", "score": 0.83 } ] }
  ```
  Boxes = current (wrong) detection, scaled to original-image pixels. Toast/snackbar confirms.
- File names collision-safe (series+book+page); if the file exists, suffix `_2` etc.

**PC side (docs, no code here).** `mllabeltool` opens the folder → sidecar appears as
prediction baseline → correct → export YOLO-txt → `komga-yolo-spike` train + INT8 quantize →
new `best.int8.onnx` into the plugin. README section in the plugin links the loop.

### G · komga-panel-model-yolo (KomgaReaderPlugins repo)

- `src/main/assets/config.json` (schema from C).
- Manifest: `<meta-data android:name="com.komgareader.plugin.DATA_CONFIG" android:value="config.json" />`;
  raise `ABI_VERSION` to the new ABI.
- `repo.json`: catch up ABI/version of the plugin.
- README: document the misdetection-capture → mllabeltool → retrain loop.

## Data flow

```
Plugin(config.json) ──discoverDataPlugins──> Host parseConfigSchema ──> ConfigSchema(NUMBER)
        │                                                                      │
   Gear(DataPluginRow) ──> PluginConfigForm(slider) ──setPluginConfig──> Room(plugincfg:…)
        │                                                                      │
PanelSourceProvider.pluginConfig(min_confidence) ──> MlFilter(conf) ──> MlPanelSource.detect()
        │                                                                      │
   ComicPageLoader.detect ──> PageDetection(panels: PanelRect{score}) ──> ReadingOrder.sort
        │                                                  │
   Overlay #idx score (guidedPanelOverlay)        Capture button ──> DocumentFile(png + sidecar json)
```

## Tests (test-driven mandatory)

- **ComicCutter (lib):** ML source writes score (0<s≤1); geometric=1.0; `copy` default.
- **plugin-api:** `ConfigField`-NUMBER with min/max/step constructible (data class, trivial).
- **:data parser (pure):** `parseConfigSchema` — NUMBER with/without min/max/step; default;
  unknown type skipped; empty/broken JSON → `null`/empty.
- **SettingsRepository:** `pluginConfig`/`setPluginConfig` round-trip; default fallback.
- **PanelSourceProvider:** read confidence lands in `MlFilter` (via test doubles/seam);
  invalidation on value change.
- **Capture (pure):** sidecar JSON serialization (PanelRect→pixel-space items, scaling);
  file-name collision suffix. SAF I/O itself = thin shell, integration test `assumeTrue`-gated.
- **E2E (`assumeTrue`-gated like colour preset):** plugin with `config.json` → discovery → schema →
  form → `setPluginConfig` → value takes effect in PanelSourceProvider.

## Architecture references (binding rules)

- `architecture-seams.md` — discovery/config reading stays in `plugin-host`; `domain` network-/I/O-free;
  SAF I/O in the app shell.
- `plugin-domain` — data-only config = additive capability (schema-via-asset, no code).
- `source-extensibility.md` — new capability = parser + persistence + UI, no core rework.
- `eink-design-language.md` + `animation-gating.md` — slider/picker animated host-gated.
- `shared-structure-before-variants.md` — `PluginConfigForm` shared for code and data plugins.
- `docs-match-code` — update this spec + `architecture-seams.md` in the same commit once built;
  `data-provenance` (global) — keep training/capture data origin in the plugin README.

## Decisions (recorded)

| Fork | Decision |
|---|---|
| Confidence UI | Generic data-plugin config (gear), `config.json` asset + `DATA_CONFIG` meta. |
| Thresholds | Only confidence, slider **0.1–1.0**, default 0.25, step 0.05. NMS/IoU stay hardcoded. |
| Config persistence | Room KV `plugincfg:<pkg>:<key>`, no new table. |
| Overlay | `#<reading-order-index> <score 2 decimals>` top-left per panel. |
| Score source | ComicCutter `PanelRect.score` (lib release 0.4.0, additive default 1.0). |
| Capture content | Image **+** sidecar JSON (mllabeltool prediction format, pixel-space). |
| Capture target | SAF tree URI (persisted), **no** raw path. Button only when folder set. |
| Labeling location | PC (mllabeltool → komga-yolo-spike). No in-reader editor. |
| Repos | ComicCutter (lib) + komga-reader (app+plugin-api) + KomgaReaderPlugins (plugin). |
