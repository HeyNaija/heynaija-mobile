package ng.heynaija.app.media

import androidx.compose.animation.core.animate
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitVerticalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.drag
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import ng.heynaija.app.nav.BackSwipe
import ng.heynaija.app.nav.LayerBack
import ng.heynaija.app.theme.Motion
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sign

/**
 * Where a picture or video sits in a post, kept up to date while it is laid out
 * ([mediaOrigin]), so that full screen grows from it and shrinks back into it, as
 * the phones' own photo apps do. [crop]: the post fills its frame with it and cuts
 * what does not fit; otherwise it shows whole inside the frame.
 */
@Stable
class MediaOrigin(val crop: Boolean = true) {
    /** Its frame, in the app's root. */
    var bounds: Rect? by mutableStateOf(null)

    /** Full screen is showing it, so the post leaves a gap where it goes back, rather than showing it twice. */
    var hidden by mutableStateOf(false)

    /** What the post drew, drawn large at once while full screen's larger picture loads. */
    var painter: Painter? by mutableStateOf(null)

    /** Slides the post's row of pictures to this one, when it is in one: full screen may have moved on to it. */
    var bringIntoView: (suspend () -> Unit)? = null
}

/** Keeps [origin] told where this is, and hides it while full screen shows it. */
fun Modifier.mediaOrigin(origin: MediaOrigin?): Modifier =
    if (origin == null) {
        this
    } else {
        onGloballyPositioned { origin.bounds = Rect(it.positionInRoot(), it.size.toSize()) }
            .graphicsLayer { alpha = if (origin.hidden) 0f else 1f }
    }

/** Something [aspect] wide for each unit tall, shown whole inside [box] and centred in it. */
fun fitInside(aspect: Float, box: Rect): Rect {
    if (aspect <= 0f || box.isEmpty) return box
    val width = minOf(box.width, box.height * aspect)
    val height = width / aspect
    return Rect(box.center.x - width / 2, box.center.y - height / 2, box.center.x + width / 2, box.center.y + height / 2)
}

/** Something [aspect] wide for each unit tall, filling [box] and centred on it: what does not fit is cut. */
fun fillCovering(aspect: Float, box: Rect): Rect {
    if (aspect <= 0f || box.isEmpty) return box
    val width = maxOf(box.width, box.height * aspect)
    val height = width / aspect
    return Rect(box.center.x - width / 2, box.center.y - height / 2, box.center.x + width / 2, box.center.y + height / 2)
}

/** This rect made [scale] times its size about its centre, then moved by [offset]. */
fun Rect.movedBy(offset: Offset, scale: Float): Rect {
    val width = this.width * scale
    val height = this.height * scale
    val centre = center + offset
    return Rect(centre.x - width / 2, centre.y - height / 2, centre.x + width / 2, centre.y + height / 2)
}

/**
 * A picture or video on its way between its post and full screen: shown through
 * [clip] (rounded by [corner] px), drawn at [content], [alpha] seen.
 */
@Immutable
data class HeroFrame(val clip: Rect, val content: Rect, val corner: Float, val alpha: Float)

/**
 * The frame [progress] of the way from the post ([from], with [corner] px corners) to
 * full screen ([to]), for something [aspect] wide for each unit tall. At the start it
 * is drawn as the post draws it, cut to its frame if [crop]; at the end, whole. With
 * no post to come from, it grows a little from the middle as it fades in, as a
 * phone's own screens open.
 */
fun heroFrame(from: Rect?, crop: Boolean, aspect: Float, to: Rect, progress: Float, corner: Float): HeroFrame {
    if (from == null || from.isEmpty) {
        val frame = lerp(to.movedBy(Offset.Zero, 0.9f), to, progress)
        return HeroFrame(frame, frame, 0f, progress)
    }
    val start = if (crop) fillCovering(aspect, from) else fitInside(aspect, from)
    return HeroFrame(lerp(from, to, progress), lerp(start, to, progress), corner * (1f - progress), 1f)
}

/**
 * The frame of a clip with Reduce Motion: it does not move or fade, since the player
 * is the platform's own view and fades with nothing. It stays in the post ([from])
 * while the screen behind darkens, and is [full] screen once that is done; closing,
 * it is back in the post at once while the screen lightens. With no post to come
 * from, it fades in place.
 */
fun cutFrame(from: Rect?, to: Rect, full: Boolean, progress: Float): HeroFrame = when {
    from == null || from.isEmpty -> HeroFrame(to, to, 0f, progress)
    full -> HeroFrame(to, to, 0f, 1f)
    else -> HeroFrame(from, from, 0f, 1f)
}

/**
 * Whether letting go of something dragged [distance] px (down is positive) while it
 * moved at [velocity] px a second closes it: a flick of at least [flick] px a second
 * the way it was dragged, or, slower, at least [far] px from where it started. A flick
 * back the other way keeps it open.
 */
