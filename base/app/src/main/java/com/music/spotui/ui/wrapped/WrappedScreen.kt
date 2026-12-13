package com.music.spotui.ui.wrapped

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import app.myspoti.engine.R
import com.bumptech.glide.integration.compose.ExperimentalGlideComposeApi
import com.bumptech.glide.integration.compose.GlideImage
import com.music.spotui.data.local.ListenHistory
import com.music.spotui.data.local.WrappedStats
import com.music.spotui.ui.components.pressable
import com.music.spotui.ui.theme.AppAccent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

/** Story timing and type sizes are here so a scene can be re-timed or re-sized in one place. */
private const val AUTOPLAY_MS = 6_000

/**
 * The colours of the Wrapped story. The accent follows the app's own theme, so a Wrapped feels
 * like the rest of Revera; the rest is a deliberately dark, full-screen stage. Extend a scene's
 * look here rather than sprinkling literals through the composables.
 */
private object WrappedColors {
    val page = Color(0xFF07070C)
    val surface = Color.White.copy(alpha = 0.07f)
    val text = Color.White
    val muted = Color.White.copy(alpha = 0.62f)
    val faint = Color.White.copy(alpha = 0.20f)
    val spotify = Color(0xFF1DB954)
    val download = Color(0xFF4C8DFF)
    val local = Color(0xFFFFB347)

    fun archetype(archetype: WrappedStats.Archetype): Color = when (archetype) {
        WrappedStats.Archetype.NIGHT_OWL -> Color(0xFF8B7BFF)
        WrappedStats.Archetype.EARLY_BIRD -> Color(0xFFFFB347)
        WrappedStats.Archetype.WEEKEND -> Color(0xFFFF6B9A)
        WrappedStats.Archetype.LOYALIST -> Color(0xFF4CD6A1)
        WrappedStats.Archetype.EXPLORER -> Color(0xFF4C8DFF)
        WrappedStats.Archetype.MARATHON -> Color(0xFFE08A4B)
        WrappedStats.Archetype.LOCAL_HERO -> Color(0xFFFFD166)
        WrappedStats.Archetype.ALL_ROUNDER -> Color(0xFFB78BFF)
    }
}

/** One card of the story; add a scene by adding a subclass and a branch in [SlideContent]. */
private sealed interface Slide {
    data object Intro : Slide
    data object Minutes : Slide
    data object Listens : Slide
    data class TopArtist(val item: WrappedStats.Item) : Slide
    data class TopTracks(val items: List<WrappedStats.Item>) : Slide
    data class TopAlbum(val item: WrappedStats.Item) : Slide
    data object Rhythm : Slide
    data object Sources : Slide
    data object Streak : Slide
    data class Archetype(val archetype: WrappedStats.Archetype) : Slide
    data object Closing : Slide
}

/**
 * The ordered story for [data]. Adding a scene means adding its [Slide] here (with the data it
 * needs) and drawing it in [SlideContent]; scenes without data simply do not appear.
 */
private fun slidesFor(data: WrappedStats.Data): List<Slide> = buildList {
    add(Slide.Intro)
    add(Slide.Minutes)
    add(Slide.Listens)
    data.topArtists.firstOrNull()?.let { add(Slide.TopArtist(it)) }
    if (data.topTracks.isNotEmpty()) add(Slide.TopTracks(data.topTracks.take(5)))
    data.topAlbums.firstOrNull()?.let { add(Slide.TopAlbum(it)) }
    if (data.byHour.any { it > 0 }) add(Slide.Rhythm)
    if (data.sourceMinutes > 0) add(Slide.Sources)
    if (data.streakDays > 0) add(Slide.Streak)
    add(Slide.Archetype(data.archetype))
    add(Slide.Closing)
}

/**
 * The full-screen Wrapped story: a horizontal pager of scenes, autoplay with a pause, progress
 * bars, previous/next, replay and a share card. It reads only [WrappedStats], so it is safe with
 * an empty history (the sample story is flagged).
 */
