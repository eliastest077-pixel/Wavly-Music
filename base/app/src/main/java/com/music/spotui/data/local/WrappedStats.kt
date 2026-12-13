package com.music.spotui.data.local

import java.util.Calendar
import java.util.TimeZone

/**
 * Turns the phone's [ListenHistory] into the numbers behind the Wrapped story: totals, top
 * tracks/artists/albums, the hours and weekdays the phone was playing, the busiest day and week,
 * and a listener archetype. Pure data (no Compose, no Android): every scene reads one [Data].
 *
 * The story is built from listens that are already stored after 30 s ([ListenHistory.MIN_PLAYED_MS]),
 * so nothing new is recorded here. A user with too little history gets [mock], flagged by
 * [Data.usedMock], so the feature can be previewed and then becomes real as the history grows.
 */
object WrappedStats {

    /** The windows the story can cover. [days] is measured back from now, in whole days. */
    enum class Period(val days: Long) {
        MONTH(30),
        YEAR(365),
        ALL(36_500),
    }

    /** One ranked row (a track, artist or album). */
    data class Item(
        val name: String,
        val subtitle: String,
        val cover: String,
        val count: Int,
        val minutes: Long,
    )

    /** A local day with its played minutes. [startMs] is local midnight. */
    data class Day(val startMs: Long, val minutes: Long)

    /** A calendar week with its played minutes. [startMs] is local midnight of its first day. */
    data class Week(val startMs: Long, val minutes: Long)

    /** The label a scene shows for the listener; the words live in the strings (see `WrappedScreen`). */
    enum class Archetype {
        NIGHT_OWL,
        EARLY_BIRD,
        WEEKEND,
        LOYALIST,
        EXPLORER,
        MARATHON,
        LOCAL_HERO,
        ALL_ROUNDER,
    }

    data class Data(
        val period: Period,
        val usedMock: Boolean,
        val listens: Int,
        val minutes: Long,
        val topTracks: List<Item>,
        val topArtists: List<Item>,
        val topAlbums: List<Item>,
        val sources: Map<ListenHistory.Source, Long>,
        /** Minutes played per hour of the day, 0..23 (local time). */
        val byHour: List<Long>,
        /** Minutes played per weekday, Monday first, Sunday last (local time). */
        val byWeekday: List<Long>,
        val busiestDay: Day?,
        val busiestWeek: Week?,
        val uniqueTracks: Int,
        val uniqueArtists: Int,
        val averageListenSec: Long,
        /** Share of listens that went to the top artist, 0..1. */
        val topArtistShare: Float,
        val nightShare: Float,
        val morningShare: Float,
        val weekendShare: Float,
        /** Share of minutes from downloads and local files, 0..1. */
        val localShare: Float,
        /** Longest run of consecutive days with a listen inside the period. */
        val streakDays: Int,
        val archetype: Archetype,
    ) {
        val sourceMinutes: Long get() = sources.values.sum()

        /** The hour with the most minutes, or -1 when nothing was played. */
        val busiestHour: Int
            get() {
                var best = -1
                for (i in byHour.indices) {
                    if (byHour[i] > 0 && (best < 0 || byHour[i] > byHour[best])) best = i
                }
                return best
            }
    }

    /** How many listens a window needs before it is shown as real rather than as [mock]. */
    const val MIN_LISTENS = 8
    const val MIN_MINUTES = 20L

    private const val DAY_MS = 86_400_000L

