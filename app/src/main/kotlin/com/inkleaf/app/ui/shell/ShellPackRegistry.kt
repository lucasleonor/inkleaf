package com.inkleaf.app.ui.shell

import com.inkleaf.ui.shell.ShellDescriptor
import com.inkleaf.ui.shell.ShellFormFactor
import com.inkleaf.ui.shell.ShellPack
import com.inkleaf.ui.shell.descriptorFor

/**
 * Registry the Shell-Packs  -  analog [com.inkleaf.app.ui.theme.UiPackRegistry], a Layer higher.
 * Provides the A host-own [DeclarativeShell], switched over the Form-Factor-Descriptor
 * ([descriptorFor]). Here depends itself later a external APK-Pack-Lader (Approach 3, Phase 4 / L2) a,
 * the only the [com.inkleaf.ui.shell.ShellDescriptor] extern provides  -  the Renderer remains same.
 * The [DeclarativeShell] couples an app-Components/i18n and remains therefore in `:app`  -  the
 * [ShellPack]-Contract itself lies in Module `:ui-api` (A1).
 */
object ShellPackRegistry {
    /**
     * Selects the Shell-Pack. [override] (a external UI-Pack, L2) **suggests** the Form-Factor-Default:
     * if a navStyle override is set, its [ShellDescriptor] wins, otherwise the width-based
     * [descriptorFor]. So forces a installed UI-Pack e.g. the Drawer also on Boox-Wide.
     */
    fun forFormFactor(formFactor: ShellFormFactor, override: ShellDescriptor? = null): ShellPack =
        DeclarativeShell(override ?: descriptorFor(formFactor))
}
