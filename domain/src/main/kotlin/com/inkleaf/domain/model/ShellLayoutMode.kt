package com.inkleaf.domain.model

/**
 * User preference for the shell form factor (the home layout skeleton), orthogonal to the
 * device/display mode ([DisplayMode], which selects the theme).
 *
 * - [AUTO]: derive from the screen width (current behavior — <600dp = compact).
 * - [COMPACT]: enforce the compact phone skeleton (drawer navigation), even on a wide screen
 *   (e.g. large E-Ink that the user wants slim).
 * - [EXPANDED]: enforce the wide tablet skeleton (bottom bar), even on a narrow screen.
 */
enum class ShellLayoutMode { AUTO, COMPACT, EXPANDED }
