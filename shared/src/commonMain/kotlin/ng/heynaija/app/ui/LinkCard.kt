package ng.heynaija.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import coil3.compose.AsyncImage
import kotlin.math.roundToInt
import kotlin.time.Instant
import kotlinx.datetime.TimeZone
import ng.heynaija.app.LocalApp
import ng.heynaija.app.api.LinkImage
import ng.heynaija.app.api.LinkPreview
import ng.heynaija.app.api.mediaUrl
import ng.heynaija.app.theme.HeyNaija
import ng.heynaija.app.theme.Radii

/**
 * Where each kind of card puts its picture, as on the web (apps/web/app/ui/link-card.tsx):
 * on top (a video's frame, an event's poster), on the right (an article's, a product's, a
 * place's, a file's tile), small on the left (cover art, a book's cover, a profile's
 * avatar) or whole (a picture linked straight to). A post on X is its words, with no
 * picture. A kind this app does not know yet is drawn as an article.
 */
private enum class CardLayout { Top, Right, Left, Whole, Words }

private fun layoutOf(kind: String) = when (kind) {
    "video", "event" -> CardLayout.Top
    "image" -> CardLayout.Whole
    "post" -> CardLayout.Words
    "music", "podcast", "book", "profile" -> CardLayout.Left
    else -> CardLayout.Right
}

/** The short name of a file's kind for its tile: "PDF" from "PDF · 1.9 MB", "DOC" from "Word document". */
internal fun fileBadge(description: String?): String {
    val kind = description?.split(" · ")?.first().orEmpty()
    if (kind.length <= 4) return kind
    return when (kind) {
        "Word document" -> "DOC"
        "Spreadsheet" -> "XLS"
        "Slides" -> "PPT"
        "Ebook" -> "EPUB"
        "Text file" -> "TXT"
        "ZIP file" -> "ZIP"
        else -> "FILE"
    }
}

// The web's sizes (globals.css, .link-card): a picture on the right is a square 28% of
// the card's width, kept between these; one on top is at most this tall.
private val SIDE_MIN = 88.dp
private val SIDE_MAX = 168.dp
private val TOP_MAX = 240.dp

/**
 * The page a post links to, as a card drawn for what the link leads to: its title,
 * a line about it (an artist, a venue, an author, a bio), the one fact it puts forward
 * in the accent colour (a price, a date, an @handle, a running time), and the site.
 * The picture is the server's own copy, never the linked site's. Tapping it opens the
 * page; a link to HeyNaija itself opens in the app.
 */
