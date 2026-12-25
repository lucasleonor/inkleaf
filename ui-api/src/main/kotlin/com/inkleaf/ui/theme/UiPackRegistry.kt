package com.inkleaf.ui.theme

import com.inkleaf.domain.model.DisplayBehavior

/**
 * Registry of the available [UiPack]s — the in-tree place where packs are **enumerated, resolved by `id`
 * and (later) registered**. Analogous to `SourceManager` for sources: today only
 * the three built-ins, later the hook for a user-/community-supplied pack.
 *
 * **Deliberately small and in-tree, no frozen ABI / no APK loader** (user constraint
 * "do not freeze the ABI now"). The external loading path (separate APK via `PackageManager`,
 * ABI version gate) is phase 4 and hooks in exactly here — once the three built-ins have proven the
 * [UiPack] contract. Until then: do not bake assumptions into the interface that an external
 * pack could not fulfill later.
 *
 * Selection strategy today: **automatic by device class** ([forBehavior] → [packFor]). A later
 * "choose UI pack" (manual override in the settings) reads [byId] instead;
 * the contract is already there for that.
 */
object UiPackRegistry {

    private val builtIns: List<UiPack> = listOf(MonoEinkPack, KaleidoPack, AuroraPack, LcdPack)

    /** All currently available packs (today the three built-ins). */
    fun all(): List<UiPack> = builtIns

    /** Pack by stable [UiPack.id], or `null` when unknown (e.g. uninstalled pack). */
    fun byId(id: String): UiPack? = builtIns.firstOrNull { it.id == id }

    /**
     * The active pack for the device class. Default resolution of the built-ins via [packFor]; safely falls
     * to mono for unknown classes. A manual override / external pack hooks in here later.
     */
    fun forBehavior(behavior: DisplayBehavior): UiPack = packFor(behavior)
}
