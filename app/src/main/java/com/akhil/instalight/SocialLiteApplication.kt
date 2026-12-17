package com.akhil.instalight

import android.app.Application
import android.content.Intent
import android.os.Build
import com.akhil.instalight.data.PreferencesRepository
import com.akhil.instalight.data.StatsDatabase
import com.akhil.instalight.data.StatsRepository
import com.akhil.instalight.service.StrictFocusForegroundService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class SocialLiteApplication : Application() {

    val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    lateinit var preferencesRepository: PreferencesRepository
        private set

    lateinit var statsRepository: StatsRepository
        private set

    override fun onCreate() {
        super.onCreate()
        preferencesRepository = PreferencesRepository(this)
        val db = StatsDatabase.getInstance(this)
        statsRepository = StatsRepository(db.statsDao())

        // Reconcile any active Restricted Mode timer across app restarts / reboots
        applicationScope.launch {
            val reconciled = preferencesRepository.reconcileTimerState()
            if (reconciled.isRestrictedLocked) {
                startStrictFocusService()
            }
        }
    }

    fun startStrictFocusService() {
        val intent = Intent(this, StrictFocusForegroundService::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(intent)
        } else {
            startService(intent)
        }
    }
}