@Composable
fun LinkCard(preview: LinkPreview, modifier: Modifier = Modifier) {
    val app = LocalApp.current
    val uri = LocalUriHandler.current
    val colors = HeyNaija.colors
    val host = remember(preview.url) { siteOf(preview.url) }
    val layout = layoutOf(preview.kind)
    val frame = Modifier
        .clip(Radii.control)
        .background(colors.panel)
        .border(1.dp, colors.lineStrong, Radii.control)
        .clickable(role = Role.Button, onClickLabel = if (layout == CardLayout.Words) "Open on X" else "Open the page") {
            if (app.isSiteLink(preview.url)) app.openLink(preview.url) else runCatching { uri.openUri(preview.url) }
        }
    when (layout) {
        CardLayout.Top -> Column(modifier.fillMaxWidth().then(frame)) {
            preview.image?.let { image ->
                // Wider than 2:1 or taller than square is cropped, keeping the top, where a face or a headline usually is.
                val ratio = ratioOf(image).coerceIn(1f, 2f)
                AsyncImage(
                    model = mediaUrl(image.src, "640"),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    alignment = Alignment.TopCenter,
                    modifier = Modifier.frameOnTop(ratio).background(colors.line),
                )
                HorizontalDivider(color = colors.line)
            }
            UnderBody(preview, host)
        }
        // The whole picture, never cropped, no taller than a post's pictures; the card is
        // as wide as the picture, so a tall one has no empty bands, with its name under it.
        CardLayout.Whole -> {
            val image = preview.image
            val ratio = image?.let(::ratioOf) ?: 1f
            Column(modifier.then(if (image != null) Modifier.widthIn(max = MediaMaxHeight * ratio) else Modifier.fillMaxWidth()).then(frame)) {
                if (image != null) {
                    AsyncImage(
                        model = mediaUrl(image.src, "640"),
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxWidth().aspectRatio(ratio).background(colors.line),
                    )
                    HorizontalDivider(color = colors.line)
                }
                UnderBody(preview, host)
            }
        }
        CardLayout.Right -> {
            val image = preview.image
            val tile = preview.kind == "document" || (preview.kind == "place" && image == null)
            if (image == null && !tile) {
                Box(modifier.fillMaxWidth().then(frame)) { BesideBody(preview, host) }
            } else {
                SideBySide(modifier.fillMaxWidth().then(frame), body = { BesideBody(preview, host) }) {
                    when {
                        image != null && preview.kind == "product" ->
                            // A product's photo is shown whole on white, as shops show it.
                            AsyncImage(
                                model = mediaUrl(image.src, "640"),
                                contentDescription = null,
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.fillMaxSize().background(colors.productGround),
                            )
                        image != null ->
                            AsyncImage(
                                model = mediaUrl(image.src, "640"),
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize().background(colors.line),
                            )
                        else -> Tile(preview)
                    }
                }
            }
        }
        CardLayout.Left -> Row(modifier.fillMaxWidth().then(frame), verticalAlignment = Alignment.CenterVertically) {
            preview.image?.let { image ->
                // Square cover art, a book's 2:3 cover, a round avatar.
                val (size, shape: Shape) = when (preview.kind) {
                    "book" -> Pair(72.dp to 108.dp, RoundedCornerShape(4.dp))
                    "profile" -> Pair(64.dp to 64.dp, CircleShape)
                    else -> Pair(96.dp to 96.dp, Radii.control)
                }
                AsyncImage(
                    model = mediaUrl(image.src, "640"),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .padding(start = 12.dp, top = 12.dp, bottom = 12.dp)
                        .size(size.first, size.second)
                        .clip(shape)
                        .background(colors.line)
                        .border(1.dp, colors.line, shape),
                )
            }
            Box(Modifier.weight(1f)) { BesideBody(preview, host) }
        }
        CardLayout.Words -> XPostBody(preview, modifier.fillMaxWidth().then(frame))
    }
}

private fun ratioOf(image: LinkImage): Float =
    if (image.width > 0 && image.height > 0) image.width.toFloat() / image.height else 1.91f

/** As wide as the card and [ratio] in shape, but never taller than [TOP_MAX]. */
private fun Modifier.frameOnTop(ratio: Float) = layout { measurable, constraints ->
    val width = constraints.maxWidth
    val height = minOf((width / ratio).roundToInt(), TOP_MAX.roundToPx())
    val placeable = measurable.measure(Constraints.fixed(width, height))
    layout(width, height) { placeable.place(0, 0) }
}

/**
 * The words beside a picture on the right, and that picture: a square 28% of the card's
 * width (between [SIDE_MIN] and [SIDE_MAX]), as tall as the words when they are taller,
 * behind a hairline.
 */
@Composable
private fun SideBySide(modifier: Modifier, body: @Composable () -> Unit, media: @Composable () -> Unit) {
    val colors = HeyNaija.colors
    Layout(
        content = {
            Box { body() }
            VerticalDivider(color = colors.line)
            Box { media() }
        },
        modifier = modifier,
    ) { (words, line, picture), constraints ->
        val width = constraints.maxWidth
        val sidePx = (width * 0.28f).roundToInt().coerceIn(SIDE_MIN.roundToPx(), SIDE_MAX.roundToPx())
        val linePx = 1.dp.roundToPx()
        val placedWords = words.measure(Constraints(maxWidth = (width - sidePx - linePx).coerceAtLeast(0)))
        val height = maxOf(placedWords.height, sidePx)
        val placedLine = line.measure(Constraints.fixed(linePx, height))
        val placedPicture = picture.measure(Constraints.fixed(sidePx, height))
        layout(width, height) {
            placedWords.place(0, (height - placedWords.height) / 2)
            placedLine.place(width - sidePx - linePx, 0)
            placedPicture.place(width - sidePx, 0)
        }
    }
}

