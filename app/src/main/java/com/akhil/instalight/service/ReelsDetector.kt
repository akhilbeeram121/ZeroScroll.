package com.akhil.instalight.service

import android.os.Build
import android.view.accessibility.AccessibilityNodeInfo
import com.akhil.instalight.core.model.TargetPlatform

enum class ScreenContext {
    INSTAGRAM_HOME_FEED,
    INSTAGRAM_EXPLORE_GRID,
    INSTAGRAM_REELS_TAB,
    INSTAGRAM_REELS_VIEWER,
    INSTAGRAM_DM_THREAD,
    INSTAGRAM_OTHER,
    YOUTUBE_SHORTS_TAB,
    YOUTUBE_SHORTS_PLAYER,
    YOUTUBE_OTHER,
    ANDROID_SETTINGS_SENSITIVE,
    OTHER_APP
}

data class UiNodeSnapshot(
    val className: String,
    val text: String?,
    val contentDesc: String?,
    val isSelected: Boolean,
    val isScrollable: Boolean,
    val boundsLeft: Int,
    val boundsTop: Int,
    val boundsRight: Int,
    val boundsBottom: Int
) {
    val width: Int get() = (boundsRight - boundsLeft).coerceAtLeast(0)
    val height: Int get() = (boundsBottom - boundsTop).coerceAtLeast(0)
}

data class UiTreeSnapshot(
    val packageName: String,
    val activityClassName: String?,
    val screenWidth: Int,
    val screenHeight: Int,
    val nodes: List<UiNodeSnapshot>
)

data class DetectionResult(
    val context: ScreenContext,
    val mediaSignature: String? = null,
    val hasFullscreenPager: Boolean = false,
    val isCommentsSheetOpen: Boolean = false
)

/**
 * Centralized, resilient UI tree analyzer for Instagram Reels and YouTube Shorts.
 * Distinguishes Instagram Home feed (scrolling allowed) from opened full-screen Reels
 * and Reels/Shorts tabs.
 */
object ReelsDetector {

    private const val MAX_NODES = 130
    private const val MAX_DEPTH = 16
    private const val SETTINGS_PACKAGE = "com.android.settings"

    private val GENERIC_LABELS = setOf(
        "like", "likes", "like this video", "dislike", "dislike this video",
        "comment", "comments", "view comments", "share", "share this video",
        "remix", "more options", "more", "pause", "play", "pause video", "play video",
        "mute", "unmute", "follow", "following", "subscribe", "subscribed",
        "back", "navigate up", "search", "camera", "reels", "shorts", "home", "profile"
    )

    fun extractSnapshot(
        root: AccessibilityNodeInfo?,
        packageName: String,
        activityClassName: String?,
        screenWidth: Int,
        screenHeight: Int
    ): UiTreeSnapshot {
        if (root == null) {
            return UiTreeSnapshot(packageName, activityClassName, screenWidth, screenHeight, emptyList())
        }

        val collected = ArrayList<UiNodeSnapshot>(72)
        val queue = ArrayDeque<Pair<AccessibilityNodeInfo, Int>>()
        val toRecycle = ArrayList<AccessibilityNodeInfo>(72)
        val rect = android.graphics.Rect()

        queue.addLast(root to 0)

        // Breadth-first traversal guarantees top-level pagers, action columns, and bottom nav tabs
        // are always inspected first within our strict node/CPU budget.
        while (queue.isNotEmpty() && collected.size < MAX_NODES) {
            val (node, depth) = queue.removeFirst()
            node.getBoundsInScreen(rect)

            val inBottomBar = rect.top >= (screenHeight * 0.76f)
            var nodeSelected = node.isSelected
            if (!nodeSelected && inBottomBar && node.childCount in 1..4) {
                for (c in 0 until node.childCount) {
                    val child = node.getChild(c) ?: continue
                    toRecycle.add(child)
                    if (child.isSelected) {
                        nodeSelected = true
                        break
                    }
                }
            }

            collected.add(
                UiNodeSnapshot(
                    className = node.className?.toString().orEmpty(),
                    text = node.text?.toString()?.takeIf { it.isNotBlank() },
                    contentDesc = node.contentDescription?.toString()?.takeIf { it.isNotBlank() },
                    isSelected = nodeSelected,
                    isScrollable = node.isScrollable,
                    boundsLeft = rect.left,
                    boundsTop = rect.top,
                    boundsRight = rect.right,
                    boundsBottom = rect.bottom
                )
            )

            if (depth < MAX_DEPTH && collected.size < MAX_NODES) {
                val childCount = node.childCount
                for (i in 0 until childCount) {
                    val child = node.getChild(i) ?: continue
                    toRecycle.add(child)
                    queue.addLast(child to depth + 1)
                }
            }
        }

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            for (child in toRecycle) {
                @Suppress("DEPRECATION")
                runCatching { child.recycle() }
            }
        }

