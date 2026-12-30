package com.haoren.focusmode

import android.app.Application
import com.haoren.focusmode.platform.ScenarioController
import androidx.work.WorkManager

class FocusModeApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        if (getProcessName() == packageName) {
            WorkManager.getInstance(this).cancelUniqueWork("scenario-reconcile")
            val controller = ScenarioController.get(this)
            if (controller.snapshot().state.lastReconcileEpochMillis == null) {
                controller.reconcile("首次启动")
            }
        }
    }
}
