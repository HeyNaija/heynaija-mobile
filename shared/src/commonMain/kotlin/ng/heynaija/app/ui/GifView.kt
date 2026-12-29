package ng.heynaija.app.ui

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import coil3.request.crossfade
import kotlinx.coroutines.launch
import ng.heynaija.app.LocalApp
import ng.heynaija.app.api.Post
import ng.heynaija.app.api.PostGif
import ng.heynaija.app.api.PostImage
import ng.heynaija.app.api.mediaUrl
import ng.heynaija.app.media.GifResolution
import ng.heynaija.app.media.isValidGifId
import ng.heynaija.app.media.klipyResolution
import ng.heynaija.app.platform.rememberReducedMotion
import ng.heynaija.app.platform.supportsAnimatedWebp
import ng.heynaija.app.platform.supportsGifAnimation
import ng.heynaija.app.theme.HeyNaija
import ng.heynaija.app.theme.Radii

/**
 * Resolves every KLIPY GIF referenced by [posts] (including quoted posts) in
 * one batched `gifs/items` request per screen.
 */
@Composable
fun ResolveKlipyGifs(posts: List<Post>) {
    val app = LocalApp.current
    val klipyIds = remember(posts) {
        buildList {
            for (post in posts) {
                post.gif?.takeIf { it.provider.equals("klipy", ignoreCase = true) }?.id?.let(::add)
                post.quote?.gif?.takeIf { it.provider.equals("klipy", ignoreCase = true) }?.id?.let(::add)
            }
        }.distinct()
    }
    // Again when the server's keys arrive, or change.
    val keys by app.gifs.keys.collectAsState()
    LaunchedEffect(klipyIds, keys) {
        if (klipyIds.isNotEmpty()) app.gifs.resolveKlipyBatch(klipyIds, forceRetry = true)
    }
}

@Composable
private fun rememberGifResolution(gif: PostGif): GifResolution {
    val app = LocalApp.current
    val klipyCache by app.gifs.klipyCache.collectAsState()
    val keys by app.gifs.keys.collectAsState()
    val provider = gif.provider.lowercase()

    if (provider == "klipy" && isValidGifId("klipy", gif.id) && gif.id !in klipyCache) {
        // Fallback if rendered outside a list (for example, quoting a post in the composer).
        LaunchedEffect(gif.id) {
            app.gifs.resolveKlipyBatch(listOf(gif.id))
        }
    }

    return when (provider) {
        "giphy" -> app.gifs.giphyResolution(gif.id)
        "klipy" -> klipyResolution(gif.id, klipyCache, keys)
        else -> GifResolution.Unavailable
    }
}

