package com.haoren.focusmode.domain

import com.haoren.focusmode.model.OFF_OVERRIDE
import com.haoren.focusmode.model.ScenarioMode
import com.haoren.focusmode.model.ScenarioState
import com.haoren.focusmode.model.WeeklySchedule
import java.time.DayOfWeek
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ScheduleResolverTest {
    private val resolver = ScheduleResolver()
    private val zone = ZoneId.of("Asia/Shanghai")

    @Test
    fun `weekday schedule activates between start and end`() {
        val state = state(work())
        val active = resolver.resolve(state, at("2025-01-06T10:00"), zone)
        val finished = resolver.resolve(state, at("2025-01-06T18:01"), zone)

        assertEquals("work", active.mode?.id)
        assertEquals(ActivationSource.SCHEDULE, active.source)
        assertNull(finished.mode)
    }

    @Test
    fun `overnight schedule belongs to the day on which it started`() {
        val schedule = WeeklySchedule(
            days = setOf(DayOfWeek.FRIDAY),
            startMinute = 22 * 60,
            endMinute = 6 * 60,
        )
        val state = state(ScenarioMode("night", "Night", schedule = schedule))

        val resolution = resolver.resolve(state, at("2025-01-11T01:00"), zone)

        assertEquals("night", resolution.mode?.id)
    }

    @Test
    fun `lead time moves the start into the previous day`() {
        val schedule = WeeklySchedule(
            days = setOf(DayOfWeek.MONDAY),
            startMinute = 15,
            endMinute = 7 * 60,
            leadMinutes = 75,
        )
        val state = state(ScenarioMode("sleep", "Sleep", schedule = schedule))

        val resolution = resolver.resolve(state, at("2025-01-05T23:00"), zone)

        assertEquals("sleep", resolution.mode?.id)
    }

    @Test
    fun `higher priority wins when schedules overlap`() {
        val work = ScenarioMode(
            "work",
            "Work",
            priority = 100,
            schedule = WeeklySchedule(setOf(DayOfWeek.MONDAY), 9 * 60, 18 * 60),
        )
        val meeting = ScenarioMode(
            "meeting",
            "Meeting",
            priority = 200,
            schedule = WeeklySchedule(setOf(DayOfWeek.MONDAY), 10 * 60, 11 * 60),
        )

        val resolution = resolver.resolve(state(work, meeting), at("2025-01-06T10:30"), zone)

        assertEquals("meeting", resolution.mode?.id)
    }

    @Test
    fun `manual off suppresses a schedule only until its expiry`() {
        val state = state(work()).copy(
            overrideModeId = OFF_OVERRIDE,
            overrideUntilEpochMillis = at("2025-01-06T12:00").toEpochMilli(),
        )

        val suppressed = resolver.resolve(state, at("2025-01-06T10:00"), zone)
        val resumed = resolver.resolve(state, at("2025-01-06T12:00"), zone)

        assertNull(suppressed.mode)
        assertTrue(suppressed.overrideActive)
        assertEquals("work", resumed.mode?.id)
        assertFalse(resumed.overrideActive)
    }

    @Test
    fun `next boundary handles overnight end and the next weekly start`() {
        val schedule = WeeklySchedule(
            days = setOf(DayOfWeek.FRIDAY),
            startMinute = 22 * 60,
            endMinute = 6 * 60,
        )

        val boundary = resolver.nextScheduleBoundary(
            listOf(ScenarioMode("night", "Night", schedule = schedule)),
            at("2025-01-10T23:00"),
            zone,
        )

        assertEquals(at("2025-01-11T06:00").toEpochMilli(), boundary)
    }

    @Test
    fun `daily handoff and temporary DND suppression are independent`() {
        val days = DayOfWeek.entries.toSet()
        val sleep = ScenarioMode("sleep", "Sleep", useSystemDnd = true,
            schedule = WeeklySchedule(days, 1380, 420))
        val day = work().copy(useSystemDnd = false, schedule = WeeklySchedule(days, 420, 1380))
        val normal = state(day, sleep)
        val quiet = normal.copy(skipDndFor = sleep.id)
        val night = resolver.resolve(quiet, at("2025-01-06T23:00"), zone)
        assertEquals("sleep", night.mode?.id)
        assertEquals("sleep", night.dndModeId(normal))
        assertNull(night.dndModeId(quiet))
        assertEquals(at("2025-01-07T07:00").toEpochMilli(), night.nextBoundaryEpochMillis)
        val morning = resolver.resolve(normal, at("2025-01-07T07:00"), zone)
        assertEquals("work", morning.mode?.id)
        assertNull(morning.dndModeId(normal))
        assertEquals(at("2025-01-07T23:00").toEpochMilli(), morning.nextBoundaryEpochMillis)
    }

    private fun work() = ScenarioMode(
        "work",
        "Work",
        schedule = WeeklySchedule(
            days = setOf(DayOfWeek.MONDAY),
            startMinute = 9 * 60,
            endMinute = 18 * 60,
        ),
    )

    private fun state(vararg modes: ScenarioMode) = ScenarioState(
        modes = modes.toList(),
        tileOrder = modes.map { it.id },
    )

    private fun at(value: String): java.time.Instant =
        LocalDateTime.parse(value).atZone(zone).toInstant()
}
