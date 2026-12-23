package ng.heynaija.app.nav

import ng.heynaija.app.ui.countText

/**
 * What the tab bar shows, for whichever bar draws it (Material's on Android, Apple's
 * on iOS): [selected] is an index into [Tab.entries], [badge] the Notifications tab's
 * count or null, and [shown] false on full-screen routes and under layers.
 */
data class TabBarModel(val selected: Int, val badge: String?, val shown: Boolean)

/** No count while the list is on screen, which marks them read, as on the web. */
fun tabBarModel(route: Route, tab: Tab, unread: Int): TabBarModel = TabBarModel(
    selected = Tab.entries.indexOf(tab),
    badge = countText(unread).takeIf { unread > 0 && route != Route.Notifications },
    shown = !route.fullScreen && !route.layer,
)
