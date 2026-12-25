package ng.heynaija.app.nav

import ng.heynaija.app.ui.countText

/**
 * What the tab bar shows, for whichever bar draws it (Material's on Android, Apple's
 * on iOS): [selected] is an index into [Tab.entries], [badge] the Notifications tab's
 * count or null, [shown] false on full-screen routes and under layers, and [minimised]
 * true while the member reads down a page and the bar makes room ([TabBarScroll]).
 */
data class TabBarModel(val selected: Int, val badge: String?, val shown: Boolean, val minimised: Boolean = false)

/**
 * No count while the list is on screen, which marks them read, as on the web. The bar
 * stays whole in a Gist's room, whose controls are pinned over it, and for a
 * [screenReader], which would lose the tabs with it.
 */
fun tabBarModel(route: Route, tab: Tab, unread: Int, scrolled: Boolean = false, screenReader: Boolean = false): TabBarModel = TabBarModel(
    selected = Tab.entries.indexOf(tab),
    badge = countText(unread).takeIf { unread > 0 && route != Route.Notifications },
    shown = !route.fullScreen && !route.layer,
    minimised = scrolled && !screenReader && route !is Route.Gist,
)
