package ng.heynaija.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import coil3.compose.AsyncImage
import kotlin.time.Clock
import kotlin.time.Instant
import ng.heynaija.app.AppState
import ng.heynaija.app.LocalApp
import ng.heynaija.app.PostChange
import ng.heynaija.app.editableAt
import ng.heynaija.app.api.Post
import ng.heynaija.app.api.PostImage
import ng.heynaija.app.api.PostVideo
import ng.heynaija.app.api.QuotedPost
import ng.heynaija.app.api.mediaFile
import ng.heynaija.app.api.mediaUrl
import ng.heynaija.app.circles.LocalOnCircle
import ng.heynaija.app.launchCatching
import ng.heynaija.app.media.MediaOrigin
import ng.heynaija.app.media.VideoLend
import ng.heynaija.app.media.VideoPlace
import ng.heynaija.app.media.mediaOrigin
import ng.heynaija.app.media.VideoPlayer
import ng.heynaija.app.nav.Entry
import ng.heynaija.app.nav.Route
import ng.heynaija.app.platform.rememberShare
import ng.heynaija.app.theme.HeyNaija
import ng.heynaija.app.theme.Radii

/** A white card with a hairline edge and no shadow: the surface every post sits on. */
@Composable
fun Card(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, content: @Composable () -> Unit) {
    val colors = HeyNaija.colors
    Box(
        modifier
            .fillMaxWidth()
            .clip(Radii.card)
            .background(colors.surface)
            .border(1.dp, colors.line, Radii.card)
            .let { if (onClick != null) it.clickable(onClick = onClick) else it },
    ) { content() }
}

/** Lines of a long post shown in a list before "Show more", which shows the rest in place; its own page shows it all. */
private const val PREVIEW_LINES = 10

/**
 * A reply in a Gist: it opens, is answered and is liked through the Gist, and is
 * never reposted, bookmarked or shared. Its host may hide it.
 */
data class GistReplyContext(val id: String, val viewerIsHost: Boolean)

/**
 * A post as lists show it, laid out like the web's: the avatar sits beside the
 * name only, and the text, media and actions use the card's whole width.
 * [focused]: the post a thread is about, larger and complete. [compact]: a reply
 * in a thread, smaller and without the community chip. [gist]: a reply in a Gist.
 * [toggle]: a thread's control for the replies under this one, after the counts.
 */
@Composable
fun PostCard(
    post: Post,
    now: Instant,
    modifier: Modifier = Modifier,
    focused: Boolean = false,
    compact: Boolean = false,
    pinned: Boolean = false,
    gist: GistReplyContext? = null,
    toggle: (@Composable () -> Unit)? = null,
) {
    val app = LocalApp.current
    val colors = HeyNaija.colors
    if (post.deleted || post.unavailable) {
        Card(modifier) {
            Column {
                Row(Modifier.padding(start = 16.dp, end = 8.dp).heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        if (post.hiddenByHost) "The host hid this reply." else "This post is no longer available.",
                        Modifier.weight(1f).padding(vertical = 12.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        fontStyle = FontStyle.Italic,
                        color = colors.muted,
                    )
                    if (post.hiddenByHost && gist?.viewerIsHost == true) {
                        TextButton(onClick = { app.hideGistReply(gist.id, post, hidden = false) }) {
                            Text("Show reply", style = MaterialTheme.typography.labelLarge, color = colors.accentStrong)
                        }
                    }
                }
                // The replies behind a post that is gone stay in reach.
                if (toggle != null) Box(Modifier.padding(start = 8.dp, bottom = 4.dp)) { toggle() }
            }
        }
        return
    }
    val open = { app.navigator.push(Route.Thread(post.id, post, gist?.id)) }
    val story = post.story
    // An update away from its story shows where it comes from (web ADR 0024).
    if (!focused && !compact && story != null && story.number > 0) {
        Column(modifier) {
            StoryStart(story)
            StoryJoin()
            PostSurface(post, now, Modifier, focused, compact, pinned, gist, open, toggle)
        }
        return
    }
    PostSurface(post, now, modifier, focused, compact, pinned, gist, open, toggle)
}

@Composable
private fun PostSurface(
    post: Post,
    now: Instant,
    modifier: Modifier,
    focused: Boolean,
    compact: Boolean,
    pinned: Boolean,
    gist: GistReplyContext?,
    open: () -> Unit,
    toggle: (@Composable () -> Unit)?,
) {
    Card(modifier, onClick = if (focused) null else open) {
        Column(Modifier.padding(start = 14.dp, end = 6.dp, top = if (compact) 10.dp else 14.dp)) {
            Column(Modifier.padding(end = 8.dp)) {
                ContextLine(post, pinned)
                if (!focused && !compact) ReplyContextLine(post)
            }
            Header(post, now, focused, compact, gist)
            Column(Modifier.padding(end = 8.dp)) {
                Body(post, focused, compact)
            }
            if (focused) FocusedMeta(post)
            Actions(post, compact, gist, toggle)
        }
    }
}

