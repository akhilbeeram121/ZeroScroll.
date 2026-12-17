package com.akhil.instalight

import com.akhil.instalight.core.model.TargetPlatform
import com.akhil.instalight.service.DetectionResult
import com.akhil.instalight.service.ReelsDetector
import com.akhil.instalight.service.ScreenContext
import com.akhil.instalight.service.UiNodeSnapshot
import com.akhil.instalight.service.UiTreeSnapshot
import org.junit.Assert.assertEquals
import org.junit.Test

class ReelsDetectorTest {

    private val screenW = 1080
    private val screenH = 2400

    @Test
    fun `instagram home feed with inline reel cards stays classified as home feed`() {
        val homeSnapshot = UiTreeSnapshot(
            packageName = TargetPlatform.INSTAGRAM.packageName,
            activityClassName = "com.instagram.mainactivity.InstagramMainActivity",
            screenWidth = screenW,
            screenHeight = screenH,
            nodes = listOf(
                UiNodeSnapshot("androidx.recyclerview.widget.RecyclerView", null, null, false, true, 0, 150, 1080, 2180),
                UiNodeSnapshot("android.widget.ImageView", null, "Like", false, false, 40, 1750, 120, 1830),
                UiNodeSnapshot("android.widget.ImageView", null, "Comment", false, false, 140, 1750, 220, 1830),
                UiNodeSnapshot("android.widget.ImageView", null, "Share", false, false, 240, 1750, 320, 1830),
                UiNodeSnapshot("android.widget.FrameLayout", null, "Home", true, false, 0, 2200, 216, 2380),
                UiNodeSnapshot("android.widget.FrameLayout", null, "Search and explore", false, false, 216, 2200, 432, 2380),
                UiNodeSnapshot("android.widget.FrameLayout", null, "Reels", false, false, 648, 2200, 864, 2380),
                UiNodeSnapshot("android.widget.FrameLayout", null, "Profile", false, false, 864, 2200, 1080, 2380)
            )
        )
        assertEquals(ScreenContext.INSTAGRAM_HOME_FEED, ReelsDetector.analyze(homeSnapshot).context)
    }

    @Test
    fun `detects instagram reels tab and fullscreen opened reels viewer`() {
        val tabSnapshot = UiTreeSnapshot(
            packageName = TargetPlatform.INSTAGRAM.packageName,
            activityClassName = "com.instagram.mainactivity.InstagramMainActivity",
            screenWidth = screenW,
            screenHeight = screenH,
            nodes = listOf(
                UiNodeSnapshot("android.widget.FrameLayout", null, "Home", false, false, 0, 2200, 216, 2380),
                UiNodeSnapshot("android.widget.FrameLayout", null, "Reels", true, false, 648, 2200, 864, 2380)
            )
        )
        assertEquals(ScreenContext.INSTAGRAM_REELS_TAB, ReelsDetector.analyze(tabSnapshot).context)

        val viewerSnapshot = UiTreeSnapshot(
            packageName = TargetPlatform.INSTAGRAM.packageName,
            activityClassName = "com.instagram.clips.ClipsViewerActivity",
            screenWidth = screenW,
            screenHeight = screenH,
            nodes = listOf(
                UiNodeSnapshot(
                    className = "androidx.viewpager2.widget.ViewPager2",
                    text = null,
                    contentDesc = null,
                    isSelected = false,
                    isScrollable = true,
                    boundsLeft = 0,
                    boundsTop = 0,
                    boundsRight = 1080,
                    boundsBottom = 2300
                ),
                UiNodeSnapshot("android.widget.TextView", "Reels", null, false, false, 40, 120, 200, 190),
                UiNodeSnapshot("android.widget.ImageView", null, "Like", false, false, 950, 1400, 1050, 1480),
                UiNodeSnapshot("android.widget.ImageView", null, "Comment", false, false, 950, 1520, 1050, 1600),
                UiNodeSnapshot("android.widget.TextView", "@creator_handle", null, false, false, 40, 1850, 400, 1920)
            )
        )
        val viewerResult = ReelsDetector.analyze(viewerSnapshot)
        assertEquals(ScreenContext.INSTAGRAM_REELS_VIEWER, viewerResult.context)
        assertEquals("@creator_handle", viewerResult.mediaSignature)
    }

