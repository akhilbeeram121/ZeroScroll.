package com.akhil.instalight.ui

import android.app.Application
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.akhil.instalight.SocialLiteApplication
import com.akhil.instalight.core.model.BlockerConfig
import com.akhil.instalight.core.utils.PermissionChecker
import com.akhil.instalight.core.utils.PermissionHealth
import com.akhil.instalight.data.DailyBlockStatEntity
import com.akhil.instalight.data.SharedHistoryEntity
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class MainUiState(
    val isConfigLoaded: Boolean = false,
    val config: BlockerConfig = BlockerConfig(),
    val remainingMs: Long = 0L,
    val isLocked: Boolean = false,
    val selectedDurationMinutes: Int = 60,
    val todayStats: DailyBlockStatEntity = DailyBlockStatEntity("today"),
    val recentStats: List<DailyBlockStatEntity> = emptyList(),
    val sharedHistory: List<SharedHistoryEntity> = emptyList(),
    val permissions: PermissionHealth = PermissionHealth(),
    val statusBannerMessage: String? = null
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as SocialLiteApplication
    private val prefsRepo = app.preferencesRepository
    private val statsRepo = app.statsRepository

    private val _uiState = MutableStateFlow(MainUiState())
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    init {
        refreshPermissions()

        viewModelScope.launch {
            combine(
                prefsRepo.configFlow,
                statsRepo.observeTodayStats(),
                statsRepo.observeRecentDailyStats(),
                statsRepo.observeSharedHistory()
            ) { config, today, recent, history ->
                val nowWall = System.currentTimeMillis()
                val nowElapsed = SystemClock.elapsedRealtime()
                val remaining = config.remainingMs(nowWall, nowElapsed)
                val locked = config.isActivelyLocked(nowWall, nowElapsed)

                _uiState.value.copy(
                    isConfigLoaded = true,
                    config = config,
                    remainingMs = remaining,
                    isLocked = locked,
                    todayStats = today,
                    recentStats = recent,
                    sharedHistory = history
                )
            }.collect { updated ->
                _uiState.value = updated
            }
        }

        // Live 1-second UI countdown ticker ONLY when Restricted Mode is active AND UI is subscribed
        viewModelScope.launch {
            while (isActive) {
                val hasUiObserver = _uiState.subscriptionCount.value > 0
                val cfg = _uiState.value.config
                if (hasUiObserver && cfg.isRestrictedLocked) {
                    val nowWall = System.currentTimeMillis()
                    val nowElapsed = SystemClock.elapsedRealtime()
                    val remaining = cfg.remainingMs(nowWall, nowElapsed)
                    if (remaining <= 0L) {
                        prefsRepo.completeRestrictedModeIfExpired(nowWall, nowElapsed)
                    }
                    _uiState.update {
                        it.copy(
                            remainingMs = remaining,
                            isLocked = remaining > 0L
                        )
                    }
                }
                delay(1_000L)
            }
        }
    }

    fun refreshPermissions() {
        val health = PermissionChecker.checkHealth(app)
        _uiState.update { it.copy(permissions = health) }
    }

    fun selectDurationMinutes(minutes: Int) {
        if (_uiState.value.isLocked) return
        _uiState.update { it.copy(selectedDurationMinutes = minutes.coerceIn(1, 72 * 60)) }
    }

    fun startRestrictedMode(): Boolean {
        val health = PermissionChecker.checkHealth(app)
        _uiState.update { it.copy(permissions = health) }
        if (!health.accessibilityEnabled) {
            _uiState.update {
                it.copy(statusBannerMessage = "Enable ZeroScroll. Accessibility Guard first before locking Restricted Mode.")
            }
            return false
        }

        val durationMs = _uiState.value.selectedDurationMinutes * 60_000L
        viewModelScope.launch {
            val started = prefsRepo.startRestrictedMode(durationMs)
            if (started) {
                app.startStrictFocusService()
                _uiState.update { it.copy(statusBannerMessage = null) }
            }
        }
        return true
    }

    fun dismissBanner() {
        _uiState.update { it.copy(statusBannerMessage = null) }
    }

    fun setBlockYoutubeShorts(enabled: Boolean) {
        viewModelScope.launch {
            prefsRepo.updateRules(blockYoutubeShorts = enabled)
        }
    }

    fun setBlockInstagramReels(enabled: Boolean) {
        viewModelScope.launch {
            prefsRepo.updateRules(blockInstagramReels = enabled)
        }
    }

    fun setAllowSharedLinks(enabled: Boolean) {
        viewModelScope.launch {
            prefsRepo.updateRules(allowSharedLinks = enabled)
        }
    }

    fun setSettingsGuardReminder(enabled: Boolean) {
        viewModelScope.launch {
            prefsRepo.updateRules(settingsGuardReminder = enabled)
        }
    }

    fun setLogSharedHistory(enabled: Boolean) {
        viewModelScope.launch {
            prefsRepo.updateRules(logSharedHistory = enabled)
        }
    }

    fun clearHistory() {
        if (_uiState.value.isLocked) return
        viewModelScope.launch {
            statsRepo.clearHistory()
        }
    }

    fun completeOnboarding() {
        viewModelScope.launch {
            prefsRepo.setOnboardingCompleted(true)
        }
    }
}