/** Why the post is here: pinned, reposted, or what Discover saw in it. */
@Composable
private fun ContextLine(post: Post, pinned: Boolean) {
    val app = LocalApp.current
    val colors = HeyNaija.colors
    val reposter = post.repostedBy?.takeIf { post.reason == "repost" }
    val (icon, text, handle) = when {
        pinned -> Triple(Icons.Pin, if (post.pinnedInCommunity && !post.pinnedOnProfile) "Pinned by the moderators" else "Pinned", null)
        reposter != null -> Triple(Icons.Repost, if (reposter.id == app.me?.id) "You reposted" else "@${reposter.handle} reposted", reposter.handle)
        post.reason == "network" && post.via != null -> {
            val via = post.via
            val action = when (via.action) { "quoted" -> "quoted this"; else -> via.action }
            val others = if (via.others > 0) ", and ${if (via.others == 1) "1 other" else "${via.others} others"} you follow" else ""
            Triple(null, "@${via.handle} $action$others", via.handle)
        }
        post.reason == "active" -> Triple(null, "Active on HeyNaija", null)
        post.reason == "recent" -> Triple(null, "New on HeyNaija", null)
        post.reason == "following" -> Triple(null, "You follow @${post.authorHandle}", null)
        post.reason == "community" && post.community != null -> Triple(null, "From ${post.community.name}, which you joined", null)
        // A post from one of the reader's circles (ADR 0053 in the web repository), in Following.
        post.reason == "circle" && post.circle != null -> Triple(Icons.Lock, "From your circle ${post.circle.name}", null)
        else -> return
    }
    val circle = post.circle?.takeIf { post.reason == "circle" && !pinned && reposter == null }
    Row(
        Modifier.padding(bottom = 10.dp).let { m ->
            when {
                handle != null -> m.clickable { app.navigator.push(Route.Profile(handle)) }
                circle != null -> m.clickable(onClickLabel = "Open the circle") { app.navigator.push(Route.Circle(circle.id)) }
                else -> m
            }
        },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, null, Modifier.size(14.dp), tint = colors.muted)
            Spacer(Modifier.width(6.dp))
        }
        // A circle's name is long ("<school> · 2009 set"), and its end says which: two lines, so the set shows.
        Text(text, style = MaterialTheme.typography.labelSmall, color = colors.muted, maxLines = if (circle != null) 2 else 1, overflow = TextOverflow.Ellipsis)
    }
}

