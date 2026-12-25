package com.inkleaf.data.plugin

import com.inkleaf.domain.model.ColorRolesSpec
import com.inkleaf.domain.model.ThemeSpec
import com.inkleaf.domain.model.TypoSpec
import com.inkleaf.domain.model.UiPackSpec
import com.inkleaf.plugin.PluginAbi
import org.json.JSONObject

/**
 * Parses the `ui_pack.json` asset of a UI pack plugin (data-only category UI_PACK) into [UiPackSpec].
 * Pure — no Android/I/O; the JSON comes from the host as a string. Analog [parseLanguageSpec]/
 * [parseReaderPresetSpecs] (`org.json`); `data` needs **no** new module dep (only `domain` +
 * `org.json` + `plugin-api` for the ABI gate).
 *
 * - `null` when the JSON is broken (no top-level object) **or** the ABI version lies outside the
 *   supported range ([PluginAbi.MIN_SUPPORTED]..[PluginAbi.VERSION]).
 * - If `abiVersion` is missing in the JSON, it inherits [manifestAbi] declared in the manifest.
 * - All three sections (shell/icons/theme) are optional and tolerant: missing → null/empty. The
 *   caller filters out ineffective packs via [UiPackSpec.hasAnyOverride].
 * - Invalid entries in the icon remap map (non-string values) are skipped; the validity
 *   of the IconKey names is only checked by the app-side converter (`UiPackSpec.toIconPack`).
 * - Schema `theme`: `cornerRadius` (Int dp), `elevation` (Bool), `typography` {headlineWeight/titleWeight/
 *   headlineTrackingEm}, `light`/`dark` each with the 8 roles background/surface/navDock/accent/onAccent/
 *   onBackground/onSurfaceVariant/outline (all `#RRGGBB`, all optional). Full reference: `docs/ui-packs/README.md`.
 */
fun parseUiPackSpec(
    json: String,
    packageName: String,
    displayName: String,
    manifestAbi: Int,
): UiPackSpec? {
    val obj = runCatching { JSONObject(json) }.getOrNull() ?: return null
    val abi = if (obj.has("abiVersion")) obj.optInt("abiVersion", manifestAbi) else manifestAbi
    if (abi !in PluginAbi.MIN_SUPPORTED..PluginAbi.VERSION) return null

    val shell = obj.optJSONObject("shell")
    val navStyle = shell?.optString("navStyle")?.takeIf { it.isNotBlank() }

    val iconsObj = obj.optJSONObject("icons")
    val iconRemap = buildMap {
        iconsObj?.keys()?.forEach { key ->
            val value = iconsObj.get(key)
            if (value is String && value.isNotBlank()) put(key, value)
        }
    }

    val theme = obj.optJSONObject("theme")
    val accentHex = theme?.optString("accent")?.takeIf { it.isNotBlank() }
    // optInt(key) would silently return 0 for an unparseable string (e.g. "four") → wrong
    // corner radius without user intent. The sentinel default cleanly separates "missing/unparseable" from a real 0.
    val cornerRadiusDp = theme?.optInt("cornerRadius", Int.MIN_VALUE)?.takeIf { it != Int.MIN_VALUE }

    val themeSpec = theme?.let { t ->
        fun roles(key: String): ColorRolesSpec? = t.optJSONObject(key)?.let { o ->
            ColorRolesSpec(
                background = o.optString("background").takeIf { it.isNotBlank() },
                surface = o.optString("surface").takeIf { it.isNotBlank() },
                navDock = o.optString("navDock").takeIf { it.isNotBlank() },
                accent = o.optString("accent").takeIf { it.isNotBlank() },
                onAccent = o.optString("onAccent").takeIf { it.isNotBlank() },
                onBackground = o.optString("onBackground").takeIf { it.isNotBlank() },
                onSurfaceVariant = o.optString("onSurfaceVariant").takeIf { it.isNotBlank() },
                outline = o.optString("outline").takeIf { it.isNotBlank() },
            )
        }
        val light = roles("light")
        val dark = roles("dark")
        if (light == null && dark == null) {
            null
        } else {
            val typo = t.optJSONObject("typography")?.let { p ->
                TypoSpec(
                    headlineWeight = p.optInt("headlineWeight", Int.MIN_VALUE).takeIf { it != Int.MIN_VALUE },
                    titleWeight = p.optInt("titleWeight", Int.MIN_VALUE).takeIf { it != Int.MIN_VALUE },
                    // .isFinite() discards NaN/Infinity from an unparseable value (org.json then returns NaN) —
                    // consistent with the sentinel guard above, no NaN tracking into rendering.
                    headlineTrackingEm = if (p.has("headlineTrackingEm")) p.optDouble("headlineTrackingEm").toFloat().takeIf { it.isFinite() } else null,
                )
            }
            ThemeSpec(
                light = light,
                dark = dark,
                cornerRadiusDp = cornerRadiusDp,
                elevation = if (t.has("elevation")) t.optBoolean("elevation") else null,
                typography = typo,
            )
        }
    }

    return UiPackSpec(
        packageName = packageName,
        displayName = displayName,
        abiVersion = abi,
        navStyle = navStyle,
        iconRemap = iconRemap,
        accentHex = accentHex,
        cornerRadiusDp = cornerRadiusDp,
        theme = themeSpec,
    )
}
