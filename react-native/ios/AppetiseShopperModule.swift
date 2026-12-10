import AppetiseShopper
import ExpoModulesCore

struct ConfigurationRecord: Record {
  @Field(.required) var partner: String = ""
  @Field var countryCode: String?
  @Field var apiBase: URL?
  @Field var hostedPage: URL?
  @Field var debug: Bool = false
}

public class AppetiseShopperModule: Module {
  public func definition() -> ModuleDefinition {
    Name("AppetiseShopper")

    // The SDK is @MainActor, so each call runs as a main-actor async function.
    AsyncFunction("configure") { @MainActor (record: ConfigurationRecord) async in
      var configuration = AppetiseConfiguration(
        partner: record.partner,
        countryCode: record.countryCode,
        apiBase: record.apiBase,
        debug: record.debug,
        framework: "react-native"
      )
      if let hostedPage = record.hostedPage { configuration.hostedPage = hostedPage }
      Appetise.configure(configuration)
    }

    AsyncFunction("preload") { @MainActor () async in
      Appetise.preload()
    }

    AsyncFunction("open") { @MainActor (raw: [String]) async in
      Appetise.open(raw.map { .raw($0) })
    }
  }
}
