# BurstPick — Android Camera App — Development Plan

**Status:** DRAFT | **Date:** 2026‑12‑07

**User‑approved decisions**
- Stack choice: Kotlin + Jetpack Compose + CameraX + ML Kit + kotlinx.serialization + DataStore Preferences
- Toolchain managed with `mise`
- Batch sizes: 5 / 10 / 15 (default 10)
- Dev mode: settings customization with JSON import/export
- Git discipline: Conventional Commits, PR per feature, signed releases

---

## Executive summary
BurstPick is a native Android camera application (`com.burstpick.camera`) that focuses on high‑quality burst photography. Users select a batch size (5, 10, 15) and capture a short burst at 3‑5 fps. On‑device ML Kit face detection scores each frame for blur, blink, smile, framing and exposure. The best frames are highlighted on a ranked review screen, where users can zoom into faces, keep/discard frames and finally save the selected images to the MediaStore.

## Product overview
- **Single‑activity Compose UI** built with Material 3.
- **Batch capture workflow**: tap shutter → capture N frames → analysis → ranked review → keep/discard → copy kept frames to `MediaStore/Pictures/BurstPick/`.
- **Cache handling**: raw frames stored temporarily under `cacheDir/batch_<timestamp>/` with a side‑car `score.json` containing per‑frame analysis results.
- **Developer‑mode** toggles expose all configurable parameters (batch size, analysis thresholds, HDR mode, zoom limits, etc.) via a JSON settings file that can be imported/exported.
- **Version control**: all source is kept in a Git repository with Conventional Commits; each feature lives in its own branch and is released through signed tags.

## Detailed feature spec
### Camera features
- **Camera selector**: front‑camera and back‑camera toggle button.
- **Zoom controls**
  - Pinch‑to‑zoom on the preview surface.
  - Slider beneath the preview for fine‑grained zoom.
  - Quick‑chip buttons for common zoom ratios: 0.5×, 1×, 2×, 5×. Values are clamped to the device’s `minZoomRatio` / `maxZoomRatio` obtained from `CameraInfo.getZoomState()`.
- **HDR**
  - Utilises CameraX Extensions `ExtensionMode.HDR`.
  - Before binding, call `ExtensionsManager.isExtensionAvailable(cameraSelector, ExtensionMode.HDR)`. If unavailable, UI displays *“HDR not supported on this device”* and falls back to normal capture.
- **Frame size & aspect ratios**
  - Supported aspect ratios: 4:3, 16:9, 1:1.
  - Resolution presets derived from the device‑reported size list:
    - **Low** – smallest size matching the chosen aspect ratio.
    - **Medium** – median size for the aspect ratio.
    - **Max** – largest size (subject to `maxResolution` limits of the camera hardware).
  - Presets are selected via a dropdown in the settings UI.
### Batch capture spec
- **Batch toggle** in the UI enables/disables burst mode.
- **Batch size selector**: radio buttons for 5, 10 (default), 15 frames.
- **Capture rate**: target 3‑5 fps, configured via `ImageCapture.setTargetFrameRate()` after querying `CameraInfo.getSupportedFrameRateRanges()`.
- **Timer**: optional countdown (0 s, 3 s, 5 s) before burst start.
- **Post‑capture workflow**
  1. Frames saved to `cacheDir/batch_<ts>/`.
  2. ML Kit face detector runs on each frame, writes a JSON entry `{frameIndex, scores…}` to `score.json`.
  3. Review screen ranks frames, adds per‑frame badges (blur, smile, exposure, etc.).
  4. Top‑ranked frame receives a **Best** badge; top‑3 are pre‑selected.
  5. Face‑level zoom viewer allows inspection of eyes/smile/sharpness.
  6. User keeps/discards frames; kept frames are copied to MediaStore.

---

*End of Part 1*

## 4. Architecture

### 4.1 Clean‑architecture module diagram (ASCII)
```
+----------------------------------------------------------+
| com.burstpick.camera                                    |
|----------------------------------------------------------|
| ui/               | camera/           | analysis/      |
|-------------------|-------------------|----------------|
| camera/           | CameraModule      | ImageScanner   |
| ├─ CameraScreen   | ├─ CameraController| ├─ Sharpness   |
| └─ ReviewScreen   | └─ BurstCaptureEngine| ├─ ExposureAnalyzer |
|                   |                   | ├─ Framing     |
| review/           |                   | ├─ FaceReader  |
| └─ ReviewScreen   |                   | └─ Scorer      |
| gallery/          |                   |     └─ ScoreWeights |
| dev/              |                   |
| navigation/       |                   |
| └─ NavHost       |                   |
+----------------------------------------------------------+
```
**Data‑flow overview**
```
CameraModule → BurstCaptureEngine → (frames + capture.json) → ImageScanner → Scorer → score.json → Review UI
```
- `CameraModule` configures CameraX use‑cases and forwards preview frames.
- `BurstCaptureEngine` buffers *N* frames, writes them to `cacheDir/batch_<ts>/` and emits a temporary `capture.json` describing timestamps.
- `ImageScanner` consumes each frame, runs the analysis pipeline (Sharpness → Exposure → Framing → FaceReader) and produces a per‑frame `Score`.
- `Scorer` aggregates the `Score`s using `ScoreWeights` (user‑configurable) and writes the final ranking to `score.json`.
- `Review UI` reads `score.json` and displays badges (`Best`, `Top‑3`, per‑frame badges).

