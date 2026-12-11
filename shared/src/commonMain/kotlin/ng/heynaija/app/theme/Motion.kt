package ng.heynaija.app.theme

import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween

/**
 * How things move when they open over the screen they came from (App.kt's layers):
 * a picture or video growing from where it was tapped, and a sheet rising. The web
 * has no motion tokens; these follow the platforms' own. Material's emphasised
 * easings, and close to the third of a second iOS takes to zoom a photo or raise a
 * sheet.
 */
object Motion {
    /** Fast to start and gentle to land: something arriving. */
    val Arrive = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)

    /** Gentle to start and fast to finish: something leaving. */
    val Leave = CubicBezierEasing(0.3f, 0f, 0.8f, 0.15f)

    /** Even both ways: something moving from one place to another on the screen. */
    val Move = CubicBezierEasing(0.2f, 0f, 0f, 1f)

    /** A picture or video growing from its post to full screen. */
    val grow: AnimationSpec<Float> = tween(340, easing = Move)

    /** And shrinking back into it. */
    val shrink: AnimationSpec<Float> = tween(300, easing = Move)

    /** A sheet rising from the bottom. */
    val rise: AnimationSpec<Float> = tween(360, easing = Arrive)

    /** A sheet going back down. */
    val fall: AnimationSpec<Float> = tween(240, easing = Leave)

    /** One page of a form changing to the next inside its sheet. */
    const val STEP_MS = 260

    /** What Reduce Motion gets instead of any of them: a fade. */
    val fade: AnimationSpec<Float> = tween(200)

    /** A picture, video or sheet let go before it closed, going back to its place. */
    val settle: AnimationSpec<Float> = spring(dampingRatio = 0.9f, stiffness = Spring.StiffnessMediumLow)
}
