package ng.heynaija.app.api

import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json

class SchoolsApiTest {
    /** A school's page as the API sends it after step 3 (names with ids, short forms as objects), with fields the app does not read. */
    private val page = """
        {
          "slug": "sda-eleyi-ife", "kind": "secondary_school", "name": "Seventh-day Adventist Secondary School",
          "place": { "id": "p1", "country": "NG", "state": "osun", "lga": "ife-central", "town": "Eleyi", "landmark": null,
                     "stateName": "Osun", "lgaName": "Ife Central", "fromYear": null, "toYear": null },
          "operating": "closed", "closedYear": 2011, "openedYear": 1976,
          "names": [ { "id": "n1", "name": "Seventh-day Adventist Secondary School", "fromYear": 1990, "toYear": null },
                     { "id": "n2", "name": "Adventist Grammar School", "fromYear": 1976, "toYear": 1989 } ],
          "shortForms": [ { "id": "s1", "name": "SDA" }, { "id": "s2", "name": "SDA Eleyi" } ],
          "places": [], "people": "a_few", "sets": [ { "year": 2009, "people": 4 } ],
          "mine": { "startYear": 2003, "endYear": 2009, "leftEarly": false, "siteId": null, "findable": "years", "onProfile": false,
                    "addedAt": "2026-12-19T10:00:00.000Z", "hidden": 2, "mergedFrom": null },
          "locked": false, "mergedInto": null, "waiting": 1, "moderator": false
        }
    """.trimIndent()

    @Test
    fun readsASchoolsPage() = runTest {
        val server = FakeServer { HttpStatusCode.OK to page }
        val school = server.api.school("sda-eleyi-ife")
        assertEquals("https://test.heynaija.ng/api/v1/schools/sda-eleyi-ife", server.requests.single().url.toString())
        assertEquals(People.AFew, school.people)
        assertEquals(listOf("n1", "n2"), school.names.map { it.id })
        assertEquals(listOf(SchoolShortForm("s1", "SDA"), SchoolShortForm("s2", "SDA Eleyi")), school.shortForms)
        assertEquals(2, school.mine?.hidden)
        assertEquals(FINDABLE_YEARS, school.mine?.findable)
        assertEquals(listOf(SchoolSet(2009, 4)), school.sets)
        assertNull(school.mergedInto)
    }

    @Test
    fun readsAPageFromAServerOfStepsOneAndTwo() {
        // Short forms were names alone, and names had no ids.
        val older = HeyNaijaApi.json.decodeFromString(
            SchoolPage.serializer(),
            """{ "slug": "sda", "name": "SDA", "names": [ { "name": "SDA", "fromYear": null, "toYear": null } ], "shortForms": ["SDA", "Adventist"], "people": 7, "mine": null }""",
        )
        assertEquals(listOf("SDA", "Adventist"), older.shortForms.map { it.name })
        assertEquals("", older.names.single().id)
        assertEquals(People.Count(7), older.people)
        assertNull(older.mine)
        // Nothing but the slug: everything else has its default.
        val bare = HeyNaijaApi.json.decodeFromString(SchoolPage.serializer(), """{ "slug": "sda" }""")
        assertEquals(People.None, bare.people)
        assertTrue(bare.shortForms.isEmpty())
    }

    @Test
    fun searchesSendOnlyWhatWasGiven() = runTest {
        val server = FakeServer {
            HttpStatusCode.OK to """{ "schools": [ { "slug": "sda", "kind": "secondary_school", "name": "SDA", "place": null, "operating": "unknown",
                "closedYear": null, "people": 0, "mine": true } ] }"""
        }
        val found = server.api.searchSchools(SchoolSearch(state = "osun", year = 2009, q = "SDA & co"))
        assertEquals(People.None, found.single().people)
        assertTrue(found.single().mine)
        assertEquals(
            "https://test.heynaija.ng/api/v1/schools/search?country=NG&state=osun&year=2009&q=SDA+%26+co",
            server.requests.single().url.toString(),
        )
    }

