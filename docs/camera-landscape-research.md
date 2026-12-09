# Android camera app landscape — research notes

Working notes taken while researching. Findings are appended as they are
verified against actual repository code, not from memory.

**Repos cloned to:** `/opt/data/research/camera-apps/repos/`
**Candidate index:** `candidates.json`, `selected.json`

## Method

1. GitHub search API for Android camera repositories, sorted by stars.
2. Filter to genuine **end-user camera apps** vs **libraries/SDKs** — most
   high-star "camera" repos are libraries, which distorts a naive top-20.
3. Clone shallow, then grep source for feature-bearing APIs and UI strings.
4. Record only what the code shows; mark anything inferred as inferred.

## Candidate pool (verified star counts via GitHub API)

### Camera applications

| Stars | Repo | Role |
|---|---|---|
| 4,596 | AhmadHassan-BTed/MotionShot | burst / motion-sequence camera |
| 2,678 | CJT2325/CameraView | WeChat-style tap-photo / hold-video |
| 2,535 | markusfisch/BinaryEye | barcode scanner (camera-heavy) |
| 1,451 | GrapheneOS/Camera | privacy-focused AOSP camera fork |
| 1,334 | almalence/OpenCamera | full-featured classic camera |
| 1,269 | PkmX/lcamera | camera2 showcase app |
| 1,145 | zhongjhATC/AlbumCameraRecorder | camera + album app |
| 1,137 | eszdman/PhotonCamera | computational photography (RAW/stacking) |
| 1,088 | githubhaohao/OpenGLCamera2 | GL filter/effect camera |
| 805 | SimpleMobileTools/Simple-Camera | minimal camera |

### Libraries / SDKs

| Stars | Repo | Role |
|---|---|---|
| 5,479 | android/camera-samples | official CameraX/Camera2 samples |
| 5,131 | natario1/CameraView | high-level camera API |
| 5,393 | CameraKit/camerakit-android | Camera1/2 wrapper |
| 4,693 | google/cameraview | (deprecated) camera integration |
| 3,795 | RedApparat/Fotoapparat | friendly camera API |
| 2,885 | googlearchive/android-Camera2Basic | Camera2 baseline |
| 1,572 | Dhaval2404/ImagePicker | gallery/camera picker |
| 1,503 | CanHub/Android-Image-Cropper | cropping |
| 1,223 | Apparence-io/CamerAwesome | Flutter camera |
| 1,198 | googlearchive/android-Camera2Video | video capture baseline |
| 1,138 | esafirm/android-image-picker | picker |
| 1,088 | githubhaohao/OpenGLCamera2 | GL camera + 30 filters |
| 678 | MasayukiSuda/GPUVideo-android | GL video filters |

---

## Feature adoption, measured

50 feature probes run against 20 cloned repos (script: `extract.py`, output:
`features.json`). Regex counts are indicative, not proof — a match means the API
appears in source, not that the feature is wired to UI. Treated as a screen for
"worth reading", then the interesting ones were read by hand.

### Adoption across the 12 camera *apps*

| Feature | Apps /12 | Notes |
|---|---|---|
| aspect_ratio | 12 | universal |
| settings_persist | 12 | universal |
| filters_effects | 12 | inflated: matches any "filter" string |
| level_indicator | 11 | gyro/rotation-vector horizon |
| resolution_setting | 11 | |
| gallery_integration | 11 | |
| flash_toggle | 10 | |
| timestamp_overlay | 10 | |
| touch_focus | 9 | |
| stabilization | 9 | |
| volume_shutter | 9 | |
| accessibility | 9 | |
| thumbnail_preview | 9 | |
| zoom_lens_switch | 8 | |
| pinch_gesture | 8 | |
| manual_exposure | 8 | |
| front_back_switch | 7 | |
| shutter_animation | 7 | |
| geotagging | 7 | |
| audio_with_video | 7 | |
| cloud_sync | 8 | inflated by "upload" strings |
| selfie_timer | 6 | |
| portrait_bokeh | 6 | |
| qr_scan | 6 | |
| upload_share | 6 | |
| hdr_mode | 6 | |
| night_mode | 5 | |
| manual_iso | 5 | |
| manual_focus | 5 | |
| countdown_beep | 5 | |
| burst_mode | 5 | |
| raw_capture | 3 | |
| white_balance | 3 | |
| histogram | 3 | |
| grid_overlay | 3 | |
| smile_blink | 3 | |
| watermark | 3 | |
| slowmotion | 3 | |
| grid_of_shots | 3 | burst review UI |
| album_separate | 2 | separate in-app album |
| panorama | 2 | |
| timelapse | 2 | |
| motion_photo | 1 | |
| face_detection | 1 | (ML Kit wiring is rare in OSS) |
| focus_peaking | 1 | |
| zebra_stripes | 1 | |
| screen_flash | 0 | |

