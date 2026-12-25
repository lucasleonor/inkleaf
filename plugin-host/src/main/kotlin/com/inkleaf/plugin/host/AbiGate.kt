package com.inkleaf.plugin.host

import com.inkleaf.plugin.PluginAbi

/** Pure 2-int ABI gate (plugin plan decision 2). */
object AbiGate {
    fun isCompatible(abiVersion: Int): Boolean =
        abiVersion in PluginAbi.MIN_SUPPORTED..PluginAbi.VERSION
}
