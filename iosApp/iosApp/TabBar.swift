import SwiftUI
import UIKit
import Shared

/// Apple's own tab bar over the Compose screens, for the shared `NativeTabBar`:
/// from iOS 26 it is the floating Liquid Glass bar, before that the classic one.
/// The shared code says what it shows (`TabBarModel`) and in which colour; this
/// says which tab was tapped and how much of the screen's bottom the bar covers.
final class UIKitTabBar: NSObject, NativeTabBar, UITabBarDelegate {
    let bar = MeasuredTabBar()
    private var select: ((KotlinInt) -> Void)?

    /// In Tab.entries' order: Home, Search, Communities, Notifications, Profile.
    private static let tabs: [(title: String, symbol: String)] = [
        ("Home", "house"),
        ("Search", "magnifyingglass"),
        ("Communities", "person.2"),
        ("Notifications", "bell"),
        ("Profile", "person"),
    ]

    override init() {
        super.init()
        bar.items = Self.tabs.enumerated().map { index, tab in
            UITabBarItem(
                title: tab.title,
                image: UIImage(systemName: tab.symbol),
                selectedImage: UIImage(systemName: tab.symbol + ".fill") ?? UIImage(systemName: tab.symbol)
            ).tagged(index)
        }
        bar.selectedItem = bar.items?.first
        bar.delegate = self
    }

    func bind(select: @escaping (KotlinInt) -> Void, height: @escaping (KotlinFloat) -> Void) {
        self.select = select
        bar.onHeight = { height(KotlinFloat(float: Float($0))) }
    }

    func update(model: TabBarModel, tint: Int32) {
        let items = bar.items ?? []
        if items.indices.contains(Int(model.selected)) { bar.selectedItem = items[Int(model.selected)] }
        items[3].badgeValue = model.badge
        bar.tintColor = UIColor(argb: tint)
        bar.isHidden = !model.shown
    }

    func tabBar(_ tabBar: UITabBar, didSelect item: UITabBarItem) {
        select?(KotlinInt(int: Int32(item.tag)))
    }
}

/// Tells how far up from the screen's bottom edge it reaches, home indicator included,
/// whenever that changes, so the screens can keep clear of it.
final class MeasuredTabBar: UITabBar {
    var onHeight: ((CGFloat) -> Void)? { didSet { reported = nil; setNeedsLayout() } }
    private var reported: CGFloat?

    override func layoutSubviews() {
        super.layoutSubviews()
        guard let window else { return }
        let reach = window.bounds.height - convert(bounds, to: window).minY
        if reach != reported {
            reported = reach
            onHeight?(reach)
        }
    }
}

/// The bar in SwiftUI, at the bottom of `ContentView`, over the Compose screens.
struct TabBarView: UIViewRepresentable {
    let tabBar: UIKitTabBar

    func makeUIView(context: Context) -> MeasuredTabBar { tabBar.bar }

    func updateUIView(_ uiView: MeasuredTabBar, context: Context) {}
}

private extension UITabBarItem {
    func tagged(_ tag: Int) -> UITabBarItem {
        self.tag = tag
        return self
    }
}

private extension UIColor {
    /// A colour from the shared theme, as Compose's ARGB.
    convenience init(argb: Int32) {
        let value = UInt32(bitPattern: argb)
        self.init(
            red: CGFloat((value >> 16) & 0xFF) / 255,
            green: CGFloat((value >> 8) & 0xFF) / 255,
            blue: CGFloat(value & 0xFF) / 255,
            alpha: CGFloat((value >> 24) & 0xFF) / 255
        )
    }
}
