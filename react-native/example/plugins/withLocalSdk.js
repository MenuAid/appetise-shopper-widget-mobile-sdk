// Builds the example against this repo's native SDKs rather than the published release, so a
// change to a native API shows up here before it ships. Survives `expo prebuild`.
const {
  withGradleProperties,
  withPodfile,
  withProjectBuildGradle,
  withSettingsGradle,
} = require('expo/config-plugins');

const LOCAL_VERSION = '0.0.0-local';
const podfileLine = "ENV['APPETISE_SHOPPER_SDK_PATH'] = File.expand_path('../../..', __dir__)";
const mavenLocal = "    mavenLocal { content { includeGroup 'io.appetise' } }";
// The SDK builds with its own Gradle and AGP, so it's published to Maven Local rather than
// included in this build. Runs on every Gradle invocation; Gradle's up-to-date checks keep it quick.
const publishSdk = `
// withLocalSdk: publish this repo's SDK to Maven Local before the build resolves it.
providers.exec {
  workingDir(new File(rootDir, '../../../android'))
  def gradlew = System.getProperty('os.name').toLowerCase().contains('windows') ? 'gradlew.bat' : './gradlew'
  commandLine(gradlew, ':sdk:publishToMavenLocal', '-PVERSION_NAME=${LOCAL_VERSION}', '-q')
}.result.get()
`;

module.exports = function withLocalSdk(config) {
  config = withPodfile(config, (config) => {
    if (!config.modResults.contents.includes(podfileLine)) {
      config.modResults.contents = `${podfileLine}\n${config.modResults.contents}`;
    }
    return config;
  });

  config = withSettingsGradle(config, (config) => {
    if (!config.modResults.contents.includes('withLocalSdk:')) {
      config.modResults.contents += publishSdk;
    }
    return config;
  });

  config = withProjectBuildGradle(config, (config) => {
    const contents = config.modResults.contents;
    if (!contents.includes(mavenLocal)) {
      config.modResults.contents = contents.replace(
        /allprojects\s*\{\s*repositories\s*\{[^\S\n]*\r?\n/,
        (match) => `${match}${mavenLocal}\n`
      );
      if (!config.modResults.contents.includes(mavenLocal)) {
        throw new Error('withLocalSdk: no allprojects.repositories block found in android/build.gradle');
      }
    }
    return config;
  });

  return withGradleProperties(config, (config) => {
    config.modResults = config.modResults.filter((p) => p.key !== 'appetiseShopperSdkVersion');
    config.modResults.push({ type: 'property', key: 'appetiseShopperSdkVersion', value: LOCAL_VERSION });
    return config;
  });
};
