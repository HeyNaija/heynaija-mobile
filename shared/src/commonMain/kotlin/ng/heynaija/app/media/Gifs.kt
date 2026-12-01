package ng.heynaija.app.media

import io.ktor.client.HttpClient
import io.ktor.client.HttpClientConfig
import io.ktor.client.call.body
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.http.encodeURLPathPart
import io.ktor.http.isSuccess
import io.ktor.http.parseUrl
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import ng.heynaija.app.platform.supportsAnimatedWebp

private const val GIPHY_BASE = "https://api.giphy.com/v1/gifs"
private const val KLIPY_BASE = "https://api.klipy.com/api/v1"
private const val CACHE_LIMIT = 500
private const val SEARCH_LIMIT = 24
private val VALID_GIPHY_ID = Regex("^[A-Za-z0-9]{1,32}$")
private val VALID_KLIPY_ID = Regex("^[A-Za-z0-9_-]{1,200}$")

/** Validates a GIF identifier before placing it into a URL path or query, matching the API's registry. */
fun isValidGifId(provider: String, id: String): Boolean = when (provider.lowercase()) {
    "giphy" -> VALID_GIPHY_ID.matches(id)
    "klipy" -> VALID_KLIPY_ID.matches(id)
    else -> false
}

/** KLIPY's `/gifs/items` answer drops the `--tag` suffix that ends a stored id. */
fun klipyBaseSlug(id: String): String = id.substringBeforeLast("--")

private fun safeHttpsUrl(url: String?): String? = url?.trim()?.takeIf { it.startsWith("https://") }

private fun safeKlipyUrl(url: String?): String? {
    val trimmed = url?.trim()?.takeIf { it.startsWith("https://") } ?: return null
    val host = parseUrl(trimmed)?.host?.lowercase() ?: return null
    return trimmed.takeIf { host == "klipy.com" || host.endsWith(".klipy.com") }
}

sealed interface GifResolution {
    data object Loading : GifResolution
    data class Ready(
        val animatedUrl: String,
        val stillUrl: String,
        val width: Int = 0,
        val height: Int = 0,
        val providerName: String,
    ) : GifResolution

    data object Failed : GifResolution
    data object Unavailable : GifResolution
}

data class GifSearchItem(
    val provider: String,
    val id: String,
    val title: String,
    val previewUrl: String,
    val stillUrl: String,
    val fullUrl: String,
    val width: Int,
    val height: Int,
    val canPost: Boolean = true,
)

data class GifSearchPage(
    val items: List<GifSearchItem>,
    val hasMore: Boolean,
)

/** What a KLIPY GIF shows, by what [GifClient.klipyCache] and [GifClient.keys] hold: a server with no KLIPY key cannot look it up. */
fun klipyResolution(id: String, cache: Map<String, GifResolution>, keys: Map<String, String>?): GifResolution = when {
    !isValidGifId("klipy", id) -> GifResolution.Unavailable
    else -> cache[id] ?: if (keys != null && "klipy" !in keys) GifResolution.Unavailable else GifResolution.Loading
}

/**
 * Resolves GIPHY and KLIPY GIFs and searches both providers.
 *
 * The providers' client keys come from the server ([askKeys]), so none is built into the
 * app and a server can change its own (docs/deployment/gifs.md in the web repository).
 *
 * KLIPY GIFs on a screen are fetched in a single batched `gifs/items?slugs=...`
 * request and cached in memory (bounded to [CACHE_LIMIT] entries) so scrolling
 * or revisiting posts does not repeat network calls.
 */