@Composable
fun WrappedScreen(navController: NavController) {
    var periodIndex by rememberSaveable { mutableIntStateOf(WrappedStats.Period.YEAR.ordinal) }
    val periods = WrappedStats.Period.values()
    val period = periods[periodIndex.coerceIn(0, periods.lastIndex)]
    // Reading and ranking the history file is off the main thread, as on the Recap screen.
    val data by produceState<WrappedStats.Data?>(null, period) {
        value = withContext(Dispatchers.IO) { WrappedStats.build(ListenHistory.all(), period) }
    }
    val loaded = data
    if (loaded == null) {
        WrappedLoading()
        return
    }
    WrappedStory(
        navController = navController,
        data = loaded,
        onPeriod = { periodIndex = (periodIndex + 1) % periods.size },
    )
}

@Composable
private fun WrappedLoading() {
    Box(Modifier.fillMaxSize().background(WrappedColors.page), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(color = AppAccent, strokeWidth = 3.dp)
    }
}

@Composable
private fun WrappedStory(navController: NavController, data: WrappedStats.Data, onPeriod: () -> Unit) {
    val slides = remember(data) { slidesFor(data) }
    val pager = rememberPagerState(pageCount = { slides.size })
    var playing by rememberSaveable { mutableStateOf(true) }
    var progress by remember { mutableFloatStateOf(0f) }
    var touching by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val accent = AppAccent

    // A shorter story after a period change must not leave the pager past its last card.
    LaunchedEffect(slides.size) {
        if (pager.currentPage > slides.lastIndex) pager.scrollToPage(slides.lastIndex)
    }

    // The story clock: advances one card per AUTOPLAY_MS while playing and untouched.
    LaunchedEffect(pager.currentPage, playing, touching, slides.size) {
        if (!playing || touching) return@LaunchedEffect
        progress = 0f
        val clock = Animatable(0f)
        clock.animateTo(1f, tween(AUTOPLAY_MS, easing = LinearEasing)) { progress = value }
        // Advance on the screen's scope, not this effect's: the effect restarts as soon as
        // currentPage changes, and cancelling it must not abort the page animation.
        if (pager.currentPage < slides.lastIndex) {
            scope.launch { pager.animateScrollToPage(pager.currentPage + 1) }
        }
    }

    fun go(delta: Int) {
        val target = (pager.currentPage + delta).coerceIn(0, slides.lastIndex)
        scope.launch { pager.animateScrollToPage(target) }
    }

    val background = Brush.verticalGradient(
        0f to accent.copy(alpha = 0.30f),
        0.28f to Color(0xFF181322),
        1f to WrappedColors.page,
    )

    Box(
        Modifier
            .fillMaxSize()
            .background(background)
            .pointerInput(Unit) {
                // Observe the finger without consuming it: the pager keeps its swipe, and the
                // autoplay clock pauses while a card is held.
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        touching = event.changes.any { it.pressed }
                    }
                }
            },
    ) {
        HorizontalPager(state = pager, modifier = Modifier.fillMaxSize()) { page ->
            SlidePage(
                slide = slides[page],
                data = data,
                accent = accent,
                active = pager.currentPage == page,
                onNext = { go(1) },
                onReplay = { scope.launch { pager.animateScrollToPage(0) } },
                onShare = { scope.launch { WrappedShare.share(context, shareCard(context, data, accent.toArgb())) } },
            )
        }

        // Progress bars, close and the period switch.
        Column(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 16.dp, vertical = 10.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                slides.indices.forEach { i ->
                    val filled = when {
                        i < pager.currentPage -> 1f
                        i > pager.currentPage -> 0f
                        else -> progress
                    }
                    Box(
                        Modifier.weight(1f).height(3.dp).clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.22f)),
                    ) {
                        Box(
                            Modifier.fillMaxWidth(filled.coerceIn(0f, 1f)).fillMaxHeight()
                                .clip(CircleShape).background(WrappedColors.text),
                        )
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                CircleControl(Icons.Rounded.Close, size = 38.dp, onClick = { navController.popBackStack() })
                Spacer(Modifier.weight(1f))
                if (data.usedMock) {
                    Text(
                        stringResource(R.string.wrapped_sample_badge).uppercase(),
                        color = accent, fontSize = 10.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.clip(CircleShape).background(Color.White.copy(alpha = 0.10f))
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                }
                Text(
                    periodLabel(data.period),
                    color = WrappedColors.text, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.clip(CircleShape).background(Color.White.copy(alpha = 0.10f))
                        .pressable(0.94f, onClick = onPeriod).padding(horizontal = 12.dp, vertical = 6.dp),
                )
            }
        }

        // Transport controls; the share button lives here too so it is always one tap away.
        Row(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 18.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CircleControl(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, enabled = pager.currentPage > 0) { go(-1) }
            CircleControl(if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow) { playing = !playing }
            CircleControl(Icons.AutoMirrored.Rounded.KeyboardArrowRight) {
                if (pager.currentPage < slides.lastIndex) go(1) else scope.launch { pager.animateScrollToPage(0) }
            }
            Spacer(Modifier.weight(1f))
            CircleControl(Icons.Rounded.Share) {
                scope.launch { WrappedShare.share(context, shareCard(context, data, accent.toArgb())) }
            }
        }
    }
}

