package com.akhil.instalight

import com.akhil.instalight.core.model.AllowedMediaSession
import com.akhil.instalight.core.model.BlockerConfig
import com.akhil.instalight.core.model.SessionSource
import com.akhil.instalight.core.model.TargetPlatform
import com.akhil.instalight.service.AccessibilitySignal
import com.akhil.instalight.service.BlockDecision
import com.akhil.instalight.service.BlockingEngine
import com.akhil.instalight.service.DetectionResult
import com.akhil.instalight.service.ScreenContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BlockingEngineTest {

    private fun lockedConfig(allowShared: Boolean = true): BlockerConfig {
        val startWall = 1_000_000L
        val startElapsed = 10_000L
        return BlockerConfig(
            isRestrictedLocked = true,
            lockStartWallMs = startWall,
            lockDurationMs = 3_600_000L,
            lockEndWallMs = startWall + 3_600_000L,
            lockStartElapsedMs = startElapsed,
            lastKnownElapsedMs = startElapsed,
            blockYoutubeShorts = true,
            blockInstagramReels = true,
            allowSharedLinks = allowShared,
            settingsGuardReminder = true
        )
    }

    @Test
    fun `allows scrolling in instagram home feed while blocking reels tab`() {
        val engine = BlockingEngine()
        val cfg = lockedConfig(allowShared = true)

        val homeScroll = engine.evaluate(
            config = cfg,
            signal = AccessibilitySignal(
                detection = DetectionResult(ScreenContext.INSTAGRAM_HOME_FEED),
                isScrollEvent = true,
                scrollDeltaY = 400
            ),
            nowWallMs = 1_010_000L,
            nowElapsedMs = 20_000L
        )
        assertEquals(BlockDecision.Allow, homeScroll)

        val reelsTab = engine.evaluate(
            config = cfg,
            signal = AccessibilitySignal(DetectionResult(ScreenContext.INSTAGRAM_REELS_TAB)),
            nowWallMs = 1_012_000L,
            nowElapsedMs = 22_000L
        )
        assertTrue(reelsTab is BlockDecision.BlockBack)
    }

    @Test
    fun `blocks explore to reel immediately and blocks any opened reel when shared disabled`() {
        val engine = BlockingEngine()
        val cfg = lockedConfig(allowShared = true)

        assertEquals(
            BlockDecision.Allow,
            engine.evaluate(
                config = cfg,
                signal = AccessibilitySignal(DetectionResult(ScreenContext.INSTAGRAM_EXPLORE_GRID)),
                nowWallMs = 1_010_000L,
                nowElapsedMs = 20_000L
            )
        )

        val exploreToReel = engine.evaluate(
            config = cfg,
            signal = AccessibilitySignal(DetectionResult(ScreenContext.INSTAGRAM_REELS_VIEWER)),
            nowWallMs = 1_011_000L,
            nowElapsedMs = 21_000L
        )
        assertTrue(exploreToReel is BlockDecision.BlockBack)

        val strictEngine = BlockingEngine()
        val strictCfg = lockedConfig(allowShared = false)
        val openedReelWhenDisabled = strictEngine.evaluate(
            config = strictCfg,
            signal = AccessibilitySignal(DetectionResult(ScreenContext.INSTAGRAM_REELS_VIEWER)),
            nowWallMs = 1_011_000L,
            nowElapsedMs = 21_000L
        )
        assertTrue(openedReelWhenDisabled is BlockDecision.BlockBack)
    }

    @Test
    fun `any opened instagram reel blocks both swipe up and swipe down via back action`() {
        val engine = BlockingEngine()
        val cfg = lockedConfig(allowShared = true)

        // Opened from external message / notification / direct URL without pre-session
        val opened = engine.evaluate(
            config = cfg,
            signal = AccessibilitySignal(DetectionResult(ScreenContext.INSTAGRAM_REELS_VIEWER, mediaSignature = "@friend|Clip")),
            nowWallMs = 1_010_000L,
            nowElapsedMs = 20_000L
        )
        assertEquals(BlockDecision.Allow, opened)

        // Scrolling comments sheet inside the opened reel stays allowed
        val commentScroll = engine.evaluate(
            config = cfg,
            signal = AccessibilitySignal(
                detection = DetectionResult(
                    ScreenContext.INSTAGRAM_REELS_VIEWER,
                    mediaSignature = "@friend|Clip",
                    isCommentsSheetOpen = true
                ),
                isScrollEvent = true,
                scrollDeltaY = 200
            ),
            nowWallMs = 1_011_000L,
            nowElapsedMs = 21_000L
        )
        assertEquals(BlockDecision.Allow, commentScroll)

        // Swipe UP (small delta or fullscreen pager scroll) triggers BlockScrollAndExit
        val swipeUp = engine.evaluate(
            config = cfg,
            signal = AccessibilitySignal(
                detection = DetectionResult(ScreenContext.INSTAGRAM_REELS_VIEWER, mediaSignature = "@friend|Clip"),
                isScrollEvent = true,
                scrolledIsFullscreenPager = true,
                scrollDeltaY = 18
            ),
            nowWallMs = 1_012_000L,
            nowElapsedMs = 22_000L
        )
        assertTrue(swipeUp is BlockDecision.BlockScrollAndExit)
        assertNull(engine.getActiveSession())

        // During exit transition cooldown, no duplicate back press fires
        val duringExitCooldown = engine.evaluate(
            config = cfg,
            signal = AccessibilitySignal(DetectionResult(ScreenContext.INSTAGRAM_REELS_VIEWER)),
            nowWallMs = 1_012_300L,
            nowElapsedMs = 22_300L
        )
        assertEquals(BlockDecision.Allow, duringExitCooldown)

        // If still stuck in Reels viewer after cooldown without leaving, force BlockBack until left
        val stillInViewerAfterCooldown = engine.evaluate(
            config = cfg,
            signal = AccessibilitySignal(DetectionResult(ScreenContext.INSTAGRAM_REELS_VIEWER)),
            nowWallMs = 1_014_000L,
            nowElapsedMs = 24_000L
        )
        assertTrue(stillInViewerAfterCooldown is BlockDecision.BlockBack)

        // Once user returns to Home feed / DM, viewer-exit lock clears so another opened Reel can play
        assertEquals(
            BlockDecision.Allow,
            engine.evaluate(
                config = cfg,
                signal = AccessibilitySignal(DetectionResult(ScreenContext.INSTAGRAM_HOME_FEED)),
                nowWallMs = 1_015_000L,
                nowElapsedMs = 25_000L
            )
        )

        // Open another reel later and swipe DOWN (negative deltaY) -> also hits Back!
        assertEquals(
            BlockDecision.Allow,
            engine.evaluate(
                config = cfg,
                signal = AccessibilitySignal(DetectionResult(ScreenContext.INSTAGRAM_REELS_VIEWER, mediaSignature = "@other|Clip2")),
                nowWallMs = 1_020_000L,
                nowElapsedMs = 30_000L
            )
        )
        val swipeDown = engine.evaluate(
            config = cfg,
            signal = AccessibilitySignal(
                detection = DetectionResult(ScreenContext.INSTAGRAM_REELS_VIEWER, mediaSignature = "@other|Clip2"),
                isScrollEvent = true,
                scrolledIsFullscreenPager = true,
                scrollDeltaY = -20
            ),
            nowWallMs = 1_021_000L,
            nowElapsedMs = 31_000L
        )
        assertTrue(swipeDown is BlockDecision.BlockScrollAndExit)
    }

    @Test
    fun `allows single shared youtube short then blocks swipe and auto advance`() {
        val engine = BlockingEngine()
        val cfg = lockedConfig(allowShared = true)
        engine.setAllowedSession(
            AllowedMediaSession(
                token = "tok-1",
                platform = TargetPlatform.YOUTUBE,
                mediaId = "short123",
                source = SessionSource.SHARED_LINK,
                createdAtWallMs = 1_010_000L,
                expiresAtWallMs = 1_310_000L
            )
        )

        assertEquals(
            BlockDecision.Allow,
            engine.evaluate(
                config = cfg,
                signal = AccessibilitySignal(DetectionResult(ScreenContext.YOUTUBE_SHORTS_PLAYER, mediaSignature = "@channel|First Short")),
                nowWallMs = 1_012_000L,
                nowElapsedMs = 22_000L
            )
        )

        val autoAdvance = engine.evaluate(
            config = cfg,
            signal = AccessibilitySignal(DetectionResult(ScreenContext.YOUTUBE_SHORTS_PLAYER, mediaSignature = "@channel|Second Short")),
            nowWallMs = 1_020_000L,
            nowElapsedMs = 30_000L
        )
        assertTrue(autoAdvance is BlockDecision.BlockScrollAndExit)
        assertNull(engine.getActiveSession())
    }
}
