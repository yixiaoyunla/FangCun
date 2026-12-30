package com.haoren.focusmode.shizuku

private val region = Regex("""AppearanceRegion\{([^}]*) bounds=\[-?\d+,(-?\d+)\]\[(-?\d+),(-?\d+)\]\}""")

// System icons occupy the right side of the top bar, including in split screen.
internal fun useDarkStatusIcons(regions: String): Boolean = region.findAll(regions)
    .filter { it.groupValues[2].toInt() <= 0 && it.groupValues[4].toInt() > 0 }
    .maxByOrNull { it.groupValues[3].toInt() }
    ?.groupValues?.get(1)?.contains("LIGHT_STATUS_BARS") == true
