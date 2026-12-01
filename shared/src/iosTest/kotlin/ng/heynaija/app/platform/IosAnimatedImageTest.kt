package ng.heynaija.app.platform

import androidx.compose.runtime.snapshots.Snapshot
import coil3.BitmapImage
import coil3.PlatformContext
import coil3.decode.DecodeResult
import coil3.decode.ImageSource
import coil3.request.Options
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.testTimeSource
import okio.Buffer
import okio.FileSystem
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.Canvas
import org.jetbrains.skia.Image
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.io.encoding.Base64
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Four frames of 4 × 4: red for 100 ms; its top left quarter green, to be undone, for "0" ms;
 * its bottom right quarter blue, to be cleared, for 50 ms; then its top right pixel white, for 20 ms.
 */
private val GIF = Base64.decode(
    "R0lGODlhBAAEAJEAAP8AAAD/AAAA/////yH/C05FVFNDQVBFMi4wAwEAAAAh+QQECgAAACwAAAAABAAEAAACCgQIECBAgAABAgUAIfkE" +
        "DAAAAAAsAAAAAAIAAgAAAgNMmBQAIfkECAUAAAAsAgACAAIAAgAAAgOUKBUAIfkEBAIAAAAsAwAAAAEAAQAAAgJcAQA7",
)

/** The same, as gif2webp makes it. */
private val WEBP = Base64.decode(
    "UklGRvYAAABXRUJQVlA4WAoAAAASAAAAAwAAAwAAQU5JTQYAAAAAAP//AABBTk1GKAAAAAAAAAAAAAMAAAMAAGQAAAJWUDhMDwAAAC8D" +
        "wAAABxD9j/4HIqL/AQBBTk1GKAAAAAAAAAAAAAEAAAEAAGQAAABWUDhMDwAAAC8BQAAAB9D/iP4HIqL/AQBBTk1GMAAAAAAAAAAAAAMA" +
        "AAMAADIAAABWUDhMGAAAAC8DwAAQFxDzLyAo8n+0+Q/44ApQEf0PBkFOTUYyAAAAAQAAAAAAAQAAAwAAFAAAAlZQOEwaAAAALwHAABAX" +
        "MP/zP//zH6AFhW3boLA4iOh/fAE=",
)

/** The first frame alone. */
private val STILL = Base64.decode("R0lGODlhBAAEAJEAAP8AAAD/AAAA/////yH5BAQKAAAALAAAAAAEAAQAAAIKBAgQIECAAAECBQA7")

private const val RED = 0xFFFF0000.toInt()
private const val GREEN = 0xFF00FF00.toInt()
private const val BLUE = 0xFF0000FF.toInt()
private const val WHITE = 0xFFFFFFFF.toInt()
private const val CLEAR = 0

@OptIn(ExperimentalCoroutinesApi::class)
class IosAnimatedImageTest {
    private fun Image.pixels(): (Int, Int) -> Int {
        val bitmap = Bitmap.makeFromImage(this)
        return { x, y -> bitmap.getColor(x, y) }
    }

    /** Its top left, top right and bottom right pixels. */
    private fun Image.corners(): List<Int> = pixels().let { listOf(it(0, 0), it(3, 0), it(3, 3)) }

    private val eachFrame = listOf(
        listOf(RED, RED, RED),
        listOf(GREEN, RED, RED),
        listOf(RED, RED, BLUE),
        listOf(RED, WHITE, CLEAR),
    )

    private fun TestScope.image(bytes: ByteArray = GIF) =
        AnimatedImage(assertNotNull(AnimatedFrames.of(bytes)), backgroundScope, EmptyCoroutineContext, testTimeSource)

    private val canvas = Canvas(Bitmap().apply { allocN32Pixels(4, 4) })

    private suspend fun decode(bytes: ByteArray): DecodeResult =
        AnimatedImageDecoder(ImageSource(Buffer().write(bytes), FileSystem.SYSTEM), Options(PlatformContext.INSTANCE)).decode()

    @Test
    fun onlyAGifAndAnAnimatedWebpMayMove() {
        assertTrue(mayMove(Buffer().write(GIF)))
        assertTrue(mayMove(Buffer().write(WEBP)))
        val plain = WEBP.copyOf().also { it[20] = 0x10 }
        assertFalse(mayMove(Buffer().write(plain)))
        assertFalse(mayMove(Buffer().write(byteArrayOf(-1, -40, -1))))
        assertFalse(mayMove(Buffer()))
        val read = Buffer().write(WEBP)
        mayMove(read)
        assertEquals(WEBP.size.toLong(), read.size)
    }

