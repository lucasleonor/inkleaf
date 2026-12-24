# UI packs — external skins for InkLeaf

A **UI pack** is an installable Android APK that purely declaratively replaces parts of the app
UI — without a single line of code. The host renders everything; the APK only ships a JSON asset.

---

## 1. What a UI pack is — and what it is not

### What it is

- A **data-only APK** (`android:hasCode="false"`) with a single asset: `assets/ui_pack.json`.
- The descriptor declaratively replaces up to three things: the **navigation skeleton** (shell),
  the **icon mappings**, and the **theme** (colors, radii, typography).
- The **host renders everything**. The pack ships data, not Compose lambdas.

### What is NOT possible

| No | Why |
|---|---|
| No Compose/Kotlin code in the pack | Plugin code with host rights would take the whole app down on a crash and override E-Ink invariants. |
| No font files | Typography tuning is limited to weights and tracking (numbers, no TTF/OTF). |
| Color override does not apply in E-Ink mode | On mono/Kaleido E-Ink the host enforces the monochrome theme (`DisplayBehavior.allowsAccentColor = false`) — external colors are ignored. Radii, typography, shell and icons always apply. |
| No arbitrary Material roles | Only the eight exposed roles (see below) — the host conservatively derives all others. |

---

## 2. AndroidManifest

Copy the sample module from `plugin/komga-ui-pack-sample/` and adjust `namespace`, `applicationId`
and `android:label`. The rest of the manifest stays **verbatim**:

```xml
<?xml version="1.0" encoding="utf-8"?>
<manifest xmlns:android="http://schemas.android.com/apk/res/android">
    <application android:label="My UI pack" android:hasCode="false">
        <meta-data
            android:name="com.inkleaf.plugin.DATA_CATEGORY"
            android:value="UI_PACK" />
        <meta-data
            android:name="com.inkleaf.plugin.DATA_ASSET"
            android:value="ui_pack.json" />
        <meta-data
            android:name="com.inkleaf.plugin.ABI_VERSION"
            android:value="2" />
    </application>
</manifest>
```

Required fields:

| Metadata key | Value |
|---|---|
| `DATA_CATEGORY` | `UI_PACK` (fixed) |
| `DATA_ASSET` | `ui_pack.json` (asset path relative to `assets/`) |
| `ABI_VERSION` | `2` (current ABI version) |

---

## 3. Schema reference

All three sections are **optional** (a pack may provide one, two or all three).
If a section is missing → the host default remains. Fields missing within a section are also
tolerantly discarded, never a crash.

### 3.1 `shell` — navigation skeleton

```json
"shell": {
  "navStyle": "FLOATING_NAV"
}
```

| Field | Type | Possible values | Meaning |
|---|---|---|---|
| `navStyle` | String | `BOTTOM_BAR`, `DRAWER`, `FLOATING_NAV` | Overrides the device-size-based form-factor default. If missing → the form-factor heuristic remains. |

### 3.2 `icons` — icon glyph remapping

```json
"icons": {
  "Settings": "Palette",
  "Reader":   "Bookmark"
}
```

This is a **map from IconKey name to IconKey name** (both must be valid `IconKey` enum values).
Meaning: "render the semantics of the left key with the glyph of the right one."

Invalid keys or values are silently discarded. A partial pack does not have to cover all keys —
missing keys fall back to the default.

Complete list of available `IconKey` names:

```
Close, Back, Forward, Check, Plus, Minus,
ChevronRight, ChevronDown, ChevronUp,
Home, Search, Refresh, Edit, Settings, Delete,
Download, Local, Cloud, Info, Filter, Overflow, Stop,
GridView, LargeGridView, ListView,
Bookmark, BookmarkFilled,
Library, Groups, Plugins,
Contrast, Palette, Reader, Language, Connection,
ReaderMode, PanelMode, Typography, TableOfContents,
AlignLeft, AlignJustify
```

### 3.3 `theme` — colors, radii, typography

All fields optional. Missing color roles remain at the Material default of the respective mode.

#### Structural fields

| Field | Type | Range | Meaning |
|---|---|---|---|
| `cornerRadius` | Int (dp) | 0–32 | Corner radius of cards. Always applies (invariant-neutral). |
| `elevation` | Boolean | `true` / `false` | Shadow/elevation on (`true`) or flat (`false`). |
| `typography.headlineWeight` | Int | 100–900 | Font weight for headlines. |
| `typography.titleWeight` | Int | 100–900 | Font weight for titles. |
| `typography.headlineTrackingEm` | Float | e.g. `-0.02` | Letter spacing of headlines in em. |

#### Color roles (`light` and/or `dark`)

Both blocks are optional. If a mode is missing → the host mirrors the other (a light-only pack
also acts as dark fallback and vice versa). If both are missing → no color override (the
tokenOverride path for flat `accent`/`cornerRadius` remains).

> **Important:** `cornerRadius`, `elevation` and `typography` are only applied **together with at
> least one color mode** (`light`/`dark`). A pack with *only* typography/radius but no
> `light`/`dark` is ineffective (no-op) — always provide at least one color block when you set
> radius/typography.

