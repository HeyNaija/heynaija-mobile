package ng.heynaija.app.platform

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import coil3.Canvas
import coil3.ImageLoader
import coil3.decode.DecodeResult
import coil3.decode.Decoder
import coil3.decode.ImageSource
import coil3.decode.SkiaImageDecoder
import coil3.fetch.SourceFetchResult
import coil3.request.Options
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okio.Buffer
import okio.BufferedSource
import okio.ByteString.Companion.encodeUtf8
import okio.use
import org.jetbrains.skia.AnimationDisposalMode
import org.jetbrains.skia.AnimationFrameInfo
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.Codec
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorInfo
import org.jetbrains.skia.ColorSpace
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.Data
import org.jetbrains.skia.EncodedOrigin
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageInfo
import org.jetbrains.skia.Rect
import org.jetbrains.skia.SamplingMode
import org.jetbrains.skia.impl.use
import kotlin.coroutines.CoroutineContext
import kotlin.time.ComparableTimeMark
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeSource

/**
 * GIFs and animated WebP on iOS, where Coil has no decoder for them: its own
 * ([SkiaImageDecoder]) draws the first frame. That one still draws what does not move,
 * and what this cannot play.
 */
internal class AnimatedImageDecoder(private val source: ImageSource, private val options: Options) : Decoder {
    override suspend fun decode(): DecodeResult {
        val bytes = source.source().use { it.readByteArray() }
        val image = try {
            AnimatedFrames.of(bytes)?.let { AnimatedImage(it) }
        } catch (_: Exception) {
            null
        }
        return if (image != null) {
            DecodeResult(image, isSampled = false)
        } else {
            SkiaImageDecoder(ImageSource(Buffer().write(bytes), options.fileSystem), options).decode()
        }
    }

    class Factory : Decoder.Factory {
        override fun create(result: SourceFetchResult, options: Options, imageLoader: ImageLoader): Decoder? =
            if (mayMove(result.source.source())) AnimatedImageDecoder(result.source, options) else null
    }
}

private val GIF = "GIF8".encodeUtf8()
private val RIFF = "RIFF".encodeUtf8()
private val WEBP_EXTENDED = "WEBPVP8X".encodeUtf8()
private const val WEBP_FLAGS = 20L
private const val WEBP_ANIMATED = 0x02

/** Whether a file is a GIF, which may have one frame, or a WebP that says it is animated. Nothing is read from [source]. */
internal fun mayMove(source: BufferedSource): Boolean = when {
    source.rangeEquals(0, GIF) -> true
    source.rangeEquals(0, RIFF) && source.rangeEquals(8, WEBP_EXTENDED) && source.request(WEBP_FLAGS + 1) ->
        source.buffer[WEBP_FLAGS].toInt() and WEBP_ANIMATED != 0
    else -> false
}

/** One frame, by its place in the file. Whoever holds it closes [image]. */
internal class AnimatedFrame(val index: Int, val image: Image)

/**
 * A file's frames, decoded one at a time into one buffer, so a long GIF takes no more
 * memory than a short one: the file, the buffer, and a second buffer for the few files
 * whose frames go back to an earlier one. Not for two threads at once.
 */
internal class AnimatedFrames private constructor(private val codec: Codec, private val infos: Array<AnimationFrameInfo>, private val bytes: Int) {
    val width = codec.imageInfo.width
    val height = codec.imageInfo.height

    /** How many frames there are to show: fewer than the file says once one of them will not decode. */
    var count = infos.size
        private set

    private val buffer = newBitmap()

    /** The frame in [buffer], to draw the next one over. */
    private var held = NONE

    /** A frame kept aside while the one after it, which is not to be drawn over, is in [buffer]. */
    private var kept: Bitmap? = null
    private var keptFrame = NONE

    /** In memory: the file, the buffers, the frame shown and the one waiting to be. */
    val size: Long get() = bytes + (if (kept == null) 3L else 4L) * width * height * BYTES_PER_PIXEL

    fun duration(frame: Int): Int = shownFor(infos[frame].duration)

    /** The frame after [frame], the first again after the last; null once there is no second one to show. */
    fun after(frame: Int): AnimatedFrame? {
        val next = frame + 1
        if (next < count) {
            try {
                return AnimatedFrame(next, decode(next))
            } catch (_: Exception) {
                // The rest of the file is missing or broken: what there is of it plays.
                count = next
            }
        }
        if (count < 2) return null
        return try {
            AnimatedFrame(0, decode(0))
        } catch (_: Exception) {
            count = 1
            null
        }
    }

