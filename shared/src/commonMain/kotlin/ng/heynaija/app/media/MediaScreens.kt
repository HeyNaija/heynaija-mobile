package ng.heynaija.app.media

import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.delay
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.TransformableState
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import ng.heynaija.app.LocalApp
import ng.heynaija.app.api.PostImage
import ng.heynaija.app.nav.Layer
import ng.heynaija.app.nav.rememberLayerProgress
import ng.heynaija.app.platform.rememberReducedMotion
import ng.heynaija.app.theme.Motion
import ng.heynaija.app.ui.GifPlayback
import ng.heynaija.app.ui.GifToggle
import ng.heynaija.app.ui.Icons
import ng.heynaija.app.ui.UploadedImage
import ng.heynaija.app.ui.rememberGifPlayback

private val Scrim = Color(0xFF070D0B)
private val OnScrim = Color(0xFFEEF4F0)

/** The corners of a picture or video in a post (Radii.control), which straighten as it grows. */
private val PostCorner = 8.dp

@Composable
private fun CloseButton(modifier: Modifier, onClose: () -> Unit) {
    Box(
        modifier
            .statusBarsPadding()
            .padding(12.dp)
            .size(40.dp)
            .clip(CircleShape)
            .background(Color(0x99000000))
            .pointerInput(Unit) { detectTapGestures { onClose() } },
        contentAlignment = Alignment.Center,
    ) { Icon(Icons.Close, "Close", Modifier.size(22.dp), tint = OnScrim) }
}

/**
 * Closes a layer once: it is told by Close, Back and a swipe, which may come
 * together, and the layer stays on screen a moment as it leaves.
 */
@Composable
private fun rememberClose(layer: Layer): () -> Unit {
    val app = LocalApp.current
    val visible by rememberUpdatedState(layer.visible)
    return remember(app) { { if (visible) app.navigator.pop() } }
}

/**
 * A post's pictures, full screen, over the screen they were opened from: swipe
 * between them, pinch or double-tap to zoom. The picture grows from where it sits
 * in the post ([origins]) and shrinks back into it, or into the one swiped to,
 * when it closes: with Close, Back, or a swipe up or down.
 */
@Composable
fun ImageViewer(images: List<PostImage>, start: Int, origins: List<MediaOrigin>?, layer: Layer) {
    val reduced = rememberReducedMotion()
    val progress = rememberLayerProgress(layer, Motion.grow, Motion.shrink, reduced)
    val gesture = remember { HeroGesture() }
    val close = rememberClose(layer)
    val pager = rememberPagerState(initialPage = start) { images.size }
    // Chosen per GIF, so pausing one does not pause the next.
    val playback = images.map { rememberGifPlayback(it) }
    val zooms = remember(images) { images.map { Zoom() } }
    // The post leaves a gap where the picture showing goes back. With Reduce Motion it
    // fades instead, so the post keeps it.
    val origin = origins?.getOrNull(pager.currentPage)?.takeUnless { reduced }
    DisposableEffect(origin) {
        origin?.hidden = true
        onDispose { origin?.hidden = false }
    }
    // Behind the black, the post's row follows, so the picture shrinks back into a place that is on screen.
    LaunchedEffect(pager, origins) {
        snapshotFlow { pager.settledPage }.drop(1).collect { page -> origins?.getOrNull(page)?.bringIntoView?.invoke() }
    }
    // Closed while zoomed: it zooms out as it shrinks.
    LaunchedEffect(layer.visible) { if (!layer.visible) zooms[pager.currentPage].reset() }
    val settled by remember { derivedStateOf { progress.value == 1f && gesture.atRest } }
    val chrome by animateFloatAsState(if (settled && layer.visible) 1f else 0f, tween(150))
    var at by remember { mutableStateOf(Offset.Zero) }
    val corner = with(LocalDensity.current) { PostCorner.toPx() }

    BoxWithConstraints(Modifier.fillMaxSize().onGloballyPositioned { at = it.positionInRoot() }) {
        val screen = Rect(0f, 0f, constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat())
        HeroBack(layer.visible, gesture, screen.width, close)
        // Where page [page]'s picture is drawn, unless it is at rest, full screen.
        fun frame(page: Int): HeroFrame? {
            if (page != pager.currentPage || (progress.value == 1f && gesture.atRest)) return null
            val image = images[page]
            val aspect = image.width.toFloat() / image.height
            val to = fitInside(aspect, screen).movedBy(gesture.offset, gesture.scale)
            if (reduced) return HeroFrame(to, to, 0f, progress.value)
            val from = origins?.getOrNull(page)
            return heroFrame(from?.bounds?.translate(-at), from?.crop ?: true, aspect, to, progress.value, corner)
        }
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = progress.value * (1f - gesture.away) }.background(Scrim))
        HorizontalPager(
            pager,
            Modifier
                .fillMaxSize()
                .swipeToClose(gesture, enabled = { layer.visible && progress.value == 1f && zooms[pager.currentPage].scale == 1f }, onClose = close),
            userScrollEnabled = settled,
        ) { page ->
            Zoomable(images[page], playback[page], zooms[page], origins?.getOrNull(page)?.painter) { frame(page) }
        }
        CloseButton(Modifier.align(Alignment.TopStart).graphicsLayer { alpha = chrome }, close)
        if (images.size > 1) {
            Text(
                "${pager.currentPage + 1} of ${images.size}",
                Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 22.dp).graphicsLayer { alpha = chrome },
                style = MaterialTheme.typography.labelLarge,
                color = OnScrim,
            )
        }
        val alt = images[pager.currentPage].alt
        Column(Modifier.align(Alignment.BottomStart).fillMaxWidth().graphicsLayer { alpha = chrome }) {
            playback[pager.currentPage]?.let { gif ->
                GifToggle(gif.playing, gif.toggle, Modifier.align(Alignment.End).let { if (alt.isBlank()) it.navigationBarsPadding() else it })
            }
            if (alt.isNotBlank()) {
                Text(
                    alt,
                    Modifier.background(Color(0xB3000000)).padding(16.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    color = OnScrim,
                )
            }
        }
    }
}