@Composable
private fun CircleControl(
    icon: ImageVector,
    size: Dp = 48.dp,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Box(
        Modifier.size(size).clip(CircleShape)
            .background(Color.White.copy(alpha = if (enabled) 0.12f else 0.05f))
            .then(if (enabled) Modifier.pressable(0.90f, onClick = onClick) else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = WrappedColors.text.copy(alpha = if (enabled) 1f else 0.30f),
            modifier = Modifier.size(size * 0.55f))
    }
}

@Composable
private fun periodLabel(period: WrappedStats.Period): String = stringResource(
    when (period) {
        WrappedStats.Period.MONTH -> R.string.wrapped_period_month
        WrappedStats.Period.YEAR -> R.string.wrapped_period_year
        WrappedStats.Period.ALL -> R.string.wrapped_period_all
    },
)

@Composable
private fun SlidePage(
    slide: Slide,
    data: WrappedStats.Data,
    accent: Color,
    active: Boolean,
    onNext: () -> Unit,
    onReplay: () -> Unit,
    onShare: () -> Unit,
) {
    // A Box centres short cards on tall screens; a longer card (the top list) scrolls instead.
    Box(Modifier.fillMaxSize()) {
        Column(
            Modifier.align(Alignment.Center).fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(start = 26.dp, end = 26.dp, top = 108.dp, bottom = 118.dp),
        ) {
            SlideContent(slide, data, accent, active, onNext, onReplay, onShare)
        }
    }
}

