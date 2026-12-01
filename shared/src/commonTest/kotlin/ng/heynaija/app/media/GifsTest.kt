package ng.heynaija.app.media

import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent
import io.ktor.http.headersOf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import ng.heynaija.app.api.ApiException
import ng.heynaija.app.api.FakeServer
import ng.heynaija.app.api.HeyNaijaApi
import ng.heynaija.app.api.NewGif
import ng.heynaija.app.api.NewPost
import ng.heynaija.app.api.Post

class GifsTest {
    @Test
    fun giphyBuildsExpectedWebpAndStillUrlsAndRejectsInvalidIds() {
        val webpClient = GifClient(askKeys = { mapOf("giphy" to "gkey") }, preferGif = false)
        val ready = assertIs<GifResolution.Ready>(webpClient.giphyResolution("abc123XYZ"))
        assertEquals("https://media1.giphy.com/media/abc123XYZ/giphy.webp", ready.animatedUrl)
        assertEquals("https://media1.giphy.com/media/abc123XYZ/giphy_s.gif", ready.stillUrl)
        assertEquals("GIPHY", ready.providerName)

        val gifClient = GifClient(askKeys = { mapOf("giphy" to "gkey") }, preferGif = true)
        val gifReady = assertIs<GifResolution.Ready>(gifClient.giphyResolution("abc123XYZ"))
        assertEquals("https://media1.giphy.com/media/abc123XYZ/giphy.gif", gifReady.animatedUrl)

        assertIs<GifResolution.Unavailable>(webpClient.giphyResolution("../bad"))
        assertIs<GifResolution.Unavailable>(webpClient.giphyResolution("bad/id"))
        assertIs<GifResolution.Unavailable>(webpClient.giphyResolution("bad_id"))
        assertIs<GifResolution.Unavailable>(webpClient.giphyResolution("a".repeat(33)))
    }

    @Test
    fun klipyBatchesOneRequestPerScreenAndMatchesStrippedTagSlugs() = runTest {
        var calls = 0
        var requestedSlugs: String? = null
        val engine = MockEngine { req ->
            calls++
            requestedSlugs = req.url.parameters["slugs"]
            respond(
                content = """
                    {
                      "result": true,
                      "data": {
                        "data": [
                          {
                            "slug": "happy-dance-12",
                            "title": "Happy dance",
                            "file": {
                              "md": {
                                "webp": { "url": "https://static.klipy.com/ii/dance.webp", "width": 320, "height": 240 },
                                "jpg": { "url": "https://static.klipy.com/ii/dance.jpg", "width": 320, "height": 240 }
                              }
                            }
                          }
                        ]
                      }
                    }
                """.trimIndent(),
                status = HttpStatusCode.OK,
                headers = headersOf(HttpHeaders.ContentType, "application/json"),
            )
        }
        val client = GifClient(askKeys = { mapOf("klipy" to "kkey") }, engine = engine, preferGif = false)

        client.resolveKlipyBatch(listOf("happy-dance-12--funny", "removed-gif--tag", "happy-dance-12--funny"))
        assertEquals(1, calls)
        assertEquals("happy-dance-12--funny,removed-gif--tag", requestedSlugs)

        val resolved = assertIs<GifResolution.Ready>(client.klipyCache.value["happy-dance-12--funny"])
        assertEquals("https://static.klipy.com/ii/dance.webp", resolved.animatedUrl)
        assertEquals("https://static.klipy.com/ii/dance.jpg", resolved.stillUrl)
        assertEquals(320, resolved.width)
        assertEquals(240, resolved.height)
        assertEquals("KLIPY", resolved.providerName)

        assertIs<GifResolution.Unavailable>(client.klipyCache.value["removed-gif--tag"])

        // Subsequent resolution for cached IDs makes zero network calls.
        client.resolveKlipyBatch(listOf("happy-dance-12--funny", "removed-gif--tag"))
        assertEquals(1, calls)
    }

