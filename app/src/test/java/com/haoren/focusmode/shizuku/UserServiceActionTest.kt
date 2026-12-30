package com.haoren.focusmode.shizuku

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class UserServiceActionTest {
    @Test
    fun `status icons follow the top right window rather than navigation or theme`() {
        val light = "AppearanceRegion{LIGHT_STATUS_BARS bounds=[0,0][600,2670]}"
        val dark = "AppearanceRegion{LIGHT_NAVIGATION_BARS bounds=[600,0][1200,2670]}"
        assertTrue(useDarkStatusIcons(light))
        assertTrue(!useDarkStatusIcons("$dark, $light"))
        assertTrue(!useDarkStatusIcons(""))
        assertTrue(!useDarkStatusIcons("AppearanceRegion{ bounds=[0,0][1200,2670]}"))
    }

    @Test
    fun `wire ids are unique and fit the failure bitmap`() {
        val ids = UserServiceAction.entries.map { it.wireId }

        assertEquals(UserServiceAction.entries.size, ids.toSet().size)
        assertTrue(ids.all { it in 0..30 })
    }
}
