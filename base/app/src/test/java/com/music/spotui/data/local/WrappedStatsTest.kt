package com.music.spotui.data.local

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

/** The Wrapped aggregation: totals, rankings, the hour profile, and the sample fallback. */
class WrappedStatsTest {

    private val zone: TimeZone = TimeZone.getTimeZone("Europe/Copenhagen")

    private fun at(year: Int, month: Int, day: Int, hour: Int, minute: Int = 0): Long =
        Calendar.getInstance(zone).apply {
            clear()
            set(year, month, day, hour, minute, 0)
        }.timeInMillis

    private fun listen(atMs: Long, title: String = "Song", artist: String = "Artist", minutes: Long = 5) =
        ListenHistory.Listen(
            atMs = atMs,
            key = "$title|$artist",
            title = title,
            artist = artist,
            album = "Album",
            cover = "",
            playedMs = minutes * 60_000,
            source = ListenHistory.Source.SPOTIFY,
            artists = listOf(artist),
        )

    @Test
    fun fewListensFallBackToSample() {
        val now = at(2026, 5, 15, 12)
        val data = WrappedStats.build(listOf(listen(now - 60_000)), WrappedStats.Period.YEAR, now, zone)
        assertTrue(data.usedMock)
        assertTrue(data.minutes > 0)
        assertTrue(data.byHour.any { it > 0 })
    }

    @Test
    fun emptyHistoryFallsBackToSample() {
        val data = WrappedStats.build(emptyList(), WrappedStats.Period.MONTH, at(2026, 5, 15, 12), zone)
        assertTrue(data.usedMock)
        assertTrue(data.listens > 0)
        assertTrue(data.topTracks.isNotEmpty())
    }

    @Test
    fun listensOutsideTheWindowAreIgnoredAndTriggerTheFallback() {
        val now = at(2026, 5, 15, 12)
        val old = listOf(1, 2, 3, 4, 5, 6, 7, 8).map { listen(at(2026, 0, it, 12)) }
        val data = WrappedStats.build(old, WrappedStats.Period.MONTH, now, zone)
        assertTrue(data.usedMock)
    }

    @Test
    fun rankingsAndTheHourProfileComeFromTheListens() {
        val now = at(2026, 5, 15, 12)
        val listens = buildList {
            repeat(6) { add(listen(at(2026, 5, 1 + it, 23), title = "A")) }
            repeat(4) { add(listen(at(2026, 5, 7 + it, 23), title = "B")) }
        }
        val data = WrappedStats.build(listens, WrappedStats.Period.YEAR, now, zone)

        assertEquals(10, data.listens)
        assertEquals(50L, data.minutes)
        assertEquals("A", data.topTracks.first().name)
        assertEquals(6, data.topTracks.first().count)
        assertEquals(50L, data.byHour[23])
        assertEquals(1f, data.nightShare, 0.001f)
        assertEquals(WrappedStats.Archetype.NIGHT_OWL, data.archetype)
        assertEquals(10, data.streakDays)
        assertEquals(1, data.uniqueArtists)
    }
}