    @Test
    fun addingASchoolMayAnswerWithTheSchoolsItMayBe() = runTest {
        val school = NewSchool(
            kind = "secondary_school", name = "SDA", otherNames = listOf("Adventist"), country = "NG", state = "osun", lga = null,
            town = "Eleyi", landmark = null, operating = "closed", closedYear = 2011,
            entry = SchoolEntry(2003, 2009, false, null, FINDABLE_ONLY_ME),
        )
        val duplicates = FakeServer {
            HttpStatusCode.Conflict to """{ "code": "possible_duplicates", "message": "This school may already be here.",
                "matches": [ { "slug": "sda-eleyi-ife", "name": "SDA Eleyi", "people": "a_few", "mine": false } ] }"""
        }
        val answer = assertIs<AddSchoolAnswer.Matches>(duplicates.api.addSchool(school))
        assertEquals(People.AFew, answer.matches.single().people)
        assertEquals(
            """{"kind":"secondary_school","name":"SDA","otherNames":["Adventist"],"place":{"country":"NG","state":"osun","lga":null,"town":"Eleyi","landmark":null},""" +
                """"operating":"closed","closedYear":2011,"entry":{"startYear":2003,"endYear":2009,"leftEarly":false,"findable":"only_me","onProfile":false},"confirmNew":false}""",
            (duplicates.requests.single().body as TextContent).text,
        )

        val added = FakeServer { HttpStatusCode.Created to """{ "slug": "sda-eleyi-ife-2" }""" }
        assertEquals(AddSchoolAnswer.Added("sda-eleyi-ife-2"), added.api.addSchool(school.copy(confirmNew = true)))
        assertTrue((added.requests.single().body as TextContent).text.endsWith(""""confirmNew":true}"""))

        val refused = FakeServer { HttpStatusCode.TooManyRequests to """{ "code": "too_many_new_schools", "message": "You can add 3 new schools a month." }""" }
        val e = assertFailsWith<ApiException> { refused.api.addSchool(school) }
        assertEquals("too_many_new_schools", e.code)
    }

    @Test
    fun yourYearsAndListsGoWhereTheApiAsks() = runTest {
        val server = FakeServer { request ->
            when {
                request.url.encodedPath.endsWith("/people") -> HttpStatusCode.OK to """{ "members": [ { "handle": "bayo", "displayName": "Bayo",
                    "startYear": 2004, "endYear": 2009, "leftEarly": false, "viewerFollows": false, "somethingNew": 1 } ], "cursor": "c2", "total": 12 }"""
                request.method.value == "PUT" -> HttpStatusCode.OK to """{ "added": true }"""
                else -> HttpStatusCode.NoContent to ""
            }
        }
        val people = server.api.schoolPeople("sda", PeopleList.Set, limit = 5)
        assertEquals(12, people.total)
        assertEquals(2004, people.members.single().startYear)
        assertTrue(server.api.setSchoolEntry("sda", SchoolEntry(2003, 2009, false, "p1", FINDABLE_YEARS)))
        server.api.hideSchoolPerson("sda", "bayo")
        server.api.showSchoolPeople("sda", "bayo")
        server.api.showSchoolPeople("sda")
        server.api.removeSchool("sda")
        assertEquals(
            listOf(
                "GET https://test.heynaija.ng/api/v1/me/schools/sda/people?list=set&limit=5",
                "PUT https://test.heynaija.ng/api/v1/me/schools/sda",
                "POST https://test.heynaija.ng/api/v1/me/schools/sda/hidden",
                "DELETE https://test.heynaija.ng/api/v1/me/schools/sda/hidden/bayo",
                "DELETE https://test.heynaija.ng/api/v1/me/schools/sda/hidden",
                "DELETE https://test.heynaija.ng/api/v1/me/schools/sda",
            ),
            server.requests.map { "${it.method.value} ${it.url}" },
        )
        assertEquals(
            """{"startYear":2003,"endYear":2009,"leftEarly":false,"siteId":"p1","findable":"years","onProfile":false}""",
            (server.requests[1].body as TextContent).text,
        )
        assertEquals("""{"handle":"bayo"}""", (server.requests[2].body as TextContent).text)
    }

    @Test
    fun whoIsWhoGoesOnlyWhenGivenAndReadsInTheLists() = runTest {
        val server = FakeServer { request ->
            when {
                request.url.encodedPath.endsWith("/people") -> HttpStatusCode.OK to """{ "members": [ { "handle": "ada", "startYear": 2003, "endYear": 2009,
                    "knownAs": "Ada Nwosu", "classOrCourse": "SS3B" }, { "handle": "bayo", "startYear": 2004, "endYear": 2009 } ] }"""
                else -> HttpStatusCode.OK to """{ "added": false }"""
            }
        }
        val people = server.api.schoolPeople("sda", PeopleList.Set)
        assertEquals("Ada Nwosu", people.members[0].knownAs)
        assertEquals("SS3B", people.members[0].classOrCourse)
        assertEquals(null, people.members[1].knownAs)
        // Blank empties the name; the class goes as typed.
        server.api.setSchoolEntry("sda", SchoolEntry(2003, 2009, false, null, FINDABLE_YEARS, knownAs = "", classOrCourse = "SS3B"))
        assertEquals(
            """{"startYear":2003,"endYear":2009,"leftEarly":false,"siteId":null,"findable":"years","onProfile":false,"knownAs":"","classOrCourse":"SS3B"}""",
            (server.requests[1].body as TextContent).text,
        )
    }