/** In a list, a reply says whom it answers. */
@Composable
private fun ReplyContextLine(post: Post) {
    if (post.replyParentId == null) return
    val app = LocalApp.current
    val colors = HeyNaija.colors
    val parent = post.replyTo
    val label = when {
        parent == null || parent.unavailable -> "Replying to a post that is no longer available"
        else -> "Replying to @${parent.authorHandle}"
    }
    Row(
        Modifier
            .padding(bottom = 10.dp)
            .clickable { app.navigator.push(Route.Thread(post.replyParentId)) },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Bubble, null, Modifier.size(14.dp), tint = colors.muted)
        Spacer(Modifier.width(6.dp))
        Text(label, style = MaterialTheme.typography.labelSmall, color = colors.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun Header(post: Post, now: Instant, focused: Boolean, compact: Boolean, gist: GistReplyContext?) {
    val app = LocalApp.current
    val colors = HeyNaija.colors
    val toProfile = { app.navigator.push(Route.Profile(post.authorHandle)) }
    val ago = remember(post.createdAt, now) { timeAgo(Instant.parse(post.createdAt), now) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Avatar(post.authorHandle, post.authorAvatar, if (compact) 32.dp else 40.dp, Modifier.clip(androidx.compose.foundation.shape.CircleShape).clickable(onClick = toProfile))
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    post.authorName ?: "@${post.authorHandle}",
                    Modifier.weight(1f, fill = false).clickable(onClick = toProfile),
                    style = MaterialTheme.typography.titleSmall,
                    color = colors.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (post.authorFounder) {
                    Spacer(Modifier.width(4.dp))
                    FounderBadge()
                }
                // HeyNaija's own accounts carry the official tick (The Arbiter, Keke); tapped, it says they are automated.
                if (post.authorAutomated) {
                    Spacer(Modifier.width(2.dp))
                    OfficialBadge(post.authorHandle)
                }
            }
            // A story's place, in the accent: an update's number, or "Story" on its first post in a list.
            val storyLabel = post.story?.let { s -> if (s.number > 0) "Update ${s.number}" else if (!focused) "Story" else null }
            Text(
                buildAnnotatedString {
                    if (post.authorName != null) append("@${post.authorHandle} · ")
                    val time = if (focused) postedAt(Instant.parse(post.createdAt)) else ago
                    // On two lines, the time and the date each stay whole.
                    append(if (post.editedAt != null) time.split(" · ").joinToString(" · ") { it.replace(' ', '\u00A0') } else time)
                    // Everyone sees that a post was edited, and can read what it said before (web ADR 0059).
                    if (post.editedAt != null) {
                        append(" · ")
                        withLink(LinkAnnotation.Clickable("history", TextLinkStyles(SpanStyle(color = colors.muted))) { app.navigator.push(Route.EditHistory(post.id)) }) { append("Edited") }
                    }
                    if (storyLabel != null) {
                        append(" · ")
                        withStyle(SpanStyle(color = colors.accentStrong, fontWeight = FontWeight.SemiBold)) { append(storyLabel) }
                    }
                },
                style = MaterialTheme.typography.labelSmall,
                color = colors.muted,
                // A long handle or the full time takes the first line: the mark goes to a second rather than being cut.
                maxLines = if (post.editedAt != null) 2 else 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        PostMenu(post, gist)
    }
    if (post.community != null && !compact && post.reason != "community") {
        Row(Modifier.padding(top = 8.dp)) {
            Chip(post.community.name) { app.navigator.push(Route.Community(post.community.slug)) }
        }
    }
    // A post in a circle shows a lock and the circle's name (ADR 0053 in the web repository): not
    // where the line above already names it, nor on replies in a thread (every one there is in the
    // same circle), nor on the circle's own screen.
    val circle = post.circle
    if (circle != null && !compact && post.reason != "circle" && LocalOnCircle.current != circle.id) {
        CircleChip(circle.name) { app.navigator.push(Route.Circle(circle.id)) }
    }
}

/** The lock and a circle's name, on one line cut with an ellipsis; a screen reader hears "Only for" and the whole name. */
@Composable
private fun CircleChip(name: String, onClick: () -> Unit) {
    val colors = HeyNaija.colors
    Row(
        Modifier
            // The header runs into the menu's room; the chip ends where the post's words do.
            .padding(top = 8.dp, end = 8.dp)
            .clip(Radii.chip)
            .background(colors.accentSoft)
            .clickable(onClickLabel = "Open the circle", role = Role.Button, onClick = onClick)
            .clearAndSetSemantics { contentDescription = "Only for $name" }
            .padding(horizontal = 8.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Lock, null, Modifier.size(12.dp), tint = colors.accentStrong)
        Spacer(Modifier.width(4.dp))
        Text(name, style = MaterialTheme.typography.labelMedium, color = colors.accentStrong, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun Body(post: Post, focused: Boolean, compact: Boolean) {
    val app = LocalApp.current
    val colors = HeyNaija.colors
    val gap = if (compact) 8.dp else 10.dp
    if (post.text.isNotBlank()) {
        // A long post shows its start in a list, and Show more shows the rest in the same card,
        // as on the web and X; the member stays where they are, and it stays whole for the session.
        // Keke's daily news is never shortened in a list (web ADR 0030).
        val whole = focused || post.wholeInLists || app.shownInFull.has(post.id)
        var cut by remember(post.id) { mutableStateOf(false) }
        PostText(
            post,
            Modifier.padding(top = gap),
            style = if (focused) MaterialTheme.typography.bodyLarge.copy(fontSize = MaterialTheme.typography.bodyLarge.fontSize * 1.07f, lineHeight = MaterialTheme.typography.bodyLarge.lineHeight * 1.07f) else MaterialTheme.typography.bodyLarge,
            maxLines = if (whole) Int.MAX_VALUE else PREVIEW_LINES,
            onTextLayout = { cut = it.hasVisualOverflow },
        )
        if (cut && !whole) ShowMore(post) { app.shownInFull.show(post.id) }
    }
    post.poll?.let { PollCard(post, it, Modifier.padding(top = gap)) }
    if (post.images.isNotEmpty()) {
        // Where each picture sits, for full screen to grow from and shrink back into.
        val origins = remember(post.id, post.images.size) { post.images.map { MediaOrigin() } }
        MediaCover(post.coverMedia, Modifier.padding(top = gap)) {
            PostImages(post.images, Modifier.padding(top = gap), origins) { index -> app.navigator.push(Route.Images(post.images, index, origins)) }
        }
    }
    post.video?.let { video -> MediaCover(post.coverMedia, Modifier.padding(top = gap)) { VideoPoster(video, post.id, Modifier.padding(top = gap)) } }
    post.gif?.let { gif -> MediaCover(post.coverMedia, Modifier.padding(top = gap)) { PostGifCard(gif, Modifier.padding(top = gap)) } }
    post.quote?.let { QuotedPostCard(it, Modifier.padding(top = gap)) }
    if (post.linkPreview != null && post.images.isEmpty() && post.video == null && post.gif == null && post.quote == null) {
        // On a post marked sensitive, a card with a picture is covered as the post's own pictures are.
        MediaCover(post.coversLinkCard, Modifier.padding(top = gap)) { LinkCard(post.linkPreview, Modifier.padding(top = gap)) }
    }
    // A moderator's label (web ADR 0049): under everything the post shows, above its buttons.
    post.moderatorLabel?.let { ModeratorLabelNote(it, Modifier.padding(top = gap + 2.dp)) }
    if (post.replyParentId == null && post.replyAudience != "everyone") {
        val note = when (post.replyAudience) {
            "following" -> if (post.authorId == app.me?.id) "People you follow can reply" else "People @${post.authorHandle} follows can reply"
            else -> "Only people mentioned can reply"
        }
        Row(Modifier.padding(top = gap), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Bubble, null, Modifier.size(14.dp), tint = colors.muted)
            Spacer(Modifier.width(6.dp))
            Text(note, style = MaterialTheme.typography.labelSmall, color = colors.muted)
        }
    }
}

/**
 * The pictures or video of a post marked sensitive (ADR 0020), held back behind one
 * quiet line until the reader taps Show, as on the web (media-cover.tsx). Only adults
 * are sent such a post; the API says when to cover it. Nothing of the media is drawn
 * until Show, rather than drawn blurred: Android before 12 cannot blur.
 */
@Composable
fun MediaCover(covered: Boolean, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    var shown by remember { mutableStateOf(false) }
    if (!covered || shown) {
        content()
        return
    }
    val onScrim = Color(0xFFEEF4F0)
    Row(
        modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(Radii.control).background(Color(0xD9070D0B)).padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Sensitive, null, Modifier.size(18.dp), tint = onScrim)
        Spacer(Modifier.width(8.dp))
        Text("Sensitive content", Modifier.weight(1f), style = MaterialTheme.typography.labelLarge, color = onScrim)
        Text(
            "Show",
            Modifier
                .clip(androidx.compose.foundation.shape.CircleShape)
                .border(1.dp, onScrim.copy(alpha = 0.35f), androidx.compose.foundation.shape.CircleShape)
                .clickable { shown = true }
                .padding(horizontal = 16.dp, vertical = 8.dp),
            style = MaterialTheme.typography.labelLarge,
            color = onScrim,
        )
    }
}

/** On a thread's own post: the counts in words. */
@Composable
private fun FocusedMeta(post: Post) {
    val colors = HeyNaija.colors
    val parts = buildList {
        if (post.repostCount > 0) add(plural(post.repostCount, "repost"))
        if (post.likeCount > 0) add(plural(post.likeCount, "like"))
    }
    if (parts.isEmpty()) return
    Text(
        parts.joinToString("  ·  "),
        Modifier.padding(top = 12.dp, end = 8.dp),
        style = MaterialTheme.typography.labelSmall,
        color = colors.muted,
    )
}

fun plural(count: Int, word: String) = if (count == 1) "1 $word" else "$count ${word}s"

/** Sage wash, deep green label: communities and badges. */
@Composable
fun Chip(label: String, onClick: (() -> Unit)? = null) {
    val colors = HeyNaija.colors
    Text(
        label,
        Modifier
            .clip(Radii.chip)
            .background(colors.accentSoft)
            .let { if (onClick != null) it.clickable(onClick = onClick) else it }
            .padding(horizontal = 8.dp, vertical = 2.dp),
        style = MaterialTheme.typography.labelMedium,
        color = colors.accentStrong,
        maxLines = 1,
    )
}

/**
 * The most height a post's pictures or video take, as on Threads and X: a tall one is
 * narrower instead of taller, and a tap shows it large. The web uses the same
 * (--media-max-h in globals.css).
 */
val MediaMaxHeight = 320.dp

/** One picture or video at its own shape: as wide as the post allows, never taller than [MediaMaxHeight]. */
fun Modifier.mediaFrame(ratio: Float): Modifier = widthIn(max = MediaMaxHeight * ratio).fillMaxWidth().aspectRatio(ratio)

/**
 * The narrowest a video's frame gets: 3:4, which is 240dp wide at [MediaMaxHeight].
 * The player's play, time, sound and full-screen controls all fit in that; a taller
 * clip is letterboxed inside it. Pictures may be narrower: a GIF's Pause needs less room.
 */
const val VideoNarrowest = 3f / 4f

/**
 * One picture at its own shape (only beyond 9:16 or 2:1 is it cropped); two to four
 * share a 16:9 frame, as on the web: side by side, the first tall beside two, or two by two.
 * [origins], one per picture, are kept told where each sits.
 */
@Composable
fun PostImages(images: List<PostImage>, modifier: Modifier = Modifier, origins: List<MediaOrigin>? = null, onOpen: (Int) -> Unit) {
    if (images.size == 1) {
        val image = images.first()
        Picture(image, modifier.mediaFrame((image.width.toFloat() / image.height).coerceIn(9f / 16f, 2f)).clickable { onOpen(0) }, origin = origins?.firstOrNull())
        return
    }
    @Composable
    fun Tile(index: Int, tile: Modifier) = Picture(images[index], tile.clickable { onOpen(index) }, rounded = false, origin = origins?.getOrNull(index))
    val gap = Arrangement.spacedBy(2.dp)
    Row(
        modifier
            .mediaFrame(16f / 9f)
            .clip(Radii.control)
            .border(1.dp, HeyNaija.colors.line, Radii.control),
        horizontalArrangement = gap,
    ) {
        val half = Modifier.weight(1f).fillMaxHeight()
        when (images.size) {
            2 -> {
                Tile(0, half)
                Tile(1, half)
            }
            3 -> {
                Tile(0, half)
                Column(half, verticalArrangement = gap) {
                    Tile(1, Modifier.weight(1f).fillMaxWidth())
                    Tile(2, Modifier.weight(1f).fillMaxWidth())
                }
            }
            else -> for (column in 0..1) {
                Column(half, verticalArrangement = gap) {
                    Tile(column, Modifier.weight(1f).fillMaxWidth())
                    Tile(column + 2, Modifier.weight(1f).fillMaxWidth())
                }
            }
        }
    }
}

@Composable
private fun Picture(image: PostImage, modifier: Modifier, rounded: Boolean = true, origin: MediaOrigin? = null) {
    val colors = HeyNaija.colors
    val edge = if (rounded) Modifier.clip(Radii.control).border(1.dp, colors.line, Radii.control) else Modifier
    // A GIF moves in the list, as on the web.
    val playback = rememberGifPlayback(image)
    Box(modifier.mediaOrigin(origin).then(edge).background(colors.panel)) {
        UploadedImage(image, "640", playback, ContentScale.Crop, Modifier.matchParentSize(), onShown = origin?.let { o -> { o.painter = it } })
        if (image.animated) {
            Row(
                Modifier.align(Alignment.BottomStart).fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom,
            ) {
                GifPill("GIF", Modifier.weight(1f, fill = false).goneIfCut().padding(start = 8.dp, bottom = 8.dp))
                if (playback != null) GifToggle(playback.playing, playback.toggle)
            }
        }
    }
}

/** Left out where there is not the width for it: beside the button, in a small tile with large text. */
private fun Modifier.goneIfCut(): Modifier = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints.copy(minWidth = 0, maxWidth = Constraints.Infinity))
    if (placeable.width > constraints.maxWidth) layout(0, 0) {} else layout(placeable.width, placeable.height) { placeable.place(0, 0) }
}

/**
 * A post's video, as on the web (post-video.tsx): the poster and length first,
 * never autoplay; a tap plays it here, in the card. Only one plays at a time:
 * starting another puts this one's poster back. It stops when it scrolls out of
 * the list or its screen is left, and the poster comes back when it ends. Full
 * screen grows from the card with the same player, which plays on there, and
 * gives it back when it shrinks into the card again.
 */
@Composable
private fun VideoPoster(video: PostVideo, postId: String, modifier: Modifier) {
    val app = LocalApp.current
    val ratio = video.width.toFloat() / video.height
    val shown = ratio.coerceIn(VideoNarrowest, 16f / 9f)
    val playlist = video.playlists?.all?.let(::mediaFile)
    var started by remember(postId) { mutableStateOf(false) }
    var startAt by remember(postId) { mutableLongStateOf(0L) }
    // Where the card sits, for full screen to grow from and shrink back into.
    val origin = remember(postId) { MediaOrigin() }
    // The player while full screen has it.
    var lend by remember(postId) { mutableStateOf<VideoLend?>(null) }
    // Its view of the picture is made again when full screen gives it back, to draw it here again.
    var returns by remember(postId) { mutableIntStateOf(0) }
    val lent = lend?.out == true
    LaunchedEffect(lent) {
        if (!lent) {
            // It ended in full screen: the poster comes back, as when it ends here.
            if (lend?.handle?.state?.value?.ended == true) started = false
            lend = null
        }
    }
    val playing by app.playingVideo.collectAsState()
    val active = started && playing == postId
    // The screen this post is on: a player that leaves while it is not the one showing
    // went with its screen (a post opened on top, or this one closed), not out of the list.
    val screen = LocalViewModelStoreOwner.current as? Entry
    // The moment another screen takes over (a post opened on top, this one closed, another
    // tab), the clip is handed on, not left playing behind it until the slide ends: the
    // next screen picks it up as its own slide starts. Full screen is the same player.
    val onTop = screen == null || app.navigator.top.id == screen.id || lent
    LaunchedEffect(onTop) { if (!onTop) started = false }
    // It was playing when the screen it was on was left (the feed for this post, or the
    // post for the feed): it plays on here from the same point.
    val carry = playlist?.let { app.videoPlace(it) }?.carryOn == true
    LaunchedEffect(carry) {
        val place = if (carry) app.takeVideoToCarryOn(playlist) else null
        if (place != null) {
            startAt = place.positionMs
            app.playVideo(postId)
            started = true
        }
    }
    Box(
        modifier
            .mediaFrame(shown)
            .mediaOrigin(origin)
            .clip(Radii.control)
            .background(Color.Black)
            .border(1.dp, HeyNaija.colors.line, Radii.control),
    ) {
        if (active && playlist != null) {
            VideoPlayer(
                playlist,
                Modifier.matchParentSize(),
                startMs = startAt,
                // Full screen says when it ends there, once it has given the player back.
                onEnded = { if (lend == null) started = false },
                onFullScreen = { handle ->
                    val lending = VideoLend(handle) { returns++ }
                    lend = lending
                    app.navigator.push(Route.Video(playlist, handle.state.value.positionMs, origin, lending))
                },
                startMuted = app.videoPlace(playlist)?.muted == true,
                onLeave = { left ->
                    // Let go while full screen had it: full screen plays on with its own from here.
                    lend?.takeIf { it.out }?.release(left.positionMs)
                    val screenLeft = screen != null && app.navigator.top.id != screen.id
                    app.keepVideoPlace(playlist, if (left.ended) null else VideoPlace(left.positionMs, left.muted, carryOn = screenLeft && left.playing))
                },
                lent = lend?.inFullScreen == true,
                // Its first picture after moving to full screen, or back into the post.
                onShown = lend?.let { it::shown },
                viewKey = returns,
            )
        } else {
            Box(
                Modifier.matchParentSize().clickable(enabled = playlist != null) {
                    // From where it got to before, if it was stopped part of the way through.
                    startAt = playlist?.let { app.videoPlace(it) }?.positionMs ?: 0L
                    app.playVideo(postId)
                    started = true
                },
            ) {
                AsyncImage(
                    model = mediaFile(video.posterUrl),
                    contentDescription = video.description.ifBlank { null },
                    // A clip of an unusual shape is letterboxed; any other fills the frame,
                    // so rounding leaves no sliver of black at the edge.
                    contentScale = if (shown == ratio) ContentScale.Crop else ContentScale.Fit,
                    modifier = Modifier.matchParentSize(),
                )
                Box(
                    Modifier.align(Alignment.Center).size(52.dp).clip(androidx.compose.foundation.shape.CircleShape).background(Color(0xB3070D0B)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Play, "Play", Modifier.size(24.dp), tint = Color(0xFFEEF4F0))
                }
                Badge(clipLength(video.durationMs), Modifier.align(Alignment.BottomStart).padding(8.dp))
            }
        }
    }
}

/** Light text on a dark scrim, over a picture. */
@Composable
private fun Badge(label: String, modifier: Modifier, icon: ImageVector? = null) {
    Row(
        modifier.clip(Radii.chip).background(Color(0xD9070D0B)).padding(horizontal = 6.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, null, Modifier.size(12.dp), tint = Color(0xFFEEF4F0))
            Spacer(Modifier.width(4.dp))
        }
        Text(label, style = MaterialTheme.typography.labelMedium, color = Color(0xFFEEF4F0))
    }
}

