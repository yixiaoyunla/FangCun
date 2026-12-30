package com.haoren.focusmode.platform

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.AlarmManagerCompat
import com.haoren.focusmode.receiver.ScenarioActionReceiver

class ExactAlarmScheduler(context: Context) {
    private val appContext = context.applicationContext
    private val alarmManager = appContext.getSystemService(AlarmManager::class.java)

    fun schedule(nextBoundaryEpochMillis: Long?): String {
        val pendingIntent = alarmIntent()
        if (nextBoundaryEpochMillis == null) {
            alarmManager.cancel(pendingIntent)
            return "当前没有下一次计划切换"
        }

        val triggerAt = maxOf(nextBoundaryEpochMillis + 1_000L, System.currentTimeMillis() + 1_000L)
        val canScheduleExact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            alarmManager.canScheduleExactAlarms()
        return if (canScheduleExact) {
            AlarmManagerCompat.setExactAndAllowWhileIdle(
                alarmManager,
                AlarmManager.RTC_WAKEUP,
                triggerAt,
                pendingIntent,
            )
            "下一次切换已按精确闹钟调度"
        } else {
            alarmManager.setAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP,
                triggerAt,
                pendingIntent,
            )
            "未授予精确闹钟权限，下一次切换将近似执行"
        }
    }

    private fun alarmIntent(): PendingIntent = PendingIntent.getBroadcast(
        appContext,
        REQUEST_CODE,
        Intent(appContext, ScenarioActionReceiver::class.java)
            .setAction(ScenarioActionReceiver.ACTION_ALARM),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    private companion object {
        const val REQUEST_CODE = 4102
    }
}
