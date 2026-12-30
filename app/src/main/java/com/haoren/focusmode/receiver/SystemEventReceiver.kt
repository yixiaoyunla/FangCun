package com.haoren.focusmode.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.haoren.focusmode.platform.ScenarioController

class SystemEventReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val label = when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED -> "开机后恢复"
            Intent.ACTION_MY_PACKAGE_REPLACED -> "应用升级后恢复"
            Intent.ACTION_TIME_CHANGED -> "系统时间变化"
            Intent.ACTION_TIMEZONE_CHANGED -> "系统时区变化"
            else -> return
        }
        val controller = ScenarioController.get(context)
        val pendingResult = goAsync()
        Thread({
            try {
                controller.reconcile(label)
                controller.awaitSystemEffects()
            } finally {
                pendingResult.finish()
            }
        }, "scenario-system-event").start()
    }
}
