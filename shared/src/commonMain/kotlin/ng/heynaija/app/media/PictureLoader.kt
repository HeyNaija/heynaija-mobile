package ng.heynaija.app.media

import coil3.ImageLoader
import coil3.PlatformContext
import coil3.annotation.ExperimentalCoilApi
import coil3.intercept.Interceptor
import coil3.network.CacheStrategy
import coil3.network.HttpException
import coil3.network.NetworkRequest
import coil3.network.NetworkResponse
import coil3.network.ktor3.KtorNetworkFetcherFactory
import coil3.request.ErrorResult
import coil3.request.ImageResult
import coil3.request.Options
import coil3.request.crossfade
import io.ktor.client.HttpClient
import io.ktor.client.HttpClientConfig
import io.ktor.client.plugins.HttpTimeout
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.delay
import kotlinx.io.IOException
import ng.heynaija.app.platform.configurePlatformDecoders

/** How long a picture's connection may be silent before it is given up. */
private const val SILENT_MS = 10_000L

/** The waits before a picture is asked for a second and a third time. */
private val WAITS = listOf(1.seconds, 3.seconds)

/**
 * Loads every picture in the app. A phone's connection drops and goes quiet, so a
 * picture that stops arriving is given up after [SILENT_MS] and asked for again
 * ([AsksAgain]). Left alone, iOS waits a minute for it and never asks again.
 */
@OptIn(ExperimentalCoilApi::class)
fun pictureLoader(
    context: PlatformContext,
    waits: List<Duration> = WAITS,
    httpClient: () -> HttpClient = { HttpClient { givesUpWhenSilent() } },
): ImageLoader =
    ImageLoader.Builder(context)
        .components {
            add(AsksAgain(waits))
            add(KtorNetworkFetcherFactory(httpClient = httpClient, cacheStrategy = { KeepsOnlyPictures }))
            configurePlatformDecoders()
        }
        .crossfade(true)
        .build()

/** No limit on the whole request: a slow picture that is still arriving is left to arrive. */
private fun HttpClientConfig<*>.givesUpWhenSilent() {
    install(HttpTimeout) {
        connectTimeoutMillis = SILENT_MS
        socketTimeoutMillis = SILENT_MS
    }
}

/** Asks for a picture again, after each of [waits], when what stopped it may have passed. */
internal class AsksAgain(private val waits: List<Duration>) : Interceptor {
    override suspend fun intercept(chain: Interceptor.Chain): ImageResult {
        var result = chain.proceed()
        for (wait in waits) {
            if (result !is ErrorResult || !mayPass(result.throwable)) return result
            delay(wait)
            result = chain.proceed()
        }
        return result
    }
}

/** A dropped or silent connection, a busy server or one being restarted: not a picture that is gone. */
internal fun mayPass(error: Throwable): Boolean = when (error) {
    is HttpException -> error.response.code.let { it == 408 || it == 429 || it >= 500 }
    is IOException -> true
    else -> false
}

/**
 * Keeps pictures on the phone, and nothing else. Coil's own also keeps a 404 and gives
 * it back each time without asking, so a picture missing for a moment never showed on
 * that phone again. One kept by an earlier version of the app is asked for afresh.
 */
@OptIn(ExperimentalCoilApi::class)
internal object KeepsOnlyPictures : CacheStrategy {
    override suspend fun read(cacheResponse: NetworkResponse, networkRequest: NetworkRequest, options: Options): CacheStrategy.ReadResult =
        if (cacheResponse.isPicture) CacheStrategy.DEFAULT.read(cacheResponse, networkRequest, options) else CacheStrategy.ReadResult(networkRequest)

    override suspend fun write(cacheResponse: NetworkResponse?, networkRequest: NetworkRequest, networkResponse: NetworkResponse, options: Options): CacheStrategy.WriteResult =
        if (networkResponse.isPicture) CacheStrategy.DEFAULT.write(cacheResponse, networkRequest, networkResponse, options) else CacheStrategy.WriteResult.DISABLED

    private val NetworkResponse.isPicture get() = code in 200..299
}
