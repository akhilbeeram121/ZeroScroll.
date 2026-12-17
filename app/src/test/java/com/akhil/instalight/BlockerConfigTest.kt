package com.akhil.instalight

import com.akhil.instalight.core.model.BlockerConfig
import com.akhil.instalight.core.model.ProtectionMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BlockerConfigTest {

    @Test
    fun `uses monotonic elapsed time in same boot so wall clock jump cannot bypass`() {
        val duration = 3_600_000L // 1 hour
        val startWall = 1_700_000_000_000L
        val startElapsed = 100_000L

        val config = BlockerConfig(
            isRestrictedLocked = true,
            lockStartWallMs = startWall,
            lockDurationMs = duration,
            lockEndWallMs = startWall + duration,
            lockStartElapsedMs = startElapsed,
            lastKnownElapsedMs = startElapsed
        )

        assertEquals(ProtectionMode.RESTRICTED_LOCKED, config.mode)

        // User moves phone clock forward by 5 hours while only 60s elapsed monotonically
        val jumpedWall = startWall + 5 * 3_600_000L
        val actualElapsed = startElapsed + 60_000L

        assertTrue(config.isActivelyLocked(jumpedWall, actualElapsed))
        assertEquals(3_540_000L, config.remainingMs(jumpedWall, actualElapsed))
    }

    @Test
    fun `falls back to wall clock across device reboot`() {
        val duration = 3_600_000L
        val startWall = 1_700_000_000_000L
        val startElapsed = 500_000L

        val config = BlockerConfig(
            isRestrictedLocked = true,
            lockStartWallMs = startWall,
            lockDurationMs = duration,
            lockEndWallMs = startWall + duration,
            lockStartElapsedMs = startElapsed,
            lastKnownElapsedMs = 800_000L
        )

        // After reboot, elapsedRealtime resets below lastKnownElapsedMs (e.g., 15_000ms)
        val afterRebootWall = startWall + 1_800_000L // 30m later
        val afterRebootElapsed = 15_000L

        assertTrue(config.isActivelyLocked(afterRebootWall, afterRebootElapsed))
        assertEquals(1_800_000L, config.remainingMs(afterRebootWall, afterRebootElapsed))

        // After full hour elapses
        val expiredWall = startWall + 3_600_000L
        assertFalse(config.isActivelyLocked(expiredWall, afterRebootElapsed))
        assertEquals(0L, config.remainingMs(expiredWall, afterRebootElapsed))
    }
}
