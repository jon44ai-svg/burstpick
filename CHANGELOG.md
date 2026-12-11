# Changelog

All notable changes to BurstPick. Format follows
[Keep a Changelog](https://keepachangelog.com/en/1.1.0/); versions follow
[Semantic Versioning](https://semver.org/spec/v2.0.0.html).

Versions are derived from git, not edited by hand: `versionCode` comes from the
commit count and `versionName` from a `v*` tag, or `0.1.0-dev.<count>` when
untagged. See `docs/INSTALLING.md` for which build to install.

## [Unreleased]

### Added

- **Sharing.** Tapping a frame in the gallery opens the system share sheet.
  Previously photos could be saved and never leave the app.
- **Exposure compensation.** An EV chip steps a third of a stop through the
  device's own range, shown only where compensation is actually adjustable.
- **Geotagging policy** separating permission from consent, with 0,0 rejected as
  the failed-fix sentinel it is. (Location capture itself is not yet wired.)
- **The gallery shows only BurstPick's own photos.** It previously listed every
  image on the device — the user's holiday snaps mixed in with their burst
  frames. The in-app roll is now scoped to `Pictures/BurstPick`, with an "All
  photos" action that opens the system gallery for everything else.
- **Finished bursts survive their cache.** Saving deleted `cacheDir/batch_*`
  immediately, which lost the ranking with it, so a burst could never be
  re-opened. A durable record (ranked indices, best frame, kept frames, saved
  names) is now written to app storage, retaining the last 50.
- **Working flash.** The icon was inert — no handler, no `FLASH_MODE`. It now
  cycles off / auto / on / torch, with torch driven separately so it can stay on
  between shots. Devices with no flash unit show it greyed and non-clickable.
- **Tap-to-focus.** Tapping the preview focuses and meters at that point and
  shows a ring that fades. There was no `AF_TRIGGER` at all before.
- **Self-timer** (off / 3s / 10s) applied to both photo and burst capture, with a
  numbered countdown overlay.
- **Horizon level.** A guide line that tracks device roll and turns amber when
  level; hidden on devices without an accelerometer.
- **Pinch-to-zoom.** The camera had no gesture at all; zoom could only jump
  between chips.
- **Zoom now changes lens, not just crop.** Crossing a ladder stop (0.5× / 1× /
  2× / 5×) rebinds to the matching physical sensor via `setPhysicalCameraId`,
  with lenses identified by focal length. Devices with one sensor keep digital
  zoom.
- **Continuous zoom slider** alongside the lens chips.
- `docs/INSTALLING.md` explaining the debug/release install channels and why
  switching between them requires an uninstall.

### Fixed

- **The app can now be updated in place.** `versionCode` was hard-coded to `1`,
  so Android treated every new build as a downgrade and refused to install it
  over the previous one (`INSTALL_FAILED_VERSION_DOWNGRADE`). It is now derived
  from the git commit count, so it rises with every commit.
- **Sliders no longer fight the finger.** Their `SliderState` was rebuilt on
  every value change, so the drag was reset each frame. Applies to the batch
  delay, metric weights and thresholds.
- CI checked out a shallow clone, which would have made the derived version
  code `1` on every build. Both workflows now fetch full history and tags.

### Removed

- `CameraControls.kt`, an orphaned file holding a zoom slider and HDR toggle
  that no screen referenced. Its presence made "there is a slider somewhere"
  show up in code searches while the live UI had only chips.
