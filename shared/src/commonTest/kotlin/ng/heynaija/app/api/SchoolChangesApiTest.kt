package ng.heynaija.app.api

import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import ng.heynaija.app.schools.ChangeAct
import ng.heynaija.app.schools.actOnSchoolChange

class SchoolChangesApiTest {
    /** A merge waiting for answers at both schools, as the API sends it, with a field the app does not read. */
    private val merge = """
        {
          "id": "0b6f7c1e-1111-4a5b-9c3d-000000000001", "school": { "slug": "sda-eleyi", "name": "SDA Eleyi" }, "what": "merge",
          "before": null, "after": { "from": "SDA Eleyi", "into": "Seventh-day Adventist Secondary School" },
          "merge": {
            "from": { "slug": "sda-eleyi", "name": "SDA Eleyi" },
            "into": { "slug": "sda-eleyi-ife", "name": "Seventh-day Adventist Secondary School" },
            "sides": [
              { "slug": "sda-eleyi", "name": "SDA Eleyi", "yes": 1, "no": 0, "needed": 1 },
              { "slug": "sda-eleyi-ife", "name": "Seventh-day Adventist Secondary School", "yes": 0, "no": 0, "needed": 2 }
            ]
          },
          "undoes": null, "status": "waiting", "lapseReason": null, "createdAt": "2026-12-19T09:00:00.000Z", "decidedAt": null,
          "byModerator": false, "yours": true, "proposedBy": null, "yes": 1, "no": 0,
          "livesAt": "2026-12-26T09:00:00.000Z", "lapsesAt": "2027-01-02T09:00:00.000Z", "yourAnswer": null,
          "canAnswer": false, "canWithdraw": true, "canUndo": false, "canUndoNow": false, "somethingNew": 1
        }
    """.trimIndent()

    /** A place change made live, as a site moderator sees it. */
    private val site = """
        {
          "id": "0b6f7c1e-1111-4a5b-9c3d-000000000002", "school": { "slug": "sda-eleyi", "name": "SDA Eleyi" }, "what": "site",
          "before": { "country": "NG", "state": "osun", "lga": "ife-central", "town": "Eleyi", "landmark": null,
                      "fromYear": null, "toYear": null, "stateName": "Osun", "lgaName": "Ife Central" },
          "after": { "country": "NG", "state": "osun", "lga": "ife-central", "town": "Eleyi", "landmark": "the old market",
                     "fromYear": 1980, "toYear": null, "stateName": "Osun", "lgaName": "Ife Central" },
          "merge": null, "undoes": null, "status": "live", "lapseReason": null,
          "createdAt": "2026-12-18T09:00:00.000Z", "decidedAt": "2026-12-18T10:00:00.000Z",
          "byModerator": false, "yours": false, "proposedBy": "ada", "yes": 2, "no": 0, "livesAt": null, "lapsesAt": null,
          "yourAnswer": true, "canAnswer": false, "canWithdraw": false, "canUndo": true, "canUndoNow": true
        }
    """.trimIndent()

    @Test
    fun readsAHistoryWithAMergeAndASiteChange() = runTest {
        val server = FakeServer {
            HttpStatusCode.OK to """{ "school": { "slug": "sda-eleyi", "name": "SDA Eleyi", "locked": false },
                "changes": [ $merge, $site ], "cursor": "1766134800000:0b6f7c1e-1111-4a5b-9c3d-000000000002", "member": true, "moderator": true }"""
        }
        val history = server.api.schoolHistory("sda-eleyi")
        assertEquals("https://test.heynaija.ng/api/v1/schools/sda-eleyi/changes", server.requests.single().url.toString())
        assertTrue(history.member && history.moderator)
        assertFalse(history.school.locked)
        val (merge, site) = history.changes
        assertEquals("merge", merge.what)
        assertNull(merge.before)
        assertEquals("SDA Eleyi", merge.after?.from)
        assertEquals(listOf(1, 2), merge.merge?.sides?.map { it.needed })
        assertEquals("sda-eleyi-ife", merge.merge?.into?.slug)
        assertTrue(merge.yours && merge.canWithdraw)
        assertNull(merge.yourAnswer)
        assertEquals("the old market", site.after?.landmark)
        assertEquals("Ife Central", site.before?.lgaName)
        assertEquals(1980, site.after?.asPlace()?.fromYear)
        assertEquals("ada", site.proposedBy)
        assertEquals(true, site.yourAnswer)
        assertTrue(site.canUndoNow)

        server.api.schoolHistory("sda-eleyi", history.cursor)
        assertEquals(
            "https://test.heynaija.ng/api/v1/schools/sda-eleyi/changes?cursor=1766134800000%3A0b6f7c1e-1111-4a5b-9c3d-000000000002",
            server.requests.last().url.toString(),
        )
    }

