# Contributing

The SDKs are thin native hosts around a page Appetise serves, which runs the web widget and talks
to the app over a versioned JSON bridge. The bridge's schema is published next to that page as
`m/v1/bridge-protocol.v1.schema.json`.

`AppetiseConfiguration`'s `hostedPage` and `apiBase` point the SDK at another page and API, for
development; partners never set them.

## Tests

- Android: `cd android && ./gradlew :sdk:testDebugUnitTest`.
- iOS: CI builds the package through the root `Package.swift`:
  `xcodebuild -scheme AppetiseShopper -destination 'generic/platform=iOS Simulator' build`. This
  needs the iOS platform matching the installed Xcode. Run the unit tests on a simulator:
  `xcodebuild test -scheme AppetiseShopper -destination 'platform=iOS Simulator,name=iPhone 17'`.

## Examples

`ios/Example` and `android/example` are a recipe screen with a Shop button shown only once the
widget is ready. `ios/Example/run-simulator.sh` builds and runs the iOS one on a booted simulator
without an Xcode project; `cd android && ./gradlew :example:installDebug` installs the Android
one. Both take `hostedPage` and `apiBase` overrides to run against a development server.

## Security

Report vulnerabilities privately through this repository's Security tab, not in a public issue.
