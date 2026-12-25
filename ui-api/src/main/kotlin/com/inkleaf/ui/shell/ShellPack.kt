package com.inkleaf.ui.shell

import androidx.compose.runtime.Composable
import com.inkleaf.domain.model.ShellLayoutMode

/** Contract: a pack arranges the [AppShellState] pieces into a whole home skeleton. Built-ins are
 *  Compose (approach 1); external declarative packs (approach 3) are later interpreted by a `DeclarativeShell`
 *  over the same surface. */
interface ShellPack {
    @Composable fun Render(state: AppShellState)
}

/** Form-factor axis (screen width), orthogonal to the device class (theme). */
enum class ShellFormFactor { COMPACT, EXPANDED }

/** Pure resolution: <600dp = compact (phone), otherwise expanded (tablet/E-Ink). Unit-testable, Compose-free. */
fun formFactorFor(widthDp: Int): ShellFormFactor =
    if (widthDp < 600) ShellFormFactor.COMPACT else ShellFormFactor.EXPANDED

/**
 * Pure resolution of the effective form factor taking the user override into account
 * ([ShellLayoutMode]): AUTO derives from the width, COMPACT/EXPANDED enforce. Compose-free,
 * unit-testable — keeps the host selection thin.
 */
fun resolveFormFactor(mode: ShellLayoutMode, widthDp: Int): ShellFormFactor = when (mode) {
    ShellLayoutMode.AUTO -> formFactorFor(widthDp)
    ShellLayoutMode.COMPACT -> ShellFormFactor.COMPACT
    ShellLayoutMode.EXPANDED -> ShellFormFactor.EXPANDED
}
