package com.haoren.focusmode

import com.haoren.focusmode.model.ScenarioMode

fun ScenarioMode.focusIcon(): Int = when (id.removePrefix("preset_")) {
    "work" -> R.drawable.ic_work
    "sleep" -> R.drawable.ic_sleep
    "focus" -> R.drawable.ic_focus
    "meeting" -> R.drawable.ic_meeting
    "driving" -> R.drawable.ic_driving
    "fitness" -> R.drawable.ic_fitness
    "reading" -> R.drawable.ic_reading
    "media" -> R.drawable.ic_media
    "gaming" -> R.drawable.ic_gaming
    "leisure" -> R.drawable.ic_leisure
    else -> R.drawable.ic_notification
}
