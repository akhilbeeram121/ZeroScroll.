package com.akhil.instalight.core.model

data class BlockerConfig(
    val isRestrictedLocked: Boolean = false,
    val lockStartWallMs: Long = 0L,
    val lockDurationMs: Long = 0L,
    val lockEndWallMs: Long = 0L,
    val lockStartElapsedMs: Long = 0L,
    val lastKnownElapsedMs: Long = 0L,
    val blockYoutubeShorts: Boolean = true,
    val blockInstagramReels: Boolean = true,
    val allowSharedLinks: Boolean = true,
    val settingsGuardReminder: Boolean = true,
    val logSharedHistory: Boolean = true,
    val onboardingCompleted: Boolean = false
) {
    val mode: ProtectionMode
        get() = if (isRestrictedLocked) ProtectionMode.RESTRICTED_LOCKED else ProtectionMode.UNLOCKED

    /**
     * Computes remaining lock duration in milliseconds.
     * Uses monotonic elapsedRealtime while in the same boot session so changing the device
     * clock cannot bypass an active timer, and falls back to wall clock across reboots.
     */
    fun remainingMs(nowWallMs: Long, nowElapsedMs: Long): Long {
        if (!isRestrictedLocked || lockDurationMs <= 0L) return 0L

        val sameBoot = lockStartElapsedMs > 0L && nowElapsedMs >= lastKnownElapsedMs && nowElapsedMs >= lockStartElapsedMs
        val rawRemaining = if (sameBoot) {
            (lockStartElapsedMs + lockDurationMs) - nowElapsedMs
        } else {
            lockEndWallMs - nowWallMs
        }
        return rawRemaining.coerceIn(0L, lockDurationMs)
    }

    fun isActivelyLocked(nowWallMs: Long, nowElapsedMs: Long): Boolean =
        isRestrictedLocked && remainingMs(nowWallMs, nowElapsedMs) > 0L
}