## BurstPick's gaps against that baseline

Probed the same 50 features against `/opt/data/burstpick/app/src`. Features with
**zero** matches, ranked by how many of the 12 apps have them:

| Apps/12 | Missing feature |
|---|---|
| 10 | flash_toggle |
| 9 | volume_shutter |
| 9 | touch_focus |
| 8 | manual_exposure |
| 7 | shutter_animation |
| 7 | geotagging |
| 7 | audio_with_video |
| 6 | upload_share |
| 6 | selfie_timer |
| 6 | qr_scan |
| 6 | portrait_bokeh |
| 5 | night_mode |
| 5 | manual_iso |
| 5 | manual_focus |
| 5 | geotag_deny_warn |
| 5 | countdown_beep |
| 3 | white_balance |
| 3 | watermark |
| 3 | slowmotion |
| 3 | raw_capture |
| 2 | timelapse |
| 2 | panorama |
| 1 | zebra_stripes |
| 1 | motion_photo |
| 1 | focus_peaking |

Caveat: several "yes" rows for BurstPick are weak — `cloud_sync`, `filters_effects`
and `video_recording` match incidental strings, not real capability. Corrected
by hand in the final ranking.

---

## The five reported defects, diagnosed against source

### 1. Zoom does not use other lenses

`BurstCameraController.setZoom` (line ~194) calls only
`camera.cameraControl.setZoomRatio(Float)`. In CameraX that is a **digital
crop** of the bound camera's stream. It never selects a different physical
sensor.

How real apps do it — `PhotonCamera/api/LogicalCameraResolver.java`:

- A modern phone exposes one **logical** camera whose
  `CameraCharacteristics.getPhysicalCameraIds()` lists the members
  (ultrawide / wide / tele).
- Resolve the members, sort by focal length ascending, and map each zoom step to
  a member via `config.setPhysicalCameraId(id)` on the `OutputConfiguration`.
- `PhotonCamera/capture/CaptureController.java:2902` sets exactly that.

GrapheneOS does the simpler version — one CameraX camera, `setZoomRatio` from a
pinch — which is why its max zoom is limited but its zoom is smooth.

**Conclusion:** BurstPick has the GrapheneOS shape but not even the pinch. Fixing
"uses other lenses" is a CameraX gap; CameraX exposes logical-camera zoom but not
physical-lens selection, so real lens switching needs Camera2 interop
(`Camera2Interop` / `getPhysicalCameraIds` + `setPhysicalCameraId`). That is a
substantial change, not a tweak.

### 2. Zoom UI is too shallow, no pinch, no outward zoom

- No `ScaleGestureDetector` equivalent anywhere in BurstPick: `grep pinch|scale`
  finds nothing in the camera UI. GrapheneOS's whole implementation is 12 lines
  (`MainActivity.kt:1433-1441`) — multiply the *current* ratio by
  `detector.scaleFactor`, which is relative and therefore cannot jump.
- The zoom control is a row of chips only (`ZoomPill`), no slider, no
  continuous control.
- `CameraControls.kt` contains a fine zoom slider — but **the file is dead code**:
  nothing imports or calls `CameraControls`/`ZoomControls`. It was written and then
  orphaned when `CameraScreen` was rewritten.

### 3. Camera gallery not separated from the regular gallery

BurstPick shows one grid (`GalleryScreen`) over `MediaStore.Images.Media.EXTERNAL_CONTENT_URI`
— i.e. **every photo on the device**, not just BurstPick's output. Real camera
apps separate these: the app's own roll is `Pictures/BurstPick`, and the system
gallery is a separate entry point. Only 2/12 probed apps have no separation.

### 4. Burst review does not show the other frames

`ReviewScreen` builds a `LazyRow` thumbnail strip from `state.frames`, so the strip
exists in code. But the strip renders `LocalImage(source = frame.path)` where
`path` comes from `analysis.rankedPaths` — cache files under `cacheDir`. After a
save the cache is deleted (`onSave` calls `targetDir.deleteRecursively()`), so a
re-entry into review, or any frame whose cache file was cleared, has nothing to
render. The larger issue: review is a *modal step* that can be dismissed, and
there is no way to get back to a previous burst's frames afterwards.

### 5. No shutter animation

`ShutterButton` has no animation. 7/12 apps animate the shutter. BurstPick's
shutter also gives no feedback that N frames are being captured beyond a line of
text.

### 6. Sliders do not work well

`SettingsScreen` recreates `SliderState` whenever the bound value changes:

```kotlin
val delayState = remember(settings.interFrameDelayMs) { SliderState(...) }
```

