import SafariServices
import UIKit
import WebKit

/// Owns the one warm WKWebView: loads the hosted page, carries the bridge, and keeps every
/// non-Appetise navigation out of it.
@MainActor
final class WebViewHost: NSObject {
    /// Stable, so the widget's storage (its store selection) survives launches, and kept
    /// apart from any future supermarket WebView's.
    private static let dataStoreID = UUID(uuidString: "6E1D5C2A-2E0B-4E4C-9D4F-3B7A0C8E1F52")!

    let webView: WKWebView
    var onMessage: ((Bridge.PageMessage) -> Void)?
    var onTerminated: (() -> Void)?

    private let configuration: AppetiseConfiguration
    private let allowedHosts: Set<String>
    /// From `link_hint`: web URLs native should first try as the supermarket app's deep link.
    private var appURLHints: [URL: URL] = [:]
    private var loaded = false

    init(configuration: AppetiseConfiguration) {
        self.configuration = configuration
        self.allowedHosts = Self.hosts(for: configuration)

        let config = WKWebViewConfiguration()
        if #available(iOS 17.0, *) {
            config.websiteDataStore = WKWebsiteDataStore(forIdentifier: Self.dataStoreID)
        } else {
            config.websiteDataStore = .default()
        }
        config.allowsInlineMediaPlayback = true
        config.dataDetectorTypes = []

        webView = WKWebView(frame: .zero, configuration: config)
        super.init()

        config.userContentController.add(WeakMessageHandler(self), name: Bridge.handlerName)
        webView.navigationDelegate = self
        webView.uiDelegate = self
        paint(nil)
        webView.scrollView.bounces = false
        webView.scrollView.contentInsetAdjustmentBehavior = .never
        webView.allowsLinkPreview = false
        if #available(iOS 16.4, *) {
            webView.isInspectable = configuration.debug
        }
    }

    func loadIfNeeded() {
        guard !loaded, let url = Bridge.pageURL(for: configuration, idiom: UIDevice.current.userInterfaceIdiom) else {
            return
        }
        loaded = true
        // Not inline: preload can run inside a SwiftUI view update, which a window change would disturb.
        DispatchQueue.main.async { [weak self] in self?.park() }
        webView.load(URLRequest(url: url))
    }

    /// WebKit suspends a web view outside any window once its page loads, which stalls the
    /// page's config call and so readiness. Between sheets it waits here, in the app's window.
    func park() {
        guard webView.superview == nil else { return }
        guard let window = UIApplication.shared.hostWindow else {
            parkWhenWindowAppears()
            return
        }
        if parking.superview !== window {
            window.addSubview(parking)
        }
        webView.translatesAutoresizingMaskIntoConstraints = true
        webView.frame = parking.bounds
        parking.addSubview(webView)
    }

    /// Preload can run before the app has a window, e.g. from `didFinishLaunching`.
    private func parkWhenWindowAppears() {
        guard windowObserver == nil else { return }
        windowObserver = NotificationCenter.default.addObserver(
            forName: UIWindow.didBecomeKeyNotification, object: nil, queue: .main
        ) { [weak self] _ in
            MainActor.assumeIsolated {
                guard let self else { return }
                self.stopWaitingForWindow()
                self.park()
            }
        }
    }

    private func stopWaitingForWindow() {
        if let windowObserver {
            NotificationCenter.default.removeObserver(windowObserver)
        }
        windowObserver = nil
    }

    func unpark() {
        stopWaitingForWindow()
        if webView.superview === parking {
            webView.removeFromSuperview()
        }
        parking.removeFromSuperview()
    }

    private var windowObserver: NSObjectProtocol?

    private let parking: UIView = {
        let view = UIView(frame: CGRect(x: 0, y: 0, width: 1, height: 1))
        view.alpha = 0.01
        view.isUserInteractionEnabled = false
        view.accessibilityElementsHidden = true
        return view
    }()

    /// What shows before the page paints; the page's own colour, else white.
    private(set) var sheetColour: UIColor = .white

    /// Unthemed stays opaque white.
    func paint(_ colour: UIColor?) {
        sheetColour = colour ?? .white
        webView.isOpaque = colour == nil
        webView.backgroundColor = sheetColour
        webView.scrollView.backgroundColor = sheetColour
    }

    func send(_ message: [String: Any]) {
        guard let script = Bridge.script(for: message) else { return }
        webView.evaluateJavaScript(script) { [configuration] _, error in
            if let error, configuration.debug {
                print("[Appetise] Bridge send failed: \(error.localizedDescription)")
            }
        }
    }

    func rememberAppURL(_ appURL: URL, for url: URL) {
        appURLHints[url] = appURL
    }

    /// The supermarket's app first, then an in-app browser.
    private func openExternally(_ url: URL) {
        guard let appURL = appURLHints[url] else {
            Self.openInBrowser(url)
            return
        }

        UIApplication.shared.open(appURL, options: [:]) { opened in
            if !opened {
                Self.openInBrowser(url)
            }
        }
    }

    private static func openInBrowser(_ url: URL) {
        guard let presenter = UIApplication.shared.topViewController else {
            UIApplication.shared.open(url)
            return
        }
        presenter.present(SFSafariViewController(url: url), animated: true)
    }

    private static func hosts(for configuration: AppetiseConfiguration) -> Set<String> {
        var hosts: Set<String> = []
        if let host = configuration.hostedPage.host?.lowercased() { hosts.insert(host) }
        if let host = configuration.apiBase?.host?.lowercased() { hosts.insert(host) }
        return hosts
    }

    private func isAppetise(_ url: URL) -> Bool {
        guard let scheme = url.scheme?.lowercased() else { return false }
        if scheme == "about" || scheme == "data" || scheme == "blob" { return true }
        guard let host = url.host?.lowercased() else { return false }
        return allowedHosts.contains(host) || host.hasSuffix(".appetise.io")
    }
}

