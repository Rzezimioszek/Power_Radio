package io.github.rzezimioszek.powerradio.core.player

import org.junit.Assert.assertEquals
import org.junit.Test

class LiveStreamGuardTest {

    @Test
    fun `odstep rosnie wykladniczo do 30 sekund`() {
        val delays = (0 until LiveStreamGuard.MAX_ATTEMPTS).map(LiveStreamGuard::backoffMs)
        assertEquals(listOf(1_000L, 2_000L, 4_000L, 8_000L, 16_000L, 30_000L), delays.take(6))
        assertEquals(30_000L, delays.last())
    }
}
