package com.akhil.instalight.data

import android.content.Context
import android.os.SystemClock
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.akhil.instalight.core.model.AllowedMediaSession
import com.akhil.instalight.core.model.BlockerConfig
import com.akhil.instalight.core.model.SessionSource
import com.akhil.instalight.core.model.TargetPlatform
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.io.IOException

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "sociallite_prefs")

class PreferencesRepository(private val context: Context) {

    private object Keys {
        val IS_RESTRICTED_LOCKED = booleanPreferencesKey("is_restricted_locked")
        val LOCK_START_WALL_MS = longPreferencesKey("lock_start_wall_ms")
        val LOCK_DURATION_MS = longPreferencesKey("lock_duration_ms")
        val LOCK_END_WALL_MS = longPreferencesKey("lock_end_wall_ms")
        val LOCK_START_ELAPSED_MS = longPreferencesKey("lock_start_elapsed_ms")
        val LAST_KNOWN_ELAPSED_MS = longPreferencesKey("last_known_elapsed_ms")

        val BLOCK_YOUTUBE_SHORTS = booleanPreferencesKey("block_youtube_shorts")
        val BLOCK_INSTAGRAM_REELS = booleanPreferencesKey("block_instagram_reels")
        val ALLOW_SHARED_LINKS = booleanPreferencesKey("allow_shared_links")
        val SETTINGS_GUARD_REMINDER = booleanPreferencesKey("settings_guard_reminder")
        val LOG_SHARED_HISTORY = booleanPreferencesKey("log_shared_history")
        val ONBOARDING_COMPLETED = booleanPreferencesKey("onboarding_completed")

        val SESSION_TOKEN = stringPreferencesKey("session_token")
        val SESSION_PLATFORM = stringPreferencesKey("session_platform")
        val SESSION_MEDIA_ID = stringPreferencesKey("session_media_id")
        val SESSION_SOURCE = stringPreferencesKey("session_source")
        val SESSION_CREATED_WALL_MS = longPreferencesKey("session_created_wall_ms")
        val SESSION_EXPIRES_WALL_MS = longPreferencesKey("session_expires_wall_ms")
        val SESSION_INITIAL_SIGNATURE = stringPreferencesKey("session_initial_signature")
        val SESSION_INITIAL_SCROLL_INDEX = intPreferencesKey("session_initial_scroll_index")
    }

    val configFlow: Flow<BlockerConfig> = context.dataStore.data
        .catch { exception ->
            if (exception is IOException) emit(emptyPreferences()) else throw exception
        }
        .map { prefs -> prefs.toBlockerConfig() }

    val activeSessionFlow: Flow<AllowedMediaSession?> = context.dataStore.data
        .catch { exception ->
            if (exception is IOException) emit(emptyPreferences()) else throw exception
        }
        .map { prefs -> prefs.toAllowedMediaSession() }

    suspend fun getConfigSnapshot(): BlockerConfig = configFlow.first()

    /**
     * Locks Restricted Mode for [durationMs]. Refuses to override an already-active lock.
     */
    suspend fun startRestrictedMode(
        durationMs: Long,
        nowWallMs: Long = System.currentTimeMillis(),
        nowElapsedMs: Long = SystemClock.elapsedRealtime()
    ): Boolean {
        if (durationMs <= 0L) return false
        var started = false
        context.dataStore.edit { prefs ->
            val current = prefs.toBlockerConfig()
            if (!current.isActivelyLocked(nowWallMs, nowElapsedMs)) {
                prefs[Keys.IS_RESTRICTED_LOCKED] = true
                prefs[Keys.LOCK_START_WALL_MS] = nowWallMs
                prefs[Keys.LOCK_DURATION_MS] = durationMs
                prefs[Keys.LOCK_END_WALL_MS] = nowWallMs + durationMs
                prefs[Keys.LOCK_START_ELAPSED_MS] = nowElapsedMs
                prefs[Keys.LAST_KNOWN_ELAPSED_MS] = nowElapsedMs
                started = true
            }
        }
        return started
    }

