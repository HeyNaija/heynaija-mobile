package ng.heynaija.app.games

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.launch
import ng.heynaija.app.AppState
import ng.heynaija.app.LocalApp
import ng.heynaija.app.reasonOf
import ng.heynaija.app.theme.HeyNaija
import ng.heynaija.app.ui.MenuRow

/**
 * Saves whether other members see your games on your profile (ADR 0028, 12 December 2026), then
 * asks `/v1/me` again so every screen has it. False when it did not save; the member is told why.
 */
suspend fun AppState.saveGamesOnProfile(show: Boolean): Boolean = try {
    api.setGamesOnProfile(show)
    refreshMe()
    true
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    say(reasonOf(e) ?: "That did not save. Try again.")
    false
}

/**
 * "Show my games on my profile": off for everyone until they turn it on. In Settings and on the
 * Chess screen, as on the web. Nothing from a server that does not know the choice.
 */
@Composable
fun GamesOnProfileSwitch() {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    val saved = app.me?.gamesOnProfile ?: return
    var on by remember(saved) { mutableStateOf(saved) }
    val colors = HeyNaija.colors
    fun change(value: Boolean) {
        on = value
        scope.launch { if (!app.saveGamesOnProfile(value)) on = !value }
    }
    MenuRow(
        "Show my games on my profile",
        detail = "Your Lichess name, your ratings and the game you are playing. When this is off, other members see only a Challenge button on your profile.",
        trailing = {
            // A gap, so a label that runs to two lines does not touch the switch.
            Switch(on, ::change, Modifier.padding(start = 12.dp), colors = SwitchDefaults.colors(checkedTrackColor = colors.accent, checkedThumbColor = colors.accentInk))
        },
    ) { change(!on) }
}
