package com.akhil.instalight.core.model

enum class SessionSource {
    SHARED_LINK,
    DIRECT_MESSAGE
}

/**
 * Represents a temporary local allowance for watching ONE specific shared Instagram Reel
 * or YouTube Short without allowing endless feed scrolling or auto-advance.
 */
data class AllowedMediaSession(
    val token: String,
    val platform: TargetPlatform,
    val mediaId: String,
    val source: SessionSource,
    val createdAtWallMs: Long,
    val expiresAtWallMs: Long,
    val initialSignature: String? = null,
    val initialScrollIndex: Int? = null
) {
    fun isExpired(nowWallMs: Long): Boolean = nowWallMs >= expiresAtWallMs
}
