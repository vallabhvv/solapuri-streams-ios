package top.iptv18.streams.feature.catalog

import org.junit.Assert.assertEquals
import org.junit.Test
import top.iptv18.streams.core.model.SyncCounts
import top.iptv18.streams.core.model.SyncState

class TextsTest {

    @Test
    fun syncDoneUsesSingularAndPlural() {
        assertEquals("Updated: 2 channels, 1 movie, 1 series", Texts.sync(SyncState.Done(SyncCounts(2, 1, 1), 0)).replace(' ', ' '))
        assertEquals("1 channel", Texts.plural(1, "channel"))
        assertEquals("0 movies", Texts.plural(0, "movie"))
    }

    @Test
    fun durationAndRating() {
        assertEquals("1h 40m", Texts.duration(6000))
        assertEquals("9m", Texts.duration(540))
        assertEquals(null, Texts.duration(0))
        assertEquals("★ 7.5", Texts.rating(7.5))
        assertEquals(null, Texts.rating(0.0))
    }

    @Test
    fun initialsSkipPunctuation() {
        assertEquals("C1", Texts.initials("Class (1983)"))
        assertEquals("M", Texts.initials("#MenToo"))
        assertEquals("BB", Texts.initials("Big Buck Bunny"))
        assertEquals("PB", Texts.initials("PB | BINGE TV"))
        assertEquals("•", Texts.initials("  ()  "))
    }
}
