package com.akhil.instalight.service

import com.akhil.instalight.core.model.AllowedMediaSession
import com.akhil.instalight.core.model.BlockerConfig
import com.akhil.instalight.core.model.SessionSource
import com.akhil.instalight.core.model.TargetPlatform
import java.util.UUID
import kotlin.math.abs

sealed interface BlockDecision {
    data object Allow : BlockDecision
    data class BlockBack(
        val platform: TargetPlatform,
        val reason: String,
        val shouldRecordBlock: Boolean
    ) : BlockDecision

    data class BlockScrollAndExit(
        val platform: TargetPlatform,
        val reason: String,
        val terminateSession: Boolean = true
    ) : BlockDecision

    data class ShowSettingsReminder(
        val message: String
    ) : BlockDecision
}

data class AccessibilitySignal(
    val detection: DetectionResult,
    val isScrollEvent: Boolean = false,
    val scrolledIsFullscreenPager: Boolean = false,
    val scrollDeltaY: Int = 0,
    val scrollFromIndex: Int = -1,
    val scrollToIndex: Int = -1,
    val scrollItemCount: Int = -1
)

/**
 * Stateful, pure-Kotlin decision engine for enforcing Restricted Mode across
 * YouTube Shorts and Instagram Reels:
 * - Instagram Home Feed: always allowed to scroll freely.
 * - Instagram Reels Tab & Explore -> Reel: blocked immediately.
 * - Any opened Instagram Reel (from DM, URL, notification, or feed/profile tap):
 *   when [BlockerConfig.allowSharedLinks] is enabled, playing that single Reel is allowed,
 *   and ANY swipe up/down or auto-advance immediately triggers [BlockDecision.BlockScrollAndExit]
 *   (hits Back).
 * - YouTube Shorts Tab & Shorts feed: blocked immediately (except shared Shorts URL, which
 *   allows that single Short and triggers Back on any swipe up/down or auto-advance).
 */
class BlockingEngine {

    companion object {
        private const val EXPLORE_TRANSITION_WINDOW_MS = 3_000L
        private const val LAUNCH_GRACE_WINDOW_MS = 12_000L
        private const val EXIT_PLAYER_CLEAR_DELAY_MS = 1_500L
        private const val BLOCK_BACK_COOLDOWN_MS = 650L
        private const val POST_SCROLL_EXIT_COOLDOWN_MS = 1_200L
        private const val INITIAL_PLAYER_SCROLL_SETTLE_MS = 150L
        private const val SETTINGS_REMINDER_COOLDOWN_MS = 4_000L
    }

    private var lastExploreSeenElapsedMs: Long = 0L
    private var lastBlockElapsedMs: Long = 0L
    private var scrollExitCooldownUntilElapsedMs: Long = 0L
    private var blockReelsUntilLeftViewer: Boolean = false
    private var lastSettingsReminderElapsedMs: Long = 0L

    private var activeSession: AllowedMediaSession? = null
    private var hasEnteredAllowedPlayer: Boolean = false
    private var enteredPlayerAtElapsedMs: Long = 0L
    private var leftPlayerSinceElapsedMs: Long = 0L
    private var lockedMediaSignature: String? = null
    private var initialScrollIndex: Int? = null

    fun setAllowedSession(session: AllowedMediaSession?) {
        activeSession = session
        hasEnteredAllowedPlayer = false
        enteredPlayerAtElapsedMs = 0L
        leftPlayerSinceElapsedMs = 0L
        lockedMediaSignature = session?.initialSignature
        initialScrollIndex = session?.initialScrollIndex
    }

    fun getActiveSession(): AllowedMediaSession? = activeSession

