import AppetiseShopper
import ExpoModulesCore

public class AppetiseShopperModule: Module {
  /// Native subscriptions, touched only on the main thread.
  private var readiness: AppetiseSubscription?
  private var events: [String: AppetiseSubscription] = [:]

  public func definition() -> ModuleDefinition {
    Name("AppetiseShopper")

    // Every widget event arrives on `onWidgetEvent` with its name, so a new web event needs no
    // release of this module: JavaScript asks for it by name with `startObservingEvent`.
    Events("onReadinessChange", "onWidgetEvent")

    // Arguments are checked here, so bad input throws in JavaScript. The SDK calls then run on the
    // main thread in the order JavaScript made them.
    Function("configure") { (record: ConfigurationRecord) in
      let configuration = record.configuration()
      onMain { [weak self] in
        Appetise.configure(configuration)
        // A readiness listener added before this call, or for an earlier configuration, waits on
        // a page that only `preload` loads.
        if self?.readiness != nil { Appetise.preload() }
      }
    }

    Function("preload") {
      onMain { Appetise.preload() }
    }

    AsyncFunction("getReadiness") { @MainActor () async -> [String: Any?] in
      Self.readiness()
    }

    Function("open") { (items: [IngredientRecord], externalRef: String?) in
      let ingredients = try items.map { try $0.ingredient() }
      onMain { Appetise.open(ingredients, externalRef: externalRef) }
    }

    Function("openRecipe") { (record: RecipeRecord) in
      let recipe = try record.recipe()
      onMain { Appetise.openRecipe(recipe) }
    }

    Function("close") {
      onMain { Appetise.close() }
    }

    // JavaScript counts its listeners and calls these on the first and the last for each name.
    Function("startObservingEvent") { (name: String) in
      onMain { [weak self] in
        guard let self, self.events[name] == nil else { return }
        self.events[name] = Appetise.on(name) { [weak self] payload in
          self?.sendEvent("onWidgetEvent", ["name": name, "payload": payload])
        }
      }
    }

    Function("stopObservingEvent") { (name: String) in
      onMain { [weak self] in self?.events.removeValue(forKey: name)?.cancel() }
    }

    OnStartObserving("onReadinessChange") {
      onMain { [weak self] in
        guard let self, self.readiness == nil else { return }
        self.readiness = Appetise.onReadinessChange { [weak self] _ in
          self?.sendEvent("onReadinessChange", Self.readiness())
        }
      }
    }

    OnStopObserving("onReadinessChange") {
      onMain { [weak self] in
        self?.readiness?.cancel()
        self?.readiness = nil
      }
    }

    // A JavaScript reload makes a new module; the old one's listeners must stop.
    OnDestroy {
      onMain { [weak self] in self?.cancelAll() }
    }
  }

  @MainActor
  private static func readiness() -> [String: Any?] {
    ["isReady": Appetise.isReady, "notReadyReason": Appetise.notReadyReason?.rawValue]
  }

  @MainActor
  private func cancelAll() {
    readiness?.cancel()
    readiness = nil
    events.values.forEach { $0.cancel() }
    events.removeAll()
  }
}

/// The SDK is `@MainActor`. The main queue keeps calls in order, which a `Task` per call does not
/// promise.
private func onMain(_ work: @escaping @MainActor () -> Void) {
  DispatchQueue.main.async { MainActor.assumeIsolated(work) }
}

final class InvalidInputException: GenericException<String>, @unchecked Sendable {
  override var reason: String { param }
}

struct ConfigurationRecord: Record {
  @Field(.required) var partner: String = ""
  @Field var countryCode: String?
  @Field var apiBase: URL?
  @Field var hostedPage: URL?
  @Field var debug: Bool = false

  func configuration() -> AppetiseConfiguration {
    var configuration = AppetiseConfiguration(
      partner: partner, countryCode: countryCode, apiBase: apiBase, debug: debug, framework: "react-native")
    if let hostedPage { configuration.hostedPage = hostedPage }
    return configuration
  }
}

/// `{ raw }` or `{ name, quantity?, unit? }`.
struct IngredientRecord: Record {
  @Field var raw: String?
  @Field var name: String?
  @Field var quantity: Double?
  @Field var unit: String?

  func ingredient() throws -> AppetiseIngredient {
    // NaN or infinity would crash the SDK's JSON encoding on the main thread, out of JavaScript's reach.
    if let quantity, !quantity.isFinite {
      throw InvalidInputException("An ingredient's `quantity` must be a finite number.")
    }
    switch (raw, name) {
    case (let raw?, nil) where quantity == nil && unit == nil:
      return .raw(raw)
    case (nil, let name?):
      return .named(name, quantity: quantity, unit: unit)
    default:
      throw InvalidInputException("An ingredient needs either `raw` alone, or `name` with optional `quantity` and `unit`.")
    }
  }
}

/// `{ name, ingredients, externalRef, servings?, imageUrl? }` or `{ text, externalRef, name? }`.
struct RecipeRecord: Record {
  @Field(.required) var externalRef: String = ""
  @Field var name: String?
  @Field var ingredients: [IngredientRecord]?
  @Field var servings: Int?
  @Field var imageUrl: URL?
  @Field var text: String?

  func recipe() throws -> AppetiseRecipe {
    if let text {
      guard ingredients == nil, servings == nil, imageUrl == nil else {
        throw InvalidInputException("A text recipe takes only `text`, `externalRef` and an optional `name`.")
      }
      return .text(text, externalRef: externalRef, name: name)
    }
    guard let name, let ingredients else {
      throw InvalidInputException("A recipe needs `name` and `ingredients`, or `text`.")
    }
    return .params(
      name: name, ingredients: try ingredients.map { try $0.ingredient() }, externalRef: externalRef,
      servings: servings, imageUrl: imageUrl)
  }
}
