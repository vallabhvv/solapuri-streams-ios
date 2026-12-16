package top.iptv18.streams.core.data

import org.junit.Assert.assertEquals
import org.junit.Test
import top.iptv18.streams.source.xtream.XtreamEpgEntry

class ArchiveProgrammesTest {
    private val now = 1_800_000_000_000L
    private val nowSec = now / 1000

    private fun entry(startSec: Long, title: String, archive: Boolean = true, description: String? = null) =
        XtreamEpgEntry(startSec, startSec + 1800, title, description, archive)

    @Test
    fun keepsOneProgrammePerStartTimeNewestFirst() {
        val start = nowSec - 7200
        val list = archiveProgrammes(
            listOf(
                entry(start, "A plain", archive = false),
                entry(start, "A recorded", archive = true),
                entry(start - 1800, "B"),
                entry(start, "A recorded with text", archive = true, description = "text"),
                entry(start - 1800, "B again"),
            ),
            key = "ch",
            now = now,
            catchupDays = 7,
        )
        assertEquals(listOf(start * 1000, (start - 1800) * 1000), list.map { it.startMs })
        assertEquals("A recorded with text", list.first().title)
    }

    @Test
    fun dropsProgrammesStillOnAirOrOutsideTheArchive() {
        val list = archiveProgrammes(
            listOf(
                entry(nowSec - 600, "On air"),
                entry(nowSec - 10 * 86_400, "Too old", archive = false),
                entry(nowSec - 3 * 86_400, "Kept"),
            ),
            key = "ch",
            now = now,
            catchupDays = 7,
        )
        assertEquals(listOf("Kept"), list.map { it.title })
    }

    @Test
    fun fillsArchiveHoursWithoutProgrammesWithHourSlots() {
        val zone = java.util.TimeZone.getDefault()
        java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone("UTC"))
        try {
            val hour = 3_600_000L
            val from = 1_800_000_000_000L / hour * hour // a whole hour
            val show = top.iptv18.streams.core.model.Programme("ch", from + 90 * 60_000L, from + 150 * 60_000L, "Show", null, null)
            val list = withArchiveSlots(listOf(show), "ch", "Channel", from + 10 * 60_000L, from + 4 * hour + 2 * 60_000L)
            // 0:10–1:00, 1:00–1:30, Show 1:30–2:30, 2:30–3:00, 3:00–4:00; the last 2 minutes are too short for a slot.
            assertEquals(
                listOf(from + 10 * 60_000L, from + hour, from + 90 * 60_000L, from + 150 * 60_000L, from + 3 * hour),
                list.map { it.startMs },
            )
            assertEquals(listOf("Channel", "Channel", "Show", "Channel", "Channel"), list.map { it.title })
            // Nothing known: the whole range in hours.
            assertEquals(24, withArchiveSlots(emptyList(), "ch", "Channel", from, from + 24 * hour).size)
        } finally {
            java.util.TimeZone.setDefault(zone)
        }
    }

    @Test
    fun handlesAVeryLargeArchive() {
        // 7 days of 5-minute slots, every one listed three times.
        val entries = (0 until 7 * 288).flatMap { i ->
            val s = nowSec - 3600 - i * 300L
            listOf(entry(s, "x$i"), entry(s, "y$i", archive = false), entry(s, "z$i"))
        }
        val list = archiveProgrammes(entries, key = "ch", now = now, catchupDays = 7)
        assertEquals(7 * 288, list.size)
        assertEquals(list.size, list.map { it.startMs }.toSet().size)
    }
}
