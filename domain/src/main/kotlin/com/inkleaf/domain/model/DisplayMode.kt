package com.inkleaf.domain.model

/**
 * App-wide display/device mode. Determines whether to optimize for E-Ink
 * (no free scroll, frame jumps, no animations, color filters later, etc.)
 * or whether the smartphone variant with smooth scroll/animations runs.
 */
enum class DisplayMode { EINK, SMARTPHONE }