/** How far a picture is zoomed in, and moved while it is. */
@Stable
private class Zoom {
    var scale by mutableFloatStateOf(1f)
    var offset by mutableStateOf(Offset.Zero)
    val transform = TransformableState { zoom, pan, _ ->
        scale = (scale * zoom).coerceIn(1f, 5f)
        offset = if (scale == 1f) Offset.Zero else offset + pan
    }

    fun toggle() {
        if (scale > 1f) {
            scale = 1f
            offset = Offset.Zero
        } else {
            scale = 2.5f
        }
    }

    suspend fun reset() {
        val from = scale
        val moved = offset
        if (from == 1f) return
        animate(0f, 1f, animationSpec = Motion.shrink) { f, _ ->
            scale = from + (1f - from) * f
            offset = moved * (1f - f)
        }
    }
}

/**
 * One picture, whole on the screen, to pinch or double-tap. On its way in or out
 * ([frame] is not null) it is drawn where the frame says and cut to its shape; the
 * post's own picture ([still]) shows at once under it until the large one loads.
 */
@Composable
private fun Zoomable(image: PostImage, playback: GifPlayback?, zoom: Zoom, still: Painter?, frame: () -> HeroFrame?) {
    var loaded by remember(image) { mutableStateOf(false) }
    // The large one fades in as it loads: the post's stays under it until it has.
    var covered by remember(image) { mutableStateOf(false) }
    LaunchedEffect(loaded) {
        if (loaded) {
            delay(FADE_IN_MS)
            covered = true
        }
    }
    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .pointerInput(zoom) { detectTapGestures(onDoubleTap = { zoom.toggle() }) }
            // Only take the pan once zoomed, so a swipe at normal size turns the page.
            .transformable(zoom.transform, canPan = { zoom.scale > 1f })
            .drawWithContent {
                val f = frame()
                if (f == null) {
                    drawContent()
                } else {
                    val shape = Path().apply { addRoundRect(RoundRect(f.clip, CornerRadius(f.corner))) }
                    clipPath(shape) { this@drawWithContent.drawContent() }
                }
            },
    ) {
        val fit = fitInside(image.width.toFloat() / image.height, Rect(0f, 0f, constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat()))
        Box(
            Modifier
                .placedAt { fit }
                .graphicsLayer {
                    val f = frame()
                    transformOrigin = TransformOrigin(0f, 0f)
                    if (f != null && fit.width > 0f) {
                        val scale = f.content.width / fit.width
                        scaleX = scale
                        scaleY = scale
                        translationX = f.content.left - fit.left
                        translationY = f.content.top - fit.top
                        alpha = f.alpha
                    }
                }
                .graphicsLayer {
                    scaleX = zoom.scale
                    scaleY = zoom.scale
                    translationX = zoom.offset.x
                    translationY = zoom.offset.y
                },
        ) {
            if (still != null && !covered) Image(still, null, Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds)
            UploadedImage(image, "1600", playback, ContentScale.Fit, Modifier.fillMaxSize(), backed = still != null, onShown = { loaded = true })
        }
    }
}