@Composable
fun QuotedPostCard(quote: QuotedPost, modifier: Modifier = Modifier) {
    val app = LocalApp.current
    val colors = HeyNaija.colors
    Column(
        modifier
            .fillMaxWidth()
            .clip(Radii.control)
            .background(colors.panel)
            .border(1.dp, colors.lineStrong, Radii.control)
            .let { m -> quote.id?.takeUnless { quote.unavailable }?.let { id -> m.clickable { app.navigator.push(Route.Thread(id)) } } ?: m }
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (quote.unavailable || quote.authorHandle == null) {
            Text("This post is unavailable.", style = MaterialTheme.typography.bodyMedium, fontStyle = FontStyle.Italic, color = colors.muted)
            return@Column
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Avatar(quote.authorHandle, quote.authorAvatar, 20.dp)
            Spacer(Modifier.width(8.dp))
            Text(
                quote.authorName ?: "@${quote.authorHandle}",
                Modifier.weight(1f, fill = false),
                style = MaterialTheme.typography.labelLarge,
                color = colors.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (quote.authorFounder) {
                Spacer(Modifier.width(6.dp))
                FounderBadge(plain = true)
            }
            if (quote.authorName != null) {
                Spacer(Modifier.width(6.dp))
                Text("@${quote.authorHandle}", Modifier.weight(1f, fill = false), style = MaterialTheme.typography.labelSmall, color = colors.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (quote.editedAt != null) Text(" · Edited", style = MaterialTheme.typography.labelSmall, color = colors.muted, maxLines = 1)
        }
        val text = quote.text.ifBlank {
            when {
                quote.images.isNotEmpty() -> "Post with pictures"
                quote.gif != null -> "Post with a GIF"
                else -> ""
            }
        }
        if (text.isNotEmpty()) {
            Text(text, style = MaterialTheme.typography.bodyMedium, color = colors.ink, maxLines = 6, overflow = TextOverflow.Ellipsis)
        }
        if ((quote.images.isNotEmpty() || quote.gif != null) && quote.coverMedia) {
            Text("Sensitive content. Open the post to see it.", style = MaterialTheme.typography.labelSmall, color = colors.muted)
        } else if (quote.images.isNotEmpty()) {
            Row(Modifier.height(120.dp).clip(Radii.control), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                for (image in quote.images.take(2)) {
                    AsyncImage(
                        model = mediaUrl(image.src, if (image.animated) "still" else "640"),
                        contentDescription = image.alt.ifBlank { null },
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.weight(1f).height(120.dp).background(colors.line),
                    )
                }
            }
        } else if (quote.gif != null) {
            QuotedGifThumb(quote.gif)
        }
        // A moderator's label (web ADR 0049): its title only, as the whole card opens the post.
        quote.moderatorLabel?.let { ModeratorLabelLine(it) }
    }
}

/**
 * Reply, repost, like on the left, then [toggle]; bookmark and share on the right,
 * over a hairline. A Gist's reply: reply and like.
 */
@Composable
private fun Actions(post: Post, compact: Boolean, gist: GistReplyContext?, toggle: (@Composable () -> Unit)?) {
    val app = LocalApp.current
    val colors = HeyNaija.colors
    val share = rememberShare()
    if (!compact) HorizontalDivider(Modifier.padding(top = 12.dp, end = 8.dp), color = colors.line)
    ActionRow(
        Modifier.fillMaxWidth().padding(vertical = if (compact) 0.dp else 2.dp).heightIn(min = 44.dp),
        start = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Action(Icons.Bubble, post.replyCount, if (post.replyCount == 1) "1 reply" else "${post.replyCount} replies", enabled = post.viewerCanReply || app.me == null) {
                    app.reply(post, gist?.id)
                }
                // A circle's post can't be reposted or quoted: it stays in its circle.
                if (gist == null && post.circle == null) RepostAction(post)
                Action(
                    if (post.viewerLiked) Icons.HeartFilled else Icons.Heart,
                    post.likeCount,
                    if (post.viewerLiked) "Unlike" else "Like",
                    // Pressed reads in the deep green, as on the web, not a red heart.
                    tint = if (post.viewerLiked) colors.accentStrong else colors.muted,
                ) { app.toggleLike(post, gist?.id) }
            }
        },
        toggle = toggle,
        end = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (gist != null) return@Row
                if (!compact) {
                    Action(
                        if (post.viewerBookmarked) Icons.BookmarkFilled else Icons.Bookmark,
                        0,
                        if (post.viewerBookmarked) "Remove bookmark" else "Bookmark",
                        tint = if (post.viewerBookmarked) colors.accentStrong else colors.muted,
                    ) { app.toggleBookmark(post) }
                }
                // Sharing sends the post's words to other apps, so a circle's post has no Share.
                if (post.circle == null) Action(Icons.Share, 0, "Share") { share(app.postLink(post)) }
            }
        },
    )
}