    fun evaluate(
        config: BlockerConfig,
        signal: AccessibilitySignal,
        nowWallMs: Long,
        nowElapsedMs: Long,
        onSessionChanged: (AllowedMediaSession?) -> Unit = {}
    ): BlockDecision {
        // 1. Only enforce when Restricted Mode timer is actively locked.
        if (!config.isActivelyLocked(nowWallMs, nowElapsedMs)) {
            if (activeSession != null) {
                setAllowedSession(null)
                onSessionChanged(null)
            }
            return BlockDecision.Allow
        }

        activeSession?.let { current ->
            if (current.isExpired(nowWallMs)) {
                setAllowedSession(null)
                onSessionChanged(null)
            }
        }

        val ctx = signal.detection.context

        // Track Explore grid presence so Explore -> Reel stays blocked immediately
        if (ctx == ScreenContext.INSTAGRAM_EXPLORE_GRID) {
            lastExploreSeenElapsedMs = nowElapsedMs
        }

        // Gentle reminder if user opens Android Settings on SocialLite / Accessibility / Uninstall
        if (ctx == ScreenContext.ANDROID_SETTINGS_SENSITIVE) {
            if (config.settingsGuardReminder &&
                (nowElapsedMs - lastSettingsReminderElapsedMs) >= SETTINGS_REMINDER_COOLDOWN_MS
            ) {
                lastSettingsReminderElapsedMs = nowElapsedMs
                return BlockDecision.ShowSettingsReminder(
                    "Restricted Mode is locked until timer completion."
                )
            }
            return BlockDecision.Allow
        }

        // Instagram Home Feed is ALWAYS allowed to scroll freely (including inline Reels in Home feed)
        if (ctx == ScreenContext.INSTAGRAM_HOME_FEED) {
            blockReelsUntilLeftViewer = false
            handleNonPlayerContext(ctx, nowWallMs, nowElapsedMs, onSessionChanged)
            return BlockDecision.Allow
        }

        // Handle YouTube Shorts
        if (ctx == ScreenContext.YOUTUBE_SHORTS_TAB || ctx == ScreenContext.YOUTUBE_SHORTS_PLAYER) {
            if (!config.blockYoutubeShorts) return BlockDecision.Allow

            if (ctx == ScreenContext.YOUTUBE_SHORTS_TAB) {
                return triggerBlockBack(
                    platform = TargetPlatform.YOUTUBE,
                    reason = "YouTube Shorts blocked during Restricted Mode.",
                    nowElapsedMs = nowElapsedMs
                )
            }

            return evaluatePlayerContext(
                platform = TargetPlatform.YOUTUBE,
                config = config,
                signal = signal,
                allowImplicitSingleOpen = false,
                nowWallMs = nowWallMs,
                nowElapsedMs = nowElapsedMs,
                scrollBlockedToast = "Scroll blocked — exiting Short.",
                feedBlockedToast = "YouTube Shorts blocked during Restricted Mode.",
                onSessionChanged = onSessionChanged
            )
        }

        // Handle Instagram Reels
        if (ctx == ScreenContext.INSTAGRAM_REELS_TAB || ctx == ScreenContext.INSTAGRAM_REELS_VIEWER) {
            if (!config.blockInstagramReels) return BlockDecision.Allow

            if (ctx == ScreenContext.INSTAGRAM_REELS_TAB) {
                return triggerBlockBack(
                    platform = TargetPlatform.INSTAGRAM,
                    reason = "Instagram Reels tab blocked during Restricted Mode.",
                    nowElapsedMs = nowElapsedMs
                )
            }

            // During brief cooldown right after a scroll-triggered Back press, avoid double-back
            if (nowElapsedMs < scrollExitCooldownUntilElapsedMs) {
                return BlockDecision.Allow
            }

            // If a scroll-exit already happened and user is still in Reels viewer, force exit until left
            if (blockReelsUntilLeftViewer) {
                return triggerBlockBack(
                    platform = TargetPlatform.INSTAGRAM,
                    reason = "Scroll blocked — exiting Reels.",
                    nowElapsedMs = nowElapsedMs
                )
            }

            // Block Explore -> Reel immediately; for any other opened Reel (DM, URL, notification,
            // Home feed tap, Profile tap), allow watching that ONE Reel and hit Back on any swipe up/down!
            val cameFromExplore = (nowElapsedMs - lastExploreSeenElapsedMs) <= EXPLORE_TRANSITION_WINDOW_MS
            return evaluatePlayerContext(
                platform = TargetPlatform.INSTAGRAM,
                config = config,
                signal = signal,
                allowImplicitSingleOpen = !cameFromExplore,
                nowWallMs = nowWallMs,
                nowElapsedMs = nowElapsedMs,
                scrollBlockedToast = "Scroll blocked — swipe not allowed on opened Reels.",
                feedBlockedToast = "Instagram Reels blocked during Restricted Mode.",
                onSessionChanged = onSessionChanged
            )
        }

        // Left the player: clear session & viewer-exit lock cleanly
        blockReelsUntilLeftViewer = false
        handleNonPlayerContext(ctx, nowWallMs, nowElapsedMs, onSessionChanged)
        return BlockDecision.Allow
    }

