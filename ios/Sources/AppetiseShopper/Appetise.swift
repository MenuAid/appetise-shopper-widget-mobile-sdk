import UIKit

/// The Appetise shopper widget, as a native sheet. Names follow the web SDK's `window.Appetise`
/// `configure`, `open` for `render`, `openRecipe` for `renderRecipe`, `close`
/// for `destroy`, and `isReady` for `ready()`.
@MainActor
public enum Appetise {
    /// Cheap: no WebView yet, unless a readiness listener is waiting. Call once, early. A new
    /// configuration drops any warm page and resets readiness until the new page answers.
    public static func configure(_ configuration: AppetiseConfiguration) {
        Core.shared.configure(configuration)
    }

    /// Warms the page and asks the server whether the widget may draw. Call when a screen that
    /// might show the button appears. Subscribing to readiness does this too.
    public static func preload() {
        Core.shared.preload()
    }

    /// True only when `open` right now would draw. Gate the button on it.
    public static var isReady: Bool { Core.shared.isReady }

    /// Why not, once the page has answered.
    public static var notReadyReason: AppetiseNotReadyReason? { Core.shared.notReadyReason }

    public static func onReadinessChange(_ handler: @escaping (Bool) -> Void) -> AppetiseSubscription {
        Core.shared.onReadinessChange(handler)
    }

    /// The web SDK's public events, e.g. `embed_opened`, with their payloads.
    public static func on(_ event: String, _ handler: @escaping ([String: Any]) -> Void) -> AppetiseSubscription {
        Core.shared.on(event, handler)
    }

    /// `externalRef` is the partner's own reference for this list, returned unchanged on its session.
    public static func open(_ items: [AppetiseIngredient], externalRef: String? = nil, from presenter: UIViewController? = nil) {
        Core.shared.open(Bridge.open(items, externalRef: externalRef), from: presenter)
    }

    public static func openRecipe(_ recipe: AppetiseRecipe, from presenter: UIViewController? = nil) {
        Core.shared.open(Bridge.openRecipe(recipe), from: presenter)
    }

    /// Ends the shop and dismisses the sheet.
    public static func close() {
        Core.shared.close()
    }
}

@MainActor
final class Core {
    static let shared = Core()

    private(set) var isReady = false
    private(set) var notReadyReason: AppetiseNotReadyReason?

    private var configuration: AppetiseConfiguration?
    private var host: WebViewHost?
    private var sheet: SheetController?
    /// The open waiting for the page's first readiness answer.
    private var pendingOpen: [String: Any]?
    /// Whether the current page has answered; `isReady` keeps the last answer across reloads.
    private var answered = false
    /// A new configuration arrived while the sheet was open.
    private var reloadAfterSheet = false
    private var readinessHandlers: [UUID: (Bool) -> Void] = [:]
    private var eventHandlers: [String: [UUID: ([String: Any]) -> Void]] = [:]

    private init() {
        let center = NotificationCenter.default
        // Block observers stay registered for the process; Core is never released.
        _ = center.addObserver(forName: UIApplication.willEnterForegroundNotification, object: nil, queue: .main) { _ in
            MainActor.assumeIsolated { Core.shared.foreground() }
        }
        _ = center.addObserver(forName: UIApplication.didReceiveMemoryWarningNotification, object: nil, queue: .main) { _ in
            MainActor.assumeIsolated { Core.shared.dropIfIdle() }
        }
    }

    func configure(_ configuration: AppetiseConfiguration) {
        guard configuration != self.configuration else { return }
        self.configuration = configuration
        // An open sheet keeps its page until it closes.
        if sheet == nil {
            reload()
        } else {
            reloadAfterSheet = true
        }
    }

    func preload() {
        warmHost()?.loadIfNeeded()
    }

    func onReadinessChange(_ handler: @escaping (Bool) -> Void) -> AppetiseSubscription {
        let id = UUID()
        readinessHandlers[id] = handler
        preload()
        return AppetiseSubscription { [weak self] in
            MainActor.assumeIsolated { _ = self?.readinessHandlers.removeValue(forKey: id) }
        }
    }

    func on(_ event: String, _ handler: @escaping ([String: Any]) -> Void) -> AppetiseSubscription {
        let id = UUID()
        eventHandlers[event, default: [:]][id] = handler
        return AppetiseSubscription { [weak self] in
            MainActor.assumeIsolated { _ = self?.eventHandlers[event]?.removeValue(forKey: id) }
        }
    }

