import UIKit
import SwiftUI
import Shared

struct ComposeView: UIViewControllerRepresentable {
    let tabBar: UIKitTabBar

    func makeUIViewController(context: Self.Context) -> UIViewController {
        MainViewControllerKt.MainViewController(gistAudio: LiveKitGistAudioFactory(), gistKeeper: NowPlayingGistKeeper(), ageRange: AppleDeclaredAgeRange(), tabBar: tabBar)
    }

    func updateUIViewController(_ uiViewController: UIViewController, context: Self.Context) {}
}

struct ContentView: View {
    @State private var tabBar = UIKitTabBar()

    var body: some View {
        // Apple's tab bar over the screens (TabBar.swift). Like a UITabBarController's, it
        // runs to the screen's bottom edge and keeps its own items clear of the home
        // indicator, and stays there, under the keyboard, when the keyboard is up.
        ZStack(alignment: .bottom) {
            ComposeView(tabBar: tabBar)
                .ignoresSafeArea()
            TabBarView(tabBar: tabBar)
                .fixedSize(horizontal: false, vertical: true)
        }
        .ignoresSafeArea()
    }
}