All colors as `#RRGGBB` hex strings, all optional:

| Role | Meaning |
|---|---|
| `background` | Background color of the whole app |
| `surface` | Card and sheet surface |
| `navDock` | Bottom navigation bar surface |
| `accent` | Primary color / accent (buttons, active elements) |
| `onAccent` | Text/icons on the accent background |
| `onBackground` | Text/icons on the background |
| `onSurfaceVariant` | Secondary text on surfaces |
| `outline` | Borders, divider lines |

> **E-Ink note:** The whole color section (`light`/`dark`) is applied by the host only when
> `DisplayBehavior.allowsAccentColor` — i.e. in smartphone/LCD mode. On mono and Kaleido E-Ink
> the host ignores external colors and stays with the device-class's own mono pack. Radii,
> typography, shell and icons always apply.

---

## 4. Complete example — Aurora UI pack

The Aurora pack reproduces the in-tree `AuroraPack` look purely declaratively
("1→3 proof": in-tree Compose pack → data APK delivers the same).

**`assets/ui_pack.json`**:

```json
{
  "shell": {
    "navStyle": "FLOATING_NAV"
  },
  "theme": {
    "cornerRadius": 16,
    "elevation": true,
    "typography": {
      "headlineWeight": 700,
      "titleWeight": 700,
      "headlineTrackingEm": -0.02
    },
    "light": {
      "background":       "#FFFFFF",
      "surface":          "#EDEDEF",
      "navDock":          "#E1E1E4",
      "accent":           "#3D5AFE",
      "onAccent":         "#FFFFFF",
      "onBackground":     "#1A1B1E",
      "onSurfaceVariant": "#6B6C70",
      "outline":          "#D3D3D6"
    },
    "dark": {
      "background":       "#15171C",
      "surface":          "#1C1F26",
      "navDock":          "#1C1F26",
      "accent":           "#3D5AFE",
      "onAccent":         "#FFFFFF",
      "onBackground":     "#E9EAEE",
      "onSurfaceVariant": "#9296A0",
      "outline":          "#2E313A"
    }
  }
}
```

This pack sets no `icons` section — all icons remain at the default.

---

## 5. Walkthrough: how to build a UI pack

### Step a — copy the module

```bash
cp -r plugin/komga-ui-pack-sample plugin/komga-ui-pack-mypack
```

Open `plugin/komga-ui-pack-mypack/app/build.gradle.kts` and adjust:

```kotlin
android {
    namespace = "com.myname.uipack.mypack"
    defaultConfig {
        applicationId = "com.myname.uipack.mypack"
    }
}
```

Adjust `android:label` in `AndroidManifest.xml`.

### Step b — write `assets/ui_pack.json`

Create `app/src/main/assets/ui_pack.json` (the directory already exists in the sample).
Only enter the sections your pack should override — omit all others.

### Step c — build the APK

```bash
cd plugin/komga-ui-pack-mypack
./gradlew assembleDebug
# APK ends up in: app/build/outputs/apk/debug/app-debug.apk
```

### Step d — get the cert fingerprint

```bash
apksigner verify --print-certs app/build/outputs/apk/debug/app-debug.apk | grep "SHA-256"
```

Note the printed `SHA-256` value (colon-separated hex bytes) — it is entered in the
repo index as `fingerprint` and checked by the host on install (TOFU pinning).

### Step e — distribution repo entry

Clone the distribution repo (`Gabriel-Graf/KomgaReaderPlugins`) and:

1. Copy the APK to `plugins/komga-ui-pack-mypack-1.0.0.apk`.
2. Add an entry under `"plugins"` in `repo.json`:

```json
{
  "packageName": "com.myname.uipack.mypack",
  "name": "My UI pack",
  "description": "Short description of the pack",
  "type": "ui_pack",
  "abiVersion": 2,
  "versionCode": 1,
  "versionName": "1.0.0",
  "apkUrl": "plugins/komga-ui-pack-mypack-1.0.0.apk",
  "fingerprint": "XX:XX:XX:..."
}
```

3. Commit and push both.

### Step f — install and activate in the app

1. Open the **in-app repo browser** (Plugins tab → `+`).
2. Find your pack in the list → **Install** (the OS install dialog appears).
3. After installation: **Settings → Appearance → UI pack** → select your pack.
4. The selected pack is active immediately (shell/icons). In smartphone mode also the colors.

---

## 6. E-Ink note

Colors and elevation (`theme.light`/`theme.dark`, `theme.elevation`) are applied by the host
**only on smartphone/LCD devices**. On E-Ink devices (mono and Kaleido Boox) the
device-class's own monochrome look remains — this protection is host-enforced and cannot be
bypassed by a pack.

**Invariant-neutral fields** (apply on every device):
- `shell.navStyle` — navigation skeleton
- `icons` — icon glyphs
- `theme.cornerRadius` — corner radius
- `theme.typography` — font weights and tracking
