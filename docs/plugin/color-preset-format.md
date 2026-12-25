# Color-preset format (plugin type c)

Specification of the JSON format for importable color presets. These presets are purely
declarative data — no code, no classloader — and serve as proof of the load path for the
plugin architecture (plugin decision 5, `big-picture-and-goals.md`).

## ABI version

Current: `1`. Valid: `1 ≤ abiVersion ≤ 1` (both bounds in `PluginAbi` in `plugin-api`).

## Format

```json
{
  "abiVersion": 1,
  "name": "Kaleido Warm",
  "saturation": 1.3,
  "contrast": 1.1,
  "brightness": 0.05
}
```

### Fields

| Field | Type | Description | Range (after clamp) |
|---|---|---|---|
| `abiVersion` | Integer | ABI version marker | 1..1 (current) |
| `name` | String | Display name of the preset | any (non-empty) |
| `saturation` | Float | Color saturation (1.0 = neutral, 0.0 = gray) | 0.5 .. 2.0 |
| `contrast` | Float | Contrast (1.0 = neutral) | 0.5 .. 2.0 |
| `brightness` | Float | Brightness (0.0 = neutral) | −0.5 .. 0.5 |

Values outside the range are clamped to the respective minimum/maximum on import
(`ColorPresetImporter.toProfile`). Phase-2 fields (gamma, black point, white point, sharpen,
dithering) cannot yet be set via the JSON interface — they keep their `ColorProfile` defaults.

## Implementation

- `plugin-api` → `com.inkleaf.plugin.ColorPresetSpec` + `PluginAbi`
- `data` → `com.inkleaf.data.plugin.ColorPresetImporter`
- JSON parsing lives in the `app` layer (`ColorFilterViewModel.importPresetJson`) via
  `org.json.JSONObject` (Android runtime, no extra dependency in `plugin-api`).

## Import path (in-app)

Settings → Color filter → "Import preset" → `ActivityResultContracts.OpenDocument`
(`application/json`) → JSON parsing → `ColorPresetImporter.toProfileOrNull` → DB upsert
→ preset appears in the profile list, `builtIn = false`, deletable.

## Provenance / license

Preset files are user-generated configuration data (decimal numbers) — not a copyrightable
work. No license obligations. The app relies solely on type safety (clamped) and the ABI
gate; the user deliberately imports from a file they chose themselves.

Last revised: 2026-06-09