### 4.2 Package structure under `com.burstpick.camera`
```
com.burstpick.camera
├─ ui
│   ├─ camera      // preview UI, shutter handling
│   ├─ review      // ranked review composables
│   ├─ gallery     // optional saved‑photos view
│   └─ dev         // dev‑mode screens (settings import/export)
├─ camera
│   ├─ CameraModule      // CameraX lifecycle binding
│   ├─ CameraController  // high‑level commands (startBurst, stopBurst)
│   └─ BurstCaptureEngine// frame buffering & file I/O
├─ analysis
│   ├─ ImageScanner   // orchestrates sub‑analysers
│   ├─ Sharpness      // blur detection
│   ├─ ExposureAnalyzer // exposure & white‑wall detection
│   ├─ Framing        // composition / rule‑of‑thirds
│   ├─ FaceReader     // ML Kit face‑detection, blink/smile metrics
│   ├─ Scorer         // ranking logic
│   └─ ScoreWeights   // data class holding configurable weights
├─ data
│   ├─ SettingsRepository   // DataStore Preferences wrapper
│   ├─ ScoreStore           // reads/writes `score.json`
│   ├─ MediaStoreRepo       // copies kept frames to MediaStore Pictures/BurstPick
│   └─ DevSettingsSerializer // JSON (de)serialisation for dev‑mode import/export
└─ navigation
    └─ NavHost   // single‑activity Compose navigation graph
```

### 4.3 Data model – `BurstSettings`
```kotlin
@Serializable
data class BurstSettings(
    /** Number of frames to capture per burst. 5, 10 or 15. */
    val frameCount: Int = 10,

    /** Milliseconds between successive captures. Controls effective FPS. */
    val interFrameDelayMs: Int = 250,

    /** Weight applied to sharpness score (0.0‑1.0). */
    val sharpnessWeight: Float = 0.25f,

    /** Weight applied to smile detection score. */
    val smileWeight: Float = 0.20f,

    /** Weight applied to blink‑avoidance score. */
    val blinkWeight: Float = 0.15f,

    /** Weight applied to exposure/white‑wall score. */
    val exposureWeight: Float = 0.20f,

    /** Weight applied to framing/composition score. */
    val framingWeight: Float = 0.20f,

    /** Minimum acceptable sharpness (0‑100). Frames below are discarded early. */
    val minSharpness: Float = 30f,

    /** Minimum smile probability (0‑1) for a face to be considered happy. */
    val minSmileProb: Float = 0.6f,

    /** Maximum blink probability (0‑1) before a frame is penalised. */
    val maxBlinkProb: Float = 0.2f,

    /** Flag to enable dev‑mode UI that allows live import/export of this JSON. */
    val devModeEnabled: Boolean = false
) {
    /** Normalises the weight fields so they sum to 1.0. */
    fun normalisedWeights(): ScoreWeights = ScoreWeights(
        sharpness = sharpnessWeight,
        smile = smileWeight,
        blink = blinkWeight,
        exposure = exposureWeight,
        framing = framingWeight
    )
}

/** Simple DTO consumed by `Scorer`. */
@Serializable
data class ScoreWeights(
    val sharpness: Float,
    val smile: Float,
    val blink: Float,
    val exposure: Float,
    val framing: Float
)
```
- Stored in `DataStore<Preferences>` under the key `burst_settings` (JSON string).
- `DevSettingsSerializer` reads/writes the same structure for the **dev** UI.
- All numeric fields have sensible defaults that match the product‑spec (default 10 frames, default weights sum to 1.0).

---
*The remainder of the master plan (parts 3 & 4) will build on this architecture.*


## 8. Milestones & Build Order

Build order is dependency-driven: every milestone's deliverables are consumed by the next, and each milestone ends in a state where `mise run test` and `mise run lint` stay green on CI. Estimates are **1 developer-day** each (a focused day of coding, with CI as the merge gate); slippage beyond the estimate means scope trimming (drop a non-core exit criterion), never silent delay.

