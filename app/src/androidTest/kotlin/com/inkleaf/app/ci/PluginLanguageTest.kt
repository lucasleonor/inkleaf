package com.inkleaf.app.ci

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.inkleaf.data.plugin.parseLanguageSpec
import com.inkleaf.plugin.PluginCategory
import com.inkleaf.plugin.host.PluginHost
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * E2E of the data-only language plugin: PluginHost discovers the installed language APK and parses
 * its LanguageSpec from the asset. Server-less — only PackageManager + asset reading.
 * Prerequisite: the ES language APK is installed. If it is NOT installed (e.g. CI without
 * APK provisioning), the test is skipped instead of failing — precondition, not an error.
 */
@RunWith(AndroidJUnit4::class)
class PluginLanguageTest {

    private val ctx = ApplicationProvider.getApplicationContext<Context>()
    private val host = PluginHost(ctx)
    private val pkg = "com.inkleaf.lang.es"

    private fun installed(p: String): Boolean =
        runCatching { ctx.packageManager.getPackageInfo(p, 0); true }.getOrDefault(false)

    @Test fun language_plugin_discovered_and_parsed() {
        assumeTrue("Language APK '$pkg' not installed — skipped", installed(pkg))

        val data = host.discoverDataPlugins(PluginCategory.LANGUAGE)
        assertTrue("No LANGUAGE plugin discovered", data.isNotEmpty())

        val spec = parseLanguageSpec(data.first().assetJson, data.first().abiVersion)
        assertTrue(
            "Spec must carry code+strings",
            spec != null && spec.code.isNotBlank() && spec.strings.isNotEmpty(),
        )
    }
}
