package ng.heynaija.app.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.LocalOverscrollFactory
import androidx.compose.foundation.OverscrollEffect
import androidx.compose.foundation.OverscrollFactory
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import kotlin.math.min
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import ng.heynaija.app.LocalApp
import ng.heynaija.app.theme.HeyNaija

/** How far the list must be pulled down for letting go to refresh. */
private val PullThreshold = 64.dp

/** How far down the list rests, with the bar above it, while the page loads. */
private val RefreshGap = 48.dp

/** The bar stays at least this long, so a quick load does not look like a flicker. */
private val ShortestRefresh = 500.milliseconds

/**
 * Pull to refresh, the same on every list in both apps, as in X's and Instagram's apps.
 *
 * Pulling down at the top of the list moves the list with the finger, and the green bar shows in
 * the space above it. Letting go past the threshold refreshes: the list rests a little way down,
 * with the bar pulsing, until the page has loaded. Letting go before it springs back.
 *
 * Only this answers a pull at the top. The list's own edge effect (the bounce on iPhone, the
 * stretch on Android) is kept off the top edge: it used to take some pulls for itself, and then
 * the cards moved but nothing refreshed. A fling that reaches the top bounces here instead. The
 * bottom edge keeps the platform's effect.
 *
 * [content] is the list. [refreshing] says whether a refresh is under way; [onRefresh] starts one.
 */
@Composable
fun PullToRefresh(
    refreshing: Boolean,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current
    val currentOnRefresh by rememberUpdatedState(onRefresh)
    val state = remember {
        PullRefreshState(
            scope = scope,
            threshold = with(density) { PullThreshold.toPx() },
            gap = with(density) { RefreshGap.toPx() },
            refreshing = refreshing,
            onRefresh = { currentOnRefresh() },
            onThreshold = { haptics.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate) },
        )
    }
    SideEffect { state.refreshing = refreshing }
    LaunchedEffect(state) {
        // Once the page has loaded, and the bar has had its moment, the list goes back up.
        snapshotFlow { state.held && !state.refreshing }.collectLatest { done ->
            if (done) {
                delay(state.shownLeft(ShortestRefresh))
                state.finish()
            }
        }
    }

    val pulse = remember { Animatable(0f) }
    LaunchedEffect(state) {
        snapshotFlow { state.held }.collectLatest { held ->
            if (held) {
                pulse.animateTo(1f, infiniteRepeatable(tween(650, easing = FastOutSlowInEasing), RepeatMode.Reverse))
            } else {
                pulse.animateTo(0f, tween(200))
            }
        }
    }

    val outer = LocalOverscrollFactory.current
    val factory = remember(outer) { outer?.let(::TopEdgeFactory) }
    val color = HeyNaija.colors.accent
    Box(
        modifier
            .fillMaxSize()
            .clipToBounds()
            .onSizeChanged { state.limit = it.height.toFloat() }
            .nestedScroll(state.connection)
            // The bar, in the space the list leaves. Read while drawing, so a drag recomposes nothing.
            .drawBehind { drawBar(state.offset, state.threshold, pulse.value, color) },
    ) {
        Box(Modifier.fillMaxSize().graphicsLayer { translationY = state.offset }, propagateMinConstraints = true) {
            CompositionLocalProvider(LocalOverscrollFactory provides factory) { content() }
        }
    }
}

/** Said when a pull's [reload] fails; what was shown stays. */
internal const val RELOAD_FAILED = "This could not be refreshed. Check your connection and try again."

/**
 * [PullToRefresh] for a list whose screen keeps no refreshing state of its own: the bar shows
 * while [reload] runs. If it fails, what was shown stays and a note says so.
 */
@Composable
fun PullToRefresh(
    reload: suspend () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    var refreshing by remember { mutableStateOf(false) }
    val currentReload by rememberUpdatedState(reload)
    PullToRefresh(
        refreshing = refreshing,
        onRefresh = {
            if (!refreshing) {
                refreshing = true
                scope.launch {
                    try {
                        currentReload()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        // Logcat on Android, the Xcode console on iOS.
                        println("HeyNaija: a pull could not refresh: $e")
                        app.say(RELOAD_FAILED)
                    } finally {
                        refreshing = false
                    }
                }
            }
        },
        modifier = modifier,
        content = content,
    )
}

/**
 * The bar: a thin line in the middle of the space above the list. It grows from 24 dp to 72 dp
 * with the pull and, while the page loads, keeps widening and narrowing.
 */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawBar(gap: Float, threshold: Float, pulse: Float, color: androidx.compose.ui.graphics.Color) {
    val height = 3.dp.toPx()
    if (gap < height * 2) return
    val pulled = (gap / threshold).coerceIn(0f, 1f)
    val resting = between(24.dp.toPx(), 72.dp.toPx(), pulled)
    val width = between(resting, size.width * 0.6f, pulse)
    drawRoundRect(
        color = color.copy(alpha = (pulled * 1.4f).coerceIn(0.25f, 1f)),
        topLeft = Offset((size.width - width) / 2, (gap - height) / 2),
        size = Size(width, height),
        cornerRadius = CornerRadius(height / 2),
    )
}

