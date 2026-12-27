// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app

import android.app.Activity
import android.app.Application
import android.os.Bundle
import android.util.Log
import androidx.appcompat.app.AppCompatDelegate
import dagger.hilt.android.HiltAndroidApp
import com.civileg.app.security.PlaySafetyChecker
import com.civileg.app.utils.LocaleHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

@HiltAndroidApp
class CivilEGApplication : Application() {

    companion object {
        private const val TAG = "CivilEG"
        lateinit var instance: CivilEGApplication
            private set

        const val DEVELOPER_NAME = "Eng. Ahmed Magdy"
        const val DEVELOPER_EMAIL = "engahmed121314@gmail.com"
        const val VERSION_NAME = "1.0.0"
        const val VERSION_CODE = 1
    }

    override fun onCreate() {
        super.onCreate()
        // First thing, before any other initialiser can throw: from here on a crash leaves evidence on the device.
        com.civileg.app.utils.CrashReporter.install(this)
        java.util.Locale.setDefault(java.util.Locale.Category.FORMAT, java.util.Locale.US)
        instance = this

        // Seed the synchronous default-design-code cache from persisted settings
        com.civileg.app.ui.DesignCodeStore.init(this)
        com.civileg.app.trial.TrialQuota.init(this)

        // Initialize LocaleHelper with app context so enum displayName properties
        // can query the current language without needing a Context parameter.
        LocaleHelper.initApplicationContext(this)

        // AdMob (UMP consent + SDK init) is started from SplashActivity via AdManager.

        // Initialize security checks
        initializeSecurity()

        // Screen-capture (FLAG_SECURE) used to be enforced here for the six legacy ViewBinding
        // "*ResultActivity" screens; those activities were deleted 2026-10 (unreachable).
    }

    private fun initializeSecurity() {
        // Run integrity checks in background — fully wrapped in try-catch to prevent crashes
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val report = PlaySafetyChecker.getSecurityReport(this@CivilEGApplication)

                if (report.isRooted) {
                    Log.w(TAG, "Security Warning: Device appears to be rooted")
                }
                if (report.isEmulator) {
                    Log.i(TAG, "Running on emulator — debug mode only")
                }
                if (report.isHooked) {
                    Log.e(TAG, "Security Alert: Hooking framework detected!")
                }
                if (report.isDebuggerAttached) {
                    Log.w(TAG, "Security Warning: Debugger attached")
                }

                Log.d(TAG, "Device: ${report.deviceModel}, Android ${report.androidVersion}, Secure: ${report.isSecure}")
            } catch (e: Exception) {
                Log.w(TAG, "Security check skipped: ${e.message}")
            }
        }
    }
}
