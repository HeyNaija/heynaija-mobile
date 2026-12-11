package ng.heynaija.app.ui

import androidx.compose.animation.core.animate
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import ng.heynaija.app.media.closesOnRelease
import ng.heynaija.app.nav.Layer
import ng.heynaija.app.nav.LayerBack
import ng.heynaija.app.nav.rememberLayerProgress
import ng.heynaija.app.platform.rememberReducedMotion
import ng.heynaija.app.theme.HeyNaija
import ng.heynaija.app.theme.Motion
import ng.heynaija.app.theme.Radii
import kotlin.math.roundToInt

/** How far the sheet's top stays below the status bar, at least. */
private val SheetGap = 8.dp

/** The most of the screen's height a sheet takes, as the web's `.gist-sheet` (88dvh). */
private const val SHEET_MOST = 0.88f

/** True inside a sheet, whose bars take its colour (surface) rather than the page's. */
val LocalOnSheet = staticCompositionLocalOf { false }

/**
 * A sheet over the screen it was opened from, as iOS and Material present a short
 * task: it rises from the bottom while that screen dims and stays where it was. It
 * closes ([onClose]) with a swipe down (on its handle, its top bar, or the form once
 * it is scrolled to the top), a tap on the dimmed screen, the form's Close, or Back;
 * a back gesture lowers it a little as the finger moves. As the web's `.gist-sheet`,
 * it is the surface colour and up to 88% of the screen's height, tall enough for a
 * form and the keyboard. Reduce Motion fades it in and out.
 */
@Composable
fun LayerSheet(layer: Layer, onClose: () -> Unit, content: @Composable () -> Unit) {
    val colors = HeyNaija.colors
    val density = LocalDensity.current
    val reduced = rememberReducedMotion()
    val progress = rememberLayerProgress(layer, Motion.rise, Motion.fall, reduced)
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    // How far it has been pulled down, in px, and how far a back gesture has gone (0 to 1).
    var pulled by remember { mutableFloatStateOf(0f) }
    var back by remember { mutableFloatStateOf(0f) }
    var height by remember { mutableFloatStateOf(1f) }
    val visible by rememberUpdatedState(layer.visible)
    val closing by rememberUpdatedState(onClose)
    val close: () -> Unit = remember { { if (visible) closing() } }
    // The keyboard goes as it starts down, not after.
    LaunchedEffect(layer.visible) { if (!layer.visible) focus.clearFocus() }
    LayerBack(
        enabled = layer.visible,
        onSwipe = { back = it.progress },
        onCancel = { scope.launch { animate(back, 0f, animationSpec = Motion.settle) { v, _ -> back = v } } },
        onBack = close,
    )
    val flick = with(density) { 1000.dp.toPx() }
    fun letGo(velocity: Float) {
        if (closesOnRelease(pulled, velocity, far = height * 0.25f, flick = flick)) {
            close()
        } else {
            scope.launch { animate(pulled, 0f, animationSpec = Motion.settle) { v, _ -> pulled = v } }
        }
    }
    // The form scrolls first; at its top, a pull down moves the sheet, and a push up takes it back up.
    val scroll = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (available.y >= 0f || pulled <= 0f) return Offset.Zero
                val used = maxOf(available.y, -pulled)
                pulled += used
                return Offset(0f, used)
            }

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (source != NestedScrollSource.UserInput || available.y <= 0f) return Offset.Zero
                pulled += available.y
                return Offset(0f, available.y)
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (pulled <= 0f) return Velocity.Zero
                letGo(available.y)
                return available
            }
        }
    }
    val drag = rememberDraggableState { pulled = (pulled + it).coerceAtLeast(0f) }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val top = maxOf(
            WindowInsets.statusBars.getTop(density) + with(density) { SheetGap.roundToPx() },
            (constraints.maxHeight * (1f - SHEET_MOST)).roundToInt(),
        )
        height = (constraints.maxHeight - top).toFloat().coerceAtLeast(1f)
        // The screen it came from, dimmed. A tap there closes the sheet.
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = progress.value * (1f - (pulled / height).coerceIn(0f, 1f)) * (1f - 0.3f * back) }
                .background(colors.modalScrim)
                .pointerInput(Unit) { detectTapGestures { close() } },
        )
        Column(
            Modifier
                .fillMaxSize()
                .padding(top = with(density) { top.toDp() })
                .offset {
                    val rise = if (reduced) 0f else (1f - progress.value) * height
                    IntOffset(0, (rise + pulled + back * 48.dp.toPx()).roundToInt())
                }
                .graphicsLayer { alpha = if (reduced) progress.value else 1f }
                .clip(Radii.sheet)
                .background(colors.surface)
                .border(1.dp, colors.line, Radii.sheet)
                // The sheet already stands clear of the status bar.
                .consumeWindowInsets(WindowInsets.statusBars)
                .nestedScroll(scroll)
                .draggable(drag, Orientation.Vertical, onDragStopped = { letGo(it) }),
        ) {
            Box(
                Modifier
                    .align(Alignment.CenterHorizontally)
                    .padding(top = 8.dp)
                    .size(width = 36.dp, height = 4.dp)
                    .clip(CircleShape)
                    .background(colors.lineStrong),
            )
            CompositionLocalProvider(LocalOnSheet provides true, content = content)
        }
    }
}
