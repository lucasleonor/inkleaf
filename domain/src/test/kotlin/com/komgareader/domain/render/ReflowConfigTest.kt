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
        // großer Screen: 4% von 2200 = 88 -> 80; 5% von 1600 = 80 -> 80 (nur in der
        // Engine-limitValueList gelistete px — 75/125 wären es nicht, siehe ALLOWED_PX)
        val big = MarginPercents.NORMAL.toPx(viewportWidth = 1600, viewportHeight = 2200)
        assertEquals(Margins(80, 80, 80, 80), big)
    }

    @Test fun `alle engine-gelisteten px snappen auf sich selbst`() {
        // Volle Engine-Liste (byte-verifiziert, siehe ALLOWED_PX-KDoc): Jeder gelistete Wert
        // muss exakt snappen — mit der früheren Teilmenge kippte z.B. 10 px auf 8
        // (|8-10| == |12-10|, minBy bricht zum ersten Minimum ab) und 14 px auf 12.
        for (px in MarginPercents.ALLOWED_PX) {
            assertEquals(Margins(px, px, px, px), MarginPercents(px, px, px, px).toPx(viewportWidth = 100, viewportHeight = 100))
        }
    }
}
