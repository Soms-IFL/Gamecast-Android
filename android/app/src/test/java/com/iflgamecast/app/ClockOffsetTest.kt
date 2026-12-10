package com.iflgamecast.app

import org.junit.Assert.assertEquals
import org.junit.Test

/** The live viewer's playhead is phone time + offset - airStart; a bad offset froze it at kickoff. */
class ClockOffsetTest {
    private val local = 1_796_934_055_947L

    @Test fun missingServerTimeGivesNoOffset() {
        // /api/state no longer sends "now": this used to become -local and pin the live game to Q1 15:00
        assertEquals(0L, clockOffset(null, local))
        assertEquals(0L, clockOffset(0L, local))
    }

    @Test fun smallDifferencesAreIgnored() {
        assertEquals(0L, clockOffset(local + 1_200L, local))
        assertEquals(0L, clockOffset(local - 2_900L, local))
    }

    @Test fun aPhoneClockThatIsOffIsCorrected() {
        assertEquals(45_000L, clockOffset(local + 45_000L, local))
        assertEquals(-120_000L, clockOffset(local - 120_000L, local))
    }

    @Test fun livePlayheadIsNoLongerPinnedAtKickoff() {
        // a game that went on air 10 minutes ago should be 10 minutes in
        val airStart = local - 600_000L
        val vt = local + clockOffset(null, local) - airStart
        assertEquals(600_000L, vt)
    }
}
