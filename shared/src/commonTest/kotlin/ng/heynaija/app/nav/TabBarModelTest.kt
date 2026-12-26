package ng.heynaija.app.nav

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TabBarModelTest {
    @Test fun selectsTheOpenTab() = assertEquals(2, tabBarModel(Route.Communities, Tab.Communities, 0).selected)

    @Test fun noBadgeWithoutUnread() = assertNull(tabBarModel(Route.Home, Tab.Home, 0).badge)

    @Test fun badgeCountsUnread() = assertEquals("7", tabBarModel(Route.Home, Tab.Home, 7).badge)

    @Test fun badgeCapsAt99() = assertEquals("99+", tabBarModel(Route.Home, Tab.Home, 150).badge)

    /** The list on screen marks them read, as on the web. */
    @Test fun noBadgeOnNotifications() = assertNull(tabBarModel(Route.Notifications, Tab.Notifications, 7).badge)

    @Test fun hiddenOnFullScreenRoutes() = assertFalse(tabBarModel(Route.ReportConcern, Tab.Home, 0).shown)

    @Test fun hiddenUnderLayers() = assertFalse(tabBarModel(Route.SignIn, Tab.Home, 0).shown)

    @Test fun shownOnOrdinaryScreens() = assertTrue(tabBarModel(Route.Search, Tab.Search, 0).shown)

    @Test fun shrinksWhileReading() = assertTrue(tabBarModel(Route.Home, Tab.Home, 0, scrolled = true).minimised)

    @Test fun staysForScreenReaders() = assertFalse(tabBarModel(Route.Home, Tab.Home, 0, scrolled = true, screenReader = true).minimised)

    /** The room's controls are pinned over the bar. */
    @Test fun staysInTheGistRoom() = assertFalse(tabBarModel(Route.Gist("g"), Tab.Home, 0, scrolled = true).minimised)
}
