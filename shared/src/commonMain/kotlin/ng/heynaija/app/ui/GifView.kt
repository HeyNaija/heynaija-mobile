package ng.heynaija.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import ng.heynaija.app.LocalApp
import ng.heynaija.app.api.Post
import ng.heynaija.app.api.PostGif
import ng.heynaija.app.media.GifResolution
import ng.heynaija.app.media.isValidGifId
import ng.heynaija.app.platform.rememberReducedMotion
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
    LaunchedEffect(klipyIds) {
        if (klipyIds.isNotEmpty()) app.gifs.resolveKlipyBatch(klipyIds)
    }
}

@Composable
private fun rememberGifResolution(gif: PostGif): GifResolution {
    val app = LocalApp.current
    val klipyCache by app.gifs.klipyCache.collectAsState()
    val provider = gif.provider.lowercase()

    if (provider == "klipy" && isValidGifId(gif.id) && gif.id !in klipyCache) {
        // Fallback if rendered outside a list (for example, quoting a post in the composer).
        LaunchedEffect(gif.id) {
            app.gifs.resolveKlipyBatch(listOf(gif.id))
        }
    }

    return when (provider) {
        "giphy" -> app.gifs.giphyResolution(gif.id)
        "klipy" -> if (!isValidGifId(gif.id)) GifResolution.Unavailable else klipyCache[gif.id] ?: GifResolution.Loading
        else -> GifResolution.Unavailable
    }
}

@Composable
fun PostGifCard(gif: PostGif, modifier: Modifier = Modifier) {
    val colors = HeyNaija.colors
    val reducedMotion = rememberReducedMotion()
    val resolution = rememberGifResolution(gif)
    var playing by remember(gif.provider, gif.id, reducedMotion) { mutableStateOf(!reducedMotion) }
    var failed by remember(gif.provider, gif.id) { mutableStateOf(false) }
    var showAlt by remember { mutableStateOf(false) }

    when {
        resolution is GifResolution.Unavailable || failed -> {
            GifUnavailableBox(modifier.fillMaxWidth().aspectRatio(16f / 9f))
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
            val ratio = if (resolution.width > 0 && resolution.height > 0) {
                (resolution.width.toFloat() / resolution.height.toFloat()).coerceIn(VideoNarrowest, 2f)
            } else {
                16f / 9f
            }
            val url = if (playing) resolution.animatedUrl else resolution.stillUrl
            Box(
                modifier
                    .fillMaxWidth()
                    .heightIn(max = MediaMaxHeight)
                    .aspectRatio(ratio)
                    .clip(Radii.control)
                    .background(colors.panel)
                    .border(1.dp, colors.line, Radii.control)
                    .clickable { playing = !playing },
            ) {
                AsyncImage(
                    model = url,
                    contentDescription = gif.alt.ifBlank { "GIF via ${resolution.providerName}" },
                    contentScale = ContentScale.Crop,
                    onError = { failed = true },
                    modifier = Modifier.matchParentSize(),
                )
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
                Row(
                    Modifier
                        .align(Alignment.BottomEnd)
                        .padding(8.dp)
                        .clip(CircleShape)
                        .background(Color(0xB8070D0B))
                        .clickable { playing = !playing }
                        .semantics { contentDescription = if (playing) "Pause GIF" else "Play GIF" }
                        .padding(horizontal = 9.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        if (playing) Icons.Pause else Icons.Play,
                        contentDescription = null,
                        modifier = Modifier.size(12.dp),
                        tint = Color(0xFFEEF4F0),
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        if (playing) "Pause" else "Play",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFFEEF4F0),
                    )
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
    val colors = HeyNaija.colors
    val resolution = rememberGifResolution(gif)
    var failed by remember(gif.provider, gif.id) { mutableStateOf(false) }

    when {
        resolution is GifResolution.Unavailable || failed -> {
            GifUnavailableBox(modifier.fillMaxWidth().height(120.dp))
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
            Box(
                modifier
                    .fillMaxWidth()
                    .height(120.dp)
                    .clip(Radii.control)
                    .background(colors.line),
            ) {
                AsyncImage(
                    model = resolution.stillUrl,
                    contentDescription = gif.alt.ifBlank { "GIF via ${resolution.providerName}" },
                    contentScale = ContentScale.Crop,
                    onError = { failed = true },
                    modifier = Modifier.matchParentSize(),
                )
                GifPill(
                    "GIF via ${resolution.providerName}",
                    Modifier.align(Alignment.BottomStart).padding(6.dp),
                )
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
private fun GifPill(label: String, modifier: Modifier = Modifier) {
    Text(
        label,
        modifier
            .clip(CircleShape)
            .background(Color(0xB8070D0B))
            .padding(horizontal = 8.dp, vertical = 3.dp),
        style = MaterialTheme.typography.labelSmall,
        color = Color(0xFFEEF4F0),
    )
}
