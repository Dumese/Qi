package com.dumese.qi.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TabGroupColorTest {

    @Test
    fun `defaultFor is stable for the same group name`() {
        val first = TabGroupColor.defaultFor("Shopping")
        val second = TabGroupColor.defaultFor("Shopping")

        assertEquals(first, second)
        assertTrue(TabGroupColor.entries.contains(first))
    }

    @Test
    fun `defaultFor accepts unicode and blank names`() {
        assertTrue(TabGroupColor.entries.contains(TabGroupColor.defaultFor("工作")))
        assertTrue(TabGroupColor.entries.contains(TabGroupColor.defaultFor("")))
    }
}
