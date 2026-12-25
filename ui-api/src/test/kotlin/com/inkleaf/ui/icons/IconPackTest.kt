package com.inkleaf.ui.icons

import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Test

/**
 * The icon pack seam is the counterpart to the theme pack and UI slot seams, but **process-global**
 * instead of `CompositionLocal` (spec §2): `AppIcons.*` is also read outside Composition
 * (data class fields, default arguments), where a `CompositionLocal` would not be readable. Tested
 * is the resolution logic [ActiveIconPack.resolve]: completeness of the default pack,
 * fallback of a partial pack to the default, and overriding a glyph.
 *
 * Via **referential identity** (`assertSame`): the `LucideIcons.*` glyphs are `by lazy` `val`s,
 * so repeated access returns the same instance — the resolver passes the reference
 * through unchanged.
 */
class IconPackTest {

    @AfterEach
    fun resetGlobalState() {
        ActiveIconPack.current = DefaultIconPack
    }

    @Test
    fun `default pack covers every IconKey`() {
        for (key in IconKey.values()) {
            assertNotNull(DefaultIconPack.resolve(key), "DefaultIconPack has no glyph for $key")
        }
    }

    @Test
    fun `missing override falls back to the default pack`() {
        val alt = IconPack { null }

        ActiveIconPack.current = alt

        assertSame(DefaultIconPack.resolve(IconKey.Home), ActiveIconPack.resolve(IconKey.Home))
    }

    @Test
    fun `supplied pack overrides the default`() {
        val alt = IconPack { key -> if (key == IconKey.Home) LucideIcons.Library else null }

        ActiveIconPack.current = alt

        assertSame(LucideIcons.Library, ActiveIconPack.resolve(IconKey.Home))
        assertSame(LucideIcons.Library, AppIcons.Home)
    }
}
