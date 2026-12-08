# BurstPick

Android burst-camera app: capture 5, 10 or 15 frames, score each on-device for
sharpness, exposure, framing and face quality, review them ranked, and keep the
best into `Pictures/BurstPick/`.

Kotlin · Jetpack Compose · CameraX · ML Kit · kotlinx.serialization · DataStore.

## Status

| Milestone | State |
|---|---|
| M0 project skeleton | ✅ builds, lint-clean |
| M1 camera core | ⚠️ controls + capability logic done and tested; live preview binding needs a device |
| M2 gallery & viewer | ⚠️ ordering, paging, repository done; thumbnails need a device |
| M3 burst engine | ✅ state machine + directory lifetime tested; frame writing needs a device |
| M4 analysis | ✅ metrics, ranking, `score.json` codec tested; ML Kit pass needs a device |
| M5 review UI | ⚠️ selection logic tested, grid renders; thumbnails need a device |
| M6 dev mode | ✅ settings codec, clamping, import/export tested; screen compiles |
| M7 hardening | ⏳ needs physical devices |

`⚠️` means the logic is unit-tested but the Android-dependent half cannot be
verified on a host without KVM or a camera. Nothing is claimed as working that
was not executed.

## Build

```bash
mise install      # Java 25 LTS, Gradle 9.9.3, Kotlin 2.5.0
mise run build    # debug APK
mise run test     # JVM unit tests
mise run lint     # Android lint, warnings are errors
mise run ci       # all three, what CI runs
```

Requires an Android SDK with `platforms;android-37.2` and `build-tools;36.0.0`;
point `local.properties`' `sdk.dir` at it.

## Architecture

```
data/         settings, MediaStore, gallery queries, save planning
camera/       CameraX binding, burst state machine + engine, capability logic
analysis/     sharpness/exposure/framing metrics, face reader, scorer, score.json
review/       keep/discard selection state
ui/           camera, gallery, review, dev settings screens + app shell
navigation/   typed destinations
```

Everything that can be pure is pure: scoring math, ranking, settings codec,
burst transitions, paging and navigation all run as plain JVM unit tests with no
device. The Android-dependent halves are thin adapters over those.

See `docs/plan.md` for the full specification and milestone exit criteria.
