package ng.heynaija.app.ui

import ng.heynaija.app.platform.LocalTabBarClearance
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.util.lerp
import ng.heynaija.app.platform.TabButton
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ng.heynaija.app.theme.HeyNaija
import ng.heynaija.app.theme.Radii

/** Room a list leaves under its last post, so the button never stands over it. */
@Composable
fun postButtonRoom(): Dp = 72.dp

/** Material's floating button, across. */
private const val WHOLE = 56

/**
 * The button that starts a post, in the corner over the tab bar. As the bar makes room
 * it drops and turns into a circle the size of [TabButton], to pair with what stands in
 * the other corner. [label] says where the post goes.
 */
@Composable
fun BoxScope.PostButton(label: String, onClick: () -> Unit) {
    val shift = LocalTabBarShift.current
    FloatingActionButton(
        onClick = onClick,
        modifier = Modifier.align(Alignment.BottomEnd).padding(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 16.dp + LocalTabBarClearance.current)
            // The layer draws the shape and shadow, so changing them composes nothing.
            .graphicsLayer {
                val moved = shift.moved
                val scale = lerp(1f, TabButton.SIZE / WHOLE.toFloat(), moved)
                scaleX = scale
                scaleY = scale
                // As far from its side as TabButton is from the other, and level with it.
                translationX = -(TabButton.EDGE - 16 - (WHOLE - TabButton.SIZE) / 2).dp.toPx() * moved
                translationY = shift.drop.toPx() * moved
                alpha = shift.alpha
                shape = RoundedCornerShape(lerp(Radii.card.topStart.toPx(size, this), size.minDimension / 2, moved))
                clip = true
                shadowElevation = 6.dp.toPx()
            },
        containerColor = HeyNaija.colors.accent,
        contentColor = HeyNaija.colors.accentInk,
        shape = RectangleShape,
        elevation = FloatingActionButtonDefaults.elevation(0.dp, 0.dp, 0.dp, 0.dp),
    ) { Icon(Icons.Pen, label, Modifier.size(22.dp)) }
}
