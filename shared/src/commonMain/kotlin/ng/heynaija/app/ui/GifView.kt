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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import kotlinx.coroutines.launch
import ng.heynaija.app.LocalApp
import ng.heynaija.app.api.Post
import ng.heynaija.app.api.PostGif
import ng.heynaija.app.media.GifResolution
import ng.heynaija.app.media.isValidGifId
import ng.heynaija.app.media.klipyResolution
import ng.heynaija.app.platform.rememberReducedMotion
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
    val reducedMotion = rememberReducedMotion()
    val canAnimate = supportsGifAnimation
    val resolution = rememberGifResolution(gif)
    val scope = rememberCoroutineScope()
    var playing by remember(gif.provider, gif.id, reducedMotion, canAnimate) {
        mutableStateOf(canAnimate && !reducedMotion)
    }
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
                        .let { base -> if (canAnimate) base.clickable { playing = !playing } else base },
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
                    if (canAnimate) {
                        Row(
                            Modifier
                                .align(Alignment.BottomEnd)
                                .padding(8.dp)
                                .clip(CircleShape)
                                .background(colors.scrim)
                                .clickable { playing = !playing }
                                .semantics { contentDescription = if (playing) "Pause GIF" else "Play GIF" }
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
                            )
                        }
                    }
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

@Composable
private fun GifPill(label: String, modifier: Modifier = Modifier) {
    val colors = HeyNaija.colors
    Text(
        label,
        modifier
            .clip(CircleShape)
            .background(colors.scrim)
            .padding(horizontal = 8.dp, vertical = 3.dp),
        style = MaterialTheme.typography.labelSmall,
        color = colors.onScrim,
    )
}
