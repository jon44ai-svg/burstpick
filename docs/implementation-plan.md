# BurstPick — implementation plan: missing features & fixes

**Status:** proposed, awaiting approval
**Base:** `feat/ui-polish` @ `d6fdde4` (CI green, 157 tests, lint clean)
**Supersedes:** the M0–M7 roadmap in `docs/plan.md` for everything after M7
**Evidence:** `docs/camera-landscape-research.md` (32 repos: 12 apps, 20 libraries)

---

## 1. What this plan is built on

Every claim below was checked against source or an API reference in this repo or
a cloned reference app, not recalled. The facts that shape the milestones:

| Fact | Verified how | Consequence |
|---|---|---|
| `versionCode = 1` hard-coded | `app/build.gradle.kts:16` | Every install is a "downgrade" → `INSTALL_FAILED_VERSION_DOWNGRADE` |
| `debug { applicationIdSuffix = ".debug" }` | `app/build.gradle.kts:40` | Debug and release are different packages; switching is an uninstall |
| `setZoomRatio` only | `BurstCameraController.kt:194-197` | Zoom is a digital crop; never changes sensor |
| No `ScaleGestureDetector` in camera UI | grep across `app/src` | No pinch at all |
| `CameraControls.kt` is unreferenced | grep: 0 call sites | A zoom slider was written and orphaned |
| `SliderState` re-created via `remember(value)` | `SettingsScreen.kt:77` | State rebuilds mid-gesture → "slider fights my finger" |
| Gallery queries all of `MediaStore.Images` | `GalleryRepository.kt:30`, `selection = null` | App shows every photo on the device |
| Cache deleted after save | `BurstPickApp.kt` `onSave` → `deleteRecursively()` | Finished bursts are unreachable afterwards |
| `ShutterButton` has no animation | `CameraChrome.kt:147` | No capture feedback |
| Flash icon has no handler | `CameraScreen.kt` renders `FlashOffIcon` with no `FLASH_MODE` | Dead control |
| No `AF_TRIGGER` | grep | Tap-to-focus does nothing |
| **`camera-compose` 1.7.0 exists** | POM fetched, HTTP 200; AAR inspected | `CameraXViewfinder` ships pinch-zoom, tap-to-focus, screen flash |
| **`CameraSelector.Builder.setLensCategory(int)` exists in 1.7.0** | `javap` on `camera-core-1.7.0.aar` | Real lens selection is first-party API, not raw camera2 |

### 1.1 A correction to my own earlier research

My first analysis said physical lens switching needed raw Camera2 interop
(`setPhysicalCameraId` via a deprecated `Extender`). **That was wrong for this
version.** `camera-core:1.7.0` exposes:

```
CameraSelector.Builder.setLensCategory(int)
CameraSelector.LENS_CATEGORY_ULTRA_WIDE   = 0
CameraSelector.LENS_CATEGORY_DEFAULT      = 1
CameraSelector.LENS_CATEGORY_TELEPHOTO    = 2
CameraSelector.LENS_CATEGORY_WIDEST_FOV   = 3
CameraSelector.LENS_CATEGORY_NARROWEST_FOV= 4
```

Verified by decompiling the AAR with `javap -constants`. So multi-lens zoom is a
supported CameraX feature here, which moves it from "large risky change" to
"medium, well-supported change". The plan reflects that.

Likewise `androidx.camera:camera-compose:1.7.0` provides `CameraXViewfinder`
with `isPinchToZoomEnabled`, `isTapToFocusEnabled` and `onScreenFlashReady`
parameters — verified against the API reference and the AAR's class list
(`passthroughMeteringPointFactory`, `screenFlash$1$1`). Three of the missing
features are one migration.

---

## 2. Architectural decisions

### D1. Migrate the preview to `CameraXViewfinder` (camera-compose)

**Decision:** replace `AndroidView { PreviewView }` with `CameraXViewfinder`.

**Why:** it delivers pinch-to-zoom (`isPinchToZoomEnabled` +
`onZoomRatioChanged`), tap-to-focus (`isTapToFocusEnabled` + `onTapToFocus`) and
selfie screen flash (`onScreenFlashReady`) as first-party behaviour, instead of
three hand-rolled implementations. It is also Google's documented recommendation
for Compose preview.

**Scope of risk:** only the *preview* path changes. `ImageCapture` binding and
`captureFrame` are untouched, so the burst engine, analysis and save path are
unchanged. This is the single most load-bearing decision in the plan.

**Fallback:** if `camera-compose` conflicts with Compose BOM 2026.12.00, fall
back to `ScaleGestureDetector` over the existing `AndroidView` (the GrapheneOS
pattern, ~12 lines) and keep tap-to-focus manual. Recorded so this is a decision
with an exit, not a bet.

