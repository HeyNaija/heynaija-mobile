package ng.heynaija.app.media

import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent
import io.ktor.http.headersOf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import ng.heynaija.app.api.FakeServer
import ng.heynaija.app.api.HeyNaijaApi
import ng.heynaija.app.api.NewGif
import ng.heynaija.app.api.NewPost
import ng.heynaija.app.api.Post

class GifsTest {
    @Test
    fun giphyBuildsExpectedWebpAndStillUrlsAndRejectsInvalidIds() {
        val client = GifClient(giphyKey = "gkey", klipyKey = "")
        val ready = assertIs<GifResolution.Ready>(client.giphyResolution("abc123_XYZ"))
        assertEquals("https://media1.giphy.com/media/abc123_XYZ/giphy.webp", ready.animatedUrl)
        assertEquals("https://media1.giphy.com/media/abc123_XYZ/giphy_s.gif", ready.stillUrl)
        assertEquals("GIPHY", ready.providerName)

        assertIs<GifResolution.Unavailable>(client.giphyResolution("../bad"))
        assertIs<GifResolution.Unavailable>(client.giphyResolution("bad/id"))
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
        val client = GifClient(giphyKey = "", klipyKey = "kkey", engine = engine)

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
        val client = GifClient(giphyKey = "", klipyKey = "kkey", engine = engine)
        val page = client.searchKlipy("party", page = 1)
        assertEquals("high", filter)
        assertEquals(listOf("second-slug--tag", "first-slug"), page.items.map { it.id })
        assertFalse(page.hasMore)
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
