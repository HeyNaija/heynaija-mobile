package ng.heynaija.app.platform

import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.unit.dp
import ng.heynaija.app.nav.TabBarModel

/**
 * A tab bar the platform draws itself, over the shared screens: iOS's UITabBar
 * (iosApp's TabBar.swift), which is Liquid Glass from iOS 26. Android draws
 * Material's bar in Compose and has none.
 */
interface NativeTabBar {
    /** Minimised, it shrinks to one button ([TabButton], from iOS 26); false where it slides off the bottom instead. */
    val shrinks: Boolean

    /**
     * Once: [select] gets the tapped tab's index in Tab.entries; [height] the whole bar's height in points,
     * safe area included, whenever it changes; [expand] is called when the minimised bar's button is tapped.
     */
    fun bind(select: (Int) -> Unit, height: (Float) -> Unit, expand: () -> Unit)

    /** What to show, and in which colours. */
    fun update(model: TabBarModel, colors: TabBarColors)
}

/** The theme's colours for a [NativeTabBar], as ARGB: the selected tab, and the unread count and the text on it. */
data class TabBarColors(val selected: Int, val badge: Int, val badgeText: Int)

/** Where the button a minimised [NativeTabBar] shrinks to stands, in points: this wide, this far from the left and the bottom. */
object TabButton {
    const val SIZE = 52
    const val EDGE = 21
}

/**
 * How far the whole tab bar, and the Gist bar over it, cover the bottom of the screen; 0 on
 * screens without them. It stays the same while the bar is minimised, so lists never jump.
 */
val LocalTabBarClearance = compositionLocalOf { 0.dp }
