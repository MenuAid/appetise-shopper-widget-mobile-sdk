# Releasing

First make sure `AppetiseVersion.current` in `ios/Sources/AppetiseShopper/Bridge.swift` is the
version you're about to tag, exactly, including any pre-release suffix such as `0.3.0-rc.1`. If it
isn't, change it and merge that first. Swift Package Manager ships the tagged source, so iOS reports
whatever it says. Android takes its version from the tag. If the tag doesn't match, the Release
workflow publishes nothing for Android or React Native. SPM can still see the tag, so release the
next version rather than moving it.

Then push a version tag (`0.1.0`, no `v`) on `main`. That releases every SDK at once:

- **iOS:** nothing to build. Swift Package Manager resolves the tag straight from this repo.
- **Android:** once a reviewer approves the `release` environment, the Release workflow tests the
  library, publishes `io.appetise:shopper:<tag>` to Maven Central, and creates the GitHub release.
- **React Native:** after the Maven Central upload, the same approval publishes
  `@menuaid/appetise-shopper-react-native@<tag>` to GitHub Packages. The module depends on both
  native SDKs at that version, so nothing else needs bumping. Maven Central can take a while to
  serve a new version, so Android builds of the module may not resolve straight away. If this
  step fails, re-run just the failed job.

```bash
git tag 0.1.0 && git push origin 0.1.0
```

A version on Maven Central can never be replaced or deleted, so a broken release means a new
version. Check CI is green on the commit first.

## Credentials

The Central Portal login, the user token and the signing key are in the team password manager.

## One-time setup

The Release workflow fails at its first step until these are done.

1. **Central Portal account.** Sign up at https://central.sonatype.com with a shared Appetise
   login, not a personal one.
2. **Namespace.** Under Namespaces, add `io.appetise`. Verify it with the DNS TXT record the portal
   gives you on `appetise.io`.
3. **User token.** Under Account › Generate User Token. Its username and password are the
   `MAVEN_CENTRAL_USERNAME` and `MAVEN_CENTRAL_PASSWORD` secrets.
4. **Signing key.** Maven Central only accepts signed artifacts.
   ```bash
   gpg --full-generate-key                    # RSA 4096, a passphrase, no expiry or a long one
   gpg --list-secret-keys --keyid-format LONG    # the 16-character ID after rsa4096/
   gpg --keyserver keyserver.ubuntu.com --send-keys <KEY_ID>
   gpg --export-secret-keys --armor <KEY_ID>  # the SIGNING_KEY secret, including the BEGIN/END lines
   ```
   Keep the key and passphrase in the team password manager. Losing them means a new key.
5. **Release environment.** In Settings › Environments, create `release`:
   - **Required reviewers:** one or two people who must approve each publish.
   - **Deployment branches and tags:** selected tags only, matching `*.*.*`.
   - **Environment secrets:**

     | Secret | Value |
     | --- | --- |
     | `MAVEN_CENTRAL_USERNAME` | User token username |
     | `MAVEN_CENTRAL_PASSWORD` | User token password |
     | `SIGNING_KEY` | The armored private key |
     | `SIGNING_KEY_PASSWORD` | Its passphrase |

   Put them here, not under repository secrets, so only an approved release job can read them.
6. **Tag ruleset.** In Settings › Rules › Rulesets, add a tag ruleset targeting `*.*.*` that
   restricts creation, update and deletion to admins. A Swift version is its tag, so moving or
   deleting one breaks every app pinned to it.
7. **Repository settings.**
   - Settings › Actions › General: keep "Require approval for all outside collaborators" (or
     first-time contributors) for fork pull request workflows.
   - Settings › Code security: turn on private vulnerability reporting.

## Trying a release locally

`cd android && ./gradlew :sdk:publishToMavenLocal -PVERSION_NAME=0.0.0-local` builds the artifacts
into `~/.m2` without signing or uploading.

`cd react-native && npm pack --dry-run` lists what the React Native package would contain.

## Checking a release

Once a version is on Maven Central, run the Android example against it rather than the local
module: `cd android && ./gradlew :example:installDebug -PsdkVersion=0.1.0`.
