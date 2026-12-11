package ng.heynaija.app.games.trivia

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.unit.dp
import kotlin.math.max
import ng.heynaija.app.api.TriviaLobby
import ng.heynaija.app.api.TriviaRound
import ng.heynaija.app.games.grouped
import ng.heynaija.app.theme.HeyNaija
import ng.heynaija.app.ui.Avatar
import ng.heynaija.app.ui.Card
import ng.heynaija.app.ui.SectionTitle

/*
 * A round's waiting room before its first question (ADR 0028 in the web repository): who is
 * waiting to play. The API keeps it; the round screen shows it and keeps it current through
 * its long-poll. The website does the same (apps/web/lib/trivia-lobby.ts in heynaija).
 */

/** "12 waiting", or none yet. */
internal fun lobbyTitle(lobby: TriviaLobby): String =
    if (lobby.waiting > 0) "${grouped(lobby.waiting)} waiting" else "Nobody waiting yet"

/** How many are waiting beyond the faces shown: "+N more". */
internal fun lobbyMore(lobby: TriviaLobby): Int = max(0, lobby.waiting - lobby.people.size)

/** Only the viewer is waiting so far. */
internal fun justYou(lobby: TriviaLobby): Boolean = lobby.waiting == 1 && lobby.people.firstOrNull()?.you == true

/**
 * The round to show after a reply. A new version or a question's text replaces it. A newer
 * waiting room alone changes only that, so an answer just sent stays on the screen until the
 * server's view has it too. [have] itself when nothing the screen shows has changed.
 */
internal fun nextRound(have: TriviaRound?, next: TriviaRound): TriviaRound = when {
    have == null || next.version != have.version || next.current?.prompt != have.current?.prompt -> next
    next.lobby != have.lobby -> have.copy(lobby = next.lobby)
    else -> have
}

/**
 * The waiting room on the round screen: how many are waiting, and their faces, the viewer
 * first and then the newest arrivals. The faces do not open profiles: leaving this screen
 * would leave the waiting room.
 */
@Composable
internal fun WaitingRoom(lobby: TriviaLobby) {
    val colors = HeyNaija.colors
    val more = lobbyMore(lobby)
    val faces = lobby.people.isNotEmpty() || more > 0
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionTitle(lobbyTitle(lobby), Modifier.semantics { heading() })
        Card {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                when {
                    justYou(lobby) -> Text("Just you so far. Others show here as they arrive.", style = MaterialTheme.typography.bodyMedium, color = colors.muted)
                    !faces -> Text("Players show here as they arrive.", style = MaterialTheme.typography.bodyMedium, color = colors.muted)
                }
                if (faces) {
                    // As many to a row as fit, as on the web: 4 on a 360 dp phone.
                    TileGrid(least = 64.dp, across = 8.dp, down = 12.dp) {
                        // Keyed, so a face keeps its picture as newcomers push it along.
                        for (p in lobby.people) key(p.handle) {
                            Tile(if (p.you) "You" else p.name) { Avatar(p.handle, p.avatar, size = 40.dp, modifier = Modifier.clearAndSetSemantics { }) }
                        }
                        if (more > 0) {
                            Tile("more", spoken = "and ${grouped(more)} more") {
                                Box(Modifier.size(40.dp).clip(CircleShape).background(colors.panel), contentAlignment = Alignment.Center) {
                                    Text("+${grouped(more)}", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = colors.ink, maxLines = 1)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** A face with a name under it on up to two lines, as on the web, read out once as one: the name, or [spoken]. */
@Composable
private fun Tile(name: String, spoken: String? = null, face: @Composable () -> Unit) {
    val reads = if (spoken != null) Modifier.clearAndSetSemantics { contentDescription = spoken } else Modifier.semantics(mergeDescendants = true) { }
    Column(reads, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        face()
        Text(
            name,
            style = MaterialTheme.typography.bodySmall,
            color = HeyNaija.colors.ink,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * Tiles in rows, as many to a row as fit at [least] wide, each widened so the rows fill the
 * width: the web's `repeat(auto-fill, minmax(64px, 1fr))`. Measured once, with no lazy grid,
 * as it sits in a list's item.
 */
@Composable
private fun TileGrid(least: Dp, across: Dp, down: Dp, content: @Composable () -> Unit) {
    Layout(content) { measurables, constraints ->
        val gap = across.roundToPx()
        val rowGap = down.roundToPx()
        val min = least.roundToPx()
        val width = if (constraints.hasBoundedWidth) constraints.maxWidth else max(0, (min + gap) * measurables.size - gap)
        val columns = max(1, (width + gap) / (min + gap))
        val cell = max(0, (width - gap * (columns - 1)) / columns)
        val rows = measurables.map { it.measure(Constraints.fixedWidth(cell)) }.chunked(columns)
        val heights = rows.map { row -> row.maxOf { it.height } }
        val height = heights.sum() + rowGap * max(0, rows.size - 1)
        layout(constraints.constrainWidth(width), constraints.constrainHeight(height)) {
            var y = 0
            rows.forEachIndexed { r, row ->
                row.forEachIndexed { c, tile -> tile.placeRelative(c * (cell + gap), y) }
                y += heights[r] + rowGap
            }
        }
    }
}
