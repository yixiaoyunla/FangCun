package com.haoren.focusmode.platform

import com.haoren.focusmode.model.MEDIA_VOLUME_RANGE
import android.content.Context
import android.media.AudioManager
import com.haoren.focusmode.FocusWidget
import com.haoren.focusmode.data.ScenarioStore
import com.haoren.focusmode.focusIcon
import kotlinx.coroutines.flow.MutableStateFlow
import com.haoren.focusmode.domain.Resolution
import com.haoren.focusmode.domain.ScheduleResolver
import com.haoren.focusmode.model.DarkModePolicy
import com.haoren.focusmode.model.OFF_OVERRIDE
import com.haoren.focusmode.model.RingerModePolicy
import com.haoren.focusmode.model.ScenarioMode
import com.haoren.focusmode.model.ScenarioState
import com.haoren.focusmode.model.ToggleAction
import com.haoren.focusmode.service.ModeTileService
import com.haoren.focusmode.shizuku.DeviceEffectReport
import com.haoren.focusmode.shizuku.ShizukuBridge
import com.haoren.focusmode.shizuku.UserServiceAction
import com.haoren.focusmode.shizuku.UserServiceRequest
import java.time.Instant
import java.time.ZoneId
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

enum class FocusDuration { NEXT, HOUR, MANUAL }

class ScenarioSnapshot(
    val state: ScenarioState,
    val resolution: Resolution,
    inspector: PermissionInspector,
) {
    val health by lazy { inspector.read() }
    val alarmMessage get() = state.lastResult.orEmpty()
}

class ScenarioController private constructor(context: Context) {
    private val appContext = context.applicationContext
    private val store = ScenarioStore(appContext)
    private val resolver = ScheduleResolver()
    private val rules = ZenRuleGateway(appContext)
    private val alarms = ExactAlarmScheduler(appContext)
    private val inspector = PermissionInspector(appContext)
    private val notification = StatusNotificationController(appContext)
    val shizuku = ShizukuBridge(appContext)
    val changes = MutableStateFlow(0L)
    private val systemEffectExecutor = Executors.newSingleThreadExecutor()

    @Volatile
    private var pendingSystemActionRequest: List<UserServiceRequest>? = null

    @Synchronized
    fun snapshot(): ScenarioSnapshot {
        val state = store.load()
        return ScenarioSnapshot(state, resolver.resolve(state), inspector)
    }

    fun permissionHealth(): PermissionHealth = inspector.read()

    @Synchronized
    fun reconcile(reason: String) {
        var state = store.load()
        val now = Instant.now()
        val expiredOverride = state.overrideUntilEpochMillis?.let { now.toEpochMilli() >= it } == true
        if (expiredOverride) {
            state = state.copy(
                overrideModeId = null,
                overrideUntilEpochMillis = null,
            )
        }

        val resolution = resolver.resolve(state, now, ZoneId.systemDefault())
        if (state.skipDndFor != resolution.mode?.id || expiredOverride) {
            state = state.copy(skipDndFor = null)
        }
        val dndModeId = resolution.dndModeId(state)
        val ruleResult = rules.sync(state, dndModeId)
        val alarmMessage = runCatching { alarms.schedule(resolution.nextBoundaryEpochMillis) }
            .getOrElse { "下一次调度失败：${it.javaClass.simpleName}" }
        val systemActionMessage = queueSystemActions(resolution.mode)
        val combinedResult = listOfNotNull(
            reason,
            ruleResult.message,
            alarmMessage,
            systemActionMessage,
        )
            .filter { it.isNotBlank() }
            .joinToString(" · ")

        state = state.copy(
            ruleIds = ruleResult.ruleIds,
            lastReconcileEpochMillis = now.toEpochMilli(),
            lastResult = combinedResult,
        )
        store.save(state)
        changes.value++

        runCatching { FocusWidget.update(appContext, state.modes, resolution) }
            .onFailure { android.util.Log.w("FocusMode", "Widget update failed", it) }
        runCatching { notification.update(state, resolution) }
        runCatching { ModeTileService.requestUpdate(appContext) }
    }

