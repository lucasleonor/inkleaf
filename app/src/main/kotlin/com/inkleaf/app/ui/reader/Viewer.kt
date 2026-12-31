package com.inkleaf.app.ui.reader

import kotlinx.coroutines.flow.StateFlow

/**
 * **Viewer seam (chrome contract).** The shared contract that **every** reader ViewModel
 * (manga/webtoon, comic, novel) implements and that the shared [ReaderScaffold] works
 * against: overlay visibility + toggle. A fifth reader (or later a declarative UI view)
 * implements **this** contract instead of adding another `when` branch + a parallel line
 * next to it (see `shared-structure-before-variants`).
 *
 * Navigation and page settle are deliberately NOT part of this seam: they live on the
 * concrete ViewModel that owns them (the reader host for manga/webtoon, the VM itself for
 * comic/novel) and are called by the screens directly.
 */
interface Viewer {
    /** Visibility of the translucent reader overlay (bars on/off). */
    val chromeVisible: StateFlow<Boolean>

    /** Center tap: toggle the overlay on/off. */
    fun toggleChrome()
}
