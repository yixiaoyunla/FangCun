package com.haoren.focusmode.shizuku

import com.haoren.focusmode.model.MEDIA_VOLUME_RANGE
import android.annotation.SuppressLint
import android.annotation.TargetApi
import android.content.Context
import android.content.ContextWrapper
import android.content.res.Resources
import android.media.AudioManager
import android.net.TetheringManager
import android.os.Build
import android.os.Binder
import android.os.Parcel
import com.haoren.focusmode.R
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.system.exitProcess

class FocusModeUserService() : Binder() {
    private var appContext: Context? = null
    private val packagePattern = Regex("[A-Za-z0-9_.]+")

    constructor(context: Context) : this() {
        appContext = context
    }

    override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean =
        when (code) {
            TRANSACTION_REPAIR -> {
                reply?.writeNoException()
                reply?.writeInt(repairPermissions())
                true
            }

            TRANSACTION_APPLY_ACTIONS -> {
                val result = runCatching { applyActions(data) }
                    .getOrDefault(CONNECTION_FAILED)
                reply?.writeNoException()
                reply?.writeInt(result)
                true
            }

            TRANSACTION_DESTROY -> {
                appearanceLog?.destroy()
                exitProcess(0)
            }

            else -> super.onTransact(code, data, reply, flags)
        }

