package com.foggerz.core.model

import org.junit.Assert.assertEquals
import org.junit.Test

class PlaybackPingPongTest {
    @Test fun advancesForward() {
        assertEquals(3 to 1, PlaybackOps.nextPingPong(2, 0..7, 1))
    }

    @Test fun bouncesAtEnd() {
        assertEquals(6 to -1, PlaybackOps.nextPingPong(7, 0..7, 1))
    }

    @Test fun bouncesAtStart() {
        assertEquals(1 to 1, PlaybackOps.nextPingPong(0, 0..7, -1))
    }

    @Test fun singleFrameStays() {
        assertEquals(4 to 1, PlaybackOps.nextPingPong(4, 4..4, 1))
    }

    @Test fun outOfRangeJumpsToInPoint() {
        assertEquals(2 to 1, PlaybackOps.nextPingPong(9, 2..5, -1))
    }

    @Test fun subRangeBounces() {
        assertEquals(4 to -1, PlaybackOps.nextPingPong(5, 2..5, 1))
        assertEquals(3 to 1, PlaybackOps.nextPingPong(2, 2..5, -1))
    }
}
