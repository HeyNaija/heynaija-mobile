package ng.heynaija.app.gists

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import ng.heynaija.app.LocalApp
import ng.heynaija.app.api.GistView
import ng.heynaija.app.api.Person
import ng.heynaija.app.nav.Route
import ng.heynaija.app.platform.TabButton
import ng.heynaija.app.theme.HeyNaija
import ng.heynaija.app.ui.Avatar
import ng.heynaija.app.ui.Icons

/** How long someone stays after they stop, so the face does not change between their words. */
private const val HOLD_MS = 2_000L

private fun onStage(view: GistView): List<Person> = listOf(view.host) + view.speakers.map { it.person }

/** Who on stage is speaking, or null: the one already [showing] for as long as they go on, so two at once do not flicker. */
fun talking(view: GistView, state: GistState, showing: String?): Person? {
    val speaking = onStage(view).filter { it.id in state.speaking && it.id in state.mics }
    return speaking.find { it.id == showing } ?: speaking.firstOrNull()
}

/**
 * [GistBar] while the tab bar is minimised: the Gist the member is in as one round
 * button, showing who is speaking, or the host when nobody is. Its badge says whether
 * the member's own microphone is on. A tap leads back to the room; leaving is for the
 * whole bar, so nobody leaves by accident.
 */
@Composable
fun GistFace(room: GistRoom, modifier: Modifier = Modifier) {
    val app = LocalApp.current
    val state by room.state.collectAsStateWithLifecycle()
    val view = state.view ?: return
    GistFace(view, state, controlsFor(view, app.me?.mayTakeStage == true).mic, modifier) { app.navigator.returnTo(Route.Gist(room.id)) }
}

@Composable
private fun GistFace(view: GistView, state: GistState, mayUseMic: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val colors = HeyNaija.colors
    var last by remember { mutableStateOf<Person?>(null) }
    val now = talking(view, state, last?.id)
    LaunchedEffect(now?.id) {
        if (now == null) delay(HOLD_MS)
        last = now
    }
    val face = now ?: last?.takeIf { it in onStage(view) } ?: view.host
    val says = "Go back to the Gist: ${view.title}" + if (now != null) ". ${now.name} is speaking" else ""
    Box(modifier.size(TabButton.SIZE.dp)) {
        Box(
            Modifier
                .matchParentSize()
                .shadow(6.dp, CircleShape)
                .clip(CircleShape)
                .background(colors.surface)
                .border(1.dp, colors.lineStrong, CircleShape)
                .clickable(role = Role.Button, onClick = onClick)
                .semantics { contentDescription = says }
                .then(if (now != null && state.hearing) Modifier.speakingRing(colors.accent) else Modifier),
            contentAlignment = Alignment.Center,
        ) {
            Avatar(face.handle, null, 42.dp, Modifier.alpha(if (state.hearing) 1f else 0.35f))
            if (!state.hearing) Icon(Icons.PlayFilled, null, Modifier.size(22.dp), tint = colors.ink)
        }
        if (mayUseMic) {
            Box(
                Modifier
                    .align(Alignment.BottomEnd)
                    .size(20.dp)
                    .clip(CircleShape)
                    .background(if (state.micOn) colors.accent else colors.surface)
                    .border(1.dp, colors.lineStrong, CircleShape)
                    .padding(3.dp),
            ) {
                Icon(if (state.micOn) Icons.Mic else Icons.MicOff, if (state.micOn) "Your microphone is on" else "Your microphone is off", tint = if (state.micOn) colors.accentInk else colors.muted)
            }
        }
    }
}
