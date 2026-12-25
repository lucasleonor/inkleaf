package com.inkleaf.app.ui.collections

/**
 * May at each Tab-Open full synced are? Only on motion-/battery-uncritical Devices
 * (LCD/Smartphone). On E-Ink runs the Full-Sync only on server connect/app start and manual.
 * Aware no binary `isEink`-Cementing: leads out the Display-Mode, future out
 * DisplayBehavior.allowsMotion.
 */
fun aggressiveSyncAllowed(displayMode: String): Boolean = displayMode != "EINK"
