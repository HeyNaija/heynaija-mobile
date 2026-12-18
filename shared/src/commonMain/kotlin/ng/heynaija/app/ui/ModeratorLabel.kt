package ng.heynaija.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import ng.heynaija.app.LocalApp
import ng.heynaija.app.api.ModeratorLabel
import ng.heynaija.app.theme.HeyNaija
import ng.heynaija.app.theme.Radii

/**
 * A moderator's label on a post (web ADR 0049), under its pictures, quote or link
 * card and above its buttons: the title, a sentence, and a link to where to check,
 * with the site after it. The words are the API's, so they read the same as on the
 * website. Not red: a label is not a removal, and it hides nothing.
 */
@Composable
fun ModeratorLabelNote(label: ModeratorLabel, modifier: Modifier = Modifier) {
    val app = LocalApp.current
    val uri = LocalUriHandler.current
    val colors = HeyNaija.colors
    Column(
        modifier
            .fillMaxWidth()
            .clip(Radii.control)
            .background(colors.panel)
            .border(1.dp, colors.lineStrong, Radii.control)
            .padding(start = 12.dp, end = 12.dp, top = 10.dp, bottom = 4.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Row(verticalAlignment = Alignment.Top) {
            Icon(Icons.Shield, null, Modifier.padding(top = 2.dp).size(16.dp), tint = colors.ink)
            Spacer(Modifier.width(6.dp))
            Text(label.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, color = colors.ink)
        }
        if (label.text.isNotBlank()) {
            Text(label.text, style = MaterialTheme.typography.bodyMedium, color = colors.muted)
        }
        val link = label.link
        if (link != null) {
            val words = buildAnnotatedString {
                withStyle(SpanStyle(color = colors.accentStrong, fontWeight = FontWeight.SemiBold)) { append(link.text) }
                if (link.site.isNotBlank()) withStyle(SpanStyle(color = colors.muted)) { append(" (${link.site})") }
            }
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 44.dp)
                    .clickable(role = Role.Button, onClickLabel = "Open the page") {
                        if (app.isSiteLink(link.url)) app.openLink(link.url) else runCatching { uri.openUri(link.url) }
                    },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(words, style = MaterialTheme.typography.bodyMedium)
            }
        } else {
            Spacer(Modifier.heightIn(min = 6.dp))
        }
    }
}

/** The label's title alone, where the whole card is already a link (a quoted post). */
@Composable
fun ModeratorLabelLine(label: ModeratorLabel, modifier: Modifier = Modifier) {
    val colors = HeyNaija.colors
    Row(modifier, verticalAlignment = Alignment.Top) {
        Icon(Icons.Shield, null, Modifier.padding(top = 1.dp).size(14.dp), tint = colors.ink)
        Spacer(Modifier.width(5.dp))
        Text(label.title, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold, color = colors.ink)
    }
}
