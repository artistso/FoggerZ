package com.foggerz.feature.canvas

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FanStackTest {
    @Test
    fun opening_a_fan_closes_the_others() {
        val f = FanStack().toggle("TOOLS").toggle("COLOR").toggle("THEMES")
        assertEquals(listOf("THEMES"), f.open)
        assertEquals(1, f.unpinnedOpenCount)
    }

    @Test
    fun tapping_an_open_orb_closes_it() {
        assertTrue(FanStack().toggle("FX").toggle("FX").open.isEmpty())
    }

    @Test
    fun pinned_fans_survive_other_toggles_and_kid_picks() {
        var f = FanStack().togglePin("COLOR") // pin opens it
        assertTrue(f.isOpen("COLOR") && f.isPinned("COLOR"))
        f = f.toggle("TOOLS")
        assertTrue(f.isOpen("COLOR") && f.isOpen("TOOLS"))
        f = f.toggle("LINE")
        assertFalse(f.isOpen("TOOLS"))
        assertTrue(f.isOpen("COLOR") && f.isOpen("LINE"))
        f = f.closeUnpinned()
        assertEquals(listOf("COLOR"), f.open)
    }

    @Test
    fun unpinning_leaves_one_unpinned_fan() {
        var f = FanStack().togglePin("COLOR").toggle("TOOLS")
        f = f.togglePin("COLOR")
        assertFalse(f.isPinned("COLOR"))
        assertTrue(f.isOpen("COLOR"))
        assertFalse(f.isOpen("TOOLS"))
        assertEquals(1, f.unpinnedOpenCount)
    }

    @Test
    fun closing_a_pinned_fan_by_its_orb_unpins_it() {
        val f = FanStack().togglePin("ACTIONS").toggle("ACTIONS")
        assertFalse(f.isOpen("ACTIONS") || f.isPinned("ACTIONS"))
    }
}
