package ng.heynaija.app.ui

import androidx.compose.foundation.OverscrollEffect
import androidx.compose.runtime.MonotonicFrameClock
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.unit.Velocity
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalCoroutinesApi::class)
class PullToRefreshTest {
    // As on a 3× phone: a 64 dp threshold, a 48 dp gap and an 800 dp list.
    private val threshold = 192f
    private val gap = 144f

    /** Frames every 16 ms of the test's own clock, so springs run without a screen. */
    private class Frames(private val test: TestScope) : MonotonicFrameClock {
        override suspend fun <R> withFrameNanos(onFrame: (Long) -> R): R {
            delay(16)
            return onFrame(test.testScheduler.currentTime * 1_000_000)
        }
    }

    private class Pull(val state: PullRefreshState) {
        var refreshes = 0
        var ticks = 0
    }

    private fun TestScope.pull(refreshing: Boolean = false): Pull {
        lateinit var pull: Pull
        val state = PullRefreshState(
            scope = CoroutineScope(backgroundScope.coroutineContext + Frames(this)),
            threshold = threshold,
            gap = gap,
            refreshing = refreshing,
            onRefresh = { pull.refreshes++ },
            onThreshold = { pull.ticks++ },
            clock = testScheduler.timeSource,
        )
        state.limit = 2_400f
        pull = Pull(state)
        return pull
    }

    /** Springs run in the background, which the test's own idling ignores, so give them time. */
    private fun TestScope.springsSettle() = advanceTimeBy(3_000)

    /** Drags down in 10 px steps, as a finger does over several frames. */
    private fun PullRefreshState.dragDown(pixels: Int) = repeat(pixels / 10) { drag(10f) }

    @Test
    fun theListFollowsTheFingerWithGive() = runTest {
        val state = pull().state

        state.drag(10f)
        assertTrue(abs(state.offset - 5.5f) < 0.1f, "the first pixels move the list about half as far: ${state.offset}")
        var last = state.offset
        var lastStep = last
        repeat(30) {
            state.drag(10f)
            val step = state.offset - last
            assertTrue(step > 0f, "every pixel down moves the list down")
            assertTrue(step <= lastStep, "the further it goes, the more it gives")
            last = state.offset
            lastStep = step
        }
    }

    @Test
    fun aShortPullSpringsBackWithoutRefreshing() = runTest {
        val pull = pull()
        val state = pull.state

        state.dragDown(200)
        assertTrue(state.offset in 1f..threshold)
        assertEquals(0f, state.release(0f))
        springsSettle()

        assertEquals(0, pull.refreshes)
        assertEquals(0, pull.ticks)
        assertFalse(state.held)
        assertEquals(0f, state.offset)
    }

    @Test
    fun aLongPullRefreshesOnceAndRestsBelowTheBar() = runTest {
        val pull = pull()
        val state = pull.state

        state.dragDown(600)
        assertTrue(state.offset > threshold)
        assertEquals(1, pull.ticks, "one tick when the pull passes the threshold")
        assertEquals(0, pull.refreshes, "nothing happens until the finger lets go")

        assertEquals(500f, state.release(500f), "a pull down's speed is the pull's")
        springsSettle()
        assertEquals(1, pull.refreshes)
        assertTrue(state.held)
        assertEquals(gap, state.offset)

        // Another pull while it loads asks for nothing more.
        state.refreshing = true
        state.dragDown(600)
        state.release(0f)
        springsSettle()
        assertEquals(1, pull.refreshes)
        assertEquals(gap, state.offset)

        state.refreshing = false
        state.finish()
        springsSettle()
        assertFalse(state.held)
        assertEquals(0f, state.offset)
    }

    @Test
    fun theBarShowsForAtLeastAMoment() = runTest {
        val state = pull().state

        state.dragDown(600)
        state.release(0f)
        assertEquals(500.milliseconds, state.shownLeft(500.milliseconds))
        advanceTimeBy(200)
        assertEquals(300.milliseconds, state.shownLeft(500.milliseconds))
        advanceTimeBy(1_000)
        assertEquals(kotlin.time.Duration.ZERO, state.shownLeft(500.milliseconds))
    }

