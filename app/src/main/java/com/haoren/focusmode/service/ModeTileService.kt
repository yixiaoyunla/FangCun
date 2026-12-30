package com.haoren.focusmode.service

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.haoren.focusmode.MainActivity
import com.haoren.focusmode.platform.ScenarioController
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

class ModeTileService : TileService() {
    override fun onStartListening() {
        super.onStartListening()
        updateTile()
    }

    override fun onClick() {
        super.onClick()
        unlockAndRun {
            runCatching {
                val snapshot = ScenarioController.get(this).snapshot()
                if (!snapshot.health.notificationPolicyAccess) {
                    openPermissionPage()
                } else {
                    val controller = ScenarioController.get(this)
                    Thread({
                        runCatching {
                            controller.cycleTile()
                            controller.awaitSystemEffects()
                        }
                        requestUpdate(applicationContext)
                    }, "scenario-tile").start()
                }
            }
            updateTile()
        }
    }

    override fun onTileAdded() {
        super.onTileAdded()
        requestUpdate(this)
    }

    private fun updateTile() {
        val tile = qsTile ?: return
        val snapshot = runCatching { ScenarioController.get(this).snapshot() }.getOrNull()
        if (snapshot == null) {
            tile.label = "情景模式"
            tile.subtitle = "状态读取失败"
            tile.state = Tile.STATE_UNAVAILABLE
            tile.updateTile()
            return
        }

        val mode = snapshot.resolution.mode
        tile.label = mode?.name ?: "未开启"
        tile.state = if (snapshot.health.notificationPolicyAccess && mode != null) {
            Tile.STATE_ACTIVE
        } else {
            Tile.STATE_INACTIVE
        }
        tile.subtitle = when {
            !snapshot.health.notificationPolicyAccess -> "需授予勿扰权限"
            snapshot.resolution.overrideActive -> "手动保持"
            snapshot.resolution.nextBoundaryEpochMillis != null -> {
                val time = Instant.ofEpochMilli(snapshot.resolution.nextBoundaryEpochMillis)
                    .atZone(ZoneId.systemDefault())
                    .format(DateTimeFormatter.ofPattern("HH:mm", Locale.CHINA))
                "至 $time"
            }
            else -> "没有后续计划"
        }
        tile.updateTile()
    }

    @SuppressLint("StartActivityAndCollapseDeprecated")
    @Suppress("DEPRECATION")
    private fun openPermissionPage() {
        val intent = Intent(this, MainActivity::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val pendingIntent = PendingIntent.getActivity(
                this,
                3101,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            startActivityAndCollapse(pendingIntent)
        } else {
            startActivityAndCollapse(intent)
        }
    }

    companion object {
        fun requestUpdate(context: android.content.Context) {
            TileService.requestListeningState(
                context.applicationContext,
                ComponentName(context.applicationContext, ModeTileService::class.java),
            )
        }
    }
}
