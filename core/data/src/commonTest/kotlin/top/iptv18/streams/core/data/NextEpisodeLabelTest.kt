package top.iptv18.streams.core.data

import kotlin.test.assertEquals
import kotlin.test.Test
import top.iptv18.streams.core.model.ContentKind
import top.iptv18.streams.core.model.PlaybackRequest

class NextEpisodeLabelTest {
    @Test
    fun formatsSameSeasonAndCrossSeasonLabels() {
        val req = PlaybackRequest(1L, ContentKind.EPISODE, "ep3", "show1")
        assertEquals(
            "Next episode - 3",
            PlaybackRepository.NextEpisode(req, season = 1, number = 3, crossSeason = false).label,
        )
        assertEquals(
            "Next S2: ep1",
            PlaybackRepository.NextEpisode(req, season = 2, number = 1, crossSeason = true).label,
        )
    }
}
