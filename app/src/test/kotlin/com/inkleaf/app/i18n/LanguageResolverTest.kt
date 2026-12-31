package com.inkleaf.app.i18n

import com.inkleaf.data.plugin.LanguageSpec
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame

class LanguageResolverTest {
    @Test fun builtinDe() { assertSame(StringsDe, resolveStrings("de", emptyList())) }
    @Test fun builtinEn() { assertSame(StringsEn, resolveStrings("en", emptyList())) }

    @Test fun pluginLanguageBuildsMapBacked() {
        val es = LanguageSpec("es", "Español", 2, mapOf("libraryTitle" to "Biblioteca"))
        val s = resolveStrings("es", listOf(es))
        assertEquals("Biblioteca", s.libraryTitle)
        assertEquals(StringsEn.appName, s.appName)   // Fallback EN
    }

    @Test fun unknownCodeFallsBackToEnglish() {
        assertSame(StringsEn, resolveStrings("zz", emptyList()))
    }

    @Test fun autoFollowsSystemLocaleDe() {
        assertSame(StringsDe, resolveStrings("auto", emptyList(), Locale.GERMAN))
    }

    @Test fun autoFollowsSystemLocaleEn() {
        assertSame(StringsEn, resolveStrings("auto", emptyList(), Locale.ENGLISH))
    }

    @Test fun autoUsesInstalledPluginForSystemLanguage() {
        val es = LanguageSpec("es", "Español", 2, mapOf("libraryTitle" to "Biblioteca"))
        assertEquals("Biblioteca", resolveStrings("auto", listOf(es), Locale.forLanguageTag("es")).libraryTitle)
    }

    @Test fun autoFallsBackToEnglishForUnsupportedSystemLocale() {
        assertSame(StringsEn, resolveStrings("auto", emptyList(), Locale.CHINESE))
    }
}