class GifClient(
    private val askKeys: suspend () -> Map<String, String>,
    engine: HttpClientEngine? = null,
    private val preferGif: Boolean = !supportsAnimatedWebp,
) {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val client = engine?.let { HttpClient(it) { setUp() } } ?: HttpClient { setUp() }

    private fun HttpClientConfig<*>.setUp() {
        install(ContentNegotiation) { json(json) }
        install(HttpTimeout) {
            connectTimeoutMillis = 10_000
            requestTimeoutMillis = 12_000
        }
    }

    private val keysLock = Mutex()
    private val _keys = MutableStateFlow<Map<String, String>?>(null)

    /** Each provider's key, by its name; null until the server has answered. A provider with no key here has no search. */
    val keys: StateFlow<Map<String, String>?> = _keys.asStateFlow()

    /** Asks the server for its keys again, as when the app is opened. When it cannot be reached, the last ones are kept. */
    suspend fun refreshKeys() {
        try {
            keysLock.withLock { askAndKeep() }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Asked again when the app is next opened, or a GIF needs one.
        }
    }

    /** [provider]'s key, asked for now if the server has not answered yet; null when it has none. Throws when it cannot be reached. */
    private suspend fun keyOf(provider: String): String? =
        (_keys.value ?: keysLock.withLock { _keys.value ?: askAndKeep() })[provider]

    private suspend fun askAndKeep(): Map<String, String> =
        askKeys().filterValues { it.isNotBlank() }.also { _keys.value = it }

    /** Drops what came from one server, for another (a debug build's setting). */
    fun forget() {
        _keys.value = null
        _klipyCache.value = emptyMap()
    }

    /**
     * Where KLIPY lookups run, so one is not cut off when its screen closes or its list
     * grows: the request has been counted by then, and its GIFs have not failed.
     */
    private val lookups = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val mutex = Mutex()
    private val inFlight = mutableSetOf<String>()
    private val _klipyCache = MutableStateFlow<Map<String, GifResolution>>(emptyMap())
    val klipyCache: StateFlow<Map<String, GifResolution>> = _klipyCache.asStateFlow()

    fun giphyResolution(id: String): GifResolution {
        if (!isValidGifId("giphy", id)) return GifResolution.Unavailable
        val ext = if (preferGif) "gif" else "webp"
        return GifResolution.Ready(
            animatedUrl = "https://media1.giphy.com/media/$id/giphy.$ext",
            stillUrl = "https://media1.giphy.com/media/$id/giphy_s.gif",
            providerName = "GIPHY",
        )
    }

    /**
     * Resolves all uncached KLIPY [ids] for a screen in one `gifs/items?slugs=...`
     * request. Invalid IDs are marked [GifResolution.Unavailable] immediately.
     */
    suspend fun resolveKlipyBatch(ids: Collection<String>, forceRetry: Boolean = false) {
        val unique = ids.distinct()
        if (unique.isEmpty()) return

        val toFetch = mutex.withLock {
            val cached = _klipyCache.value
            val invalid = unique.filter { !isValidGifId("klipy", it) && it !in cached }
            if (invalid.isNotEmpty()) {
                _klipyCache.update { map ->
                    trimCache(map + invalid.associateWith { GifResolution.Unavailable })
                }
            }
            unique.filter { id ->
                isValidGifId("klipy", id) &&
                    id !in inFlight &&
                    (id !in cached || (forceRetry && cached[id] is GifResolution.Failed))
            }.also {
                inFlight.addAll(it)
            }
        }

        if (toFetch.isEmpty()) return
        lookups.launch { lookUpKlipy(toFetch) }.join()
    }

    private suspend fun lookUpKlipy(toFetch: List<String>) {
        try {
            // Without a key nothing is kept: klipyResolution says so, and one set later is used.
            val key = keyOf("klipy") ?: return
            val response = client.get("$KLIPY_BASE/${key.encodeURLPathPart()}/gifs/items") {
                parameter("slugs", toFetch.joinToString(","))
            }
            if (!response.status.isSuccess()) {
                markKlipyFailed(toFetch)
                return
            }
            val root = response.body<JsonObject>()
            if (root["result"]?.jsonPrimitive?.booleanOrNull != true) {
                markKlipyFailed(toFetch)
                return
            }
            val items = extractKlipyArray(root) ?: run {
                markKlipyFailed(toFetch)
                return
            }
            val byExactSlug = mutableMapOf<String, JsonObject>()
            val byBaseSlug = mutableMapOf<String, JsonObject>()
            for (item in items) {
                val slug = item["slug"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: continue
                byExactSlug.getOrPut(slug) { item }
                byBaseSlug.getOrPut(klipyBaseSlug(slug)) { item }
            }

            val resolved = buildMap<String, GifResolution> {
                for (id in toFetch) {
                    val obj = byExactSlug[id] ?: byBaseSlug[klipyBaseSlug(id)]
                    put(id, obj?.let { parseKlipyResolution(it, preferGif) } ?: GifResolution.Unavailable)
                }
            }

            mutex.withLock {
                _klipyCache.update { map -> trimCache(map + resolved) }
            }
        } catch (_: Exception) {
            markKlipyFailed(toFetch)
        } finally {
            mutex.withLock { inFlight.removeAll(toFetch.toSet()) }
        }
    }

    private suspend fun markKlipyFailed(ids: List<String>) {
        mutex.withLock {
            _klipyCache.update { map ->
                trimCache(map + ids.associateWith { GifResolution.Failed })
            }
        }
    }

    suspend fun searchGiphy(query: String, offset: Int = 0): GifSearchPage {
        val key = keyOf("giphy") ?: error("This server has no GIPHY key.")
        val endpoint = if (query.isBlank()) "$GIPHY_BASE/trending" else "$GIPHY_BASE/search"
        val response = client.get(endpoint) {
            parameter("api_key", key)
            if (query.isNotBlank()) parameter("q", query.trim())
            parameter("limit", SEARCH_LIMIT)
            parameter("offset", offset.coerceAtLeast(0))
            parameter("rating", "pg")
        }
        if (!response.status.isSuccess()) error("Could not load GIPHY GIFs (${response.status.value}).")
        val root = response.body<JsonObject>()
        val data = (root["data"] as? JsonArray).orEmpty()
        val ext = if (preferGif) "gif" else "webp"
        val items = data.mapNotNull { el ->
            val obj = el as? JsonObject ?: return@mapNotNull null
            val id = obj["id"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val title = obj["title"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val images = obj["images"] as? JsonObject ?: return@mapNotNull null
            val fixed = images["fixed_width"] as? JsonObject
            val still = images["fixed_width_still"] as? JsonObject ?: images["480w_still"] as? JsonObject
            val previewRaw = if (preferGif) {
                fixed?.get("url")?.jsonPrimitive?.contentOrNull
            } else {
                fixed?.get("webp")?.jsonPrimitive?.contentOrNull
                    ?: fixed?.get("url")?.jsonPrimitive?.contentOrNull
            }
            val previewUrl = safeHttpsUrl(previewRaw) ?: "https://media1.giphy.com/media/$id/giphy.$ext"
            val stillUrl = safeHttpsUrl(still?.get("url")?.jsonPrimitive?.contentOrNull)
                ?: "https://media1.giphy.com/media/$id/giphy_s.gif"
            val w = fixed?.get("width")?.jsonPrimitive?.contentOrNull?.toIntOrNull()
                ?: fixed?.get("width")?.jsonPrimitive?.intOrNull ?: 200
            val h = fixed?.get("height")?.jsonPrimitive?.contentOrNull?.toIntOrNull()
                ?: fixed?.get("height")?.jsonPrimitive?.intOrNull ?: 200
            GifSearchItem(
                provider = "giphy",
                id = id,
                title = title,
                previewUrl = previewUrl,
                stillUrl = stillUrl,
                fullUrl = "https://media1.giphy.com/media/$id/giphy.$ext",
                width = w.coerceAtLeast(1),
                height = h.coerceAtLeast(1),
                canPost = isValidGifId("giphy", id),
            )
        }
        val pagination = root["pagination"] as? JsonObject
        val total = pagination?.get("total_count")?.jsonPrimitive?.intOrNull ?: 0
        val count = pagination?.get("count")?.jsonPrimitive?.intOrNull ?: items.size
        val hasMore = offset + count < total && items.isNotEmpty()
        return GifSearchPage(items = items, hasMore = hasMore)
    }

    suspend fun searchKlipy(query: String, page: Int = 1): GifSearchPage {
        val key = keyOf("klipy")?.encodeURLPathPart() ?: error("This server has no KLIPY key.")
        val endpoint = if (query.isBlank()) "$KLIPY_BASE/$key/gifs/trending" else "$KLIPY_BASE/$key/gifs/search"
        val response = client.get(endpoint) {
            if (query.isNotBlank()) parameter("q", query.trim())
            parameter("per_page", SEARCH_LIMIT)
            parameter("page", page.coerceAtLeast(1))
            parameter("content_filter", "high")
        }
        if (!response.status.isSuccess()) error("Could not load KLIPY GIFs (${response.status.value}).")
        val root = response.body<JsonObject>()
        val data = extractKlipyArray(root).orEmpty()
        // Preserve KLIPY's exact ordering.
        val items = data.mapNotNull { parseKlipySearchItem(it, preferGif) }
        val dataObj = root["data"] as? JsonObject
        val meta = root["meta"] as? JsonObject
        val hasNext = dataObj?.get("has_next")?.jsonPrimitive?.contentOrNull?.toBooleanStrictOrNull()
            ?: meta?.let {
                val cur = it["current_page"]?.jsonPrimitive?.intOrNull ?: page
                val per = it["per_page"]?.jsonPrimitive?.intOrNull ?: SEARCH_LIMIT
                val total = it["total"]?.jsonPrimitive?.intOrNull ?: 0
                cur * per < total
            }
            ?: (items.size >= SEARCH_LIMIT)
        return GifSearchPage(items = items, hasMore = hasNext)
    }

    private fun trimCache(map: Map<String, GifResolution>): Map<String, GifResolution> {
        if (map.size <= CACHE_LIMIT) return map
        val dropCount = map.size - CACHE_LIMIT
        val keysToKeep = map.keys.drop(dropCount).toSet()
        return map.filterKeys { it in keysToKeep }
    }
}

private fun extractKlipyArray(root: JsonObject): List<JsonObject>? {
    val dataEl: JsonElement = root["data"] ?: return null
    val array = when (dataEl) {
        is JsonArray -> dataEl
        is JsonObject -> (dataEl["data"] as? JsonArray) ?: (dataEl["items"] as? JsonArray) ?: return null
        else -> return null
    }
    return array.mapNotNull { it as? JsonObject }
}

private fun parseKlipyResolution(obj: JsonObject, preferGif: Boolean): GifResolution? {
    val files = (obj["file"] as? JsonObject) ?: (obj["files"] as? JsonObject) ?: return null
    val animFormats = if (preferGif) listOf("gif", "webp") else listOf("webp", "gif")
    val animated = pickMediaVariant(
        files,
        tiers = listOf("md", "hd", "sd", "sm", "xs"),
        formats = animFormats,
    ) ?: return null
    val still = pickMediaVariant(
        files,
        tiers = listOf("md", "sm", "hd", "sd", "xs"),
        formats = listOf("jpg", "jpeg", "png", "webp", "gif"),
    )
    return GifResolution.Ready(
        animatedUrl = animated.url,
        stillUrl = still?.url ?: animated.url,
        width = animated.width,
        height = animated.height,
        providerName = "KLIPY",
    )
}

private fun parseKlipySearchItem(obj: JsonObject, preferGif: Boolean): GifSearchItem? {
    val id = (obj["slug"]?.jsonPrimitive?.contentOrNull ?: obj["id"]?.jsonPrimitive?.contentOrNull)
        ?.takeIf { it.isNotBlank() } ?: return null
    val title = obj["title"]?.jsonPrimitive?.contentOrNull.orEmpty()
    val files = (obj["file"] as? JsonObject) ?: (obj["files"] as? JsonObject) ?: return null
    val animFormats = if (preferGif) listOf("gif", "webp") else listOf("webp", "gif")
    val preview = pickMediaVariant(
        files,
        tiers = listOf("sm", "sd", "md", "xs", "hd"),
        formats = animFormats,
    ) ?: return null
    val full = pickMediaVariant(
        files,
        tiers = listOf("md", "hd", "sd", "sm"),
        formats = animFormats,
    ) ?: preview
    val still = pickMediaVariant(
        files,
        tiers = listOf("sm", "md", "sd", "xs", "hd"),
        formats = listOf("jpg", "jpeg", "png", "webp", "gif"),
    ) ?: preview
    return GifSearchItem(
        provider = "klipy",
        id = id,
        title = title,
        previewUrl = preview.url,
        stillUrl = still.url,
        fullUrl = full.url,
        width = preview.width.coerceAtLeast(1),
        height = preview.height.coerceAtLeast(1),
        canPost = isValidGifId("klipy", id),
    )
}

private data class MediaVariant(val url: String, val width: Int, val height: Int)

private fun pickMediaVariant(files: JsonObject, tiers: List<String>, formats: List<String>): MediaVariant? {
    for (tier in tiers) {
        val tierObj = files[tier] as? JsonObject ?: continue
        for (format in formats) {
            val fmtObj = tierObj[format] as? JsonObject ?: continue
            val url = safeKlipyUrl(fmtObj["url"]?.jsonPrimitive?.contentOrNull) ?: continue
            val w = fmtObj["width"]?.jsonPrimitive?.intOrNull ?: 0
            val h = fmtObj["height"]?.jsonPrimitive?.intOrNull ?: 0
            return MediaVariant(url = url, width = w, height = h)
        }
    }
    return null
}