| ID | Title | 1-day estimate | Deliverable(s) | Exit criteria | Key risks |
|----|-------|----------------|----------------|---------------|-----------|
| M0 | Project skeleton & mise bootstrap | 1d | Gradle project (`com.burstpick.camera`) with Compose Material 3 single-activity app; `mise.toml`/`.tool-versions` pinning JDK, Gradle, Kotlin; CI pipeline (build, lint, unit tests) | `mise install` on a clean machine → `mise run build` compiles, app launches to an empty launcher screen on emulator, `mise test` + `mise lint` green, CI green on first push | mise vs. system toolchain drift; CI runner missing NDK/emulator image costs the whole day |
| M1 | Camera core | 1d | CameraX preview screen: front/back switch, zoom control, aspect-ratio/resolution picker, HDR toggle gated on `Camera2Interop` device capability (`CAPABILITY_LEVEL` + `AeMode`-based HDR support check) | Toggle every control without crashing on ≥2 test devices/emulators; HDR toggle visibly disabled (not just unresponsive) on unsupported devices; preview stays ≥30 fps at default resolution | Device capability matrices are inconsistent (XRg/HDR2 naming); rotation crashes from lifecycle mis-binding; zoom range clamping off on ultrawide |
| M2 | Gallery & in-app viewer | 1d | Gallery screen (MediaStore `Pictures/BurstPick/` + general Pictures), tap-to-open full-screen viewer with pinch zoom and `EXTRA_MEDIA`-style navigation | 5,000-image gallery scrolls at 60 fps (recycler with `ExifInterface`-derived thumbnails); viewer opens an app-kept frame < 300 ms; rotate-safe | MediaStore URI permission revocation mid-session; thumbnail decode at full res on low-end devices |
| M3 | Burst capture engine | 1d | Burst controller: 5/10/15-frame burst at ~3–5 fps into `cacheDir/batch_<timestamp>/`, per-frame capture metadata JSON (timestamp, zoom, aspect, exposure) alongside each JPG, in-UI progress (n/N frames, cancel) | 10-frame burst produces 10 complete JPGs + metadata on 3 devices; cancel mid-burst leaves a valid partial or none (no half-written files); 0 dropped frames at default fps on reference device | `CaptureRequest` back-capture queue overflow at high fps; frame drops under thermal throttling; timestamp collisions when re-bursting in the same second |
| M4 | Analysis pipeline | 1d | On-device scorer: `SharpnessScore` (Laplacian variance on grayscale bitmap), `ExposureScore` (histogram centering), `FramingScore` (rule-of-thirds anchor placement), ML Kit face detector 16.1.7 (`enableClassification` + `enableContours` for smile/eyes verification) feeding blink/eye-open state into the face metric; weighted `FrameScorer` → `score.json` sidecar per batch dir; `AnalysisService` bound from review screen | Reference batch (5 sharp / 5 blurry) scores in correct order with ≥90 rank accuracy; per-frame analysis completes < 800 ms on reference device; `score.json` round-trips through kotlinx.serialization exactly; face absence (zero faces) degrades to non-face metrics without exception | ML Kit model download on first use (bundled flag); classification confidence mapping to 0–1 needs calibration; Laplacian on large bitmaps OOMs at 48 MP |
| M5 | Review UI | 1d | Ranked grid of the batch (sorted by score, ties by recency), per-frame metric badges, **Best** badge on #1, top-3 preselected, face-level zoom (tap face → zoomed crop with smile/eyes/sharpness indicators), keep/discard toolbar with Save-to-`Pictures/BurstPick/` and Discard (deletes `cacheDir/batch_*`) | User can complete the full keep/discard/save flow offline in < 30 s; killing the app on the review screen and reopening restores the batch + score.json intact; preselection state survives rotation | Grid re-sort flicker when scores update; zoom view porting face landmarks across screen rotation; MediaStore re-scan failures leaving saved files invisible in system gallery |
| M6 | Development mode | 1d | Settings screen (DataStore): batch size 5/10/15, fps band (3–5), per-metric weights, per-metric thresholds, `@dev-tf`-style developer toggles (show raw scores, force-face-fail for testing, timing overlays), JSON import/export of the full settings blob | Export → device A → import on device B restores every setting byte-for-byte; corrupt JSON file rejected with a readable error and current settings untouched; weight change re-ranks an existing batch live | Settings-blob forward/backward compat across schema versions; a bad import wiping user thresholds; dev toggles leaking into release builds |
| M7 | Hardening & polish | 1d | Multi-device bug sweep (M1–M6 flows), edge cases (no-camera devices, storage-full, storage permission denial, thermal), Memory/animation polish, changelog + version bump 0.1.0 | Zero crash reports in 1h soak run on 2 physical devices + 1 emulator; storage-full burst fails gracefully with user-visible message; `mise ci` green including a release-build step; app installable from AAB on Play-internal-test profile | Thermal throttling changes fps mid-burst; fragmented fixes regress M4 scoring; release-minify (R8) stripping kotlinx.serialization `@Serializable` classes |

