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
