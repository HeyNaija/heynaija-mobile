import SwiftUI
import UIKit
import Shared

/// Apple's own tab bar over the Compose screens, for the shared `NativeTabBar`:
/// from iOS 26 it is the floating Liquid Glass bar, before that the classic one.
/// The shared code says what it shows (`TabBarModel`) and in which colour; this
/// says which tab was tapped and how much of the screen's bottom the bar covers.
///
/// Minimised, from iOS 26 it shrinks to a round glass button showing the open tab, as
/// Apple's own tab bars do. Theirs follow a UIScrollView by themselves; the shared
/// screens have none, so this is told when. Before iOS 26 it slides off the bottom.
final class UIKitTabBar: NSObject, NativeTabBar, UITabBarDelegate {
    let view = TabBarContainer()
    private var bar: MeasuredTabBar { view.bar }
    private var select: ((KotlinInt) -> Void)?
    private var minimised = false

    var shrinks: Bool { view.button != nil }

    /// In Tab.entries' order. The bar shows the symbols alone; VoiceOver reads the names.
    private static let tabs: [(name: String, symbol: String)] = [
        ("Home", "house"),
        ("Search", "magnifyingglass"),
        ("Communities", "person.2"),
        ("Notifications", "bell"),
        ("Profile", "person"),
    ]

    override init() {
        super.init()
        bar.items = Self.tabs.enumerated().map { index, tab in
            let item = UITabBarItem(
                title: nil,
                image: picture(tab.symbol),
                selectedImage: picture(tab.symbol + ".fill") ?? picture(tab.symbol)
            )
            item.tag = index
            item.accessibilityLabel = tab.name
            return item
        }
        bar.selectedItem = bar.items?.first
        bar.delegate = self
        // Until the shared code asks for it: loading, and the steps before the app, have no tabs.
        view.isHidden = true
    }

    /// A tab's symbol. The flat bar before iOS 26 gets it as a plain picture, at the size it
    /// draws symbols: it moves only pictures (`MeasuredTabBar.flat`).
    private func picture(_ symbol: String) -> UIImage? {
        guard !shrinks else { return UIImage(systemName: symbol) }
        let size = UIImage.SymbolConfiguration(pointSize: 18, weight: .medium, scale: .large)
        guard let image = UIImage(systemName: symbol, withConfiguration: size) else { return nil }
        return UIGraphicsImageRenderer(size: image.size).image { _ in image.draw(at: .zero) }.withRenderingMode(.alwaysTemplate)
    }

    func bind(select: @escaping (KotlinInt) -> Void, height: @escaping (KotlinFloat) -> Void, expand: @escaping () -> Void) {
        self.select = select
        view.onExpand = expand
        bar.onHeight = { height(KotlinFloat(float: Float($0))) }
    }

    func update(model: TabBarModel, colors: TabBarColors) {
        let tint = UIColor(argb: colors.selected), badge = UIColor(argb: colors.badge)
        let items = bar.items ?? []
        if items.indices.contains(Int(model.selected)) { bar.selectedItem = items[Int(model.selected)] }
        items[3].badgeValue = model.badge
        // Apple's own is red; the count is green everywhere else in HeyNaija.
        items[3].badgeColor = badge
        for state in [UIControl.State.normal, .selected] {
            items[3].setBadgeTextAttributes([.foregroundColor: UIColor(argb: colors.badgeText)], for: state)
        }
        bar.tintColor = tint
        view.button?.show(symbol: Self.tabs[Int(model.selected)].symbol + ".fill", tint: tint, dot: model.badge == nil ? nil : badge)
        view.isHidden = !model.shown
        if model.minimised != minimised {
            minimised = model.minimised
            view.setMinimised(minimised)
        }
    }

    func tabBar(_ tabBar: UITabBar, didSelect item: UITabBarItem) {
        select?(KotlinInt(int: Int32(item.tag)))
    }
}

/// The whole screen, clear and letting touches through, with the bar along its bottom
/// and, from iOS 26, the button the bar shrinks to.
final class TabBarContainer: UIView {
    let bar = MeasuredTabBar()
    let button: TabGlassButton?
    var onExpand: (() -> Void)?

    init() {
        if #available(iOS 26.0, *) { button = TabGlassButton.make() } else { button = nil }
        super.init(frame: .zero)
        bar.flat = button == nil
        bar.translatesAutoresizingMaskIntoConstraints = false
        addSubview(bar)
        NSLayoutConstraint.activate([
            bar.leadingAnchor.constraint(equalTo: leadingAnchor),
            bar.trailingAnchor.constraint(equalTo: trailingAnchor),
            bar.bottomAnchor.constraint(equalTo: bottomAnchor),
            // As tall as a UITabBarController's: 49 points, and the home indicator's room below.
            bar.topAnchor.constraint(equalTo: safeAreaLayoutGuide.bottomAnchor, constant: -49),
        ])
        guard let button else { return }
        let size = CGFloat(TabButton.shared.SIZE), edge = CGFloat(TabButton.shared.EDGE)
        button.translatesAutoresizingMaskIntoConstraints = false
        button.alpha = 0
        button.addAction(UIAction { [weak self] _ in self?.onExpand?() }, for: .touchUpInside)
        addSubview(button)
        NSLayoutConstraint.activate([
            button.leftAnchor.constraint(equalTo: leftAnchor, constant: edge),
            button.bottomAnchor.constraint(equalTo: bottomAnchor, constant: -edge),
            button.widthAnchor.constraint(equalToConstant: size),
            button.heightAnchor.constraint(equalToConstant: size),
        ])
    }

