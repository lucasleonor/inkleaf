package com.inkleaf.app.data

import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class SyncGatingTest {
    @Test fun `EINK disallows aggressive sync`() {
        assertFalse(aggressiveSyncAllowed("EINK"))
    }
    @Test fun `SMARTPHONE allows aggressive sync`() {
        assertTrue(aggressiveSyncAllowed("SMARTPHONE"))
    }
}