    @Test
    fun pushingBackUpTakesOnlyWhatThePullMoved() = runTest {
        val state = pull().state

        state.dragDown(300)
        val used = state.drag(-1_000f)

        assertEquals(-300f, used, 0.5f, "the rest of the push scrolls the list")
        assertEquals(0f, state.offset)
        assertEquals(0f, state.drag(-10f), "a list at the top scrolls on as usual")
    }

    @Test
    fun whileRefreshingTheSpaceAboveTheListMovesOneForOne() = runTest {
        val state = pull(refreshing = true).state
        assertTrue(state.held)
        assertEquals(gap, state.offset)

        assertEquals(-50f, state.drag(-50f))
        assertEquals(gap - 50f, state.offset)
        state.release(0f)
        springsSettle()
        assertEquals(gap - 50f, state.offset, "it stays where it is put, like part of the list")

        state.drag(50f)
        assertEquals(gap, state.offset, 0.01f)
        state.drag(50f)
        assertTrue(state.offset < gap + 50f, "past the space, the pull gives again")
        state.release(0f)
        springsSettle()
        assertEquals(gap, state.offset)
    }

    @Test
    fun aFingerCatchesTheSpringWhereItIs() = runTest {
        val state = pull().state

        state.dragDown(200)
        state.release(0f)
        advanceTimeBy(48)
        val caught = state.offset
        assertTrue(caught > 0f && caught < 110f, "half way back: $caught")

        state.drag(1f)
        assertTrue(abs(state.offset - caught) < 1f, "no jump when caught")
        advanceTimeBy(500)
        assertTrue(abs(state.offset - caught) < 1f, "the spring has let go")
    }

    @Test
    fun aFlingUpFromAPullIsLeftToTheList() = runTest {
        val state = pull().state

        state.dragDown(200)
        val before = state.offset
        assertEquals(0f, state.release(-3_000f))
        assertEquals(-30f, state.flingUp(-30f))
        assertEquals(before - 30f, state.offset, 0.01f)
        assertEquals(-(before - 30f), state.flingUp(-1_000f), 0.01f)
        assertEquals(0f, state.offset)
    }

    @Test
    fun aFlingThatReachesTheTopBouncesALittle() = runTest {
        val state = pull().state
        var highest = 0f

        state.bounce(20_000f)
        repeat(60) {
            advanceTimeBy(16)
            highest = maxOf(highest, state.offset)
        }
        springsSettle()

        assertTrue(highest > 10f, "it bounces: $highest")
        assertTrue(highest <= gap * 40f / 48f + 1f, "never more than about 40 dp: $highest")
        assertEquals(0f, state.offset)
    }

    @Test
    fun theConnectionTakesWhatTheListLeavesAtTheTop() = runTest {
        val state = pull().state
        val connection = state.connection

        // The list was just below the top: it took 20 px, and the pull takes the other 30.
        val taken = connection.onPostScroll(Offset(0f, 20f), Offset(0f, 30f), NestedScrollSource.UserInput)
        assertEquals(Offset(0f, 30f), taken)
        assertTrue(state.offset > 0f)

        // A fling's leftover is not a pull.
        assertEquals(Offset.Zero, connection.onPostScroll(Offset.Zero, Offset(0f, 30f), NestedScrollSource.SideEffect))
        // A push up is the pull's before the list's, while the list is moved down.
        assertTrue(connection.onPreScroll(Offset(0f, -5f), NestedScrollSource.UserInput).y < 0f)
        assertEquals(Velocity.Zero, connection.onPreFling(Velocity(0f, -100f)))
    }