    @Test
    fun klipySearchUsesHighContentFilterAndPreservesOrder() = runTest {
        var filter: String? = null
        val engine = MockEngine { req ->
            filter = req.url.parameters["content_filter"]
            respond(
                content = """
                    {
                      "result": true,
                      "data": {
                        "data": [
                          {
                            "slug": "second-slug--tag",
                            "title": "Second",
                            "file": { "sm": { "webp": { "url": "https://static.klipy.com/2.webp", "width": 200, "height": 200 }, "jpg": { "url": "https://static.klipy.com/2.jpg", "width": 200, "height": 200 } } }
                          },
                          {
                            "slug": "first-slug",
                            "title": "First",
                            "file": { "sm": { "webp": { "url": "https://static.klipy.com/1.webp", "width": 200, "height": 150 }, "jpg": { "url": "https://static.klipy.com/1.jpg", "width": 200, "height": 150 } } }
                          }
                        ],
                        "has_next": false
                      }
                    }
                """.trimIndent(),
                status = HttpStatusCode.OK,
                headers = headersOf(HttpHeaders.ContentType, "application/json"),
            )
        }
        val client = GifClient(askKeys = { mapOf("klipy" to "kkey") }, engine = engine, preferGif = false)
        val page = client.searchKlipy("party", page = 1)
        assertEquals("high", filter)
        assertEquals(listOf("second-slug--tag", "first-slug"), page.items.map { it.id })
        assertFalse(page.hasMore)
    }

    @Test
    fun giphySearchUsesPgRating() = runTest {
        var rating: String? = null
        val engine = MockEngine { req ->
            rating = req.url.parameters["rating"]
            respond(
                content = """{"data":[],"pagination":{"total_count":0,"count":0}}""",
                status = HttpStatusCode.OK,
                headers = headersOf(HttpHeaders.ContentType, "application/json"),
            )
        }
        val client = GifClient(askKeys = { mapOf("giphy" to "gkey") }, engine = engine, preferGif = false)
        client.searchGiphy("dance", offset = 0)
        assertEquals("pg", rating)
    }

    @Test
    fun klipyMatchesExactSlugFirstAndCutsAtLastDoubleDash() = runTest {
        val longSlug = "a".repeat(150)
        val engine = MockEngine {
            respond(
                content = """
                    {
                      "result": true,
                      "data": {
                        "data": [
                          {
                            "slug": "cat--happy--1",
                            "file": { "md": { "webp": { "url": "https://static.klipy.com/one.webp", "width": 100, "height": 100 } } }
                          },
                          {
                            "slug": "cat--sad--2",
                            "file": { "md": { "webp": { "url": "https://static.klipy.com/two.webp", "width": 100, "height": 100 } } }
                          },
                          {
                            "slug": "$longSlug",
                            "file": { "md": { "webp": { "url": "https://static.klipy.com/long.webp", "width": 100, "height": 100 } } }
                          }
                        ]
                      }
                    }
                """.trimIndent(),
                status = HttpStatusCode.OK,
                headers = headersOf(HttpHeaders.ContentType, "application/json"),
            )
        }
        val client = GifClient(askKeys = { mapOf("klipy" to "kkey") }, engine = engine, preferGif = false)
        client.resolveKlipyBatch(listOf("cat--happy--1", "cat--sad--2", longSlug))

        val one = assertIs<GifResolution.Ready>(client.klipyCache.value["cat--happy--1"])
        val two = assertIs<GifResolution.Ready>(client.klipyCache.value["cat--sad--2"])
        val longRes = assertIs<GifResolution.Ready>(client.klipyCache.value[longSlug])
        assertEquals("https://static.klipy.com/one.webp", one.animatedUrl)
        assertEquals("https://static.klipy.com/two.webp", two.animatedUrl)
        assertEquals("https://static.klipy.com/long.webp", longRes.animatedUrl)
    }

    @Test
    fun klipyMarksFailedOnErrorOrFalseResultAndRetriesWhenForced() = runTest {
        var attempt = 0
        val engine = MockEngine {
            attempt++
            when (attempt) {
                1 -> respond(
                    content = """{"result":false,"data":[]}""",
                    status = HttpStatusCode.OK,
                    headers = headersOf(HttpHeaders.ContentType, "application/json"),
                )
                else -> respond(
                    content = """
                        {
                          "result": true,
                          "data": {
                            "data": [
                              {
                                "slug": "dance-1",
                                "file": { "md": { "webp": { "url": "https://static.klipy.com/dance.webp", "width": 100, "height": 100 } } }
                              }
                            ]
                          }
                        }
                    """.trimIndent(),
                    status = HttpStatusCode.OK,
                    headers = headersOf(HttpHeaders.ContentType, "application/json"),
                )
            }
        }
        val client = GifClient(askKeys = { mapOf("klipy" to "kkey") }, engine = engine, preferGif = false)
        client.resolveKlipyBatch(listOf("dance-1"))
        assertIs<GifResolution.Failed>(client.klipyCache.value["dance-1"])

        // Without forceRetry, Failed stays cached.
        client.resolveKlipyBatch(listOf("dance-1"))
        assertEquals(1, attempt)

        // With forceRetry, it retries and resolves.
        client.resolveKlipyBatch(listOf("dance-1"), forceRetry = true)
        assertEquals(2, attempt)
        assertIs<GifResolution.Ready>(client.klipyCache.value["dance-1"])
    }

