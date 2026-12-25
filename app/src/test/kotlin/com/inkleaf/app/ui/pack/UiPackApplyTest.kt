package com.inkleaf.app.ui.pack

import androidx.compose.ui.unit.dp
import com.inkleaf.domain.model.UiPackSpec
import com.inkleaf.ui.icons.DefaultIconPack
import com.inkleaf.ui.icons.IconKey
import com.inkleaf.ui.shell.ShellNavStyle
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class UiPackApplyTest {
    private fun spec(
        navStyle: String? = null,
        iconRemap: Map<String, String> = emptyMap(),
        accentHex: String? = null,
        cornerRadiusDp: Int? = null,
    ) = UiPackSpec("pkg", "Pack", abiVersion = 2, navStyle, iconRemap, accentHex, cornerRadiusDp)

    @Test fun toIconPackMapsValidNames() {
        val pack = spec(iconRemap = mapOf("Home" to "Library")).toIconPack()!!
        // Home semantics should now carry the Library glyph.
        assertEquals(DefaultIconPack.resolve(IconKey.Library), pack.resolve(IconKey.Home))
        // Non-remapped keys → null (host falls back to DefaultIconPack).
        assertNull(pack.resolve(IconKey.Settings))
    }

    @Test fun toIconPackSkipsInvalidNames() {
        val pack = spec(iconRemap = mapOf("Home" to "Library", "Nonsense" to "Home", "Settings" to "Nonsense"))
            .toIconPack()!!
        assertEquals(DefaultIconPack.resolve(IconKey.Library), pack.resolve(IconKey.Home))
        assertNull(pack.resolve(IconKey.Settings)) // invalid value discarded
    }

    @Test fun toIconPackEmptyYieldsNull() {
        assertNull(spec(iconRemap = emptyMap()).toIconPack())
        assertNull(spec(iconRemap = mapOf("Nonsense" to "Gibberish")).toIconPack())
    }

    @Test fun shellOverrideMapsNavStyle() {
        assertEquals(ShellNavStyle.DRAWER, spec(navStyle = "DRAWER").shellOverride()!!.navStyle)
        assertEquals(ShellNavStyle.BOTTOM_BAR, spec(navStyle = "BOTTOM_BAR").shellOverride()!!.navStyle)
    }

    @Test fun shellOverrideInvalidYieldsNull() {
        assertNull(spec(navStyle = "SIDE_RAIL").shellOverride())
        assertNull(spec(navStyle = null).shellOverride())
    }

    @Test fun tokenOverrideParsesHexAndRadius() {
        val to = spec(accentHex = "#3A5BC7", cornerRadiusDp = 4).tokenOverride()!!
        assertEquals(4.dp, to.cornerRadius)
        assertEquals(parseHexColor("#3A5BC7"), to.accent)
    }

    @Test fun tokenOverrideInvalidHexYieldsOnlyRadius() {
        val to = spec(accentHex = "nope", cornerRadiusDp = 8).tokenOverride()!!
        assertNull(to.accent)
        assertEquals(8.dp, to.cornerRadius)
    }

    @Test fun tokenOverrideCompletelyEmptyYieldsNull() {
        assertNull(spec().tokenOverride())
        assertNull(spec(accentHex = "broken").tokenOverride())
    }

    @Test fun tokenOverrideClampsRadius() {
        assertEquals(32.dp, spec(cornerRadiusDp = 999).tokenOverride()!!.cornerRadius)
        assertEquals(0.dp, spec(cornerRadiusDp = -5).tokenOverride()!!.cornerRadius)
    }

    @Test fun parseHexColorAcceptsBothForms() {
        assertEquals(parseHexColor("#FFFFFF"), parseHexColor("FFFFFF"))
        assertNull(parseHexColor("#FFF"))
        assertNull(parseHexColor("ZZZZZZ"))
    }
}