    /** Throws when the file's data for it is missing or broken. */
    fun decode(frame: Int): Image {
        val info = infos[frame]
        // Any frame from the one it needs up to the last will do to draw over, but for one that is to be undone.
        fun drawsOver(other: Int) = other in info.requiredFrame..<frame && !undone(other)
        if (info.requiredFrame != NONE && !drawsOver(held)) {
            val back = kept
            if (back != null && drawsOver(keptFrame)) {
                back.copyInto(buffer)
                held = keptFrame
            }
        }
        if (undone(frame) && held != NONE && !undone(held) && keptFrame != held) {
            buffer.copyInto(kept ?: newBitmap().also { kept = it })
            keptFrame = held
        }
        // With nothing to draw over, the codec decodes the frames it needs again itself.
        val over = if (info.requiredFrame != NONE && drawsOver(held)) held else NONE
        held = NONE
        codec.readPixels(buffer, frame, over)
        held = frame
        // A copy, since the buffer goes on changing.
        return Image.makeFromBitmap(buffer)
    }

    private fun undone(frame: Int) = infos[frame].disposalMethod == AnimationDisposalMode.RESTORE_PREVIOUS

    private fun newBitmap(): Bitmap {
        val info = ImageInfo(ColorInfo(ColorType.N32, ColorAlphaType.PREMUL, ColorSpace.sRGB), width, height)
        val bitmap = Bitmap()
        check(bitmap.allocPixels(info)) { "No memory for a frame of $width × $height" }
        return bitmap
    }

    private fun Bitmap.copyInto(other: Bitmap) {
        Canvas(other).use { check(it.writePixels(this, 0, 0)) { "Could not copy a frame" } }
    }

    companion object {
        private const val NONE = -1
        private const val BYTES_PER_PIXEL = 4

        /** The largest frame played, 16 MB of pixels: the server's own GIFs are 1600 at most on their long edge. */
        const val MAX_PIXELS = 2048 * 2048

        /** Null for a file with one frame, and one this cannot play. */
        fun of(bytes: ByteArray): AnimatedFrames? {
            val data = Data.makeFromBytes(bytes)
            val codec = try {
                Codec.makeFromData(data)
            } catch (_: IllegalArgumentException) {
                return null
            } finally {
                data.close()
            }
            val info = codec.imageInfo
            val playable = info.width.toLong() * info.height in 1..MAX_PIXELS &&
                // Turned by its metadata, which only a picture from a camera is.
                codec.encodedOrigin == EncodedOrigin.TOP_LEFT
            val frames = if (playable) codec.framesInfo else arrayOf()
            if (frames.size < 2) {
                codec.close()
                return null
            }
            return AnimatedFrames(codec, frames, bytes.size)
        }

        /** Browsers show a frame that asks for 10 ms or less for 100 ms, and GIFs are made for that. */
        fun shownFor(asked: Int): Int = if (asked <= 10) 100 else asked
    }
}

/** Frames are decoded a few at a time, however many GIFs are on the screen. */
private val decoding = Dispatchers.Default.limitedParallelism(2)

/**
 * A GIF being played. Drawing it starts the wait for its next frame, and that frame asks
 * to be drawn, so one that is off the screen, or whose app is in the background, gets no
 * further than the next frame. It plays on from there when it is drawn again. It loops
 * for as long as it is shown, as on Android.
 *
 * Coil and Compose use it on the main thread; only the decoding is on another.
 */
internal class AnimatedImage(
    private val frames: AnimatedFrames,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main),
    private val decoder: CoroutineContext = decoding,
    private val time: TimeSource.WithComparableMarks = TimeSource.Monotonic,
) : coil3.Image {
    private var shown = AnimatedFrame(0, frames.decode(0))

    /** When [shown] was to be shown; null before the first is drawn. */
    private var since: ComparableTimeMark? = null
    private var next: Job? = null
    private var ended = false

    /** Read while drawing, so that a new frame is drawn. */
    private var changes by mutableIntStateOf(0)

    val frame: Int get() = shown.index

    override val size: Long get() = frames.size
    override val width: Int get() = frames.width
    override val height: Int get() = frames.height

    /** Not from one place to another: each plays on its own. Coil then keeps the file, not this, for the next time. */
    override val shareable: Boolean get() = false

    override fun draw(canvas: Canvas) {
        changes
        val whole = Rect.makeWH(width.toFloat(), height.toFloat())
        canvas.drawImageRect(shown.image, whole, whole, SamplingMode.LINEAR, null, true)
        if (since == null) since = time.markNow()
        if (!ended && next?.isActive != true) next = scope.launch { showNext() }
    }

    private suspend fun showNext() {
        val length = frames.duration(shown.index).milliseconds
        val due = (since ?: time.markNow()) + length
        val following = withContext(decoder) { frames.after(shown.index) }
        if (following == null) {
            ended = true
            return
        }
        delay(-due.elapsedNow())
        // By its own clock, unless it has fallen behind, as after being off the screen.
        since = if (due.elapsedNow() < length) due else time.markNow()
        val last = shown
        shown = following
        // What has been drawn keeps its own hold on it.
        last.image.close()
        changes++
    }
}