extension WebViewHost: WKNavigationDelegate, WKUIDelegate {
    func webView(
        _ webView: WKWebView,
        decidePolicyFor navigationAction: WKNavigationAction,
        decisionHandler: @escaping (WKNavigationActionPolicy) -> Void
    ) {
        guard let url = navigationAction.request.url else {
            decisionHandler(.cancel)
            return
        }

        if isAppetise(url) {
            decisionHandler(.allow)
            return
        }

        decisionHandler(.cancel)
        openExternally(url)
    }

    /// `target="_blank"`, including the checkout frame's "view cart" link.
    func webView(
        _ webView: WKWebView,
        createWebViewWith configuration: WKWebViewConfiguration,
        for navigationAction: WKNavigationAction,
        windowFeatures: WKWindowFeatures
    ) -> WKWebView? {
        if let url = navigationAction.request.url, !isAppetise(url) {
            openExternally(url)
        }
        return nil
    }

    func webViewWebContentProcessDidTerminate(_ webView: WKWebView) {
        loaded = false
        onTerminated?()
    }
}

extension WebViewHost: WKScriptMessageHandler {
    func userContentController(_ userContentController: WKUserContentController, didReceive message: WKScriptMessage) {
        guard message.name == Bridge.handlerName else { return }

        guard let parsed = Bridge.read(message.body) else {
            if configuration.debug { print("[Appetise] Ignored an off-protocol message: \(message.body)") }
            return
        }
        onMessage?(parsed)
    }
}

/// WKUserContentController retains its handlers; this keeps it from retaining the host.
private final class WeakMessageHandler: NSObject, WKScriptMessageHandler {
    weak var target: WKScriptMessageHandler?

    init(_ target: WKScriptMessageHandler) {
        self.target = target
    }

    func userContentController(_ controller: WKUserContentController, didReceive message: WKScriptMessage) {
        target?.userContentController(controller, didReceive: message)
    }
}

extension UIApplication {
    var hostWindow: UIWindow? {
        let windows = connectedScenes.compactMap { $0 as? UIWindowScene }.flatMap(\.windows)
        return windows.first(where: \.isKeyWindow) ?? windows.first
    }

    var topViewController: UIViewController? {
        var top = hostWindow?.rootViewController
        while let presented = top?.presentedViewController {
            top = presented
        }
        return top
    }
}
