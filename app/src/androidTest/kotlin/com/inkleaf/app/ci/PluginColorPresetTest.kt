package com.inkleaf.app.ci

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.inkleaf.plugin.host.PluginHost
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * E2E of the data-only color preset plugin: PluginHost discovers the installed preset APK and parses
 * its ColorPresetSpec(s) from the asset. Server-less — only PackageManager + asset reading.
 * Prerequisite: the Kindle preset APK is installed (plan 6 task 1). If it is NOT installed
 * (e.g. CI without APK provisioning), the test is skipped instead of failing — precondition, not an error.
 */
@RunWith(AndroidJUnit4::class)
class PluginColorPresetTest {

    private val ctx = ApplicationProvider.getApplicationContext<Context>()
    private val host = PluginHost(ctx)
    private val presetPkg = "com.inkleaf.preset.kindle"

    private fun installed(pkg: String): Boolean =
        runCatching { ctx.packageManager.getPackageInfo(pkg, 0); true }.getOrDefault(false)

    @Test fun preset_plugin_discovered_and_specs_parsed() {
        assumeTrue("Preset APK '$presetPkg' not installed — skipped (plan 6 task 1 / CI APK provisioning)", installed(presetPkg))

        val presetPlugins = host.discoverColorPresetPlugins()
        assertTrue("No color preset plugin discovered (preset APK installed?)", presetPlugins.isNotEmpty())

        val pkg = presetPlugins.first()
        assertTrue("Discovered preset plugin must have ABI 1", pkg.abiVersion == 1)
        assertTrue("Preset plugin must deliver at least one ColorPresetSpec, was: ${pkg.presets.size}", pkg.presets.isNotEmpty())
        val spec = pkg.presets.first()
        assertTrue("ColorPresetSpec name must not be empty", spec.name.isNotBlank())
    }
}