/**
 * [start] on the left and [end] on the right, with [toggle] after [start] when the
 * row has room for it, and otherwise on a line of its own under them, still inside
 * the card (a small phone, or a reply deep in a thread).
 */
@Composable
private fun ActionRow(modifier: Modifier, start: @Composable () -> Unit, toggle: (@Composable () -> Unit)?, end: @Composable () -> Unit) {
    Layout(
        content = {
            start()
            toggle?.invoke()
            end()
        },
        modifier = modifier,
    ) { measurables, constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val first = measurables.first().measure(loose)
        val last = measurables.last().measure(loose)
        val middle = if (measurables.size > 2) measurables[1].measure(loose) else null
        val width = constraints.maxWidth
        val inline = middle == null || first.width + middle.width + last.width <= width
        val line = maxOf(first.height, last.height, if (inline) middle?.height ?: 0 else 0, constraints.minHeight)
        val height = if (inline || middle == null) line else line + middle.height
        layout(width, height) {
            first.placeRelative(0, (line - first.height) / 2)
            last.placeRelative(width - last.width, (line - last.height) / 2)
            if (middle != null) {
                if (inline) middle.placeRelative(first.width, (line - middle.height) / 2) else middle.placeRelative(0, line)
            }
        }
    }
}

@Composable
private fun Action(icon: ImageVector, count: Int, label: String, tint: Color = HeyNaija.colors.muted, enabled: Boolean = true, onClick: () -> Unit) {
    Row(
        Modifier
            .clip(Radii.control)
            .clickable(enabled = enabled, onClick = onClick, onClickLabel = label)
            .heightIn(min = 40.dp)
            .widthIn(min = 40.dp)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        Icon(icon, label, Modifier.size(18.dp), tint = if (enabled) tint else tint.copy(alpha = 0.45f))
        if (count > 0) {
            Spacer(Modifier.width(5.dp))
            Text(compactCount(count), style = MaterialTheme.typography.labelSmall, color = tint)
        }
        if (count > 0) Spacer(Modifier.width(6.dp))
    }
}