    required init?(coder: NSCoder) { fatalError("Made in code only") }

    /// Only the bar or the button takes a touch; the rest goes to the screens underneath.
    override func hitTest(_ point: CGPoint, with event: UIEvent?) -> UIView? {
        let hit = super.hitTest(point, with: event)
        return hit === self ? nil : hit
    }

    func setMinimised(_ minimised: Bool) {
        let still = UIAccessibility.isReduceMotionEnabled
        let changes = { [self] in
            if let button {
                bar.alpha = minimised ? 0 : 1
                button.alpha = minimised ? 1 : 0
                bar.transform = minimised && !still ? towards(button) : .identity
                button.transform = minimised || still ? .identity : CGAffineTransform(scaleX: 0.6, y: 0.6)
            } else {
                // Both every time: Reduce Motion may have been switched since the bar went away.
                bar.alpha = minimised && still ? 0 : 1
                bar.transform = minimised && !still ? CGAffineTransform(translationX: 0, y: bar.bounds.height) : .identity
            }
        }
        // From wherever the last one had got to, if it is still running.
        if still {
            UIView.animate(withDuration: 0.2, delay: 0, options: [.beginFromCurrentState, .allowUserInteraction], animations: changes)
        } else {
            UIView.animate(withDuration: 0.4, delay: 0, usingSpringWithDamping: 0.85, initialSpringVelocity: 0, options: [.beginFromCurrentState, .allowUserInteraction], animations: changes)
        }
    }

    /// The bar small, over the button.
    private func towards(_ button: UIView) -> CGAffineTransform {
        CGAffineTransform(translationX: button.center.x - bar.center.x, y: button.center.y - bar.center.y).scaledBy(x: 0.2, y: 0.6)
    }
}

/// The minimised bar: the open tab's symbol on Apple's own round glass, with a dot
/// when there are unread notifications. A tap brings the whole bar back.
final class TabGlassButton: UIButton {
    private let dot = UIView()

    @available(iOS 26.0, *)
    static func make() -> TabGlassButton {
        let button = TabGlassButton(frame: .zero)
        var glass = UIButton.Configuration.glass()
        glass.cornerStyle = .capsule
        button.configuration = glass
        return button
    }

    private override init(frame: CGRect) {
        super.init(frame: frame)
        accessibilityLabel = "Show all tabs"
        dot.layer.cornerRadius = 5
        dot.isUserInteractionEnabled = false
        dot.translatesAutoresizingMaskIntoConstraints = false
        addSubview(dot)
        NSLayoutConstraint.activate([
            dot.widthAnchor.constraint(equalToConstant: 10),
            dot.heightAnchor.constraint(equalToConstant: 10),
            // On the button's edge, clear of the symbol, which is green too.
            dot.topAnchor.constraint(equalTo: topAnchor, constant: 3),
            dot.rightAnchor.constraint(equalTo: rightAnchor, constant: -3),
        ])
    }

    required init?(coder: NSCoder) { fatalError("Made in code only") }

    /// [dot] is its colour, or nil for none.
    func show(symbol: String, tint: UIColor, dot: UIColor?) {
        // Search's magnifying glass has no filled form.
        let image = UIImage(systemName: symbol) ?? UIImage(systemName: String(symbol.dropLast(".fill".count)))
        // Coloured itself: glass picks its own colour for a symbol, whatever the button's is.
        configuration?.image = image?.withTintColor(tint, renderingMode: .alwaysOriginal)
        self.dot.isHidden = dot == nil
        self.dot.backgroundColor = dot
    }
}

/// Tells how far up from the screen's bottom edge it reaches, home indicator included,
/// whenever that changes, so the screens can keep clear of it. Not while it is
/// minimised: the screens keep the whole bar's room.
final class MeasuredTabBar: UITabBar {
    var onHeight: ((CGFloat) -> Void)? { didSet { reported = nil; setNeedsLayout() } }
    private var reported: CGFloat?

    /// The bar before iOS 26, which keeps room for a name under each symbol unless the phone is
    /// sideways. There are no names, so there the symbols move down to its middle.
    var flat = false

    override func layoutSubviews() {
        let down: CGFloat = flat && traitCollection.verticalSizeClass != .compact ? 6 : 0
        for item in items ?? [] where item.imageInsets.top != down {
            item.imageInsets = UIEdgeInsets(top: down, left: 0, bottom: -down, right: 0)
        }
        super.layoutSubviews()
        guard let window, transform.isIdentity else { return }
        let reach = window.bounds.height - convert(bounds, to: window).minY
        if reach != reported {
            reported = reach
            onHeight?(reach)
        }
    }
}

/// The bar in SwiftUI, over the Compose screens in `ContentView`.
struct TabBarView: UIViewRepresentable {
    let tabBar: UIKitTabBar

    func makeUIView(context: Context) -> TabBarContainer { tabBar.view }

    func updateUIView(_ uiView: TabBarContainer, context: Context) {}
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