    @Test
    fun readsADetailsChangeAndAnOlderAnswer() {
        val details = HeyNaijaApi.json.decodeFromString(
            SchoolChange.serializer(),
            """{ "id": "c3", "what": "details", "before": { "kind": "secondary_school", "openedYear": null, "operating": "open", "closedYear": null },
                "after": { "kind": "secondary_school", "openedYear": 1976, "operating": "closed", "closedYear": 2011 }, "status": "lapsed", "lapseReason": "expired" }""",
        )
        assertEquals(1976, details.after?.openedYear)
        assertEquals("closed", details.after?.operating)
        assertEquals("expired", details.lapseReason)
        // Nothing but the id: every other field has its default.
        val bare = HeyNaijaApi.json.decodeFromString(SchoolChange.serializer(), """{ "id": "c4" }""")
        assertEquals("waiting", bare.status)
        assertFalse(bare.canAnswer)
        assertTrue(HeyNaijaApi.json.decodeFromString(SchoolHistory.serializer(), "{}").changes.isEmpty())
        // A school's page from before step 3 has no lock, nothing waiting, and nobody moved.
        val page = HeyNaijaApi.json.decodeFromString(SchoolPage.serializer(), """{ "slug": "sda", "mine": { "startYear": 2003, "endYear": 2009 } }""")
        assertFalse(page.locked)
        assertEquals(0, page.waiting)
        assertNull(page.mine?.mergedFrom)
        val moved = HeyNaijaApi.json.decodeFromString(
            SchoolPage.serializer(),
            """{ "slug": "sda", "locked": true, "waiting": 2, "moderator": true, "mine": { "startYear": 2003, "endYear": 2009, "mergedFrom": { "slug": "sda-eleyi", "name": "SDA Eleyi" } } }""",
        )
        assertEquals(SchoolRef("sda-eleyi", "SDA Eleyi"), moved.mine?.mergedFrom)
        assertTrue(moved.locked && moved.moderator)
        assertEquals(2, moved.waiting)
    }

    @Test
    fun eachSuggestionSendsOneChange() = runTest {
        val server = FakeServer { HttpStatusCode.Created to """{ "change": $merge }""" }
        server.api.suggestSchoolChange("sda", ChangeInput.Name("n1", NameInput("Adventist Grammar School", false, 1976, null)))
        server.api.suggestSchoolChange("sda", ChangeInput.Name(null, NameInput("SDA", true, null, null)))
        server.api.suggestSchoolChange("sda", ChangeInput.Name("s1", null))
        server.api.suggestSchoolChange("sda", ChangeInput.Site(null, SiteInput("GH", null, null, "Accra", "near the lagoon", null, 2003)))
        server.api.suggestSchoolChange("sda", ChangeInput.Site("p1", null))
        server.api.suggestSchoolChange("sda", ChangeInput.Details("secondary_school", 1976, "closed", 2011))
        val change = server.api.suggestSchoolMerge("sda", "sda-eleyi")
        assertEquals("merge", change.what)
        assertEquals(
            listOf(
                """{"what":"name","targetId":"n1","after":{"name":"Adventist Grammar School","shortForm":false,"fromYear":1976,"toYear":null}}""",
                """{"what":"name","targetId":null,"after":{"name":"SDA","shortForm":true,"fromYear":null,"toYear":null}}""",
                """{"what":"name","targetId":"s1","after":null}""",
                """{"what":"site","targetId":null,"after":{"country":"GH","state":null,"lga":null,"town":"Accra","landmark":"near the lagoon","fromYear":null,"toYear":2003}}""",
                """{"what":"site","targetId":"p1","after":null}""",
                """{"what":"details","after":{"kind":"secondary_school","openedYear":1976,"operating":"closed","closedYear":2011}}""",
                """{"with":"sda-eleyi"}""",
            ),
            server.requests.map { (it.body as TextContent).text },
        )
        assertEquals(
            List(6) { "POST https://test.heynaija.ng/api/v1/schools/sda/changes" } + "POST https://test.heynaija.ng/api/v1/schools/sda/merge",
            server.requests.map { "${it.method.value} ${it.url}" },
        )
    }