    @Test
    fun klipyLookupGoesOnWhenItsScreenClosesOrItsListGrows() = runTest {
        val asked = mutableListOf<String>()
        val arrived = CompletableDeferred<Unit>()
        val answer = CompletableDeferred<Unit>()
        val engine = MockEngine { req ->
            val slugs = req.url.parameters["slugs"].orEmpty()
            asked += slugs
            if (slugs == "dance-1") {
                arrived.complete(Unit)
                answer.await()
            }
            val items = slugs.split(",").joinToString(",") {
                """{"slug":"$it","file":{"md":{"webp":{"url":"https://static.klipy.com/$it.webp","width":100,"height":100}}}}"""
            }
            respond(
                content = """{"result":true,"data":{"data":[$items]}}""",
                status = HttpStatusCode.OK,
                headers = headersOf(HttpHeaders.ContentType, "application/json"),
            )
        }
        val client = GifClient(askKeys = { mapOf("klipy" to "kkey") }, engine = engine, preferGif = false)

        // A list's effect is cancelled when its screen closes or the next page arrives.
        val screen = launch { client.resolveKlipyBatch(listOf("dance-1"), forceRetry = true) }
        arrived.await()
        screen.cancelAndJoin()
        assertNull(client.klipyCache.value["dance-1"], "not failed: the lookup is still running")

        // The longer list asks only for its new GIF.
        client.resolveKlipyBatch(listOf("dance-1", "wave-2"), forceRetry = true)
        assertIs<GifResolution.Ready>(client.klipyCache.value["wave-2"])
        assertEquals(listOf("dance-1", "wave-2"), asked)

        answer.complete(Unit)
        val cache = client.klipyCache.first { "dance-1" in it }
        assertIs<GifResolution.Ready>(cache["dance-1"])
        assertEquals(2, asked.size)
    }

    /** KLIPY answering every slug it is asked for, keeping each request's path in [asked]. */
    private fun klipyServer(asked: MutableList<String>) = MockEngine { req ->
        asked += req.url.encodedPath
        val items = req.url.parameters["slugs"].orEmpty().split(",").joinToString(",") {
            """{"slug":"$it","file":{"md":{"webp":{"url":"https://static.klipy.com/$it.webp","width":100,"height":100}}}}"""
        }
        respond(
            content = """{"result":true,"data":{"data":[$items]}}""",
            status = HttpStatusCode.OK,
            headers = headersOf(HttpHeaders.ContentType, "application/json"),
        )
    }

    @Test
    fun keysComeFromTheServerAndAnOlderServerHasNone() = runTest {
        var answer = HttpStatusCode.OK to """{"keys":{"giphy":"g1","klipy":"k1"}}"""
        val server = FakeServer { answer }
        assertEquals(mapOf("giphy" to "g1", "klipy" to "k1"), server.api.gifSettings().keys)
        assertEquals("/api/v1/gifs/settings", server.requests.single().url.encodedPath)

        answer = HttpStatusCode.OK to """{"keys":{}}"""
        assertEquals(emptyMap(), server.api.gifSettings().keys)
        answer = HttpStatusCode.NotFound to """{"message":"Cannot GET /v1/gifs/settings","statusCode":404}"""
        assertEquals(emptyMap(), server.api.gifSettings().keys)
        answer = HttpStatusCode.InternalServerError to "{}"
        assertFailsWith<ApiException> { server.api.gifSettings() }
    }

    @Test
    fun keysAreAskedForOnceAndTheLastOnesAreKeptWhileTheServerCannotBeReached() = runTest {
        var times = 0
        var answer: () -> Map<String, String> = { mapOf("klipy" to "a key/1", "giphy" to " ") }
        val asked = mutableListOf<String>()
        val client = GifClient(askKeys = { times++; answer() }, engine = klipyServer(asked), preferGif = false)
        assertNull(client.keys.value)

        client.resolveKlipyBatch(listOf("one"))
        client.resolveKlipyBatch(listOf("two"))
        assertEquals(1, times)
        assertEquals(mapOf("klipy" to "a key/1"), client.keys.value, "a blank key is no key")
        assertEquals("/api/v1/a%20key%2F1/gifs/items", asked.first())

        answer = { throw IllegalStateException("no connection") }
        client.refreshKeys()
        assertEquals(mapOf("klipy" to "a key/1"), client.keys.value)

        answer = { mapOf("klipy" to "k2") }
        client.refreshKeys()
        client.resolveKlipyBatch(listOf("three"))
        assertEquals("/api/v1/k2/gifs/items", asked.last())

        client.forget()
        assertNull(client.keys.value)
        assertTrue(client.klipyCache.value.isEmpty())
    }

