package top.iptv18.streams.core.data

import kotlin.test.assertEquals
import kotlin.test.Test
import top.iptv18.streams.core.model.EpisodeTitles

class EpisodeTitlesTest {
    @Test
    fun keepsOnlyTheEpisodeName() {
        assertEquals("Episode 1", EpisodeTitles.clean("White Lines - S01E01 -", "White Lines", 1))
        assertEquals("The Unusual Team", EpisodeTitles.clean("Churails - S01E01 - The Unusual Team", "Churails", 1))
        assertEquals("Pilot", EpisodeTitles.clean("Pilot", "Lost", 1))
        assertEquals("Episode 3", EpisodeTitles.clean("", "Lost", 3))
        assertEquals("The Fight For A Cause", EpisodeTitles.clean("Churails S01 E02 The Fight For A Cause", "Churails", 2))
        assertEquals("Episode 4", EpisodeTitles.clean("Show 1x04", "Show", 4))
    }
}