/** What stands in for the picture a file or a place does not have: the file's kind, a place's pin. */
@Composable
private fun Tile(preview: LinkPreview) {
    val colors = HeyNaija.colors
    Column(
        Modifier.fillMaxSize().background(colors.accentSoft),
        verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (preview.kind == "document") {
            Icon(Icons.Document, null, Modifier.size(28.dp), tint = colors.accentStrong)
            Text(
                fileBadge(preview.description),
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.ExtraBold, letterSpacing = 0.06.em),
                color = colors.accentStrong,
            )
        } else {
            Icon(Icons.MapPin, null, Modifier.size(30.dp), tint = colors.accentStrong)
        }
    }
}

/** The one fact the card puts forward; a profile's @handle is quieter. */
@Composable
private fun Highlight(preview: LinkPreview) {
    val text = preview.highlight ?: return
    val profile = preview.kind == "profile"
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = if (profile) FontWeight.Medium else FontWeight.Bold),
        color = if (profile) HeyNaija.colors.muted else HeyNaija.colors.accentStrong,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
    )
}

/** Under a picture on top, or a whole one: the site, then the title, a line and the fact (an event's date comes first). */
@Composable
private fun UnderBody(preview: LinkPreview, host: String) {
    val colors = HeyNaija.colors
    val event = preview.kind == "event"
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(host, style = MaterialTheme.typography.labelSmall, color = colors.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (event) Highlight(preview)
        Text(preview.title, style = MaterialTheme.typography.labelLarge, color = colors.ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
        preview.description?.let {
            Text(it, style = MaterialTheme.typography.bodyMedium, color = colors.muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        if (!event) Highlight(preview)
    }
}

/** Beside a picture: the title, a line about it and the fact (a profile's @handle and a product's price under the title), then the site. */
@Composable
private fun BesideBody(preview: LinkPreview, host: String) {
    val colors = HeyNaija.colors
    val early = preview.kind == "profile" || preview.kind == "product"
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            preview.title,
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
            color = colors.ink,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (early) Highlight(preview)
        preview.description?.let {
            Text(it, style = MaterialTheme.typography.bodyMedium, color = colors.muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        if (!early) Highlight(preview)
        Text(host, Modifier.padding(top = 4.dp), style = MaterialTheme.typography.labelSmall, color = colors.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** The last line of an X post's card: what tapping it is for. */
internal fun seeOnX(hasMedia: Boolean): String = if (hasMedia) "See the picture or video on X" else "View on X"

/** The line under an X post's author: "@SpaceX · 13 Oct 2024", without whichever is missing or already said above. */
internal fun handleAndTime(preview: LinkPreview, now: Instant, zone: TimeZone = TimeZone.currentSystemDefault()): String =
    listOfNotNull(
        preview.highlight?.takeIf { it != preview.title },
        preview.postedAt?.let { at -> runCatching { timeAgo(Instant.parse(at), now, zone) }.getOrNull() },
    ).joinToString(" · ")

/**
 * A post on X (ADR 0058 in the web repository): who wrote it, when, and all of its
 * words, to be read here. Its pictures or video are on X, and the last line says so.
 */
@Composable
private fun XPostBody(preview: LinkPreview, modifier: Modifier) {
    val colors = HeyNaija.colors
    val now = rememberNow()
    val under = remember(preview, now) { handleAndTime(preview, now) }
    Column(modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                preview.title,
                Modifier.weight(1f),
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                color = colors.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Icon(XLogo, null, Modifier.size(16.dp), tint = colors.ink)
        }
        if (under.isNotEmpty()) Text(under, style = MaterialTheme.typography.bodyMedium, color = colors.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        preview.description?.let {
            Text(
                it,
                Modifier.fillMaxWidth().padding(top = 8.dp),
                // Arabic and Hebrew start from the right, whatever the app's own direction.
                style = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Content),
                color = colors.ink,
                maxLines = 14,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(seeOnX(preview.hasMedia), Modifier.padding(top = 10.dp), style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold), color = colors.accentStrong)
    }
}