    @Test
    fun theMathRoundTrips() {
        for (held in listOf(false, true)) {
            for (travel in listOf(0f, 1f, 50f, 144f, 300f, 2_000f)) {
                val offset = PullMath.offsetFor(travel, held, gap, 2_400f)
                assertEquals(travel, PullMath.travelFor(offset, held, gap, 2_400f), 0.05f + travel * 0.0001f)
            }
        }
    }

    /** Stands in for the platform's edge effect, and notes what it was left with. */
    private class PlatformEffect : OverscrollEffect {
        val leftovers = mutableListOf<Float>()
        override fun applyToScroll(delta: Offset, source: NestedScrollSource, performScroll: (Offset) -> Offset): Offset {
            val used = performScroll(delta)
            leftovers += delta.y - used.y
            return delta // it takes whatever is left, as the bounce and the stretch do
        }
        override suspend fun applyToFling(velocity: Velocity, performFling: suspend (Velocity) -> Velocity) {
            performFling(velocity)
        }
        override val isInProgress = false
        override val node: DelegatableNode = object : Modifier.Node() {}
    }

    @Test
    fun theTopEdgeIsKeptFromThePlatformsEffect() {
        val platform = PlatformEffect()
        val edge = TopEdge(platform)
        val atTheTop: (Offset) -> Offset = { Offset.Zero }

        // A fling reaching the top: the effect never sees it, and the list is told it was not used, so its fling stops.
        assertEquals(Offset.Zero, edge.applyToScroll(Offset(0f, 40f), NestedScrollSource.SideEffect, atTheTop))
        assertEquals(listOf(0f), platform.leftovers)

        // A drag left over at the top does not reach it either.
        assertEquals(Offset.Zero, edge.applyToScroll(Offset(0f, 40f), NestedScrollSource.UserInput, atTheTop))
        assertEquals(listOf(0f, 0f), platform.leftovers)

        // At the bottom, the effect gets what is left, as before.
        edge.applyToScroll(Offset(0f, -40f), NestedScrollSource.SideEffect, atTheTop)
        edge.applyToScroll(Offset(0f, -40f), NestedScrollSource.UserInput, atTheTop)
        assertEquals(listOf(0f, 0f, -40f, -40f), platform.leftovers)

        // Scrolling that the list takes passes straight through.
        assertEquals(Offset(0f, 25f), edge.applyToScroll(Offset(0f, 25f), NestedScrollSource.SideEffect) { it })
    }

    /**
     * Like the iPhone's bounce: once it holds anything at the top, it takes every later drag down
     * for itself, and the list underneath sees none of it.
     */
    private class Bounce : OverscrollEffect {
        var held = 0f
        override fun applyToScroll(delta: Offset, source: NestedScrollSource, performScroll: (Offset) -> Offset): Offset {
            if (held > 0f && delta.y > 0f) {
                held += delta.y
                return delta
            }
            held += delta.y - performScroll(delta).y
            return delta
        }
        override suspend fun applyToFling(velocity: Velocity, performFling: suspend (Velocity) -> Velocity) {
            performFling(velocity)
        }
        override val isInProgress get() = held > 0f
        override val node: DelegatableNode = object : Modifier.Node() {}
    }

    @Test
    fun aLongPullInSmallStepsStaysThePulls() = runTest {
        val pull = pull()
        val bounce = Bounce()
        val edge = TopEdge(bounce)
        // A finger on a 120 Hz screen: hundreds of small, uneven steps. Each one the list cannot
        // take at its top goes to the pull.
        repeat(400) { i ->
            val step = 0.7f + (i % 7) * 0.31f
            edge.applyToScroll(Offset(0f, step), NestedScrollSource.UserInput) { available ->
                val used = pull.state.drag(available.y)
                assertEquals(available.y, used, "step $i")
                Offset(0f, used)
            }
        }

        assertEquals(0f, bounce.held, "the bounce was never moved")
        assertFalse(bounce.isInProgress)
        assertTrue(pull.state.offset > threshold)
        pull.state.release(0f)
        assertEquals(1, pull.refreshes)
        springsSettle()
    }
}
