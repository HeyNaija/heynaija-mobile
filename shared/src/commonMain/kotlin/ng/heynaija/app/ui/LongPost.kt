package ng.heynaija.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.unit.dp
import ng.heynaija.app.api.Post
import ng.heynaija.app.theme.HeyNaija

/** Plenty for one session; past it, the post opened longest ago is shortened again. */
const val SHOWN_IN_FULL_MAX = 500

/**
 * The long posts a member opened in place with "Show more", as on the web (its
 * DESIGN.md, "Long posts"). A post stays whole for the rest of the session: scrolled
 * away and back, in another list, or after opening it and coming back. Kept in
 * memory only.
 */
class ShownInFull(private val max: Int = SHOWN_IN_FULL_MAX) {
    // Read by the cards, so one that is shown whole is drawn again.
    private val ids = mutableStateMapOf<String, Unit>()
    private val order = ArrayDeque<String>()

    fun has(id: String): Boolean = ids.containsKey(id)

    fun show(id: String) {
        if (ids.containsKey(id)) return
        ids[id] = Unit
        order.addLast(id)
        if (order.size > max) ids.remove(order.removeFirst())
    }
}

/** What screen readers say for Show more, which the eye reads beside the post. */
fun showMoreLabel(post: Post): String =
    "Show more of this ${if (post.replyParentId != null) "reply" else "post"} by @${post.authorHandle}"

/**
 * Under a long post shortened in a list: shows the rest in the same card. A button
 * at least 48 dp tall, with its own label for TalkBack and VoiceOver; a tap
 * anywhere else on the card still opens the post.
 */
@Composable
internal fun ShowMore(post: Post, onClick: () -> Unit) {
    val label = showMoreLabel(post)
    Box(
        Modifier
            .heightIn(min = 48.dp)
            // One node for screen readers, a button with the full label, in place of the
            // tap's own and the words', which would be read twice.
            .clearAndSetSemantics {
                role = Role.Button
                contentDescription = label
                onClick { onClick(); true }
            }
            .clickable(onClick = onClick),
        contentAlignment = Alignment.CenterStart,
    ) {
        Text("Show more", style = MaterialTheme.typography.labelLarge, color = HeyNaija.colors.accentStrong)
    }
}
