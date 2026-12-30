package com.haoren.focusmode.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.haoren.focusmode.model.OFF_OVERRIDE
import com.haoren.focusmode.platform.ScenarioController

class ScenarioActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val controller = ScenarioController.get(context)
        if (intent.action !in setOf(ACTION_CYCLE, ACTION_OFF, ACTION_ALARM, ACTION_TOGGLE, ACTION_RESUME)) return

        val pendingResult = goAsync()
        Thread({
            try {
                when (intent.action) {
                    ACTION_TOGGLE -> intent.data?.lastPathSegment?.let(controller::toggleMode)
                    ACTION_RESUME -> controller.clearOverride()
                    ACTION_CYCLE -> controller.cycleTile()
                    ACTION_OFF -> controller.setOverride(OFF_OVERRIDE)
                    ACTION_ALARM -> controller.reconcile("计划时间到达")
                }
                controller.awaitSystemEffects()
            } finally {
                pendingResult.finish()
            }
        }, "scenario-action").start()
    }

    companion object {
        const val ACTION_TOGGLE = "com.haoren.focusmode.action.TOGGLE"
        const val ACTION_RESUME = "com.haoren.focusmode.action.RESUME"
        const val ACTION_ALARM = "com.haoren.focusmode.action.RECONCILE"
        const val ACTION_CYCLE = "com.haoren.focusmode.action.CYCLE"
        const val ACTION_OFF = "com.haoren.focusmode.action.OFF"
    }
}
