package ng.heynaija.app

import androidx.compose.ui.window.ComposeUIViewController
import kotlin.experimental.ExperimentalNativeApi
import ng.heynaija.app.platform.AppleAgeRange
import ng.heynaija.app.platform.GistAudioFactory
import ng.heynaija.app.platform.GistKeeper
import ng.heynaija.app.platform.NativeTabBar
import ng.heynaija.app.platform.iosPlatform

/**
 * The app for iosApp's SwiftUI view. [gistAudio], [gistKeeper], [ageRange] and [tabBar] are
 * Swift: the wrapper around LiveKit (GistAudio.swift), which Kotlin cannot call
 * itself, the Gist as Now Playing (GistNowPlaying.swift), beside LiveKit's audio
 * session, Apple's Declared Age Range (AgeRange.swift), and Apple's tab bar
 * over the screens (TabBar.swift).
 */
@OptIn(ExperimentalNativeApi::class)
fun MainViewController(gistAudio: GistAudioFactory, gistKeeper: GistKeeper, ageRange: AppleAgeRange, tabBar: NativeTabBar) = ComposeUIViewController {
    App(iosPlatform(debug = kotlin.native.Platform.isDebugBinary, gistAudio = gistAudio, gistKeeper = gistKeeper, ageRange = ageRange, tabBar = tabBar))
}
