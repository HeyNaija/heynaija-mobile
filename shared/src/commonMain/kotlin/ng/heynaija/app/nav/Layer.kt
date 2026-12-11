package ng.heynaija.app.nav

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.navigationevent.NavigationEvent
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.NavigationEventTransitionState
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import kotlinx.coroutines.withContext
import ng.heynaija.app.platform.reducedMotionFade
import ng.heynaija.app.theme.Motion

/**
 * A layer's coming and going (App.kt draws them over the page). [visible] is false
 * while it leaves: it is closed already, and draws its way out before [gone] lets
 * it go. [instant]: it was open when the app's screens were made again (Android,
 * when the phone turns), so it shows at once rather than opening a second time.
 */
@Immutable
class Layer(val visible: Boolean, val instant: Boolean, val gone: () -> Unit)

/**
 * How far a layer is open, from 0 (closed, back where it came from) to 1. It opens
 * with [open] when it is first drawn and [ready], and closes with [close] once it
 * is no longer [Layer.visible]; then, after [beforeGone], it tells the app it has
 * gone. Reduce Motion fades both ways ([reducedMotionFade]).
 */
@Composable
fun rememberLayerProgress(
    layer: Layer,
    open: AnimationSpec<Float>,
    close: AnimationSpec<Float>,
    reduced: Boolean,
    ready: Boolean = true,
    beforeGone: suspend () -> Unit = {},
): Animatable<Float, *> {
    val progress = remember { Animatable(if (layer.instant) 1f else 0f) }
    val gone by rememberUpdatedState(layer.gone)
    val last by rememberUpdatedState(beforeGone)
    LaunchedEffect(layer.visible, ready) {
        suspend fun go(to: Float, spec: AnimationSpec<Float>) {
            if (reduced) withContext(reducedMotionFade) { progress.animateTo(to, Motion.fade) } else progress.animateTo(to, spec)
        }
        if (layer.visible) {
            if (ready) go(1f, open)
        } else {
            go(0f, close)
            last()
            gone()
        }
    }
    return progress
}

/** How far a back gesture has gone (0 to 1), and whether it started at the right edge of the screen. */
@Immutable
data class BackSwipe(val progress: Float, val fromRight: Boolean)

/**
 * Back for a layer, with the gesture's progress where the phone gives one: Android's
 * predictive back, and the iPhone's swipe from the edge, which Compose Multiplatform
 * sends here too. [onSwipe] follows the finger, [onCancel] is told when it is let go
 * without going back, and [onBack] when it goes back, or Back is pressed.
 */
@Composable
fun LayerBack(enabled: Boolean, onSwipe: (BackSwipe) -> Unit, onCancel: () -> Unit, onBack: () -> Unit) {
    val state = rememberNavigationEventState<NavigationEventInfo>(NavigationEventInfo.None)
    val swipe by rememberUpdatedState(onSwipe)
    LaunchedEffect(state) {
        snapshotFlow { state.transitionState }.collect { transition ->
            if (transition is NavigationEventTransitionState.InProgress && transition.direction == NavigationEventTransitionState.TRANSITIONING_BACK) {
                val event = transition.latestEvent
                swipe(BackSwipe(event.progress.coerceIn(0f, 1f), event.swipeEdge == NavigationEvent.EDGE_RIGHT))
            }
        }
    }
    NavigationBackHandler(state, isBackEnabled = enabled, onBackCancelled = onCancel, onBackCompleted = onBack)
}
