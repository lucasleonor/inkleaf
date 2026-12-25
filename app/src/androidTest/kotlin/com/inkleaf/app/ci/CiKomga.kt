package com.inkleaf.app.ci

import com.inkleaf.domain.model.SourceKind
import com.inkleaf.domain.repository.ServerConfig

/**
 * The CI Komga test topology (plan 1 `tools/ci-fixtures`). One [ServerConfig] per instance.
 *
 * Auth: **static HTTP Basic Auth** with the fixture admin creds — `KomgaSource` uses Basic
 * Auth when `apiKey` is empty. That way no test needs the dynamically generated API keys from
 * the host-side `.keys.env`; the topology is purely static and deterministic.
 *
 * URLs point to `10.0.2.2` — that is how the emulator reaches the host containers.
 */
object CiKomga {
    const val ADMIN_USER = "admin@ci.local"
    const val ADMIN_PASS = "ci-testpass-123"

    private fun komga(name: String, port: Int) = ServerConfig(
        name = name,
        baseUrl = "http://10.0.2.2:$port/api/v1/",
        username = ADMIN_USER,
        password = ADMIN_PASS,
        kind = SourceKind.KOMGA,
    )

    /** komga-a: manga + novels-A. */
    val A: ServerConfig = komga("CI-Komga-A", 25701)

    /** komga-b: webtoon + novels-B (disjoint from A). */
    val B: ServerConfig = komga("CI-Komga-B", 25702)

    /** komga-c: mirror of A (for the n-identical-server test). */
    val C: ServerConfig = komga("CI-Komga-C", 25703)

    /** OPDS view of komga-a (for mixed source kinds). Basic Auth, OPDS catalog root. */
    val A_OPDS: ServerConfig = ServerConfig(
        name = "CI-Komga-A-OPDS",
        baseUrl = "http://10.0.2.2:25701/opds/v1.2/catalog",
        username = ADMIN_USER,
        password = ADMIN_PASS,
        kind = SourceKind.OPDS,
    )
}
