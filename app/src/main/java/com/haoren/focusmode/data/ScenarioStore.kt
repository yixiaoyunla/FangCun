package com.haoren.focusmode.data

import com.haoren.focusmode.model.MEDIA_VOLUME_RANGE
import android.content.Context
import com.haoren.focusmode.model.DarkModePolicy
import com.haoren.focusmode.model.DeviceActions
import com.haoren.focusmode.model.RingerModePolicy
import com.haoren.focusmode.model.STATE_SCHEMA_VERSION
import com.haoren.focusmode.model.ScenarioMode
import com.haoren.focusmode.model.ScenarioState
import com.haoren.focusmode.model.SoundPolicy
import com.haoren.focusmode.model.ToggleAction
import com.haoren.focusmode.model.WeeklySchedule
import com.haoren.focusmode.model.defaultState
import com.haoren.focusmode.model.withMissingPresets
import java.time.DayOfWeek
import org.json.JSONArray
import org.json.JSONObject

class ScenarioStore(context: Context) {
    private val preferences = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val backup = android.util.AtomicFile(context.noBackupFilesDir.resolve("scenario-last-good.json"))
    private val source = context.applicationInfo.dataDir.let { java.io.File(it, "shared_prefs/$PREFS_NAME.xml") }

    @Synchronized
    fun load(): ScenarioState {
        val raw = preferences.getString(KEY_STATE, null)
        if (raw == null && !backup.baseFile.exists() && !source.exists()) {
            return defaultState().also(::save)
        }
        val state = try {
            decode(JSONObject(requireNotNull(raw))).normalized()
        } catch (error: Exception) {
            android.util.Log.e("FocusMode", "Invalid state, reading private backup", error)
            check(backup.baseFile.exists()) { "配置不可读，已保留原文件" }
            decode(JSONObject(backup.readFully().decodeToString())).normalized()
        }
        return state.withMissingPresets().also { migrated ->
            if (migrated != state || !backup.baseFile.exists()) save(migrated)
        }
    }

    @Synchronized
    fun save(state: ScenarioState) {
        val raw = encode(state).toString()
        val stream = backup.startWrite()
        try {
            stream.write(raw.toByteArray())
            backup.finishWrite(stream)
        } catch (error: java.io.IOException) {
            backup.failWrite(stream)
            throw error
        }
        check(preferences.edit().putString(KEY_STATE, raw).commit()) { "配置保存失败" }
    }

    private fun decode(json: JSONObject): ScenarioState {
        val storedSchemaVersion = json.optInt("schemaVersion", 0)
        require(storedSchemaVersion in 1..STATE_SCHEMA_VERSION) { "不支持的配置版本" }

        val modeArray = json.getJSONArray("modes")
        val modes = buildList {
            for (index in 0 until modeArray.length()) {
                val item = modeArray.getJSONObject(index)
                val id = item.getString("id")
                val scheduleJson = item.optJSONObject("schedule")
                val schedule = scheduleJson?.let(::decodeSchedule)
                add(
                    ScenarioMode(
                        id = id,
                        name = item.getString("name"),
                        scheduleEnabled = item.optBoolean("scheduleEnabled", true),
                        schedule = schedule,
                        priority = item.optInt("priority", 100),
                        policy = item.optJSONObject("policy")?.let(::decodePolicy) ?: SoundPolicy(),
                        useSystemDnd = if (storedSchemaVersion < 2 && id == "work") {
                            false
                        } else {
                            item.optBoolean("useSystemDnd", true)
                        },
                        darkModePolicy = runCatching {
                            DarkModePolicy.valueOf(
                                item.optString(
                                    "darkModePolicy",
                                    DarkModePolicy.UNCHANGED.name,
                                )
                            )
                        }.getOrDefault(DarkModePolicy.UNCHANGED),
                        deviceActions = item.optJSONObject("deviceActions")?.let(::decodeDeviceActions)
                            ?: DeviceActions(),
                        useNightEffects = item.optBoolean("useNightEffects", false),
                        isPreset = item.optBoolean("isPreset", false),
                    )
                )
            }
        }

        val ruleIds = buildMap {
            val rules = json.optJSONObject("ruleIds") ?: JSONObject()
            rules.keys().forEach { key -> put(key, rules.getString(key)) }
        }
        val tileOrder = json.optJSONArray("tileOrder").let { array ->
            buildList {
                if (array != null) {
                    for (index in 0 until array.length()) add(array.getString(index))
                }
            }
        }

        return ScenarioState(
            modes = modes,
            ruleIds = ruleIds,
            tileOrder = tileOrder,
            showStatusNotification = !json.has("showStatusNotification") || json.getBoolean("showStatusNotification"),
            skipDndFor = json.optString("skipDndFor").takeIf { it.isNotBlank() && !json.isNull("skipDndFor") },
            overrideModeId = json.optString("overrideModeId").takeIf { it.isNotBlank() && !json.isNull("overrideModeId") },
            overrideUntilEpochMillis = if (json.isNull("overrideUntilEpochMillis")) {
                null
            } else {
                json.optLong("overrideUntilEpochMillis")
            },
            lastReconcileEpochMillis = if (json.isNull("lastReconcileEpochMillis")) {
                null
            } else {
                json.optLong("lastReconcileEpochMillis")
            },
            lastResult = json.optString("lastResult").takeIf { it.isNotBlank() },
        )
    }

