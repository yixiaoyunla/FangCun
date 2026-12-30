package com.haoren.focusmode.domain

import com.haoren.focusmode.model.OFF_OVERRIDE
import com.haoren.focusmode.model.ScenarioMode
import com.haoren.focusmode.model.ScenarioState
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId

enum class ActivationSource {
    SCHEDULE,
    MANUAL,
    OFF,
}

data class Resolution(
    val mode: ScenarioMode?,
    val source: ActivationSource,
    val overrideActive: Boolean,
    val nextBoundaryEpochMillis: Long?,
) {
    fun dndModeId(state: ScenarioState): String? =
        mode?.takeIf { it.useSystemDnd && it.id != state.skipDndFor }?.id
}

class ScheduleResolver {
    fun resolve(
        state: ScenarioState,
        now: Instant = Instant.now(),
        zone: ZoneId = ZoneId.systemDefault(),
    ): Resolution {
        val overrideUntil = state.overrideUntilEpochMillis
        val overrideActive = state.overrideModeId != null &&
            (overrideUntil == null || now.toEpochMilli() < overrideUntil)

        if (overrideActive) {
            val overrideMode = if (state.overrideModeId == OFF_OVERRIDE) {
                null
            } else {
                state.modes.firstOrNull { it.id == state.overrideModeId }
            }
            return Resolution(
                mode = overrideMode,
                source = if (overrideMode == null) ActivationSource.OFF else ActivationSource.MANUAL,
                overrideActive = true,
                nextBoundaryEpochMillis = overrideUntil,
            )
        }

        val windows = windows(state.modes, now, zone)
        val active = windows
            .filter { !now.isBefore(it.start) && now.isBefore(it.end) }
            .sortedWith(compareByDescending<Window> { it.mode.priority }.thenBy { it.modeIndex })
            .firstOrNull()

        return Resolution(
            mode = active?.mode,
            source = if (active == null) ActivationSource.OFF else ActivationSource.SCHEDULE,
            overrideActive = false,
            nextBoundaryEpochMillis = nextBoundary(windows, now),
        )
    }

    fun nextScheduleBoundary(
        modes: List<ScenarioMode>,
        now: Instant,
        zone: ZoneId,
    ): Long? = nextBoundary(windows(modes, now, zone), now)

    private fun nextBoundary(windows: List<Window>, now: Instant): Long? = windows
        .asSequence()
        .flatMap { sequenceOf(it.start, it.end) }
        .filter { it.isAfter(now) }
        .minOrNull()
        ?.toEpochMilli()

    private fun windows(
        modes: List<ScenarioMode>,
        now: Instant,
        zone: ZoneId,
    ): List<Window> {
        val today = now.atZone(zone).toLocalDate()
        val result = mutableListOf<Window>()

        modes.forEachIndexed { modeIndex, mode ->
            val schedule = mode.schedule
            if (!mode.scheduleEnabled || schedule == null) return@forEachIndexed

            for (offset in -2L..8L) {
                val occurrenceDay = today.plusDays(offset)
                if (occurrenceDay.dayOfWeek !in schedule.days) continue

                val nominalStart = occurrenceDay.atTime(
                    LocalTime.of(schedule.startMinute / 60, schedule.startMinute % 60)
                )
                val endDay = if (schedule.endMinute <= schedule.startMinute) {
                    occurrenceDay.plusDays(1)
                } else {
                    occurrenceDay
                }
                val nominalEnd = endDay.atTime(
                    LocalTime.of(schedule.endMinute / 60, schedule.endMinute % 60)
                )
                val start = nominalStart
                    .minusMinutes(schedule.leadMinutes.coerceIn(0, 240).toLong())
                    .atZone(zone)
                    .toInstant()
                val end = nominalEnd.atZone(zone).toInstant()

                if (!end.isAfter(start)) continue
                result += Window(mode, modeIndex, start, end)
            }
        }
        return result
    }

    private data class Window(
        val mode: ScenarioMode,
        val modeIndex: Int,
        val start: Instant,
        val end: Instant,
    )
}