    @Test
    fun eachFrameIsDrawnOverTheOneItFollows() {
        for (bytes in listOf(GIF, WEBP)) {
            val frames = assertNotNull(AnimatedFrames.of(bytes))
            assertEquals(4, frames.count)
            assertEquals(listOf(100, 100, 50, 20), (0..3).map(frames::duration))
            var at = 0
            assertEquals(eachFrame[0], frames.decode(0).corners())
            // Round twice, as the second time starts from what the first left behind.
            repeat(8) {
                val next = assertNotNull(frames.after(at))
                at = next.index
                assertEquals(eachFrame[at], next.image.corners())
            }
            assertEquals(0, at)
        }
    }

    @Test
    fun aFrameCanBeDecodedOutOfTurn() {
        for (bytes in listOf(GIF, WEBP)) for (frame in 0..3) {
            assertEquals(eachFrame[frame], assertNotNull(AnimatedFrames.of(bytes)).decode(frame).corners())
        }
    }

    @Test
    fun itTakesNoMoreMemoryThanTheFileAndItsBuffers() {
        val frames = assertNotNull(AnimatedFrames.of(GIF))
        frames.decode(0)
        assertEquals(GIF.size + 3L * 4 * 4 * 4, frames.size)
        // The second frame is to be undone, so the first is kept aside.
        frames.after(0)
        assertEquals(GIF.size + 4L * 4 * 4 * 4, frames.size)
        frames.after(1)
        frames.after(2)
        frames.after(3)
        assertEquals(GIF.size + 4L * 4 * 4 * 4, frames.size)
    }

    @Test
    fun aFileCutShortPlaysWhatThereIs() {
        val frames = assertNotNull(AnimatedFrames.of(GIF.copyOf(GIF.size - 32)))
        frames.decode(0)
        var at = 0
        repeat(6) { at = assertNotNull(frames.after(at)).index }
        assertTrue(frames.count in 2..3)
    }

    @Test
    fun whatDoesNotMoveIsDecodedAsAPicture() = runTest {
        assertNull(AnimatedFrames.of(STILL))
        assertNull(AnimatedFrames.of(byteArrayOf(1, 2, 3)))
        assertIs<BitmapImage>(decode(STILL).image)
        val moving = decode(GIF).image
        assertIs<AnimatedImage>(moving)
        assertFalse(moving.shareable)
        assertEquals(4 to 4, moving.width to moving.height)
    }

    @Test
    fun eachFrameIsShownForItsTime() = runTest {
        val image = image()
        val shown = mutableListOf<Pair<Long, Int>>()
        // Drawn 100 times a second, as a screen does.
        repeat(60) {
            image.draw(canvas)
            runCurrent()
            if (shown.lastOrNull()?.second != image.frame) shown += currentTime to image.frame
            advanceTimeBy(10)
            runCurrent()
        }
        assertEquals(listOf(0L to 0, 100L to 1, 200L to 2, 250L to 3, 270L to 0, 370L to 1, 470L to 2, 520L to 3, 540L to 0), shown)
    }

    @Test
    fun itStopsWhenItIsNotDrawn() = runTest {
        val image = image()
        image.draw(canvas)
        advanceTimeBy(10_000)
        runCurrent()
        // The frame that was waiting, and no more.
        assertEquals(1, image.frame)
        // Drawn again, it plays on: the next frame was due, and the one after keeps its time.
        image.draw(canvas)
        advanceTimeBy(1)
        runCurrent()
        assertEquals(2, image.frame)
        image.draw(canvas)
        advanceTimeBy(48)
        runCurrent()
        assertEquals(2, image.frame)
        advanceTimeBy(2)
        runCurrent()
        assertEquals(3, image.frame)
    }

    @Test
    fun drawingItTwiceDoesNotPlayItTwiceAsFast() = runTest {
        val image = image()
        repeat(5) { image.draw(canvas) }
        advanceTimeBy(150)
        runCurrent()
        assertEquals(1, image.frame)
    }

    @Test
    fun aNewFrameIsDrawnByWhatDrewTheLast() = runTest {
        val image = image()
        val read = mutableSetOf<Any>()
        Snapshot.observe(readObserver = { read.add(it) }) { image.draw(canvas) }
        val changed = mutableSetOf<Any>()
        val observer = Snapshot.registerApplyObserver { objects, _ -> changed.addAll(objects) }
        try {
            advanceTimeBy(101)
            runCurrent()
            Snapshot.sendApplyNotifications()
        } finally {
            observer.dispose()
        }
        assertTrue(read.any { it in changed })
    }
}
