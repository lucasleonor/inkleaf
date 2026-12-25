package com.inkleaf.app.ui.reader

import kotlinx.coroutines.flow.StateFlow

/**
 * **Viewer-Seam (Reader-Contract).** The a common Contract, the **every** Reader-ViewModel
 * (paged/webtoon, comic, novel) fulfills  -  and against the the shared [ReaderScaffold] as the
 * Reader-Host work. A fifth Reader (or later a declarative UI-View) implemented
 * **this** Contract, instead a further `when`-Zweig + a Parallel-Linie to
 * (see `shared-structure-before-variants`).
 *
 * Aware a **Compose-State**-Seam (Visibility as `StateFlow`, Settle-/Tap-Callbacks),
 * not the OO-`bind/onButton/teardown` out the alten Spec  -  Compose managed the Life
 * declarative. Here lies only the, what the Reader **really** share: Chrome, Navigation and
 * Pages-Settle-Callbacks.
 */
interface Viewer {
    /** Visibility the translucent Reader-Overlays (Bars a/out). */
    val chromeVisible: StateFlow<Boolean>

    /** Center-Tap: Overlay a-/hide. */
    fun toggleChrome()

    /** Tap-Zone links/right: targeted a Page control. */
    fun navigateTo(page: Int)

    /** The Viewer has a Page final taken (Pager-/Scroll-Settle). */
    fun onPageSettled(page: Int)
}
