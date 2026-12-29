package ng.heynaija.app.media

import coil3.ImageLoader
import coil3.PlatformContext
import coil3.disk.DiskCache
import coil3.network.HttpException
import coil3.network.ktor3.KtorNetworkFetcherFactory
import coil3.request.CachePolicy
import coil3.request.ErrorResult
import coil3.request.ImageRequest
import coil3.request.ImageResult
import coil3.request.SuccessResult
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpStatusCode
import kotlin.io.encoding.Base64
import kotlin.random.Random
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.io.IOException
import okio.FileSystem

/** One red picture, 4 × 4. */
private val PICTURE = Base64.decode("R0lGODlhBAAEAJEAAP8AAAD/AAAA/////yH5BAQKAAAALAAAAAAEAAQAAAIKBAgQIECAAAECBQA7")

private const val URL = "https://media.test/posts/1/640.webp"

/** The app's own loader, over a server that answers as each test says and a disk that outlives the loader. */
class PictureLoaderTest {
    private val folder = FileSystem.SYSTEM_TEMPORARY_DIRECTORY / "pictures-${Random.nextLong()}"
    private var asks = 0

    @AfterTest
    fun clear() = FileSystem.SYSTEM.deleteRecursively(folder)

    private fun answers(vararg replies: MockRequestHandleScope.() -> HttpResponseData): () -> HttpClient = {
        HttpClient(MockEngine { replies[minOf(asks++, replies.lastIndex)]() })
    }

    private val picture: MockRequestHandleScope.() -> HttpResponseData = { respond(PICTURE) }
    private fun fails(status: HttpStatusCode): MockRequestHandleScope.() -> HttpResponseData = { respond("no", status) }
    private val drops: MockRequestHandleScope.() -> HttpResponseData = { throw IOException("The network connection was lost.") }

    /** What a phone that has just been opened shows: nothing in memory, [folder] on its disk. */
    private fun load(loader: ImageLoader): ImageResult = runBlocking {
        val cache = DiskCache.Builder().directory(folder).maxSizeBytes(1_000_000).build()
        val opened = loader.newBuilder().diskCache(cache).coroutineContext(Dispatchers.Default).build()
        try {
            opened.execute(ImageRequest.Builder(PlatformContext.INSTANCE).data(URL).memoryCachePolicy(CachePolicy.DISABLED).build())
        } finally {
            opened.shutdown()
            cache.shutdown()
        }
    }

    private fun ours(client: () -> HttpClient) = pictureLoader(PlatformContext.INSTANCE, waits = listOf(1.milliseconds, 1.milliseconds), httpClient = client)

    @Test
    fun aDroppedConnectionIsAskedAgain() {
        assertIs<SuccessResult>(load(ours(answers(drops, drops, picture))))
        assertEquals(3, asks)
    }

    @Test
    fun aServerBeingRestartedIsAskedAgain() {
        assertIs<SuccessResult>(load(ours(answers(fails(HttpStatusCode.BadGateway), picture))))
        assertEquals(2, asks)
    }

    @Test
    fun itStopsAskingInTheEnd() {
        assertIs<IOException>(assertIs<ErrorResult>(load(ours(answers(drops)))).throwable)
        assertEquals(3, asks)
    }

    @Test
    fun aPictureThatIsGoneIsNotAskedForAgainAtOnce() {
        assertEquals(404, assertIs<HttpException>(assertIs<ErrorResult>(load(ours(answers(fails(HttpStatusCode.NotFound))))).throwable).response.code)
        assertEquals(1, asks)
    }

    @Test
    fun aPictureMissingOnceShowsTheNextTime() {
        val loader = answers(fails(HttpStatusCode.NotFound), picture)
        assertIs<ErrorResult>(load(ours(loader)))
        assertIs<SuccessResult>(load(ours(loader)))
        assertEquals(2, asks)
    }

    @Test
    fun aMissingPictureKeptByAnEarlierVersionIsAskedForAfresh() {
        val server = answers(fails(HttpStatusCode.NotFound), picture)
        val earlier = { ImageLoader.Builder(PlatformContext.INSTANCE).components { add(KtorNetworkFetcherFactory(httpClient = server)) }.build() }
        assertIs<ErrorResult>(load(earlier()))
        // The fault: it is never asked for again.
        assertIs<ErrorResult>(load(earlier()))
        assertEquals(1, asks)
        assertIs<SuccessResult>(load(ours(server)))
        assertEquals(2, asks)
    }

    @Test
    fun aPictureIsKeptOnThePhone() {
        val server = answers(picture)
        assertIs<SuccessResult>(load(ours(server)))
        assertIs<SuccessResult>(load(ours(server)))
        assertEquals(1, asks)
    }
}
