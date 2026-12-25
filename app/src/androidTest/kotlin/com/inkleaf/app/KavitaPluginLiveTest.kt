package com.inkleaf.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.inkleaf.domain.source.BrowsableSource
import com.inkleaf.domain.source.SourceFilter
import com.inkleaf.plugin.host.PluginHost
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/**
 * E2E proof of the phase-4 plugin loader against the real Docker Kavita ([[local-test-kavita]],
 * from the emulator via 10.0.2.2:5001). Proves the **whole chain** on the device:
 * discovery (PackageManager) → ABI gate → TOFU signature → load (createPackageContext) →
 * reading via the seam ([BrowsableSource.browse]/[books]/[pages]/[openPage]).
 *
 * Prerequisites: the Kavita plugin APK (`com.inkleaf.plugin.kavita`) is installed
 * and the Docker Kavita is running with the seed (series "Solo Leveling"/"Chainsaw Man").
 *
 * Fails if: the plugin is not discovered, the signature is not loaded pinned,
 * browse returns no seed series, or openPage returns no real image bytes.
 */
@RunWith(AndroidJUnit4::class)
class KavitaPluginLiveTest {

    private val ctx = ApplicationProvider.getApplicationContext<Context>()
    private val host = PluginHost(ctx)
    private val pkg = "com.inkleaf.plugin.kavita"
    private val config = mapOf(
        "url" to "http://10.0.2.2:5001",
        "apiKey" to "Y7UtfX3nmU8MBg40cqID62BYeuewLnpJ",
    )

    @Test fun kavita_plugin_discovered_loaded_and_delivers_content() = runTest {
        val kavita = host.discoverPlugins().firstOrNull { it.packageName == pkg }
        assertNotNull("Kavita plugin not discovered (installed?)", kavita)
        kavita!!
        assertEquals(1, kavita.abiVersion)
        assertEquals("Kavita", kavita.metadata.displayName)
        assertTrue("Signature digest missing", kavita.signatureSha256.isNotBlank())
        assertTrue("url field missing in ConfigSchema", kavita.configSchema.fields.any { it.key == "url" })
        assertTrue("apiKey field missing in ConfigSchema", kavita.configSchema.fields.any { it.key == "apiKey" })

        val source = host.sourceFor(kavita.packageName, kavita.entryClass, kavita.signatureSha256, config)
        assertNotNull("sourceFor returned null (signature pin/load failed?)", source)
        source as BrowsableSource

        val firstPage = source.browse(1, SourceFilter())
        val titles = firstPage.items.map { it.title }
        assertTrue(
            "Seed series missing in browse(): $titles",
            titles.any { it.contains("Solo Leveling") || it.contains("Chainsaw Man") },
        )

        val series = firstPage.items.first {
            it.title.contains("Solo Leveling") || it.title.contains("Chainsaw Man")
        }
        val books = source.books(series.remoteId)
        assertTrue("Series without chapters/books", books.isNotEmpty())
        val pages = source.pages(books.first().remoteId)
        assertTrue("Book without pages", pages.isNotEmpty())
        val bytes = source.openPage(pages.first())
        // >1 KiB = real image (consistent with MixedSourcesLiveTest), not just an error page.
        assertTrue("Page bytes too small for a real image: ${bytes.size}", bytes.size > 1024)
    }

    @Test fun wrong_signature_pin_blocks_loading() = runTest {
        val kavita = host.discoverPlugins().firstOrNull { it.packageName == pkg }
        assertNotNull("Kavita plugin not discovered (installed?)", kavita)
        kavita!!
        val wrongPin = "deadbeef".repeat(8) // 64 hex, guaranteed != real cert
        val source = host.sourceFor(kavita.packageName, kavita.entryClass, wrongPin, config)
        assertNull("Wrong signature pin must NOT load (TOFU gate)", source)
    }
}
