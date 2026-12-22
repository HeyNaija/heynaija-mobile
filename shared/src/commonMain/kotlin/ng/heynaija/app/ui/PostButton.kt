package ng.heynaija.app.ui

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ng.heynaija.app.LocalApp
import ng.heynaija.app.TabRise
import ng.heynaija.app.nav.Tab
import ng.heynaija.app.theme.HeyNaija
import ng.heynaija.app.theme.Radii

/**
 * How far the post button is lifted for the tab bar's curve. A screen can be open in any
 * tab, and the button stands over the last two: under Profile the curve would cut into its
 * foot, and under Notifications, on a narrow phone, into its corner.
 */
fun postButtonLift(tab: Tab): Dp = if (tab == Tab.Me || tab == Tab.Notifications) TabRise else 0.dp

/** Room a list leaves under its last post, so the button never stands over it. */
@Composable
fun postButtonRoom(): Dp = 72.dp + postButtonLift(LocalApp.current.navigator.tab)

/** The button that starts a post, in the corner over the tab bar. [label] says where the post goes. */
@Composable
fun BoxScope.PostButton(label: String, onClick: () -> Unit) {
    val lift = postButtonLift(LocalApp.current.navigator.tab)
    FloatingActionButton(
        onClick = onClick,
        modifier = Modifier.align(Alignment.BottomEnd).padding(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 16.dp + lift),
        containerColor = HeyNaija.colors.accent,
        contentColor = HeyNaija.colors.accentInk,
        shape = Radii.card,
    ) { Icon(Icons.Pen, label, Modifier.size(22.dp)) }
}