    /**
     * Unlocks Restricted Mode ONLY if the timer has genuinely completed.
     * Never unlocks prematurely.
     */
    suspend fun completeRestrictedModeIfExpired(
        nowWallMs: Long = System.currentTimeMillis(),
        nowElapsedMs: Long = SystemClock.elapsedRealtime()
    ): Boolean {
        var unlocked = false
        context.dataStore.edit { prefs ->
            val current = prefs.toBlockerConfig()
            if (current.isRestrictedLocked && current.remainingMs(nowWallMs, nowElapsedMs) <= 0L) {
                prefs[Keys.IS_RESTRICTED_LOCKED] = false
                prefs[Keys.LOCK_START_WALL_MS] = 0L
                prefs[Keys.LOCK_DURATION_MS] = 0L
                prefs[Keys.LOCK_END_WALL_MS] = 0L
                prefs[Keys.LOCK_START_ELAPSED_MS] = 0L
                prefs[Keys.LAST_KNOWN_ELAPSED_MS] = nowElapsedMs
                unlocked = true
            }
        }
        return unlocked
    }

    /**
     * Reconciles monotonic and wall-clock anchors after reboot or app restart.
     */
    suspend fun reconcileTimerState(
        nowWallMs: Long = System.currentTimeMillis(),
        nowElapsedMs: Long = SystemClock.elapsedRealtime()
    ): BlockerConfig {
        var updated = BlockerConfig()
        context.dataStore.edit { prefs ->
            val current = prefs.toBlockerConfig()
            if (current.isRestrictedLocked) {
                val rebootOccurred = nowElapsedMs < current.lastKnownElapsedMs || current.lockStartElapsedMs <= 0L
                val remaining = if (rebootOccurred) {
                    (current.lockEndWallMs - nowWallMs).coerceIn(0L, current.lockDurationMs)
                } else {
                    current.remainingMs(nowWallMs, nowElapsedMs)
                }

                if (remaining <= 0L) {
                    prefs[Keys.IS_RESTRICTED_LOCKED] = false
                    prefs[Keys.LOCK_START_WALL_MS] = 0L
                    prefs[Keys.LOCK_DURATION_MS] = 0L
                    prefs[Keys.LOCK_END_WALL_MS] = 0L
                    prefs[Keys.LOCK_START_ELAPSED_MS] = 0L
                    prefs[Keys.LAST_KNOWN_ELAPSED_MS] = nowElapsedMs
                } else if (rebootOccurred) {
                    prefs[Keys.LOCK_START_WALL_MS] = nowWallMs
                    prefs[Keys.LOCK_DURATION_MS] = remaining
                    prefs[Keys.LOCK_END_WALL_MS] = nowWallMs + remaining
                    prefs[Keys.LOCK_START_ELAPSED_MS] = nowElapsedMs
                    prefs[Keys.LAST_KNOWN_ELAPSED_MS] = nowElapsedMs
                } else {
                    prefs[Keys.LAST_KNOWN_ELAPSED_MS] = nowElapsedMs
                }
            }
            updated = prefs.toBlockerConfig()
        }
        return updated
    }

    suspend fun updateHeartbeatElapsed(nowElapsedMs: Long = SystemClock.elapsedRealtime()) {
        context.dataStore.edit { prefs ->
            val current = prefs.toBlockerConfig()
            if (current.isRestrictedLocked && nowElapsedMs >= current.lastKnownElapsedMs) {
                prefs[Keys.LAST_KNOWN_ELAPSED_MS] = nowElapsedMs
            }
        }
    }

    /**
     * Updates rule flags ONLY when Restricted Mode is not actively locked.
     */
    suspend fun updateRules(
        blockYoutubeShorts: Boolean? = null,
        blockInstagramReels: Boolean? = null,
        allowSharedLinks: Boolean? = null,
        settingsGuardReminder: Boolean? = null,
        logSharedHistory: Boolean? = null,
        nowWallMs: Long = System.currentTimeMillis(),
        nowElapsedMs: Long = SystemClock.elapsedRealtime()
    ): Boolean {
        var applied = false
        context.dataStore.edit { prefs ->
            val current = prefs.toBlockerConfig()
            if (!current.isActivelyLocked(nowWallMs, nowElapsedMs)) {
                blockYoutubeShorts?.let { prefs[Keys.BLOCK_YOUTUBE_SHORTS] = it }
                blockInstagramReels?.let { prefs[Keys.BLOCK_INSTAGRAM_REELS] = it }
                allowSharedLinks?.let { prefs[Keys.ALLOW_SHARED_LINKS] = it }
                settingsGuardReminder?.let { prefs[Keys.SETTINGS_GUARD_REMINDER] = it }
                logSharedHistory?.let { prefs[Keys.LOG_SHARED_HISTORY] = it }
                applied = true
            }
        }
        return applied
    }

