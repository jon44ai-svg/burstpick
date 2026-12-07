# CI / CD

Two GitHub Actions workflows live in `.github/workflows/`:

| Workflow | Trigger | What it does |
|---|---|---|
| `ci.yml` | push to `main`, any PR, manual | lint → unit tests → debug APK, uploads all three reports |
| `release.yml` | tag `v*.*.*`, manual | requires signing secrets, then builds a signed release APK |

## Why the Android SDK is installed explicitly

The `ubuntu-latest` runner image does **not** carry an Android SDK platform for
API 37, so `android-actions/setup-android` installs
`platforms;android-37.2`, `build-tools;36.0.0` and `platform-tools`. Without
that step `:app:assembleDebug` fails during resource linking. The API level is
pinned once in the workflow `env:` block and must stay in sync with
`compileSdk` / `compileSdkMinor` in `app/build.gradle.kts`.

`local.properties` is written from `$ANDROID_HOME` in CI. Locally the same file
points at a developer's own SDK and is git-ignored.

## Toolchain

CI installs Java 25 LTS, Gradle 9.9.3 and Kotlin 2.5.0 through
`jdx/mise-action`, reading `mise.toml`. That is the same trio the project was
verified against locally, so a green local `mise run ci` predicts a green
runner.

## Release signing

`release.yml` refuses to run if any of these repository secrets are missing, so
it can never quietly publish an unsigned artifact to a release:

| Secret | Meaning |
|---|---|
| `KEYSTORE_BASE64` | `base64 -w0 release.keystore` |
| `KEYSTORE_PASSWORD` | the keystore's store password |
| `KEY_ALIAS` | the signing key alias |
| `KEY_PASSWORD` | the key's password |

`app/build.gradle.kts` reads the keystore from `BURSTPICK_KEYSTORE_PATH` and
friends; when those environment variables are absent the release variant still
assembles, merely unsigned, so contributors can build without keys. That keeps
`assembleRelease` usable locally without weakening the release path — the
workflow is what enforces signing, not the Gradle script.

## Adding the secrets

1. `base64 -w0 release.keystore > keystore.b64` (on the machine that holds the key)
2. Repository → **Settings → Secrets and variables → Actions → New repository secret**
3. Add the four secrets from the table above.
4. `git tag v0.1.0 && git push origin v0.1.0` to cut a release.

## Local equivalent

```bash
mise install          # one-time toolchain install
mise run lint         # android lint, warnings as errors
mise run test         # JVM unit tests
mise run build        # debug APK
mise run release      # release APK (unsigned without keystore env vars)
mise run ci           # lint + test + build, exactly what the runner does
```