    private fun decodeSchedule(json: JSONObject): WeeklySchedule {
        val days = buildSet {
            val array = json.optJSONArray("days") ?: JSONArray()
            for (index in 0 until array.length()) {
                add(DayOfWeek.valueOf(array.getString(index)))
            }
        }
        return WeeklySchedule(
            days = days,
            startMinute = json.optInt("startMinute", 9 * 60),
            endMinute = json.optInt("endMinute", 18 * 60),
            leadMinutes = json.optInt("leadMinutes", 0),
        )
    }

    private fun decodePolicy(json: JSONObject) = SoundPolicy(
        allowAlarms = json.optBoolean("allowAlarms", true),
        allowMedia = json.optBoolean("allowMedia", true),
        allowCalls = json.optBoolean("allowCalls", true),
        allowRepeatCallers = json.optBoolean("allowRepeatCallers", true),
        allowMessages = json.optBoolean("allowMessages", false),
    )

    private fun decodeDeviceActions(json: JSONObject) = DeviceActions(
        wifi = decodeToggle(json, "wifi"),
        mobileData = decodeToggle(json, "mobileData"),
        brightnessPercent = decodeOptionalPercent(json, "brightnessPercent", 1..100),
        powerSaving = decodeToggle(json, "powerSaving"),
        airplaneMode = decodeToggle(json, "airplaneMode"),
        location = decodeToggle(json, "location"),
        bluetooth = decodeToggle(json, "bluetooth"),
        hotspot = decodeToggle(json, "hotspot"),
        hotspotSsid = json.optString("hotspotSsid"),
        hotspotPassword = json.optString("hotspotPassword"),
        nfc = decodeToggle(json, "nfc"),
        mediaVolumePercent = decodeOptionalPercent(json, "mediaVolumePercent", MEDIA_VOLUME_RANGE),
        ringerMode = runCatching {
            RingerModePolicy.valueOf(
                json.optString("ringerMode", RingerModePolicy.UNCHANGED.name)
            )
        }.getOrDefault(RingerModePolicy.UNCHANGED),
    )

    private fun decodeToggle(json: JSONObject, key: String): ToggleAction =
        runCatching { ToggleAction.valueOf(json.optString(key, ToggleAction.UNCHANGED.name)) }
            .getOrDefault(ToggleAction.UNCHANGED)

    private fun decodeOptionalPercent(json: JSONObject, key: String, range: IntRange): Int? =
        if (json.isNull(key)) null else json.getInt(key).takeIf { it in range }

