package io.github.rzezimioszek.powerradio.core.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LiveStreamGuardTest {

    @Test
    fun `odstep rosnie wykladniczo do 30 sekund`() {
        val delays = (0 until LiveStreamGuard.MAX_ATTEMPTS).map(LiveStreamGuard::backoffMs)
        assertEquals(listOf(1_000L, 2_000L, 4_000L, 8_000L, 16_000L, 30_000L), delays.take(6))
        assertEquals(30_000L, delays.last())
    }

    @Test
    fun `druga pauza w trakcie przerwy nie zeruje licznika`() {
        var now = 0L
        val clock = SilenceClock { now }
        assertNull(clock.update(silent = false))
        assertNull(clock.update(silent = true))
        now = 20 * 60_000L
        assertNull(clock.update(silent = true))
        now += 1_000
        assertEquals(20 * 60_000L + 1_000, clock.update(silent = false))
        assertNull(clock.update(silent = false))
    }
}
