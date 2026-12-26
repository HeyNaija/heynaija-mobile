package ng.heynaija.app.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlinx.coroutines.withContext
import ng.heynaija.app.platform.reducedMotionFade
import ng.heynaija.app.platform.rememberReducedMotion
import ng.heynaija.app.theme.Motion

/**
 * Where the tab bar is between whole and minimised, for what moves with it. Read it
 * while drawing (graphicsLayer), so a frame of it composes nothing.
 */
@Stable
class TabBarShift {
    val progress = Animatable(0f)
    internal var reduced by mutableStateOf(false)

    /** Whether any of the minimised bar is on screen. */
    val away: Boolean by derivedStateOf { progress.value > 0f }

    /** How far what floats over the bar drops once it is minimised. */
    var drop: Dp by mutableStateOf(0.dp)

    /** 0 in place, 1 moved. Under Reduce Motion it changes at once, while [alpha] is 0. */
    val moved: Float get() = if (!reduced) progress.value else if (progress.value >= 0.5f) 1f else 0f

    /** For what stays on screen: under Reduce Motion it fades out of one place and into the other. */
    val alpha: Float get() = if (reduced) abs(1f - 2f * progress.value) else 1f
}

val LocalTabBarShift = staticCompositionLocalOf { TabBarShift() }

@Composable
fun rememberTabBarShift(minimised: Boolean): TabBarShift {
    val shift = remember { TabBarShift() }
    val reduced = rememberReducedMotion()
    shift.reduced = reduced
    LaunchedEffect(minimised, reduced) {
        val to = if (minimised) 1f else 0f
        if (reduced) withContext(reducedMotionFade) { shift.progress.animateTo(to, Motion.fade) }
        else shift.progress.animateTo(to, if (minimised) Motion.fall else Motion.rise)
    }
    return shift
}