    private fun queueSystemActions(mode: ScenarioMode?): String? {
        val requests = buildList {
            add(UserServiceRequest(UserServiceAction.STATUS_ICON, mode?.focusIcon() ?: 0,
                text1 = mode?.name.orEmpty()))
            if (mode == null) return@buildList
            val device = mode.deviceActions
            if (device.airplaneMode == ToggleAction.OFF) {
                add(UserServiceRequest(UserServiceAction.AIRPLANE_MODE, 0))
            }
            addToggle(UserServiceAction.WIFI, device.wifi)
            addToggle(UserServiceAction.MOBILE_DATA, device.mobileData)
            device.brightnessPercent?.let {
                add(UserServiceRequest(UserServiceAction.BRIGHTNESS, it))
            }
            addToggle(UserServiceAction.POWER_SAVING, device.powerSaving)
            addToggle(UserServiceAction.LOCATION, device.location)
            addToggle(UserServiceAction.BLUETOOTH, device.bluetooth)
            addToggle(UserServiceAction.NFC, device.nfc)
            device.mediaVolumePercent?.let {
                add(UserServiceRequest(UserServiceAction.MEDIA_VOLUME, it))
            }
            ringerModeValue(device.ringerMode)?.let {
                add(UserServiceRequest(UserServiceAction.RINGER_MODE, it))
            }
            toggleValue(device.hotspot)?.let {
                add(
                    UserServiceRequest(
                        action = UserServiceAction.HOTSPOT,
                        value = it,
                        text1 = device.hotspotSsid,
                        text2 = device.hotspotPassword,
                    )
                )
            }
            when (mode.darkModePolicy) {
                DarkModePolicy.DARK -> add(UserServiceRequest(UserServiceAction.DARK_MODE, 1))
                DarkModePolicy.LIGHT -> add(UserServiceRequest(UserServiceAction.DARK_MODE, 0))
                DarkModePolicy.UNCHANGED -> Unit
            }
            if (device.airplaneMode == ToggleAction.ON) {
                add(UserServiceRequest(UserServiceAction.AIRPLANE_MODE, 1))
            }
        }

        if (pendingSystemActionRequest == requests) return null
        pendingSystemActionRequest = requests
        systemEffectExecutor.execute {
            if (pendingSystemActionRequest !== requests) return@execute
            val authorized = runCatching { shizuku.awaitAuthorization() }.getOrElse { error ->
                android.util.Log.w("FocusMode", "Shizuku unavailable", error)
                false
            }
            if (!authorized) {
                finishSystemActionRequest(requests, "设备动作未执行：需要 Shizuku 运行并授权")
                return@execute
            }
            if (pendingSystemActionRequest !== requests) return@execute
            val report = runCatching { shizuku.applyActions(requests) }.getOrElse {
                DeviceEffectReport(requests.size, requests.map { request -> request.action.label })
            }
            val message = if (report.failedCommands.isEmpty()) {
                "设备动作已同步：" + requests
                    .map { it.action.label }
                    .distinct()
                    .joinToString("、")
            } else {
                "设备动作未完成：" + report.failedCommands.distinct().joinToString("、")
            }
            finishSystemActionRequest(
                requests,
                message,
            )
        }
        return "设备动作切换已提交"
    }

    fun awaitSystemEffects() {
        runCatching {
            systemEffectExecutor.submit {}.get(35, TimeUnit.SECONDS)
        }
    }

    @Synchronized
    private fun finishSystemActionRequest(requests: List<UserServiceRequest>, message: String) {
        if (pendingSystemActionRequest !== requests) return
        pendingSystemActionRequest = null
        val state = store.load().copy(lastResult = message)
        store.save(state)
        changes.value++
        runCatching { notification.update(state, resolver.resolve(state)) }
        runCatching { ModeTileService.requestUpdate(appContext) }
    }

    @Synchronized
    fun setOverride(modeId: String, duration: FocusDuration = FocusDuration.NEXT) {
        var state = store.load()
        if (modeId != OFF_OVERRIDE && state.modes.none { it.id == modeId }) return
        val now = Instant.now()
        val until = when (duration) {
            FocusDuration.NEXT -> resolver.nextScheduleBoundary(state.modes, now, ZoneId.systemDefault())
            FocusDuration.HOUR -> now.plusSeconds(3600).toEpochMilli()
            FocusDuration.MANUAL -> null
        }
        state = state.copy(
            skipDndFor = null,
            overrideModeId = modeId,
            overrideUntilEpochMillis = until,
        )
        store.save(state)
        reconcile(if (modeId == OFF_OVERRIDE) "已手动关闭情景" else "已手动切换情景")
    }

    @Synchronized
    fun setStatusNotification(enabled: Boolean) {
        val state = store.load().copy(showStatusNotification = enabled)
        store.save(state)
        changes.value++
        notification.update(state, resolver.resolve(state))
    }

