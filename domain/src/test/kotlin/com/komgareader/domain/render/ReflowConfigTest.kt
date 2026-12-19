package com.komgareader.domain.render

import kotlin.test.Test
import kotlin.test.assertEquals

class ReflowConfigTest {
    @Test fun `default config hat lesbare startwerte`() {
        val c = ReflowConfig.DEFAULT
        assertEquals(1.0f, c.lineHeight)
        assertEquals(TextAlign.JUSTIFY, c.textAlign)
        assertEquals(Hyphenation.Off, c.hyphenation)
        assertEquals(MarginPercents.NORMAL, c.marginPercent)
    }

    @Test fun `marginPercents skalieren mit dem viewport und snappen auf erlaubte px`() {
        // 4% von 800 = 32 -> 30 (erlaubt); 5% von 600 = 30 -> 30
        val px = MarginPercents.NORMAL.toPx(viewportWidth = 600, viewportHeight = 800)
        assertEquals(Margins(30, 30, 30, 30), px)
        // großer Screen: 4% von 2200 = 88 -> 100; 5% von 1600 = 80 -> 75
        val big = MarginPercents.NORMAL.toPx(viewportWidth = 1600, viewportHeight = 2200)
        assertEquals(Margins(100, 100, 75, 75), big)
    }
}