**Outcome (M9, taken):** the conflict is real and the fallback was used.
`camera-compose:1.7.0` declares `androidx.compose.ui:ui:1.11.2` while this
project's BOM pins 1.13.1 — a two-minor gap that Gradle would resolve upward and
that could not be validated without a device. Pinch was implemented with
`detectTransformGestures` on the existing `AndroidView` instead, and the rebind
logic stayed in the controller where it is unit-testable.

The separate finding that made this cheap: **lens selection never needed
`camera-compose` at all.** So the migration would only have bought the gesture
plumbing, not the lens switching, which was the larger half of the work.
Tap-to-focus (M10) remains open and will use `CameraControl.startFocusAndMetering`
directly rather than adopting `camera-compose` for one feature.

### D1a. Correction: `setLensCategory` is not usable from an app

The section above originally claimed lens selection was first-party
`CameraSelector.Builder.setLensCategory`. **That was wrong**, and CI caught it:

```
Builder.setLensCategory can only be called from within the same library group
```

Decompiling `camera-core-1.7.0.aar` shows the method is annotated
`@RestrictTo(LIBRARY_GROUP)` — it exists and is public in the bytecode sense, but
AndroidX lint forbids an app module from calling it. `javap` listing a method does
**not** mean the method is supported API; the annotation has to be read too. That
was the mistake, made twice: first believing raw camera2 interop was required,
then believing a library-only method was public.

The supported path, verified the same way (`javap -v`, annotation inspected, no
`@RestrictTo`):

- `CameraSelector.Builder.setPhysicalCameraId(String)` — public
- `Camera2CameraInfo.from(cameraInfo).cameraId` — public
- `CameraManager.getCameraCharacteristics(id).physicalCameraIds` — platform API
- `CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS` — platform API

So a lens is identified by **its own focal length**, not by a vendor category
label. `LensResolution.classify` picks the main sensor as the focal length nearest
the median, and everything shorter is ultra-wide, longer is telephoto.

**Rule this establishes for the rest of the plan:** before writing third-party code
against an AndroidX API, check the `@RestrictTo` annotation, not just the method
signature.

### D2. Zoom is delta-based through one clamp point

Adopt OpenCamera's shape: every input (pinch, chips, slider, volume key) calls
one `applyZoomDelta(delta)` that clamps once. Relative mutation cannot jump when
a gesture hands over from one source to another.

### D3. Lens-aware zoom ladder

Enumerate available lens categories; build a zoom ladder `[0.5, 1, 2, 5]` clipped
to what the device reports; crossing a ladder step rebinds with the corresponding
`setLensCategory`. Digital `setZoomRatio` handles values *between* steps. This is
what makes "5x" use the telephoto instead of cropping the wide.

### D4. The app owns an explicit photo index, not a MediaStore query

Today the gallery lists everything. Replace with an in-app index (Room or a
DataStore-backed list of MediaStore ids the app wrote). The gallery reads the
index; a "See all photos" action deep-links to the system gallery. This is
required anyway for milestone 8 (bursts must survive cache deletion).

### D5. Video stays out

You said "don't show video button", and this app has no encoder. 8/12 reference
apps record video; that does not make it this product. Explicitly out of scope.

---

## 3. Milestones

Effort in focused developer-days. Each milestone ends CI-green and is its own
branch/PR, merged only with green lint + tests + APK.

### M8 — Installable, updatable, releasable (1d)

**Fixes:** "updating the app requires me to uninstall it first".

| Task | Commit |
|---|---|
| Derive `versionCode` from CI run number, `versionName` from git tag; local builds use a timestamp offset | `build: derive versionCode from CI, stop hard-coding 1` |
| Keep the `.debug` suffix but publish a single install channel so debug↔debug updates work | `build: document and enforce the debug install channel` |
| Add `CHANGELOG.md` + release checklist | `docs: add changelog and release checklist` |

**Acceptance:** two consecutive CI debug APKs install over each other without
uninstall; `versionCode` strictly increases between runs; `apksigner verify`
passes; release workflow produces a signed APK when secrets exist.

**Risk:** a CI-derived `versionCode` that resets on workflow re-run would
reintroduce downgrades — offset by run *id*, not run *number*.

**This is first** because it blocks every other milestone: you cannot evaluate a
fix you cannot install over the previous build.

---

### M9 — Zoom system rework (3d) — covers features #2, #3, #4, #7

**Fixes:** no pinch, shallow zoom UI, zoom never changes lens, sliders fight the
finger.