    func open(_ message: [String: Any], from presenter: UIViewController?) {
        guard let host = warmHost() else {
            log("open() before configure(). Nothing will draw.")
            return
        }

        // A refusal does nothing; the page has already emitted its reason.
        if answered && !isReady {
            log("open() ignored: \(notReadyReason?.rawValue ?? "not ready")")
            return
        }

        host.loadIfNeeded()
        present(host, from: presenter)

        if answered {
            host.send(message)
        } else {
            pendingOpen = message
        }
    }

    func close() {
        host?.send(Bridge.close())
        dismissSheet()
    }

    private func dismissSheet(animated: Bool = true) {
        let sheet = self.sheet
        sheetGone()
        sheet?.dismiss(animated: animated)
    }

    /// An open still waiting for the page would otherwise start a shop with no sheet showing.
    private func sheetGone() {
        sheet = nil
        pendingOpen = nil
        if reloadAfterSheet { reload() }
    }

    /// Re-asks the page after a failure, and reloads one the OS dropped or killed while someone
    /// is still waiting on readiness.
    func foreground() {
        host?.send(Bridge.foreground())
        if !readinessHandlers.isEmpty { preload() }
    }

    /// Swaps in a page for the current configuration. The last readiness answer was for the old
    /// one, so it's cleared, and a page that was warm or has listeners waiting loads again.
    private func reload() {
        reloadAfterSheet = false
        let wasWarm = host != nil
        let wasReady = isReady
        tearDown()
        isReady = false
        notReadyReason = nil
        if wasWarm || !readinessHandlers.isEmpty {
            preload()
        }
        guard wasReady else { return }
        // Later, so no handler runs inside `configure`, which may be inside a SwiftUI view update.
        DispatchQueue.main.async { [weak self] in
            MainActor.assumeIsolated {
                // A new answer has already told the listeners.
                guard let self, !self.answered else { return }
                self.notifyReadiness(false)
            }
        }
    }

    private func warmHost() -> WebViewHost? {
        if let host { return host }
        guard let configuration else { return nil }

        let host = WebViewHost(configuration: configuration)
        // A replaced page can still deliver a message; only the current one counts.
        host.onMessage = { [weak self, weak host] message in
            guard let self, let host, self.host === host else { return }
            self.handle(message)
        }
        host.onTerminated = { [weak self, weak host] in
            guard let self, let host, self.host === host else { return }
            self.terminated()
        }
        self.host = host
        return host
    }

    private func present(_ host: WebViewHost, from presenter: UIViewController?) {
        // A dismissal UIKit didn't report still frees the slot.
        if sheet?.isGone == true { sheetGone() }
        guard sheet == nil, let presenter = presenter ?? UIApplication.shared.topViewController else { return }

        let sheet = SheetController(webView: host.webView, sheetColour: host.sheetColour)
        sheet.onDisappear = { [weak host] in host?.park() }
        // Our own dismiss has already let go of the sheet; any other one is the user's or the app's.
        sheet.onDismissed = { [weak self, weak sheet, weak host] in
            guard let self, let sheet, self.sheet === sheet else { return }
            host?.send(Bridge.closeRequested(via: "dismiss"))
            self.sheetGone()
        }
        self.sheet = sheet
        presenter.present(sheet, animated: true)
    }

    private func handle(_ message: Bridge.PageMessage) {
        switch message {
        case .readiness(let ready, let reason, let sheetColour):
            if let host {
                host.paint(sheetColour)
                sheet?.sheetColour = host.sheetColour
            }
            let changed = ready != isReady || !answered
            answered = true
            isReady = ready
            notReadyReason = ready ? nil : reason
            if changed { notifyReadiness(ready) }
            flushPendingOpen()
        case .closable(let closable):
            sheet?.setClosable(closable)
            if closable { sheet?.reveal() }
        case .closed:
            dismissSheet()
        case .linkHint(let url, let appURL):
            host?.rememberAppURL(appURL, for: url)
        case .event(let name, let payload):
            eventHandlers[name]?.values.forEach { $0(payload) }
        }
    }

    private func notifyReadiness(_ ready: Bool) {
        readinessHandlers.values.forEach { $0(ready) }
    }

    private func flushPendingOpen() {
        guard let message = pendingOpen else { return }
        pendingOpen = nil

        if isReady {
            host?.send(message)
        } else {
            dismissSheet()
        }
    }

    /// The OS killed the page. The next preload or open loads it again.
    private func terminated() {
        answered = false
        dismissSheet(animated: false)
    }

    private func dropIfIdle() {
        guard sheet == nil else { return }
        tearDown()
    }

    private func tearDown() {
        host?.unpark()
        host = nil
        answered = false
        pendingOpen = nil
    }

    private func log(_ message: String) {
        if configuration?.debug == true {
            print("[Appetise] \(message)")
        }
    }
}
