package ng.heynaija.app.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import ng.heynaija.app.platform.stillDecoder

/** [data] for an AsyncImage where it must not move: its first frame, if it is a GIF or an animated WebP. */
@Composable
fun stillOf(data: Any): ImageRequest {
    val context = LocalPlatformContext.current
    return remember(context, data) {
        ImageRequest.Builder(context)
            .data(data)
            .decoderFactory(stillDecoder())
            // Kept apart from the one that moves, or playing it would find this.
            .memoryCacheKeyExtra("still", "true")
            .build()
    }
}
