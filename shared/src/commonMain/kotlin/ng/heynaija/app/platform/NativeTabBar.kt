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
    /** Once: [select] gets the tapped tab's index in Tab.entries; [height] the bar's height in points, safe area included, whenever it changes. */
    fun bind(select: (Int) -> Unit, height: (Float) -> Unit)

    /** What to show; [tint] is the selected tab's colour as ARGB. */
    fun update(model: TabBarModel, tint: Int)
}

/** How far a [NativeTabBar] covers the bottom of the screen; 0 where there is none, or while it is hidden. */
val LocalTabBarClearance = compositionLocalOf { 0.dp }
