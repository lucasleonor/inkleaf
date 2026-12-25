package com.inkleaf.app.ci

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.inkleaf.domain.source.BrowsableSource
import com.inkleaf.domain.source.SourceFilter
import com.inkleaf.plugin.host.PluginHost
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Source plugin load chain against the reproducible CI Kavita (plan 6 task 4, port 25710). URL/apiKey
 * via instrumentation argument (`kavitaUrl`/`kavitaKey`), passed to the
 * Gradle invocation by the fixture seed (`up.sh` → `.keys.env`). Without an argument (local ad-hoc run)
 * the test is skipped instead of failing —
 * the manual path is [com.inkleaf.app.KavitaPluginLiveTest] against the dev container (port 5001).
 *
 * Proves on the device: discovery (PackageManager) → TOFU signature → load → reading via the seam
 * ([BrowsableSource.browse]) against a freshly seeded Kavita.
 */
@RunWith(AndroidJUnit4::class)
class PluginKavitaCiTest {

    private val ctx = ApplicationProvider.getApplicationContext<Context>()
    private val host = PluginHost(ctx)
    private val pkg = "com.inkleaf.plugin.kavita"

    @Test fun kavita_plugin_against_ci_kavita() = runTest {
        val args = InstrumentationRegistry.getArguments()
        val url = args.getString("kavitaUrl")
        val key = args.getString("kavitaKey")
        assumeTrue(
            "kavitaUrl/kavitaKey not set — skipped (manual path: KavitaPluginLiveTest)",
            url != null && key != null,
        )

        val discovered = host.discoverPlugins().firstOrNull { it.packageName == pkg }
        assertNotNull("Kavita plugin not discovered (installed?)", discovered)
        discovered!!

        val source = host.sourceFor(
            discovered.packageName,
            discovered.entryClass,
            discovered.signatureSha256,
            mapOf("url" to url!!, "apiKey" to key!!),
        )
        assertNotNull("sourceFor returned null (signature pin/load failed?)", source)
        source as BrowsableSource

        val items = source.browse(1, SourceFilter()).items
        assertTrue("CI Kavita must deliver at least one series, was: ${items.map { it.title }}", items.isNotEmpty())
    }
}