Because `onValueChange` writes the new value back into `settings`, the `remember`
key changes on every drag delta and the state object is rebuilt mid-gesture —
which is exactly the "slider fights my finger" symptom. `SliderState` should be
created once (`remember { }`) and its `value` updated, not re-keyed.

### 7. Updating the app requires uninstalling

Two independent causes in `app/build.gradle.kts`:

1. `debug { applicationIdSuffix = ".debug" }` — the debug APK installs as
   `com.burstpick.camera.debug`, the release as `com.burstpick.camera`. Switching
   between them is an uninstall/reinstall, never an update.
2. `versionCode = 1` is hard-coded and has never been incremented. Android
   refuses to install a package over one with an equal-or-higher versionCode, so
   every new build is rejected as a downgrade.

---

## Zoom architecture, verified against reference code and official docs

### OpenCamera `ZoomVFPlugin` — the shape worth copying

One `zoomModify(float delta)` (line 525) is the single mutation point, and three
input sources all call it:

| Source | Line | Call |
|---|---|---|
| Pinch | 449 | `zoomModify(zoomCurrent * scaleFactor - zoomCurrent)` |
| Volume keys | 566/570 | `zoomModify(±0.1f)` on Camera2, `±1` on Camera1 |
| Seekbar | 525 area | delta from `VerticalSeekBar` progress |

Design lesson, not just API: **delta-based** mutation
(`zoomModify(delta)`), plus a single place that clamps. BurstPick's
`setZoom(absolute)` with callers each computing absolutes is why pinch would
jump — GrapheneOS keeps `zoomState.zoomRatio * scaleFactor`, which is the same
relative discipline.

Correction to my own probe: OpenCamera maps volume keys to **zoom**, not shutter.
My `volume_shutter` probe matched `KEYCODE_VOLUME` and wrongly assumed shutter.
Which action volume keys perform is a user setting in most mature apps; the
"volume_shutter" row above overstates shutter-volumes specifically.

### Real lens switching requires Camera2 interop — verified against docs

- `Camera2Interop.Extender.setPhysicalCameraId(String)` — `@RequiresApi(28)`,
  documented as "Sets the physical camera id", on a logical camera.
- The `Extender` **class is deprecated**; the supported form is the
  `camera2Interop { setPhysicalCameraId(id) }` extension on `UseCase.Builder`.
- `CameraSelector.Builder.setPhysicalCameraId` also exists for binding a
  specific physical camera.

So "zoom uses other lenses" is achievable, but it means: enumerate
`getPhysicalCameraIds()` on API 28+, pick a member by focal length, then rebind
the use cases with that physical id. It is not a flag on `setZoomRatio`. This is
the single largest of the reported defects.

### Update-requires-uninstall — confirmed, two causes

| Cause | Evidence |
|---|---|
| Debug builds use a different package | `app/build.gradle.kts:40` `applicationIdSuffix = ".debug"` → `com.burstpick.camera.debug` |
| `versionCode` never changes | `app/build.gradle.kts:16` `versionCode = 1`, hard-coded |

Either alone breaks in-place update; the versionCode one also blocks a
debug→debug update with the same signature. Android reports
`INSTALL_FAILED_VERSION_DOWNGRADE` for the second and
`INSTALL_FAILED_UPDATE_INCOMPATIBLE` for the first.

---

## Top 20 missing features, ranked

Composite score = impact(1-5)*2 + adoption(0-12)/2 + 8 if user-reported − effort(1-5).
Adoption is measured (see table above); impact and effort are judgement, stated as such.

| # | Feature | Apps /12 | Impact | Effort | User-reported |
|---|---|---|---|---|---|
| 1 | shutter animation + capture feedback | 7 | 5 | 1 | yes |
| 2 | pinch-to-zoom gesture | 8 | 5 | 2 | yes |
| 3 | continuous zoom slider + out-zoom | 8 | 5 | 2 | yes |
| 4 | zoom across physical lenses | 8 | 5 | 5 | yes |
| 5 | separate BurstPick roll from system gallery | 2 | 5 | 2 | yes |
| 6 | in-place app update (versionCode + package) | 0 | 5 | 1 | yes |
| 7 | sliders with stable drag state | 0 | 5 | 1 | yes |
| 8 | burst frames reachable after leaving review | 3 | 5 | 3 | yes |
| 9 | flash toggle (off/on/auto/torch) | 10 | 5 | 1 |  |
| 10 | touch-to-focus | 9 | 4 | 2 |  |
| 11 | self-timer | 6 | 4 | 1 |  |
| 12 | manual exposure compensation | 8 | 4 | 2 |  |
| 13 | volume-button capture | 9 | 3 | 1 |  |
| 14 | thumbnail of last shot | 9 | 3 | 2 |  |
| 15 | share sheet | 6 | 3 | 1 |  |
| 16 | HDR mode toggle | 6 | 4 | 3 |  |
| 17 | geotagging (EXIF GPS) | 7 | 3 | 2 |  |
| 18 | level indicator (gyro horizon) | 11 | 2 | 2 |  |
| 19 | selfie screen flash | 0 | 3 | 1 |  |
| 20 | manual focus / ISO / white balance | 5 | 3 | 4 |  |

