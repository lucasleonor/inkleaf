package com.inkleaf.ui.shell

/**
 * Finite nav-arrangement vocabulary of the home skeleton. The only real variability among the
 * current built-ins. Additively extensible (SIDE_RAIL etc.) without breaking existing descriptors.
 */
enum class ShellNavStyle { BOTTOM_BAR, DRAWER, FLOATING_NAV }

/**
 * Data descriptor of a home skeleton: **what goes where**, not **how** (the `how` is rendered by the host's own
 * `DeclarativeShell` from the host-built [AppShellState] pieces). No Compose, no opaque blob →
 * carries the 1→3 path: an external APK pack later supplies exactly this data (L2), the host renders.
 */
data class ShellDescriptor(val navStyle: ShellNavStyle)

/** Pure form-factor → descriptor resolution: EXPANDED = bottom bar (tablet/E-Ink), COMPACT = drawer (phone).
 *  Compose-free, unit-testable — the built-in selection as data. */
fun descriptorFor(formFactor: ShellFormFactor): ShellDescriptor = when (formFactor) {
    ShellFormFactor.EXPANDED -> ShellDescriptor(ShellNavStyle.BOTTOM_BAR)
    ShellFormFactor.COMPACT -> ShellDescriptor(ShellNavStyle.DRAWER)
}