private fun between(from: Float, to: Float, fraction: Float) = from + (to - from) * fraction

/**
 * How a pull maps to the list's place. The list follows the finger with more give the further it
 * goes, as an iPhone list does past its edge. While a refresh is held, the first [gap] pixels move
 * one for one, as if the space above the list were part of it.
 */
internal object PullMath {
    /** How much the list moves for each pixel of finger at the start of a pull. */
    const val GIVE = 0.55f

    /** The list's place for [travel] pixels of finger, when it can move [limit] at most. */
    fun rubber(travel: Float, limit: Float): Float = limit * (1f - 1f / (travel * GIVE / limit + 1f))

    /** The finger travel that puts the list at [offset]. */
    fun unrubber(offset: Float, limit: Float): Float {
        val y = min(offset, limit * 0.99f)
        return (limit / GIVE) * y / (limit - y)
    }

    fun offsetFor(travel: Float, held: Boolean, gap: Float, limit: Float): Float = when {
        travel <= 0f -> 0f
        !held -> rubber(travel, limit)
        travel <= gap -> travel
        else -> gap + rubber(travel - gap, limit)
    }

    fun travelFor(offset: Float, held: Boolean, gap: Float, limit: Float): Float = when {
        offset <= 0f -> 0f
        !held -> unrubber(offset, limit)
        offset <= gap -> offset
        else -> gap + unrubber(offset - gap, limit)
    }
}

/**
 * What a pull is doing: how far the list is moved down ([offset]) and whether a refresh holds it
 * there ([held]). Lives as long as the list's screen.
 */
@Stable
internal class PullRefreshState(
    private val scope: CoroutineScope,
    val threshold: Float,
    val gap: Float,
    refreshing: Boolean,
    private val onRefresh: () -> Unit,
    private val onThreshold: () -> Unit = {},
    private val clock: TimeSource = TimeSource.Monotonic,
) {
    /** How far the list is moved down, in pixels. */
    var offset by mutableFloatStateOf(if (refreshing) gap else 0f)
        private set

    /** A pull asked for a refresh that has not finished: the list rests [gap] down. */
    var held by mutableStateOf(refreshing)
        private set

    /** The caller's word on whether a refresh is under way. */
    var refreshing by mutableStateOf(refreshing)

    /** The height of the list, which bounds how far it can be pulled. */
    var limit = 2_000f
        set(value) { field = value.coerceAtLeast(1f) }

    /** A finger moved the pull in this gesture. */
    private var dragging = false
    private var heldSince: TimeMark? = if (refreshing) clock.markNow() else null
    private var animation: Job? = null
    private var animatingTo = Float.NaN

    val connection: NestedScrollConnection = PullConnection(this)

    /**
     * The finger moved [delta] pixels (down is positive). Returns how much of it the pull took:
     * all of a pull down; of a push up, as much as it takes to put the list back.
     */
    fun drag(delta: Float): Float {
        if (delta == 0f || (delta < 0f && offset <= 0f)) return 0f
        stop()
        dragging = true
        val travel = PullMath.travelFor(offset, held, gap, limit)
        if (travel + delta <= 0f) {
            // Pushed all the way back: the pull gives up what it had, and the list scrolls on with the rest.
            offset = 0f
            return -travel
        }
        val before = offset
        offset = PullMath.offsetFor(travel + delta, held, gap, limit)
        if (!held && before < threshold && offset >= threshold) onThreshold()
        // All of it, to the last bit. Working it out as (travel + delta) - travel can come out a
        // rounding crumb short, and that crumb went on to the platform's edge effect. On iPhone the
        // bounce, once it holds anything at the top, takes every later pull for itself: the bar
        // stopped growing, the cards moved on without it, and nothing refreshed.
        return delta
    }

    /** A fling moved [delta] pixels up while the list was moved down: it goes back up one for one. */
    fun flingUp(delta: Float): Float {
        if (delta >= 0f || offset <= 0f) return 0f
        stop()
        val before = offset
        offset = (offset + delta).coerceAtLeast(0f)
        return offset - before
    }

    /**
     * The finger let go at [velocity] pixels a second (down is positive). Past the threshold, this
     * asks for a refresh. Returns the velocity used: a fling up is left to the list, which first
     * takes the pull back and then scrolls on.
     */
    fun release(velocity: Float): Float {
        if (!dragging) return 0f
        dragging = false
        if (!held && offset >= threshold) {
            held = true
            heldSince = clock.markNow()
            if (!refreshing) onRefresh()
        }
        if (velocity < 0f) return 0f
        settle()
        return velocity
    }

    /** A fling reached the top with [velocity] pixels a second left: the list bounces. */
    fun bounce(velocity: Float) {
        if (dragging || offset > 0f) return
        // Enough to see, never more than about 40 dp: a critically damped spring from rest peaks
        // at velocity / (e × √stiffness).
        val most = 40f * (gap / 48f) * 2.718f * 17.32f
        animateTo(0f, velocity.coerceAtMost(most), BounceSpring)
    }

    /** Puts the list where it rests: [gap] down while a refresh holds it, else at the top. */
    fun settle() {
        if (dragging) return
        val target = when {
            !held -> 0f
            offset > gap -> gap
            else -> return // within the space above the list, which stays where it is put
        }
        if (offset == target || animatingTo == target) return
        animateTo(target, 0f, SettleSpring)
    }

    /** How much longer the bar should stay, so it shows for at least [shortest]. */
    fun shownLeft(shortest: Duration): Duration {
        val since = heldSince?.elapsedNow() ?: return Duration.ZERO
        return (shortest - since).coerceAtLeast(Duration.ZERO)
    }

    /** The refresh has finished: the list goes back to the top, unless a finger holds it. */
    fun finish() {
        if (!held) return
        held = false
        heldSince = null
        settle()
    }

    private fun animateTo(target: Float, velocity: Float, spec: androidx.compose.animation.core.AnimationSpec<Float>) {
        stop()
        animatingTo = target
        animation = scope.launch {
            try {
                animate(offset, target, velocity, spec) { value, _ -> offset = value }
            } finally {
                animatingTo = Float.NaN
            }
        }
    }

    private fun stop() {
        animation?.cancel()
        animation = null
        animatingTo = Float.NaN
    }
}

