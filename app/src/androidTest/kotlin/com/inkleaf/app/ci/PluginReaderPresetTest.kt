package com.inkleaf.app.ci

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.inkleaf.data.plugin.parseReaderPresetSpecs
import com.inkleaf.plugin.PluginCategory
import com.inkleaf.plugin.host.PluginHost
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * E2E of the data-only reader preset plugin: PluginHost discovers the installed preset APK and parses
 * its ReaderPreset list from the asset. Server-less — only PackageManager + asset reading.
 * Prerequisite: the E-Ink reader preset APK is installed. If it is NOT installed (e.g. CI without
 * APK provisioning), the test is skipped instead of failing — precondition, not an error.
 */
@RunWith(AndroidJUnit4::class)
class PluginReaderPresetTest {

    private val ctx = ApplicationProvider.getApplicationContext<Context>()
    private val host = PluginHost(ctx)
    private val pkg = "com.inkleaf.preset.reader.eink"

    private fun installed(p: String): Boolean =
        runCatching { ctx.packageManager.getPackageInfo(p, 0); true }.getOrDefault(false)

    @Test fun reader_preset_plugin_discovered_and_parsed() {
        assumeTrue("Reader preset APK '$pkg' not installed — skipped", installed(pkg))

        val data = host.discoverDataPlugins(PluginCategory.READER_PRESET)
        assertTrue("No READER_PRESET plugin discovered", data.isNotEmpty())

        val presets = parseReaderPresetSpecs(data.first().assetJson, data.first().abiVersion)
        assertTrue("Preset list must not be null", presets != null)
        assertTrue("Preset list must contain at least one entry, was: ${presets?.size}", presets!!.isNotEmpty())
        assertTrue("First preset must have a non-empty name", presets.first().name.isNotBlank())
    }
}
