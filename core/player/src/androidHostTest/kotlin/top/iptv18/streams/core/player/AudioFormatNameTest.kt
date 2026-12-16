package top.iptv18.streams.core.player

import org.junit.Assert.assertEquals
import org.junit.Test

class AudioFormatNameTest {
    @Test
    fun commonUnsupportedFormatsHaveReadableNames() {
        assertEquals("Dolby Digital (AC3) audio", StreamsPlayers.audioFormatName("audio/ac3"))
        assertEquals("Dolby Digital Plus (E-AC3) audio", StreamsPlayers.audioFormatName("audio/eac3"))
        assertEquals("DTS audio", StreamsPlayers.audioFormatName("audio/vnd.dts"))
        assertEquals("Dolby TrueHD audio", StreamsPlayers.audioFormatName("audio/true-hd"))
        assertEquals("this audio format (audio/x-unknown)", StreamsPlayers.audioFormatName("audio/x-unknown"))
        assertEquals("this audio format", StreamsPlayers.audioFormatName(null))
    }
}
