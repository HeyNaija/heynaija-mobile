package ng.heynaija.app.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import ng.heynaija.app.LocalApp
import ng.heynaija.app.api.Post
import ng.heynaija.app.nav.Route
import ng.heynaija.app.nav.gamesLink
import ng.heynaija.app.theme.HeyNaija

/**
 * A post's text with its @mentions, #hashtags and web addresses as links, where
 * the API found them (`mentions`, `hashtags`, `links`, in UTF-16 offsets, which
 * is how Kotlin counts too), as the web draws them (textParts). An address written
 * out is shown short ("bbc.com/news/world-africa-12345…"). Words the author put a
 * link behind are a link, with the site it opens after them: on a phone nothing
 * shows a link's address before it is tapped, as hovering does on the web, so the
 * words can never pass for another site. Anything that does not fit is plain text.
 */
@Composable
fun PostText(
    post: Post,
    modifier: Modifier = Modifier,
    style: TextStyle = MaterialTheme.typography.bodyLarge,
    maxLines: Int = Int.MAX_VALUE,
    onTextLayout: (TextLayoutResult) -> Unit = {},
) {
    val app = LocalApp.current
    val colors = HeyNaija.colors
    val linkStyle = TextLinkStyles(SpanStyle(color = colors.accentStrong, fontWeight = FontWeight.Medium))
    val urlStyle = TextLinkStyles(SpanStyle(color = colors.accentStrong), pressedStyle = SpanStyle(color = colors.accentStrong, textDecoration = TextDecoration.Underline))
    val text = remember(post.id, post.text, post.mentions, post.hashtags, post.links, colors) {
        buildAnnotatedString {
            for (part in textParts(post.text, post.mentions, post.links, post.hashtags)) {
                val href = part.href
                when {
                    part.handle != null -> withLink(LinkAnnotation.Clickable("member", linkStyle) { app.navigator.push(Route.Profile(part.handle)) }) { append(part.text) }
                    part.tag != null -> withLink(LinkAnnotation.Clickable("topic", linkStyle) { app.navigator.push(Route.Hashtag(part.tag)) }) { append(part.text) }
                    href != null -> {
                        // A link to the site goes where any link to it goes (AppState.openLink); any other opens as usual.
                        val link = if (app.isSiteLink(href)) LinkAnnotation.Clickable("site", urlStyle) { app.openLink(href) } else LinkAnnotation.Url(href, urlStyle)
                        withLink(link) { append(part.label ?: part.text) }
                        part.site?.let { site -> withStyle(SpanStyle(color = colors.muted)) { append(" ($site)") } }
                    }
                    else -> append(part.text)
                }
            }
        }
    }
    Text(
        text,
        modifier,
        style = style,
        color = colors.ink,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
        onTextLayout = onTextLayout,
    )
}

/** Plain text that is not a post's (a bio, an excerpt), unlinked. */
fun plain(text: String) = AnnotatedString(text)
