package com.inkleaf.app.ci

/**
 * Expected fixture contents for asserting in seam tests. Mirrors
 * `tools/ci-fixtures/manifest.json` (SSOT) — when fixtures change, update both.
 * (The tests run on-device and cannot read the host-side manifest.json,
 * hence constants here.)
 */
object CiFixtures {
    const val MANGA_SERIES = "Sample-Manga"        // komga-a, 2 volumes
    const val WEBTOON_SERIES = "Sample-Webtoon"    // komga-b, 1 volume
    val NOVELS_A = listOf("Alpha-Novel", "Beta-Novel")  // komga-a
    val NOVELS_B = listOf("Gamma-Novel")                // komga-b

    /** Expected total series count per instance (manga 1 + novels-A 2; webtoon 1 + novels-B 1). */
    const val SERIES_TOTAL_A = 3
    const val SERIES_TOTAL_B = 2
    const val SERIES_TOTAL_C = 3   // mirror of A
}