/** 1.2K, 3.4M: counts stay short in the action row. */
fun compactCount(count: Int): String = when {
    count < 1000 -> "$count"
    count < 10_000 -> "${count / 1000}.${(count % 1000) / 100}K".replace(".0K", "K")
    count < 1_000_000 -> "${count / 1000}K"
    else -> "${count / 1_000_000}.${(count % 1_000_000) / 100_000}M".replace(".0M", "M")
}

/** Repost opens a choice: repost (or undo it), or quote. */
@Composable
private fun RepostAction(post: Post) {
    val app = LocalApp.current
    val colors = HeyNaija.colors
    var open by remember { mutableStateOf(false) }
    Box {
        Action(Icons.Repost, post.repostCount, "Repost", tint = if (post.viewerReposted) colors.accentStrong else colors.muted) {
            app.requireMember { open = true }
        }
        DropdownMenu(open, onDismissRequest = { open = false }) {
            DropdownMenuItem(
                text = { Text(if (post.viewerReposted) "Undo repost" else "Repost") },
                leadingIcon = { Icon(Icons.Repost, null, Modifier.size(18.dp)) },
                onClick = { open = false; app.toggleRepost(post) },
            )
            if (app.me?.has("quotePosts") != false) {
                DropdownMenuItem(
                    text = { Text("Quote") },
                    leadingIcon = { Icon(Icons.Quote, null, Modifier.size(18.dp)) },
                    onClick = { open = false; app.navigator.push(Route.Compose(quote = post)) },
                )
            }
        }
    }
}

