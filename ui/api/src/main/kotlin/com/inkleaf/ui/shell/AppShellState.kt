package com.inkleaf.ui.shell

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector
import com.inkleaf.ui.slots.HomeHeaderState

/** Stable, device-independent identity of a home destination. The order in [AppShellState.destinations]
 *  determines the display order; a pack arranges them but never changes the set. */
enum class ShellDestinationId { LIBRARY_HOME, LIBRARY, COLLECTIONS, PLUGINS, SETTINGS }

/**
 * A home destination as a **named, individually renderable piece**. `icon`/`label`/`id` are pure
 * nav data (the pack builds its nav control from them — the widget choice IS the variability). `header`
 * (already-built surface) and `content` (host-built screen with full logic) are only
 * placed by the pack, never rebuilt. Cf. `HomeHeaderState` — the same shape one level up.
 */
data class ShellDestination(
    val id: ShellDestinationId,
    val icon: ImageVector,
    val label: String,
    /** null = this destination brings its own bar / wants no shell header (e.g. collection detail). */
    val header: HomeHeaderState?,
    /** true = small "dirty" dot on the nav icon (e.g. update available on the settings tab). The pack
     *  renders the dot; its meaning is host-determined (pure nav data). */
    val badge: Boolean = false,
    val content: @Composable () -> Unit,
)

/**
 * The capability surface of the home skeleton. The host (core) builds it; a [ShellPack] arranges it.
 * **A set of named pieces, not an opaque blob** — that carries the 1→3 path (declarative descriptor later).
 * E-Ink invariants (motion/accent) are NOT part of the surface — host-enforced.
 */
data class AppShellState(
    val destinations: List<ShellDestination>,
    val selectedId: ShellDestinationId,
    val onSelect: (ShellDestinationId) -> Unit,
    /** Optional, host-built overlay centered BELOW the toolbar (above the content) — e.g. the
     *  4-second update message on app start. null = no overlay. The host owns motion/visibility
     *  (E-Ink invariant host-enforced); the pack only places it. */
    val banner: (@Composable () -> Unit)? = null,
) {
    val selected: ShellDestination
        get() = destinations.firstOrNull { it.id == selectedId }
            ?: error("ShellDestination $selectedId not in destinations (${destinations.map { it.id }})")
}