    @Synchronized
    fun toggleDndForSession() {
        val state = store.load()
        val resolution = resolver.resolve(state)
        val mode = resolution.mode?.takeIf { it.useSystemDnd } ?: return
        val updated = state.copy(skipDndFor = if (state.skipDndFor == mode.id) null else mode.id)
        val result = rules.sync(updated, resolution.dndModeId(updated))
        val saved = (if (result.success) updated else state).copy(ruleIds = result.ruleIds, lastResult = result.message)
        store.save(saved)
        changes.value++
        notification.update(saved, resolution)
    }

    @Synchronized
    fun clearOverride() {
        var state = store.load()
        state = state.copy(
            overrideModeId = null,
            overrideUntilEpochMillis = null,
        )
        store.save(state)
        reconcile("已恢复按计划运行")
    }

    @Synchronized
    fun toggleMode(modeId: String) {
        val current = resolver.resolve(store.load()).mode
        setOverride(if (current?.id == modeId) OFF_OVERRIDE else modeId)
    }

    @Synchronized
    fun cycleTile() {
        val state = store.load()
        val current = resolver.resolve(state).mode?.id ?: OFF_OVERRIDE
        val orderedModes = state.modes.map { it.id }.toSet()
        val cycle = listOf(OFF_OVERRIDE) + state.tileOrder.filter { it in orderedModes }.distinct()
        if (cycle.size == 1) return
        val currentIndex = cycle.indexOf(current)
        val next = cycle[(currentIndex + 1).mod(cycle.size)]
        setOverride(next)
    }

    @Synchronized
    fun upsertMode(mode: ScenarioMode) {
        var state = store.load()
        val cleanMode = mode.normalized().copy(
            deviceActions = mode.deviceActions.copy(
                brightnessPercent = mode.deviceActions.brightnessPercent?.coerceIn(1, 100),
                mediaVolumePercent = mode.deviceActions.mediaVolumePercent?.coerceIn(MEDIA_VOLUME_RANGE),
                hotspotSsid = mode.deviceActions.hotspotSsid.trim(),
            ),
        )
        val existingIndex = state.modes.indexOfFirst { it.id == cleanMode.id }
        val modes = if (existingIndex >= 0) {
            state.modes.toMutableList().apply { set(existingIndex, cleanMode) }
        } else {
            state.modes + cleanMode
        }
        val order = if (cleanMode.id in state.tileOrder) {
            state.tileOrder
        } else {
            state.tileOrder + cleanMode.id
        }
        state = state.copy(modes = modes, tileOrder = order)
        store.save(state)
        reconcile("情景配置已更新")
    }

    @Synchronized
    fun deleteMode(modeId: String) {
        val state = store.load()
        val mode = state.modes.firstOrNull { it.id == modeId } ?: return
        if (mode.isPreset) return
        store.save(
            state.copy(
                modes = state.modes.filterNot { it.id == modeId },
                tileOrder = state.tileOrder.filterNot { it == modeId },
                overrideModeId = state.overrideModeId.takeUnless { it == modeId },
                overrideUntilEpochMillis = state.overrideUntilEpochMillis.takeUnless {
                    state.overrideModeId == modeId
                },
            )
        )
        reconcile("情景已删除")
    }

    @Synchronized
    fun moveTileMode(modeId: String, delta: Int) {
        val state = store.load()
        val order = state.tileOrder.toMutableList()
        val from = order.indexOf(modeId)
        val to = (from + delta).coerceIn(0, order.lastIndex)
        if (from < 0 || from == to) return
        val item = order.removeAt(from)
        order.add(to, item)
        store.save(state.copy(tileOrder = order))
        changes.value++
    }

    companion object {
        @Volatile
        private var instance: ScenarioController? = null

        fun get(context: Context): ScenarioController =
            instance ?: synchronized(this) {
                instance ?: ScenarioController(context).also { instance = it }
            }
    }
}

private fun MutableList<UserServiceRequest>.addToggle(
    action: UserServiceAction,
    selection: ToggleAction,
) {
    toggleValue(selection)?.let { add(UserServiceRequest(action, it)) }
}

private fun toggleValue(selection: ToggleAction): Int? = when (selection) {
    ToggleAction.UNCHANGED -> null
    ToggleAction.ON -> 1
    ToggleAction.OFF -> 0
}

private fun ringerModeValue(selection: RingerModePolicy): Int? = when (selection) {
    RingerModePolicy.UNCHANGED -> null
    RingerModePolicy.NORMAL -> AudioManager.RINGER_MODE_NORMAL
    RingerModePolicy.VIBRATE -> AudioManager.RINGER_MODE_VIBRATE
    RingerModePolicy.SILENT -> AudioManager.RINGER_MODE_SILENT
}