/** The "..." menu: the author's own choices, or report, mute and block; a Gist's host may hide a reply. */
@Composable
private fun PostMenu(post: Post, gist: GistReplyContext?) {
    val app = LocalApp.current
    val me = app.me ?: return
    val colors = HeyNaija.colors
    var open by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf<String?>(null) }
    val own = post.authorId == me.id
    Box {
        Box(
            Modifier.size(40.dp).clip(Radii.control).clickable { open = true },
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Dots, "Post options", Modifier.size(20.dp), tint = colors.muted) }
        DropdownMenu(open, onDismissRequest = { open = false }) {
            if (own) {
                if (post.replyParentId == null && gist == null) {
                    if (me.has("postEdits") && post.editableAt(Clock.System.now())) DropdownMenuItem(
                        text = { Text("Edit post") },
                        leadingIcon = { Icon(Icons.Pencil, null, Modifier.size(18.dp)) },
                        onClick = { open = false; app.navigator.push(Route.Compose(edit = post)) },
                    )
                    // Any of your top-level posts becomes a story with its first update (web ADR 0024).
                    DropdownMenuItem(
                        text = { Text("Add update") },
                        leadingIcon = { Icon(Icons.Plus, null, Modifier.size(18.dp)) },
                        onClick = { open = false; app.addUpdate(post) },
                    )
                    // A circle's post can't be pinned to a profile, where others would see it.
                    if (post.circle == null) DropdownMenuItem(
                        text = { Text(if (post.pinnedOnProfile) "Unpin from your profile" else "Pin to your profile") },
                        leadingIcon = { Icon(Icons.Pin, null, Modifier.size(18.dp)) },
                        onClick = {
                            open = false
                            val on = !post.pinnedOnProfile
                            app.act(post, post.copy(pinnedOnProfile = on), "That did not save.") { app.api.setProfilePin(post.id, on) }
                            app.say(if (on) "Pinned to your profile" else "Unpinned")
                        },
                    )
                }
                // The author's own mark (ADR 0020): taking it off always works; a moderator's is not theirs to change.
                if (gist == null && post.sensitive != "moderator" && (post.sensitive == "author" || me.canMarkSensitive)) {
                    val marked = post.sensitive == "author"
                    DropdownMenuItem(
                        text = { Text(if (marked) "Remove sensitive mark" else "Mark as sensitive") },
                        leadingIcon = { Icon(Icons.Sensitive, null, Modifier.size(18.dp)) },
                        onClick = {
                            open = false
                            app.act(post, post.copy(sensitive = if (marked) null else "author"), "That did not save.") { app.api.setSensitive(post.id, !marked) }
                            app.say(if (marked) "Sensitive mark removed" else "Marked as sensitive")
                        },
                    )
                }
                DropdownMenuItem(
                    text = { Text("Delete post", color = colors.danger) },
                    onClick = { open = false; confirm = "delete" },
                )
            } else {
                if (gist?.viewerIsHost == true) {
                    DropdownMenuItem(
                        text = { Text("Hide reply") },
                        onClick = { open = false; app.hideGistReply(gist.id, post, hidden = true) },
                    )
                }
                DropdownMenuItem(
                    text = { Text("Report post") },
                    leadingIcon = { Icon(Icons.Flag, null, Modifier.size(18.dp)) },
                    onClick = { open = false; app.navigator.push(Route.Report("postId" to post.id, "this post")) },
                )
                DropdownMenuItem(
                    text = { Text("Mute @${post.authorHandle}") },
                    leadingIcon = { Icon(Icons.Muted, null, Modifier.size(18.dp)) },
                    onClick = { open = false; muteOrBlock(app, post.authorHandle, block = false) },
                )
                DropdownMenuItem(
                    text = { Text("Block @${post.authorHandle}", color = colors.danger) },
                    onClick = { open = false; confirm = "block" },
                )
            }
        }
    }
    when (confirm) {
        "delete" -> Confirm(
            title = "Delete this post?",
            text = "This cannot be undone.",
            action = "Delete",
            onConfirm = { confirm = null; app.delete(post) },
            onDismiss = { confirm = null },
        )
        "block" -> Confirm(
            title = "Block @${post.authorHandle}?",
            text = "You will stop seeing each other's posts.",
            action = "Block",
            onConfirm = { confirm = null; muteOrBlock(app, post.authorHandle, block = true) },
            onDismiss = { confirm = null },
        )
    }
}

