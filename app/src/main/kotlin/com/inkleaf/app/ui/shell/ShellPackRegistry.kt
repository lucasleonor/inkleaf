package com.inkleaf.app.ui.shell

import com.inkleaf.ui.shell.ShellDescriptor
import com.inkleaf.ui.shell.ShellFormFactor
import com.inkleaf.ui.shell.ShellPack
import com.inkleaf.ui.shell.descriptorFor

/**
 * Registry der Shell-Packs — analog [com.inkleaf.app.ui.theme.UiPackRegistry], eine Schicht höher.
 * Liefert die EINE host-eigene [DeclarativeShell], geschaltet über den Form-Faktor-Deskriptor
 * ([descriptorFor]). Hier hängt sich später ein externer APK-Pack-Lader (Ansatz 3, Phase 4 / L2) ein,
 * der nur den [com.inkleaf.ui.shell.ShellDescriptor] extern liefert — der Renderer bleibt derselbe.
 * Die [DeclarativeShell] koppelt an app-Komponenten/i18n und bleibt deshalb in `:app` — der
 * [ShellPack]-Vertrag selbst liegt im Modul `:ui-api` (A1).
 */
object ShellPackRegistry {
    /**
     * Wählt das Shell-Pack. [override] (ein externer UI-Pack, L2) **schlägt** den Form-Faktor-Default:
     * ist ein navStyle-Override gesetzt, gewinnt dessen [ShellDescriptor], sonst der breitenbasierte
     * [descriptorFor]. So erzwingt ein installierter UI-Pack z. B. den Drawer auch auf Boox-Breite.
     */
    fun forFormFactor(formFactor: ShellFormFactor, override: ShellDescriptor? = null): ShellPack =
        DeclarativeShell(override ?: descriptorFor(formFactor))
}
