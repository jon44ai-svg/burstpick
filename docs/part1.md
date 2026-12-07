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