    @Test
    fun answersAndTheRestGoWhereTheApiAsks() = runTest {
        val server = FakeServer { request ->
            when {
                request.url.encodedPath.endsWith("/questions") -> HttpStatusCode.OK to """{ "changes": [ $merge ] }"""
                request.url.encodedPath.endsWith("/not-mine") -> HttpStatusCode.OK to """{ "slug": "sda-eleyi" }"""
                request.url.encodedPath.contains("/changes/") -> HttpStatusCode.OK to """{ "change": $site }"""
                else -> HttpStatusCode.NoContent to ""
            }
        }
        val id = "0b6f7c1e-1111-4a5b-9c3d-000000000002"
        assertEquals("live", server.api.actOnSchoolChange(id, ChangeAct.Yes).status)
        server.api.actOnSchoolChange(id, ChangeAct.No)
        server.api.actOnSchoolChange(id, ChangeAct.Withdraw)
        server.api.actOnSchoolChange(id, ChangeAct.Undo)
        server.api.actOnSchoolChange(id, ChangeAct.UndoNow, "  Spam names  ")
        server.api.lockSchool("sda", true, "Vandalism")
        server.api.lockSchool("sda", false, "")
        server.api.reportSchool("sda", "spam", "Not a real school")
        assertEquals(1, server.api.schoolQuestions().size)
        assertEquals("sda-eleyi", server.api.notMySchool("sda"))
        assertEquals(
            listOf(
                "POST https://test.heynaija.ng/api/v1/schools/changes/$id/vote",
                "POST https://test.heynaija.ng/api/v1/schools/changes/$id/vote",
                "POST https://test.heynaija.ng/api/v1/schools/changes/$id/withdraw",
                "POST https://test.heynaija.ng/api/v1/schools/changes/$id/undo",
                "POST https://test.heynaija.ng/api/v1/schools/changes/$id/undo-now",
                "POST https://test.heynaija.ng/api/v1/schools/sda/lock",
                "POST https://test.heynaija.ng/api/v1/schools/sda/unlock",
                "POST https://test.heynaija.ng/api/v1/schools/sda/report",
                "GET https://test.heynaija.ng/api/v1/me/schools/questions",
                "POST https://test.heynaija.ng/api/v1/me/schools/sda/not-mine",
            ),
            server.requests.map { "${it.method.value} ${it.url}" },
        )
        fun body(i: Int) = (server.requests[i].body as? TextContent)?.text
        assertEquals("""{"yes":true}""", body(0))
        assertEquals("""{"yes":false}""", body(1))
        assertEquals("""{"note":"Spam names"}""", body(4))
        assertEquals("""{"note":"Vandalism"}""", body(5))
        assertEquals("""{"reason":"spam","details":"Not a real school"}""", body(7))
    }

    @Test
    fun aSecondReportOfASchoolIsRefusedInTheApisWords() = runTest {
        val server = FakeServer {
            HttpStatusCode.Conflict to """{ "code": "already_reported", "message": "You have reported this school already. A moderator will look at it." }"""
        }
        val e = assertFailsWith<ApiException> { server.api.reportSchool("sda", "hate", "") }
        assertEquals("already_reported", e.code)
        assertEquals("You have reported this school already. A moderator will look at it.", e.message)
    }
}