@Composable
fun PostGifCard(gif: PostGif, modifier: Modifier = Modifier) {
    val app = LocalApp.current
    val colors = HeyNaija.colors
    val canAnimate = supportsGifAnimation
    val resolution = rememberGifResolution(gif)
    val scope = rememberCoroutineScope()
    val playback = rememberGifPlayback("${gif.provider}/${gif.id}")
    val playing = canAnimate && playback.playing
    var loadError by remember(gif.provider, gif.id) { mutableStateOf(false) }
    var retryTick by remember(gif.provider, gif.id) { mutableStateOf(0) }
    var showAlt by remember { mutableStateOf(false) }

    when {
        resolution is GifResolution.Unavailable -> {
            GifUnavailableBox(modifier.fillMaxWidth().aspectRatio(16f / 9f))
        }
        resolution is GifResolution.Failed -> {
            GifRetryBox(
                modifier = modifier.fillMaxWidth().aspectRatio(16f / 9f),
                onRetry = {
                    scope.launch { app.gifs.resolveKlipyBatch(listOf(gif.id), forceRetry = true) }
                },
            )
        }
        resolution is GifResolution.Loading -> {
            Box(
                modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
                    .clip(Radii.control)
                    .background(colors.panel)
                    .border(1.dp, colors.line, Radii.control),
            ) {
                GifPill("GIF", Modifier.align(Alignment.BottomStart).padding(8.dp))
            }
        }
        resolution is GifResolution.Ready -> {
            val hasDimensions = resolution.width > 0 && resolution.height > 0
            val ratio = if (hasDimensions) {
                (resolution.width.toFloat() / resolution.height.toFloat()).coerceIn(VideoNarrowest, 2f)
            } else {
                4f / 3f
            }
            val url = if (playing) resolution.animatedUrl else resolution.stillUrl
            LaunchedEffect(url) { loadError = false }

            if (loadError) {
                GifRetryBox(
                    modifier = modifier.mediaFrame(ratio),
                    onRetry = {
                        loadError = false
                        retryTick++
                    },
                )
            } else {
                Box(
                    modifier
                        .mediaFrame(ratio)
                        .clip(Radii.control)
                        .background(colors.panel)
                        .border(1.dp, colors.line, Radii.control)
                        .let { base -> if (canAnimate) base.clickable(onClick = playback.toggle) else base },
                ) {
                    key(url, retryTick) {
                        AsyncImage(
                            model = if (playing) url else stillOf(url),
                            contentDescription = gif.alt.ifBlank { "GIF via ${resolution.providerName}" },
                            contentScale = if (hasDimensions) ContentScale.Crop else ContentScale.Fit,
                            onError = { loadError = true },
                            modifier = Modifier.matchParentSize(),
                        )
                    }
                    Row(
                        Modifier.align(Alignment.BottomStart).padding(8.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        GifPill("GIF via ${resolution.providerName}")
                        if (gif.alt.isNotBlank()) {
                            GifPill(
                                label = "ALT",
                                modifier = Modifier.clickable { showAlt = true },
                            )
                        }
                    }
                    if (canAnimate) GifToggle(playing, playback.toggle, Modifier.align(Alignment.BottomEnd))
                }
            }
        }
    }

    if (showAlt && gif.alt.isNotBlank()) {
        AlertDialog(
            onDismissRequest = { showAlt = false },
            title = { Text("GIF description") },
            text = { Text(gif.alt) },
            confirmButton = {
                TextButton(onClick = { showAlt = false }) { Text("Close") }
            },
        )
    }
}

/** Quoted posts always display a still frame of the GIF. */
@Composable
fun QuotedGifThumb(gif: PostGif, modifier: Modifier = Modifier) {
    val app = LocalApp.current
    val colors = HeyNaija.colors
    val resolution = rememberGifResolution(gif)
    val scope = rememberCoroutineScope()
    var loadError by remember(gif.provider, gif.id) { mutableStateOf(false) }
    var retryTick by remember(gif.provider, gif.id) { mutableStateOf(0) }

    when {
        resolution is GifResolution.Unavailable -> {
            GifUnavailableBox(modifier.fillMaxWidth().height(120.dp))
        }
        resolution is GifResolution.Failed -> {
            GifRetryBox(
                modifier = modifier.fillMaxWidth().height(120.dp),
                onRetry = {
                    scope.launch { app.gifs.resolveKlipyBatch(listOf(gif.id), forceRetry = true) }
                },
            )
        }
        resolution is GifResolution.Loading -> {
            Box(
                modifier
                    .fillMaxWidth()
                    .height(120.dp)
                    .clip(Radii.control)
                    .background(colors.line),
            ) {
                GifPill("GIF", Modifier.align(Alignment.BottomStart).padding(6.dp))
            }
        }
        resolution is GifResolution.Ready -> {
            if (loadError) {
                GifRetryBox(
                    modifier = modifier.fillMaxWidth().height(120.dp),
                    onRetry = {
                        loadError = false
                        retryTick++
                    },
                )
            } else {
                Box(
                    modifier
                        .fillMaxWidth()
                        .height(120.dp)
                        .clip(Radii.control)
                        .background(colors.line),
                ) {
                    key(resolution.stillUrl, retryTick) {
                        AsyncImage(
                            model = stillOf(resolution.stillUrl),
                            contentDescription = gif.alt.ifBlank { "GIF via ${resolution.providerName}" },
                            contentScale = ContentScale.Crop,
                            onError = { loadError = true },
                            modifier = Modifier.matchParentSize(),
                        )
                    }
                    GifPill(
                        "GIF via ${resolution.providerName}",
                        Modifier.align(Alignment.BottomStart).padding(6.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun GifUnavailableBox(modifier: Modifier = Modifier) {
    val colors = HeyNaija.colors
    Box(
        modifier
            .clip(Radii.control)
            .background(colors.panel)
            .border(1.dp, colors.line, Radii.control),
        contentAlignment = Alignment.Center,
    ) {
        Text("GIF unavailable", style = MaterialTheme.typography.labelMedium, color = colors.muted)
    }
}

@Composable
private fun GifRetryBox(modifier: Modifier = Modifier, onRetry: () -> Unit) {
    val colors = HeyNaija.colors
    Column(
        modifier
            .clip(Radii.control)
            .background(colors.panel)
            .border(1.dp, colors.line, Radii.control)
            .padding(12.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("Could not load this GIF", style = MaterialTheme.typography.labelMedium, color = colors.muted)
        Spacer(Modifier.height(4.dp))
        TextButton(onClick = onRetry) {
            Text("Try again")
        }
    }
}

private enum class PictureState { Loading, Shown, Failed }

/** Over the place of a picture that did not load; on its own ground, since full screen has none. */
@Composable
private fun PictureRetry(modifier: Modifier = Modifier, onRetry: () -> Unit) {
    val colors = HeyNaija.colors
    Column(
        modifier.clip(Radii.control).background(colors.panel).padding(start = 12.dp, end = 12.dp, top = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("Could not load this picture", style = MaterialTheme.typography.labelMedium, color = colors.muted, textAlign = TextAlign.Center)
        TextButton(onClick = onRetry) {
            Text("Try again")
        }
    }
}

@Composable
fun GifPill(label: String, modifier: Modifier = Modifier) {
    val colors = HeyNaija.colors
    Text(
        label,
        modifier
            .clip(CircleShape)
            .background(colors.scrim)
            .padding(horizontal = 8.dp, vertical = 3.dp),
        style = MaterialTheme.typography.labelSmall,
        color = colors.onScrim,
        maxLines = 1,
    )
}

/**
 * Whether a GIF is moving: the reader's own choice (Pause or Play) if they made one,
 * otherwise it plays unless their device asks for less motion.
 */
fun gifPlaying(choice: Boolean?, reducedMotion: Boolean): Boolean = choice ?: !reducedMotion

/** See [rememberGifPlayback]. */
class GifPlayback(val playing: Boolean, val toggle: () -> Unit)

/**
 * Pause and Play for one GIF, as on the web (use-gif.tsx): anything that moves for more
 * than a few seconds can be paused. The reader's choice is kept while its screen is open,
 * so a paused GIF is still paused when they scroll back to it.
 */
@Composable
fun rememberGifPlayback(id: String): GifPlayback {
    val reducedMotion = rememberReducedMotion()
    var choice by rememberSaveable(id) { mutableStateOf<Boolean?>(null) }
    val playing = gifPlaying(choice, reducedMotion)
    return GifPlayback(playing) { choice = !playing }
}

/** The same for a picture a member uploaded; null if it does not move. An uploaded GIF is an animated WebP, which Android 7 and 8 cannot play. */
@Composable
fun rememberGifPlayback(image: PostImage): GifPlayback? =
    if (image.animated && supportsAnimatedWebp) rememberGifPlayback(image.src) else null

/** The button for it, for a corner of the GIF. The room around the pill takes the tap too, so it is not too small to hit. */
@Composable
fun GifToggle(playing: Boolean, onToggle: () -> Unit, modifier: Modifier = Modifier) {
    val colors = HeyNaija.colors
    val presses = remember { MutableInteractionSource() }
    Box(
        modifier
            .clickable(presses, indication = null, role = Role.Button, onClick = onToggle)
            .semantics { contentDescription = if (playing) "Pause GIF" else "Play GIF" }
            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
            .padding(8.dp),
        contentAlignment = Alignment.BottomEnd,
    ) {
        Row(
            Modifier
                .clip(CircleShape)
                .background(colors.scrim)
                .indication(presses, LocalIndication.current)
                .padding(horizontal = 9.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                if (playing) Icons.Pause else Icons.Play,
                contentDescription = null,
                modifier = Modifier.size(12.dp),
                tint = colors.onScrim,
            )
            Spacer(Modifier.width(4.dp))
            Text(
                if (playing) "Pause" else "Play",
                style = MaterialTheme.typography.labelSmall,
                color = colors.onScrim,
                maxLines = 1,
            )
        }
    }
}

/**
 * A picture a member uploaded, at [size]. A GIF that is not playing shows its still file,
 * or stops on its own first frame if it has already moved: that is here, so it stops at
 * once on a slow connection too, and full screen it is as sharp. Pausing or playing does
 * not blank it: the one on show stays until the other has loaded. [onShown] is given
 * each picture as it shows. One that will not load says so, and can be asked for again;
 * not when there is something behind it to see instead ([backed]).
 */
@Composable
fun UploadedImage(
    image: PostImage,
    size: String,
    playback: GifPlayback?,
    contentScale: ContentScale,
    modifier: Modifier = Modifier,
    backed: Boolean = false,
    onShown: ((Painter) -> Unit)? = null,
) {
    val context = LocalPlatformContext.current
    val url = mediaUrl(image.src, size)
    val moves = image.animated && playback?.playing == true
    var shown by remember(url) { mutableStateOf<Painter?>(null) }
    var moved by remember(url) { mutableStateOf(false) }
    var asked by remember(url) { mutableStateOf(1) }
    var state by remember(url) { mutableStateOf(PictureState.Loading) }
    val request = if (image.animated && !moves && moved) {
        stillOf(url)
    } else {
        val file = if (image.animated && !moves) mediaUrl(image.src, "still") else url
        remember(context, file) { ImageRequest.Builder(context).data(file).build() }
    }
    Box(modifier) {
        key(asked) {
            AsyncImage(
                // Only the first fades in. One frame fading into another would let the background through.
                model = if (shown == null) request else request.newBuilder().crossfade(false).build(),
                contentDescription = image.alt.ifBlank { null },
                placeholder = shown,
                // Playing it failed: it stays as it was. Pausing it did: anything but moving on.
                error = shown.takeIf { moves },
                onSuccess = {
                    state = PictureState.Shown
                    if (image.animated) {
                        shown = it.painter
                        if (moves) moved = true
                    }
                    onShown?.invoke(it.painter)
                },
                onError = {
                    // Then the still file is asked for, if it was not that.
                    moved = false
                    if (shown == null) state = PictureState.Failed
                },
                contentScale = contentScale,
                modifier = Modifier.matchParentSize(),
            )
        }
        when {
            state == PictureState.Failed && !backed -> PictureRetry(Modifier.align(Alignment.Center)) {
                state = PictureState.Loading
                asked++
            }
            // Asked for by hand, so it shows that it is on its way.
            state == PictureState.Loading && asked > 1 -> CircularProgressIndicator(Modifier.align(Alignment.Center).size(24.dp), strokeWidth = 2.dp)
        }
    }
}
