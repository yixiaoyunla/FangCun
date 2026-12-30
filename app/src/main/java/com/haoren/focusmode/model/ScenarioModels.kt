package com.haoren.focusmode.model

import java.time.DayOfWeek

const val OFF_OVERRIDE = "__off__"
const val STATE_SCHEMA_VERSION = 2
val MEDIA_VOLUME_RANGE = 0..100

data class WeeklySchedule(
    val days: Set<DayOfWeek> = setOf(
        DayOfWeek.MONDAY,
        DayOfWeek.TUESDAY,
        DayOfWeek.WEDNESDAY,
        DayOfWeek.THURSDAY,
        DayOfWeek.FRIDAY,
    ),
    val startMinute: Int = 9 * 60,
    val endMinute: Int = 18 * 60,
    val leadMinutes: Int = 0,
)

data class SoundPolicy(
    val allowAlarms: Boolean = true,
    val allowMedia: Boolean = true,
    val allowCalls: Boolean = true,
    val allowRepeatCallers: Boolean = true,
    val allowMessages: Boolean = false,
)

enum class DarkModePolicy {
    UNCHANGED,
    LIGHT,
    DARK,
}

enum class ToggleAction {
    UNCHANGED,
    ON,
    OFF,
}

enum class RingerModePolicy {
    UNCHANGED,
    NORMAL,
    VIBRATE,
    SILENT,
}

data class DeviceActions(
    val wifi: ToggleAction = ToggleAction.UNCHANGED,
    val mobileData: ToggleAction = ToggleAction.UNCHANGED,
    val brightnessPercent: Int? = null,
    val powerSaving: ToggleAction = ToggleAction.UNCHANGED,
    val airplaneMode: ToggleAction = ToggleAction.UNCHANGED,
    val location: ToggleAction = ToggleAction.UNCHANGED,
    val bluetooth: ToggleAction = ToggleAction.UNCHANGED,
    val hotspot: ToggleAction = ToggleAction.UNCHANGED,
    val hotspotSsid: String = "",
    val hotspotPassword: String = "",
    val nfc: ToggleAction = ToggleAction.UNCHANGED,
    val mediaVolumePercent: Int? = null,
    val ringerMode: RingerModePolicy = RingerModePolicy.UNCHANGED,
)

data class ScenarioMode(
    val id: String,
    val name: String,
    val scheduleEnabled: Boolean = true,
    val schedule: WeeklySchedule? = WeeklySchedule(),
    val priority: Int = 100,
    val policy: SoundPolicy = SoundPolicy(),
    val useSystemDnd: Boolean = true,
    val darkModePolicy: DarkModePolicy = DarkModePolicy.UNCHANGED,
    val deviceActions: DeviceActions = DeviceActions(),
    val useNightEffects: Boolean = false,
    val isPreset: Boolean = false,
) {
    fun normalized() = copy(
        name = name.trim().ifBlank { "未命名情景" },
        priority = priority.coerceIn(0, 1000),
        schedule = schedule?.copy(
            startMinute = schedule.startMinute.coerceIn(0, 1439),
            endMinute = schedule.endMinute.coerceIn(0, 1439),
            leadMinutes = schedule.leadMinutes.coerceIn(0, 240),
        ),
    )
}

data class ScenarioState(
    val modes: List<ScenarioMode>,
    val ruleIds: Map<String, String> = emptyMap(),
    val tileOrder: List<String>,
    val showStatusNotification: Boolean = true,
    val skipDndFor: String? = null,
    val overrideModeId: String? = null,
    val overrideUntilEpochMillis: Long? = null,
    val lastReconcileEpochMillis: Long? = null,
    val lastResult: String? = null,
)