@OptIn(ExperimentalGlideComposeApi::class)
@Composable
private fun SlideContent(
    slide: Slide,
    data: WrappedStats.Data,
    accent: Color,
    active: Boolean,
    onNext: () -> Unit,
    onReplay: () -> Unit,
    onShare: () -> Unit,
) {
    when (slide) {
        Slide.Intro -> {
            Kicker(stringResource(R.string.wrapped_intro_kicker), accent)
            Spacer(Modifier.height(18.dp))
            Text(
                stringResource(R.string.wrapped_intro_title),
                color = WrappedColors.text, fontSize = 46.sp, lineHeight = 50.sp, fontWeight = FontWeight.ExtraBold,
            )
            Spacer(Modifier.height(16.dp))
            Text(periodLabel(data.period) + " ┬À " + stringResource(R.string.wrapped_intro_body),
                color = WrappedColors.muted, fontSize = 16.sp, lineHeight = 23.sp)
            if (data.usedMock) {
                Spacer(Modifier.height(14.dp))
                Text(stringResource(R.string.wrapped_demo_note), color = accent.copy(alpha = 0.9f),
                    fontSize = 13.sp, lineHeight = 19.sp)
            }
            Spacer(Modifier.height(30.dp))
            PillButton(stringResource(R.string.wrapped_start), accent, onClick = onNext)
        }

        Slide.Minutes -> {
            Kicker(stringResource(R.string.wrapped_minutes_kicker), accent)
            Spacer(Modifier.height(10.dp))
            BigNumber(data.minutes.toLong(), accent, active)
            Text(stringResource(R.string.wrapped_minutes_unit), color = WrappedColors.muted, fontSize = 22.sp)
            Spacer(Modifier.height(22.dp))
            Text(
                stringResource(
                    R.string.wrapped_minutes_body,
                    number(data.minutes / 60), number(data.listens.toLong()),
                ),
                color = WrappedColors.text, fontSize = 17.sp, lineHeight = 24.sp,
            )
        }

        Slide.Listens -> {
            Kicker(stringResource(R.string.wrapped_listens_kicker), accent)
            Spacer(Modifier.height(10.dp))
            BigNumber(data.listens.toLong(), accent, active)
            Text(stringResource(R.string.wrapped_listens_unit), color = WrappedColors.muted, fontSize = 22.sp)
            Spacer(Modifier.height(22.dp))
            Text(
                stringResource(
                    R.string.wrapped_listens_body,
                    number(data.uniqueArtists.toLong()),
                    number(data.uniqueTracks.toLong()),
                    number((data.averageListenSec / 60).coerceAtLeast(1)),
                ),
                color = WrappedColors.text, fontSize = 17.sp, lineHeight = 24.sp,
            )
        }

        is Slide.TopArtist -> {
            Kicker(stringResource(R.string.wrapped_top_artist_kicker), accent)
            Spacer(Modifier.height(24.dp))
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                WrappedCover(slide.item.cover, 190.dp, round = true)
                Spacer(Modifier.height(20.dp))
                Text(slide.item.name, color = WrappedColors.text, fontSize = 34.sp, fontWeight = FontWeight.ExtraBold,
                    textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(8.dp))
                Text(
                    stringResource(R.string.wrapped_top_artist_body, number(slide.item.count.toLong()), number(slide.item.minutes)),
                    color = WrappedColors.muted, fontSize = 15.sp,
                )
                Spacer(Modifier.height(18.dp))
                Text(
                    stringResource(R.string.wrapped_top_artist_share, percent(data.topArtistShare)),
                    color = accent, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                )
            }
        }

        is Slide.TopTracks -> {
            Kicker(stringResource(R.string.wrapped_top_tracks_kicker), accent)
            Spacer(Modifier.height(8.dp))
            Text(stringResource(R.string.wrapped_top_tracks_title), color = WrappedColors.text,
                fontSize = 32.sp, fontWeight = FontWeight.ExtraBold)
            Spacer(Modifier.height(18.dp))
            slide.items.forEachIndexed { i, item ->
                Reveal(active, i) {
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(WrappedColors.surface)
                            .padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("${i + 1}", color = WrappedColors.muted, fontSize = 16.sp, fontWeight = FontWeight.Bold,
                            modifier = Modifier.width(26.dp))
                        WrappedCover(item.cover, 50.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(item.name, color = WrappedColors.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(item.subtitle, color = WrappedColors.muted, fontSize = 12.sp,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.wrapped_plays_short, number(item.count.toLong())),
                            color = WrappedColors.muted, fontSize = 12.sp)
                    }
                }
                Spacer(Modifier.height(8.dp))
            }
        }

        is Slide.TopAlbum -> {
            Kicker(stringResource(R.string.wrapped_top_album_kicker), accent)
            Spacer(Modifier.height(24.dp))
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                WrappedCover(slide.item.cover, 200.dp)
                Spacer(Modifier.height(20.dp))
                Text(slide.item.name, color = WrappedColors.text, fontSize = 30.sp, fontWeight = FontWeight.ExtraBold,
                    textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(6.dp))
                Text(slide.item.subtitle, color = WrappedColors.muted, fontSize = 16.sp)
                Spacer(Modifier.height(6.dp))
                Text(
                    stringResource(R.string.wrapped_top_artist_body, number(slide.item.count.toLong()), number(slide.item.minutes)),
                    color = accent, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                )
            }
        }

        Slide.Rhythm -> {
            Kicker(stringResource(R.string.wrapped_rhythm_kicker), accent)
            Spacer(Modifier.height(10.dp))
            Text(
                stringResource(R.string.wrapped_rhythm_title, hourLabel(data.busiestHour)),
                color = WrappedColors.text, fontSize = 30.sp, lineHeight = 35.sp, fontWeight = FontWeight.ExtraBold,
            )
            Spacer(Modifier.height(26.dp))
            HourChart(data, accent)
            Spacer(Modifier.height(22.dp))
            Text(stringResource(R.string.wrapped_rhythm_night, percent(data.nightShare)),
                color = WrappedColors.text, fontSize = 16.sp, lineHeight = 23.sp)
            data.busiestDay?.let { day ->
                Spacer(Modifier.height(8.dp))
                Text(
                    stringResource(R.string.wrapped_rhythm_day, date(day.startMs), number(day.minutes)),
                    color = WrappedColors.muted, fontSize = 15.sp,
                )
            }
        }

        Slide.Sources -> {
            Kicker(stringResource(R.string.wrapped_sources_kicker), accent)
            Spacer(Modifier.height(10.dp))
            Text(stringResource(R.string.wrapped_sources_title), color = WrappedColors.text,
                fontSize = 30.sp, fontWeight = FontWeight.ExtraBold)
            Spacer(Modifier.height(26.dp))
            SourceBar(data)
            Spacer(Modifier.height(22.dp))
            SourceRow(stringResource(R.string.wrapped_source_spotify), WrappedColors.spotify,
                data.sources[ListenHistory.Source.SPOTIFY] ?: 0L, data.sourceMinutes)
            SourceRow(stringResource(R.string.wrapped_source_download), WrappedColors.download,
                data.sources[ListenHistory.Source.DOWNLOAD] ?: 0L, data.sourceMinutes)
            SourceRow(stringResource(R.string.wrapped_source_local), WrappedColors.local,
                data.sources[ListenHistory.Source.LOCAL] ?: 0L, data.sourceMinutes)
        }

        Slide.Streak -> {
            Kicker(stringResource(R.string.wrapped_streak_kicker), accent)
            Spacer(Modifier.height(10.dp))
            BigNumber(data.streakDays.toLong(), accent, active)
            Text(stringResource(R.string.wrapped_streak_unit), color = WrappedColors.muted, fontSize = 22.sp)
            Spacer(Modifier.height(22.dp))
            Text(stringResource(R.string.wrapped_streak_body), color = WrappedColors.text, fontSize = 17.sp, lineHeight = 24.sp)
            data.busiestWeek?.let { week ->
                Spacer(Modifier.height(10.dp))
                Text(
                    stringResource(R.string.wrapped_week_body, date(week.startMs), number(week.minutes)),
                    color = WrappedColors.muted, fontSize = 15.sp,
                )
            }
        }

        is Slide.Archetype -> {
            val tone = WrappedColors.archetype(slide.archetype)
            Kicker(stringResource(R.string.wrapped_archetype_kicker), accent)
            Spacer(Modifier.height(30.dp))
            Box(
                Modifier.size(128.dp).clip(CircleShape).background(tone.copy(alpha = 0.22f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.Headphones, null, tint = tone, modifier = Modifier.size(58.dp))
            }
            Spacer(Modifier.height(26.dp))
            Text(archetypeTitle(slide.archetype), color = WrappedColors.text,
                fontSize = 40.sp, lineHeight = 44.sp, fontWeight = FontWeight.ExtraBold)
            Spacer(Modifier.height(12.dp))
            Text(archetypeBody(slide.archetype), color = WrappedColors.muted, fontSize = 17.sp, lineHeight = 25.sp)
            Spacer(Modifier.height(20.dp))
            Text(
                stringResource(R.string.wrapped_archetype_share, percent(data.topArtistShare)),
                color = tone, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
            )
        }

        Slide.Closing -> {
            Kicker(stringResource(R.string.wrapped_closing_kicker), accent)
            Spacer(Modifier.height(16.dp))
            Text(stringResource(R.string.wrapped_closing_title), color = WrappedColors.text,
                fontSize = 38.sp, lineHeight = 43.sp, fontWeight = FontWeight.ExtraBold)
            Spacer(Modifier.height(14.dp))
            Text(
                stringResource(
                    R.string.wrapped_closing_body,
                    number(data.minutes), number(data.uniqueArtists.toLong()), number(data.uniqueTracks.toLong()),
                ),
                color = WrappedColors.muted, fontSize = 16.sp, lineHeight = 23.sp,
            )
            if (data.usedMock) {
                Spacer(Modifier.height(12.dp))
                Text(stringResource(R.string.wrapped_demo_note), color = accent.copy(alpha = 0.9f),
                    fontSize = 13.sp, lineHeight = 19.sp)
            }
            Spacer(Modifier.height(28.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                PillButton(stringResource(R.string.wrapped_replay), accent, leading = Icons.Rounded.Replay, onClick = onReplay)
                PillButton(stringResource(R.string.wrapped_share), Color.White.copy(alpha = 0.12f),
                    textColor = WrappedColors.text, leading = Icons.Rounded.Share, onClick = onShare)
            }
            Spacer(Modifier.height(40.dp))
            Text("REVERA", color = WrappedColors.faint, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                letterSpacing = 4.sp)
        }
    }
}

