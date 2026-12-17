package com.akhil.instalight

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.akhil.instalight.core.model.AllowedMediaSession
import com.akhil.instalight.core.model.SessionSource
import com.akhil.instalight.core.utils.ParsedMediaUrl
import com.akhil.instalight.core.utils.UrlParser
import com.akhil.instalight.ui.MainUiState
import com.akhil.instalight.ui.MainViewModel
import com.akhil.instalight.ui.screens.DashboardScreen
import com.akhil.instalight.ui.screens.HistoryScreen
import com.akhil.instalight.ui.screens.OnboardingScreen
import com.akhil.instalight.ui.screens.SettingsScreen
import com.akhil.instalight.ui.theme.SocialLiteTheme
import kotlinx.coroutines.launch
import java.util.UUID

private enum class AppTab(val label: String) {
    DASHBOARD("Focus"),
    HISTORY("Log"),
    SETTINGS("Settings")
}

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        handleIncomingIntent(intent)

        setContent {
            SocialLiteTheme {
                val state by viewModel.uiState.collectAsStateWithLifecycle()
                val lifecycleOwner = LocalLifecycleOwner.current

                DisposableEffect(lifecycleOwner) {
                    val observer = LifecycleEventObserver { _, event ->
                        if (event == Lifecycle.Event.ON_RESUME) {
                            viewModel.refreshPermissions()
                        }
                    }
                    lifecycleOwner.lifecycle.addObserver(observer)
                    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
                }

                SocialLiteRoot(
                    state = state,
                    viewModel = viewModel
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return
        val rawUrl = when (intent.action) {
            Intent.ACTION_VIEW -> intent.dataString
            Intent.ACTION_SEND -> intent.getStringExtra(Intent.EXTRA_TEXT)
            else -> null
        } ?: return

        val parsed = UrlParser.parse(rawUrl) ?: return
        forwardSharedMedia(parsed)
    }

    private fun forwardSharedMedia(parsed: ParsedMediaUrl) {
        val app = application as SocialLiteApplication
        lifecycleScope.launch {
            val config = app.preferencesRepository.getConfigSnapshot()
            val nowWall = System.currentTimeMillis()
            val nowElapsed = SystemClock.elapsedRealtime()
            val isLocked = config.isActivelyLocked(nowWall, nowElapsed)

            if (isLocked && !config.allowSharedLinks) {
                Toast.makeText(
                    this@MainActivity,
                    "Shared ${parsed.platform.displayName} links are blocked during Restricted Mode.",
                    Toast.LENGTH_LONG
                ).show()
                finish()
                return@launch
            }

            if (isLocked) {
                val session = AllowedMediaSession(
                    token = UUID.randomUUID().toString(),
                    platform = parsed.platform,
                    mediaId = parsed.mediaId,
                    source = SessionSource.SHARED_LINK,
                    createdAtWallMs = nowWall,
                    expiresAtWallMs = nowWall + 5 * 60_000L
                )
                app.preferencesRepository.saveAllowedSession(session)
                app.statsRepository.recordSharedWatch(
                    platform = parsed.platform,
                    mediaId = parsed.mediaId,
                    source = SessionSource.SHARED_LINK,
                    logHistoryEntry = config.logSharedHistory,
                    timestampMs = nowWall
                )
            }

            val forwardIntent = Intent(Intent.ACTION_VIEW, Uri.parse(parsed.canonicalUrl)).apply {
                setPackage(parsed.platform.packageName)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }

            val launched = runCatching {
                startActivity(forwardIntent)
            }.isSuccess

            if (!launched) {
                Toast.makeText(
                    this@MainActivity,
                    "${parsed.platform.displayName} app is not installed.",
                    Toast.LENGTH_SHORT
                ).show()
            } else {
                finish()
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SocialLiteRoot(
    state: MainUiState,
    viewModel: MainViewModel
) {
    var selectedTab by rememberSaveable { mutableStateOf(AppTab.DASHBOARD) }
    var showOnboarding by rememberSaveable(state.isConfigLoaded, state.config.onboardingCompleted) {
        mutableStateOf(state.isConfigLoaded && !state.config.onboardingCompleted)
    }

    if (!state.isConfigLoaded) {
        return
    }

    if (showOnboarding) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text("ZeroScroll. Setup", fontWeight = FontWeight.Bold) }
                )
            }
        ) { innerPadding ->
            androidx.compose.foundation.layout.Box(modifier = Modifier.padding(innerPadding)) {
                OnboardingScreen(
                    permissions = state.permissions,
                    onRefresh = viewModel::refreshPermissions,
                    onContinueToDashboard = {
                        viewModel.completeOnboarding()
                        showOnboarding = false
                    }
                )
            }
        }
        return
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("ZeroScroll.", fontWeight = FontWeight.Bold) },
                actions = {
                    IconButton(onClick = { showOnboarding = true }) {
                        Icon(
                            imageVector = Icons.Rounded.Security,
                            contentDescription = "Permission Health Check"
                        )
                    }
                }
            )
        },
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = selectedTab == AppTab.DASHBOARD,
                    onClick = { selectedTab = AppTab.DASHBOARD },
                    icon = { Icon(Icons.Rounded.Home, contentDescription = null) },
                    label = { Text(AppTab.DASHBOARD.label) }
                )
                NavigationBarItem(
                    selected = selectedTab == AppTab.HISTORY,
                    onClick = { selectedTab = AppTab.HISTORY },
                    icon = { Icon(Icons.Rounded.History, contentDescription = null) },
                    label = { Text(AppTab.HISTORY.label) }
                )
                NavigationBarItem(
                    selected = selectedTab == AppTab.SETTINGS,
                    onClick = { selectedTab = AppTab.SETTINGS },
                    icon = { Icon(Icons.Rounded.Settings, contentDescription = null) },
                    label = { Text(AppTab.SETTINGS.label) }
                )
            }
        }
    ) { innerPadding ->
        androidx.compose.foundation.layout.Box(modifier = Modifier.padding(innerPadding)) {
            when (selectedTab) {
                AppTab.DASHBOARD -> DashboardScreen(
                    state = state,
                    onSelectDurationMinutes = viewModel::selectDurationMinutes,
                    onStartRestrictedMode = viewModel::startRestrictedMode,
                    onDismissBanner = viewModel::dismissBanner,
                    onOpenPermissions = { showOnboarding = true },
                    onToggleYoutubeShorts = viewModel::setBlockYoutubeShorts,
                    onToggleInstagramReels = viewModel::setBlockInstagramReels,
                    onToggleAllowShared = viewModel::setAllowSharedLinks,
                    onToggleSettingsGuard = viewModel::setSettingsGuardReminder
                )

                AppTab.HISTORY -> HistoryScreen(
                    state = state,
                    onClearHistory = viewModel::clearHistory
                )

                AppTab.SETTINGS -> SettingsScreen(
                    state = state,
                    onToggleLogSharedHistory = viewModel::setLogSharedHistory,
                    onOpenPermissions = { showOnboarding = true }
                )
            }
        }
    }
}
