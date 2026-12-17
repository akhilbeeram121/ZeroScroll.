package com.akhil.instalight.core.model

/**
 * Single operating mode architecture:
 * - [UNLOCKED]: No timer is active (either before starting Restricted Mode or after timer completion).
 * - [RESTRICTED_LOCKED]: Restricted Mode is active and strictly locked until the countdown reaches zero.
 */
enum class ProtectionMode {
    UNLOCKED,
    RESTRICTED_LOCKED
}
