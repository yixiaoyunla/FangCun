package com.haoren.focusmode.platform

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager

data class PermissionHealth(
    val notificationPolicyAccess: Boolean,
    val exactAlarmAllowed: Boolean,
    val notificationPermission: Boolean,
    val notificationsAllowed: Boolean,
    val batteryUnrestricted: Boolean,
)

class PermissionInspector(context: Context) {
    private val appContext = context.applicationContext

    fun read(): PermissionHealth {
        val notificationManager = appContext.getSystemService(NotificationManager::class.java)
        val alarmManager = appContext.getSystemService(AlarmManager::class.java)
        val powerManager = appContext.getSystemService(PowerManager::class.java)
        val runtimeNotificationGranted = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            appContext.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED

        return PermissionHealth(
            notificationPolicyAccess = notificationManager.isNotificationPolicyAccessGranted,
            exactAlarmAllowed = Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
                alarmManager.canScheduleExactAlarms(),
            notificationPermission = runtimeNotificationGranted,
            notificationsAllowed = runtimeNotificationGranted && notificationManager.areNotificationsEnabled(),
            batteryUnrestricted = powerManager.isIgnoringBatteryOptimizations(appContext.packageName),
        )
    }
}
