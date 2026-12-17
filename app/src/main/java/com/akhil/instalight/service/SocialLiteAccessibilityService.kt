package com.akhil.instalight.service

import android.accessibilityservice.AccessibilityService
import android.graphics.Rect
import android.os.Build
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import android.widget.Toast
import com.akhil.instalight.SocialLiteApplication
import com.akhil.instalight.core.model.AllowedMediaSession
import com.akhil.instalight.core.model.BlockerConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

class SocialLiteAccessibilityService : AccessibilityService() {

    companion object {
        private const val CONTENT_DEBOUNCE_MS = 100L
        private const val TOAST_COOLDOWN_MS = 2_000L

        @Volatile
        var isRunning: Boolean = false
            private set
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val blockingEngine = BlockingEngine()

    private lateinit var overlayGuardManager: OverlayGuardManager
    private var cachedConfig = BlockerConfig()

    private var lastContentEventElapsedMs: Long = 0L
    private var lastToastElapsedMs: Long = 0L
    private var lastScrollY: Int = -1

    override fun onServiceConnected() {
        super.onServiceConnected()
        isRunning = true
        overlayGuardManager = OverlayGuardManager(this)

        val app = application as SocialLiteApplication
        serviceScope.launch {
            app.preferencesRepository.configFlow.collectLatest { config ->
                cachedConfig = config
            }
        }
        serviceScope.launch {
            app.preferencesRepository.activeSessionFlow.collectLatest { session ->
                val current = blockingEngine.getActiveSession()
                if (current?.token != session?.token) {
                    blockingEngine.setAllowedSession(session)
                }
            }
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return

        val nowWall = System.currentTimeMillis()
        val nowElapsed = SystemClock.elapsedRealtime()

        // Fast-path exit when Restricted Mode is not locked (<0.1ms)
        if (!cachedConfig.isActivelyLocked(nowWall, nowElapsed)) {
            return
        }

        val eventType = event.eventType
        if (eventType == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED) {
            if ((nowElapsed - lastContentEventElapsedMs) < CONTENT_DEBOUNCE_MS) {
                return
            }
            lastContentEventElapsedMs = nowElapsed
        }

        val packageName = event.packageName?.toString() ?: return
        if (packageName == "com.android.settings" && !cachedConfig.settingsGuardReminder) {
            return
        }
        val metrics = resources.displayMetrics
        val snapshot = ReelsDetector.extractSnapshot(
            root = rootInActiveWindow,
            packageName = packageName,
            activityClassName = event.className?.toString(),
            screenWidth = metrics.widthPixels,
            screenHeight = metrics.heightPixels
        )
        val detection = ReelsDetector.analyze(snapshot)

        val isScroll = eventType == AccessibilityEvent.TYPE_VIEW_SCROLLED
        val scrollDeltaY = if (isScroll) extractScrollDeltaY(event) else 0
        val scrolledFullscreenPager = if (isScroll) {
            isScrolledNodeFullscreenPager(event, metrics.widthPixels, metrics.heightPixels)
        } else {
            false
        }

        val signal = AccessibilitySignal(
            detection = detection,
            isScrollEvent = isScroll,
            scrolledIsFullscreenPager = scrolledFullscreenPager,
            scrollDeltaY = scrollDeltaY,
            scrollFromIndex = if (isScroll) event.fromIndex else -1,
            scrollToIndex = if (isScroll) event.toIndex else -1,
            scrollItemCount = if (isScroll) event.itemCount else -1
        )

        val app = application as SocialLiteApplication
        val decision = blockingEngine.evaluate(
            config = cachedConfig,
            signal = signal,
            nowWallMs = nowWall,
            nowElapsedMs = nowElapsed
        ) { updatedSession: AllowedMediaSession? ->
            serviceScope.launch(Dispatchers.IO) {
                app.preferencesRepository.saveAllowedSession(updatedSession)
                if (updatedSession != null) {
                    app.statsRepository.recordSharedWatch(
                        platform = updatedSession.platform,
                        mediaId = updatedSession.mediaId,
                        source = updatedSession.source,
                        logHistoryEntry = cachedConfig.logSharedHistory,
                        timestampMs = nowWall
                    )
                }
            }
        }

        when (decision) {
            BlockDecision.Allow -> Unit

            is BlockDecision.BlockBack -> {
                if (decision.shouldRecordBlock) {
                    performGlobalAction(GLOBAL_ACTION_BACK)
                    overlayGuardManager.showTransientShield(message = decision.reason)
                    showThrottledToast(decision.reason, nowElapsed)
                    serviceScope.launch(Dispatchers.IO) {
                        app.statsRepository.recordBlocked(decision.platform)
                    }
                }
            }

            is BlockDecision.BlockScrollAndExit -> {
                overlayGuardManager.showTransientShield(message = decision.reason)
                performGlobalAction(GLOBAL_ACTION_BACK)
                showThrottledToast(decision.reason, nowElapsed)
                serviceScope.launch(Dispatchers.IO) {
                    app.statsRepository.recordBlocked(decision.platform)
                }
            }

            is BlockDecision.ShowSettingsReminder -> {
                overlayGuardManager.showTransientShield(
                    message = decision.message,
                    durationMs = 2_200L
                )
                showThrottledToast(decision.message, nowElapsed)
            }
        }
    }

    private fun isScrolledNodeFullscreenPager(
        event: AccessibilityEvent,
        screenWidth: Int,
        screenHeight: Int
    ): Boolean {
        val source = event.source
        if (source != null) {
            val rect = Rect()
            source.getBoundsInScreen(rect)
            val cls = source.className?.toString().orEmpty()
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                @Suppress("DEPRECATION")
                runCatching { source.recycle() }
            }
            val isPagerOrList = cls.contains("ViewPager", ignoreCase = true) ||
                cls.contains("RecyclerView", ignoreCase = true) ||
                cls.contains("Pager", ignoreCase = true)
            val isLarge = rect.height() >= (screenHeight * 0.55f) &&
                rect.width() >= (screenWidth * 0.75f)
            if (isPagerOrList && isLarge) return true
        }

        val eventCls = event.className?.toString().orEmpty()
        return eventCls.contains("ViewPager", ignoreCase = true)
    }

    private fun extractScrollDeltaY(event: AccessibilityEvent): Int {
        val apiDelta = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            event.scrollDeltaY
        } else {
            0
        }
        if (apiDelta != 0) return apiDelta

        val currentY = event.scrollY
        val delta = if (lastScrollY >= 0 && currentY >= 0) currentY - lastScrollY else 0
        if (currentY >= 0) {
            lastScrollY = currentY
        }
        return delta
    }

    private fun showThrottledToast(message: String, nowElapsed: Long) {
        if ((nowElapsed - lastToastElapsedMs) >= TOAST_COOLDOWN_MS) {
            lastToastElapsedMs = nowElapsed
            Toast.makeText(applicationContext, message, Toast.LENGTH_SHORT).show()
        }
    }

    override fun onInterrupt() {
        overlayGuardManager.dismiss()
    }

    override fun onDestroy() {
        isRunning = false
        overlayGuardManager.dismiss()
        serviceScope.cancel()
        super.onDestroy()
    }
}