    @Test
    fun klipyGifWaitsForTheKeysAndCanBeTriedAgainWhenTheyCannotBeAskedFor() = runTest {
        var reachable = false
        val asked = mutableListOf<String>()
        val client = GifClient(
            askKeys = { if (reachable) mapOf("klipy" to "k1") else throw IllegalStateException("no connection") },
            engine = klipyServer(asked),
            preferGif = false,
        )
        fun shown() = klipyResolution("dance-1", client.klipyCache.value, client.keys.value)
        assertIs<GifResolution.Loading>(shown())

        client.resolveKlipyBatch(listOf("dance-1"))
        assertIs<GifResolution.Failed>(shown())
        assertEquals(emptyList(), asked)

        reachable = true
        client.resolveKlipyBatch(listOf("dance-1"), forceRetry = true)
        assertIs<GifResolution.Ready>(shown())
    }

    @Test
    fun serverWithNoKlipyKeyAsksNoOneUntilItHasOne() = runTest {
        var keys = mapOf("giphy" to "g1")
        val asked = mutableListOf<String>()
        val client = GifClient(askKeys = { keys }, engine = klipyServer(asked), preferGif = false)
        fun shown() = klipyResolution("dance-1", client.klipyCache.value, client.keys.value)

        client.resolveKlipyBatch(listOf("dance-1"))
        assertIs<GifResolution.Unavailable>(shown())
        assertFailsWith<IllegalStateException> { client.searchKlipy("dance") }
        assertEquals(emptyList(), asked)

        keys = mapOf("klipy" to "k1")
        client.refreshKeys()
        assertIs<GifResolution.Loading>(shown())
        client.resolveKlipyBatch(listOf("dance-1"))
        assertIs<GifResolution.Ready>(shown())
        assertIs<GifResolution.Unavailable>(klipyResolution("../bad", client.klipyCache.value, client.keys.value))
    }

    @Test
    fun klipyRejectsNonKlipyMediaHostsAndMarksLongSearchIdsUnpostable() = runTest {
        val tooLong = "x".repeat(201)
        val engine = MockEngine {
            respond(
                content = """
                    {
                      "result": true,
                      "data": {
                        "data": [
                          {
                            "slug": "evil-host",
                            "file": { "sm": { "webp": { "url": "https://evil.example.com/1.webp", "width": 100, "height": 100 } } }
                          },
                          {
                            "slug": "$tooLong",
                            "file": { "sm": { "webp": { "url": "https://media.klipy.com/2.webp", "width": 100, "height": 100 } } }
                          }
                        ],
                        "has_next": false
                      }
                    }
                """.trimIndent(),
                status = HttpStatusCode.OK,
                headers = headersOf(HttpHeaders.ContentType, "application/json"),
            )
        }
        val client = GifClient(askKeys = { mapOf("klipy" to "kkey") }, engine = engine, preferGif = false)
        val page = client.searchKlipy("test", page = 1)
        assertEquals(1, page.items.size)
        assertEquals(tooLong, page.items.single().id)
        assertFalse(page.items.single().canPost)
    }

    @Test
    fun postDecodesGifAndCreatePostSendsGifPayload() = runTest {
        val withGif = """
            {
              "id": "p1",
              "authorHandle": "ada",
              "text": "",
              "createdAt": "2026-11-30T10:00:00Z",
              "gif": { "provider": "klipy", "id": "dance--tag", "alt": "Dancing cat" }
            }
        """.trimIndent()
        val decoded = HeyNaijaApi.json.decodeFromString<Post>(withGif)
        assertEquals("klipy", decoded.gif?.provider)
        assertEquals("dance--tag", decoded.gif?.id)
        assertEquals("Dancing cat", decoded.gif?.alt)

        val older = """{"id":"p2","authorHandle":"ada","text":"hi","createdAt":"2026-11-30T10:00:00Z"}"""
        assertNull(HeyNaijaApi.json.decodeFromString<Post>(older).gif)

        val server = FakeServer(token = "t") { HttpStatusCode.Created to """{"id":"p9"}""" }
        server.api.createPost(NewPost("", gif = NewGif(provider = "giphy", id = "xyz", description = "Celebrate")))
        val body = (server.requests.single().body as TextContent).text
        val json = HeyNaijaApi.json.parseToJsonElement(body).toString()
        assertTrue("\"provider\":\"giphy\"" in json, json)
        assertTrue("\"id\":\"xyz\"" in json, json)
        assertTrue("\"description\":\"Celebrate\"" in json, json)
    }
}