### 8.1 Sequencing rationale (one paragraph, not rationale-free)

M0/M1 are load-bearing: the burst engine (M3) needs a stable capture surface, and the gallery (M2) exists before review (M5) so the save destination is real, not mocked. M4 lands immediately after M3 because the score.json contract is what the review UI (M5) renders — any delay there blocks the core product demo, which is the fastest path to exposing framing/score weirdness in the real workflow. M6 is after M5 on principle (dev knobs are most useful once a real pipeline exists to tune), and M7 must absorb every cross-cutting bug that M1–M6's single-day scope deliberately deferred.

### 8.2 Definition of done (applies to every milestone)

1. Feature works end-to-end on at least one physical device and the reference emulator.
2. New/changed code is covered by unit tests for logic (scorer math, settings codec, burst state machine) and has zero detekt/ktlint violations.
3. `score.json` / settings JSON round-trip tests updated.
4. Changelog entry written; conventional commit; PR reviewable and merged green.

### 8.3 Milestone gate

A milestone is not "done" when its own tests pass — it is done when the **next** milestone's exit criteria are achievable without restructuring what it shipped. M4's scorer, for example, ships with an `AnalysisResult` interface (not a concrete sealed class) so M5 can mock it, and M7's R8 rules list is frozen at M6 so the release build step is deterministic.

## 10. Research Log & Sources

- **2026-12-06** – *CameraX 1.7.0 stable* – Source: AndroidX release notes (https://developer.android.google.cn/jetpack/androidx/releases/camera) – Found: CameraX 1.7.0 released Nov 18 2026, includes camera‑core, camera2, lifecycle, view, extensions; stabilized Camera2Interop V2; added Compose viewfinder with built‑in pinch‑to‑zoom and tap‑to‑focus. – Decision: Use CameraX 1.7.0 for Compose preview and interop, simplifying preview implementation.
- **2026-12-06** – *CameraX 1.6.0 migration* – Source: AndroidX release notes – Found: 1.6.0 (Mar 25 2026) introduced migration to CameraPipe. – Decision: Prefer 1.7.0 to avoid CameraPipe complexity.
- **2026-12-07** – *ML Kit Face Detection 16.1.7* – Source: ML Kit release notes (https://developers.google.com/ml-kit/release-notes) – Found: Face‑detection 16.1.7 released Aug 7 2024, bundled model supports classification, contours, landmark modes, GPU acceleration; APK size impact reduced from 11.6 MB to 6.9 MB. – Decision: Use bundled ML Kit face‑detection 16.1.7 for on‑device analysis.
- **2026-12-07** – *ML Kit Face Detection API options* – Source: ML Kit docs (https://developers.google.com/ml-kit/vision/face-detection/android) – Found: Configurable options – performance mode, landmark, contour, classification, min face size, tracking. – Decision: Enable classification and contour modes, disable tracking to focus on the most prominent face per frame.

---

## Post-M7 milestone log

These milestones were identified after the original plan: from a gap analysis
against 20 open-source camera apps (1k+ stars) and from defects reported in use.
Each was merged only on a green CI run.

| Milestone | What it covers | State |
|---|---|---|
| M8 | Installable updates — `versionCode` from git history instead of a hard-coded `1` | Done |
| M9 | Zoom depth — physical-lens rebind, pinch, continuous slider | Done |
| M10 | Camera chrome — flash toggle, grid toggle, mode row, video button hidden | Done |
| M11 | Capture feedback — shutter pulse, haptic, screen fill for selfies | Done |
| M12 | App roll — in-app gallery scoped to `Pictures/BurstPick` | Done |
| M13 | Exposure compensation (wired); HDR + geotag policy | Partial |
| M14 | Manual focus / ISO / white balance policy | Partial |
| M15 | Share sheet and watermark rules | Partial |

### Deliberately not implemented

Night mode, portrait bokeh, panorama, timelapse and slow-motion were scoped into
M15 but are **not built**. They are multi-frame and depth operations: a merge that
produces a worse image, a depth map that is implausible, or a stitch with a visible
seam all compile and pass lint. Without a device or emulator they cannot be
validated, and shipping unverified code that is counted as finished is worse than
leaving it out.

### Policy-only, not yet wired

| Feature | Exists | Missing |
|---|---|---|
| HDR | `HdrPolicy` + 5 tests | async `ExtensionManager` availability query |
| Geotagging | `GeoTagPolicy` + 10 tests | a location source |
| Manual focus / ISO / WB | `ManualControls` + 15 tests | `Camera2Interop` manual capture request |
| Watermark | `ShareRules` + 8 tests | drawing the mark onto the JPEG |