private val SettleSpring = spring<Float>(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow)
private val BounceSpring = spring<Float>(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 300f)

/** Hears the list's scrolling before and after the list itself. */
private class PullConnection(private val state: PullRefreshState) : NestedScrollConnection {
    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
        // Pushing a pulled list back up comes before the list scrolls.
        if (available.y >= 0f || state.offset <= 0f) return Offset.Zero
        val used = if (source == NestedScrollSource.UserInput) state.drag(available.y) else state.flingUp(available.y)
        return Offset(0f, used)
    }

    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        // What the list could not take at its top is the pull.
        if (source != NestedScrollSource.UserInput || available.y <= 0f) return Offset.Zero
        return Offset(0f, state.drag(available.y))
    }

    override suspend fun onPreFling(available: Velocity): Velocity = Velocity(0f, state.release(available.y))

    override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
        if (available.y > 0f) {
            // A fling stopped at the top with speed to spare.
            state.bounce(available.y)
            return Velocity(0f, available.y)
        }
        state.settle()
        return Velocity.Zero
    }
}

/** Makes the lists inside [PullToRefresh] use [TopEdge] around the platform's edge effect. */
private data class TopEdgeFactory(val inner: OverscrollFactory) : OverscrollFactory {
    override fun createOverscrollEffect(): OverscrollEffect = TopEdge(inner.createOverscrollEffect())
}

/**
 * The platform's edge effect, kept off the top edge. Nothing left over at the top reaches it, from
 * a drag or a fling, so it neither bounces nor stretches there. What is left is still reported as
 * not used, so the list's fling stops at the top; [PullConnection] then bounces the list with the
 * speed left over. A drag's leftover at the top is the pull's, so normally there is none.
 *
 * This matters because the effect, once moved at the top, takes every drag down until it has
 * settled. On iPhone it also makes the list catch the next touch at once while it springs back, so
 * a swipe sideways to the next tab moved the list instead. A pull started then moved the cards and
 * never refreshed.
 */
internal class TopEdge(private val inner: OverscrollEffect) : OverscrollEffect {
    override fun applyToScroll(delta: Offset, source: NestedScrollSource, performScroll: (Offset) -> Offset): Offset {
        var hidden = 0f
        val used = inner.applyToScroll(delta, source) { available ->
            val scrolled = performScroll(available)
            val left = available.y - scrolled.y
            if (left > 0f) {
                hidden += left
                scrolled + Offset(0f, left)
            } else {
                scrolled
            }
        }
        return used - Offset(0f, hidden)
    }

    override suspend fun applyToFling(velocity: Velocity, performFling: suspend (Velocity) -> Velocity) =
        inner.applyToFling(velocity, performFling)

    override val isInProgress: Boolean get() = inner.isInProgress

    override val node: DelegatableNode get() = inner.node
}
