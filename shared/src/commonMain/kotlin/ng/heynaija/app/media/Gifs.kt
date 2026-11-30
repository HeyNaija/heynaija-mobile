package ng.heynaija.app.media

import io.ktor.client.HttpClient
import io.ktor.client.HttpClientConfig
import io.ktor.client.call.body
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.http.isSuccess
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

private const val GIPHY_BASE = "https://api.giphy.com/v1/gifs"
private const val KLIPY_BASE = "https://api.klipy.com/api/v1"
private const val CACHE_LIMIT = 500
private const val SEARCH_LIMIT = 24
private val VALID_GIF_ID = Regex("^[A-Za-z0-9_-]{1,128}$")

/** Validates a GIF identifier before placing it into a URL path or query. */
fun isValidGifId(id: String): Boolean = VALID_GIF_ID.matches(id)

/** KLIPY's `/gifs/items` answer drops the `--tag` suffix that ends a stored id. */
fun klipyBaseSlug(id: String): String = id.substringBefore("--")

private fun safeHttpsUrl(url: String?): String? = url?.trim()?.takeIf { it.startsWith("https://") }

sealed interface GifResolution {
    data object Loading : GifResolution
    data class Ready(
        val animatedUrl: String,
        val stillUrl: String,
        val width: Int = 0,
        val height: Int = 0,
        val providerName: String,
    ) : GifResolution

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
)

data class GifSearchPage(
    val items: List<GifSearchItem>,
    val hasMore: Boolean,
)

/**
 * Resolves GIPHY and KLIPY GIFs and searches both providers.
 *
 * KLIPY GIFs on a screen are fetched in a single batched `gifs/items?slugs=...`
 * request and cached in memory (bounded to [CACHE_LIMIT] entries) so scrolling
 * or revisiting posts does not repeat network calls.
 */
