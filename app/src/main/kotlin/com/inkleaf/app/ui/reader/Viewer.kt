package com.inkleaf.app.ui.reader

import kotlinx.coroutines.flow.StateFlow

/**
 * **Viewer seam (reader contract).** The one shared contract that **every** reader ViewModel
 * (paged/webtoon, comic, novel) implements — and that the shared [ReaderScaffold] and the
 * reader host work against. A fifth reader (or later a declarative UI view) implements
 * **this** contract instead of adding another `when` branch + a parallel line next to it
 * (see `shared-structure-before-variants`).
 *
 * Deliberately a **Compose state** seam (visibility as `StateFlow`, settle/tap callbacks),
 * not the OO `bind/onButton/teardown` from the old spec — Compose manages the lifecycle
 * declaratively. Only what the readers **really** share lives here: chrome, navigation and
 * page-settle callbacks.
 */
interface Viewer {
    /** Visibility of the translucent reader overlay (bars on/off). */
    val chromeVisible: StateFlow<Boolean>

    /** Center tap: toggle the overlay on/off. */
    fun toggleChrome()

    /** Left/right tap zone: navigate to a specific page. */
    fun navigateTo(page: Int)

    /** The viewer has finally settled on a page (pager/scroll settle). */
    fun onPageSettled(page: Int)
}

/**
 * **Host bridge**: the host tasks that the type-specific reader ViewModels (paged/webtoon)
 * call — pager navigation and page settle (progress push). [ReaderViewModel] implements
 * this contract; the type-specific VMs delegate to it until navigation has fully moved into
 * the VMs (T8).
 */
interface ReaderHost {
    /** Left/right tap zone: navigate to a specific page. */
    fun navigateTo(page: Int)

    /** The viewer has finally settled on a page (pager/scroll settle). */
    fun onPageSettled(page: Int)
}
