package com.haoren.focusmode.shizuku

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.content.pm.ApplicationInfo
import android.os.Build
import android.os.IBinder
import android.os.Parcel
import rikka.shizuku.Shizuku
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.CompletableFuture

data class ShizukuStatus(
    val running: Boolean,
    val authorized: Boolean,
)

data class RepairResult(
    val commandsRun: Int,
    val failedCommands: List<String>,
)

enum class UserServiceAction(val wireId: Int, val label: String) {
    WIFI(0, "WLAN"),
    MOBILE_DATA(1, "移动数据"),
    BRIGHTNESS(2, "屏幕亮度"),
    POWER_SAVING(3, "省电模式"),
    AIRPLANE_MODE(4, "飞行模式"),
    LOCATION(5, "定位服务"),
    BLUETOOTH(6, "蓝牙"),
    HOTSPOT(7, "个人热点"),
    NFC(8, "NFC"),
    MEDIA_VOLUME(9, "媒体音量"),
    RINGER_MODE(10, "铃声模式"),
    DARK_MODE(11, "系统深色模式"),
    STATUS_ICON(13, "状态栏图标"),
}

data class UserServiceRequest(
    val action: UserServiceAction,
    val value: Int = 0,
    val text1: String = "",
    val text2: String = "",
)

data class DeviceEffectReport(
    val commandCount: Int,
    val failedCommands: List<String>,
)

class ShizukuBridge(context: Context) {
    private val appContext = context.applicationContext
    private val serviceArgs = Shizuku.UserServiceArgs(
        ComponentName(appContext, FocusModeUserService::class.java),
    )
        .daemon(false)
        .debuggable(
            appContext.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0,
        )
        .processNameSuffix("adbd")
        .version(11)

    fun status(): ShizukuStatus {
        val running = runCatching { Shizuku.pingBinder() }.getOrDefault(false)
        val authorized = running && runCatching {
            Shizuku.checkSelfPermission() == android.content.pm.PackageManager.PERMISSION_GRANTED
        }.getOrDefault(false)
        return ShizukuStatus(running, authorized)
    }

    fun repair(): RepairResult {
        if (!status().authorized) return RepairResult(0, listOf("Shizuku 尚未授权"))
        val packageName = appContext.packageName
        require(packageName.matches(Regex("[A-Za-z0-9_.]+")))

        val failures = (callUserService(FocusModeUserService.TRANSACTION_REPAIR)
            ?: return RepairResult(0, listOf("Shizuku 用户服务连接超时"))).let {
            if (it == FocusModeUserService.CONNECTION_FAILED) allFailureMask() else it
        }
        val actions = buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                add(FocusModeUserService.FAILED_NOTIFICATIONS to "通知权限")
            }
            add(FocusModeUserService.FAILED_EXACT_ALARM to "精确闹钟")
            add(FocusModeUserService.FAILED_NOTIFICATION_POLICY to "勿扰权限")
            add(FocusModeUserService.FAILED_BATTERY_WHITELIST to "后台白名单")
        }

        return RepairResult(
            commandsRun = actions.size,
            failedCommands = actions
                .filter { (bit, _) -> failures and bit != 0 }
                .map { it.second },
        )
    }

    fun applyActions(requests: List<UserServiceRequest>): DeviceEffectReport {
        if (requests.isEmpty()) return DeviceEffectReport(0, emptyList())
        if (!status().authorized) {
            return DeviceEffectReport(requests.size, requests.map { it.action.label })
        }

        val failures = callUserService(FocusModeUserService.TRANSACTION_APPLY_ACTIONS) { data ->
            data.writeInt(requests.size)
            requests.forEach { request ->
                data.writeInt(request.action.wireId)
                data.writeInt(request.value)
                data.writeString(request.text1)
                data.writeString(request.text2)
            }
        } ?: FocusModeUserService.CONNECTION_FAILED
        val allFailedMask = requests.fold(0) { mask, request ->
            mask or (1 shl request.action.wireId)
        }
        val failedMask = if (failures == FocusModeUserService.CONNECTION_FAILED) {
            allFailedMask
        } else {
            failures
        }
        return DeviceEffectReport(
            commandCount = requests.size,
            failedCommands = requests
                .filter { failedMask and (1 shl it.action.wireId) != 0 }
                .map { it.action.label },
        )
    }

    private fun callUserService(
        transactionCode: Int,
        writeRequest: ((Parcel) -> Unit)? = null,
    ): Int? {
        synchronized(serviceArgs) {
            val service = connect() ?: return null
            val data = Parcel.obtain()
            val reply = Parcel.obtain()
            try {
                writeRequest?.invoke(data)
                if (!service.transact(transactionCode, data, reply, 0)) return FocusModeUserService.CONNECTION_FAILED
                reply.readException()
                return reply.readInt()
            } catch (error: android.os.RemoteException) {
                android.util.Log.w("FocusMode", "User service disconnected", error)
                return FocusModeUserService.CONNECTION_FAILED
            } finally {
                data.recycle()
                reply.recycle()
            }
        }
    }

    // Non-daemon service follows the app process. Rebinding on theme recreation
    // can race the previous service's death callback.
    private var pending: CompletableFuture<IBinder>? = null

    private fun connect(): IBinder? {
        val existing = pending
        if (existing != null && existing.isDone && !existing.isCompletedExceptionally) {
            existing.getNow(null)?.takeIf { it.pingBinder() }?.let { return it }
        }
        val future = CompletableFuture<IBinder>()
        pending = future
        val connection = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName, service: IBinder) {
                future.complete(service)
            }

            override fun onServiceDisconnected(name: ComponentName) {
                future.completeExceptionally(android.os.DeadObjectException())
            }
        }
        Shizuku.bindUserService(serviceArgs, connection)
        return try {
            future.get(5, TimeUnit.SECONDS)
        } catch (error: java.util.concurrent.TimeoutException) {
            android.util.Log.w("FocusMode", "Timed out binding user service", error)
            null
        } catch (error: java.util.concurrent.ExecutionException) {
            android.util.Log.w("FocusMode", "User service unavailable", error)
            null
        }
    }

    fun awaitAuthorization(): Boolean {
        if (Shizuku.pingBinder()) return status().authorized
        val ready = CountDownLatch(1)
        val listener = Shizuku.OnBinderReceivedListener { ready.countDown() }
        Shizuku.addBinderReceivedListenerSticky(listener)
        return try {
            ready.await(3, TimeUnit.SECONDS) && status().authorized
        } finally {
            Shizuku.removeBinderReceivedListener(listener)
        }
    }

    private fun allFailureMask(): Int =
        FocusModeUserService.FAILED_EXACT_ALARM or
            FocusModeUserService.FAILED_NOTIFICATION_POLICY or
            FocusModeUserService.FAILED_BATTERY_WHITELIST or
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                FocusModeUserService.FAILED_NOTIFICATIONS
            } else {
                0
            }

}
