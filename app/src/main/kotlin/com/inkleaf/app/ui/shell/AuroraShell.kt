package com.inkleaf.app.ui.shell

import com.inkleaf.domain.model.DisplayMode
import com.inkleaf.ui.shell.ShellDescriptor
import com.inkleaf.ui.shell.ShellNavStyle

/**
 * Aurora is the smartphone look → its nav is the floating pill bottom nav (FLOATING_NAV),
 * independent from Form-Factor. Pure Function (testable). The Host combined: a L2-UI-Pack-Override
 * suggests this Aurora-Default (see HomeShellHost). E-Ink-Mode → no Override (Form-Factor-Default).
 */
fun auroraShellOverride(mode: DisplayMode): ShellDescriptor? =
    if (mode == DisplayMode.SMARTPHONE) ShellDescriptor(ShellNavStyle.FLOATING_NAV) else null