    private fun repairPermissions(): Int {
        val packageName = PACKAGE_NAME
        require(packageName.matches(packagePattern))

        var failures = 0
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !run("pm", "grant", packageName, "android.permission.POST_NOTIFICATIONS")
        ) {
            failures = failures or FAILED_NOTIFICATIONS
        }
        if (!run("cmd", "appops", "set", packageName, "SCHEDULE_EXACT_ALARM", "allow")) {
            failures = failures or FAILED_EXACT_ALARM
        }
        if (!run(
                "cmd",
                "appops",
                "set",
                packageName,
                "android:access_notification_policy",
                "allow",
            )
        ) {
            failures = failures or FAILED_NOTIFICATION_POLICY
        }
        if (!run("dumpsys", "deviceidle", "whitelist", "+$packageName")) {
            failures = failures or FAILED_BATTERY_WHITELIST
        }
        return failures
    }

    private fun applyActions(data: Parcel): Int {
        val count = data.readInt()
        if (count !in 1..32) return CONNECTION_FAILED

        val requests = buildList {
            repeat(count) {
                val wireId = data.readInt()
                val action = UserServiceAction.entries.firstOrNull { it.wireId == wireId }
                    ?: return CONNECTION_FAILED
                add(
                    UserServiceRequest(
                        action = action,
                        value = data.readInt(),
                        text1 = data.readString().orEmpty(),
                        text2 = data.readString().orEmpty(),
                    )
                )
            }
        }

        var failures = 0
        requests.forEach { request ->
            if (!applyAction(request)) {
                failures = failures or (1 shl request.action.wireId)
            }
        }
        return failures
    }

    private fun applyAction(request: UserServiceRequest): Boolean {
        return when (request.action) {
            UserServiceAction.WIFI -> toggleValue(request.value)?.let(::setWifi) ?: false
            UserServiceAction.MOBILE_DATA -> toggleValue(request.value)?.let { enabled ->
                runAny(
                    arrayOf("svc", "data", if (enabled) "enable" else "disable"),
                    arrayOf("cmd", "phone", "data", if (enabled) "enable" else "disable"),
                )
            } ?: false
            UserServiceAction.BRIGHTNESS -> request.value in 1..100 && setBrightness(request.value)
            UserServiceAction.POWER_SAVING -> toggleValue(request.value)?.let { enabled ->
                setPowerSaving(enabled)
            } ?: false
            UserServiceAction.AIRPLANE_MODE ->
                toggleValue(request.value)?.let(::setAirplaneMode) ?: false
            UserServiceAction.LOCATION -> toggleValue(request.value)?.let { enabled ->
                runAny(
                    arrayOf("cmd", "location", "set-location-enabled", enabled.toString()),
                    arrayOf(
                        "settings",
                        "put",
                        "secure",
                        "location_mode",
                        if (enabled) "3" else "0",
                    ),
                )
            } ?: false
            UserServiceAction.BLUETOOTH -> toggleValue(request.value)?.let { enabled ->
                runAny(
                    arrayOf(
                        "cmd",
                        "bluetooth_manager",
                        if (enabled) "enable" else "disable",
                    ),
                    arrayOf("svc", "bluetooth", if (enabled) "enable" else "disable"),
                )
            } ?: false
            UserServiceAction.HOTSPOT -> setHotspot(
                toggleValue(request.value) ?: return false,
                request.text1,
                request.text2,
            )
            UserServiceAction.NFC -> toggleValue(request.value)?.let { enabled ->
                runAny(
                    arrayOf("cmd", "nfc", if (enabled) "enable-nfc" else "disable-nfc"),
                    arrayOf("cmd", "nfc", "set-nfc-enabled", enabled.toString()),
                    arrayOf("svc", "nfc", if (enabled) "enable" else "disable"),
                )
            } ?: false
            UserServiceAction.MEDIA_VOLUME ->
                request.value in MEDIA_VOLUME_RANGE && setMediaVolume(request.value)
            UserServiceAction.RINGER_MODE -> setRingerMode(request.value)
            UserServiceAction.DARK_MODE -> toggleValue(request.value)?.let { enabled ->
                setDarkMode(enabled)
            } ?: false
            UserServiceAction.STATUS_ICON -> runCatching { setFocusIcon(request.value, request.text1) }
                .onFailure { android.util.Log.e("FocusMode", "Status icon update failed", it) }
                .getOrDefault(false)
        }
    }

    private fun toggleValue(value: Int): Boolean? = when (value) {
        1 -> true
        0 -> false
        else -> null
    }

    private fun setWifi(enabled: Boolean): Boolean = runAny(
        arrayOf(
            "cmd",
            "wifi",
            "set-wifi-enabled",
            if (enabled) "enabled" else "disabled",
        ),
        arrayOf("svc", "wifi", if (enabled) "enable" else "disable"),
    )

    private fun setAirplaneMode(enabled: Boolean): Boolean {
        val state = enabled.toString()
        return run("cmd", "connectivity", "airplane-mode", if (enabled) "enable" else "disable") ||
            (
                run("settings", "put", "global", "airplane_mode_on", if (enabled) "1" else "0") &&
                    run(
                        "am",
                        "broadcast",
                        "-a",
                        "android.intent.action.AIRPLANE_MODE",
                        "--ez",
                        "state",
                        state,
                    )
                )
    }

    private fun setBrightness(percent: Int): Boolean {
        val resources = Resources.getSystem()
        val maximumId = resources.getIdentifier(
            "config_screenBrightnessSettingMaximum",
            "integer",
            "android",
        )
        val minimumId = resources.getIdentifier(
            "config_screenBrightnessSettingMinimum",
            "integer",
            "android",
        )
        val maximum = maximumId.takeIf { it != 0 }?.let(resources::getInteger) ?: 255
        val minimum = minimumId.takeIf { it != 0 }?.let(resources::getInteger) ?: 1
        val value = ((maximum - minimum) * percent / 100 + minimum).coerceIn(minimum, maximum)
        return run("settings", "put", "system", "screen_brightness_mode", "0") &&
            run("settings", "put", "system", "screen_brightness", value.toString())
    }

    private fun setPowerSaving(enabled: Boolean): Boolean {
        val target = if (enabled) "1" else "0"
        return run("cmd", "power", "set-mode", target) &&
            runForOutput("settings", "get", "global", "low_power")?.trim() == target
    }

    private fun setHotspot(enabled: Boolean, ssid: String, password: String): Boolean {
        if (Build.VERSION.SDK_INT >= 36) return setHotspotWithTetheringManager(enabled)
        if (!enabled) return run("cmd", "wifi", "stop-softap")
        if (!validHotspotCredentials(ssid, password)) return false
        return run("cmd", "wifi", "start-softap", ssid, password)
    }

    @TargetApi(36)
    private fun setHotspotWithTetheringManager(enabled: Boolean): Boolean {
        val manager = shellTetheringManager() ?: return false
        val request = TetheringManager.TetheringRequest.Builder(
            TetheringManager.TETHERING_WIFI,
        ).build()
        val succeeded = AtomicBoolean(false)
        val completed = CountDownLatch(1)
        val executor = Executors.newSingleThreadExecutor()
        val callSucceeded = runCatching {
            if (enabled) {
                manager.startTethering(
                    request,
                    executor,
                    object : TetheringManager.StartTetheringCallback {
                        override fun onTetheringStarted() {
                            succeeded.set(true)
                            completed.countDown()
                        }

                        override fun onTetheringFailed(errorCode: Int) {
                            if (errorCode == TetheringManager.TETHER_ERROR_DUPLICATE_REQUEST) {
                                succeeded.set(true)
                            }
                            completed.countDown()
                        }
                    },
                )
            } else {
                manager.stopTethering(
                    request,
                    executor,
                    object : TetheringManager.StopTetheringCallback {
                        override fun onStopTetheringSucceeded() {
                            succeeded.set(true)
                            completed.countDown()
                        }

                        override fun onStopTetheringFailed(errorCode: Int) {
                            if (errorCode == TetheringManager.TETHER_ERROR_UNKNOWN_REQUEST) {
                                succeeded.set(true)
                            }
                            completed.countDown()
                        }
                    },
                )
            }
        }.isSuccess
        val result = callSucceeded && completed.await(15, TimeUnit.SECONDS) && succeeded.get()
        executor.shutdownNow()
        return result
    }

    @SuppressLint("BlockedPrivateApi")
    @TargetApi(36)
    private fun shellTetheringManager(): TetheringManager? {
        val context = appContext ?: return null
        val manager = context.getSystemService(TetheringManager::class.java) ?: return null
        val shellContext = object : ContextWrapper(context) {
            override fun getOpPackageName(): String = "com.android.shell"
        }
        // This service runs as shell; swap only the caller context used by TetheringManager.
        return runCatching {
            TetheringManager::class.java
                .getDeclaredField("mContext")
                .apply { isAccessible = true }
                .set(manager, shellContext)
            manager
        }.getOrNull()
    }

    private fun validHotspotCredentials(ssid: String, password: String): Boolean =
        ssid.isNotBlank() &&
            ssid.toByteArray().size <= 32 &&
            ssid.none(Char::isISOControl) &&
            password.length in 8..63 &&
            password.all { it.code in 32..126 }

    private fun setMediaVolume(percent: Int): Boolean {
        val audioManager = appContext?.getSystemService(AudioManager::class.java)
        val maximum = audioManager?.getStreamMaxVolume(AudioManager.STREAM_MUSIC) ?: 15
        val index = ((percent * maximum + 50) / 100).coerceIn(0, maximum)
        if (run(
                "cmd",
                "audio",
                "set-volume",
                AudioManager.STREAM_MUSIC.toString(),
                index.toString(),
            )
        ) {
            return true
        }
        if (audioManager != null) {
            if (runCatching {
                    audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, index, 0)
                    true
                }.getOrDefault(false)
            ) {
                return true
            }
        }
        return run(
            "cmd",
            "media_session",
            "volume",
            "--stream",
            AudioManager.STREAM_MUSIC.toString(),
            "--set",
            index.toString(),
        )
    }

    private fun setRingerMode(mode: Int): Boolean {
        if (mode !in AudioManager.RINGER_MODE_SILENT..AudioManager.RINGER_MODE_NORMAL) return false
        val modeName = when (mode) {
            AudioManager.RINGER_MODE_SILENT -> "SILENT"
            AudioManager.RINGER_MODE_VIBRATE -> "VIBRATE"
            AudioManager.RINGER_MODE_NORMAL -> "NORMAL"
            else -> return false
        }
        if (run("cmd", "audio", "set-ringer-mode", modeName)) return true
        val audioManager = appContext?.getSystemService(AudioManager::class.java) ?: return false
        return runCatching {
            audioManager.ringerMode = mode
            true
        }.getOrDefault(false)
    }

    private var appearanceLog: Process? = null
    private var statusIcon = 0
    private var statusName = ""
    private var darkIcons = false

    @Synchronized
    private fun setFocusIcon(icon: Int, name: String): Boolean {
        statusIcon = icon
        statusName = name
        if (icon == 0) {
            appearanceLog?.destroy()
            appearanceLog = null
        } else if (appearanceLog?.isAlive != true && Build.MANUFACTURER.equals("Xiaomi", true)) {
            try {
                val log = ProcessBuilder(
                    "logcat", "-b", "system", "--uid=1000", "-v", "raw", "-T", "1",
                    "-e", "^on system bar attributes changed displayId=0 ", "-s", "WmSystemUiDebug:D",
                ).start()
                appearanceLog = log
                val initial = runForOutput("dumpsys", "window", "displays")
                    ?.substringAfter("mLastStatusBarAppearanceRegions=", "")
                    ?.substringBefore("mLastLetterboxDetails=")
                darkIcons = initial?.let(::useDarkStatusIcons) == true
                Thread({ followAppearance(log) }, "focus-status-color").start()
            } catch (error: java.io.IOException) {
                android.util.Log.w("FocusMode", "Status bar events unavailable", error)
            }
        }
        return publishIcon()
    }

    private fun followAppearance(log: Process) {
        try {
            log.inputStream.bufferedReader().useLines { events ->
                events.forEach { line ->
                    val regions = line.substringAfter("appearanceRegions=[", "").substringBefore("] navbar")
                    val dark = useDarkStatusIcons(regions)
                    synchronized(this) {
                        if (appearanceLog !== log) return
                        if (dark != darkIcons) {
                            darkIcons = dark
                            publishIcon()
                        }
                    }
                }
            }
        } catch (error: java.io.IOException) {
            if (log.isAlive) android.util.Log.w("FocusMode", "Status event stream failed", error)
        } finally {
            log.destroy()
        }
    }

    private fun publishIcon(): Boolean {
        val icon = if (!darkIcons) statusIcon else when (statusIcon) {
            R.drawable.ic_work -> R.drawable.status_ic_work
            R.drawable.ic_sleep -> R.drawable.status_ic_sleep
            R.drawable.ic_focus -> R.drawable.status_ic_focus
            R.drawable.ic_meeting -> R.drawable.status_ic_meeting
            R.drawable.ic_driving -> R.drawable.status_ic_driving
            R.drawable.ic_fitness -> R.drawable.status_ic_fitness
            R.drawable.ic_reading -> R.drawable.status_ic_reading
            R.drawable.ic_media -> R.drawable.status_ic_media
            R.drawable.ic_gaming -> R.drawable.status_ic_gaming
            R.drawable.ic_leisure -> R.drawable.status_ic_leisure
            R.drawable.ic_notification -> R.drawable.status_ic_notification
            else -> statusIcon
        }
        val name = statusName
        val slot = "haoren_focus"
        return try {
            val binder = Class.forName("android.os.ServiceManager")
                .getMethod("getService", String::class.java).invoke(null, "statusbar")
            val api = Class.forName("com.android.internal.statusbar.IStatusBarService")
            val service = Class.forName(api.name + "\$Stub")
                .getMethod("asInterface", android.os.IBinder::class.java).invoke(null, binder)
            if (icon == 0) {
                api.getMethod("removeIcon", String::class.java).invoke(service, slot)
            } else {
                api.getMethod("setIcon", String::class.java, String::class.java,
                    Integer.TYPE, Integer.TYPE, String::class.java)
                    .invoke(service, slot, PACKAGE_NAME, icon, 0, name.take(64))
            }
            true
        } catch (error: ReflectiveOperationException) {
            android.util.Log.w("FocusMode", "System status slot unavailable", error)
            false
        }
    }

    private fun setDarkMode(enabled: Boolean): Boolean {
        val target = if (enabled) "yes" else "no"
        val qualifier = if (enabled) "-night-" else "-notnight-"
        repeat(2) {
            if (Build.MANUFACTURER.equals("Xiaomi", ignoreCase = true)) {
                run("settings", "put", "system", "dark_mode_enable", if (enabled) "1" else "0")
            }
            run("cmd", "uimode", "night", target)
            Thread.sleep(350)
            val config = runForOutput("am", "get-config")?.lineSequence()
                ?.firstOrNull { it.startsWith("config:") }
            if (config?.contains(qualifier) == true) return true
        }
        return false
    }

    private fun runAny(vararg commands: Array<String>): Boolean =
        commands.any { run(*it) }

    private fun run(vararg command: String): Boolean = runForOutput(*command) != null

    private fun runForOutput(vararg command: String): String? = runCatching {
        val process = ProcessBuilder(*command)
            .redirectErrorStream(true)
            .start()
        val output = process.inputStream.use { it.readBytes() }.decodeToString()
        val exited = process.waitFor(10, TimeUnit.SECONDS)
        if (!exited) {
            process.destroy()
            null
        } else if (process.exitValue() == 0) {
            output
        } else {
            null
        }
    }.getOrNull()

    companion object {
        const val FAILED_NOTIFICATIONS = 1
        const val FAILED_EXACT_ALARM = 2
        const val FAILED_NOTIFICATION_POLICY = 4
        const val FAILED_BATTERY_WHITELIST = 8
        const val CONNECTION_FAILED = -1
        const val TRANSACTION_REPAIR = 1
        const val TRANSACTION_APPLY_ACTIONS = 2
        const val TRANSACTION_DESTROY = 16777115
        const val PACKAGE_NAME = "com.haoren.focusmode"
    }
}
