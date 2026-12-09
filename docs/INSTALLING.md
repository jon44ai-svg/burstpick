# Installing BurstPick

## Which APK to install

BurstPick builds two different packages. They are **not** interchangeable.

| Build | Package id | Where |
|---|---|---|
| Debug | `com.burstpick.camera.debug` | CI artifact `app-debug-apk` on every push |
| Release | `com.burstpick.camera` | Signed APK on a `v*.*.*` tag |

The `.debug` suffix is deliberate: it lets a debug build sit beside a release
build on the same phone without clobbering it. The cost is that the two are
different applications to Android, so:

- **debug → debug** is a normal update, no uninstall needed (this is what was
  broken and is now fixed — `versionCode` rises with every commit)
- **debug ↔ release** is always an uninstall first, because the package id
  differs. This is unavoidable and correct; it is not a bug.

If you only ever install the CI debug artifact, you will always update in place.

## Installing the CI artifact

1. Open the workflow run, download the `app-debug-apk` artifact.
2. **Unzip it.** GitHub wraps artifacts in a ZIP; the file inside is
   `app-debug.apk`. Installing the ZIP itself fails with "problem parsing the
   package".
3. Install that APK.

## Checking what you have

```bash
aapt2 dump badging app-debug.apk | grep -E "^package:"
# package: name='com.burstpick.camera.debug' versionCode='18' versionName='0.1.0-dev.18'
```

If `versionCode` does not increase between two CI builds, that is a bug — report
it rather than uninstalling, because a stuck version code is what caused the
original problem.

## Requirements

- Android 12 (API 31) or newer — `minSdk` is 31.
- A camera. The app declares `android.hardware.camera.any` as optional so it
  installs on devices without one, but there is nothing to photograph.
- Camera permission granted on first launch. If it is refused permanently, the
  app offers a button into system settings rather than re-prompting forever.