class GifClient(
    private val giphyKey: String,
    private val klipyKey: String,
    engine: HttpClientEngine? = null,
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

    val hasGiphyKey: Boolean get() = giphyKey.isNotBlank()
    val hasKlipyKey: Boolean get() = klipyKey.isNotBlank()

    private val mutex = Mutex()
    private val inFlight = mutableSetOf<String>()
    private val _klipyCache = MutableStateFlow<Map<String, GifResolution>>(emptyMap())
    val klipyCache: StateFlow<Map<String, GifResolution>> = _klipyCache.asStateFlow()

    fun giphyResolution(id: String): GifResolution {
        if (!isValidGifId(id)) return GifResolution.Unavailable
        return GifResolution.Ready(
            animatedUrl = "https://media1.giphy.com/media/$id/giphy.webp",
            stillUrl = "https://media1.giphy.com/media/$id/giphy_s.gif",
            providerName = "GIPHY",
        )
    }

    /**
     * Resolves all uncached KLIPY [ids] for a screen in one `gifs/items?slugs=...`
     * request. Invalid IDs are marked [GifResolution.Unavailable] immediately.
     */
    suspend fun resolveKlipyBatch(ids: Collection<String>) {
        val unique = ids.distinct()
        if (unique.isEmpty()) return

        val toFetch = mutex.withLock {
            val cached = _klipyCache.value
            val invalid = unique.filter { !isValidGifId(it) && it !in cached }
            if (invalid.isNotEmpty()) {
                _klipyCache.update { map ->
                    trimCache(map + invalid.associateWith { GifResolution.Unavailable })
                }
            }
            if (!hasKlipyKey) {
                val missing = unique.filter { isValidGifId(it) && it !in cached }
                if (missing.isNotEmpty()) {
                    _klipyCache.update { map ->
                        trimCache(map + missing.associateWith { GifResolution.Unavailable })
                    }
                }
                return
            }
            unique.filter { isValidGifId(it) && it !in cached && it !in inFlight }.also {
                inFlight.addAll(it)
            }
        }

        if (toFetch.isEmpty()) return

        try {
            val response = client.get("$KLIPY_BASE/$klipyKey/gifs/items") {
                parameter("slugs", toFetch.joinToString(","))
            }
            if (!response.status.isSuccess()) return
            val root = response.body<JsonObject>()
            val items = extractKlipyArray(root)
            val byBaseSlug = mutableMapOf<String, JsonObject>()
            for (item in items) {
                val slug = item["slug"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: continue
                byBaseSlug[klipyBaseSlug(slug)] = item
            }

            val resolved = buildMap<String, GifResolution> {
                for (id in toFetch) {
                    val obj = byBaseSlug[klipyBaseSlug(id)]
                    put(id, obj?.let(::parseKlipyResolution) ?: GifResolution.Unavailable)
                }
            }

            mutex.withLock {
                _klipyCache.update { map -> trimCache(map + resolved) }
            }
        } catch (_: Exception) {
            // Leave uncached on transient network failure so a screen retry can resolve them.
        } finally {
            mutex.withLock { inFlight.removeAll(toFetch.toSet()) }
        }
    }

    suspend fun searchGiphy(query: String, offset: Int = 0): GifSearchPage {
        if (!hasGiphyKey) error("GIPHY key is not configured.")
        val endpoint = if (query.isBlank()) "$GIPHY_BASE/trending" else "$GIPHY_BASE/search"
        val response = client.get(endpoint) {
            parameter("api_key", giphyKey)
            if (query.isNotBlank()) parameter("q", query.trim())
            parameter("limit", SEARCH_LIMIT)
            parameter("offset", offset.coerceAtLeast(0))
            parameter("rating", "pg-13")
        }
        if (!response.status.isSuccess()) error("Could not load GIPHY GIFs (${response.status.value}).")
        val root = response.body<JsonObject>()
        val data = (root["data"] as? JsonArray).orEmpty()
        val items = data.mapNotNull { el ->
            val obj = el as? JsonObject ?: return@mapNotNull null
            val id = obj["id"]?.jsonPrimitive?.contentOrNull?.takeIf(::isValidGifId) ?: return@mapNotNull null
            val title = obj["title"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val images = obj["images"] as? JsonObject ?: return@mapNotNull null
            val fixed = images["fixed_width"] as? JsonObject
            val still = images["fixed_width_still"] as? JsonObject ?: images["480w_still"] as? JsonObject
            val previewUrl = safeHttpsUrl(
                fixed?.get("webp")?.jsonPrimitive?.contentOrNull
                    ?: fixed?.get("url")?.jsonPrimitive?.contentOrNull,
            ) ?: "https://media1.giphy.com/media/$id/giphy.webp"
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
                fullUrl = "https://media1.giphy.com/media/$id/giphy.webp",
                width = w.coerceAtLeast(1),
                height = h.coerceAtLeast(1),
            )
        }
        val pagination = root["pagination"] as? JsonObject
        val total = pagination?.get("total_count")?.jsonPrimitive?.intOrNull ?: 0
        val count = pagination?.get("count")?.jsonPrimitive?.intOrNull ?: items.size
        val hasMore = offset + count < total && items.isNotEmpty()
        return GifSearchPage(items = items, hasMore = hasMore)
    }

    suspend fun searchKlipy(query: String, page: Int = 1): GifSearchPage {
        if (!hasKlipyKey) error("KLIPY key is not configured.")
        val endpoint = if (query.isBlank()) "$KLIPY_BASE/$klipyKey/gifs/trending" else "$KLIPY_BASE/$klipyKey/gifs/search"
        val response = client.get(endpoint) {
            if (query.isNotBlank()) parameter("q", query.trim())
            parameter("per_page", SEARCH_LIMIT)
            parameter("page", page.coerceAtLeast(1))
            parameter("content_filter", "high")
        }
        if (!response.status.isSuccess()) error("Could not load KLIPY GIFs (${response.status.value}).")
        val root = response.body<JsonObject>()
        val data = extractKlipyArray(root)
        // Preserve KLIPY's exact ordering.
        val items = data.mapNotNull(::parseKlipySearchItem)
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

private fun extractKlipyArray(root: JsonObject): List<JsonObject> {
    val dataEl: JsonElement = root["data"] ?: return emptyList()
    val array = when (dataEl) {
        is JsonArray -> dataEl
        is JsonObject -> (dataEl["data"] as? JsonArray) ?: (dataEl["items"] as? JsonArray) ?: JsonArray(emptyList())
        else -> JsonArray(emptyList())
    }
    return array.mapNotNull { it as? JsonObject }
}

private fun parseKlipyResolution(obj: JsonObject): GifResolution? {
    val files = (obj["file"] as? JsonObject) ?: (obj["files"] as? JsonObject) ?: return null
    val animated = pickMediaVariant(
        files,
        tiers = listOf("md", "hd", "sd", "sm", "xs"),
        formats = listOf("webp", "gif"),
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

private fun parseKlipySearchItem(obj: JsonObject): GifSearchItem? {
    val id = (obj["slug"]?.jsonPrimitive?.contentOrNull ?: obj["id"]?.jsonPrimitive?.contentOrNull)
        ?.takeIf(::isValidGifId) ?: return null
    val title = obj["title"]?.jsonPrimitive?.contentOrNull.orEmpty()
    val files = (obj["file"] as? JsonObject) ?: (obj["files"] as? JsonObject) ?: return null
    val preview = pickMediaVariant(
        files,
        tiers = listOf("sm", "sd", "md", "xs", "hd"),
        formats = listOf("webp", "gif"),
    ) ?: return null
    val full = pickMediaVariant(
        files,
        tiers = listOf("md", "hd", "sd", "sm"),
        formats = listOf("webp", "gif"),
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
    )
}

private data class MediaVariant(val url: String, val width: Int, val height: Int)

private fun pickMediaVariant(files: JsonObject, tiers: List<String>, formats: List<String>): MediaVariant? {
    for (tier in tiers) {
        val tierObj = files[tier] as? JsonObject ?: continue
        for (format in formats) {
            val fmtObj = tierObj[format] as? JsonObject ?: continue
            val url = safeHttpsUrl(fmtObj["url"]?.jsonPrimitive?.contentOrNull) ?: continue
            val w = fmtObj["width"]?.jsonPrimitive?.intOrNull ?: 0
            val h = fmtObj["height"]?.jsonPrimitive?.intOrNull ?: 0
            return MediaVariant(url = url, width = w, height = h)
        }
    }
    return null
}