fun defaultModes(): List<ScenarioMode> = listOf(
    ScenarioMode(
        id = "work",
        name = "工作",
        schedule = WeeklySchedule(
            startMinute = 9 * 60,
            endMinute = 18 * 60,
        ),
        priority = 100,
        policy = SoundPolicy(
            allowAlarms = true,
            allowMedia = false,
            allowCalls = true,
            allowRepeatCallers = true,
            allowMessages = false,
        ),
        useSystemDnd = false,
        darkModePolicy = DarkModePolicy.LIGHT,
        isPreset = true,
    ),
    ScenarioMode(
        id = "sleep",
        name = "睡眠",
        schedule = WeeklySchedule(
            days = DayOfWeek.entries.toSet(),
            startMinute = 23 * 60,
            endMinute = 7 * 60,
            leadMinutes = 15,
        ),
        priority = 110,
        policy = SoundPolicy(
            allowAlarms = true,
            allowMedia = false,
            allowCalls = false,
            allowRepeatCallers = true,
            allowMessages = false,
        ),
        darkModePolicy = DarkModePolicy.DARK,
        useNightEffects = true,
        isPreset = true,
    ),
    ScenarioMode(
        id = "preset_focus",
        name = "专注",
        scheduleEnabled = false,
        schedule = null,
        priority = 105,
        policy = SoundPolicy(
            allowAlarms = true,
            allowMedia = false,
            allowCalls = false,
            allowRepeatCallers = true,
            allowMessages = false,
        ),
        deviceActions = DeviceActions(
            brightnessPercent = 50,
            mediaVolumePercent = 20,
            ringerMode = RingerModePolicy.VIBRATE,
        ),
        isPreset = true,
    ),
    ScenarioMode(
        id = "preset_meeting",
        name = "会议",
        scheduleEnabled = false,
        schedule = null,
        priority = 108,
        policy = SoundPolicy(
            allowAlarms = true,
            allowMedia = false,
            allowCalls = false,
            allowRepeatCallers = true,
            allowMessages = false,
        ),
        deviceActions = DeviceActions(
            ringerMode = RingerModePolicy.VIBRATE,
        ),
        isPreset = true,
    ),
    ScenarioMode(
        id = "preset_driving",
        name = "驾驶",
        scheduleEnabled = false,
        schedule = null,
        priority = 108,
        policy = SoundPolicy(
            allowAlarms = true,
            allowMedia = true,
            allowCalls = true,
            allowRepeatCallers = true,
            allowMessages = false,
        ),
        deviceActions = DeviceActions(
            mediaVolumePercent = 60,
            powerSaving = ToggleAction.OFF,
            location = ToggleAction.ON,
            bluetooth = ToggleAction.ON,
        ),
        isPreset = true,
    ),
    ScenarioMode(
        id = "preset_fitness",
        name = "运动",
        scheduleEnabled = false,
        schedule = null,
        priority = 100,
        policy = SoundPolicy(
            allowAlarms = true,
            allowMedia = true,
            allowCalls = false,
            allowRepeatCallers = true,
            allowMessages = false,
        ),
        deviceActions = DeviceActions(
            brightnessPercent = 65,
            powerSaving = ToggleAction.OFF,
            location = ToggleAction.ON,
            bluetooth = ToggleAction.ON,
            mediaVolumePercent = 70,
        ),
        isPreset = true,
    ),
    ScenarioMode(
        id = "preset_reading",
        name = "阅读",
        scheduleEnabled = false,
        schedule = null,
        priority = 100,
        policy = SoundPolicy(
            allowAlarms = true,
            allowMedia = false,
            allowCalls = false,
            allowRepeatCallers = true,
            allowMessages = false,
        ),
        darkModePolicy = DarkModePolicy.DARK,
        deviceActions = DeviceActions(
            brightnessPercent = 35,
            mediaVolumePercent = 15,
            ringerMode = RingerModePolicy.VIBRATE,
        ),
        isPreset = true,
    ),
    ScenarioMode(
        id = "preset_media",
        name = "影音",
        scheduleEnabled = false,
        schedule = null,
        priority = 95,
        policy = SoundPolicy(
            allowAlarms = true,
            allowMedia = true,
            allowCalls = false,
            allowRepeatCallers = true,
            allowMessages = false,
        ),
        darkModePolicy = DarkModePolicy.DARK,
        deviceActions = DeviceActions(
            brightnessPercent = 70,
            mediaVolumePercent = 70,
            ringerMode = RingerModePolicy.VIBRATE,
        ),
        isPreset = true,
    ),
    ScenarioMode(
        id = "preset_gaming",
        name = "游戏",
        scheduleEnabled = false,
        schedule = null,
        priority = 95,
        policy = SoundPolicy(
            allowAlarms = true,
            allowMedia = true,
            allowCalls = false,
            allowRepeatCallers = true,
            allowMessages = false,
        ),
        darkModePolicy = DarkModePolicy.DARK,
        deviceActions = DeviceActions(
            brightnessPercent = 70,
            powerSaving = ToggleAction.OFF,
            mediaVolumePercent = 80,
            ringerMode = RingerModePolicy.VIBRATE,
        ),
        isPreset = true,
    ),
    ScenarioMode(
        id = "preset_leisure",
        name = "休息",
        scheduleEnabled = false,
        schedule = null,
        priority = 90,
        policy = SoundPolicy(
            allowAlarms = true,
            allowMedia = true,
            allowCalls = false,
            allowRepeatCallers = true,
            allowMessages = false,
        ),
        darkModePolicy = DarkModePolicy.DARK,
        deviceActions = DeviceActions(
            brightnessPercent = 40,
            mediaVolumePercent = 35,
            ringerMode = RingerModePolicy.VIBRATE,
        ),
        isPreset = true,
    ),
)

fun defaultState(): ScenarioState {
    val modes = defaultModes()
    return ScenarioState(
        modes = modes,
        tileOrder = modes.map { it.id },
    )
}

fun ScenarioState.withMissingPresets(): ScenarioState {
    val existingIds = modes.map { it.id }.toSet()
    val missing = defaultModes().filter { it.id !in existingIds }
    if (missing.isEmpty()) return this

    val missingIds = missing.map { it.id }
    return copy(
        modes = modes + missing,
        tileOrder = (tileOrder + missingIds).distinct(),
    )
}