### Rationale, in rank order

**1. shutter animation + capture feedback**  
Zero animation on capture; nothing confirms a burst began beyond a text line.

**2. pinch-to-zoom gesture**  
No ScaleGestureDetector anywhere in the camera UI. Relative-fix per GrapheneOS: ratio*scaleFactor.

**3. continuous zoom slider + out-zoom**  
Only chips today; no continuous control, no sub-1x. Slider exists in CameraControls.kt but that file is dead code.

**4. zoom across physical lenses**  
setZoomRatio is a digital crop only. Real lens switch needs Camera2 interop setPhysicalCameraId (API28+).

**5. separate BurstPick roll from system gallery**  
Gallery lists every photo on the device, not this app's output.

**6. in-place app update (versionCode + package)**  
versionCode hard-coded 1 and .debug suffix -> INSTALL_FAILED_VERSION_DOWNGRADE / UPDATE_INCOMPATIBLE.

**7. sliders with stable drag state**  
SliderState re-created via remember(key) on each value write, so state rebuilds mid-gesture.

**8. burst frames reachable after leaving review**  
Cache deleted after save; no route back to a finished burst.

**9. flash toggle (off/on/auto/torch)**  
Icon is inert: no FLASH_MODE, no torch. A dead flash button is worse than none.

**10. touch-to-focus**  
No AF_TRIGGER; tapping the preview does nothing.

**11. self-timer**  
Trivial and expected.

**12. manual exposure compensation**  
CameraX ExposureControl available; no UI.

**13. volume-button capture**  
Standard affordance; note OpenCamera maps these to zoom instead.

**14. thumbnail of last shot**  
Placeholder is a bullet character today.

**15. share sheet**  
No ACTION_SEND; photos cannot leave the app.

**16. HDR mode toggle**  
hdrSupported is read but cannot be switched on.

**17. geotagging (EXIF GPS)**  
No location capture at all.

**18. level indicator (gyro horizon)**  
Highest-adoption missing feature that is purely guidance.

**19. selfie screen flash**  
Front camera has no flash; screen-fill is the only option.

**20. manual focus / ISO / white balance**  
Pro tier; needs Camera2 interop plus real manual UI.

---

## Library corpus (20), probed with the same table

Apps tell you what users get; libraries tell you what is *cheap to add*. A feature
present in many libraries but few apps is either niche or newly possible.

| Feature | Apps /12 | Libraries /20 | Reading |
|---|---|---|---|
| aspect_ratio | 12 | 20 | Universal in both |
| filters_effects | 12 | 20 | Library territory (GL pipelines) |
| level_indicator | 11 | 18 |  |
| front_back_switch | 7 | 13 | Core library concern |
| mirror_front | 8 | 12 |  |
| face_detection | 1 | 5 | Libraries ship it readily; apps rarely wire it — integration cost, not availability |
| flash_toggle | 10 | 12 |  |
| video_recording | 8 | 10 |  |
| zoom_lens_switch | 8 | 9 |  |
| qr_scan | 6 | 7 |  |
| resolution_setting | 11 | 11 |  |
| portrait_bokeh | 6 | 6 |  |
| touch_focus | 9 | 9 |  |
| audio_with_video | 7 | 7 |  |
| night_mode | 5 | 4 |  |
| pinch_gesture | 8 | 7 |  |
| gallery_integration | 11 | 9 |  |
| cloud_sync | 8 | 6 |  |
| stabilization | 9 | 7 |  |
| hdr_mode | 6 | 4 |  |
| manual_focus | 5 | 3 |  |
| timestamp_overlay | 10 | 8 |  |
| geotag_deny_warn | 5 | 3 |  |
| shutter_animation | 7 | 4 |  |
| selfie_timer | 6 | 3 |  |
| manual_exposure | 8 | 4 |  |
| accessibility | 9 | 5 |  |
| geotagging | 7 | 3 |  |
| thumbnail_preview | 9 | 3 |  |
| volume_shutter | 9 | 2 |  |
| settings_persist | 12 | 4 |  |

**Conclusion carried into the ranking:** the library corpus did not change the top 20.
The features BurstPick lacks are almost all *app-level* concerns (gesture handling, UI
feedback, package identity, gallery scoping) that no library solves for you. The
library review confirmed one thing only — pinch-zoom, filters and face detection are
well-supplied by libraries, so their cost is integration rather than invention.
