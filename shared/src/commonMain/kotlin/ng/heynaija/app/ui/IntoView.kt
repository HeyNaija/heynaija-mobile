package ng.heynaija.app.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.offset
import ng.heynaija.app.platform.LocalTabBarClearance

/**
 * [bringIntoViewRequester], clear of the tab bar. The lists run under the bar, so what
 * sits behind it counts as in view and would not scroll. This asks for the bar's room
 * below it as well, and takes up no more space on the page.
 */
@Composable
fun Modifier.intoViewAboveTabBar(requester: BringIntoViewRequester): Modifier {
    val clearance = LocalTabBarClearance.current
    return layout { measurable, constraints ->
        val under = clearance.roundToPx()
        val placeable = measurable.measure(constraints.offset(vertical = under))
        layout(placeable.width, placeable.height - under) { placeable.place(0, 0) }
    }.bringIntoViewRequester(requester).padding(bottom = clearance)
}
