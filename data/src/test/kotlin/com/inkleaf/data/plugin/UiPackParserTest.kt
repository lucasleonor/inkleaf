package com.inkleaf.data.plugin

import com.inkleaf.plugin.PluginAbi
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class UiPackParserTest {
    private val pkg = "com.example.uipack"
    private val name = "Example Pack"
    private val abi = 2

    @Test fun parsesFullPack() {
        val json = """
            {"abiVersion":2,
             "shell":{"navStyle":"DRAWER"},
             "icons":{"Home":"Library","Settings":"Palette"},
             "theme":{"accent":"#3A5BC7","cornerRadius":4}}
        """.trimIndent()
        val spec = parseUiPackSpec(json, pkg, name, abi)!!
        assertEquals(pkg, spec.packageName)
        assertEquals(name, spec.displayName)
        assertEquals("DRAWER", spec.navStyle)
        assertEquals(mapOf("Home" to "Library", "Settings" to "Palette"), spec.iconRemap)
        assertEquals("#3A5BC7", spec.accentHex)
        assertEquals(4, spec.cornerRadiusDp)
        assertTrue(spec.hasAnyOverride)
    }

    @Test fun iconsSectionOnly() {
        val spec = parseUiPackSpec("""{"icons":{"Home":"Library"}}""", pkg, name, abi)!!
        assertEquals(mapOf("Home" to "Library"), spec.iconRemap)
        assertNull(spec.navStyle)
        assertNull(spec.accentHex)
        assertNull(spec.cornerRadiusDp)
        assertTrue(spec.hasAnyOverride)
    }

    @Test fun shellSectionOnly() {
        val spec = parseUiPackSpec("""{"shell":{"navStyle":"BOTTOM_BAR"}}""", pkg, name, abi)!!
        assertEquals("BOTTOM_BAR", spec.navStyle)
        assertTrue(spec.iconRemap.isEmpty())
        assertTrue(spec.hasAnyOverride)
    }

    @Test fun themeSectionOnly() {
        val spec = parseUiPackSpec("""{"theme":{"cornerRadius":8}}""", pkg, name, abi)!!
        assertEquals(8, spec.cornerRadiusDp)
        assertNull(spec.accentHex)
        assertTrue(spec.hasAnyOverride)
    }

    @Test fun emptyPackWithoutOverride() {
        val spec = parseUiPackSpec("{}", pkg, name, abi)!!
        assertFalse(spec.hasAnyOverride)
    }

    @Test fun brokenJsonYieldsNull() {
        assertNull(parseUiPackSpec("not json", pkg, name, abi))
        assertNull(parseUiPackSpec("[1,2,3]", pkg, name, abi))
    }

    @Test fun abiOutsideRangeYieldsNull() {
        // An ABI above [PluginAbi.VERSION] is (not yet) supported — bump-robust.
        val tooHigh = PluginAbi.VERSION + 1
        assertNull(parseUiPackSpec("""{"abiVersion":$tooHigh,"shell":{"navStyle":"DRAWER"}}""", pkg, name, abi))
        // ABI 0 is below MIN_SUPPORTED.
        assertNull(parseUiPackSpec("""{"abiVersion":0,"icons":{"Home":"Library"}}""", pkg, name, abi))
    }

    @Test fun missingAbiInheritsManifestValue() {
        val spec = parseUiPackSpec("""{"shell":{"navStyle":"DRAWER"}}""", pkg, name, manifestAbi = 1)!!
        assertEquals(1, spec.abiVersion)
    }

    @Test fun nonStringIconValuesAreSkipped() {
        val spec = parseUiPackSpec(
            """{"icons":{"Home":"Library","Bad":42,"Empty":""}}""",
            pkg,
            name,
            abi,
        )!!
        assertEquals(mapOf("Home" to "Library"), spec.iconRemap)
    }

    @Test fun unparseableCornerRadiusYieldsNoOverride() {
        // "four" is not an Int → no silent 0 corner radius (otherwise square corners without user intent).
        val spec = parseUiPackSpec("""{"theme":{"cornerRadius":"four"}}""", pkg, name, abi)!!
        assertNull(spec.cornerRadiusDp)
        assertFalse(spec.hasAnyOverride)
    }

    @Test fun realCornerRadiusZeroIsAdopted() {
        // A real 0 (tightest corners) is a valid override, not a "missing".
        val spec = parseUiPackSpec("""{"theme":{"cornerRadius":0}}""", pkg, name, abi)!!
        assertEquals(0, spec.cornerRadiusDp)
        assertTrue(spec.hasAnyOverride)
    }
}