| Task | Commit |
|---|---|
| Migrate preview to `CameraXViewfinder` (D1); wire `isPinchToZoomEnabled` + `onZoomRatioChanged` through `applyZoomDelta` | `feat(camera): pinch-to-zoom via CameraXViewfinder` |
| Add `ZoomLadder`: enumerate `setLensCategory` members, clip ladder, rebind on step crossing | `feat(camera): select physical lenses across the zoom ladder` |
| Replace the chip-only pill with chips + continuous slider + sub-1x steps | `feat(camera): continuous zoom slider with lens ticks` |
| Fix `SliderState` in `SettingsScreen` — `remember { }` once, update `value` | `fix(settings): keep slider state stable while dragging` |
| Delete the orphaned `CameraControls.kt` | `chore: remove dead camera controls file` |

**Acceptance:** pinch zooms smoothly with no jump; 0.5×/1×/2×/5× (as supported)
visibly switch lenses — verified by `CameraInfo.getCameraSelector()` changing and
by image FOV difference; the slider tracks the finger without stutter; zoom state
survives rotation.

**Risk:** OEMs report inconsistent lens categories; a device may advertise
`TELEPHOTO` with no tele sensor. Ladder must degrade to digital-only rather than
crash. Test with the emulator's single camera (all ladder steps collapse to 1×).

---

### M10 — Camera chrome: flash, focus, timer, level (2d) — features #9, #10, #11, #18

| Task | Commit |
|---|---|
| Real flash control: `FLASH_MODE_OFF/ON/AUTO` + torch, tri-state icon | `feat(camera): working flash modes and torch` |
| Tap-to-focus via `isTapToFocusEnabled` + focus ring | `feat(camera): tap-to-focus with visual confirmation` |
| Self-timer 3s/10s with countdown overlay | `feat(camera): self-timer with countdown` |
| Level indicator from `TYPE_ROTATION_VECTOR` | `feat(camera): horizon level indicator` |

**Acceptance:** flash actually fires (verified via `CaptureResult.FLASH_STATE`);
tapping shows a ring and the frame is sharper at that point; timer delays capture
and shows a countdown; level turns amber within 1° of horizon.

**Risk:** `TYPE_ROTATION_VECTOR` missing on some devices → hide the indicator
rather than show a stuck level.

---

### M11 — Capture feedback (1d) — feature #1

| Task | Commit |
|---|---|
| Animate the shutter: scale/alpha pulse + haptic + system shutter sound | `feat(camera): shutter animation and capture feedback` |
| Per-frame progress ring showing n/N during a burst | `feat(camera): per-frame burst progress ring` |
| Screen flash for front-camera capture | `feat(camera): screen flash for selfies` |

**Acceptance:** tap produces visible + tactile feedback within one frame; the ring
advances once per captured frame; front capture at night is visibly lit.

**Why separate from M10:** this is polish that every reference app has (7/12), but
it depends on nothing else — a good "quick win" PR while M9 is in review.

---

### M12 — App roll, burst persistence, real gallery (3d) — features #5, #8

**Fixes:** "camera gallery should be separated", "I don't see other frames".

