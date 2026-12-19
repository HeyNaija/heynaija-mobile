package ng.heynaija.app.schools

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import kotlin.time.Instant
import ng.heynaija.app.api.HeyNaijaApi
import ng.heynaija.app.api.SchoolChange
import ng.heynaija.app.platform.CountryNames
import ng.heynaija.app.theme.HeyNaija
import ng.heynaija.app.ui.Confirm
import ng.heynaija.app.ui.Field
import ng.heynaija.app.ui.PrimaryButton
import ng.heynaija.app.ui.SecondaryButton

// One change to a school (ADR 0052), on its History or among the questions on Find
// your set: what it changes, before and after; its status and answers; when it goes
// live or lapses while it waits; and the buttons its flags allow. Nobody is named,
// except to site moderators, who see who suggested it.

/** What a button on a change does. */
enum class ChangeAct(val done: ChangeDone) {
    Yes(ChangeDone.Answer),
    No(ChangeDone.Answer),
    Withdraw(ChangeDone.Withdraw),
    Undo(ChangeDone.Undo),
    UndoNow(ChangeDone.UndoNow),
}

/** Sends [act] on the change [id]; [note] is a site moderator's note for Undo now. Answers the change as it is after it. */
suspend fun HeyNaijaApi.actOnSchoolChange(id: String, act: ChangeAct, note: String = ""): SchoolChange = when (act) {
    ChangeAct.Yes -> answerSchoolChange(id, true)
    ChangeAct.No -> answerSchoolChange(id, false)
    ChangeAct.Withdraw -> withdrawSchoolChange(id)
    ChangeAct.Undo -> undoSchoolChange(id)
    ChangeAct.UndoNow -> undoSchoolChangeNow(id, note.trim().take(NOTE_MAX))
}

/** The words for a refused button on a change: an undo counts toward the 10 changes a day. */
fun actRefusal(e: Throwable, act: ChangeAct): String =
    changeRefusal(e, "Could not do that. Go back and try again.", if (act == ChangeAct.Undo) SUGGESTED_TOO_MANY else TOO_FAST)

/** The longest note for the record, as the API takes it. */
const val NOTE_MAX = 500

/**
 * One change, as a card's contents. [atSchool] says which school it is at, for the
 * questions on Find your set, with [onOpenSchool] leading to its History. [note] is
 * what the screen says after an action on it; [refusal] the API's words when it
 * refused one. [undoNote] is a site moderator's note for Undo now.
 */
@Composable
fun ChangeView(
    change: SchoolChange,
    countries: CountryNames,
    now: Instant,
    onAct: (ChangeAct) -> Unit,
    modifier: Modifier = Modifier,
    moderator: Boolean = false,
    atSchool: Boolean = false,
    onOpenSchool: () -> Unit = {},
    note: String? = null,
    busy: Boolean = false,
    refusal: String? = null,
    undoNote: String = "",
    onUndoNote: (String) -> Unit = {},
) {
    val colors = HeyNaija.colors
    val body = MaterialTheme.typography.bodyLarge
    val small = MaterialTheme.typography.bodyMedium
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp), itemVerticalAlignment = Alignment.CenterVertically) {
            Text(changeTitle(change), Modifier.semantics { heading() }, style = MaterialTheme.typography.titleSmall, color = colors.ink)
            Chip(changeStatusLabel(change.status))
        }

        if (atSchool) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("At ", style = small, color = colors.muted)
                TextAction(change.school.name, onOpenSchool)
            }
        }

        mergeText(change)?.let { Text(it, style = body, color = colors.ink) }

        for (row in changeRows(change, countries)) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(row.label, style = small, color = colors.muted)
                if (row.before != null && row.after != null) {
                    Text(labelled("Before:", row.before, colors.muted), style = body, color = colors.ink)
                    Text(labelled("After:", row.after, colors.muted), style = body, color = colors.ink)
                } else {
                    Text(row.after ?: row.before.orEmpty(), style = body, color = colors.ink)
                }
            }
        }

        val sides = change.merge?.sides.orEmpty()
        if (sides.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                for (side in sides) {
                    Text(
                        buildAnnotatedString {
                            withStyle(SpanStyle(fontWeight = MaterialTheme.typography.labelLarge.fontWeight)) { append("${side.name}:") }
                            append(" ${mergeSideText(side)}")
                        },
                        style = small,
                        color = colors.ink,
                    )
                }
            }
        } else {
            Text(answersText(change), style = small, color = colors.ink)
        }

        for (line in waitingText(change)) Text(line, style = small, color = colors.muted)
        outcomeText(change)?.let { Text(it, style = small, color = colors.muted) }
        if (change.byModerator) Text(BY_MODERATOR_TEXT, style = small, color = colors.muted)
        Text(suggestedText(change, now, moderator), style = small, color = colors.muted)
        yourPartText(change)?.let { Text(it, style = small, color = colors.ink) }

        note?.let { Note(it) }

        ChangeButtons(change, onAct, busy, undoNote, onUndoNote)
        FormError(refusal)
    }
}

private fun labelled(label: String, value: String, muted: Color) = buildAnnotatedString {
    withStyle(SpanStyle(color = muted)) { append(label) }
    append(" $value")
}

/**
 * Yes and No while it waits (the member's answer filled in, and changeable), Withdraw
 * for the member who suggested it, Undo for a live change, and for site moderators
 * Undo now, with a note for the record and a question first.
 */
@Composable
private fun ChangeButtons(change: SchoolChange, onAct: (ChangeAct) -> Unit, busy: Boolean, undoNote: String, onUndoNote: (String) -> Unit) {
    if (!change.canAnswer && !change.canWithdraw && !change.canUndo && !change.canUndoNow) return
    var confirming by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (change.canUndoNow) {
            Field(undoNote, { if (it.length <= NOTE_MAX) onUndoNote(it) }, "Note for the record", optional = true)
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (change.canAnswer) {
                AnswerButton("Yes", change.yourAnswer == true, busy) { onAct(ChangeAct.Yes) }
                AnswerButton("No", change.yourAnswer == false, busy) { onAct(ChangeAct.No) }
            }
            if (change.canWithdraw) SecondaryButton("Withdraw", { onAct(ChangeAct.Withdraw) }, enabled = !busy)
            if (change.canUndo) SecondaryButton("Undo", { onAct(ChangeAct.Undo) }, enabled = !busy)
            if (change.canUndoNow) SecondaryButton("Undo now", { confirming = true }, enabled = !busy, danger = true)
        }
    }
    if (confirming) {
        Confirm(
            title = "Undo this change now?",
            text = "It is undone at once, with no answers, and written to the moderation log.",
            action = "Undo now",
            onConfirm = { confirming = false; onAct(ChangeAct.UndoNow) },
            onDismiss = { confirming = false },
        )
    }
}

/** Yes or No: filled in when it is the member's answer, which screen readers hear as selected. */
@Composable
private fun AnswerButton(label: String, chosen: Boolean, busy: Boolean, onClick: () -> Unit) {
    val modifier = Modifier.semantics { selected = chosen }
    if (chosen) PrimaryButton(label, onClick, modifier, enabled = !busy)
    else SecondaryButton(label, onClick, modifier, enabled = !busy)
}
