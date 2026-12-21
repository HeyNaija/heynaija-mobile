package ng.heynaija.app.schools

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import ng.heynaija.app.api.ApiException
import ng.heynaija.app.api.PeopleList
import ng.heynaija.app.api.SchoolPerson
import ng.heynaija.app.profile.FollowButton
import ng.heynaija.app.profile.FollowsYou
import ng.heynaija.app.theme.HeyNaija
import ng.heynaija.app.theme.Radii
import ng.heynaija.app.ui.Avatar
import ng.heynaija.app.ui.FounderBadge
import ng.heynaija.app.ui.Icons
import ng.heynaija.app.ui.OfficialBadge
import ng.heynaija.app.ui.SecondaryButton

// Find your set, step 2 (ADR 0051 in the web repository): the people at one of your
// schools, each with Follow and "I don't know this person", as the web's
// school-people.tsx shows them.

/** One list at a school as far as it is loaded, or why it cannot be shown. */
data class SchoolListState(
    val list: PeopleList,
    val members: List<SchoolPerson> = emptyList(),
    /** Where the next page starts; null once the last page is in. */
    val cursor: String? = null,
    /** How many there are; the first page brings it. */
    val total: Int? = null,
    /** Too many lists were read in a short time (429). */
    val busy: Boolean = false,
    /** The API will not show it (Only me, or not one of your schools): it reads as empty. */
    val refused: Boolean = false,
)

/** What the API answers for a list: its page, or that it is busy or refused; anything else is thrown. */
suspend fun schoolListAnswer(list: PeopleList, read: suspend () -> ng.heynaija.app.api.SchoolPeoplePage): SchoolListState =
    try {
        val page = read()
        SchoolListState(list, page.members, page.cursor, page.total)
    } catch (e: ApiException) {
        when {
            e.status == 429 -> SchoolListState(list, busy = true)
            e.status == 403 && (e.code == "only_me" || e.code == "not_yours") -> SchoolListState(list, refused = true)
            else -> throw e
        }
    }

/** Said in place of a list while the API is busy. */
const val LISTS_BUSY = "Too many lists were opened in a short time. Wait a minute and try again."

/**
 * One person: picture, name and badges, @handle, their years here, "Follows you",
 * Follow, the bio, and "I don't know this person". Tapped, their profile.
 */
@Composable
fun SchoolPersonRow(person: SchoolPerson, hiding: Boolean, onOpen: () -> Unit, onFollow: () -> Unit, onHide: () -> Unit) {
    val colors = HeyNaija.colors
    Row(
        Modifier
            .fillMaxWidth()
            .clip(Radii.control)
            .clickable(onClickLabel = "Open profile", onClick = onOpen)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Avatar(person.handle, person.avatar, 44.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            person.displayName ?: "@${person.handle}",
                            Modifier.weight(1f, fill = false),
                            style = MaterialTheme.typography.titleSmall,
                            color = colors.ink,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (person.identityBadge) {
                            Spacer(Modifier.width(4.dp))
                            Icon(Icons.Verified, "Identity verified", Modifier.size(16.dp), tint = colors.accentStrong)
                        }
                        if (person.founder) {
                            Spacer(Modifier.width(4.dp))
                            FounderBadge(plain = true)
                        }
                        if (person.automatedBadge) {
                            Spacer(Modifier.width(2.dp))
                            OfficialBadge(person.handle)
                        }
                    }
                    // @handle, years and "Follows you" wrap onto a second line on a narrow phone.
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                        if (person.displayName != null) {
                            Text("@${person.handle}", style = MaterialTheme.typography.labelSmall, color = colors.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Text(
                            yearsText(person.startYear, person.endYear, person.leftEarly),
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.muted,
                            maxLines = 1,
                        )
                        if (person.followsYou) FollowsYou()
                    }
                }
                if (!person.isSelf) {
                    Spacer(Modifier.width(10.dp))
                    FollowButton(person.handle, person.viewerFollows, onFollow)
                }
            }
            whoIsWhoText(person.knownAs, person.classOrCourse)?.let { known ->
                Spacer(Modifier.height(6.dp))
                Text(
                    buildAnnotatedString {
                        withStyle(SpanStyle(color = colors.muted)) { append("At school: ") }
                        append(known)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.ink,
                )
            }
            if (person.bio.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(person.bio, style = MaterialTheme.typography.bodyMedium, color = colors.ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            Box(
                Modifier
                    .heightIn(min = 44.dp)
                    .clip(Radii.chip)
                    .clickable(enabled = !hiding, role = Role.Button, onClick = onHide)
                    .semantics { contentDescription = "I don’t know this person (@${person.handle})" },
                contentAlignment = Alignment.CenterStart,
            ) {
                Text("I don’t know this person", style = MaterialTheme.typography.labelMedium, color = colors.muted)
            }
        }
    }
}

/** One list's people with a hairline between them, or what an empty one says. */
@Composable
fun PeopleRows(
    people: List<SchoolPerson>,
    list: PeopleList,
    sets: List<Int>,
    hiding: Set<String>,
    onOpen: (String) -> Unit,
    onFollow: (String) -> Unit,
    onHide: (String) -> Unit,
) {
    if (people.isEmpty()) {
        Hint(emptyPeopleText(list, sets))
        return
    }
    Column {
        people.forEachIndexed { i, person ->
            if (i > 0) HorizontalDivider(color = HeyNaija.colors.line)
            SchoolPersonRow(person, person.handle in hiding, { onOpen(person.handle) }, { onFollow(person.handle) }, { onHide(person.handle) })
        }
    }
}

/** The notices after a hide or a show, and the way to show everyone you hid again. */
@Composable
fun HiddenNotices(hidden: Int, justHid: String?, shown: Boolean, busy: Boolean, onUndo: () -> Unit, onShowAll: () -> Unit) {
    val colors = HeyNaija.colors
    if (justHid != null) {
        Note(justHidText(justHid)) { SecondaryButton("Undo", onUndo, enabled = !busy) }
    } else if (shown) {
        Note("They show in your lists here again.")
    }
    if (hidden > 0 && justHid == null) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), itemVerticalAlignment = Alignment.CenterVertically) {
            Text(hiddenText(hidden), style = MaterialTheme.typography.bodyMedium, color = colors.muted)
            TextAction(showAgainText(hidden), onShowAll)
        }
    }
}
