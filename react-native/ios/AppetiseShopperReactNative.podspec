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
  # the same version as this module.
  unless defined?(spm_dependency)
    raise "#{s.name} needs React Native 0.75 or later, for Swift Package Manager dependencies."
  end
  spm_dependency(s,
    url: repository,
    requirement: { kind: 'exactVersion', version: s.version.to_s },
    products: ['AppetiseShopper']
  )

  s.pod_target_xcconfig = {
    'DEFINES_MODULE' => 'YES',
  }

  s.source_files = "**/*.swift"
end