    @Test
    fun `detects youtube shorts tab and player while allowing regular watch player`() {
        val shortsTab = UiTreeSnapshot(
            packageName = TargetPlatform.YOUTUBE.packageName,
            activityClassName = "com.google.android.apps.youtube.app.watchwhile.MainActivity",
            screenWidth = screenW,
            screenHeight = screenH,
            nodes = listOf(
                UiNodeSnapshot(
                    className = "android.widget.Button",
                    text = "Shorts",
                    contentDesc = "Shorts",
                    isSelected = true,
                    isScrollable = false,
                    boundsLeft = 220,
                    boundsTop = 2200,
                    boundsRight = 420,
                    boundsBottom = 2380
                )
            )
        )
        assertEquals(ScreenContext.YOUTUBE_SHORTS_TAB, ReelsDetector.analyze(shortsTab).context)

        val shortsPlayer = UiTreeSnapshot(
            packageName = TargetPlatform.YOUTUBE.packageName,
            activityClassName = "com.google.android.apps.youtube.app.extensions.reel.watch.activity.ReelWatchActivity",
            screenWidth = screenW,
            screenHeight = screenH,
            nodes = listOf(
                UiNodeSnapshot("androidx.recyclerview.widget.RecyclerView", null, null, false, true, 0, 0, 1080, 2350),
                UiNodeSnapshot("android.widget.Button", null, "Like this video", false, false, 940, 1300, 1060, 1400),
                UiNodeSnapshot("android.widget.Button", null, "Remix", false, false, 940, 1700, 1060, 1800),
                UiNodeSnapshot("android.widget.TextView", "Cool Short Title", null, false, false, 40, 1950, 700, 2030)
            )
        )
        assertEquals(ScreenContext.YOUTUBE_SHORTS_PLAYER, ReelsDetector.analyze(shortsPlayer).context)

        val regularWatchPlayer = UiTreeSnapshot(
            packageName = TargetPlatform.YOUTUBE.packageName,
            activityClassName = "com.google.android.apps.youtube.app.watchwhile.MainActivity",
            screenWidth = screenW,
            screenHeight = screenH,
            nodes = listOf(
                UiNodeSnapshot("android.widget.FrameLayout", null, null, false, false, 0, 100, 1080, 720),
                UiNodeSnapshot("android.widget.ImageView", null, "Enter fullscreen", false, false, 960, 620, 1060, 700),
                UiNodeSnapshot("android.widget.Button", null, "Like this video", false, false, 40, 1000, 200, 1080),
                UiNodeSnapshot("android.widget.Button", null, "Remix", false, false, 400, 1000, 560, 1080)
            )
        )
        assertEquals(ScreenContext.YOUTUBE_OTHER, ReelsDetector.analyze(regularWatchPlayer).context)
    }

    @Test
    fun `detects sensitive settings screen for reminder`() {
        val settingsTree = UiTreeSnapshot(
            packageName = "com.android.settings",
            activityClassName = "com.android.settings.SubSettings",
            screenWidth = screenW,
            screenHeight = screenH,
            nodes = listOf(
                UiNodeSnapshot("android.widget.TextView", "ZeroScroll. Guard", null, false, false, 40, 150, 600, 220),
                UiNodeSnapshot("android.widget.Switch", "Use ZeroScroll. Guard", null, false, false, 40, 300, 1000, 400),
                UiNodeSnapshot("android.widget.TextView", "Accessibility", null, false, false, 40, 80, 400, 130)
            )
        )
        val res: DetectionResult = ReelsDetector.analyze(settingsTree)
        assertEquals(ScreenContext.ANDROID_SETTINGS_SENSITIVE, res.context)
    }
}