        return UiTreeSnapshot(
            packageName = packageName,
            activityClassName = activityClassName,
            screenWidth = screenWidth,
            screenHeight = screenHeight,
            nodes = collected
        )
    }

    fun analyze(snapshot: UiTreeSnapshot): DetectionResult {
        return when (snapshot.packageName) {
            TargetPlatform.INSTAGRAM.packageName -> analyzeInstagram(snapshot)
            TargetPlatform.YOUTUBE.packageName -> analyzeYouTube(snapshot)
            SETTINGS_PACKAGE -> analyzeSettings(snapshot)
            else -> DetectionResult(ScreenContext.OTHER_APP)
        }
    }

    private fun analyzeInstagram(snapshot: UiTreeSnapshot): DetectionResult {
        val screenW = snapshot.screenWidth.coerceAtLeast(1)
        val screenH = snapshot.screenHeight.coerceAtLeast(1)
        val activityLower = snapshot.activityClassName?.lowercase().orEmpty()

        var bottomTabCount = 0
        var homeTabSelected = false
        var searchTabSelected = false
        var reelsTabSelected = false

        var hasLargeVerticalPager = false
        var hasReelsHeader = false
        var hasHomeMarkers = false
        var hasComment = false
        var hasLike = false
        var hasShare = false
        var hasRemix = false
        var hasAudio = false
        var hasDmMarkers = false
        var hasCommentsSheet = false

        val signatureParts = LinkedHashSet<String>()

        for (node in snapshot.nodes) {
            val desc = node.contentDesc?.trim().orEmpty()
            val text = node.text?.trim().orEmpty()
            val descLower = desc.lowercase()
            val textLower = text.lowercase()
            val clsLower = node.className.lowercase()

            val inBottomBar = node.boundsTop >= (screenH * 0.76f)
            if (inBottomBar) {
                when {
                    descLower == "home" || textLower == "home" -> {
                        bottomTabCount++
                        if (node.isSelected) homeTabSelected = true
                    }
                    descLower.contains("search") || descLower.contains("explore") -> {
                        bottomTabCount++
                        if (node.isSelected) searchTabSelected = true
                    }
                    descLower == "reels" || textLower == "reels" || descLower.contains("reels tab") -> {
                        bottomTabCount++
                        if (node.isSelected) reelsTabSelected = true
                    }
                    descLower == "profile" || descLower.startsWith("profile") -> {
                        bottomTabCount++
                    }
                }
            }

            if (node.boundsTop <= (screenH * 0.22f) && (descLower == "reels" || textLower == "reels")) {
                hasReelsHeader = true
            }

            if (textLower == "your story" ||
                descLower.contains("your story") ||
                descLower == "instagram" ||
                descLower.contains("stories tray")
            ) {
                hasHomeMarkers = true
            }

            if (textLower.contains("add a comment") ||
                (textLower == "comments" && node.boundsTop >= screenH * 0.18f)
            ) {
                hasCommentsSheet = true
            }

            val isPagerClass = clsLower.contains("viewpager2") ||
                clsLower.contains("viewpager") ||
                clsLower.contains("recyclerview")
            val isLargeBounds = node.height >= (screenH * 0.65f) && node.width >= (screenW * 0.80f)
            if (isLargeBounds && (isPagerClass || node.isScrollable)) {
                hasLargeVerticalPager = true
            }

            if (descLower.contains("comment") || textLower == "comment") hasComment = true
            if (descLower == "like" || descLower.startsWith("like ") || descLower.contains("double tap to like")) hasLike = true
            if (descLower == "share" || descLower.startsWith("share ") || descLower.contains("send to")) hasShare = true
            if (descLower.contains("remix") || textLower.contains("remix")) hasRemix = true
            if (descLower.contains("audio") || textLower.contains("original audio")) hasAudio = true

            if (textLower.contains("message...") ||
                textLower.contains("write a message") ||
                descLower.contains("voice message") ||
                descLower.contains("video call") ||
                descLower.contains("audio call")
            ) {
                hasDmMarkers = true
            }

            collectSignatureCandidate(node, screenH, signatureParts)
        }

        // 1. Reels tab explicitly selected in bottom navigation
        if (reelsTabSelected) {
            return DetectionResult(
                context = ScreenContext.INSTAGRAM_REELS_TAB,
                mediaSignature = buildSignature(signatureParts),
                hasFullscreenPager = hasLargeVerticalPager,
                isCommentsSheetOpen = hasCommentsSheet
            )
        }

        // 2. Bottom navigation bar is visible with Home/Search/Profile -> NEVER mistake Home feed for an opened Reel
        val bottomNavVisible = bottomTabCount >= 2
        if (bottomNavVisible) {
            if (homeTabSelected || hasHomeMarkers) {
                return DetectionResult(
                    context = ScreenContext.INSTAGRAM_HOME_FEED,
                    isCommentsSheetOpen = hasCommentsSheet
                )
            }
            if (searchTabSelected) {
                return DetectionResult(
                    context = ScreenContext.INSTAGRAM_EXPLORE_GRID,
                    isCommentsSheetOpen = hasCommentsSheet
                )
            }
            return DetectionResult(
                context = ScreenContext.INSTAGRAM_OTHER,
                isCommentsSheetOpen = hasCommentsSheet
            )
        }

        // 3. Full-screen opened Reel viewer (bottom nav hidden, or Clips/Reel activity)
        val activityHintsReels = activityLower.contains("clips") || activityLower.contains("reel")
        val hasReelsControlCluster = hasComment || hasReelsHeader || hasRemix || (hasLike && hasShare && hasAudio)
        if (!hasDmMarkers &&
            ((activityHintsReels && hasReelsControlCluster) || (hasLargeVerticalPager && hasReelsControlCluster))
        ) {
            return DetectionResult(
                context = ScreenContext.INSTAGRAM_REELS_VIEWER,
                mediaSignature = buildSignature(signatureParts),
                hasFullscreenPager = true,
                isCommentsSheetOpen = hasCommentsSheet
            )
        }

        if (hasDmMarkers) {
            return DetectionResult(context = ScreenContext.INSTAGRAM_DM_THREAD)
        }

        if (homeTabSelected || hasHomeMarkers) {
            return DetectionResult(context = ScreenContext.INSTAGRAM_HOME_FEED)
        }

        return DetectionResult(
            context = ScreenContext.INSTAGRAM_OTHER,
            isCommentsSheetOpen = hasCommentsSheet
        )
    }

    private fun analyzeYouTube(snapshot: UiTreeSnapshot): DetectionResult {
        val screenW = snapshot.screenWidth.coerceAtLeast(1)
        val screenH = snapshot.screenHeight.coerceAtLeast(1)
        val activityLower = snapshot.activityClassName?.lowercase().orEmpty()

        var shortsTabSelected = false
        var hasRegularWatchControls = false
        var hasLargeVerticalContainer = false
        var shortsMarkerScore = 0
        var hasCommentsSheet = false
        val signatureParts = LinkedHashSet<String>()

        for (node in snapshot.nodes) {
            val desc = node.contentDesc?.trim().orEmpty()
            val text = node.text?.trim().orEmpty()
            val descLower = desc.lowercase()
            val textLower = text.lowercase()
            val clsLower = node.className.lowercase()

            val inBottomBar = node.boundsTop >= (screenH * 0.76f)
            if (inBottomBar && (descLower == "shorts" || textLower == "shorts") && node.isSelected) {
                shortsTabSelected = true
            }

            if (descLower.contains("enter fullscreen") ||
                descLower.contains("exit fullscreen") ||
                descLower.contains("miniplayer") ||
                descLower.contains("autoplay is") ||
                descLower.contains("next video") ||
                descLower.contains("previous video") ||
                descLower.contains("seek slider") ||
                descLower.contains("minimize")
            ) {
                hasRegularWatchControls = true
            }

            if (textLower.contains("add a comment") ||
                (textLower == "comments" && node.boundsTop >= screenH * 0.25f)
            ) {
                hasCommentsSheet = true
            }

            val isPagerOrScroll = clsLower.contains("viewpager") ||
                clsLower.contains("recyclerview") ||
                clsLower.contains("reel") ||
                node.isScrollable
            if (isPagerOrScroll && node.height >= (screenH * 0.70f) && node.width >= (screenW * 0.80f)) {
                hasLargeVerticalContainer = true
            }

            if (descLower.contains("remix") || textLower == "remix") shortsMarkerScore += 2
            if (descLower.contains("dislike this video")) shortsMarkerScore += 1
            if (descLower.contains("like this video")) shortsMarkerScore += 1
            if (descLower.contains("view comments") || descLower == "comments") shortsMarkerScore += 1
            if (descLower.contains("share this video") || descLower == "share") shortsMarkerScore += 1
            if (descLower.contains("original sound") || textLower.contains("original sound")) shortsMarkerScore += 2
            if (descLower == "shorts" || textLower == "shorts") shortsMarkerScore += 1

            collectSignatureCandidate(node, screenH, signatureParts)
        }

        if (shortsTabSelected) {
            return DetectionResult(
                context = ScreenContext.YOUTUBE_SHORTS_TAB,
                mediaSignature = buildSignature(signatureParts),
                hasFullscreenPager = hasLargeVerticalContainer,
                isCommentsSheetOpen = hasCommentsSheet
            )
        }

        val activityHintsShorts = activityLower.contains("reelwatch") || activityLower.contains("shorts")
        if (!hasRegularWatchControls &&
            ((activityHintsShorts && shortsMarkerScore >= 1) || (hasLargeVerticalContainer && shortsMarkerScore >= 2))
        ) {
            return DetectionResult(
                context = ScreenContext.YOUTUBE_SHORTS_PLAYER,
                mediaSignature = buildSignature(signatureParts),
                hasFullscreenPager = true,
                isCommentsSheetOpen = hasCommentsSheet
            )
        }

        return DetectionResult(context = ScreenContext.YOUTUBE_OTHER)
    }

    private fun analyzeSettings(snapshot: UiTreeSnapshot): DetectionResult {
        var mentionsApp = false
        var mentionsSensitiveSection = false

        for (node in snapshot.nodes) {
            val combined = "${node.text.orEmpty()} ${node.contentDesc.orEmpty()}".lowercase()
            if (combined.contains("zeroscroll") || combined.contains("sociallite") || combined.contains("com.akhil.instalight")) {
                mentionsApp = true
            }
            if (combined.contains("accessibility") ||
                combined.contains("force stop") ||
                combined.contains("uninstall") ||
                combined.contains("app info") ||
                combined.contains("use zeroscroll") ||
                combined.contains("use sociallite")
            ) {
                mentionsSensitiveSection = true
            }
            if (mentionsApp && mentionsSensitiveSection) {
                return DetectionResult(ScreenContext.ANDROID_SETTINGS_SENSITIVE)
            }
        }
        return DetectionResult(ScreenContext.OTHER_APP)
    }

    private fun collectSignatureCandidate(
        node: UiNodeSnapshot,
        screenHeight: Int,
        out: MutableSet<String>
    ) {
        if (out.size >= 3) return
        if (node.boundsTop < (screenHeight * 0.15f) || node.boundsTop > (screenHeight * 0.92f)) return
        val candidate = (node.text ?: node.contentDesc)?.trim() ?: return
        if (candidate.length < 3 || candidate.length > 80) return
        if (candidate.lowercase() in GENERIC_LABELS) return
        if (candidate.all { it.isDigit() || it in setOf('.', ',', 'K', 'M', 'B', ':', ' ') }) return
        out.add(candidate)
    }

    private fun buildSignature(parts: Set<String>): String? {
        return if (parts.isEmpty()) null else parts.joinToString("|")
    }
}
