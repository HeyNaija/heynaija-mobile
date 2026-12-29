package ng.heynaija.app.ui

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.snapping.SnapLayoutInfoProvider
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.roundToInt
import ng.heynaija.app.api.PostImage
import ng.heynaija.app.media.MediaOrigin

/** Between the pictures of a post. */
val MediaGap = 4.dp

/** The most of a post's width that one picture in a sliding row takes, so the next always shows at the edge. */
private const val WIDEST = 0.8f

/** The tallest a sliding row is, as a share of the post's width. */
private const val TALLEST = 0.75f

/** A first picture up to this wide shows whole; a wider one is cut at the sides rather than making the row a strip. */
private const val WHOLE_UP_TO = 20f / 17f

/** Two pictures fit side by side when together they are at most this many times wider than tall. */
private const val PAIR_UP_TO = 2f

/** One picture's width over its height: only beyond 9:16 or 2:1 is it cropped. */
fun pictureShape(image: PostImage): Float = (image.width.toFloat() / image.height).coerceIn(9f / 16f, 2f)

/**
 * How a post's two to four pictures are laid out, as X lays them out and as the web does
 * (lib/media-row.ts): two that fit side by side fill the width, each keeping its shape;
 * anything else [slides], every picture as tall as the others. [ratio] is the row's width
 * over its height, and [shapes] each picture's as the row shows it.
 */
data class MediaRow(val slides: Boolean, val ratio: Float, val shapes: List<Float>)

fun mediaRow(images: List<PostImage>): MediaRow {
    val shapes = images.map(::pictureShape)
    if (shapes.size == 2 && shapes.sum() <= PAIR_UP_TO) return MediaRow(slides = false, ratio = shapes.sum(), shapes = shapes)
    val ratio = 1f / minOf(TALLEST, WIDEST / minOf(shapes.first(), WHOLE_UP_TO))
    return MediaRow(slides = true, ratio = ratio, shapes = shapes.map { minOf(it, WIDEST * ratio) })
}

/**
 * The row that slides. It goes through the card's own side space, [side], to the card's
 * edges, so a picture cut off there says there is more; its first picture still lines up
 * with the text. Let go, it comes to rest with a picture in the middle, or at an end.
 * [origins], one per picture, are told how to bring theirs into view, for full screen to
 * shrink back into. [picture] draws one, given its place in the row.
 */
@Composable
internal fun SlidingPictures(row: MediaRow, side: Dp, origins: List<MediaOrigin>?, modifier: Modifier = Modifier, picture: @Composable (Int, Modifier) -> Unit) {
    val scroll = rememberScrollState()
    val density = LocalDensity.current
    val stops = remember(row, scroll, density) {
        with(density) { SlideStops(row.shapes, scroll, side.toPx(), MediaGap.toPx(), flick = 400.dp.toPx()) }
    }
    DisposableEffect(origins, stops) {
        origins?.forEachIndexed { i, origin -> origin.bringIntoView = { scroll.scrollTo(stops.stop(i).roundToInt()) } }
        onDispose { origins?.forEach { it.bringIntoView = null } }
    }
    Row(
        modifier
            .slideFrame(row.ratio, side)
            .onSizeChanged { stops.height = it.height }
            .nestedScroll(remember { KeepsItsSwipe() })
            .horizontalScroll(scroll, flingBehavior = rememberSnapFlingBehavior(stops))
            .padding(horizontal = side),
        horizontalArrangement = Arrangement.spacedBy(MediaGap),
    ) {
        row.shapes.forEachIndexed { i, shape -> picture(i, Modifier.fillMaxHeight().aspectRatio(shape, matchHeightConstraintsFirst = true)) }
    }
}

/** As tall as a row of [ratio] is for the post's width, up to [MediaMaxHeight], and [side] wider than the post at each side. */
private fun Modifier.slideFrame(ratio: Float, side: Dp): Modifier = layout { measurable, constraints ->
    val tallest = MediaMaxHeight.toPx()
    val width = if (constraints.hasBoundedWidth) constraints.maxWidth else (tallest * ratio).roundToInt()
    val height = minOf(width / ratio, tallest).roundToInt()
    val over = side.roundToPx()
    val placeable = measurable.measure(Constraints.fixed(width + 2 * over, height))
    layout(width, height) { placeable.place(-over, 0) }
}

/**
 * Where a sliding row may come to rest: with each picture in the middle, as far as the
 * row goes. A flick moves on to the next picture that way; let go slowly, the nearest one.
 * [side], [gap] and [flick] (a second) are in px.
 */
internal class SlideStops(
    private val shapes: List<Float>,
    private val at: () -> Float,
    private val viewport: () -> Int,
    private val end: () -> Int,
    private val side: Float,
    private val gap: Float,
    private val flick: Float,
) : SnapLayoutInfoProvider {
    constructor(shapes: List<Float>, scroll: ScrollState, side: Float, gap: Float, flick: Float) :
        this(shapes, { scroll.value.toFloat() }, { scroll.viewportSize }, { scroll.maxValue }, side, gap, flick)

    /** The row's height in px, once it is laid out: each picture's width follows from it. */
    var height = 0

    /** How far the row has slid with picture [i] in the middle. */
    fun stop(i: Int): Float {
        val before = shapes.take(i).fold(side) { x, shape -> x + shape * height + gap }
        return (before + shapes[i] * height / 2f - viewport() / 2f).coerceIn(0f, end().toFloat())
    }

    override fun calculateApproachOffset(velocity: Float, decayOffset: Float): Float = 0f

    override fun calculateSnapOffset(velocity: Float): Float {
        val now = at()
        val stops = shapes.indices.map(::stop)
        val to = when {
            velocity > flick -> stops.firstOrNull { it > now + 1f } ?: stops.last()
            velocity < -flick -> stops.lastOrNull { it < now - 1f } ?: stops.first()
            else -> stops.minBy { abs(it - now) }
        }
        return to - now
    }
}

/**
 * Keeps a swipe that has moved the row from also turning the page it is on (Home's feeds)
 * once the row comes to its end. A swipe that starts at the end is the page's.
 */
internal class KeepsItsSwipe : NestedScrollConnection {
    private var moved = false

    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        if (consumed.x != 0f) moved = true
        return if (moved) Offset(available.x, 0f) else Offset.Zero
    }

    override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
        val keep = moved
        moved = false
        return if (keep) Velocity(available.x, 0f) else Velocity.Zero
    }
}
