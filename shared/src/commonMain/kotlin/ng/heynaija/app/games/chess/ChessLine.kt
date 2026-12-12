package ng.heynaija.app.games.chess

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.launch
import ng.heynaija.app.Account
import ng.heynaija.app.LocalApp
import ng.heynaija.app.api.ChessMember
import ng.heynaija.app.games.saveGamesOnProfile
import ng.heynaija.app.nav.Route
import ng.heynaija.app.theme.HeyNaija
import ng.heynaija.app.ui.Icons
import ng.heynaija.app.ui.SecondaryButton

/**
 * A member's chess on their profile, for a viewer with Games: their Lichess name
 * and ratings, the game they are playing now, and Challenge. Nothing at all when
 * they have not connected Lichess, the viewer may not see them, or Games is off:
 * the API gives the same 404 for each. While they keep their games off their
 * profile (ADR 0028, 12 December 2026), others get only Challenge, when they could
 * challenge them, and they see their own line with Show them.
 */
@Composable
fun ChessLine(handle: String, self: Boolean) {
    val app = LocalApp.current
    if (app.me?.has("games") != true) return
    val scope = rememberCoroutineScope()
    // Asked again when the member changes their own choice elsewhere (Settings, the Chess screen).
    val account by app.account.collectAsStateWithLifecycle()
    val ownChoice = if (self) (account as? Account.SignedIn)?.me?.gamesOnProfile else null
    var member by remember(handle) { mutableStateOf<ChessMember?>(null) }
    LaunchedEffect(handle, ownChoice) {
        member = try {
            app.api.chessMember(handle)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }
    val chess = member ?: return
    val colors = HeyNaija.colors
    val name = chess.username
    // Their games are hidden: the API sends only the way to challenge them, and only when that would work.
    if (name == null && (self || !chess.canChallenge)) return
    Column {
        Spacer(Modifier.height(12.dp))
        HorizontalDivider(color = colors.line)
        if (name == null) {
            Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Chess, null, Modifier.size(18.dp), tint = colors.muted)
                Spacer(Modifier.width(8.dp))
                SecondaryButton("Challenge to chess", { app.navigator.push(Route.Chess(opponent = handle)) })
            }
            return@Column
        }
        Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Chess, null, Modifier.size(18.dp), tint = colors.muted)
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                Text("$name on Lichess", style = MaterialTheme.typography.bodyMedium, color = colors.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                ratingsLine(chess.ratings)?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = colors.muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
            if (!self && chess.canChallenge) {
                Spacer(Modifier.width(8.dp))
                SecondaryButton("Challenge", { app.navigator.push(Route.Chess(opponent = handle)) })
            }
        }
        chess.playing?.let { game ->
            Text(
                "Playing now · Watch",
                Modifier.padding(top = 8.dp).clickable { app.navigator.push(Route.ChessGame(game.id)) },
                style = MaterialTheme.typography.labelLarge,
                color = colors.accentStrong,
            )
        }
        // Only the member gets their own line with `shown` off.
        if (!chess.shown) {
            var saving by remember { mutableStateOf(false) }
            Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Your games are hidden from your profile.", Modifier.weight(1f, fill = false), style = MaterialTheme.typography.bodySmall, color = colors.muted)
                TextButton(
                    onClick = {
                        saving = true
                        scope.launch {
                            if (app.saveGamesOnProfile(true)) member = chess.copy(shown = true)
                            saving = false
                        }
                    },
                    enabled = !saving,
                ) {
                    Text(if (saving) "Showing…" else "Show them", style = MaterialTheme.typography.labelLarge, color = colors.accentStrong)
                }
            }
        }
    }
}