    private fun evaluatePlayerContext(
        platform: TargetPlatform,
        config: BlockerConfig,
        signal: AccessibilitySignal,
        allowImplicitSingleOpen: Boolean,
        nowWallMs: Long,
        nowElapsedMs: Long,
        scrollBlockedToast: String,
        feedBlockedToast: String,
        onSessionChanged: (AllowedMediaSession?) -> Unit
    ): BlockDecision {
        var session = activeSession?.takeIf { it.platform == platform && !it.isExpired(nowWallMs) }

        // Auto-create a single-video guarded session for an opened Reel (e.g. DM, notification,
        // direct URL without default-link interception, or Home post tap) when single-video mode is allowed
        if (session == null && allowImplicitSingleOpen && config.allowSharedLinks) {
            session = AllowedMediaSession(
                token = UUID.randomUUID().toString(),
                platform = platform,
                mediaId = "opened_reel",
                source = SessionSource.DIRECT_MESSAGE,
                createdAtWallMs = nowWallMs,
                expiresAtWallMs = nowWallMs + 5 * 60_000L,
                initialSignature = signal.detection.mediaSignature
            )
            setAllowedSession(session)
            onSessionChanged(session)
        }

        if (session == null || !config.allowSharedLinks) {
            return triggerBlockBack(platform, feedBlockedToast, nowElapsedMs)
        }

        if (!hasEnteredAllowedPlayer) {
            hasEnteredAllowedPlayer = true
            enteredPlayerAtElapsedMs = nowElapsedMs
        }
        leftPlayerSinceElapsedMs = 0L

        // Auto-advance / next-video signature check
        val currentSig = signal.detection.mediaSignature
        if (lockedMediaSignature == null && currentSig != null) {
            lockedMediaSignature = currentSig
        } else if (lockedMediaSignature != null && currentSig != null && currentSig != lockedMediaSignature) {
            setAllowedSession(null)
            onSessionChanged(null)
            lastBlockElapsedMs = nowElapsedMs
            scrollExitCooldownUntilElapsedMs = nowElapsedMs + POST_SCROLL_EXIT_COOLDOWN_MS
            if (platform == TargetPlatform.INSTAGRAM) blockReelsUntilLeftViewer = true
            return BlockDecision.BlockScrollAndExit(
                platform = platform,
                reason = scrollBlockedToast
            )
        }

        // Strict vertical swipe detection (up OR down) inside opened Reel/Short
        if (signal.isScrollEvent && !signal.detection.isCommentsSheetOpen) {
            if (initialScrollIndex == null && signal.scrollFromIndex >= 0) {
                initialScrollIndex = signal.scrollFromIndex
            }
            val indexChanged = signal.scrollToIndex >= 0 &&
                initialScrollIndex != null &&
                signal.scrollToIndex != initialScrollIndex
            val deltaDetected = abs(signal.scrollDeltaY) >= 5
            val settledInPlayer = (nowElapsedMs - enteredPlayerAtElapsedMs) >= INITIAL_PLAYER_SCROLL_SETTLE_MS
            val pagerScrolled = signal.scrolledIsFullscreenPager && (deltaDetected || indexChanged || settledInPlayer)

            if (indexChanged || deltaDetected || pagerScrolled) {
                setAllowedSession(null)
                onSessionChanged(null)
                lastBlockElapsedMs = nowElapsedMs
                scrollExitCooldownUntilElapsedMs = nowElapsedMs + POST_SCROLL_EXIT_COOLDOWN_MS
                if (platform == TargetPlatform.INSTAGRAM) blockReelsUntilLeftViewer = true
                return BlockDecision.BlockScrollAndExit(
                    platform = platform,
                    reason = scrollBlockedToast
                )
            }
        }

        return BlockDecision.Allow
    }

    private fun handleNonPlayerContext(
        ctx: ScreenContext,
        nowWallMs: Long,
        nowElapsedMs: Long,
        onSessionChanged: (AllowedMediaSession?) -> Unit
    ) {
        val session = activeSession ?: return
        if (ctx == ScreenContext.OTHER_APP) return

        if (!hasEnteredAllowedPlayer) {
            if ((nowWallMs - session.createdAtWallMs) > LAUNCH_GRACE_WINDOW_MS) {
                setAllowedSession(null)
                onSessionChanged(null)
            }
            return
        }

        if (leftPlayerSinceElapsedMs == 0L) {
            leftPlayerSinceElapsedMs = nowElapsedMs
        } else if ((nowElapsedMs - leftPlayerSinceElapsedMs) >= EXIT_PLAYER_CLEAR_DELAY_MS) {
            setAllowedSession(null)
            onSessionChanged(null)
        }
    }

    private fun triggerBlockBack(
        platform: TargetPlatform,
        reason: String,
        nowElapsedMs: Long
    ): BlockDecision {
        val cooldownPassed = (nowElapsedMs - lastBlockElapsedMs) >= BLOCK_BACK_COOLDOWN_MS
        if (cooldownPassed) {
            lastBlockElapsedMs = nowElapsedMs
            return BlockDecision.BlockBack(
                platform = platform,
                reason = reason,
                shouldRecordBlock = true
            )
        }
        return BlockDecision.BlockBack(
            platform = platform,
            reason = reason,
            shouldRecordBlock = false
        )
    }
}
