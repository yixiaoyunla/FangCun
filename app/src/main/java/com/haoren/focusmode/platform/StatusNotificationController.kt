package com.haoren.focusmode.platform

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.haoren.focusmode.MainActivity
import com.haoren.focusmode.R
import com.haoren.focusmode.domain.Resolution
import com.haoren.focusmode.model.ScenarioState
import com.haoren.focusmode.receiver.ScenarioActionReceiver
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

class StatusNotificationController(context: Context) {
    private val appContext = context.applicationContext
    private val notificationManager = appContext.getSystemService(NotificationManager::class.java)

    fun createChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            "当前情景",
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = "显示当前情景和下一次自动切换时间"
            setShowBadge(false)
        }
        notificationManager.createNotificationChannel(channel)
    }

    fun update(state: ScenarioState, resolution: Resolution) {
        if (!state.showStatusNotification) {
            notificationManager.cancel(NOTIFICATION_ID)
            return
        }
        createChannel()
        val nextText = resolution.nextBoundaryEpochMillis?.let { millis ->
            val time = Instant.ofEpochMilli(millis)
                .atZone(ZoneId.systemDefault())
                .format(DateTimeFormatter.ofPattern("M月d日 HH:mm", Locale.CHINA))
            if (resolution.overrideActive) "手动保持至 $time" else "下次切换 $time"
        } ?: if (resolution.overrideActive) "保持至手动结束" else "没有后续计划"
        val title = resolution.mode?.name ?: "情景未开启"
        val effectText = when {
            state.modes.isEmpty() -> ""
            resolution.mode == null -> " · 本应用勿扰规则已退出"
            resolution.dndModeId(state) != null -> " · 要求调用系统勿扰"
            else -> " · 当前情景不调用勿扰"
        }
        val text = "$nextText$effectText"

        val cycleIntent = actionPendingIntent(ScenarioActionReceiver.ACTION_CYCLE, 2001)
        val offIntent = actionPendingIntent(ScenarioActionReceiver.ACTION_OFF, 2002)
        val openIntent = PendingIntent.getActivity(
            appContext,
            2003,
            Intent(appContext, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val notification = NotificationCompat.Builder(appContext, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(0xFF0F766E.toInt())
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(openIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setShowWhen(false)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .addAction(R.drawable.ic_notification, "下一个情景", cycleIntent)
            .addAction(R.drawable.ic_notification, "关闭情景", offIntent)
            .build()

        notificationManager.notify(NOTIFICATION_ID, notification)
    }

    private fun actionPendingIntent(action: String, requestCode: Int): PendingIntent =
        PendingIntent.getBroadcast(
            appContext,
            requestCode,
            Intent(appContext, ScenarioActionReceiver::class.java).setAction(action),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    private companion object {
        const val CHANNEL_ID = "current_scenario"
        const val NOTIFICATION_ID = 1101
    }
}