    /**
     * Aggregates [listens] for [period] ending at [nowMs]. Everything from before the window or in
     * the future is ignored. When the window holds fewer than [MIN_LISTENS] listens or [MIN_MINUTES]
     * minutes, a sample [Data] is returned instead ([Data.usedMock] is true).
     */
    fun build(
        listens: List<ListenHistory.Listen>,
        period: Period,
        nowMs: Long = System.currentTimeMillis(),
        zone: TimeZone = TimeZone.getDefault(),
        firstDayOfWeek: Int = Calendar.getInstance(zone).firstDayOfWeek,
    ): Data {
        val sinceMs = nowMs - period.days * DAY_MS
        val list = listens.filter { it.atMs in sinceMs..nowMs }
        val minutes = list.sumOf { it.playedMs } / 60_000
        if (list.size < MIN_LISTENS || minutes < MIN_MINUTES) {
            return mock(period, nowMs, zone, firstDayOfWeek)
        }

        val byHour = LongArray(24)
        val byWeekday = LongArray(7) // Monday = 0
        val cal = Calendar.getInstance(zone)
        val days = HashMap<Long, Long>()
        val weeks = HashMap<Long, Long>()
        for (l in list) {
            cal.timeInMillis = l.atMs
            byHour[cal.get(Calendar.HOUR_OF_DAY)] += l.playedMs
            byWeekday[(cal.get(Calendar.DAY_OF_WEEK) + 5) % 7] += l.playedMs
            val day = dayStart(l.atMs, zone).also { cal.timeInMillis = it }
            days[day] = (days[day] ?: 0L) + l.playedMs
            val week = weekStart(l.atMs, zone, firstDayOfWeek)
            weeks[week] = (weeks[week] ?: 0L) + l.playedMs
        }
        val minutesByHour = byHour.map { it / 60_000 }
        val minutesByWeekday = byWeekday.map { it / 60_000 }
        val total = list.sumOf { it.playedMs }.coerceAtLeast(1)
        val night = (byHour[22] + byHour[23] + byHour[0] + byHour[1] + byHour[2] + byHour[3] + byHour[4]).toFloat() / total
        val morning = (5..9).sumOf { byHour[it] }.toFloat() / total
        val weekend = (byWeekday[5] + byWeekday[6]).toFloat() / total
        val local = list.filter { it.source != ListenHistory.Source.SPOTIFY }.sumOf { it.playedMs }.toFloat() / total

        val topArtists = rankArtists(list)
        val topShare = if (list.isEmpty()) 0f else (topArtists.firstOrNull()?.count ?: 0).toFloat() / list.size
        val averageSec = list.sumOf { it.playedMs } / list.size / 1000

        val archetype = when {
            night >= 0.35f -> Archetype.NIGHT_OWL
            morning >= 0.35f -> Archetype.EARLY_BIRD
            local >= 0.50f -> Archetype.LOCAL_HERO
            topShare >= 0.40f && list.size >= 10 -> Archetype.LOYALIST
            weekend >= 0.40f -> Archetype.WEEKEND
            averageSec >= 15 * 60 -> Archetype.MARATHON
            uniqueArtists(list) >= list.size * 0.80f -> Archetype.EXPLORER
            else -> Archetype.ALL_ROUNDER
        }

        return Data(
            period = period,
            usedMock = false,
            listens = list.size,
            minutes = minutes,
            topTracks = rank(list, { it.title + "\u0000" + it.artist }, { it.artist })
                .map { it.copy(name = it.name.substringBefore('\u0000')) },
            topArtists = topArtists,
            topAlbums = rank(list, { it.album }, { it.artist }),
            sources = list.groupBy { it.source }.mapValues { (_, l) -> l.sumOf { it.playedMs } / 60_000 },
            byHour = minutesByHour,
            byWeekday = minutesByWeekday,
            busiestDay = days.maxByOrNull { it.value }?.let { Day(it.key, it.value / 60_000) },
            busiestWeek = weeks.maxByOrNull { it.value }?.let { Week(it.key, it.value / 60_000) },
            uniqueTracks = list.map { it.title + "\u0000" + it.artist }.toSet().size,
            uniqueArtists = uniqueArtists(list),
            averageListenSec = averageSec,
            topArtistShare = topShare,
            nightShare = night,
            morningShare = morning,
            weekendShare = weekend,
            localShare = local,
            streakDays = longestStreak(days.keys, zone),
            archetype = archetype,
        )
    }

