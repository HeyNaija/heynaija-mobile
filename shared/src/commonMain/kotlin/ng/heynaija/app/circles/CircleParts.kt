package ng.heynaija.app.circles

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import ng.heynaija.app.AppState
import ng.heynaija.app.LocalApp
import ng.heynaija.app.api.ApiException
import ng.heynaija.app.api.Circle
import ng.heynaija.app.api.CircleAnswer
import ng.heynaija.app.api.CircleRefusal
import ng.heynaija.app.api.SchoolPeoplePage
import ng.heynaija.app.nav.Route
import ng.heynaija.app.schools.EmptyState
import ng.heynaija.app.schools.Panel
import ng.heynaija.app.theme.HeyNaija
import ng.heynaija.app.theme.Radii
import ng.heynaija.app.ui.Icons
import ng.heynaija.app.ui.PrimaryButton

// What the three circle screens share (the web's circles/_components/circle-parts.tsx):
// the API calls they make, how a failure reads, the lock mark, the privacy line, and the
// panels for a circle that is not open to the member.


/**
 * The circle whose screen a post card is on, or null. Its posts there leave out the circle's
 * name: the screen says it. Each screen gives its own, so a screen sliding away keeps its cards
 * as they were while the next one comes in.
 */
val LocalOnCircle = staticCompositionLocalOf<String?> { null }

/**
 * What the circle screens ask of the API, as plain functions, so their view models can
 * be tried without a server. [scope] runs the member's actions (leave, join, follow,
 * hide), so leaving the screen does not cut one off: the app's own scope.
 */
class CircleCalls(
    val circles: suspend () -> List<Circle>,
    val circle: suspend (id: String) -> CircleAnswer<Circle>,
    val people: suspend (id: String, cursor: String?) -> CircleAnswer<SchoolPeoplePage>,
    val leave: suspend (id: String) -> Unit,
    val join: suspend (id: String) -> Unit,
    val setFollowing: suspend (id: String, on: Boolean) -> Unit,
    val setFollow: suspend (handle: String, on: Boolean) -> Unit,
    /** "I don't know this person", at the circle's school. */
    val hide: suspend (slug: String, handle: String) -> Unit,
    /** Shows [handle] at the school again. */
    val show: suspend (slug: String, handle: String) -> Unit,
    val say: (String) -> Unit,
    val scope: CoroutineScope,
)

/** The app's API behind [CircleCalls]. */
fun AppState.circleCalls(): CircleCalls = CircleCalls(
    circles = { api.circles() },
    circle = { api.circle(it) },
    people = { id, cursor -> api.circlePeople(id, cursor) },
    leave = { api.leaveCircle(it) },
    join = { api.joinCircle(it) },
    setFollowing = { id, on -> api.setCircleFollowing(id, on) },
    setFollow = { handle, on -> api.setFollow(handle, on) },
    hide = { slug, handle -> api.hideSchoolPerson(slug, handle) },
    show = { slug, handle -> api.showSchoolPeople(slug, handle) },
    say = ::say,
    scope = scope,
)

/** Find your set is off for the member: the API answers 404 with no code, as for the rest of it. */
fun circlesNotOpen(e: Throwable): Boolean = e is ApiException && e.status == 404 && e.code == null

/** A refusal the API threw rather than answered (Your circles' `adults_only`), or null. */
fun circleRefusalOf(e: Throwable): CircleRefusal? =
    (e as? ApiException)?.takeIf { it.status == 403 }?.let { CircleRefusal.of(it.code) }

/** What a circle's screen says when Leave, Join again or the Following switch did not go through. */
fun circleDoneOf(e: Throwable): CircleDone =
    if (e is ApiException && e.status == 429) CircleDone.Busy else CircleDone.Failed

/** The lock on the sage wash, beside a circle's name (the web's `.circle-mark`). Decorative: the words beside it say what it is. */
@Composable
internal fun CircleMark(size: Dp, small: Boolean = false) {
    val colors = HeyNaija.colors
    val shape = if (small) Radii.control else Radii.card
    Box(
        Modifier
            .size(size)
            .clip(shape)
            .background(colors.accentSoft)
            .border(1.dp, colors.accent.copy(alpha = 0.12f), shape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(Icons.Lock, null, Modifier.size(if (small) 18.dp else 22.dp), tint = colors.accentStrong)
    }
}

/** Who can see what is posted in [circle], with the lock (the web's `.circle-privacy`). The words say it, so the lock is not read out. */
@Composable
internal fun PrivacyLine(circle: Circle, modifier: Modifier = Modifier) {
    val colors = HeyNaija.colors
    Row(
        modifier
            .fillMaxWidth()
            .clip(Radii.control)
            .background(colors.panel)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Icon(Icons.Lock, null, Modifier.padding(top = 2.dp).size(16.dp), tint = colors.accentStrong)
        Spacer(Modifier.width(8.dp))
        Text(circlePrivacyText(circle), style = MaterialTheme.typography.bodyMedium, color = colors.muted)
    }
}

/** A boxed line in the sage wash that stays (the web's `.notice` without `role="status"`): not read out as it appears. */
@Composable
internal fun Notice(text: String, modifier: Modifier = Modifier) {
    val colors = HeyNaija.colors
    Text(
        text,
        modifier
            .fillMaxWidth()
            .clip(Radii.control)
            .background(colors.accentSoft)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        style = MaterialTheme.typography.bodyMedium,
        color = colors.brandDeep,
    )
}

/**
 * A circle that is not open to the member (the web's CircleRefused): not theirs (or
 * not there), left, or not for under-18s. Never any of its posts or people. Someone
 * who left it gets Join again; someone not in it, the way to Find your set.
 */
@Composable
internal fun RefusedPanel(refusal: CircleRefusal, joining: Boolean, onJoin: () -> Unit, modifier: Modifier = Modifier) {
    val navigator = LocalApp.current.navigator
    val words = circleRefusalWords(refusal)
    Panel(modifier) {
        EmptyState(Icons.Lock, words.title, words.detail) {
            when (refusal) {
                CircleRefusal.LeftCircle -> PrimaryButton("Join again", onJoin, busy = joining)
                CircleRefusal.NotInCircle -> PrimaryButton("Find your set", { navigator.push(Route.Schools) })
                CircleRefusal.AdultsOnly -> Unit
            }
        }
    }
}