| Task | Commit |
|---|---|
| In-app photo index (D4); gallery reads only BurstPick's own output | `feat(gallery): show only this app's photos` |
| Persist burst manifest (`score.json` + paths) in app storage instead of relying on cacheDir | `feat(review): keep burst metadata after save` |
| Burst history screen: reopen a previous burst's ranked frames | `feat(review): browsable burst history` |
| "All photos" deep link to the system gallery | `feat(gallery): open system gallery from the app` |
| Cleanup policy: evict cache above a size cap, never the manifest | `feat(review): bounded cache with manifest retention` |

**Acceptance:** gallery shows only BurstPick photos; a burst saved yesterday is
fully reviewable today after a reboot and a cache wipe; uninstalling removes the
index (no orphan rows); the system-gallery link opens the right collection.

**Risk:** index drift if files are deleted outside the app — reconcile on
`MediaStore` query at startup, drop rows whose id no longer resolves.

---

### M13 — Photo pipeline quality (3d) — features #12, #16, #17

| Task | Commit |
|---|---|
| Exposure compensation slider (−2..+2 EV) with live preview | `feat(camera): exposure compensation` |
| HDR mode toggle, gated on `hdrSupported` and visibly disabled otherwise | `feat(camera): HDR toggle` |
| Geotagging: EXIF GPS when location permission granted | `feat(camera): write GPS to EXIF when permitted` |
| `ACCESS_FINE_LOCATION` permission + rationale + graceful denial | `feat(permissions): optional location for geotagging` |

**Acceptance:** EV changes visibly darken/brighten the captured frame; HDR is
disabled (not silently inert) on unsupported devices; saved JPEG contains GPS
tags when granted and none when denied; no crash when location is off.

---

### M14 — Manual & pro controls (3d) — feature #20

| Task | Commit |
|---|---|
| Manual focus slider (`LENS_FOCUS_DISTANCE`) with focus-peaking overlay | `feat(camera): manual focus with peaking` |
| Manual ISO + shutter speed | `feat(camera): manual ISO and shutter speed` |
| White balance presets | `feat(camera): white balance presets` |
| Histogram overlay | `feat(camera): live histogram` |

**Acceptance:** manual mode locks focus/ISO where set and reports the achieved
values in EXIF; peaking highlights in-focus edges; histogram updates at ≥15 Hz.

**Risk:** manual control requires `TEMPLATE_MANUAL` capture requests, which means
`Camera2Interop` capture-request options on `ImageCapture` — the one place this
plan does need raw camera2 interop. Budgeted accordingly.

---

### M15 — Computation & extras (4d) — features #6, #19, #21

| Task | Commit |
|---|---|
| Night mode: multi-frame merge of the burst we already capture | `feat(capture): night mode via multi-frame merge` |
| Portrait depth blur (where `DEPTH` is available) | `feat(capture): portrait mode with depth` |
| Panorama: guided sweep with incremental stitch | `feat(capture): panorama sweep` |
| Timelapse + slow-motion | `feat(capture): timelapse and slow motion` |
| Share sheet + watermark toggle | `feat(gallery): share and watermark` |

**Acceptance:** night capture is visibly less noisy than single-frame at equal
exposure; portrait blurs background only where a depth map exists (else disabled);
panorama produces a stitch without a visible seam at 3 frames; share opens the
system sheet with the correct MIME type.

**Why last:** these are the largest, least certain, and least load-bearing. Night
mode in particular reuses M3's burst engine, so it should land after the engine
has been exercised on a device.

---

## 4. Sequencing

```
M8 (install/update)  ──┬─→ M9 (zoom)  ──→ M10 (chrome) ──→ M11 (feedback)
                       └─→ M12 (roll/persistence) ──→ M13 (pipeline) ──→ M14 (manual) ──→ M15 (compute)
```

M8 gates everything: without in-place install, no fix can be evaluated.
M9 and M12 are independent of each other and can be developed in parallel.
M14 depends on nothing but M8, and could be pulled earlier if manual controls
matter more than persistence to you.
M15 depends on M9 (lens ladder), M12 (persistence) and M13 (exposure).

## 5. Cross-cutting requirements

- **Testing:** logic that can run on the JVM (zoom ladder maths, version code
  derivation, index reconciliation, EXIF tag assembly) ships with unit tests in
  the same commit. Camera-bound behaviour gets `androidTest` where feasible and
  an explicit "device-unverified" note otherwise.
- **Lint:** remains `warningsAsErrors`. New dependencies are checked for
  `NewerVersionAvailable` *before* the PR — that failure cost a CI cycle on Coil.
- **Commits:** one logical change each, conventional commits, `docs/plan.md`
  milestone reference in the body.
- **Docs:** `CHANGELOG.md` per milestone; `docs/plan.md` milestone table updated.
- **CI:** the only gate. Local builds on a 1 vCPU box produce ambiguous failures.

## 6. Explicitly out of scope

| Item | Why |
|---|---|
| Video recording | You said no video button; no encoder exists |
| RAW/DNG capture | 3/12 apps; needs `DngCreator` and a second save path |
| Cloud sync | No backend, no account system |
| Motion photo | 1/12 apps; needs embedded MP4 inside JPEG |
| QR/barcode scan | 6/12 apps but orthogonal to a burst camera; GrapheneOS precedent exists if wanted later |
| Focus peaking styling | Ships in M14 as a functional overlay, not a design system |

## 7. What this plan cannot promise

No device and no KVM on the build host. Everything above is verifiable by
compile, lint, unit tests and APK inspection — **not** by running the camera.
Pinch feel, shutter responsiveness, lens-switch latency, night-mode quality and
true fps all require hardware. Each milestone's acceptance criteria names what a
device test must confirm; none of them can be signed off from this machine.

## 8. Effort summary

| Milestone | Days | Features closed |
|---|---|---|
| M8 install/update | 1 | update bug |
| M9 zoom | 3 | #2 pinch, #3 slider, #4 lenses, #7 slider state |
| M10 chrome | 2 | #9 flash, #10 focus, #11 timer, #18 level |
| M11 feedback | 1 | #1 shutter animation |
| M12 roll/persistence | 3 | #5 gallery split, #8 burst history |
| M13 pipeline | 3 | #12 EV, #16 HDR, #17 GPS |
| M14 manual | 3 | #20 focus/ISO/WB |
| M15 compute | 4 | #6 night, #19 selfie flash, #21 bokeh |
| **Total** | **20** | |

That closes 18 of the 20 ranked gaps plus the install bug. The two not scheduled
are QR scan and panorama-as-a-first-class-mode, both listed in §6.