    private fun encode(state: ScenarioState) = JSONObject().apply {
        put("schemaVersion", STATE_SCHEMA_VERSION)
        put("modes", JSONArray().apply {
            state.modes.forEach { mode ->
                put(JSONObject().apply {
                    put("id", mode.id)
                    put("name", mode.name)
                    put("scheduleEnabled", mode.scheduleEnabled)
                    put("schedule", mode.schedule?.let(::encodeSchedule) ?: JSONObject.NULL)
                    put("priority", mode.priority)
                    put("policy", encodePolicy(mode.policy))
                    put("useSystemDnd", mode.useSystemDnd)
                    put("darkModePolicy", mode.darkModePolicy.name)
                    put("deviceActions", encodeDeviceActions(mode.deviceActions))
                    put("useNightEffects", mode.useNightEffects)
                    put("isPreset", mode.isPreset)
                })
            }
        })
        put("ruleIds", JSONObject().apply {
            state.ruleIds.forEach { (modeId, ruleId) -> put(modeId, ruleId) }
        })
        put("tileOrder", JSONArray(state.tileOrder))
        put("showStatusNotification", state.showStatusNotification)
        put("skipDndFor", state.skipDndFor)
        put("overrideModeId", state.overrideModeId ?: JSONObject.NULL)
        put("overrideUntilEpochMillis", state.overrideUntilEpochMillis ?: JSONObject.NULL)
        put("lastReconcileEpochMillis", state.lastReconcileEpochMillis ?: JSONObject.NULL)
        put("lastResult", state.lastResult ?: JSONObject.NULL)
    }

    private fun encodeSchedule(schedule: WeeklySchedule) = JSONObject().apply {
        put("days", JSONArray(schedule.days.map { it.name }))
        put("startMinute", schedule.startMinute)
        put("endMinute", schedule.endMinute)
        put("leadMinutes", schedule.leadMinutes)
    }

    private fun encodePolicy(policy: SoundPolicy) = JSONObject().apply {
        put("allowAlarms", policy.allowAlarms)
        put("allowMedia", policy.allowMedia)
        put("allowCalls", policy.allowCalls)
        put("allowRepeatCallers", policy.allowRepeatCallers)
        put("allowMessages", policy.allowMessages)
    }

    private fun encodeDeviceActions(actions: DeviceActions) = JSONObject().apply {
        put("wifi", actions.wifi.name)
        put("mobileData", actions.mobileData.name)
        put("brightnessPercent", actions.brightnessPercent ?: JSONObject.NULL)
        put("powerSaving", actions.powerSaving.name)
        put("airplaneMode", actions.airplaneMode.name)
        put("location", actions.location.name)
        put("bluetooth", actions.bluetooth.name)
        put("hotspot", actions.hotspot.name)
        put("hotspotSsid", actions.hotspotSsid)
        put("hotspotPassword", actions.hotspotPassword)
        put("nfc", actions.nfc.name)
        put("mediaVolumePercent", actions.mediaVolumePercent ?: JSONObject.NULL)
        put("ringerMode", actions.ringerMode.name)
    }

    private fun ScenarioState.normalized(): ScenarioState {
        val cleanModes = modes
            .distinctBy { it.id }
            .map(ScenarioMode::normalized)
        require(cleanModes.isNotEmpty()) { "情景列表为空" }

        val ids = cleanModes.map { it.id }.toSet()
        val cleanOrder = tileOrder.filter { it in ids }.distinct() +
            cleanModes.map { it.id }.filter { it !in tileOrder }
        val validOverride = overrideModeId?.takeIf { it == com.haoren.focusmode.model.OFF_OVERRIDE || it in ids }

        return copy(
            modes = cleanModes,
            tileOrder = cleanOrder,
            overrideModeId = validOverride,
            overrideUntilEpochMillis = overrideUntilEpochMillis.takeIf { validOverride != null },
        )
    }

    private companion object {
        const val PREFS_NAME = "scenario_state_v1"
        const val KEY_STATE = "state"
    }
}
