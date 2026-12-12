require 'json'

package = JSON.parse(File.read(File.join(__dir__, '..', 'package.json')))
repository = package['repository']['url'].delete_prefix('git+')

Pod::Spec.new do |s|
  # Not `AppetiseShopper`: that's the native SDK's Swift module, which this pod imports.
  s.name           = 'AppetiseShopperReactNative'
  s.version        = package['version']
  s.summary        = package['description']
  s.license        = package['license']
  s.author         = package['author']
  s.homepage       = package['homepage']
  s.platforms      = { :ios => '15.1' }
  s.swift_version  = '5.9'
  s.source         = { git: repository, tag: s.version.to_s }
  s.static_framework = true

  s.dependency 'ExpoModulesCore'

  # The native SDK is a Swift package only, so it comes in through React Native's SPM support, at
  # the same version as this module. APPETISE_SHOPPER_SDK_PATH points it at a local checkout instead,
  # as the example app does.
  unless defined?(spm_dependency)
    raise "#{s.name} needs React Native 0.75 or later, for Swift Package Manager dependencies."
  end
  local_sdk = ENV['APPETISE_SHOPPER_SDK_PATH']&.then { |path| File.expand_path(path) }
  if local_sdk && !File.exist?(File.join(local_sdk, 'Package.swift'))
    raise "#{s.name}: APPETISE_SHOPPER_SDK_PATH (#{local_sdk}) has no Package.swift."
  end
  spm_dependency(s,
    url: local_sdk || repository,
    requirement: { kind: 'exactVersion', version: s.version.to_s },
    products: ['AppetiseShopper']
  )

  s.pod_target_xcconfig = {
    'DEFINES_MODULE' => 'YES',
  }

  s.source_files = "**/*.swift"
end