fun muteOrBlock(app: AppState, handle: String, block: Boolean) {
    app.scope.launchCatching(app, if (block) "@$handle could not be blocked." else "@$handle could not be muted.") {
        if (block) app.api.setBlock(handle, true) else app.api.setMute(handle, true)
        app.emit(PostChange.Hidden(handle))
        app.say(if (block) "Blocked @$handle" else "Muted @$handle. Their posts are hidden from you.")
    }
}

/**
 * A yes-or-no question before something that cannot be taken back. [dismiss] is the way out, "Cancel"
 * unless that would read wrong. [danger] draws [action] in the danger colour; false for a step that
 * can be undone, as the web's secondary buttons are.
 */
@Composable
fun Confirm(title: String, text: String, action: String, onConfirm: () -> Unit, onDismiss: () -> Unit, dismiss: String = "Cancel", danger: Boolean = true) {
    val colors = HeyNaija.colors
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, style = MaterialTheme.typography.titleMedium) },
        text = { Text(text, style = MaterialTheme.typography.bodyMedium) },
        confirmButton = { TextButton(onClick = onConfirm) { Text(action, color = if (danger) colors.danger else colors.accentStrong) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(dismiss, color = colors.ink) } },
        containerColor = colors.floating.surface,
        shape = Radii.card,
    )
}
