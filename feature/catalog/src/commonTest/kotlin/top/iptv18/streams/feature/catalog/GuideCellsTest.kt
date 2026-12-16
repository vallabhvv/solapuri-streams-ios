package top.iptv18.streams.feature.catalog

import kotlin.test.assertEquals
import kotlin.test.Test
import top.iptv18.streams.core.model.Programme

class GuideCellsTest {
    private val m = 60_000L
    private fun p(start: Long, stop: Long, title: String = "P$start") = Programme("k", start * m, stop * m, title, null, null)

    @Test
    fun fillsGapsAndClipsToWindow() {
        val cells = guideCells(listOf(p(-30, 30), p(60, 90), p(100, 400)), 0, 180 * m)
        assertEquals(
            listOf(0L to 30L, 30L to 60L, 60L to 90L, 90L to 100L, 100L to 180L),
            cells.map { it.startMs / m to it.endMs / m },
        )
        assertEquals(listOf(true, false, true, false, true), cells.map { it.programme != null })
    }

    @Test
    fun pastGapsPlayByTimeOnChannelsWithCatchUp() {
        val withArchive = top.iptv18.streams.core.model.Channel(1, "7", "Seven", null, null, 7, "seven.tv", 7)
        val noArchive = withArchive.copy(catchupDays = 0)
        val gap = GuideCell(null, 0, 60 * m)
        val slot = gap.playable(withArchive, now = 90 * m)
        assertEquals(Triple(0L, 60 * m, "Seven"), slot?.let { Triple(it.startMs, it.stopMs, it.title) })
        assertEquals(null, gap.playable(noArchive, now = 90 * m))
        assertEquals(null, gap.playable(withArchive, now = 30 * m)) // still on air: live
        val show = p(0, 60)
        assertEquals(show, GuideCell(show, 0, 60 * m).playable(withArchive, now = 30 * m))
    }

    @Test
    fun emptyRowIsOneGapAndOverlapsAreTrimmed() {
        assertEquals(1, guideCells(emptyList(), 0, 60 * m).size)
        val overlapping = guideCells(listOf(p(0, 40), p(30, 60)), 0, 60 * m)
        assertEquals(listOf(0L to 40L, 40L to 60L), overlapping.map { it.startMs / m to it.endMs / m })
    }

    @Test
    fun longGapsAreCutAtWholeHoursFromWindowStart() {
        val cells = guideCells(listOf(p(90, 100)), 0, 200 * m)
        assertEquals(
            listOf(0L to 60L, 60L to 90L, 90L to 100L, 100L to 120L, 120L to 180L, 180L to 200L),
            cells.map { it.startMs / m to it.endMs / m },
        )
        assertEquals(12, guideCells(emptyList(), 0, 720 * m).size)
    }

    @Test
    fun scrollAlignsCurrentHalfHourOnlyForTheWindowAroundNow() {
        val now = (1_000 * 30 + 17) * m // 17 minutes past a half hour
        val default = GuideViewModel.defaultWindowStart(now)
        assertEquals(30, guideScrollMinutes(default, now)) // current half hour at the left edge
        assertEquals(0, guideScrollMinutes(default - 6 * 60 * m, now)) // "Earlier": start of the window
        assertEquals(0, guideScrollMinutes(default + 6 * 60 * m, now)) // "Later": start of the window
    }

    @Test
    fun defaultWindowStartsHalfHourBeforeRoundedNow() {
        val now = (1_000 * 30 + 12) * m // 12 minutes past a half hour
        assertEquals((1_000 * 30 - 30) * m, GuideViewModel.defaultWindowStart(now))
    }
}
