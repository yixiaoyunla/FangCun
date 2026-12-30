package com.haoren.focusmode.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ScenarioModelsTest {
    @Test
    fun `normalization bounds schedule and preserves manual modes`() {
        val mode = ScenarioMode("test", "  Test  ", priority = 1001,
            schedule = WeeklySchedule(startMinute = -1, endMinute = 1440, leadMinutes = 241))
        val clean = mode.normalized()
        assertEquals("Test", clean.name)
        assertEquals(1000, clean.priority)
        assertEquals(WeeklySchedule(startMinute = 0, endMinute = 1439, leadMinutes = 240), clean.schedule)
        assertEquals(clean, clean.normalized())
        assertNull(mode.copy(schedule = null).normalized().schedule)
    }

    @Test
    fun `zero media volume is mute and null leaves volume unchanged`() {
        assertEquals(0, DeviceActions(mediaVolumePercent = 0).mediaVolumePercent?.coerceIn(MEDIA_VOLUME_RANGE))
        assertNull(DeviceActions().mediaVolumePercent)
        assertFalse(-1 in MEDIA_VOLUME_RANGE)
        assertTrue(100 in MEDIA_VOLUME_RANGE)
        assertFalse(101 in MEDIA_VOLUME_RANGE)
    }

    @Test
    fun `work leaves dnd off while sleep has distinct dark mode actions`() {
        val modes = defaultModes().associateBy { it.id }

        assertFalse(modes.getValue("work").useSystemDnd)
        assertTrue(modes.getValue("sleep").useSystemDnd)
        assertEquals(DarkModePolicy.LIGHT, modes.getValue("work").darkModePolicy)
        assertEquals(DarkModePolicy.DARK, modes.getValue("sleep").darkModePolicy)
    }

    @Test
    fun `default modes include the expanded manual presets`() {
        val modes = defaultModes()

        assertEquals(
            listOf(
                "work",
                "sleep",
                "preset_focus",
                "preset_meeting",
                "preset_driving",
                "preset_fitness",
                "preset_reading",
                "preset_media",
                "preset_gaming",
                "preset_leisure",
            ),
            modes.map { it.id },
        )
        val addedPresets = modes.filter { it.id.startsWith("preset_") }
        assertEquals(8, addedPresets.size)
        assertTrue(addedPresets.all { it.isPreset })
        assertTrue(addedPresets.all { !it.scheduleEnabled && it.schedule == null })
    }

    @Test
    fun `focus preset combines quiet alerts with reduced light and media volume`() {
        val focus = defaultModes().single { it.id == "preset_focus" }

        assertTrue(focus.useSystemDnd)
        assertTrue(focus.policy.allowAlarms)
        assertFalse(focus.policy.allowMedia)
        assertFalse(focus.policy.allowCalls)
        assertTrue(focus.policy.allowRepeatCallers)
        assertEquals(50, focus.deviceActions.brightnessPercent)
        assertEquals(20, focus.deviceActions.mediaVolumePercent)
        assertEquals(RingerModePolicy.VIBRATE, focus.deviceActions.ringerMode)
    }

    @Test
    fun `missing presets are appended without replacing existing configuration`() {
        val existingWork = ScenarioMode(
            id = "work",
            name = "我的工作",
            scheduleEnabled = false,
            schedule = null,
            priority = 777,
            isPreset = true,
        )
        val custom = ScenarioMode(id = "custom_walk", name = "散步")
        val legacy = ScenarioState(
            modes = listOf(existingWork, custom),
            tileOrder = listOf("custom_walk", "work"),
        )

        val migrated = legacy.withMissingPresets()

        assertEquals(11, migrated.modes.size)
        assertEquals("我的工作", migrated.modes.first { it.id == "work" }.name)
        assertEquals(777, migrated.modes.first { it.id == "work" }.priority)
        assertEquals(listOf("custom_walk", "work"), migrated.tileOrder.take(2))
        assertEquals(migrated.modes.map { it.id }.toSet(), migrated.tileOrder.toSet())
        assertEquals(migrated, migrated.withMissingPresets())
    }

    @Test
    fun `device actions start unchanged and do not force numeric controls`() {
        val actions = DeviceActions()

        assertEquals(ToggleAction.UNCHANGED, actions.wifi)
        assertEquals(ToggleAction.UNCHANGED, actions.hotspot)
        assertEquals(RingerModePolicy.UNCHANGED, actions.ringerMode)
        assertNull(actions.brightnessPercent)
        assertNull(actions.mediaVolumePercent)
    }
}
