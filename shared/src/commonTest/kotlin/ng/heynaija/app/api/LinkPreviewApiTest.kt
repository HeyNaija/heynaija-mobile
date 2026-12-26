package ng.heynaija.app.api

import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import ng.heynaija.app.compose.LinkPreviews

/** Link cards, links behind words and the composer's card (web PR #208). */
class LinkPreviewApiTest {
    @AfterTest
    fun forget() = LinkPreviews.clear()

    private fun postWithLinks(links: String, preview: String) =
        postJson("p1", text = "Read this article, or https://bbc.com/news")
            .replace("\"links\": []", "\"links\": $links")
            .replace("\"linkPreview\": null", "\"linkPreview\": $preview")

    @Test
    fun readsACardsKindAndFactAndALinkBehindWords() = runTest {
        val links = """[
            { "start": 5, "length": 12, "url": "https://medium.com/swlh/story", "words": true },
            { "start": 22, "length": 22, "url": "https://bbc.com/news" }
        ]"""
        val preview = """{ "url": "https://medium.com/swlh/story", "title": "A story", "description": "By Ada", "siteName": "Medium",
            "kind": "product", "highlight": "₦330,000", "image": { "src": "/media/links/i1", "width": 640, "height": 640 } }"""
        val server = FakeServer { HttpStatusCode.OK to pageJson(postWithLinks(links, preview)) }

        val post = server.api.latest().posts.single()

        assertEquals(listOf(true, false), post.links.map { it.words })
        assertEquals("https://medium.com/swlh/story", post.links.first().url)
        assertEquals("product", post.linkPreview?.kind)
        assertEquals("₦330,000", post.linkPreview?.highlight)
        assertEquals(640, post.linkPreview?.image?.width)
    }

    @Test
    fun anOlderServersCardIsAnArticleWithNoFact() = runTest {
        val links = """[{ "start": 22, "length": 22, "url": "https://bbc.com/news" }]"""
        val preview = """{ "url": "https://bbc.com/news", "title": "News", "description": null, "siteName": null, "image": null }"""
        val server = FakeServer { HttpStatusCode.OK to pageJson(postWithLinks(links, preview)) }

        val post = server.api.latest().posts.single()

        assertFalse(post.links.single().words)
        assertEquals("article", post.linkPreview?.kind)
        assertNull(post.linkPreview?.highlight)
    }

    @Test
    fun readsAPostOnX() = runTest {
        val preview = """{ "url": "https://x.com/SpaceX/status/1845442658397049011", "title": "SpaceX", "description": "Caught it!\nFirst try.",
            "siteName": "X", "kind": "post", "highlight": "@SpaceX", "image": null, "postedAt": "2024-10-13T12:33:11.085Z", "hasMedia": true }"""
        val server = FakeServer { HttpStatusCode.OK to pageJson(postWithLinks("[]", preview)) }

        val card = server.api.latest().posts.single().linkPreview!!

        assertEquals("post", card.kind)
        assertEquals("Caught it!\nFirst try.", card.description)
        assertEquals("2024-10-13T12:33:11.085Z", card.postedAt)
        assertTrue(card.hasMedia)
    }

    @Test
    fun aNewPostSendsItsLinksBehindWords() = runTest {
        val server = FakeServer(token = "t") { HttpStatusCode.Created to """{"id":"p9"}""" }

        server.api.createPost(NewPost("Read this article", textLinks = listOf(TextLink(5, 12, "https://medium.com/x"))))
        server.api.createPost(NewPost("No links here"))

        val (first, second) = server.requests.map { (it.body as TextContent).text }
        val json = HeyNaijaApi.json.parseToJsonElement(first).toString()
        assertTrue("\"textLinks\":[{\"start\":5,\"length\":12,\"url\":\"https://medium.com/x\"}]" in json, json)
        assertTrue("textLinks" !in second, second)
    }

    @Test
    fun asksForTheComposersCardByTheAddressAsWritten() = runTest {
        val server = FakeServer(token = "t") {
            HttpStatusCode.OK to """{ "url": "https://example.com/a", "preview": { "url": "https://example.com/a", "title": "A", "kind": "video", "highlight": "4:13" }, "pending": false }"""
        }

        val answer = server.api.linkPreview("https://example.com/a?x=1&y=2")

        assertEquals("https://example.com/a?x=1&y=2", server.requests.single().url.parameters["url"])
        assertEquals("/api/v1/link-preview", server.requests.single().url.encodedPath)
        assertFalse(answer.pending)
        assertEquals("video", answer.preview?.kind)
        assertEquals("4:13", answer.preview?.highlight)
    }

    @Test
    fun textThatIsNotAnAddressHasNoCard() = runTest {
        val server = FakeServer(token = "t") { HttpStatusCode.OK to """{ "url": null, "preview": null, "pending": false }""" }

        val answer = server.api.linkPreview("www.")

        assertNull(answer.url)
        assertNull(answer.preview)
    }

    @Test
    fun asksAgainWhileThePageIsReadThenKeepsTheCard() = runTest {
        var asked = 0
        val server = FakeServer(token = "t") {
            asked++
            HttpStatusCode.OK to if (asked < 3) {
                """{ "url": "https://example.com/b", "preview": null, "pending": true }"""
            } else {
                """{ "url": "https://example.com/b", "preview": { "url": "https://example.com/b", "title": "B" }, "pending": false }"""
            }
        }
        val waits = mutableListOf<Long>()

        val preview = LinkPreviews.ask(server.api, "https://example.com/b") { waits += it }
        val again = LinkPreviews.ask(server.api, "https://example.com/b") { waits += it }

        assertEquals("B", preview?.title)
        assertEquals("B", again?.title)
        assertEquals(3, server.requests.size, "the second ask is answered from what was kept")
        assertEquals(listOf(1500L, 1500L), waits)
    }

    @Test
    fun givesUpOnAPageThatIsNeverReadAndOnAnError() = runTest {
        val pending = FakeServer(token = "t") { HttpStatusCode.OK to """{ "url": "https://example.com/c", "preview": null, "pending": true }""" }
        assertNull(LinkPreviews.ask(pending.api, "https://example.com/c") {})
        assertEquals(10, pending.requests.size)

        // The switch is off: no card, and nothing kept, so the next pause asks again.
        val off = FakeServer(token = "t") { HttpStatusCode.NotFound to """{ "message": "Not Found" }""" }
        assertNull(LinkPreviews.ask(off.api, "https://example.com/d") {})
        assertNull(LinkPreviews.ask(off.api, "https://example.com/d") {})
        assertEquals(2, off.requests.size)
    }
}