    suspend fun setOnboardingCompleted(completed: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[Keys.ONBOARDING_COMPLETED] = completed
        }
    }

    suspend fun saveAllowedSession(session: AllowedMediaSession?) {
        context.dataStore.edit { prefs ->
            if (session == null) {
                prefs.remove(Keys.SESSION_TOKEN)
                prefs.remove(Keys.SESSION_PLATFORM)
                prefs.remove(Keys.SESSION_MEDIA_ID)
                prefs.remove(Keys.SESSION_SOURCE)
                prefs.remove(Keys.SESSION_CREATED_WALL_MS)
                prefs.remove(Keys.SESSION_EXPIRES_WALL_MS)
                prefs.remove(Keys.SESSION_INITIAL_SIGNATURE)
                prefs.remove(Keys.SESSION_INITIAL_SCROLL_INDEX)
            } else {
                prefs[Keys.SESSION_TOKEN] = session.token
                prefs[Keys.SESSION_PLATFORM] = session.platform.name
                prefs[Keys.SESSION_MEDIA_ID] = session.mediaId
                prefs[Keys.SESSION_SOURCE] = session.source.name
                prefs[Keys.SESSION_CREATED_WALL_MS] = session.createdAtWallMs
                prefs[Keys.SESSION_EXPIRES_WALL_MS] = session.expiresAtWallMs
                if (session.initialSignature != null) {
                    prefs[Keys.SESSION_INITIAL_SIGNATURE] = session.initialSignature
                } else {
                    prefs.remove(Keys.SESSION_INITIAL_SIGNATURE)
                }
                if (session.initialScrollIndex != null) {
                    prefs[Keys.SESSION_INITIAL_SCROLL_INDEX] = session.initialScrollIndex
                } else {
                    prefs.remove(Keys.SESSION_INITIAL_SCROLL_INDEX)
                }
            }
        }
    }

    private fun Preferences.toBlockerConfig(): BlockerConfig {
        return BlockerConfig(
            isRestrictedLocked = this[Keys.IS_RESTRICTED_LOCKED] ?: false,
            lockStartWallMs = this[Keys.LOCK_START_WALL_MS] ?: 0L,
            lockDurationMs = this[Keys.LOCK_DURATION_MS] ?: 0L,
            lockEndWallMs = this[Keys.LOCK_END_WALL_MS] ?: 0L,
            lockStartElapsedMs = this[Keys.LOCK_START_ELAPSED_MS] ?: 0L,
            lastKnownElapsedMs = this[Keys.LAST_KNOWN_ELAPSED_MS] ?: 0L,
            blockYoutubeShorts = this[Keys.BLOCK_YOUTUBE_SHORTS] ?: true,
            blockInstagramReels = this[Keys.BLOCK_INSTAGRAM_REELS] ?: true,
            allowSharedLinks = this[Keys.ALLOW_SHARED_LINKS] ?: true,
            settingsGuardReminder = this[Keys.SETTINGS_GUARD_REMINDER] ?: true,
            logSharedHistory = this[Keys.LOG_SHARED_HISTORY] ?: true,
            onboardingCompleted = this[Keys.ONBOARDING_COMPLETED] ?: false
        )
    }

    private fun Preferences.toAllowedMediaSession(): AllowedMediaSession? {
        val token = this[Keys.SESSION_TOKEN] ?: return null
        val platformName = this[Keys.SESSION_PLATFORM] ?: return null
        val mediaId = this[Keys.SESSION_MEDIA_ID] ?: return null
        val sourceName = this[Keys.SESSION_SOURCE] ?: SessionSource.SHARED_LINK.name
        val platform = runCatching { TargetPlatform.valueOf(platformName) }.getOrNull() ?: return null
        val source = runCatching { SessionSource.valueOf(sourceName) }.getOrNull() ?: SessionSource.SHARED_LINK

        return AllowedMediaSession(
            token = token,
            platform = platform,
            mediaId = mediaId,
            source = source,
            createdAtWallMs = this[Keys.SESSION_CREATED_WALL_MS] ?: 0L,
            expiresAtWallMs = this[Keys.SESSION_EXPIRES_WALL_MS] ?: 0L,
            initialSignature = this[Keys.SESSION_INITIAL_SIGNATURE],
            initialScrollIndex = this[Keys.SESSION_INITIAL_SCROLL_INDEX]
        )
    }
}