// --- Small building blocks -------------------------------------------------------------------

@Composable
private fun Kicker(text: String, accent: Color) {
    Text(text.uppercase(), color = accent, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp)
}

@Composable
private fun BigNumber(value: Long, accent: Color, active: Boolean) {
    val count = remember { Animatable(if (active) 0f else 1f) }
    LaunchedEffect(active, value) {
        if (active) {
            count.snapTo(0f)
            count.animateTo(1f, tween(1_200))
        } else {
            count.snapTo(1f)
        }
    }
    Text(
        number((value * count.value).toLong()),
        color = WrappedColors.text, fontSize = 88.sp, lineHeight = 92.sp, fontWeight = FontWeight.ExtraBold,
        maxLines = 1, overflow = TextOverflow.Ellipsis,
    )
}

@Composable
private fun PillButton(
    label: String,
    background: Color,
    textColor: Color = Color.Black,
    leading: ImageVector? = null,
    onClick: () -> Unit,
) {
    Row(
        Modifier.clip(CircleShape).background(background).pressable(0.96f, onClick = onClick)
            .padding(horizontal = 22.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (leading != null) Icon(leading, null, tint = textColor, modifier = Modifier.size(18.dp))
        Text(label, color = textColor, fontSize = 15.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun Reveal(active: Boolean, index: Int, content: @Composable () -> Unit) {
    val shown by animateFloatAsState(
        if (active) 1f else 0f,
        animationSpec = tween(durationMillis = 420, delayMillis = index * 85),
        label = "reveal",
    )
    Box(Modifier.graphicsLayer { alpha = shown; translationY = (1f - shown) * 36f }) { content() }
}

@OptIn(ExperimentalGlideComposeApi::class)
@Composable
private fun WrappedCover(url: String, size: Dp, round: Boolean = false) {
    val shape = if (round) CircleShape else RoundedCornerShape(12.dp)
    Box(
        Modifier.size(size).clip(shape).background(WrappedColors.surface),
        contentAlignment = Alignment.Center,
    ) {
        if (url.isBlank()) {
            Icon(Icons.Rounded.MusicNote, null, tint = WrappedColors.faint, modifier = Modifier.size(size * 0.4f))
        } else {
            GlideImage(
                model = url,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

@Composable
private fun HourChart(data: WrappedStats.Data, accent: Color) {
    val max = data.byHour.maxOrNull()?.coerceAtLeast(1L) ?: 1L
    val peak = data.busiestHour
    Column {
        Row(
            Modifier.fillMaxWidth().height(112.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            data.byHour.forEachIndexed { hour, minutes ->
                Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.BottomCenter) {
                    Box(
                        Modifier.fillMaxWidth()
                            .fillMaxHeight((minutes.toFloat() / max).coerceIn(0.02f, 1f))
                            .clip(RoundedCornerShape(topStart = 2.dp, topEnd = 2.dp))
                            .background(if (hour == peak) accent else Color.White.copy(alpha = 0.24f)),
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth()) {
            listOf("00", "06", "12", "18").forEachIndexed { i, label ->
                Text(label, color = WrappedColors.muted, fontSize = 10.sp,
                    textAlign = when (i) {
                        0 -> TextAlign.Start
                        3 -> TextAlign.End
                        else -> TextAlign.Center
                    },
                    modifier = Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun SourceBar(data: WrappedStats.Data) {
    val total = data.sourceMinutes.coerceAtLeast(1)
    Row(
        Modifier.fillMaxWidth().height(16.dp).clip(CircleShape).background(WrappedColors.surface),
    ) {
        data.sources[ListenHistory.Source.SPOTIFY]?.let { share(it, total, WrappedColors.spotify) }
        data.sources[ListenHistory.Source.DOWNLOAD]?.let { share(it, total, WrappedColors.download) }
        data.sources[ListenHistory.Source.LOCAL]?.let { share(it, total, WrappedColors.local) }
    }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.share(minutes: Long, total: Long, color: Color) {
    if (minutes <= 0) return
    Box(
        Modifier.weight(minutes.toFloat() / total).fillMaxHeight().background(color),
    )
}

@Composable
private fun SourceRow(label: String, color: Color, minutes: Long, total: Long) {
    Row(Modifier.fillMaxWidth().padding(vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(10.dp).clip(CircleShape).background(color))
        Spacer(Modifier.width(10.dp))
        Text(label, color = WrappedColors.text, fontSize = 15.sp, modifier = Modifier.weight(1f))
        Text(number(minutes) + " " + stringResource(R.string.wrapped_minutes_unit), color = WrappedColors.muted, fontSize = 13.sp)
        Spacer(Modifier.width(10.dp))
        Text(percent(if (total <= 0) 0f else minutes.toFloat() / total) + "%", color = WrappedColors.muted,
            fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun archetypeTitle(archetype: WrappedStats.Archetype): String = stringResource(
    when (archetype) {
        WrappedStats.Archetype.NIGHT_OWL -> R.string.wrapped_arch_night_owl_title
        WrappedStats.Archetype.EARLY_BIRD -> R.string.wrapped_arch_early_bird_title
        WrappedStats.Archetype.WEEKEND -> R.string.wrapped_arch_weekend_title
        WrappedStats.Archetype.LOYALIST -> R.string.wrapped_arch_loyalist_title
        WrappedStats.Archetype.EXPLORER -> R.string.wrapped_arch_explorer_title
        WrappedStats.Archetype.MARATHON -> R.string.wrapped_arch_marathon_title
        WrappedStats.Archetype.LOCAL_HERO -> R.string.wrapped_arch_local_hero_title
        WrappedStats.Archetype.ALL_ROUNDER -> R.string.wrapped_arch_all_rounder_title
    },
)

@Composable
private fun archetypeBody(archetype: WrappedStats.Archetype): String = stringResource(
    when (archetype) {
        WrappedStats.Archetype.NIGHT_OWL -> R.string.wrapped_arch_night_owl_body
        WrappedStats.Archetype.EARLY_BIRD -> R.string.wrapped_arch_early_bird_body
        WrappedStats.Archetype.WEEKEND -> R.string.wrapped_arch_weekend_body
        WrappedStats.Archetype.LOYALIST -> R.string.wrapped_arch_loyalist_body
        WrappedStats.Archetype.EXPLORER -> R.string.wrapped_arch_explorer_body
        WrappedStats.Archetype.MARATHON -> R.string.wrapped_arch_marathon_body
        WrappedStats.Archetype.LOCAL_HERO -> R.string.wrapped_arch_local_hero_body
        WrappedStats.Archetype.ALL_ROUNDER -> R.string.wrapped_arch_all_rounder_body
    },
)

// --- Formatting ------------------------------------------------------------------------------

private fun number(value: Long): String = NumberFormat.getIntegerInstance(Locale.getDefault()).format(value)

private fun percent(share: Float): String = (share.coerceIn(0f, 1f) * 100).roundToInt().toString()

private fun hourLabel(hour: Int): String =
    if (hour < 0) "ÔÇö" else String.format(Locale.getDefault(), "%02d:00", hour)

private fun date(atMs: Long): String =
    SimpleDateFormat("d MMM", Locale.getDefault()).format(Date(atMs))

private fun shareCard(context: android.content.Context, data: WrappedStats.Data, accent: Int): WrappedShare.Card {
    val nf = NumberFormat.getIntegerInstance(Locale.getDefault())
    return WrappedShare.Card(
        kicker = context.getString(R.string.wrapped_intro_kicker),
        headline = nf.format(data.minutes),
        headlineLabel = context.getString(R.string.wrapped_share_minutes),
        topArtist = context.getString(R.string.wrapped_share_artist) + " ┬À " +
            (data.topArtists.firstOrNull()?.name ?: context.getString(R.string.wrapped_share_none)),
        topTrack = context.getString(R.string.wrapped_share_track) + " ┬À " +
            (data.topTracks.firstOrNull()?.name ?: context.getString(R.string.wrapped_share_none)),
        archetype = context.getString(R.string.wrapped_share_type) + " ┬À " +
            context.getString(
                when (data.archetype) {
                    WrappedStats.Archetype.NIGHT_OWL -> R.string.wrapped_arch_night_owl_title
                    WrappedStats.Archetype.EARLY_BIRD -> R.string.wrapped_arch_early_bird_title
                    WrappedStats.Archetype.WEEKEND -> R.string.wrapped_arch_weekend_title
                    WrappedStats.Archetype.LOYALIST -> R.string.wrapped_arch_loyalist_title
                    WrappedStats.Archetype.EXPLORER -> R.string.wrapped_arch_explorer_title
                    WrappedStats.Archetype.MARATHON -> R.string.wrapped_arch_marathon_title
                    WrappedStats.Archetype.LOCAL_HERO -> R.string.wrapped_arch_local_hero_title
                    WrappedStats.Archetype.ALL_ROUNDER -> R.string.wrapped_arch_all_rounder_title
                },
            ),
        accent = accent,
        chooserTitle = context.getString(R.string.wrapped_share_chooser),
    )
}

// --- Entry card used by Profile and the Recap screens ----------------------------------------

/** A tappable banner that opens [WrappedScreen]; shared by the Classic and Immersive entry points. */
@Composable
fun WrappedEntryCard(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val accent = AppAccent
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
            .background(
                Brush.horizontalGradient(
                    listOf(accent.copy(alpha = 0.38f), Color(0xFF241832), Color(0xFF141018)),
                ),
            )
            .pressable(0.98f, onClick = onClick)
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(44.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.30f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Rounded.Headphones, null, tint = Color.White, modifier = Modifier.size(22.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.wrapped_open), color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            Text(stringResource(R.string.wrapped_open_subtitle), color = Color.White.copy(alpha = 0.72f), fontSize = 12.sp)
        }
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = Color.White.copy(alpha = 0.8f))
    }
}