    /**
     * A believable sample story, used when the selected window has too little history. It is marked
     * [Data.usedMock] so the UI can say so; the numbers are not presented as the user's own.
     */
    fun mock(
        period: Period,
        nowMs: Long = System.currentTimeMillis(),
        zone: TimeZone = TimeZone.getDefault(),
        firstDayOfWeek: Int = Calendar.getInstance(zone).firstDayOfWeek,
    ): Data {
        val scale = when (period) {
            Period.MONTH -> 1
            Period.YEAR -> 12
            Period.ALL -> 26
        }
        val listens = 428 * scale
        val minutes = 1_486L * scale
        fun item(name: String, subtitle: String, count: Int, min: Long) =
            Item(name, subtitle, "", count * scale, min * scale)

        val byHour = listOf(
            42L, 18, 8, 4, 2, 3, 9, 24, 41, 38, 33, 30,
            34, 31, 29, 33, 42, 55, 71, 86, 104, 118, 96, 62,
        ).map { it * scale }
        val byWeekday = listOf(92L, 104, 88, 110, 126, 168, 152).map { it * scale }
        val days = (0 until 7).map {
            Day(dayStart(nowMs - (it + 2) * 3 * DAY_MS, zone), (40 + it * 18) * scale.toLong())
        }
        val week = weekStart(nowMs - 9 * DAY_MS, zone, firstDayOfWeek)
        return Data(
            period = period,
            usedMock = true,
            listens = listens,
            minutes = minutes,
            topTracks = listOf(
                item("Midnight City", "M83", 74, 296),
                item("Blinding Lights", "The Weeknd", 61, 213),
                item("Dreams", "Fleetwood Mac", 48, 257),
                item("Redbone", "Childish Gambino", 39, 202),
                item("Alright", "Kendrick Lamar", 31, 179),
            ),
            topArtists = listOf(
                item("M83", "", 112, 448),
                item("The Weeknd", "", 94, 371),
                item("Fleetwood Mac", "", 77, 332),
                item("Childish Gambino", "", 51, 214),
                item("Kendrick Lamar", "", 44, 186),
            ),
            topAlbums = listOf(
                item("Hurry Up, We're Dreaming", "M83", 74, 296),
                item("After Hours", "The Weeknd", 63, 241),
                item("Rumours", "Fleetwood Mac", 48, 257),
                item("Awaken, My Love!", "Childish Gambino", 39, 202),
            ),
            sources = mapOf(
                ListenHistory.Source.SPOTIFY to (minutes * 72 / 100),
                ListenHistory.Source.DOWNLOAD to (minutes * 18 / 100),
                ListenHistory.Source.LOCAL to (minutes * 10 / 100),
            ),
            byHour = byHour,
            byWeekday = byWeekday,
            busiestDay = days.maxByOrNull { it.minutes },
            busiestWeek = Week(week, minutes / 9),
            uniqueTracks = 186 * scale,
            uniqueArtists = 54 * scale,
            averageListenSec = 214,
            topArtistShare = 0.26f,
            nightShare = 0.42f,
            morningShare = 0.14f,
            weekendShare = 0.45f,
            localShare = 0.28f,
            streakDays = 12,
            archetype = Archetype.NIGHT_OWL,
        )
    }

    private fun rankArtists(list: List<ListenHistory.Listen>): List<Item> = list
        .flatMap { l -> l.artists.filter { it.isNotBlank() }.map { it to l } }
        .groupBy({ it.first }, { it.second })
        .map { (name, l) -> Item(name, "", l.first().cover, l.size, l.sumOf { it.playedMs } / 60_000) }
        .sortedWith(compareByDescending<Item> { it.count }.thenByDescending { it.minutes })
        .take(10)

    private fun uniqueArtists(list: List<ListenHistory.Listen>): Int =
        list.flatMap { it.artists }.map { it.trim() }.filter { it.isNotEmpty() }.toSet().size

    private fun rank(
        list: List<ListenHistory.Listen>,
        key: (ListenHistory.Listen) -> String,
        subtitle: (ListenHistory.Listen) -> String,
    ): List<Item> = list
        .filter { key(it).isNotBlank() }
        .groupBy(key)
        .map { (name, l) -> Item(name, subtitle(l.first()), l.first().cover, l.size, l.sumOf { it.playedMs } / 60_000) }
        .sortedWith(compareByDescending<Item> { it.count }.thenByDescending { it.minutes })
        .take(10)

    private fun dayStart(atMs: Long, zone: TimeZone): Long = Calendar.getInstance(zone).apply {
        timeInMillis = atMs
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    private fun weekStart(atMs: Long, zone: TimeZone, firstDayOfWeek: Int): Long = Calendar.getInstance(zone).apply {
        this.firstDayOfWeek = firstDayOfWeek
        timeInMillis = atMs
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
        while (get(Calendar.DAY_OF_WEEK) != firstDayOfWeek) add(Calendar.DAY_OF_MONTH, -1)
    }.timeInMillis

    /** Longest run of consecutive local days in [dayStarts] (Calendar arithmetic keeps DST weeks right). */
    private fun longestStreak(dayStarts: Set<Long>, zone: TimeZone): Int {
        if (dayStarts.isEmpty()) return 0
        val cal = Calendar.getInstance(zone)
        var best = 0
        var run = 0
        var previous: Long? = null
        for (day in dayStarts.sorted()) {
            run = if (previous == null) 1 else {
                cal.timeInMillis = previous
                cal.add(Calendar.DAY_OF_MONTH, 1)
                if (cal.timeInMillis == day) run + 1 else 1
            }
            if (run > best) best = run
            previous = day
        }
        return best
    }
}