    @Test
    fun yourSetsGoOnlyFromTheYearsForm() = runTest {
        val server = FakeServer { HttpStatusCode.OK to """{ "added": false }""" }
        // From the form: both sets go, null to clear each.
        server.api.setSchoolEntry("sda", SchoolEntry(2003, 2007, true, null, FINDABLE_YEARS, setYear = 2009, sendSets = true))
        assertEquals(
            """{"startYear":2003,"endYear":2007,"leftEarly":true,"siteId":null,"findable":"years","onProfile":false,"setYear":2009,"otherSetYear":null}""",
            (server.requests[0].body as TextContent).text,
        )
        server.api.setSchoolEntry("sda", SchoolEntry(2003, 2010, false, null, FINDABLE_YEARS, otherSetYear = 2009, sendSets = true))
        assertEquals(
            """{"startYear":2003,"endYear":2010,"leftEarly":false,"siteId":null,"findable":"years","onProfile":false,"setYear":null,"otherSetYear":2009}""",
            (server.requests[1].body as TextContent).text,
        )
        // An entry read back (Let my years find me): both left out, so the API keeps them.
        val read = Json { ignoreUnknownKeys = true }.decodeFromString(
            SchoolEntry.serializer(),
            """{ "startYear": 2003, "endYear": 2007, "leftEarly": true, "setYear": 2009, "otherSetYear": 2008 }""",
        )
        assertEquals(2009, read.setYear)
        assertEquals(2008, read.otherSetYear)
        server.api.setSchoolEntry("sda", read.copy(findable = FINDABLE_YEARS))
        val sent = (server.requests[2].body as TextContent).text
        assertFalse("setYear" in sent)
        assertFalse("otherSetYear" in sent)
    }

    @Test
    fun addingASchoolSendsYourSetsFromTheForm() = runTest {
        val server = FakeServer { HttpStatusCode.Created to """{ "slug": "sda" }""" }
        val school = NewSchool(
            kind = "secondary_school", name = "SDA", otherNames = emptyList(), country = "NG", state = "osun", lga = null,
            town = "Eleyi", landmark = null, operating = "open", closedYear = null,
            entry = SchoolEntry(2003, 2010, false, null, FINDABLE_YEARS, otherSetYear = 2009, sendSets = true),
        )
        server.api.addSchool(school)
        assertTrue(
            (server.requests.single().body as TextContent).text
                .contains(""""entry":{"startYear":2003,"endYear":2010,"leftEarly":false,"findable":"years","onProfile":false,"setYear":null,"otherSetYear":2009}"""),
        )
    }

    @Test
    fun readsAnOtherSetAndAServerWithoutOne() = runTest {
        val mine = FakeServer {
            HttpStatusCode.OK to """{ "schools": [ { "slug": "sda", "name": "SDA", "set": 5, "years": "a_few",
                "entry": { "startYear": 2003, "endYear": 2010, "leftEarly": false, "findable": "years", "onProfile": false, "setYear": null, "otherSetYear": 2009 } } ] }"""
        }
        val school = mine.api.mySchools().single()
        assertEquals(2009, school.entry.otherSetYear)
        assertNull(school.entry.setYear)
        assertEquals(People.Count(5), school.set)
        // A school's page from a server before the second set: none.
        val older = FakeServer { HttpStatusCode.OK to page }.api.school("sda-eleyi-ife")
        assertNull(older.mine?.otherSetYear)
        assertNull(older.mine?.setYear)
        assertFalse(older.mine!!.sendSets)
    }

    @Test
    fun removingASchoolAlreadyGoneIsDone() = runTest {
        FakeServer { HttpStatusCode.NotFound to """{ "code": "not_found", "message": "That school is not on your list." }""" }.api.removeSchool("sda")
    }

    @Test
    fun readsThePlaces() = runTest {
        val server = FakeServer {
            HttpStatusCode.OK to """{ "states": [ { "slug": "osun", "name": "Osun", "lgas": [ { "slug": "ife-central", "name": "Ife Central" } ] } ], "countries": ["GH", "NG"] }"""
        }
        val places = server.api.schoolPlaces()
        assertEquals("Ife Central", places.states.single().lgas.single().name)
        assertEquals(listOf("GH", "NG"), places.countries)
    }
}