/**
 * A post's clip, full screen, over the screen it was opened from. It is the post's
 * own player ([lend]), which plays on as its frame grows from the post ([origin])
 * to the screen, and shrinks back into the post when it closes: with Exit full
 * screen, Close, Back, or a swipe up or down. With Reduce Motion it does not move:
 * the screen darkens around the post, then the clip is full screen ([cutFrame]).
 * Without the post's player (Android made the screens again while it was open), it
 * plays on with one of its own.
 */
@Composable
fun VideoScreen(url: String, startMs: Long, origin: MediaOrigin?, lend: VideoLend?, layer: Layer) {
    val app = LocalApp.current
    val reduced = rememberReducedMotion()
    val borrowed = lend?.takeIf { it.releasedAt == null }
    // It grows once its picture is here: until then the post shows it, so it never goes black.
    // A paused clip may draw nothing new, so it waits only a moment.
    LaunchedEffect(borrowed) {
        delay(PICTURE_WAIT_MS)
        borrowed?.openAnyway()
    }
    val progress = rememberLayerProgress(
        layer, Motion.grow, Motion.shrink, reduced,
        ready = borrowed == null || borrowed.stage != LendStage.Opening,
        // Shrunk into the post, it stays until the post draws the picture again. An ended
        // clip draws nothing new: the post puts its poster back at once.
        beforeGone = {
            val lent = borrowed
            if (lent != null) {
                lent.handBack()
                if (!lent.handle.state.value.ended) {
                    withTimeoutOrNull(PICTURE_WAIT_MS) { snapshotFlow { lent.out }.first { !it } }
                }
            }
        },
    )
    val gesture = remember { HeroGesture() }
    val close = rememberClose(layer)
    // The post has its player back once this has gone, not before: it plays here until then.
    DisposableEffect(lend) { onDispose { lend?.giveBack() } }
    val settled by remember { derivedStateOf { progress.value == 1f && gesture.atRest } }
    val chrome by animateFloatAsState(if (settled && layer.visible) 1f else 0f, tween(150))
    var at by remember { mutableStateOf(Offset.Zero) }
    val density = LocalDensity.current
    val corner = with(density) { PostCorner.toPx() }
    val statusBar = WindowInsets.statusBars.getTop(density).toFloat()

    BoxWithConstraints(Modifier.fillMaxSize().onGloballyPositioned { at = it.positionInRoot() }) {
        val screen = Rect(0f, statusBar, constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat())
        HeroBack(layer.visible, gesture, screen.width, close)
        fun frame(): HeroFrame {
            val to = screen.movedBy(gesture.offset, gesture.scale)
            val from = origin?.bounds?.translate(-at)
            if (reduced) return cutFrame(from, to, full = layer.visible && progress.value == 1f, progress.value)
            return heroFrame(from, false, 0f, to, progress.value, corner)
        }
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = progress.value * (1f - gesture.away) }.background(Scrim))
        Box(
            Modifier
                // Really that size, not drawn smaller: the player is the platform's own view.
                .placedAt { frame().clip }
                .graphicsLayer {
                    val f = frame()
                    alpha = f.alpha
                    shape = RoundedCornerShape(f.corner)
                    clip = true
                }
                .background(Color.Black)
                .swipeToClose(gesture, enabled = { layer.visible && progress.value == 1f }, onClose = close),
        ) {
            if (borrowed != null) {
                VideoView(borrowed.handle, Modifier.fillMaxSize(), fullScreen = true, onFullScreen = close, controls = settled, onShown = borrowed::shown)
            } else {
                val place = remember(url) { app.videoPlace(url) }
                VideoPlayer(
                    url,
                    Modifier.fillMaxSize(),
                    startMs = lend?.releasedAt ?: place?.positionMs ?: startMs,
                    fullScreen = true,
                    onFullScreen = { close() },
                    startMuted = place?.muted == true,
                    // Closing full screen while it plays: the post it came from plays on from here.
                    onLeave = { left -> app.keepVideoPlace(url, if (left.ended) null else VideoPlace(left.positionMs, left.muted, carryOn = left.playing)) },
                    controls = settled,
                )
            }
        }
        CloseButton(Modifier.align(Alignment.TopStart).graphicsLayer { alpha = chrome }, close)
    }
}

/** A little longer than a picture takes to fade in as it loads (Coil's crossfade, 200 ms). */
private const val FADE_IN_MS = 300L

/** How long a clip moving between the post and full screen waits for its first picture there. */
private const val PICTURE_WAIT_MS = 400L
