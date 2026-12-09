# UI polish pass — plan

**Branch:** `feat/ui-polish`
**Base:** `feat/m0-project-skeleton` @ `f7071f4`
**Scope:** six items requested by the user, plus the two defects found while
verifying the premises.

> **Deviation from the obvious base:** there is no local `main` branch in this
> clone (only `origin/main`, which predates all the camera work). Branching from
> `origin/main` would discard every screen this pass touches, so the branch is
> stacked on `feat/m0-project-skeleton`. Both branches must be merged in order.

---

## Verified premises

Checked against the live tree before planning, not assumed:

| Premise | Verified how | Result |
|---|---|---|
| Codegraph index exists | `.codegraph/` present, `codegraph init` | 61 files, 1,119 nodes, 2,011 edges |
| `CAMERA` is declared but never requested | `grep -rn "requestPermission\|checkSelfPermission\|rememberLauncherForActivityResult"` | **No match** — the premise for task 1 |
| Manifest declares `CAMERA`, `READ_MEDIA_IMAGES`, `READ_MEDIA_VISUAL_USER_SELECTED` | read `AndroidManifest.xml` | all present, no `READ_EXTERNAL_STORAGE` for <33 gallery |
| `ModeBar` accepts arbitrary labels | read `CameraChrome.kt:247` | `(modes, selected, onSelect, modifier, enabledModes)` |
| `captureFrame` writes a real JPEG to disk | read `BurstCameraController.kt:155-190` | yes — `takePicture(OutputFileOptions)` then decode |
| `MediaStoreRepo.save(source, displayName)` exists | codegraph + read | yes, `MediaStoreRepo.kt:25` |
| `MediaNaming.savedFileName(batchId, index)` exists | read `MediaNaming.kt:66` | yes |
| Coil 3.4.0 resolvable | `curl` the `.pom` from `repo1.maven.org` | HTTP 200 |
| Disk headroom | `df -h` | 3.0 G free of 29 G (90 % used) |
| Gradle cache location | `ls /opt/data/.gradle` | `/opt/data/.gradle`, 1.5 G |

## Why the previous build failed

`BUILD FAILED in 20s` with `java.io.IOException: No space left on device` — not a
code error. The disk was at 100 % during that run and recovered to 90 % once
Gradle released its working set. **Implication:** every build in this plan runs
one at a time, and `app/build` is deleted between runs once the artifact is
verified. A full gate needs ~1.2 G of headroom.

---

## Tasks

### Task 1 — Request CAMERA at runtime (defect)

**Problem:** the manifest declares `CAMERA`, but nothing ever asks for it. On a
fresh install the preview never binds and the user sees a black screen with no
prompt and no explanation. This is the app's most serious defect.

**Implementation:** `ui/camera/CameraPermission.kt`

- `CameraPermissionGate(modifier, content)` — wraps the camera screen.
  - Checks `ContextCompat.checkSelfPermission` at composition.
  - Launches `RequestPermission` once via `LaunchedEffect`, guarded by `asked`
    so rotation does not re-nag.
  - On denial, distinguishes "can ask again" from permanent denial using
    `shouldShowRequestPermissionRationale`; permanent denial routes to
    `ACTION_APPLICATION_DETAILS_SETTINGS` rather than looping the prompt.
  - Renders an explanatory card with an "Allow camera" / "Open settings" button.

**Acceptance:** `grep -c "RequestPermission"` ≥ 1 in main sources; the camera
screen body is unreachable without the gate; a denied state renders text, never a
blank frame.

### Task 2 — Separate, softer gallery permission

**Problem:** `READ_MEDIA_IMAGES` is declared; the gallery queries MediaStore with
no check, so a refusal yields an empty grid that looks like data loss.

**Implementation:** `rememberGalleryPermission()` in the same file, returning
`(granted, request)`. Uses `READ_MEDIA_IMAGES` on API 33+ and
`READ_EXTERNAL_STORAGE` below. `BurstPickApp` shows `GalleryNeedsAccess` instead
of the grid when refused.

**Acceptance:** refusing photo access leaves the camera fully functional;
the gallery shows an explicit request affordance, not an empty grid.

**Note:** `android.permission.READ_EXTERNAL_STORAGE` must be added to the
manifest with `android:maxSdkVersion="32"` — it is currently missing and the
below-33 branch of the API check would request an undeclared permission, which
the system denies instantly.

### Task 3 — Drop VIDEO, add PHOTO

**Problem:** the mode bar lists `PHOTO / BURST / VIDEO` with only `BURST`
enabled — two inert tabs, one of which advertises a recorder that does not exist.

**Implementation:** `enum class CaptureMode { Photo("PHOTO"), Burst("BURST") }`,
`rememberSaveable`-backed selection. PHOTO captures one frame through the same
`captureFrame`, saves it immediately via `MediaStoreRepo.save`, deletes the cache
file, and shows a toast. No review step — a single frame has nothing to rank
against.

**Acceptance:** three mode tabs gone, one remains `VIDEO`-free; PHOTO writes
exactly one MediaStore row; the shutter is disabled while either mode is busy.

### Task 4 — Grid toggle defaults off and survives rotation

**Problem:** already a toggle, but defaults **on**, which fights the clean
preview in the reference design; and its state is `remember`, so rotation resets
it.

**Implementation:** `rememberSaveable { mutableStateOf(false) }`; 32dp tap target
with a rounded hit area; amber tint when on.

**Acceptance:** first launch shows no grid; toggling survives rotation; tapping
the icon is the only way to change it.

### Task 5 — Adopt Coil for image loading

**Problem:** the hand-rolled `BitmapFactory` loader in `ui/components/LocalImage.kt`
re-decodes on every recomposition, has no cache, and does not cancel on scroll.

**Implementation:** add `io.coil-kt.coil3:coil-compose:3.4.0`; rewrite
`LocalImage`/`ContentImage` as thin `AsyncImage` wrappers keeping the existing
signatures so call sites do not churn. Drop the `maxPixels` parameter (Coil sizes
to the composable), remove it from the three call sites.

**Acceptance:** dependency resolves; the APK still assembles; no
`BitmapFactory` left in UI code.

### Task 6 — Verify, then commit atomically

One commit per task above, in order, each with its own verification. Then one
full gate: `testDebugUnitTest`, `assembleDebug`, `lintDebug`.

---

## Verification gates

| Gate | Command | Pass condition |
|---|---|---|
| Compile | `:app:compileDebugKotlin` | BUILD SUCCESSFUL |
| Unit tests | `:app:testDebugUnitTest` | 0 failures parsed from `test-results/*.xml` |
| Lint | `:app:lintDebug` | "No issues found", 0 SARIF results |
| APK | `:app:assembleDebug` | file exists, `apksigner verify` passes |
| Permission gate live | `grep -c RequestPermission` | ≥ 1 |
| No video mode | `grep -c '"VIDEO"'` in main sources | 0 |

Reported from real output only — a task is not done because the code was written.

## Risks

- **Disk.** 3.0 G free, a gate needs ~1.2 G. Run serially, clean `app/build`
  after capturing the APK size.
- **No device, no KVM.** The permission dialog, preview binding, capture, and
  MediaStore writes remain **compile-verified only**. This plan cannot prove the
  fix works; it can only prove the code asks for the permission.
- **Coil adds ~10 MB** to the APK — accepted deliberately by the user.
- **`rememberSaveable` on an enum** requires the type to be `Serializable` or
  handled by a `Saver`; an enum satisfies this, but if lint or runtime disagrees
  the fallback is storing the ordinal.

## Out of scope

Full-screen photo viewer, video recording, pinch-to-zoom gestures, share sheet.
