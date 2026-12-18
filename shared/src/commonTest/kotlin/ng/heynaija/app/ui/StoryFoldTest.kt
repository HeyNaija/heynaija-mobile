package ng.heynaija.app.ui

import kotlin.test.Test
import kotlin.test.assertEquals

class StoryFoldTest {
    @Test
    fun theFoldNamesTheLaterUpdatesBehindIt() {
        assertEquals("Updates 4 to 5", foldLabel(4, 5))
        assertEquals("Updates 4 to 12", foldLabel(4, 12))
        assertEquals("Update 5", foldLabel(5, 5))
    }
}