fun closesOnRelease(distance: Float, velocity: Float, far: Float, flick: Float): Boolean {
    if (abs(velocity) >= flick) return distance != 0f && sign(velocity) == sign(distance)
    return abs(distance) >= far
}

/**
 * A full-screen picture or video moved by a finger, or by a back gesture, on its way
 * to closing or back to rest.
 */
@Stable
class HeroGesture {
    var offset by mutableStateOf(Offset.Zero)
    var scale by mutableFloatStateOf(1f)

    /** How far it is towards closing, 0 to 1: the black behind it fades as it goes. */
    var away by mutableFloatStateOf(0f)

    /** A finger or a back gesture has it. */
    var held by mutableStateOf(false)

    /** At rest, where full screen puts it. */
    val atRest: Boolean get() = !held && offset == Offset.Zero && scale == 1f

    /** Back to rest, after it was let go without closing. */
    suspend fun settle() = coroutineScope {
        val from = offset
        val fromScale = scale
        val fromAway = away
        animate(0f, 1f, animationSpec = Motion.settle) { f, _ ->
            offset = from * (1f - f)
            scale = fromScale + (1f - fromScale) * f
            away = fromAway * (1f - f)
        }
    }

    /** Follows a back gesture: smaller, and over towards the side it did not start from, as Android's own screens go back. */
    fun follow(swipe: BackSwipe, shift: Float) {
        held = true
        scale = 1f - 0.1f * swipe.progress
        offset = Offset((if (swipe.fromRight) -1f else 1f) * shift * swipe.progress, 0f)
        away = 0.3f * swipe.progress
    }
}

/**
 * A swipe up or down closes it, as on X: the picture or video follows the finger and
 * the black behind it fades. Let go far enough, or with a flick, and [onClose] is
 * told; otherwise it goes back. Only while [enabled] (not while a picture is zoomed).
 */
fun Modifier.swipeToClose(gesture: HeroGesture, enabled: () -> Boolean, onClose: () -> Unit): Modifier =
    pointerInput(gesture) {
        coroutineScope {
            awaitEachGesture {
                // Controls drawn over a video take the first touch to show themselves; this still sees it.
                val down = awaitFirstDown(requireUnconsumed = false)
                if (!enabled()) return@awaitEachGesture
                val tracker = VelocityTracker()
                tracker.addPosition(down.uptimeMillis, down.position)
                var anchor = down.position
                val start = awaitVerticalTouchSlopOrCancellation(down.id) { change, over ->
                    change.consume()
                    anchor = Offset(down.position.x, change.position.y - over)
                } ?: return@awaitEachGesture
                tracker.addPosition(start.uptimeMillis, start.position)
                gesture.held = true
                fun follow(position: Offset) {
                    val moved = position - anchor
                    val share = (abs(moved.y) / size.height).coerceIn(0f, 1f)
                    gesture.offset = moved
                    gesture.scale = 1f - 0.25f * share
                    gesture.away = (share * 2f).coerceIn(0f, 1f)
                }
                follow(start.position)
                drag(start.id) { change ->
                    change.consume()
                    tracker.addPosition(change.uptimeMillis, change.position)
                    follow(change.position)
                }
                gesture.held = false
                val velocity = tracker.calculateVelocity().y
                if (closesOnRelease(gesture.offset.y, velocity, far = size.height * 0.12f, flick = 1000.dp.toPx())) {
                    onClose()
                } else {
                    launch { gesture.settle() }
                }
            }
        }
    }

/**
 * Back for a full-screen picture or video: Android's predictive back and the
 * iPhone's swipe from the edge make it smaller as the finger moves, and it shrinks
 * back into its post when the gesture goes through, or springs back if not.
 */
@Composable
fun HeroBack(enabled: Boolean, gesture: HeroGesture, width: Float, onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    // Android's sideways move for a screen going back: a twentieth of the width, less 8dp.
    val shift = with(LocalDensity.current) { (width / 20f - 8.dp.toPx()).coerceAtLeast(0f) }
    LayerBack(
        enabled = enabled,
        onSwipe = { gesture.follow(it, shift) },
        onCancel = {
            gesture.held = false
            scope.launch { gesture.settle() }
        },
        onBack = {
            gesture.held = false
            onBack()
        },
    )
}

/**
 * Lays this out at [rect] (in its parent, read as it changes, without composing
 * again), for things that must really be that size: a video's player is the
 * platform's own view, which does not follow a drawn scale.
 */
fun Modifier.placedAt(rect: () -> Rect): Modifier = layout { measurable, constraints ->
    val r = rect()
    val width = r.width.roundToInt().coerceAtLeast(0)
    val height = r.height.roundToInt().coerceAtLeast(0)
    val placeable = measurable.measure(Constraints.fixed(width, height))
    layout(constraints.maxWidth, constraints.maxHeight) { placeable.place(r.left.roundToInt(), r.top.roundToInt()) }
}
